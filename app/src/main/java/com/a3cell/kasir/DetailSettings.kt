package com.a3cell.kasir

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
fun BackHeader(title: String, sub: String, lang: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(C.Card, RoundedCornerShape(999.dp))
            .border(1.dp, C.Border, RoundedCornerShape(999.dp)).clickable { Sfx.tap(); onBack() },
            contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ArrowBack, tr(lang, "back"), tint = C.Text, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = C.Text)
            Text(sub, fontFamily = Mono, fontSize = 12.sp, color = C.Muted)
        }
    }
}

@Composable
fun DetailScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    val sale = d.sales.firstOrNull { it.code == nav.saleCode }
    val service = d.services.firstOrNull { it.code == nav.serviceCode }
    var showSettle by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackHeader(if (sale != null) tr(lang, "receiptTitle") else tr(lang, "ticketTitle"),
            sale?.code ?: service?.code ?: "", lang) { nav.saleCode = null; nav.serviceCode = null }
        val lines = receiptLines(d, sale, service)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 340.dp).fillMaxWidth()
                .background(C.Paper, RoundedCornerShape(12.dp))
                .border(1.dp, C.PaperBorder, RoundedCornerShape(12.dp)).padding(16.dp)) {
                lines.forEachIndexed { idx, line ->
                    Text(line, fontFamily = Mono, fontSize = 12.sp,
                        fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                        color = if (idx == 0) Color(0xFF95002A) else C.PaperText, maxLines = 1,
                        overflow = TextOverflow.Clip)
                }
            }
        }
        if (service != null) {
            val (bg, fg) = statusColors(service.status)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(lang, "status"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Muted)
                Spacer(Modifier.width(8.dp)); Badge(statusLabel(lang, service.status), bg, fg)
                Spacer(Modifier.weight(1f))
                Text("${tr(lang, "remaining")}: ${rp(service.remaining)}", fontFamily = Hanken,
                    fontWeight = FontWeight.Bold, fontSize = 13.sp, color = C.Text)
            }
            when (service.status) {
                "Menunggu" -> PillButton(tr(lang, "startWork"), C.Secondary, icon = Icons.Filled.Build,
                    modifier = Modifier.fillMaxWidth(), successSound = true) { service.status = "Dikerjakan"; h.save(); P2p.onLocalServiceStatus(service) }
                "Dikerjakan" -> PillButton(tr(lang, "markDone"), C.Success, icon = Icons.Filled.CheckCircle,
                    modifier = Modifier.fillMaxWidth(), successSound = true) { service.status = "Selesai"; h.save(); P2p.onLocalServiceStatus(service) }
                "Selesai" -> PillButton(tr(lang, "handover"), C.Primary, icon = Icons.Filled.PointOfSale,
                    modifier = Modifier.fillMaxWidth(), successSound = true) { showSettle = true }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(tr(lang, "print58"), C.Primary, icon = Icons.Filled.Print, modifier = Modifier.weight(1f)) {
                try { printReceipt(ctx, (sale?.code ?: service?.code ?: "A3 Cell"), lines) }
                catch (e: Exception) { Toast.makeText(ctx, e.message ?: "Print error", Toast.LENGTH_LONG).show() }
            }
            // Kirim WA (design v2): outlined secondary button, share icon secondary.
            Row(Modifier.weight(1f).height(48.dp)
                .background(C.Card, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .clickable {
                    Sfx.tap()
                    try { openWa(ctx, service?.wa ?: "", lines.joinToString("\n")) }
                    catch (e: Exception) { Toast.makeText(ctx, "WhatsApp tidak tersedia", Toast.LENGTH_LONG).show() }
                },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Share, null, tint = C.Secondary, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr(lang, "sendWa"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, color = C.Text, maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (showSettle && service != null) {
        var method by remember { mutableStateOf(0) }
        val methods = listOf("Tunai", "QRIS", "Transfer")
        AlertDialog(onDismissRequest = { showSettle = false }, containerColor = C.Card,
            shape = RoundedCornerShape(16.dp),
            title = { Text(tr(lang, "handover"), fontFamily = Outfit, fontWeight = FontWeight.Bold, color = C.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${tr(lang, "finalPay")}: ${rp(service.remaining)}",
                        fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.Text)
                    if (service.remaining > 0) {
                        Text(tr(lang, "payMethod"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                        Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Sfx.success()
                    if (service.remaining > 0) {
                        val pay = ServicePay(service.remaining, System.currentTimeMillis(), methods[method])
                        service.payments.add(pay)
                        P2p.onLocalServicePayment(service, pay)
                    }
                    service.status = "Diambil"; h.save()
                    P2p.onLocalServiceStatus(service); showSettle = false
                }) { Text(tr(lang, "confirm"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Primary) }
            },
            dismissButton = {
                TextButton(onClick = { showSettle = false }) {
                    Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted)
                }
            })
    }
}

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
        "devices" -> { DevicesPage(h, nav, tick); return }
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
                        .background(if (selected) C.Primary else C.SurfaceLow, RoundedCornerShape(12.dp))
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
        SettingsRow(Icons.Filled.Devices, C.SecondaryContainer, if (C.dark) C.OnSecondaryContainer else C.Secondary,
            tr(lang, "devices"),
            if (P2p.state.inGroup) "${P2p.state.members.size} ${tr(lang, "members")} · ${P2p.state.myName}"
            else tr(lang, "devicesSub")) { nav.settingPage = "devices" }
        SettingsRow(Icons.Filled.Bluetooth, C.SecondaryContainer, if (C.dark) C.OnSecondaryContainer else C.Secondary, tr(lang, "printer"),
            if (s.printerName.isNotBlank()) s.printerName else tr(lang, "printerVia")) { nav.settingPage = "printer" }
        SettingsRow(Icons.Filled.Receipt, C.OnPrimaryContainer, C.Primary, tr(lang, "receiptTemplate"),
            tr(lang, "templateSub")) { nav.settingPage = "template" }
        SettingsRow(Icons.Filled.Inventory2, C.WarningContainer, C.Warning, tr(lang, "productList"),
            "${d.products.size} ${tr(lang, "products")} · $lowCount ${tr(lang, "lowStockCount")}") { nav.settingPage = "products" }
        SettingsRow(Icons.Filled.QrCode2, C.SuccessContainer, C.Success, tr(lang, "qrisStore"),
            if (s.qrisActive) tr(lang, "qrisActive") else tr(lang, "qrisInactive")) { nav.settingPage = "qris" }
        UpdateSection(lang)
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
        AlertDialog(onDismissRequest = { confirmAction = null }, containerColor = C.Card,
            shape = RoundedCornerShape(16.dp),
            title = { Text(if (confirmAction == "seed") tr(lang, "deleteSeed") else tr(lang, "resetAll"),
                fontFamily = Outfit, fontWeight = FontWeight.Bold, color = C.Text) },
            text = { Text(tr(lang, "areYouSure"), fontFamily = Hanken, color = C.Muted) },
            confirmButton = {
                TextButton(onClick = {
                    if (confirmAction == "seed") {
                        d.sales.removeAll { it.seed }; d.services.removeAll { it.seed }
                        d.products.removeAll { it.id in setOf("p1", "p2", "p3", "p4", "p5", "p6") }
                    } else {
                        // Reset returns to empty; settings (store/lang/theme) stay.
                        d.products = mutableListOf(); d.sales = mutableListOf()
                        d.services = mutableListOf(); d.nextInv = 1; d.nextSrv = 1
                    }
                    h.save(); confirmAction = null
                }) { Text(tr(lang, "delete"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) {
                    Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted)
                }
            })
    }
}

// small holder so Pengaturan actions can reach a Store without threading Context
object LocalContextHolder { lateinit var ctx: android.content.Context }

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

@Composable
fun StorePage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang
    var storeName by remember { mutableStateOf(s.storeName) }
    var address by remember { mutableStateOf(s.address) }
    var storeWa by remember { mutableStateOf(s.storeWa) }
    var cashier by remember { mutableStateOf(s.cashier) }
    var shift by remember { mutableStateOf(s.shift) }
    SubPage(tr(lang, "storeSettings"), lang, nav) {
        Field(tr(lang, "storeName"), storeName, { storeName = it })
        Field(tr(lang, "address"), address, { address = it })
        Field(tr(lang, "storeWa"), storeWa, { storeWa = it }, keyboard = KeyboardType.Phone)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(tr(lang, "cashier"), cashier, { cashier = it }, modifier = Modifier.weight(1f))
            Field(tr(lang, "shift"), shift, { shift = it }, modifier = Modifier.weight(1f))
        }
        SaveButton(lang, 0) {
            s.storeName = storeName.trim().ifBlank { s.storeName }; s.address = address.trim()
            s.storeWa = storeWa.trim(); s.cashier = cashier.trim(); s.shift = shift.trim(); h.save()
        }
    }
}

@Composable
fun TemplatePage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang
    var warranty by remember { mutableStateOf(s.warranty) }
    SubPage(tr(lang, "receiptTemplate"), lang, nav) {
        A3Card {
            Text(s.storeName.ifBlank { "A3 Cell" }.uppercase(), fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = C.Text)
            val sub = listOf(s.address, if (s.storeWa.isNotBlank()) "WA ${s.storeWa}" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank())
                Text(sub, fontFamily = Mono, fontSize = 12.sp, color = C.Muted)
        }
        Field(tr(lang, "warrantyNote"), warranty, { warranty = it }, singleLine = false)
        SaveButton(lang, 0) { s.warranty = warranty.trim(); h.save() }
    }
}

