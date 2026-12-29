package com.grimsystems.imessage

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.*
import android.provider.Telephony.Sms
import android.text.format.DateUtils
import kotlinx.coroutines.awaitCancellation

private fun time(t: Long) = DateUtils.getRelativeTimeSpanString(t).toString()

@Composable
fun Avatar(contact: Contact, size: Int) {
    val context = LocalContext.current
    val image = remember(contact.photo) {
        contact.photo?.let { uri ->
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()
        }
    }
    Box(Modifier.size(size.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFFA5ABB8), Color(0xFF858A96)))),
        contentAlignment = Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else T(contact.name.firstOrNull { it.isLetter() }?.uppercase() ?: "#", size / 2, Color.White, FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationList(all: List<Msg>, prefs: Prefs, onOpen: (String) -> Unit, onNew: () -> Unit,
                     onSettings: () -> Unit, onChanged: () -> Unit) {
    val c = LocalColors.current
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var pinVersion by remember { mutableIntStateOf(0) }
    var doomed by remember { mutableStateOf<Msg?>(null) }
    val threads = remember(all, query, pinVersion) {
        val hits = if (query.isBlank()) all else all.filter {
            it.body.contains(query, true) || it.address.contains(query) ||
                Repo.contact(context, it.address).name.contains(query, true)
        }
        hits.distinctBy { it.thread }.sortedByDescending { prefs.pinned(it.thread) }
    }
    val unread = remember(all) { all.filter { !it.read && !it.outgoing }.map { it.thread }.toSet() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Link("Settings", onClick = onSettings)
            Link("✎", 24, onNew)
        }
        T("Messages", 34, weight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
        BasicTextField(query, { query = it }, singleLine = true,
            textStyle = TextStyle(color = c.text, fontSize = 17.sp), cursorBrush = SolidColor(c.blue),
            modifier = Modifier.padding(16.dp, 8.dp).fillMaxWidth().background(c.incoming, RoundedCornerShape(10.dp)).padding(12.dp, 9.dp),
            decorationBox = { inner -> Box { if (query.isEmpty()) T("Search", color = c.secondary); inner() } })
        if (threads.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            T(if (query.isBlank()) "No Messages" else "No Results", 20, c.secondary)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(threads, key = { it.thread }) { m ->
                val contact = Repo.contact(context, m.address)
                var menu by remember { mutableStateOf(false) }
                var drag by remember { mutableFloatStateOf(0f) }
                Box(Modifier.pointerInput(m.thread) {
                    detectHorizontalDragGestures(onDragStart = { drag = 0f },
                        onDragEnd = { if (drag < -120f) doomed = m else if (drag > 120f) { prefs.togglePin(m.thread); pinVersion++ } },
                        onHorizontalDrag = { _, d -> drag += d })
                }) {
                    Row(Modifier.fillMaxWidth().combinedClickable(onClick = { onOpen(m.address) }, onLongClick = { menu = true })
                        .padding(8.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (m.thread in unread) c.blue else Color.Transparent))
                        Spacer(Modifier.width(6.dp))
                        Avatar(contact, 45)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Row {
                                T((if (prefs.pinned(m.thread)) "📌 " else "") + contact.name, weight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f), lines = 1)
                                T(time(m.date) + " ›", 14, c.secondary)
                            }
                            T(m.body, 15, c.secondary, lines = 2)
                        }
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(if (prefs.pinned(m.thread)) "Unpin" else "Pin") },
                            { prefs.togglePin(m.thread); pinVersion++; menu = false })
                        DropdownMenuItem({ Text("Delete") }, { doomed = m; menu = false })
                    }
                }
                HorizontalDivider(Modifier.padding(start = 72.dp), 0.5.dp, c.line)
            }
        }
    }
    doomed?.let { m ->
        AlertDialog(onDismissRequest = { doomed = null },
            title = { Text("Delete conversation?") }, text = { Text("This removes it from this phone.") },
            confirmButton = { TextButton({ Repo.deleteThread(context, m.thread); doomed = null; onChanged() }) { Text("Delete", color = Color.Red) } },
            dismissButton = { TextButton({ doomed = null }) { Text("Cancel") } })
    }
}

class Bubble(private val out: Boolean, private val tail: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { 18.dp.toPx() }
        val t = with(density) { 6.dp.toPx() }
        val left = if (out) 0f else t
        val right = if (out) size.width - t else size.width
        val body = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(left, 0f, right, size.height,
                androidx.compose.ui.geometry.CornerRadius(minOf(r, size.height / 2))))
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

