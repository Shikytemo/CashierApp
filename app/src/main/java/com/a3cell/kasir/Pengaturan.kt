package com.a3cell.kasir

// Layar Pengaturan toko, tema, bahasa, printer, QRIS, template.

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.UUID

@Composable
fun SettingsRow(icon: ImageVector, iconBg: Color, iconFg: Color, title: String, sub: String, onClick: () -> Unit) {
    A3Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(iconBg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = iconFg, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = C.Muted, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun SettingsScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang; val s = d.settings
    when (nav.settingPage) {
        "store" -> { StorePage(h, nav, tick); return }
        "template" -> { TemplatePage(h, nav, tick); return }
        "products" -> { ProductsPage(h, nav, tick); return }
        "printer" -> { PrinterPage(h, nav, tick); return }
        "qris" -> { QrisPage(h, nav, tick); return }
        "stockin" -> { StockInPage(h, nav, tick); return }
        "reminder" -> { ReminderSettingsPage(h, nav, tick); return }
    }
    var confirmAction by remember { mutableStateOf<String?>(null) }
    val lowCount = d.products.count { it.stock <= 2 }
    val hasSeed = d.sales.any { it.seed } || d.services.any { it.seed }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr(lang, "storeSettings"), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = C.Text)
        SettingsRow(Icons.Filled.Storefront, C.OnPrimaryContainer, C.Primary,
            s.storeName.ifBlank { "A3 Cell" },
            listOf(s.address, if (s.cashier.isNotBlank())
                "${tr(lang, "cashier")}: ${s.cashier}" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
                .ifBlank { tr(lang, "storeSettings") }) { nav.settingPage = "store" }
        // Tema Tampilan (design v2): 2-column picker, selected = primary filled.
        Text(tr(lang, "themeSection"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = C.Text)
        A3Card {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("light" to (Icons.Filled.LightMode to tr(lang, "themeLight")),
                       "dark" to (Icons.Filled.DarkMode to tr(lang, "themeDark"))).forEach { (code, pair) ->
                    val selected = s.theme == code
                    Row(Modifier.weight(1f)
                        .background(
                            androidx.compose.animation.animateColorAsState(
                                if (selected) C.Primary else C.SurfaceLow,
                                androidx.compose.animation.core.tween(Motion.d(260)), label = "themePick").value,
                            RoundedCornerShape(12.dp))
                        .clickable { Sfx.tap(); s.theme = code; h.save() }
                        .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(pair.first, null,
                            tint = if (selected) C.OnPrimary else C.Text, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(pair.second, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, color = if (selected) C.OnPrimary else C.Text)
                    }
                }
            }
        }
        Text(tr(lang, "language"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = C.Text)
        A3Card {
            listOf("id" to tr(lang, "indonesian"), "en" to tr(lang, "english")).forEachIndexed { i, (code, label) ->
                Row(Modifier.fillMaxWidth().clickable { Sfx.tap(); s.lang = code; h.save() }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(label, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                        color = C.Text, modifier = Modifier.weight(1f))
                    if (s.lang == code) Icon(Icons.Filled.CheckCircle, null, tint = C.Success, modifier = Modifier.size(22.dp))
                }
                if (i == 0) HorizontalDivider(color = C.Border)
            }
        }
                A3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(C.SecondaryContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.VolumeUp, null,
                        tint = if (C.dark) C.OnSecondaryContainer else C.Secondary,
                        modifier = Modifier.size(21.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "tapSounds"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = C.Text)
                    Text(tr(lang, "tapSoundsSub"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                }
                Switch(checked = s.sfx, onCheckedChange = { on ->
                    s.sfx = on; Sfx.enabled = on; h.save()
                    if (on) Sfx.tap()
                }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                    checkedTrackColor = C.Primary, uncheckedTrackColor = C.SurfaceContainer))
            }
        }
        Text(tr(lang, "otherFeatures"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = C.Text)
        SettingsRow(Icons.Filled.Bluetooth, C.SecondaryContainer, if (C.dark) C.OnSecondaryContainer else C.Secondary, tr(lang, "printer"),
            if (s.printerName.isNotBlank()) s.printerName else tr(lang, "printerVia")) { nav.settingPage = "printer" }
        SettingsRow(Icons.Filled.Receipt, C.OnPrimaryContainer, C.Primary, tr(lang, "receiptTemplate"),
            tr(lang, "templateSub")) { nav.settingPage = "template" }
        SettingsRow(Icons.Filled.Inventory2, C.WarningContainer, C.Warning, tr(lang, "productList"),
            "${d.products.size} ${tr(lang, "products")} · $lowCount ${tr(lang, "lowStockCount")}") { nav.settingPage = "products" }
        SettingsRow(Icons.Filled.QrCode2, C.SuccessContainer, C.Success, tr(lang, "qrisStore"),
            if (s.qrisActive) tr(lang, "qrisActive") else tr(lang, "qrisInactive")) { nav.settingPage = "qris" }
        SettingsRow(Icons.Filled.Assessment, C.OnPrimaryContainer, C.Primary, tr(lang, "report"),
            tr(lang, "reportSub")) { nav.subPage = "laporan" }
        SettingsRow(Icons.Filled.AccountBalanceWallet, C.WarningContainer, C.Warning, tr(lang, "debt"),
            "${rp(outstandingTotal(d))} · ${outstandingCount(d)} ${tr(lang, "debtCount")}") { nav.subPage = "piutang" }
        SettingsRow(Icons.Filled.AddBox, C.SuccessContainer, C.Success, tr(lang, "stockIn"),
            tr(lang, "stockInSub")) { nav.settingPage = "stockin" }
        SettingsRow(Icons.Filled.People, C.SecondaryContainer,
            if (C.dark) C.OnSecondaryContainer else C.Secondary, tr(lang, "customers"),
            "${d.customers.size} · ${tr(lang, "customersSub")}") {
            nav.subPage = "pelanggan" }
        SettingsRow(Icons.Filled.VerifiedUser, C.SuccessContainer, C.Success,
            tr(lang, "warrantyCheck"), tr(lang, "warrantyCheckSub")) { nav.subPage = "garansi" }
        SettingsRow(Icons.Filled.Receipt, C.WarningContainer, C.Warning, tr(lang, "expenses"),
            "${tr(lang, "expensesMonth")}: ${rp(monthExpenses(d))}") { nav.subPage = "pengeluaran" }
        SettingsRow(Icons.Filled.PointOfSale, C.OnPrimaryContainer, C.Primary,
            tr(lang, "cashClosing"), tr(lang, "cashClosingSub")) { nav.subPage = "tutupkas" }
        SettingsRow(Icons.Filled.NotificationsActive, C.SecondaryContainer,
            if (C.dark) C.OnSecondaryContainer else C.Secondary, tr(lang, "reminderSettings"),
            "${s.reminderDays} ${tr(lang, "daysAgo")} · ${reminderServices(d).size} ${tr(lang, "needReminder")}") {
            nav.settingPage = "reminder" }
        UpdateSection(lang)
        BackupSection(h)
        if (hasSeed)
            SettingsRow(Icons.Filled.DeleteSweep, C.SurfaceContainer, C.Muted, tr(lang, "deleteSeed"),
                tr(lang, "deleteSeedSub")) { confirmAction = "seed" }
        else
            SettingsRow(Icons.Filled.Download, C.SurfaceContainer, C.Muted, tr(lang, "loadSeed"),
                tr(lang, "loadSeedSub")) {
                Store(LocalContextHolder.ctx).loadSeedInto(d); h.save()
            }
        SettingsRow(Icons.Filled.RestartAlt, C.SurfaceContainer, C.Error, tr(lang, "resetAll"),
            tr(lang, "resetAllSub")) { confirmAction = "reset" }
        Text("A3 Cell ${BuildConfig.VERSION_NAME} · ${tr(lang, "version")}", fontFamily = Hanken, fontSize = 11.sp, color = C.Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(8.dp))
    }
    if (confirmAction != null) {
        A3Dialog(onDismiss = { confirmAction = null },
            title = if (confirmAction == "seed") tr(lang, "deleteSeed") else tr(lang, "resetAll"),
            confirmText = tr(lang, "delete"), confirmColor = C.Error,
            dismissText = tr(lang, "cancel"),
            onConfirm = {
                    if (confirmAction == "seed") {
                        d.sales.removeAll { it.seed }; d.services.removeAll { it.seed }
                        d.stockIns.removeAll { it.seed }
                        d.customers.removeAll { it.seed }; d.expenses.removeAll { it.seed }
                        d.closings.removeAll { it.seed }
                        d.products.removeAll { it.id in setOf("p1", "p2", "p3", "p4", "p5", "p6") }
                    } else {
                        // Reset returns to empty; settings (store/lang/theme) stay.
                        d.products = mutableListOf(); d.sales = mutableListOf()
                        d.services = mutableListOf(); d.stockIns = mutableListOf()
                        d.customers = mutableListOf(); d.expenses = mutableListOf()
                        d.closings = mutableListOf()
                        try { photoDir(LocalContextHolder.ctx).listFiles()
                            ?.forEach { it.delete() } } catch (e: Exception) { }
                        d.nextInv = 1; d.nextSrv = 1
                    }
                    h.save(); confirmAction = null
            }) {
            Text(tr(lang, "areYouSure"), fontFamily = Hanken, color = C.Muted)
        }
    }
}

// small holder so Pengaturan actions can reach a Store without threading Context
object LocalContextHolder { lateinit var ctx: android.content.Context; lateinit var store: Store }

@Composable
fun SubPage(title: String, lang: String, nav: Nav, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackHeader(title, "", lang) { nav.settingPage = null }
        content()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun SaveButton(lang: String, savedTick: Int, onSave: () -> Unit) {
    var showSaved by remember(savedTick) { mutableStateOf(false) }
    PillButton(if (showSaved) tr(lang, "saved") else tr(lang, "save"),
        if (showSaved) C.Success else C.Primary, modifier = Modifier.fillMaxWidth()) { onSave(); showSaved = true }
}

