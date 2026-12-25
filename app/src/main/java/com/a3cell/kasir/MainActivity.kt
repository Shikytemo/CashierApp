package com.a3cell.kasir

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class Holder(private val store: Store) {
    var data: AppData = store.load()
    var tick by mutableStateOf(0)
    fun save() { store.save(data); tick++ }
    fun reload() { data = store.load(); tick++ }
}
class Nav {
    var tab by mutableStateOf(0)
    var catatMode by mutableStateOf(0)
    var filter by mutableStateOf(0)
    var saleCode by mutableStateOf<String?>(null)
    var serviceCode by mutableStateOf<String?>(null)
    var settingPage by mutableStateOf<String?>(null)
    var subPage by mutableStateOf<String?>(null) // laporan | piutang
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocalContextHolder.ctx = applicationContext
        LocalContextHolder.store = Store(applicationContext)
        val holder = Holder(LocalContextHolder.store)
        setContent {
            // Read tick so theme/lang changes recompose the whole tree.
            @Suppress("UNUSED_EXPRESSION") holder.tick
            val dark = holder.data.settings.theme == "dark"
            applyTheme(dark)
            val view = LocalView.current
            SideEffect {
                window.statusBarColor = C.Card.toArgb()
                window.navigationBarColor = C.Card.toArgb()
                val ctrl = WindowCompat.getInsetsController(window, view)
                ctrl.isAppearanceLightStatusBars = !dark
                ctrl.isAppearanceLightNavigationBars = !dark
            }
            val scheme = if (dark) darkColorScheme(
                primary = C.Primary, onPrimary = C.OnPrimary,
                secondary = C.Secondary, onSecondary = C.OnSecondary,
                background = C.Canvas, surface = C.Card,
                onBackground = C.Text, onSurface = C.Text,
                surfaceVariant = C.SurfaceContainer, onSurfaceVariant = C.Muted,
                outline = C.Border, error = C.Error)
            else lightColorScheme(
                primary = C.Primary, onPrimary = C.OnPrimary,
                secondary = C.Secondary, onSecondary = C.OnSecondary,
                background = C.Canvas, surface = C.Card,
                onBackground = C.Text, onSurface = C.Text,
                surfaceVariant = C.SurfaceContainer, onSurfaceVariant = C.Muted,
                outline = C.Border, error = C.Error)
            MaterialTheme(colorScheme = scheme) {
                A3App(holder)
            }
        }
    }
}