@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Chat(address: String, all: List<Msg>, prefs: Prefs, initial: String, onBack: () -> Unit,
         onCall: () -> Unit, onForward: (String) -> Unit, onChanged: () -> Unit) {
    val c = LocalColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val contact = Repo.contact(context, address)
    val thread = remember(address) { runCatching { Repo.threadId(context, address) }.getOrDefault(-1L) }
    val messages = remember(all, thread) { all.filter { it.thread == thread } }   // newest first
    var field by remember(address) {
        val start = initial.ifEmpty { prefs.draft(address) }
        mutableStateOf(TextFieldValue(start, TextRange(start.length)))
    }
    var typing by remember { mutableStateOf(false) }
    var confetti by remember { mutableIntStateOf(0) }
    var reactions by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()

    LaunchedEffect(messages.firstOrNull()?.id) {
        list.animateScrollToItem(0)
        Repo.markRead(context, thread)
        Notifier.cancel(context, thread)
    }
    fun update(v: TextFieldValue) { field = v; prefs.setDraft(address, v.text) }
    fun send(party: Boolean) {
        if (field.text.isBlank()) return
        if (Repo.send(context, address, field.text)) {
            update(TextFieldValue("")); error = null
            if (party) confetti++
            onChanged()
        } else error = "Not sent. Make Messages your default SMS app and check the number."
    }
    androidx.activity.compose.BackHandler(typing) { focus.clearFocus() }

    Box {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().glass(), verticalAlignment = Alignment.CenterVertically) {
                Link("‹", 34, onBack)
                Column(Modifier.weight(1f).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(contact, 40)
                    T(contact.name, 13, lines = 1)
                }
                Link("✆", 26, onCall)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, reverseLayout = true,
                contentPadding = PaddingValues(10.dp)) {
                itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                    val older = messages.getOrNull(i + 1)
                    val newer = messages.getOrNull(i - 1)
                    val tail = newer == null || !sameGroup(m.outgoing, m.date, newer.outgoing, newer.date)
                    var menu by remember { mutableStateOf(false) }
                    val reaction = remember(reactions, m.id) { prefs.reaction(m.id) }
                    Column(Modifier.fillMaxWidth().animateItem().padding(bottom = if (tail) 8.dp else 2.dp),
                        horizontalAlignment = if (m.outgoing) Alignment.End else Alignment.Start) {
                        if (older == null || m.date - older.date > 900_000)
                            T(time(m.date), 12, c.secondary, modifier = Modifier.align(Alignment.CenterHorizontally).padding(8.dp))
                        Box {
                            Box(Modifier.widthIn(max = 290.dp).clip(Bubble(m.outgoing, tail))
                                .background(if (m.outgoing) c.blue else c.incoming)
                                .combinedClickable(onClick = {}, onLongClick = { menu = true })
                                .padding(start = if (m.outgoing) 13.dp else 19.dp, end = if (m.outgoing) 19.dp else 13.dp, top = 8.dp, bottom = 8.dp)) {
                                T(m.body, color = if (m.outgoing) Color.White else c.text)
                            }
                            DropdownMenu(menu, { menu = false }) {
                                Row { listOf("❤️", "👍", "👎", "😂", "‼️", "❓").forEach { e ->
                                    T(e, 22, modifier = Modifier.clickable {
                                        prefs.setReaction(m.id, if (reaction == e) null else e); reactions++; menu = false
                                    }.padding(7.dp))
                                } }
                                DropdownMenuItem({ Text("Copy") }, { clipboard.setText(androidx.compose.ui.text.AnnotatedString(m.body)); menu = false })
                                DropdownMenuItem({ Text("Forward") }, { menu = false; onForward(m.body) })
                                DropdownMenuItem({ Text("Delete") }, { menu = false; Repo.delete(context, m.id); onChanged() })
                            }
                        }
                        if (reaction != null) T("$reaction  only on this phone", 12, c.secondary)
                        if (m.type == Sms.MESSAGE_TYPE_FAILED) T("Not Delivered", 12, Color.Red)
                        else if (i == 0 && m.outgoing) T(when {
                            m.type != Sms.MESSAGE_TYPE_SENT -> "Sending…"
                            m.status == Sms.STATUS_COMPLETE -> "Delivered"
                            else -> "Sent"
                        }, 12, c.secondary)
                    }
                }
            }
            error?.let { T(it, 13, Color.Red, modifier = Modifier.padding(12.dp, 4.dp)) }
            Row(Modifier.fillMaxWidth().glass().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                val input = @Composable {
                    BasicTextField(field, { update(it) }, maxLines = 5,
                        textStyle = TextStyle(color = c.text, fontSize = 17.sp), cursorBrush = SolidColor(c.blue),
                        modifier = Modifier.weight(1f).onFocusChanged { typing = it.isFocused }
                            .border(1.dp, c.line, RoundedCornerShape(20.dp)).padding(14.dp, 9.dp),
                        decorationBox = { inner -> Box { if (field.text.isEmpty()) T("Text Message", color = c.secondary); inner() } })
                }
                // Holding back the session stops the system keyboard opening for this field only.
                if (prefs.iosKeyboard) InterceptPlatformTextInput({ _, _ -> awaitCancellation() }) { input() } else input()
                if (field.text.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(38.dp).clip(CircleShape).background(c.blue)
                        .combinedClickable(onClick = { send(false) }, onLongClick = { send(true) }),
                        contentAlignment = Alignment.Center) { T("↑", 22, Color.White, FontWeight.Bold) }
                }
            }
            if (prefs.iosKeyboard && typing) {
                val before = field.text.take(field.selection.min)
                fun apply(e: Edit) = update(TextFieldValue(e.text, TextRange(e.cursor)))
                IosKeyboard(shouldCapitalise(before), prefs.haptics,
                    onText = { apply(insertText(field.text, field.selection.start, field.selection.end, it)) },
                    onDelete = { apply(backspace(field.text, field.selection.start, field.selection.end)) })
            }
        }
        if (confetti > 0) Confetti(confetti)
    }
}

@Composable
private fun Confetti(run: Int) {
    val progress = remember(run) { Animatable(0f) }
    LaunchedEffect(run) { progress.animateTo(1f, tween(2500, easing = LinearEasing)) }
    if (progress.value >= 1f) return
    val colors = listOf(Color.Red, Color.Yellow, Color.Cyan, Color.Magenta, Color(0xFF0A84FF), Color(0xFFFF9500))
    Canvas(Modifier.fillMaxSize()) {
        val random = kotlin.random.Random(run)
        repeat(140) { i ->
            val x = random.nextFloat() * size.width
            val speed = 1f + random.nextFloat()
            val y = -random.nextFloat() * size.height * 0.5f + progress.value * speed * size.height * 1.3f
            drawRect(colors[i % colors.size], Offset(x, y), Size(14f, 8f + random.nextFloat() * 14f))
        }
    }
}
