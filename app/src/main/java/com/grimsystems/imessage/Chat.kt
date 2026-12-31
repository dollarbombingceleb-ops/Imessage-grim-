package com.grimsystems.imessage

import android.provider.Telephony.Sms
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.chrisbanes.haze.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.*
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

class Bubble(private val out: Boolean, private val tail: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { 18.dp.toPx() }
        val t = with(density) { 6.dp.toPx() }
        val left = if (out) 0f else t
        val right = if (out) size.width - t else size.width
        val body = Path().apply {
            addRoundRect(RoundRect(left, 0f, right, size.height, CornerRadius(minOf(r, size.height / 2))))
        }
        if (!tail) return Outline.Generic(body)
        val x = if (out) right else left
        val d = if (out) 1f else -1f
        val tip = Path().apply {
            moveTo(x, size.height - r)
            quadraticTo(x, size.height - t / 2, x + d * t, size.height)
            quadraticTo(x - d * t, size.height, x - d * r * 0.7f, size.height - t)
            close()
        }
        return Outline.Generic(Path.combine(PathOperation.Union, body, tip))
    }
}

private fun stamp(t: Long): AnnotatedString {
    val locale = java.util.Locale.getDefault()
    val day = if (DateUtils.isToday(t)) "Today" else java.text.SimpleDateFormat("EEE d MMM", locale).format(java.util.Date(t))
    val clock = java.text.SimpleDateFormat("h:mm a", locale).format(java.util.Date(t))
    return buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(day) }
        append(" $clock")
    }
}

