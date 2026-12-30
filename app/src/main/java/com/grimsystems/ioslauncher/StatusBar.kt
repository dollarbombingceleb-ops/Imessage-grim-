package com.grimsystems.ioslauncher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.telephony.TelephonyManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

private data class Status(val time: String, val battery: Int, val charging: Boolean, val saver: Boolean,
                          val wifi: Boolean, val bars: Int)

private fun read(c: Context): Status {
    val pattern = if (android.text.format.DateFormat.is24HourFormat(c)) "H:mm" else "h:mm"
    val battery = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val network = c.getSystemService(ConnectivityManager::class.java)
    val wifi = runCatching {
        network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)
    val bars = if (Build.VERSION.SDK_INT >= 28) runCatching {
        c.getSystemService(TelephonyManager::class.java).signalStrength?.level ?: 0
    }.getOrDefault(0) else -1   // unknown below Android 9, so nothing is drawn
    return Status(java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date()),
        level * 100 / maxOf(scale, 1), (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
        c.getSystemService(PowerManager::class.java).isPowerSaveMode, wifi, bars)
}

/** iPhone-style status bar, shown only inside this app. All values are read from the phone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IosStatusBar() {
    val context = LocalContext.current
    val c = LocalColors.current
    var status by remember { mutableStateOf(read(context)) }
    LaunchedEffect(Unit) { while (true) { status = read(context); delay(2000) } }
    val inset = with(LocalDensity.current) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() }
    Row(Modifier.fillMaxWidth().height(maxOf(inset, 32.dp)).padding(start = 28.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        T(status.time, 16, weight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (status.bars >= 0) Canvas(Modifier.size(18.dp, 12.dp)) {
            val w = size.width / 5.5f
            for (i in 0..3) {
                val h = size.height * (0.4f + i * 0.2f)
                drawRoundRect(if (i < status.bars) c.text else c.text.copy(alpha = 0.3f),
                    Offset(i * w * 1.5f, size.height - h), Size(w, h), CornerRadius(w / 3))
            }
        }
        if (status.wifi) {
            Spacer(Modifier.width(6.dp))
            Canvas(Modifier.size(16.dp, 12.dp)) {
                val origin = Offset(size.width / 2, size.height)
                drawArc(c.text, 225f, 90f, true, Offset(origin.x - size.height * 0.35f, origin.y - size.height * 0.35f),
                    Size(size.height * 0.7f, size.height * 0.7f))
                for (r in listOf(0.65f, 0.95f)) drawArc(c.text, 225f, 90f, false,
                    Offset(origin.x - size.height * r, origin.y - size.height * r),
                    Size(size.height * r * 2, size.height * r * 2), style = Stroke(size.height * 0.17f))
            }
        }
        Spacer(Modifier.width(6.dp))
        val fill = when {
            status.charging -> Color(0xFF34C759)
            status.saver -> Color(0xFFFFCC00)
            status.battery <= 20 -> Color(0xFFFF3B30)
            else -> c.text
        }
        Box(Modifier.background(fill, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp)) {
            T("${status.battery}", 11, if (fill == c.text) c.bg else Color.Black, FontWeight.Bold)
        }
        Box(Modifier.padding(start = 1.dp).size(2.dp, 5.dp).background(fill))
    }
}