@Composable
fun PrinterPage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang; val ctx = LocalContext.current
    var printerName by remember { mutableStateOf(s.printerName) }
    SubPage(tr(lang, "printer"), lang, nav) {
        A3Card(bg = C.SecondaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Print, null, tint = C.OnSecondaryContainer, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr(lang, "printerVia"), fontFamily = Hanken, fontSize = 13.sp, color = C.OnSecondaryContainer)
            }
        }
        Field(tr(lang, "printerName"), printerName, { printerName = it }, hint = "RPP02N")
        SaveButton(lang, 0) { s.printerName = printerName.trim(); h.save() }
        PillButton(tr(lang, "testPrint"), C.Secondary, icon = Icons.Filled.Print,
            modifier = Modifier.fillMaxWidth()) {
            val lines = listOf(s.storeName.ifBlank { "A3 Cell" }.uppercase(), tr(lang, "testReceipt"), "-".repeat(32),
                "58mm · A3 Cell", fmtDateTime(System.currentTimeMillis(), lang))
            try { printReceipt(ctx, tr(lang, "testReceipt"), lines) }
            catch (e: Exception) { Toast.makeText(ctx, e.message ?: "Print error", Toast.LENGTH_LONG).show() }
        }
    }
}

@Composable
fun QrisPage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang; val ctx = LocalContext.current
    var merchant by remember { mutableStateOf(s.qrisMerchant) }
    var active by remember { mutableStateOf(s.qrisActive) }
    var imagePath by remember { mutableStateOf(s.qrisImage) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val dest = File(ctx.filesDir, "qris_image")
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { input.copyTo(it) }
                }
                imagePath = dest.absolutePath; s.qrisImage = imagePath; h.save()
            } catch (e: Exception) {
                Toast.makeText(ctx, e.message ?: "Error", Toast.LENGTH_LONG).show()
            }
        }
    }
    SubPage(tr(lang, "qrisStore"), lang, nav) {
        A3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "qrisStore"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = C.Text)
                    Text(if (active) tr(lang, "qrisActive") else tr(lang, "qrisInactive"),
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                }
                Switch(checked = active, onCheckedChange = { active = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                        checkedTrackColor = C.Success, uncheckedTrackColor = C.SurfaceContainer))
            }
        }
        Field(tr(lang, "merchantName"), merchant, { merchant = it })
        val imgFile = File(imagePath)
        if (imagePath.isNotEmpty() && imgFile.exists()) {
            val bmp = remember(imagePath, imgFile.lastModified()) { BitmapFactory.decodeFile(imgFile.absolutePath) }
            if (bmp != null) Image(bmp.asImageBitmap(), "QRIS",
                Modifier.size(220.dp).align(Alignment.CenterHorizontally))
        } else {
            Text(tr(lang, "qrisNoImage"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        }
        PillButton(tr(lang, "pickQrisImage"), C.Secondary, icon = Icons.Filled.QrCode2,
            modifier = Modifier.fillMaxWidth()) { picker.launch("image/*") }
        SaveButton(lang, 0) { s.qrisActive = active; s.qrisMerchant = merchant.trim(); h.save() }
    }
}

