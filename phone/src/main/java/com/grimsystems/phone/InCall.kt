package com.grimsystems.phone

import android.app.KeyguardManager
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.grimsystems.imessage.*
import kotlinx.coroutines.delay

class InCallActivity : ComponentActivity() {
    private var proximity: PowerManager.WakeLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        // Turns the screen off while the phone is at your ear.
        proximity = getSystemService(PowerManager::class.java)
            .takeIf { it.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) }
            ?.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "phone:call")?.apply { setReferenceCounted(false) }
        act(intent)
        screen(dark = true) { InCall({ finishAndRemoveTask() }, ::ear) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); act(intent) }
    private fun act(i: Intent) { if (i.action == "answer") { Calls.answer(); i.action = null } }
    private fun ear(on: Boolean) {
        val lock = proximity ?: return
        if (on && !lock.isHeld) lock.acquire(4 * 60 * 60 * 1000L) else if (!on && lock.isHeld) lock.release()
    }
    override fun onDestroy() { ear(false); super.onDestroy() }
}

private val Soft = Color.White.copy(alpha = 0.16f)

@Composable
private fun InCall(close: () -> Unit, ear: (Boolean) -> Unit) {
    val context = LocalContext.current
    Calls.tick   // recompose on every call change
    val call = Calls.main()
    var keypad by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    var elapsed by remember { mutableLongStateOf(0L) }
    val tones = remember { runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { tones?.release() } }

    if (call == null) {
        LaunchedEffect(Unit) { delay(900); close() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("Call Ended", 22, LocalColors.current.secondary) }
        return
    }
    val state = Calls.state(call)
    val others = Calls.all().filter { it !== call }
    val person = remember(call) { Repo.lookup(context, Calls.number(call)) }
    val name = if (call.details.hasProperty(Call.Details.PROPERTY_CONFERENCE)) "Conference" else person.name
    val speaker = Calls.audio?.route == CallAudioState.ROUTE_SPEAKER
    LaunchedEffect(state, speaker) { ear(state == Call.STATE_ACTIVE && !speaker) }
    LaunchedEffect(call, state) {
        while (state == Call.STATE_ACTIVE) {
            val start = call.details.connectTimeMillis
            elapsed = if (start > 0) maxOf(0, System.currentTimeMillis() - start) / 1000 else elapsed + 1
            delay(1000)
        }
    }
    BackHandler(keypad) { keypad = false }

    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(20.dp))
        T(when (state) {
            Call.STATE_RINGING -> "incoming call"
            Call.STATE_DIALING, Call.STATE_CONNECTING -> "calling…"
            Call.STATE_HOLDING -> "on hold"
            Call.STATE_ACTIVE -> clock(elapsed)
            Call.STATE_DISCONNECTING -> "ending…"
            else -> "phone"
        }, 17, Color.White.copy(alpha = 0.6f))
        T(if (keypad && digits.isNotEmpty()) digits else name, 32, weight = FontWeight.SemiBold, lines = 1,
            modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
        if (!keypad) Avatar(person, 96)
        others.firstOrNull()?.let { other ->
            T("On hold: ${Repo.lookup(context, Calls.number(other)).name}", 14, Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 10.dp))
        }
        Spacer(Modifier.weight(1f))

        if (state == Call.STATE_SELECT_PHONE_ACCOUNT) {
            // Dual SIM phone with no default SIM chosen.
            val telecom = context.getSystemService(TelecomManager::class.java)
            val accounts = runCatching { telecom.callCapablePhoneAccounts }.getOrDefault(emptyList())
            T("Choose a SIM", 17, Color.White.copy(alpha = 0.6f))
            accounts.forEachIndexed { i, handle ->
                val label = runCatching { telecom.getPhoneAccount(handle)?.label?.toString() }.getOrNull() ?: "SIM ${i + 1}"
                Box(Modifier.fillMaxWidth().padding(top = 10.dp).background(Soft, RoundedCornerShape(16.dp))
                    .clickable { call.phoneAccountSelected(handle, false) }.padding(16.dp), contentAlignment = Alignment.Center) { T(label, 18) }
            }
            Spacer(Modifier.height(30.dp))
            Circle("End", Red, onClick = { call.disconnect() }) { Pic(Sym.HANGUP, Color.White, 32) }
        } else if (state == Call.STATE_RINGING) {
            val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
            Row(Modifier.fillMaxWidth().padding(bottom = 30.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Labelled("Message", { Circle("Message", Soft, 56, { call.reject(true, "Can't talk right now.") }) { Pic(Sym.MESSAGE, Color.White) } })
                if (locked) Labelled("Decline", { Circle("Decline", Soft, 56, { Calls.decline() }) { Pic(Sym.HANGUP, Color.White) } })
            }
            if (locked) Slider { Calls.answer() }
            else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Labelled("Decline", { Circle("Decline", Red, onClick = { Calls.decline() }) { Pic(Sym.HANGUP, Color.White, 32) } })
                Labelled("Accept", { Circle("Accept", Green, onClick = { Calls.answer() }) { Icon(Glyph.PHONE, Color.White, 32) } })
            }
        } else {
            val muted = Calls.audio?.isMuted == true
            if (keypad) Pad { key ->
                digits += key
                call.playDtmfTone(key); call.stopDtmfTone()
                tones?.startTone(toneFor(key), 120)
            } else {
                val merge = others.isNotEmpty() && call.conferenceableCalls.isNotEmpty()
                val holding = state == Call.STATE_HOLDING
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Toggle("Speaker", Sym.SPEAKER, speaker) {
                        Calls.service?.setAudioRoute(if (speaker) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
                    }
                    Toggle(if (holding) "Resume" else "Hold", Sym.PAUSE, holding) { if (holding) call.unhold() else call.hold() }
                    Toggle("Mute", Sym.MUTE, muted) { Calls.service?.setMuted(!muted) }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    when {
                        merge -> Toggle("Merge", Sym.MERGE, false) { call.conference(call.conferenceableCalls.first()) }
                        others.isNotEmpty() -> Toggle("Swap", Sym.MERGE, false) { others.first().unhold() }
                        else -> Toggle("Add call", Sym.ADD, false) {
                            context.startActivity(Intent(context, MainActivity::class.java).putExtra("keypad", true))
                        }
                    }
                    Toggle("Message", Sym.MESSAGE, false) { Repo.message(context, Calls.number(call)) }
                    Toggle("Keypad", Sym.KEYPAD, false) { keypad = true }
                }
            }
            Spacer(Modifier.height(24.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Circle("End", Red, onClick = { call.disconnect() }) { Pic(Sym.HANGUP, Color.White, 32) }
                if (keypad) T("Hide", 17, modifier = Modifier.align(Alignment.CenterEnd).clickable { keypad = false }.padding(12.dp))
            }
        }
    }
}

