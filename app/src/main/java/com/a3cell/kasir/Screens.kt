package com.a3cell.kasir

import android.graphics.BitmapFactory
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Calendar
import java.util.UUID

data class TxEntry(val ts: Long, val code: String, val status: String, val title: String,
                   val meta: String, val amount: Long, val seed: Boolean,
                   val sale: Sale? = null, val service: Service? = null)

fun txEntries(d: AppData, lang: String): List<TxEntry> {
    val list = mutableListOf<TxEntry>()
    d.sales.forEach { s ->
        val title = if (s.items.size > 1) s.items[0].name + " +" + (s.items.size - 1) else (s.items.firstOrNull()?.name ?: "-")
        list += TxEntry(s.ts, s.code, "Lunas", title,
            "${methodLabel(lang, s.method)} · ${fmtTime(s.ts)}", s.total, s.seed, sale = s)
    }
    d.services.forEach { s ->
        val meta = when (s.status) {
            "Selesai" -> "${s.customer} · ${tr(lang, "readyPickup")}"
            "Diambil" -> "${s.customer} · ${tr(lang, "pickedUp")}"
            else -> if (s.paid > 0) "${s.customer} · ${tr(lang, "dp")} ${rp(s.paid)}"
                    else "${s.customer} · ${fmtTime(s.ts)}"
        }
        list += TxEntry(s.ts, s.code, s.status, "${s.phone} · ${s.complaint}", meta, s.estimate, s.seed, service = s)
    }
    return list.sortedByDescending { it.ts }
}

