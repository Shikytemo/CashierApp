package com.a3cell.kasir

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
}

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent); setIntent(intent); handleIntent(intent)
    }
    private fun handleIntent(intent: android.content.Intent?) {
        intent ?: return
        intent.getStringExtra("openService")?.let { PendingJoin.openService = it }
        val data = intent.data
        if (data != null && data.scheme == "a3cell" && data.host == "join") {
            data.getQueryParameter("d")?.let { PendingJoin.invite = it }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocalContextHolder.ctx = applicationContext
        val holder = Holder(Store(applicationContext))
        P2p.init(applicationContext)
        P2p.onDataChanged = { runOnUiThread { holder.reload() } }
        handleIntent(intent)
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
    val nav = remember { Nav() }
    @Suppress("UNUSED_EXPRESSION") P2p.uiTick
    LaunchedEffect(Unit) {
        if (PendingJoin.openService.isNotEmpty()) {
            nav.serviceCode = PendingJoin.openService; PendingJoin.openService = ""
        }
        if (PendingJoin.invite.isNotEmpty() && !P2p.state.inGroup) {
            nav.tab = 3; nav.settingPage = "devices"
        }
    }
    val d = h.data; val lang = d.settings.lang; val s = d.settings
    Sfx.enabled = s.sfx
    val inDetail = nav.saleCode != null || nav.serviceCode != null
    AutoUpdateCheck(lang)
    BackHandler(enabled = inDetail || nav.settingPage != null) {
        when {
            inDetail -> { nav.saleCode = null; nav.serviceCode = null }
            nav.settingPage != null -> nav.settingPage = null
        }
    }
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
                Text(if (s.shift.isNotBlank()) "${tr(lang, "adminCashier")} · ${s.shift}"
                     else tr(lang, "adminCashier"),
                    fontFamily = Hanken, fontSize = 11.sp, color = C.Muted, maxLines = 1)
            }
            if (P2p.state.inGroup) {
                @Suppress("UNUSED_EXPRESSION") P2p.uiTick
                Box(Modifier.size(32.dp).background(C.SurfaceLow, RoundedCornerShape(999.dp))
                    .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                    .clickable { Sfx.tap(); nav.tab = 3; nav.settingPage = "devices" },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(10.dp).background(
                        if (P2p.anyPeerConnected()) C.Success
                        else if (P2p.relaysConnected > 0) C.Warning else C.Muted,
                        RoundedCornerShape(999.dp)))
                }
                Spacer(Modifier.width(8.dp))
            }
            // Theme toggle (design v2): light_mode in Terang, dark_mode in Dark & Gold.
            Box(Modifier.size(32.dp).background(C.SurfaceLow, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .clickable { Sfx.tap(); s.theme = if (s.theme == "dark") "light" else "dark"; h.save() },
                contentAlignment = Alignment.Center) {
                Icon(if (s.theme == "dark") Icons.Filled.DarkMode else Icons.Filled.LightMode,
                    tr(lang, "changeTheme"), tint = C.Primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Row(Modifier.background(C.SurfaceLow, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .clickable { Sfx.tap(); s.lang = if (s.lang == "id") "en" else "id"; h.save() }
                .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Translate, null, tint = C.Primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(if (lang == "en") "EN" else "ID", fontFamily = Hanken, fontWeight = FontWeight.Bold,
                    fontSize = 12.sp, color = C.Text)
            }
        }
        HorizontalDivider(color = C.Border)
        Box(Modifier.weight(1f)) {
            when {
                inDetail -> DetailScreen(h, nav, h.tick)
                nav.tab == 0 -> DashboardScreen(h, nav, h.tick)
                nav.tab == 1 -> CatatScreen(h, nav, h.tick)
                nav.tab == 2 -> CatatanScreen(h, nav, h.tick)
                else -> SettingsScreen(h, nav, h.tick)
            }
        }
        // Bottom nav (design v2): floating pill, calc(100%-32px) max 358px,
        // rounded-full, border, shadow; icon indicator pill on active tab.
        // In layout flow over the canvas so no content hides behind it.
        Box(Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp),
            contentAlignment = Alignment.Center) {
            Row(Modifier.widthIn(max = 358.dp).fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(999.dp))
                .background(C.Card, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)) {
                val tabs = listOf(
                    Triple(Icons.Filled.Dashboard, tr(lang, "dashboard"), 0),
                    Triple(Icons.Filled.AddCircle, tr(lang, "record"), 1),
                    Triple(Icons.Filled.ReceiptLong, tr(lang, "records"), 2),
                    Triple(Icons.Filled.Settings, tr(lang, "settings"), 3)
                )
                tabs.forEach { (icon, label, idx) ->
                    val active = nav.tab == idx && !inDetail
                    Column(Modifier.weight(1f)
                        .clickable {
                            Sfx.tap()
                            nav.tab = idx; nav.saleCode = null; nav.serviceCode = null
                            if (idx != 3) nav.settingPage = null
                        }.padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.width(48.dp).height(28.dp)
                            .background(if (active) C.NavIndicator else Color.Transparent,
                                RoundedCornerShape(999.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(icon, label, tint = if (active) C.Primary else C.Muted,
                                modifier = Modifier.size(22.dp))
                        }
                        Text(label, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp, color = if (active) C.Primary else C.Muted)
                    }
                }
            }
        }
    }
}
