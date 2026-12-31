package com.grimsystems.imessage

import android.app.*
import android.content.*
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.provider.Telephony.Sms
import android.telephony.SmsMessage

object Notifier {
    private const val CHANNEL = "messages"

    private fun manager(c: Context): NotificationManager {
        val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CHANNEL, "Messages", NotificationManager.IMPORTANCE_HIGH)
            .apply { enableVibration(true) })
        return m
    }

    fun show(c: Context, address: String, thread: Long, body: String) {
        val prefs = Prefs(c)
        val private = prefs.hidePreviews || prefs.appLock
        val open = PendingIntent.getActivity(c, thread.toInt(),
            Intent(c, MainActivity::class.java).setAction("open_$thread").putExtra("address", address),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(name: String, mutable: Boolean) = PendingIntent.getBroadcast(c, thread.toInt(),
            Intent(c, ActionReceiver::class.java).setAction(name).putExtra("address", address).putExtra("thread", thread),
            PendingIntent.FLAG_UPDATE_CURRENT or when {
                !mutable -> PendingIntent.FLAG_IMMUTABLE
                Build.VERSION.SDK_INT >= 31 -> PendingIntent.FLAG_MUTABLE
                else -> 0
            })
        val icon = Icon.createWithResource(c, R.drawable.ic_bubble)
        val reply = Notification.Action.Builder(icon, "Reply", action("REPLY", true))
            .addRemoteInput(RemoteInput.Builder("reply").setLabel("Message").build()).build()
        val read = Notification.Action.Builder(icon, "Mark as Read", action("READ", false)).build()
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_bubble)
            .setContentTitle(if (private) "Messages" else Repo.contact(c, address).name)
            .setContentText(if (private) "New message" else body)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open).setAutoCancel(true)
            .addAction(reply).addAction(read).build()
        runCatching { manager(c).notify(thread.toInt(), n) }
    }

    fun warn(c: Context, text: String) {
        val n = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_bubble)
            .setContentTitle("Messages").setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).build()
        runCatching { manager(c).notify(-1, n) }
    }

    fun cancel(c: Context, thread: Long) = manager(c).cancel(thread.toInt())
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        val address = parts.firstOrNull()?.originatingAddress ?: return
        val body = parts.joinToString("") { it.messageBody ?: "" }
        val thread = Repo.threadId(c, address)
        c.contentResolver.insert(Sms.Inbox.CONTENT_URI, ContentValues().apply {
            put(Sms.ADDRESS, address); put(Sms.BODY, body); put(Sms.DATE, System.currentTimeMillis())
            put(Sms.READ, 0); put(Sms.SEEN, 0); put(Sms.THREAD_ID, thread)
        })
        if (!Prefs(c).muted(thread)) Notifier.show(c, address, thread, body)
    }
}

/** MMS download is not implemented yet. Tell the user instead of dropping it silently. */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) =
        Notifier.warn(c, "A picture or group message (MMS) arrived, but this version cannot download it. Switch back to your previous messaging app.")
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val thread = i.getLongExtra("thread", -1)
        val id = i.getLongExtra("id", -1)
        val parts = i.getIntExtra("parts", 1)
        val prefs = Prefs(c)
        fun allParts(key: String): Boolean {
            val n = prefs.p.getInt(key, 0) + 1
            prefs.p.edit().putInt(key, n).commit()
            return n == parts
        }
        when (i.action) {
            "SENT" -> if (resultCode != Activity.RESULT_OK) {
                runCatching { Repo.setType(c, id, Sms.MESSAGE_TYPE_FAILED) }
            } else if (allParts("sent_$id")) {
                val failed = Repo.messages(c, "${Sms._ID}=?", arrayOf("$id")).any { it.type == Sms.MESSAGE_TYPE_FAILED }
                if (!failed) runCatching { Repo.setType(c, id, Sms.MESSAGE_TYPE_SENT) }
            }
            "DELIVERED" -> {
                val pdu = i.getByteArrayExtra("pdu") ?: return
                val report = SmsMessage.createFromPdu(pdu, i.getStringExtra("format")) ?: return
                if (report.status == 0 && allParts("dlv_$id")) {
                    val v = ContentValues().apply { put(Sms.STATUS, Sms.STATUS_COMPLETE) }
                    runCatching { c.contentResolver.update(ContentUris.withAppendedId(Sms.CONTENT_URI, id), v, null, null) }
                }
            }
            "REPLY" -> {
                val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("reply")?.toString() ?: return
                val address = i.getStringExtra("address") ?: return
                if (Repo.send(c, address, text)) {
                    Repo.markRead(c, thread); Notifier.cancel(c, thread)
                } else Notifier.warn(c, "Your reply was not sent. Open Messages and try again.")
            }
            "READ" -> { Repo.markRead(c, thread); Notifier.cancel(c, thread) }
        }
    }
}

class RespondService : Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val address = i?.data?.schemeSpecificPart?.substringBefore('?')
        val text = i?.getStringExtra(Intent.EXTRA_TEXT)
        if (address != null && text != null) Repo.send(this, address, text)
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