@Composable
fun DashboardScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    val salesToday = d.sales.filter { isToday(it.ts) }
    val serviceIncome = d.services.flatMap { it.payments }.filter { isToday(it.ts) }.sumOf { it.amount }
    val retail = salesToday.sumOf { it.total }
    val txCount = salesToday.size + d.services.count { isToday(it.ts) }
    val low = d.products.filter { it.stock <= 2 }.sortedBy { it.stock }
    val queue = d.services.filter { it.status == "Menunggu" || it.status == "Dikerjakan" }.sortedByDescending { it.ts }
    val recent = txEntries(d, lang).take(5)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        A3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(lang, "todayRevenue"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
                Badge("$txCount ${tr(lang, "transactions")}", C.SuccessContainer, C.OnSuccessContainer)
            }
            Spacer(Modifier.height(4.dp))
            Text(rp(retail + serviceIncome), fontFamily = Outfit, fontWeight = FontWeight.Bold,
                fontSize = 30.sp, color = C.Text)
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = C.Border)
            Spacer(Modifier.height(12.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "retailSales"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    Text(rp(retail), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.Primary)
                }
                Box(Modifier.width(1.dp).height(36.dp).background(C.Border))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(tr(lang, "serviceIncome"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    Text(rp(serviceIncome), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.Secondary)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(tr(lang, "recordSale"), C.Primary, icon = Icons.Filled.AddShoppingCart,
                modifier = Modifier.weight(1f)) { nav.catatMode = 0; nav.tab = 1 }
            PillButton(tr(lang, "recordService"), C.Secondary, icon = Icons.Filled.Build,
                modifier = Modifier.weight(1f)) { nav.catatMode = 1; nav.tab = 1 }
        }
        if (low.isNotEmpty()) {
            A3Card(bg = C.WarningContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Inventory2, null, tint = C.OnWarningContainer, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tr(lang, "lowStockTitle"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp, color = C.OnWarningContainer)
                        Text(low.joinToString(" · ") { "${it.name} (${it.stock})" },
                            fontFamily = Hanken, fontSize = 13.sp, color = C.OnWarningContainer,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.background(Color.White.copy(alpha = .65f), RoundedCornerShape(999.dp))
                        .clickable { Sfx.tap(); nav.settingPage = "products"; nav.tab = 3 }
                        .padding(horizontal = 14.dp, vertical = 7.dp)) {
                        Text(tr(lang, "check"), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                            fontSize = 13.sp, color = C.OnWarningContainer)
                    }
                }
            }
        } else if (d.products.isNotEmpty()) {
            A3Card(bg = C.SuccessContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = C.OnSuccessContainer, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "stockSafe"), fontFamily = Hanken, fontSize = 13.sp, color = C.OnSuccessContainer)
                }
            }
        }
        StatistikCard(h, tick)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(lang, "serviceQueue"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp, color = C.Text)
            Spacer(Modifier.width(8.dp))
            Badge(queue.size.toString(), C.SecondaryContainer, C.OnSecondaryContainer)
            Spacer(Modifier.weight(1f))
            Text(tr(lang, "seeAll"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                color = C.Primary, modifier = Modifier.clickable { Sfx.tap(); nav.filter = 2; nav.tab = 2 }.padding(4.dp))
        }
        if (queue.isEmpty()) Text(tr(lang, "noQueue"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        queue.forEach { s ->
            TxRow(s.code, s.status, lang, "${s.phone} · ${s.complaint}", s.customer, s.estimate, s.seed) {
                nav.serviceCode = s.code
            }
        }
        SectionTitle(tr(lang, "recentActivity"), tr(lang, "history")) { nav.filter = 0; nav.tab = 2 }
        if (recent.isEmpty()) Text(tr(lang, "noActivity"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        recent.forEach { e ->
            TxRow(e.code, e.status, lang, e.title, e.meta, e.amount, e.seed) {
                if (e.sale != null) nav.saleCode = e.code else nav.serviceCode = e.code
            }
        }
        if (d.sales.any { it.seed } || d.services.any { it.seed })
            Text(tr(lang, "seedNote"), fontFamily = Hanken, fontSize = 11.sp, color = C.Muted,
                modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun CatatScreen(h: Holder, nav: Nav, tick: Int) {
    val lang = h.data.settings.lang
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr(lang, "recordTx"), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = C.Text)
        Text(tr(lang, "recordSub"), fontFamily = Hanken, fontSize = 14.sp, color = C.Muted)
        Segmented(listOf(tr(lang, "sale"), tr(lang, "service")), nav.catatMode,
            if (nav.catatMode == 0) C.Primary else C.Secondary) { nav.catatMode = it }
        if (nav.catatMode == 0) SaleForm(h, nav, tick) else ServiceForm(h, nav, tick)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun SaleForm(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var customer by remember { mutableStateOf("") }
    // Cart always starts empty (design v2: no pre-filled items).
    val cart = remember { mutableStateListOf<SaleItem>() }
    var method by remember { mutableStateOf(0) }
    var receivedText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    val methods = listOf("Tunai", "QRIS", "Transfer")
    val total = cart.sumOf { it.price * it.qty }
    val received = parseMoney(receivedText)
    val change = (received - total).coerceAtLeast(0)

    Field(tr(lang, "customerOpt"), customer, { customer = it }, hint = tr(lang, "customerHint"))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr(lang, "items"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
            color = C.Muted, modifier = Modifier.weight(1f))
        Text(tr(lang, "addItem"), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            color = C.Primary, modifier = Modifier.clickable { Sfx.tap(); showPicker = true }.padding(4.dp))
    }
    if (cart.isEmpty())
        Text(tr(lang, "errNoItems"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
    cart.forEachIndexed { idx, item ->
        val prod = d.products.firstOrNull { it.id == item.productId }
        A3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rp(item.price) + if (prod != null) " · ${tr(lang, "stock")} ${prod.stock}" else " · ${tr(lang, "manualItem")}",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                }
                IconButton(onClick = { Sfx.tap(); cart.removeAt(idx) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, tr(lang, "delete"), tint = C.Muted, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                QtyBtn(Icons.Filled.Remove) { if (item.qty > 1) { cart[idx] = item.copy(qty = item.qty - 1) } }
                Text(item.qty.toString(), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = C.Text, modifier = Modifier.padding(horizontal = 14.dp))
                QtyBtn(Icons.Filled.Add) {
                    val max = prod?.stock ?: 999
                    if (item.qty < max) cart[idx] = item.copy(qty = item.qty + 1)
                }
                Spacer(Modifier.weight(1f))
                Text(rp(item.price * item.qty), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                    fontSize = 14.sp, color = C.Text)
            }
        }
    }
    Text(tr(lang, "payMethod"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Muted)
    Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
    if (methods[method] == "QRIS") {
        A3Card(bg = C.SecondaryContainer) {
            Text(if (d.settings.qrisMerchant.isNotBlank()) "QRIS · " + d.settings.qrisMerchant else "QRIS", fontFamily = Hanken, fontWeight = FontWeight.Bold,
                fontSize = 14.sp, color = C.OnSecondaryContainer)
            Text(rp(total), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = C.OnSecondaryContainer)
            val imgFile = File(d.settings.qrisImage)
            if (d.settings.qrisActive && d.settings.qrisImage.isNotEmpty() && imgFile.exists()) {
                val bmp = remember(d.settings.qrisImage) { BitmapFactory.decodeFile(imgFile.absolutePath) }
                if (bmp != null) Image(bmp.asImageBitmap(), "QRIS",
                    Modifier.size(200.dp).align(Alignment.CenterHorizontally).padding(top = 8.dp))
                Text(tr(lang, "qrisScan"), fontFamily = Hanken, fontSize = 12.sp, color = C.OnSecondaryContainer)
            } else if (d.settings.qrisActive) {
                Text(tr(lang, "qrisNoImage"), fontFamily = Hanken, fontSize = 12.sp, color = C.OnSecondaryContainer)
            } else {
                Text(tr(lang, "qrisInactive"), fontFamily = Hanken, fontSize = 12.sp, color = C.OnSecondaryContainer)
            }
        }
    }
    if (methods[method] == "Tunai") {
        Field(tr(lang, "cashReceived"), receivedText, { receivedText = digitsOnly(it) },
            hint = "250000", keyboard = KeyboardType.Number)
        if (receivedText.isNotEmpty())
            Text("${tr(lang, "change")}: ${rp(change)}", fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = if (received >= total) C.Success else C.Error)
    }
    A3Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(lang, "totalBill"), fontFamily = Hanken, fontSize = 14.sp, color = C.Muted,
                modifier = Modifier.weight(1f))
            Text(rp(total), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = C.Text)
        }
    }
    if (error.isNotEmpty())
        Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Error)
    PillButton(tr(lang, "saveReceipt"), C.Primary, modifier = Modifier.fillMaxWidth(), successSound = true) {
        when {
            cart.isEmpty() -> error = tr(lang, "errNoItems")
            methods[method] == "Tunai" && received < total -> error = tr(lang, "errCashLess")
            else -> {
                val code = codePrefix("INV", d.nextInv); d.nextInv++
                cart.forEach { item ->
                    d.products.firstOrNull { it.id == item.productId }?.let {
                        it.stock = (it.stock - item.qty).coerceAtLeast(0)
                    }
                }
                val sale = Sale(code, System.currentTimeMillis(),
                    customer.ifBlank { if (lang == "en") "Walk-in Customer" else "Pelanggan Umum" },
                    cart.map { it.copy() }.toMutableList(), methods[method], total,
                    if (methods[method] == "Tunai") received else total,
                    if (methods[method] == "Tunai") change else 0)
                d.sales.add(sale); h.save()
                cart.clear(); customer = ""; receivedText = ""; error = ""
                nav.saleCode = code
            }
        }
    }
    if (showPicker) ItemPicker(h, tick, onDismiss = { showPicker = false }) { item ->
        val existing = cart.indexOfFirst { it.productId == item.productId && item.productId.isNotEmpty() }
        if (existing >= 0) {
            val prod = d.products.firstOrNull { it.id == item.productId }
            if (cart[existing].qty < (prod?.stock ?: 999))
                cart[existing] = cart[existing].copy(qty = cart[existing].qty + 1)
        } else cart.add(item)
        showPicker = false
    }
}

@Composable
fun QtyBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).background(C.SurfaceContainer, RoundedCornerShape(999.dp))
        .clickable { Sfx.tap(); onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = C.Text, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ItemPicker(h: Holder, tick: Int, onDismiss: () -> Unit, onPick: (SaleItem) -> Unit) {
    val d = h.data; val lang = d.settings.lang
    var query by remember { mutableStateOf("") }
    var manualName by remember { mutableStateOf("") }
    var manualPrice by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss,
        containerColor = C.Card, shape = RoundedCornerShape(16.dp),
        title = { Text(tr(lang, "pickItem"), fontFamily = Outfit, fontWeight = FontWeight.Bold, color = C.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(tr(lang, "searchProduct"), query, { query = it })
                if (d.products.isEmpty())
                    Text(tr(lang, "noCatalog"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
                d.products.filter { it.name.contains(query, true) }.forEach { p ->
                    val enabled = p.stock > 0
                    Row(Modifier.fillMaxWidth()
                        .background(C.Canvas, RoundedCornerShape(12.dp))
                        .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                        .clickable(enabled = enabled) { Sfx.tap(); onPick(SaleItem(p.id, p.name, p.price, 1)) }
                        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                                color = if (enabled) C.Text else C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${rp(p.price)} · ${tr(lang, "stock")} ${p.stock}" +
                                if (!enabled) " · ${tr(lang, "outOfStock")}" else "",
                                fontFamily = Hanken, fontSize = 11.sp, color = C.Muted)
                        }
                        if (enabled) Icon(Icons.Filled.AddCircle, null, tint = C.Primary, modifier = Modifier.size(20.dp))
                    }
                }
                HorizontalDivider(color = C.Border)
                Text("${tr(lang, "manualItem")} · ${tr(lang, "manualHint")}",
                    fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Muted)
                Field(tr(lang, "productName"), manualName, { manualName = it })
                Field(tr(lang, "price"), manualPrice, { manualPrice = digitsOnly(it) }, keyboard = KeyboardType.Number)
                PillButton(tr(lang, "addItem"), C.Secondary, modifier = Modifier.fillMaxWidth(),
                    enabled = manualName.isNotBlank() && parseMoney(manualPrice) > 0) {
                    onPick(SaleItem("", manualName.trim(), parseMoney(manualPrice), 1))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(lang, "close"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold, color = C.Primary)
            }
        })
}

@Composable
fun ServiceForm(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var name by remember { mutableStateOf("") }
    var wa by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var imei by remember { mutableStateOf("") }
    var complaint by remember { mutableStateOf("") }
    var estimateText by remember { mutableStateOf("") }
    var dpText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val estimate = parseMoney(estimateText); val dp = parseMoney(dpText)
    Field(tr(lang, "customerName"), name, { name = it }, hint = "Budi Santoso")
    Field(tr(lang, "waNumber"), wa, { wa = it }, hint = "0812...", keyboard = KeyboardType.Phone)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(tr(lang, "phoneType"), phone, { phone = it }, modifier = Modifier.weight(1.4f), hint = "iPhone 13")
        Field(tr(lang, "imei4"), imei, { imei = digitsOnly(it).take(4) },
            modifier = Modifier.weight(1f), hint = "4821", keyboard = KeyboardType.Number)
    }
    Field(tr(lang, "complaint"), complaint, { complaint = it }, hint = "Ganti LCD OLED", singleLine = false)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(tr(lang, "estimate"), estimateText, { estimateText = digitsOnly(it) },
            modifier = Modifier.weight(1f), hint = "1450000", keyboard = KeyboardType.Number)
        Field(tr(lang, "downPayment"), dpText, { dpText = digitsOnly(it) },
            modifier = Modifier.weight(1f), hint = "500000", keyboard = KeyboardType.Number)
    }
    if (estimate > 0)
        Text("${tr(lang, "remaining")}: ${rp((estimate - dp).coerceAtLeast(0))}",
            fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Secondary)
    if (error.isNotEmpty())
        Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Error)
    PillButton(tr(lang, "saveTicket"), C.Secondary, modifier = Modifier.fillMaxWidth(), successSound = true) {
        error = when {
            name.isBlank() -> tr(lang, "errName")
            phone.isBlank() -> tr(lang, "errPhone")
            imei.length != 4 -> tr(lang, "errImei")
            complaint.isBlank() -> tr(lang, "errComplaint")
            estimate <= 0 -> tr(lang, "errEstimate")
            dp > estimate -> tr(lang, "errDp")
            else -> ""
        }
        if (error.isEmpty()) {
            val code = P2p.serviceCode(d); d.nextSrv++
            val svc = Service(code, System.currentTimeMillis(), name.trim(), wa.trim(), phone.trim(),
                imei, complaint.trim(), estimate, "Menunggu",
                if (dp > 0) mutableListOf(ServicePay(dp, System.currentTimeMillis(), "Tunai")) else mutableListOf())
            P2p.onLocalServiceCreated(svc)
            d.services.add(svc); h.save()
            name = ""; wa = ""; phone = ""; imei = ""; complaint = ""; estimateText = ""; dpText = ""
            nav.serviceCode = code
        }
    }
}