@Composable
fun ProductsPage(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Product?>(null) }
    var adding by remember { mutableStateOf(false) }
    SubPage(tr(lang, "productList"), lang, nav) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${d.products.size} ${tr(lang, "products")} · ${d.products.count { it.stock <= 2 }} ${tr(lang, "lowStockCount")}",
                fontFamily = Hanken, fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
            PillButton(tr(lang, "addProduct"), C.Primary, icon = Icons.Filled.Add) { adding = true }
        }
        Field(tr(lang, "searchProduct"), query, { query = it })
        d.products.filter { it.name.contains(query, true) }.forEach { p ->
            A3Card(onClick = { editing = p }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${if (p.category == "Sparepart") tr(lang, "sparepart") else tr(lang, "goods")} · ${tr(lang, "stock")} ${p.stock}",
                            fontFamily = Hanken, fontSize = 12.sp,
                            color = if (p.stock <= 2) C.Warning else C.Muted)
                    }
                    Text(rp(p.price), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = C.Text)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Edit, tr(lang, "editProduct"), tint = C.Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
    if (adding || editing != null) {
        ProductDialog(h, tick, editing, onDismiss = { adding = false; editing = null })
    }
}

@Composable
fun ProductDialog(h: Holder, tick: Int, existing: Product?, onDismiss: () -> Unit) {
    val d = h.data; val lang = d.settings.lang
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var category by remember { mutableStateOf(if (existing?.category == "Sparepart") 1 else 0) }
    var priceText by remember { mutableStateOf(existing?.price?.toString() ?: "") }
    var stockText by remember { mutableStateOf(existing?.stock?.toString() ?: "0") }
    var error by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = C.Card, shape = RoundedCornerShape(16.dp),
        title = { Text(if (existing == null) tr(lang, "addProduct") else tr(lang, "editProduct"),
            fontFamily = Outfit, fontWeight = FontWeight.Bold, color = C.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(tr(lang, "productName"), name, { name = it })
                Segmented(listOf(tr(lang, "goods"), tr(lang, "sparepart")), category) { category = it }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(tr(lang, "price"), priceText, { priceText = digitsOnly(it) },
                        modifier = Modifier.weight(1.4f), keyboard = KeyboardType.Number)
                    Field(tr(lang, "stock"), stockText, { stockText = digitsOnly(it) },
                        modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
                }
                if (error.isNotEmpty())
                    Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Error)
                if (existing != null) {
                    if (!confirmDelete) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, null, tint = C.Error, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "delete"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Error)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(lang, "deleteConfirm"), fontFamily = Hanken, fontSize = 13.sp,
                                color = C.Text, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                d.products.remove(existing); h.save(); onDismiss()
                            }) { Text(tr(lang, "delete"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Error) }
                            TextButton(onClick = { confirmDelete = false }) {
                                Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val price = parseMoney(priceText); val stock = stockText.toIntOrNull() ?: -1
                if (name.isBlank() || price <= 0 || stock < 0) {
                    error = tr(lang, "errProduct")
                } else {
                    val cat = if (category == 1) "Sparepart" else "Barang"
                    if (existing == null) d.products.add(Product(UUID.randomUUID().toString(), name.trim(), cat, price, stock))
                    else { existing.name = name.trim(); existing.category = cat; existing.price = price; existing.stock = stock }
                    h.save(); onDismiss()
                }
            }) { Text(tr(lang, "save"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted) }
        })
}
