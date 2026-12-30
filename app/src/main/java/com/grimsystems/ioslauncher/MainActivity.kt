package com.grimsystems.ioslauncher

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.*

private const val CALCULATOR = "builtin/calculator"
data class App(val id: String, val label: String, val icon: ImageBitmap?)

class MainActivity : ComponentActivity() {
    private var apps by mutableStateOf<List<App>>(emptyList())
    private var dock by mutableStateOf<List<String>>(emptyList())
    private var homeSignal by mutableIntStateOf(0)
    private var calculator by mutableStateOf(false)
    private var isDefault by mutableStateOf(true)
    private val prefs by lazy { getSharedPreferences("launcher", MODE_PRIVATE) }
    private val scope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
        setContent {
            CompositionLocalProvider(LocalColors provides Dark) {
                MaterialTheme(darkColorScheme()) { Launcher() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        isDefault = packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == packageName
        scope.launch {
            apps = withContext(Dispatchers.Default) { loadApps() }
            dock = prefs.getString("dock", null)?.split("|")?.filter { it.isNotEmpty() } ?: defaultDock()
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); calculator = false; homeSignal++ }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun bitmap(d: Drawable) = d.toBitmap(144, 144).asImageBitmap()

    private fun loadApps(): List<App> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { App(ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString(),
                it.loadLabel(packageManager).toString(), runCatching { bitmap(it.loadIcon(packageManager)) }.getOrNull()) }
        return (installed + App(CALCULATOR, "Calculator", null)).sortedBy { it.label.lowercase() }
    }

    /** Phone, browser, messages and camera, as whichever apps this phone uses for them. */
    private fun defaultDock(): List<String> = listOf(
        Intent(Intent.ACTION_DIAL), Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    ).mapNotNull { i ->
        val pkg = packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
        apps.firstOrNull { ComponentName.unflattenFromString(it.id)?.packageName == pkg }?.id
    }.distinct()

    private fun open(app: App) {
        if (app.id == CALCULATOR) { calculator = true; return }
        runCatching {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName.unflattenFromString(app.id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }
    }

    private fun toggleDock(id: String) {
        dock = if (id in dock) dock - id else (dock + id).takeLast(4)
        prefs.edit().putString("dock", dock.joinToString("|")).apply()
    }

    private fun system(intent: Intent) { runCatching { startActivity(intent) } }

    private fun makeDefault() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION") startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 1)
                return
            }
        }
        system(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun AppIcon(app: App, size: Int = 60, showLabel: Boolean = true) {
        var menu by remember { mutableStateOf(false) }
        Box {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.combinedClickable(onClick = { open(app) }, onLongClick = { menu = true })) {
                val shape = RoundedCornerShape((size * 0.23f).dp)
                Box(Modifier.size(size.dp).clip(shape).background(Color(0xFF2C2C2E)), contentAlignment = Alignment.Center) {
                    if (app.icon != null) Image(app.icon, app.label, Modifier.fillMaxSize().scale(1.12f))
                    else Box(Modifier.size((size * 0.62f).dp).background(Color(0xFFFF9F0A), CircleShape),
                        contentAlignment = Alignment.Center) { T("=", size / 3, Color.White, FontWeight.Bold) }
                }
                if (showLabel) T(app.label, 12, Color.White, modifier = Modifier.width((size + 16).dp).padding(top = 4.dp)
                    .wrapContentWidth(), lines = 1)
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(if (app.id in dock) "Remove from Dock" else "Add to Dock") },
                    { toggleDock(app.id); menu = false })
                val pkg = ComponentName.unflattenFromString(app.id)?.packageName
                if (app.id != CALCULATOR && pkg != null) {
                    DropdownMenuItem({ Text("App Info") }, { menu = false
                        system(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))) })
                    DropdownMenuItem({ Text("Delete App") }, { menu = false
                        system(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null))) })
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Launcher() {
        var search by remember { mutableStateOf(false) }
        val pages = remember(apps, dock) { apps.filter { it.id !in dock }.chunked(24) }
        val pager = rememberPagerState { pages.size + 1 }     // last page is the App Library
        LaunchedEffect(homeSignal) { search = false; if (homeSignal > 0) pager.animateScrollToPage(0) }
        BackHandler(true) { if (calculator) calculator = false else search = false }

        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.12f))) {
            IosStatusBar()
            Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) {
                when {
                    calculator -> Calculator()
                    search -> Library(true) { search = false }
                    else -> Column {
                        if (!isDefault) T("Tap here to make this your home screen", 14, Color.White,
                            modifier = Modifier.padding(16.dp, 4.dp).fillMaxWidth().glass(14.dp).clickable { makeDefault() }.padding(12.dp))
                        HorizontalPager(pager, Modifier.weight(1f).pointerInput(Unit) {
                            var drag = 0f
                            detectVerticalDragGestures(onDragStart = { drag = 0f },
                                onDragEnd = { if (drag > 120f) search = true }) { _, d -> drag += d }
                        }) { page ->
                            if (page == pages.size) Library(false) {} else Grid(pages[page])
                        }
                        T("⌕ Search", 13, Color.White, modifier = Modifier.align(Alignment.CenterHorizontally)
                            .glass(20.dp).clickable { search = true }.padding(16.dp, 6.dp))
                        Row(Modifier.padding(12.dp, 10.dp).fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(34.dp))
                            .border(0.8.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(34.dp))
                            .padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            dock.mapNotNull { id -> apps.firstOrNull { it.id == id } }.forEach { AppIcon(it, showLabel = false) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Grid(page: List<App>) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            // Six equal rows of four, so the page fits any screen height.
            for (row in 0 until 6) Row(Modifier.weight(1f).fillMaxWidth()) {
                for (col in 0 until 4) Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    page.getOrNull(row * 4 + col)?.let { AppIcon(it, 56) }
                }
            }
        }
    }

    @Composable
    private fun Library(searching: Boolean, onClose: () -> Unit) {
        var query by remember { mutableStateOf("") }
        val shown = apps.filter { it.label.contains(query, true) }
        Column(Modifier.fillMaxSize().padding(12.dp).glass(26.dp).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(Color.White),
                    textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                    modifier = Modifier.weight(1f).background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)).padding(14.dp, 10.dp),
                    decorationBox = { inner -> Box { if (query.isEmpty()) T("App Library", 18, Color.LightGray); inner() } })
                if (searching) Link("Cancel", onClick = onClose)
            }
            LazyColumn(Modifier.padding(top = 8.dp)) {
                items(shown, key = { it.id }) { app ->
                    Row(Modifier.fillMaxWidth().clickable { open(app) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 40, showLabel = false)
                        T(app.label, 17, Color.White, modifier = Modifier.padding(start = 14.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun Calculator() {
        var value by remember { mutableStateOf("0") }
        val keys = listOf("⌫ ± % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "C 0 . =")
        Column(Modifier.fillMaxSize().background(Color.Black).padding(12.dp), verticalArrangement = Arrangement.Bottom) {
            T(value, if (value.length > 10) 40 else 72, Color.White, FontWeight.Light,
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).wrapContentWidth(Alignment.End).padding(8.dp), lines = 1)
            keys.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.split(" ").forEach { k ->
                        val fill = when { k in "+−×÷=" -> Color(0xFFFF9F0A); k in "⌫±%C" -> Color(0xFF5C5C5F); else -> Color(0xFF2C2C2E) }
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(fill)
                            .clickable { value = press(value, k) }, contentAlignment = Alignment.Center) {
                            T(k, 30, Color.White)
                        }
                    }
                }
            }
        }
    }
}
