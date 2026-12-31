package com.grimsystems.imessage

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
fun ContactInfo(address: String, prefs: Prefs, onBack: () -> Unit, onDeleted: () -> Unit, onChanged: () -> Unit) {
    val c = LocalColors.current
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val contact = remember(tick) { Repo.contact(context, address) }
    val thread = remember(address) { runCatching { Repo.threadId(context, address) }.getOrDefault(-1L) }
    var confirm by remember { mutableStateOf(false) }
    fun blockedNow() = runCatching { BlockedNumberContract.isBlocked(context, address) }.getOrDefault(false)
    var blocked by remember { mutableStateOf(blockedNow()) }
    fun refresh() { Repo.clearContacts(); tick++; onChanged() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runCatching {
            val file = java.io.File(context.filesDir, "photo_${address.hashCode()}_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)!!.use { input ->
                // Shrink on the way in, to keep memory use low.
                val bytes = input.readBytes()
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val options = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 512)
                }
                val image = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)!!
                file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
            }
            prefs.setPhoto(address, Uri.fromFile(file).toString()); refresh()
        }
    }
    fun start(i: Intent) { runCatching { context.startActivity(i) } }

    @Composable
    fun card(content: @Composable ColumnScope.() -> Unit) =
        Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp).glass(24.dp), content = content)

    @Composable
    fun line(text: String, color: Color = c.blue, action: () -> Unit) =
        T(text, 17, color, modifier = Modifier.fillMaxWidth().clickable(onClick = action).padding(18.dp, 13.dp))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(12.dp)) {
            Box(Modifier.size(40.dp).glass(20.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Glyph.BACK, c.blue, 22)
            }
        }
        Avatar(contact, 100)
        T(contact.name, 28, weight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 8.dp))
        Box(Modifier.size(58.dp).glass(29.dp).clickable { val dial = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", address, null)).putExtra("confirm", true)
            runCatching { context.startActivity(Intent(dial).setPackage("com.grimsystems.phone")) }.onFailure { start(dial) } },
            contentAlignment = Alignment.Center) { Icon(Glyph.PHONE, c.blue, 26) }
        card {
            Column(Modifier.padding(18.dp, 10.dp)) { T("phone", 13, c.secondary); T(address) }
        }
        card {
            line("Create or Add to Contact") {
                start(Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                    .putExtra(ContactsContract.Intents.Insert.PHONE, address))
            }
            HorizontalDivider(Modifier.padding(start = 18.dp), 0.5.dp, c.line)
            line("Choose Photo") { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            if (prefs.photo(address) != null) line("Remove Photo") { prefs.setPhoto(address, null); refresh() }
        }
        card {
            var muted by remember { mutableStateOf(prefs.muted(thread)) }
            var pinned by remember { mutableStateOf(prefs.pinned(thread)) }
            val green = SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White)
            Row(Modifier.fillMaxWidth().padding(18.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                T("Hide Alerts", modifier = Modifier.weight(1f))
                Switch(muted, { muted = it; prefs.setMuted(thread, it); onChanged() }, colors = green)
            }
            Row(Modifier.fillMaxWidth().padding(18.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                T("Pin Conversation", modifier = Modifier.weight(1f))
                Switch(pinned, { pinned = it; prefs.togglePin(thread); onChanged() }, colors = green)
            }
        }
        card {
            // Android lets the default SMS app manage the phone's own block list.
            line(if (blocked) "Unblock Contact" else "Block Contact", Color(0xFFFF453A)) {
                runCatching {
                    if (blocked) BlockedNumberContract.unblock(context, address)
                    else context.contentResolver.insert(BlockedNumbers.CONTENT_URI,
                        ContentValues().apply { put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, address) })
                }.onFailure {
                    android.widget.Toast.makeText(context, "Make Messages your default SMS app first", android.widget.Toast.LENGTH_SHORT).show()
                }
                blocked = blockedNow()
            }
            HorizontalDivider(Modifier.padding(start = 18.dp), 0.5.dp, c.line)
            line(if (confirm) "Tap again to delete the conversation" else "Delete Conversation", Color(0xFFFF453A)) {
                if (confirm) { Repo.deleteThread(context, thread); onDeleted() } else confirm = true
            }
        }
    }
}