@Composable
fun CatatanScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var query by remember { mutableStateOf("") }
    val all = txEntries(d, lang)
    val salesCount = all.count { it.sale != null }; val svcCount = all.count { it.service != null }
    val filtered = all.filter { e ->
        val typeOk = when (nav.filter) { 1 -> e.sale != null; 2 -> e.service != null; else -> true }
        val q = query.trim().lowercase()
        val searchOk = q.isEmpty() || e.code.lowercase().contains(q) || e.title.lowercase().contains(q) ||
            e.meta.lowercase().contains(q) ||
            (e.sale?.customer?.lowercase()?.contains(q) == true) ||
            (e.service?.customer?.lowercase()?.contains(q) == true) ||
            (e.service?.phone?.lowercase()?.contains(q) == true)
        typeOk && searchOk
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(lang, "salesRecords"), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                color = C.Text, modifier = Modifier.weight(1f))
            Badge(fmtDate(System.currentTimeMillis(), lang), C.SurfaceContainer, C.Muted)
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(tr(lang, "searchHint"), fontFamily = Hanken, fontSize = 14.sp, color = C.Muted.copy(alpha = .6f)) },
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = C.Muted) },
            shape = RoundedCornerShape(999.dp), singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Primary,
                unfocusedBorderColor = C.Border, focusedContainerColor = C.Card,
                unfocusedContainerColor = C.Card, cursorColor = C.Primary))
        Segmented(listOf("${tr(lang, "all")} (${all.size})", "${tr(lang, "sale")} ($salesCount)",
            "${tr(lang, "service")} ($svcCount)"), nav.filter) { nav.filter = it }
        if (filtered.isEmpty())
            Text(tr(lang, "noResults"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        filtered.forEach { e ->
            TxRow(e.code, e.status, lang, e.title, e.meta, e.amount, e.seed) {
                if (e.sale != null) nav.saleCode = e.code else nav.serviceCode = e.code
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// Statistik 7 Hari (design v2): current week Mon-Sun, stacked bars
// Penjualan (primary, bottom) + Servis (secondary, top), real omzet only:
// sales totals + service payments received, same definition as Omzet Hari Ini.
@Composable
fun StatistikCard(h: Holder, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    val dayMs = 24L * 60 * 60 * 1000
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val todayIdx = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Mon=0 .. Sun=6
    val monday = cal.timeInMillis - todayIdx * dayMs
    fun daySums(start: Long): Pair<Long, Long> {
        val end = start + dayMs
        val sale = d.sales.filter { it.ts in start until end }.sumOf { it.total }
        val svc = d.services.flatMap { it.payments }
            .filter { it.ts in start until end }.sumOf { it.amount }
        return sale to svc
    }
    val days = (0..6).map { daySums(monday + it * dayMs) }
    val weekTotal = days.sumOf { it.first + it.second }
    val prevTotal = (0..6).sumOf {
        val (a, b) = daySums(monday - (7 - it) * dayMs); a + b
    }
    val maxDay = days.maxOf { it.first + it.second }.coerceAtLeast(1)
    val dayNames = if (lang == "en") listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                   else listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
    val (trendText, trendBg, trendFg) = when {
        prevTotal == 0L && weekTotal > 0L ->
            Triple(tr(lang, "statFirstWeek"), C.SuccessContainer, C.OnSuccessContainer)
        prevTotal == 0L ->
            Triple("0% ${tr(lang, "statThisWeek")}", C.SurfaceContainer, C.Muted)
        else -> {
            val pct = Math.round((weekTotal - prevTotal) * 100.0 / prevTotal)
            val sign = if (pct > 0) "+" else ""
            if (pct >= 0) Triple("$sign$pct% ${tr(lang, "statThisWeek")}",
                C.SuccessContainer, C.OnSuccessContainer)
            else Triple("$pct% ${tr(lang, "statThisWeek")}",
                C.WarningContainer, C.OnWarningContainer)
        }
    }
    A3Card {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "statTitle"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Muted)
                Text(rp(weekTotal), fontFamily = Outfit, fontWeight = FontWeight.Bold,
                    fontSize = 22.sp, color = C.Text)
            }
            Badge(trendText, trendBg, trendFg)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, (sale, svc) ->
                val total = sale + svc
                val barH = (total.toFloat() / maxDay * 84f)
                val saleH = if (total > 0) (barH * sale / total).coerceAtLeast(if (sale > 0) 3f else 0f) else 0f
                val svcH = if (total > 0) (barH - saleH).coerceAtLeast(if (svc > 0) 3f else 0f) else 0f
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(88.dp), contentAlignment = Alignment.BottomCenter) {
                        if (total == 0L) {
                            Box(Modifier.width(20.dp).height(3.dp)
                                .background(C.SurfaceContainer, RoundedCornerShape(2.dp)))
                        } else {
                            Column(Modifier.width(20.dp),
                                verticalArrangement = Arrangement.Bottom) {
                                if (svc > 0)
                                    Box(Modifier.fillMaxWidth().height(svcH.dp)
                                        .background(C.Secondary, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)))
                                if (svc > 0 && sale > 0) Spacer(Modifier.height(2.dp))
                                if (sale > 0)
                                    Box(Modifier.fillMaxWidth().height(saleH.dp)
                                        .background(C.Primary, RoundedCornerShape(
                                            topStart = if (svc > 0) 0.dp else 3.dp,
                                            topEnd = if (svc > 0) 0.dp else 3.dp,
                                            bottomStart = 2.dp, bottomEnd = 2.dp)))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(dayNames[i], fontFamily = Hanken,
                        fontWeight = if (i == todayIdx) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.sp, color = if (i == todayIdx) C.Primary else C.Muted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = C.Border)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(C.Primary, RoundedCornerShape(999.dp)))
            Spacer(Modifier.width(6.dp))
            Text(tr(lang, "sale"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Spacer(Modifier.width(14.dp))
            Box(Modifier.size(10.dp).background(C.Secondary, RoundedCornerShape(999.dp)))
            Spacer(Modifier.width(6.dp))
            Text(tr(lang, "service"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Spacer(Modifier.weight(1f))
            Text("${tr(lang, "statToday")}: ${dayNames[todayIdx]}",
                fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
        }
    }
}
