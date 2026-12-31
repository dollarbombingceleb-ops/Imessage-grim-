package com.grimsystems.phone

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.*
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.grimsystems.imessage.*
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    private var tab by mutableStateOf("Recents")
    private var typed by mutableStateOf("")
    private var confirm by mutableStateOf<String?>(null)
    private var open by mutableStateOf<String?>(null)     // number whose details are showing
    private var version by mutableIntStateOf(0)

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { version++ }
    }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { watch(); version++ }
    private val role = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { askPermissions(); version++ }

    private fun askPermissions() = permissions.launch(buildList {
        add(Manifest.permission.CALL_PHONE); add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CONTACTS); add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.WRITE_CALL_LOG)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray())

    private fun watch() {
        contentResolver.unregisterContentObserver(observer)
        runCatching { contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer) }
        runCatching { contentResolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, observer) }
    }

    private fun isDefault() = getSystemService(TelecomManager::class.java).defaultDialerPackage == packageName

    private fun becomeDefault() {
        if (Build.VERSION.SDK_INT >= 29) role.launch(getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER))
        else role.launch(Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
            .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName))
    }

    private fun handle(i: Intent) {
        if (i.getBooleanExtra("keypad", false)) { tab = "Keypad"; open = null }
        if (i.action != Intent.ACTION_DIAL && i.action != Intent.ACTION_VIEW) return
        val number = i.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart ?: ""
        tab = "Keypad"; open = null; typed = number
        // Messages asks us to confirm, like tapping the phone button on an iPhone. Nothing dials by itself.
        confirm = number.takeIf { i.getBooleanExtra("confirm", false) && it.isNotBlank() }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    override fun onResume() { super.onResume(); version++ }
    override fun onDestroy() { contentResolver.unregisterContentObserver(observer); super.onDestroy() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        watch(); handle(intent)
        if (!allowed(Manifest.permission.CALL_PHONE) || !allowed(Manifest.permission.READ_CALL_LOG)) askPermissions()
        screen(dark = null) { Root() }
    }

    @Composable
    private fun Root() {
        val c = LocalColors.current
        var people by remember { mutableStateOf(emptyList<Person>()) }
        var log by remember { mutableStateOf(emptyList<Entry>()) }
        LaunchedEffect(version) {
            withContext(Dispatchers.IO) { Repo.people(this@MainActivity) to Repo.log(this@MainActivity) }.let { people = it.first; log = it.second }
        }
        // Number → contact, matched on the last nine digits so +233 and 0 forms agree.
        val byNumber = remember(people) { people.flatMap { p -> p.numbers.map { tail(it) to p } }.toMap() }
        fun who(number: String) = byNumber[tail(number)]
            ?: Person(number.ifBlank { "Unknown Caller" }, listOf(number), null, false)

        BackHandler(open != null) { open = null }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                if (version >= 0 && !isDefault()) Link("Set as default phone app to get the iPhone call screen", 14) { becomeDefault() }
                Box(Modifier.weight(1f)) {
                    val number = open
                    if (number != null) Details(who(number), number, log.filter { tail(it.number) == tail(number) }) { open = null }
                    else when (tab) {
                        "Favorites" -> Favorites(people.filter { it.starred }) { open = it }
                        "Recents" -> Recents(log, ::who) { open = it }
                        "Contacts" -> Contacts(people) { open = it }
                        "Keypad" -> Keypad(::who, log)
                        else -> Voicemail()
                    }
                }
                Row(Modifier.fillMaxWidth().padding(8.dp, 4.dp).glass(30.dp).padding(vertical = 8.dp)) {
                    listOf("Favorites" to Sym.STAR, "Recents" to Sym.CLOCK, "Contacts" to Sym.PERSON,
                        "Keypad" to Sym.KEYPAD, "Voicemail" to Sym.VOICEMAIL).forEach { (name, sym) ->
                        val tint = if (tab == name) c.blue else c.secondary
                        Column(Modifier.weight(1f).clickable { tab = name; open = null }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Pic(sym, tint, 24); T(name, 10, tint, FontWeight.Medium)
                        }
                    }
                }
            }
            confirm?.let { number ->
                Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)).clickable { confirm = null }.padding(10.dp),
                    verticalArrangement = Arrangement.Bottom) {
                    Box(Modifier.fillMaxWidth().glass(16.dp).clickable { confirm = null; Repo.call(this@MainActivity, number) }.padding(18.dp),
                        contentAlignment = Alignment.Center) { T("Call ${who(number).name}", 20, c.blue) }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().glass(16.dp).clickable { confirm = null }.padding(18.dp),
                        contentAlignment = Alignment.Center) { T("Cancel", 20, c.blue, FontWeight.Bold) }
                }
            }
        }
    }

    private fun tail(n: String) = n.filter(Char::isDigit).takeLast(9).ifEmpty { n }

    @Composable
    private fun Title(text: String) = T(text, 34, weight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 4.dp))

    @Composable
    private fun Row2(person: Person, title: String, subtitle: String, color: Color, trailing: String, onInfo: () -> Unit, onClick: () -> Unit) {
        val c = LocalColors.current
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(person, 42)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                T(title, 17, color, FontWeight.SemiBold, lines = 1)
                if (subtitle.isNotEmpty()) T(subtitle, 14, c.secondary, lines = 1)
            }
            T(trailing, 14, c.secondary)
            Box(Modifier.padding(start = 6.dp).clickable(onClick = onInfo).padding(6.dp)) { Pic(Sym.INFO, c.blue, 22) }
        }
        Box(Modifier.padding(start = 70.dp).fillMaxWidth().height(0.5.dp).background(c.line))
    }

    @Composable
    private fun Empty(text: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        T(text, 17, LocalColors.current.secondary, modifier = Modifier.padding(32.dp))
    }

    @Composable
    private fun Recents(log: List<Entry>, who: (String) -> Person, details: (String) -> Unit) {
        var missedOnly by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf(false) }
        val c = LocalColors.current
        val rows = remember(log, missedOnly) { group(if (missedOnly) log.filter { it.type == MISSED } else log) }
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Link(if (editing) "Done" else "Edit") { editing = !editing }
                Spacer(Modifier.weight(1f))
                Row(Modifier.glass(10.dp).padding(2.dp)) {
                    listOf(false to "All", true to "Missed").forEach { (value, label) ->
                        T(label, 14, weight = FontWeight.SemiBold, modifier = Modifier
                            .background(if (missedOnly == value) c.secondary.copy(alpha = 0.25f) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { missedOnly = value }.padding(18.dp, 6.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                if (editing) Link("Clear") { Repo.delete(this@MainActivity, log.map { it.id }); editing = false }
                else Spacer(Modifier.width(48.dp))
            }
            Title("Recents")
            if (rows.isEmpty()) Empty("No recent calls") else LazyColumn {
                items(rows, key = { it.entries.first().id }) { g ->
                    val person = who(g.number)
                    val first = g.entries.first()
                    val kind = when (first.type) { 1 -> "Incoming"; 2 -> "Outgoing"; MISSED -> "Missed"; REJECTED -> "Declined"; else -> "Call" }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (editing) Box(Modifier.padding(start = 14.dp).background(Red, RoundedCornerShape(12.dp))
                            .clickable { Repo.delete(this@MainActivity, g.entries.map { it.id }) }.padding(9.dp, 1.dp)) { T("−", 18, Color.White) }
                        Box(Modifier.weight(1f)) {
                            Row2(person, person.name + if (g.entries.size > 1) " (${g.entries.size})" else "", kind,
                                if (g.missed) Red else c.text, whenText(first.date), { details(g.number) }) {
                                Repo.call(this@MainActivity, g.number)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun whenText(t: Long): String =
        if (android.text.format.DateUtils.isToday(t)) android.text.format.DateFormat.getTimeFormat(this).format(t)
        else android.text.format.DateFormat.getDateFormat(this).format(t)

    @Composable
    private fun Favorites(people: List<Person>, details: (String) -> Unit) {
        Column {
            Title("Favorites")
            if (people.isEmpty()) Empty("No favorites yet. Star a contact in your contacts app and it appears here.")
            else LazyColumn {
                items(people) { p ->
                    Row2(p, p.name, "mobile", LocalColors.current.text, "", { details(p.numbers.first()) }) {
                        Repo.call(this@MainActivity, p.numbers.first())
                    }
                }
            }
        }
    }

    @Composable
    private fun Contacts(people: List<Person>, details: (String) -> Unit) {
        var query by remember { mutableStateOf("") }
        val c = LocalColors.current
        val shown = remember(people, query) { people.filter { matches(it.name, it.numbers, query) } }
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                Link("New", 17) { launch(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)) }
            }
            Title("Contacts")
            Box(Modifier.padding(16.dp, 4.dp).fillMaxWidth().background(c.secondary.copy(alpha = 0.18f), RoundedCornerShape(12.dp)).padding(12.dp, 8.dp)) {
                if (query.isEmpty()) T("Search", 17, c.secondary)
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(c.text, 17.sp), cursorBrush = SolidColor(c.blue))
            }
            if (shown.isEmpty()) Empty(if (people.isEmpty()) "No contacts to show" else "No results")
            else LazyColumn {
                var letter = ""
                shown.forEach { p ->
                    val first = p.name.firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#"
                    if (first != letter) { letter = first; item { T(first, 13, c.secondary, FontWeight.Bold, Modifier.padding(16.dp, 8.dp)) } }
                    item {
                        Column(Modifier.fillMaxWidth().clickable { details(p.numbers.first()) }.padding(start = 16.dp)) {
                            T(p.name, 17, modifier = Modifier.padding(vertical = 11.dp), lines = 1)
                            Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.line))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Keypad(who: (String) -> Person, log: List<Entry>) {
        val c = LocalColors.current
        val context = LocalContext.current
        val tones = remember { runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 60) }.getOrNull() }
        DisposableEffect(Unit) { onDispose { tones?.release() } }
        val name = if (typed.length >= 3) who(typed).name.takeIf { it != typed } else null
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom) {
            // Tap the empty number line to paste a copied number.
            Box(Modifier.fillMaxWidth().height(44.dp).clickable {
                val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val text = clip.primaryClip?.getItemAt(0)?.text?.filter { it.isDigit() || it in "+*#" }?.toString()
                if (!text.isNullOrEmpty()) typed = text
            }, contentAlignment = Alignment.Center) { T(typed, if (typed.length > 14) 24 else 34, lines = 1) }
            Box(Modifier.height(24.dp)) {
                if (name != null) T(name, 15, c.secondary)
                else if (typed.isNotEmpty()) T("Add Number", 15, c.blue, modifier = Modifier.clickable {
                    launch(Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, typed))
                })
            }
            Spacer(Modifier.height(10.dp))
            Pad(onLong = { key ->
                when (key) {
                    '0' -> { typed += "+"; true }
                    '1' -> if (typed.isEmpty()) { Repo.voicemail(context); true } else false
                    else -> false
                }
            }) { typed += it; tones?.startTone(toneFor(it), 120) }
            Row(Modifier.padding(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(72.dp))
                Circle("Call", Green, 72, {
                    // With nothing typed, the green button brings back the last number, as on iPhone.
                    if (typed.isEmpty()) typed = log.firstOrNull { it.type == 2 }?.number ?: ""
                    else { Repo.call(context, typed); typed = "" }
                }) { Icon(Glyph.PHONE, Color.White, 32) }
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    if (typed.isNotEmpty()) Box(Modifier.clickable { typed = typed.dropLast(1) }.padding(14.dp)) { Icon(Glyph.DELETE, c.secondary, 30) }
                }
            }
        }
    }

    @Composable
    private fun Voicemail() {
        Column {
            Title("Voicemail")
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                T("Voicemail is kept by your network.", 17, LocalColors.current.secondary)
                Box(Modifier.padding(16.dp).glass(24.dp).clickable { Repo.voicemail(this@MainActivity) }.padding(28.dp, 14.dp)) {
                    T("Call Voicemail", 17, LocalColors.current.blue, FontWeight.SemiBold)
                }
            }
        }
    }

    @Composable
    private fun Details(person: Person, number: String, history: List<Entry>, back: () -> Unit) {
        val c = LocalColors.current
        @Composable
        fun card(content: @Composable ColumnScope.() -> Unit) =
            Column(Modifier.fillMaxWidth().padding(16.dp, 6.dp).glass(18.dp), content = content)
        @Composable
        fun line(text: String, action: () -> Unit) =
            T(text, 17, c.blue, modifier = Modifier.fillMaxWidth().clickable(onClick = action).padding(18.dp, 13.dp))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(12.dp)) {
                Box(Modifier.size(40.dp).glass(20.dp).clickable(onClick = back), contentAlignment = Alignment.Center) { Icon(Glyph.BACK, c.blue, 22) }
            }
            Avatar(person, 96)
            T(person.name, 28, weight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Circle("Send message", c.secondary.copy(alpha = 0.18f), 56, { Repo.message(this@MainActivity, number) }) { Pic(Sym.MESSAGE, c.blue) }
                Circle("Call number", c.secondary.copy(alpha = 0.18f), 56, { Repo.call(this@MainActivity, number) }) { Icon(Glyph.PHONE, c.blue, 24) }
            }
            card {
                (person.numbers.ifEmpty { listOf(number) }).forEach { n ->
                    Column(Modifier.fillMaxWidth().clickable { Repo.call(this@MainActivity, n) }.padding(18.dp, 10.dp)) {
                        T("phone", 13, c.secondary); T(n, 17, c.blue)
                    }
                }
            }
            if (history.isNotEmpty()) card {
                history.take(8).forEach { e ->
                    val kind = when (e.type) { 1 -> "Incoming"; 2 -> "Outgoing"; MISSED -> "Missed"; REJECTED -> "Declined"; else -> "Call" }
                    Row(Modifier.fillMaxWidth().padding(18.dp, 8.dp)) {
                        T(whenText(e.date), 15, modifier = Modifier.weight(1f))
                        T(kind + if (e.seconds > 0) " · " + clock(e.seconds) else "", 15, if (e.type == MISSED) Red else c.secondary)
                    }
                }
            }
            card {
                line("Create or Add to Contact") {
                    launch(Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, number))
                }
                line("Blocked Numbers") {
                    runCatching { startActivity(getSystemService(TelecomManager::class.java).createManageBlockedNumbersIntent()) }
                        .onFailure { toast("Not available on this phone") }
                }
            }
        }
    }
}
