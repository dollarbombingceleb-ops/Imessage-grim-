package com.grimsystems.imessage

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.PhoneLookup
import android.provider.Telephony
import android.provider.Telephony.Sms
import android.telephony.SmsManager

data class Msg(val id: Long, val thread: Long, val address: String, val body: String,
               val date: Long, val type: Int, val read: Boolean, val status: Int) {
    val outgoing get() = type != Sms.MESSAGE_TYPE_INBOX
}

data class Contact(val name: String, val photo: Uri?)

class Prefs(c: Context) {
    val p = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    var theme get() = p.getInt("theme", 0); set(v) = p.edit().putInt("theme", v).apply()
    var iosKeyboard get() = p.getBoolean("kb", true); set(v) = p.edit().putBoolean("kb", v).apply()
    var iosStatusBar get() = p.getBoolean("status", true); set(v) = p.edit().putBoolean("status", v).apply()
    var haptics get() = p.getBoolean("haptics", true); set(v) = p.edit().putBoolean("haptics", v).apply()
    var hidePreviews get() = p.getBoolean("hide", false); set(v) = p.edit().putBoolean("hide", v).apply()
    var appLock get() = p.getBoolean("lock", false); set(v) = p.edit().putBoolean("lock", v).apply()
    fun draft(a: String) = p.getString("draft_$a", "") ?: ""
    fun setDraft(a: String, v: String) = p.edit().putString("draft_$a", v).apply()
    fun pinned(t: Long) = p.getBoolean("pin_$t", false)
    fun togglePin(t: Long) = p.edit().putBoolean("pin_$t", !pinned(t)).apply()
    fun muted(t: Long) = p.getBoolean("mute_$t", false)
    fun setMuted(t: Long, v: Boolean) = p.edit().putBoolean("mute_$t", v).apply()
    fun photo(a: String) = p.getString("photo_$a", null)
    fun setPhoto(a: String, v: String?) = p.edit().putString("photo_$a", v).apply()
    fun starred(id: Long) = p.getBoolean("star_$id", false)
    fun toggleStar(id: Long) = p.edit().putBoolean("star_$id", !starred(id)).apply()
    fun reaction(id: Long) = p.getString("react_$id", null)
    fun setReaction(id: Long, v: String?) = p.edit().putString("react_$id", v).apply()
}

object Repo {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Contact>()
    fun clearContacts() = cache.clear()

    fun contact(c: Context, address: String): Contact = cache.getOrPut(address) {
        var result = Contact(address, null)
        if (address.isNotBlank()) runCatching {
            val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            c.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_URI), null, null, null)?.use {
                if (it.moveToFirst()) result = Contact(it.getString(0) ?: address, it.getString(1)?.let(Uri::parse))
            }
        }
        // A photo chosen inside this app wins over the contact's photo.
        Prefs(c).photo(address)?.let { result = result.copy(photo = Uri.parse(it)) }
        result
    }

    fun messages(c: Context, selection: String? = null, args: Array<String>? = null): List<Msg> {
        val cols = arrayOf(Sms._ID, Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.TYPE, Sms.READ, Sms.STATUS)
        val out = ArrayList<Msg>()
        runCatching {
            c.contentResolver.query(Sms.CONTENT_URI, cols, selection, args, "${Sms.DATE} DESC")?.use {
                while (it.moveToNext()) out.add(Msg(it.getLong(0), it.getLong(1), it.getString(2) ?: "",
                    it.getString(3) ?: "", it.getLong(4), it.getInt(5), it.getInt(6) == 1, it.getInt(7)))
            }
        }
        return out
    }

    fun threadId(c: Context, address: String) = Telephony.Threads.getOrCreateThreadId(c, address)
    fun isDefault(c: Context) = Telephony.Sms.getDefaultSmsPackage(c) == c.packageName

    fun markRead(c: Context, thread: Long) {
        if (!isDefault(c)) return
        val v = ContentValues().apply { put(Sms.READ, 1); put(Sms.SEEN, 1) }
        runCatching { c.contentResolver.update(Sms.CONTENT_URI, v, "${Sms.THREAD_ID}=? AND ${Sms.READ}=0", arrayOf("$thread")) }
    }

    fun delete(c: Context, id: Long) {
        runCatching { c.contentResolver.delete(ContentUris.withAppendedId(Sms.CONTENT_URI, id), null, null) }
    }

    fun deleteThread(c: Context, thread: Long) {
        runCatching { c.contentResolver.delete(Sms.CONTENT_URI, "${Sms.THREAD_ID}=?", arrayOf("$thread")) }
    }

    fun setType(c: Context, id: Long, type: Int) {
        val v = ContentValues().apply { put(Sms.TYPE, type) }
        c.contentResolver.update(ContentUris.withAppendedId(Sms.CONTENT_URI, id), v, null, null)
    }

    /** Returns false if nothing was queued. Status changes only when Android reports back. */
    fun send(c: Context, address: String, body: String): Boolean {
        if (!isDefault(c) || address.isBlank() || body.isBlank()) return false
        var id = -1L
        return try {
            val v = ContentValues().apply {
                put(Sms.ADDRESS, address); put(Sms.BODY, body); put(Sms.DATE, System.currentTimeMillis())
                put(Sms.READ, 1); put(Sms.TYPE, Sms.MESSAGE_TYPE_OUTBOX)
                put(Sms.THREAD_ID, threadId(c, address))
            }
            id = ContentUris.parseId(c.contentResolver.insert(Sms.CONTENT_URI, v)!!)
            @Suppress("DEPRECATION") val sms = SmsManager.getDefault()
            val parts = sms.divideMessage(body)
            fun pending(action: String, i: Int) = PendingIntent.getBroadcast(
                c, (id * 100 + i).toInt(),
                Intent(c, ActionReceiver::class.java).setAction(action).putExtra("id", id).putExtra("parts", parts.size),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            sms.sendMultipartTextMessage(address, null, parts,
                ArrayList(parts.indices.map { pending("SENT", it) }),
                ArrayList(parts.indices.map { pending("DELIVERED", it) }))
            true
        } catch (e: Exception) {
            if (id >= 0) runCatching { setType(c, id, Sms.MESSAGE_TYPE_FAILED) }
            false
        }
    }
}