@Composable
fun A3App(h: Holder) {
    rememberMotionScale()
    val nav = remember { Nav() }
    val d = h.data; val lang = d.settings.lang; val s = d.settings
    Sfx.enabled = s.sfx
    val inDetail = nav.saleCode != null || nav.serviceCode != null
    AutoUpdateCheck(lang)
    BackHandler(enabled = inDetail || nav.settingPage != null || nav.subPage != null) {
        when {
            inDetail -> { nav.saleCode = null; nav.serviceCode = null }
            nav.subPage != null -> nav.subPage = null
            nav.settingPage != null -> nav.settingPage = null
        }
    }
    // Theme switch: soft colour wash over the whole app while palette swaps.
    val darkNow = s.theme == "dark"
    var firstTheme by remember { mutableStateOf(true) }
    val wash = remember { Animatable(0f) }
    LaunchedEffect(darkNow) {
        if (firstTheme) { firstTheme = false }
        else { wash.snapTo(0.45f); wash.animateTo(0f, tween(Motion.d(420), easing = FastOutSlowInEasing)) }
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(C.Canvas).statusBarsPadding()) {
        // Header (design: sticky, white, bottom border)
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(C.Primary, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center) {
                Text("A3", fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.OnPrimary)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(s.storeName.ifBlank { "A3 Cell" }, fontFamily = Outfit, fontWeight = FontWeight.Bold,
                    fontSize = 16.sp, color = C.Text, maxLines = 1)
                Text(tr(lang, "adminCashier"),
                    fontFamily = Hanken, fontSize = 11.sp, color = C.Muted, maxLines = 1)
            }
            // Theme toggle (design v2): light_mode in Terang, dark_mode in Dark & Gold.
            Box(Modifier.size(32.dp).background(C.SurfaceLow, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .clickable { Sfx.tap(); s.theme = if (s.theme == "dark") "light" else "dark"; h.save() },
                contentAlignment = Alignment.Center) {
                AnimatedContent(s.theme, transitionSpec = {
                    (fadeIn(tween(Motion.d(220))) + scaleIn(tween(Motion.d(220)), initialScale = 0.6f) +
                        slideInVertically(tween(Motion.d(220))) { it / 2 })
                        .togetherWith(fadeOut(tween(Motion.d(140))) +
                            scaleOut(tween(Motion.d(140)), targetScale = 0.6f))
                }, label = "themeIcon") { theme ->
                    Icon(if (theme == "dark") Icons.Filled.DarkMode else Icons.Filled.LightMode,
                        tr(lang, "changeTheme"), tint = C.Primary, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(Modifier.background(C.SurfaceLow, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .clickable { Sfx.tap(); s.lang = if (s.lang == "id") "en" else "id"; h.save() }
                .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Translate, null, tint = C.Primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                AnimatedContent(lang, transitionSpec = {
                    (fadeIn(tween(Motion.d(200))) + slideInVertically(tween(Motion.d(200))) { it })
                        .togetherWith(fadeOut(tween(Motion.d(120))) +
                            slideOutVertically(tween(Motion.d(120))) { -it })
                }, label = "langLabel") { l ->
                    Text(if (l == "en") "EN" else "ID", fontFamily = Hanken, fontWeight = FontWeight.Bold,
                        fontSize = 12.sp, color = C.Text)
                }
            }
        }
        HorizontalDivider(color = C.Border)
        Box(Modifier.weight(1f)) {
            val route = when {
                inDetail -> "detail:" + (nav.saleCode ?: nav.serviceCode ?: "")
                nav.subPage != null -> "sub:" + nav.subPage
                nav.settingPage != null && nav.tab == 3 -> "set:" + nav.settingPage
                else -> "tab:" + nav.tab
            }
            var prevTab by remember { mutableStateOf(nav.tab) }
            val dir = if (nav.tab >= prevTab) 1 else -1
            LaunchedEffect(nav.tab) { prevTab = nav.tab }
            AnimatedContent(route, transitionSpec = {
                val toDetail = targetState.startsWith("detail:")
                val fromDetail = initialState.startsWith("detail:")
                when {
                    toDetail -> (fadeIn(tween(Motion.d(260))) +
                        slideInVertically(tween(Motion.d(320), easing = FastOutSlowInEasing)) { it / 6 } +
                        scaleIn(tween(Motion.d(320), easing = FastOutSlowInEasing), initialScale = 0.96f))
                        .togetherWith(fadeOut(tween(Motion.d(140))) +
                            scaleOut(tween(Motion.d(140)), targetScale = 0.98f))
                    fromDetail -> (fadeIn(tween(Motion.d(260))) +
                        scaleIn(tween(Motion.d(300), easing = FastOutSlowInEasing), initialScale = 0.98f))
                        .togetherWith(fadeOut(tween(Motion.d(160))) +
                            slideOutVertically(tween(Motion.d(220))) { it / 6 } +
                            scaleOut(tween(Motion.d(220)), targetScale = 0.96f))
                    else -> (fadeIn(tween(Motion.d(240))) +
                        slideInHorizontally(tween(Motion.d(300), easing = FastOutSlowInEasing)) { it / 8 * dir })
                        .togetherWith(fadeOut(tween(Motion.d(110))) +
                            slideOutHorizontally(tween(Motion.d(160))) { -it / 12 * dir })
                }
            }, label = "screen") { r ->
                Box(Modifier.fillMaxSize().then(
                    if (r.startsWith("detail:")) Modifier else Modifier.blurFocusIn())) {
                    when {
                        r.startsWith("detail:") -> DetailScreen(h, nav, h.tick)
                        r == "sub:laporan" -> ReportScreen(h, nav, h.tick)
                        r == "sub:piutang" -> PiutangScreen(h, nav, h.tick)
                        r == "sub:pelanggan" -> CustomersPage(h, nav, h.tick)
                        r == "sub:garansi" -> GaransiPage(h, nav, h.tick)
                        r == "sub:pengeluaran" -> ExpensesPage(h, nav, h.tick)
                        r == "sub:tutupkas" -> ClosingPage(h, nav, h.tick)
                        r == "tab:0" -> DashboardScreen(h, nav, h.tick)
                        r == "tab:1" -> CatatScreen(h, nav, h.tick)
                        r == "tab:2" -> CatatanScreen(h, nav, h.tick)
                        else -> SettingsScreen(h, nav, h.tick)
                    }
                }
            }
        }
        // Bottom nav (design v2): floating pill, calc(100%-32px) max 358px,
        // rounded-full, border, shadow; icon indicator pill on active tab.
        // In layout flow over the canvas so no content hides behind it.
        Box(Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp),
            contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            var navW by remember { mutableStateOf(0) }
            val cellW = if (navW > 0) (navW - with(density) { 16.dp.toPx() }) / 4f else 0f
            val indX by animateFloatAsState(
                if (inDetail) -cellW else nav.tab * cellW + (cellW - with(density) { 48.dp.toPx() }) / 2f,
                spring(dampingRatio = 0.8f, stiffness = 340f), label = "navInd")
            Box(Modifier.widthIn(max = 358.dp).fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(999.dp))
                .background(C.Card, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .onSizeChanged { navW = it.width }
                .padding(horizontal = 8.dp, vertical = 6.dp)) {
                if (cellW > 0f && !inDetail) Box(Modifier.offset(x = with(density) { indX.toDp() }, y = 2.dp)
                    .width(48.dp).height(28.dp)
                    .background(C.NavIndicator, RoundedCornerShape(999.dp)))
                Row(Modifier.fillMaxWidth()) {
                    val tabs = listOf(
                        Triple(Icons.Filled.Dashboard, tr(lang, "dashboard"), 0),
                        Triple(Icons.Filled.AddCircle, tr(lang, "record"), 1),
                        Triple(Icons.Filled.ReceiptLong, tr(lang, "records"), 2),
                        Triple(Icons.Filled.Settings, tr(lang, "settings"), 3)
                    )
                    tabs.forEach { (icon, label, idx) ->
                        val active = nav.tab == idx && !inDetail
                        val iconScale by animateFloatAsState(if (active) 1.12f else 1f,
                            spring(dampingRatio = 0.45f, stiffness = 500f), label = "navIcon")
                        val tint by animateColorAsState(if (active) C.Primary else C.Muted,
                            tween(Motion.d(200)), label = "navTint")
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(999.dp))
                            .clickable {
                                Sfx.tap()
                                nav.tab = idx; nav.saleCode = null; nav.serviceCode = null
                                nav.subPage = null
                                if (idx != 3) nav.settingPage = null
                            }.padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.width(48.dp).height(28.dp), contentAlignment = Alignment.Center) {
                                Icon(icon, label, tint = tint,
                                    modifier = Modifier.size(22.dp).graphicsLayer {
                                        scaleX = iconScale; scaleY = iconScale })
                            }
                            Text(label, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp, color = tint)
                        }
                    }
                }
            }
        }
    }
    if (wash.value > 0f) Box(Modifier.fillMaxSize().background(C.Canvas.copy(alpha = wash.value)))
    }
}
