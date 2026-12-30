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

private fun time(t: Long): String {
    fun format(p: String) = java.text.SimpleDateFormat(p, java.util.Locale.getDefault()).format(java.util.Date(t))
    return when {
        DateUtils.isToday(t) -> format("h:mm a")
        DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
        System.currentTimeMillis() - t < 6 * DateUtils.DAY_IN_MILLIS -> format("EEEE")
        else -> format("dd/MM/yy")
    }
}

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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Link("Settings", onClick = onSettings)
            Box(Modifier.clickable(onClick = onNew).padding(12.dp)) { Icon(Glyph.COMPOSE, c.blue, 26) }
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

@Composable
fun Confetti(run: Int) {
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
