package com.grimsystems.imessage

import android.Manifest
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.*
import android.provider.ContactsContract
import android.provider.Telephony
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private var screen by mutableStateOf("list")     // list, new, chat, settings
    private var address by mutableStateOf("")
    private var initial by mutableStateOf("")
    private var number by mutableStateOf("")
    private var version by mutableIntStateOf(0)
    private var unlocked by mutableStateOf(false)
    private var authenticating = false
    private var dictated by mutableStateOf<String?>(null)
    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        dictated = it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
    }

    private fun dictate() {
        runCatching {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
        }.onFailure { Toast.makeText(this, "Voice typing is not available on this phone", Toast.LENGTH_SHORT).show() }
    }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { version++ }
    }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Repo.clearContacts(); watch(); version++
    }
    private val role = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { askPermissions(); version++ }
    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.data?.let { uri ->
            contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
                if (it.moveToFirst()) number = it.getString(0)
            }
        }
    }
    private val unlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        authenticating = false
        if (it.resultCode == RESULT_OK) unlocked = true
    }

    private fun askPermissions() = permissions.launch(buildList {
        add(Manifest.permission.READ_SMS); add(Manifest.permission.SEND_SMS)
        add(Manifest.permission.RECEIVE_SMS); add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray())

    private fun watch() {
        contentResolver.unregisterContentObserver(observer)
        runCatching { contentResolver.registerContentObserver(Uri.parse("content://mms-sms/"), true, observer) }
    }

    private fun becomeDefault() {
        if (Build.VERSION.SDK_INT >= 29) {
            val manager = getSystemService(RoleManager::class.java)
            if (manager.isRoleAvailable(RoleManager.ROLE_SMS)) role.launch(manager.createRequestRoleIntent(RoleManager.ROLE_SMS))
        } else role.launch(Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
            .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName))
    }

    @Suppress("DEPRECATION")
    private fun authenticate() {
        val intent = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Messages", "Unlock Messages")
        if (intent == null) unlocked = true else { authenticating = true; unlock.launch(intent) }
    }

    /** Opens our Phone app if it is installed, otherwise whatever dialer the phone has. */
    private fun callVia(number: String) {
        val dial = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).putExtra("confirm", true)
        runCatching { startActivity(Intent(dial).setPackage("com.grimsystems.phone")) }
            .onFailure { runCatching { startActivity(dial) } }
    }

    private fun handle(i: Intent) {
        val data = i.data?.takeIf { it.scheme in listOf("sms", "smsto", "mms", "mmsto") }
        val target = i.getStringExtra("address") ?: data?.schemeSpecificPart?.substringBefore('?')
        val body = i.getStringExtra("sms_body") ?: i.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        if (!target.isNullOrBlank()) { address = target; initial = body; screen = "chat" }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    override fun onResume() { super.onResume(); Repo.clearContacts(); version++ }
    override fun onStop() { super.onStop(); if (!authenticating) unlocked = false }
    override fun onDestroy() { contentResolver.unregisterContentObserver(observer); super.onDestroy() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = Prefs(this)
        if (savedInstanceState == null) handle(intent)
        watch()
        setContent { App() }
    }

    @Composable
    private fun App() {
        var settingsVersion by remember { mutableIntStateOf(0) }
        @Suppress("UNUSED_EXPRESSION") settingsVersion
        val dark = when (prefs.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
        SideEffect {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (prefs.iosStatusBar) hide(WindowInsetsCompat.Type.statusBars())
                else show(WindowInsetsCompat.Type.statusBars())
                isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
            }
        }
        val colors = if (dark) Dark else Light
        CompositionLocalProvider(LocalColors provides colors) {
            MaterialTheme(if (dark) darkColorScheme(primary = colors.blue) else lightColorScheme(primary = colors.blue)) {
                Column(Modifier.fillMaxSize().background(colors.bg)) {
                  val bar = prefs.iosStatusBar
                  if (bar) IosStatusBar()
                  Box(Modifier.weight(1f).fillMaxWidth().then(
                      if (bar) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                      else Modifier.safeDrawingPadding())) {
                    if (prefs.appLock && !unlocked) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Link("Unlock Messages", 20) { authenticate() }
                    } else Content { settingsVersion++ }
                  }
                }
            }
        }
    }

    @Composable
    private fun Content(settingsChanged: () -> Unit) {
        val loaded by produceState<List<Msg>?>(null, version) {
            value = withContext(Dispatchers.IO) {
                Repo.messages(this@MainActivity).onEach { Repo.contact(this@MainActivity, it.address) }
            }
        }
        val all = loaded ?: emptyList()
        BackHandler(screen != "list") { screen = if (screen == "info") "chat" else "list" }
        Column {
            if (screen == "list" && version >= 0 && !Repo.isDefault(this@MainActivity))
                Link("Set as default SMS app to send and receive. Note: picture and group MMS are not supported yet.", 14) { becomeDefault() }
            AnimatedContent(screen, transitionSpec = {
                val forward = targetState != "list"
                slideInHorizontally { if (forward) it else -it / 3 } togetherWith slideOutHorizontally { if (forward) -it / 3 else it }
            }, label = "nav") { s ->
                when (s) {
                    "chat" -> Chat(address, all, prefs, initial, { screen = "list" },
                        { callVia(address) },
                        { initial = it; number = ""; screen = "new" }, { version++ },
                        dictated, { dictated = null }, { dictate() }, { screen = "info" })
                    "info" -> ContactInfo(address, prefs, { screen = "chat" }, { screen = "list"; version++ }, { version++ })
                    "new" -> NewMessage()
                    "settings" -> Settings(settingsChanged)
                    else -> ConversationList(all, loaded == null, prefs, { address = it; initial = ""; screen = "chat" },
                        { initial = ""; number = ""; screen = "new" }, { screen = "settings" }, { version++ })
                }
            }
        }
    }

    private fun startSafely(i: Intent) { runCatching { startActivity(i) } }

    @Composable
    private fun NewMessage() {
        val c = LocalColors.current
        Column(Modifier.fillMaxSize()) {
            Link("Cancel") { screen = "list" }
            T("New Message", 28, weight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
            BasicTextField(number, { number = it }, singleLine = true,
                textStyle = TextStyle(color = c.text, fontSize = 20.sp), cursorBrush = SolidColor(c.blue),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                decorationBox = { inner -> Box { if (number.isEmpty()) T("To: phone number", 20, c.secondary); inner() } })
            HorizontalDivider(color = c.line)
            Link("Choose from Contacts") {
                picker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
            }
            if (number.count { it.isDigit() } >= 3) Link("Continue") { address = number.trim(); screen = "chat" }
        }
    }

    @Composable
    private fun Settings(changed: () -> Unit) {
        var tick by remember { mutableIntStateOf(0) }
        key(tick) {
            fun done() { tick++; changed() }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Link("‹ Messages") { screen = "list" }
                T("Settings", 34, weight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                @Composable
                fun group(title: String, content: @Composable ColumnScope.() -> Unit) {
                    T(title, 13, LocalColors.current.secondary, modifier = Modifier.padding(start = 32.dp, top = 10.dp))
                    Column(Modifier.fillMaxWidth().padding(16.dp, 6.dp).glass(24.dp), content = content)
                }
                @Composable
                fun row(label: String, value: String = "›", action: () -> Unit) =
                    Row(Modifier.fillMaxWidth().clickable(onClick = action).padding(18.dp, 14.dp)) {
                        T(label, modifier = Modifier.weight(1f))
                        T(value, color = LocalColors.current.secondary)
                    }
                @Composable
                fun toggle(label: String, on: Boolean, set: (Boolean) -> Unit) =
                    Row(Modifier.fillMaxWidth().padding(18.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(label, modifier = Modifier.weight(1f))
                        Switch(on, { set(it); done() }, colors = SwitchDefaults.colors(
                            checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White))
                    }
                group("APPEARANCE") {
                    row("Appearance", listOf("Automatic", "Light", "Dark")[prefs.theme]) { prefs.theme = (prefs.theme + 1) % 3; done() }
                    toggle("iPhone-style status bar", prefs.iosStatusBar) { prefs.iosStatusBar = it }
                }
                group("KEYBOARD") {
                    toggle("iPhone-style keyboard", prefs.iosKeyboard) { prefs.iosKeyboard = it }
                    toggle("Keyboard haptics", prefs.haptics) { prefs.haptics = it }
                    row("Use it in other apps") { startSafely(Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                    row("Choose keyboard") {
                        getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker()
                    }
                }
                group("NOTIFICATIONS AND PRIVACY") {
                    toggle("Hide previews", prefs.hidePreviews) { prefs.hidePreviews = it }
                    toggle("App lock (screen lock)", prefs.appLock) { prefs.appLock = it; unlocked = true }
                    row("Sounds and vibration") {
                        startSafely(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                    }
                    row("Grant permissions") { askPermissions() }
                }
                T("SMS permission sends, receives and shows texts. Contacts adds names and photos. Notifications alerts you. This app has no internet permission.",
                    13, LocalColors.current.secondary, modifier = Modifier.padding(32.dp, 8.dp))
                T("Messages 0.4. Sends standard SMS and is not connected to Apple's iMessage network. Long-press Send for confetti.",
                    13, LocalColors.current.secondary, modifier = Modifier.padding(32.dp, 8.dp))
            }
        }
    }
}
