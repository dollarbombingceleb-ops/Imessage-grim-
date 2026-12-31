package com.grimsystems.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.Person as CompatPerson

/** What the call screen shows. [tick] changes whenever any call changes. */
object Calls {
    var service: CallService? = null
    var tick by mutableIntStateOf(0)
    var audio by mutableStateOf<CallAudioState?>(null)

    @Suppress("DEPRECATION")
    fun state(c: Call): Int = if (Build.VERSION.SDK_INT >= 31) c.details.state else c.state
    fun all(): List<Call> = service?.calls?.filter { state(it) != Call.STATE_DISCONNECTED && it.parent == null } ?: emptyList()
    /** A ringing call comes first, then the one being talked on. */
    fun main(): Call? = all().let { list ->
        list.firstOrNull { state(it) == Call.STATE_RINGING }
            ?: list.firstOrNull { state(it) != Call.STATE_HOLDING } ?: list.firstOrNull()
    }
    fun number(c: Call): String = c.details.handle?.schemeSpecificPart ?: ""
    fun answer() = all().firstOrNull { state(it) == Call.STATE_RINGING }?.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
    fun decline() = all().firstOrNull { state(it) == Call.STATE_RINGING }?.reject(false, null)
}

class CallService : InCallService() {
    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = changed()
        override fun onDetailsChanged(call: Call, details: Call.Details) = changed()
        override fun onConferenceableCallsChanged(call: Call, list: MutableList<Call>) = changed()
    }

    override fun onCallAdded(call: Call) {
        Calls.service = this
        call.registerCallback(callback)
        changed()
        // A new incoming call is announced by the notification; anything else opens the call screen.
        if (Calls.state(call) != Call.STATE_RINGING) runCatching {
            startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun onCallRemoved(call: Call) { call.unregisterCallback(callback); changed() }
    override fun onBringToForeground(showDialpad: Boolean) {
        startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(state: CallAudioState) { Calls.audio = state }

    override fun onDestroy() {
        getSystemService(NotificationManager::class.java).cancel(1)
        Calls.service = null; Calls.audio = null; Calls.tick++
        super.onDestroy()
    }

    private fun changed() {
        Calls.tick++
        val manager = getSystemService(NotificationManager::class.java)
        val call = Calls.main() ?: run { manager.cancel(1); return }
        val ringing = Calls.state(call) == Call.STATE_RINGING
        val name = Repo.lookup(this, Calls.number(call)).name
        manager.createNotificationChannel(NotificationChannel("incoming", "Incoming calls", NotificationManager.IMPORTANCE_HIGH)
            .apply { setSound(null, null) })   // the phone itself plays the ringtone
        manager.createNotificationChannel(NotificationChannel("ongoing", "Ongoing call", NotificationManager.IMPORTANCE_LOW))
        val screen = PendingIntent.getActivity(this, 0, Intent(this, InCallActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun action(a: String, code: Int) = PendingIntent.getBroadcast(this, code,
            Intent(this, CallActionReceiver::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, if (ringing) "incoming" else "ongoing")
            .setSmallIcon(R.drawable.ic_handset).setContentIntent(screen).setOngoing(true)
            .setCategory(Notification.CATEGORY_CALL).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (ringing) {
            val answer = PendingIntent.getActivity(this, 2,
                Intent(this, InCallActivity::class.java).setAction("answer"), PendingIntent.FLAG_IMMUTABLE)
            builder.setPriority(NotificationCompat.PRIORITY_MAX).setFullScreenIntent(screen, true)
                .setStyle(NotificationCompat.CallStyle.forIncomingCall(
                    CompatPerson.Builder().setName(name).setImportant(true).build(), action("decline", 1), answer))
        } else builder.setContentTitle(name).setContentText("Call in progress").addAction(0, "End", action("end", 3))
        runCatching { manager.notify(1, builder.build()) }
    }
}

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            "decline" -> Calls.decline()
            "end" -> Calls.main()?.disconnect()
        }
    }
}