@Composable
private fun Labelled(text: String, content: @Composable () -> Unit) =
    Column(horizontalAlignment = Alignment.CenterHorizontally) { content(); T(text, 13, modifier = Modifier.padding(top = 6.dp)) }

@Composable
private fun Toggle(text: String, sym: Sym, on: Boolean, onClick: () -> Unit) =
    Labelled(text) { Circle(text, if (on) Color.White else Soft, 76, onClick) { Pic(sym, if (on) Color.Black else Color.White, 30) } }

/** Slide to answer, shown when the phone is locked. */
@Composable
private fun Slider(onAnswer: () -> Unit) {
    var width by remember { mutableIntStateOf(0) }
    var x by remember { mutableFloatStateOf(0f) }
    val knob = with(LocalDensity.current) { 64.dp.toPx() }
    Box(Modifier.fillMaxWidth().height(72.dp).background(Soft, CircleShape).padding(4.dp).onSizeChanged { width = it.width },
        contentAlignment = Alignment.CenterStart) {
        T("slide to answer", 20, Color.White.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.Center).padding(start = 40.dp))
        Box(Modifier.offset { IntOffset(x.toInt(), 0) }.size(64.dp).background(Color.White, CircleShape)
            .pointerInput(width) {
                detectHorizontalDragGestures(onDragEnd = { if (x > (width - knob) * 0.75f) onAnswer(); x = 0f }) { _, d ->
                    x = (x + d).coerceIn(0f, maxOf(0f, width - knob))
                }
            }, contentAlignment = Alignment.Center) { Icon(Glyph.PHONE, Green, 30) }
    }
}