@Composable
private fun BubbleBody(m: Msg, tail: Boolean, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    Box(Modifier.widthIn(max = 290.dp).clip(Bubble(m.outgoing, tail))
        .background(if (m.outgoing) c.blue else c.incoming).then(modifier)
        .padding(start = if (m.outgoing) 13.dp else 19.dp, end = if (m.outgoing) 19.dp else 13.dp, top = 8.dp, bottom = 8.dp)) {
        T(m.body, color = if (m.outgoing) Color.White else c.text)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun Chat(address: String, all: List<Msg>, prefs: Prefs, initial: String, onBack: () -> Unit,
         onCall: () -> Unit, onForward: (String) -> Unit, onChanged: () -> Unit,
         dictated: String?, onDictated: () -> Unit, onMic: () -> Unit, onInfo: () -> Unit) {
    val c = LocalColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val contact = Repo.contact(context, address)
    val thread = remember(address) { runCatching { Repo.threadId(context, address) }.getOrDefault(-1L) }
    val messages = remember(all, thread) { all.filter { it.thread == thread } }   // newest first
    val words = remember(all) { vocabulary(all.filter { it.outgoing }.take(1000).map { it.body }) }
    val unread = remember(all, thread) { all.count { !it.read && !it.outgoing && it.thread != thread } }
    var field by remember(address) {
        val start = initial.ifEmpty { prefs.draft(address) }
        mutableStateOf(TextFieldValue(start, TextRange(start.length)))
    }
    var typing by remember { mutableStateOf(false) }
    var system by remember { mutableStateOf(false) }          // globe key: use the Android keyboard
    var confetti by remember { mutableIntStateOf(0) }
    var marks by remember { mutableIntStateOf(0) }            // redraws reactions and stars
    var error by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf<Msg?>(null) }    // long-pressed message
    var reply by remember { mutableStateOf<Msg?>(null) }
    var selected by remember { mutableStateOf<Set<Long>?>(null) }
    val list = rememberLazyListState()
    val haze = remember { HazeState() }
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(80.dp) }
    var bottomHeight by remember { mutableStateOf(60.dp) }
    var details by remember { mutableStateOf<Msg?>(null) }
    val away by remember { derivedStateOf { list.firstVisibleItemIndex > 3 } }
    val scope = rememberCoroutineScope()
    val glassStyle = HazeStyle(backgroundColor = c.bg, tints = listOf(HazeTint(c.glass.copy(alpha = 0.62f))),
        blurRadius = 24.dp, noiseFactor = 0f)

    fun update(v: TextFieldValue) { field = v; prefs.setDraft(address, v.text) }
    fun apply(e: Edit) = update(TextFieldValue(e.text, TextRange(e.cursor)))
    fun type(s: String) = apply(insertText(field.text, field.selection.start, field.selection.end, s))
    fun send(party: Boolean) {
        if (field.text.isBlank()) return
        // SMS has no threaded replies, so the quoted line travels inside the text.
        val quote = reply?.let { "> " + it.body.take(60).replace('\n', ' ') + "\n" } ?: ""
        if (Repo.send(context, address, quote + field.text)) {
            update(TextFieldValue("")); reply = null; error = null
            if (party) confetti++
            onChanged()
        } else error = "Not sent. Make Messages your default SMS app and check the number."
    }

    LaunchedEffect(messages.firstOrNull()?.id) {
        list.animateScrollToItem(0)
        Repo.markRead(context, thread)
        Notifier.cancel(context, thread)
    }
    LaunchedEffect(bottomHeight) { if (list.firstVisibleItemIndex <= 1) list.scrollToItem(0) }
    LaunchedEffect(dictated) { if (dictated != null) { type(dictated); onDictated() } }
    LaunchedEffect(system) { if (system) { focus.clearFocus(); delay(80); requester.requestFocus() } }
    BackHandler(typing) { focus.clearFocus() }
    BackHandler(selected != null) { selected = null }
    BackHandler(focused != null) { focused = null }

    Box {
        // Blur needs Android 12; older phones get the dimmed overlay only.
        Box(Modifier.fillMaxSize().then(if (focused != null) Modifier.blur(18.dp) else Modifier)) {
            LazyColumn(Modifier.fillMaxSize().hazeSource(haze).background(c.bg), list, reverseLayout = true,
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = headerHeight + 8.dp, bottom = bottomHeight + 4.dp)) {
                itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                    val older = messages.getOrNull(i + 1)
                    val newer = messages.getOrNull(i - 1)
                    val tail = newer == null || !sameGroup(m.outgoing, m.date, newer.outgoing, newer.date)
                    val reaction = remember(marks, m.id) { prefs.reaction(m.id) }
                    val star = remember(marks, m.id) { prefs.starred(m.id) }
                    fun toggle() { selected = selected?.let { if (m.id in it) it - m.id else it + m.id } }
                    Column(Modifier.fillMaxWidth().animateItem().padding(bottom = if (tail) 8.dp else 2.dp),
                        horizontalAlignment = if (m.outgoing) Alignment.End else Alignment.Start) {
                        if (older == null || m.date - older.date > 900_000)
                            Text(stamp(m.date), c.secondary, Modifier.align(Alignment.CenterHorizontally).padding(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            selected?.let {
                                T(if (m.id in it) "●" else "○", 22, c.blue, modifier = Modifier.clickable { toggle() }.padding(end = 8.dp))
                                if (m.outgoing) Spacer(Modifier.weight(1f))
                            }
                            Box(Modifier.padding(top = if (reaction != null) 16.dp else 0.dp)) {
                                BubbleBody(m, tail, Modifier.combinedClickable(onClick = { toggle() },
                                    onLongClick = { focus.clearFocus(); focused = m }))
                                if (reaction != null) Box(Modifier.align(if (m.outgoing) Alignment.TopStart else Alignment.TopEnd)
                                    .offset(x = if (m.outgoing) (-10).dp else 10.dp, y = (-18).dp)
                                    .size(32.dp).background(c.incoming, CircleShape).border(2.dp, c.bg, CircleShape),
                                    contentAlignment = Alignment.Center) { T(reaction, 15) }
                            }
                        }
                        if (star) T("★ Starred", 11, c.secondary)
                        if (m.type == Sms.MESSAGE_TYPE_FAILED) T("Not Delivered", 12, Color.Red)
                        else if (i == 0 && m.outgoing) T(when {
                            m.type != Sms.MESSAGE_TYPE_SENT -> "Sending…"
                            m.status == Sms.STATUS_COMPLETE -> "Delivered"
                            else -> "Sent"
                        }, 12, c.secondary, FontWeight.SemiBold)
                    }
                }
            }
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().hazeEffect(haze, glassStyle)
                .onSizeChanged { headerHeight = with(density) { it.height.toDp() } }) {
                Row(Modifier.align(Alignment.CenterStart).clickable(onClick = onBack).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyph.BACK, c.blue, 26)
                    if (unread > 0) Box(Modifier.background(c.blue, CircleShape).padding(8.dp, 1.dp)) {
                        T("$unread", 14, Color.White, FontWeight.SemiBold)
                    }
                }
                Column(Modifier.align(Alignment.Center).padding(72.dp, 6.dp).clickable(onClick = onInfo), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(contact, 48)
                    T(contact.name + " ›", 13, lines = 1)
                }
                Box(Modifier.align(Alignment.CenterEnd).clickable(onClick = onCall).padding(16.dp)) { Icon(Glyph.PHONE, c.blue, 26) }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().hazeEffect(haze, glassStyle)
                .onSizeChanged { bottomHeight = with(density) { it.height.toDp() } }) {
            error?.let { T(it, 13, Color.Red, modifier = Modifier.padding(12.dp, 4.dp)) }
            val chosen = selected
            if (chosen != null) Row(Modifier.fillMaxWidth().glass(), horizontalArrangement = Arrangement.SpaceBetween) {
                Link("Delete (${chosen.size})") { chosen.forEach { Repo.delete(context, it) }; selected = null; onChanged() }
                Link("Copy") {
                    clipboard.setText(AnnotatedString(messages.filter { it.id in chosen }.reversed().joinToString("\n") { it.body }))
                    selected = null
                }
                Link("Cancel") { selected = null }
            } else {
                reply?.let {
                    Row(Modifier.fillMaxWidth().glass(), verticalAlignment = Alignment.CenterVertically) {
                        T("Replying to: ${it.body}", 13, c.secondary, modifier = Modifier.weight(1f).padding(start = 14.dp), lines = 1)
                        Link("✕") { reply = null }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(10.dp, 8.dp).border(1.dp, c.line, RoundedCornerShape(22.dp)),
                    verticalAlignment = Alignment.Bottom) {
                    // Holding back the session stops the system keyboard opening for this field only.
                    InterceptPlatformTextInput({ request, next ->
                        if (prefs.iosKeyboard && !system) awaitCancellation() else next.startInputMethod(request)
                    }) {
                        BasicTextField(field, { update(it) }, maxLines = 5,
                            textStyle = TextStyle(color = c.text, fontSize = 17.sp), cursorBrush = SolidColor(c.blue),
                            modifier = Modifier.weight(1f).focusRequester(requester).onFocusChanged { typing = it.isFocused }
                                .padding(16.dp, 9.dp),
                            decorationBox = { inner -> Box { if (field.text.isEmpty()) T("Text Message", color = c.secondary); inner() } })
                    }
                    if (field.text.isBlank()) Box(Modifier.clickable(onClick = onMic).padding(10.dp, 9.dp)) {
                        Icon(Glyph.MIC, c.secondary, 22)
                    } else Box(Modifier.padding(4.dp).size(32.dp).clip(CircleShape).background(c.blue)
                        .combinedClickable(onClick = { send(false) }, onLongClick = { send(true) }),
                        contentAlignment = Alignment.Center) {
                        Icon(Glyph.SEND, Color.White, 22, Modifier.semantics { contentDescription = "Send" })
                    }
                }
            }
            if (prefs.iosKeyboard && typing && !system && selected == null) {
                val before = field.text.take(field.selection.min)
                IosKeyboard(shouldCapitalise(before), prefs.haptics, suggest(before, words),
                    onSuggestion = { word ->
                        val start = field.selection.min - currentWord(before).length
                        apply(insertText(field.text, start, field.selection.max, "$word "))
                    },
                    onText = { type(it) },
                    onDelete = { apply(backspace(field.text, field.selection.start, field.selection.end)) },
                    onGlobe = { system = true }, onMic = onMic)
            }
            }
            if (away) Box(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = bottomHeight + 10.dp).size(38.dp)
                .glass(19.dp).clickable { scope.launch { list.animateScrollToItem(0) } }, contentAlignment = Alignment.Center) {
                T("↓", 20, c.blue, FontWeight.Bold)
            }
        }

        focused?.let { m ->
            fun close() { focused = null }
            val side = if (m.outgoing) Alignment.End else Alignment.Start
            Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (c == Dark) 0.55f else 0.25f))
                .clickable { close() }.padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = side) {
                Row(Modifier.glass(30.dp).horizontalScroll(rememberScrollState()).padding(6.dp)) {
                    listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "👎", "❓").forEach { e ->
                        T(e, 28, modifier = Modifier.clickable {
                            prefs.setReaction(m.id, if (prefs.reaction(m.id) == e) null else e); marks++; close()
                        }.padding(7.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) { BubbleBody(m, true) }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.width(250.dp).glass(18.dp)) {
                    @Composable
                    fun item(label: String, color: Color = c.text, action: () -> Unit) =
                        T(label, 17, color, modifier = Modifier.fillMaxWidth().clickable { close(); action() }.padding(20.dp, 12.dp))
                    item("Reply") { reply = m }
                    item("Forward") { onForward(m.body) }
                    item("Info") { details = m }
                    android.util.Patterns.WEB_URL.toRegex().find(m.body)?.value?.let { url ->
                        item("Open Link") {
                            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(if ("://" in url) url else "https://$url"))) }
                        }
                    }
                    item("Copy") { clipboard.setText(AnnotatedString(m.body)) }
                    item(if (prefs.starred(m.id)) "Unstar" else "Star") { prefs.toggleStar(m.id); marks++ }
                    item("Delete", Color(0xFFFF453A)) { Repo.delete(context, m.id); onChanged() }
                    HorizontalDivider(Modifier.padding(horizontal = 18.dp), 0.5.dp, c.line)
                    item("More…") { selected = setOf(m.id) }
                }
                T("Reactions and stars stay on this phone", 12, Color.White, modifier = Modifier.padding(8.dp))
            }
        }
        if (confetti > 0) Confetti(confetti)
        details?.let { m ->
            val full = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(m.date))
            val state = when {
                !m.outgoing -> "Received"
                m.type == Sms.MESSAGE_TYPE_FAILED -> "Not delivered"
                m.status == Sms.STATUS_COMPLETE -> "Delivered"
                m.type == Sms.MESSAGE_TYPE_SENT -> "Sent, no delivery report"
                else -> "Sending"
            }
            AlertDialog(onDismissRequest = { details = null }, title = { androidx.compose.material3.Text("Message Details") },
                text = { androidx.compose.material3.Text("$state\n$full\n${m.body.length} characters") },
                confirmButton = { TextButton({ details = null }) { androidx.compose.material3.Text("OK") } })
        }
    }
}

@Composable
private fun Text(value: AnnotatedString, color: Color, modifier: Modifier) =
    androidx.compose.material3.Text(value, modifier, color = color, fontSize = 12.sp)
