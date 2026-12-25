package com.a3cell.kasir

// Form Catat Penjualan (pelanggan, item, tempo/piutang, QRIS/tunai).


import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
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

@Composable
fun SaleForm(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var customer by remember { mutableStateOf("") }
    // Cart always starts empty (design v2: no pre-filled items).
    val cart = remember { mutableStateListOf<SaleItem>() }
    var method by remember { mutableStateOf(0) }
    var tempo by remember { mutableStateOf(0) } // 0 lunas, 1 tempo/piutang
    var waText by remember { mutableStateOf("") }
    var dueText by remember { mutableStateOf("") }
    var paidNowText by remember { mutableStateOf("") }
    var receivedText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    var showCustPicker by remember { mutableStateOf(false) }
    val methods = listOf("Tunai", "QRIS", "Transfer")
    val total = cart.sumOf { it.price * it.qty }
    val received = parseMoney(receivedText)
    val change = (received - total).coerceAtLeast(0)

    Field(if (tempo == 1) tr(lang, "customerName") else tr(lang, "customerOpt"),
        customer, { customer = it }, hint = tr(lang, "customerHint"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom) {
        Field(if (tempo == 1) tr(lang, "customerWa") else tr(lang, "customerWaOpt"),
            waText, { waText = it }, modifier = Modifier.weight(1f), hint = "0812...",
            keyboard = KeyboardType.Phone)
        PillButton(tr(lang, "pickCustomer"), C.Card, fg = C.Text, icon = Icons.Filled.People,
            modifier = Modifier.weight(1f)) { showCustPicker = true }
    }
    Segmented(listOf(tr(lang, "payFull"), tr(lang, "payTempo")), tempo,
        if (tempo == 0) C.Primary else C.Warning) { tempo = it }
    if (tempo == 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(tr(lang, "paidNow"), paidNowText, { paidNowText = digitsOnly(it) },
                modifier = Modifier.weight(1f), hint = "0", keyboard = KeyboardType.Number)
            Field(tr(lang, "dueOpt"), dueText, { dueText = it },
                modifier = Modifier.weight(1f), hint = "31/12/2026", keyboard = KeyboardType.Number)
        }
        if (total > 0)
            Text("${tr(lang, "remaining")}: ${rp((total - parseMoney(paidNowText)).coerceAtLeast(0))}",
                fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Warning)
    }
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
        A3Card(modifier = Modifier.staggerIn(idx)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rp(item.price) + (if (prod != null) " · ${tr(lang, "stock")} ${prod.stock}" else " · ${tr(lang, "manualItem")}") +
                        if (item.warrantyDays > 0) " · ${tr(lang, "warranty")} ${item.warrantyDays} ${tr(lang, "daysAgo")}" else "",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                }
                IconButton(onClick = { Sfx.tap(); cart.removeAt(idx) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, tr(lang, "delete"), tint = C.Muted, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                QtyBtn(Icons.Filled.Remove) { if (item.qty > 1) { cart[idx] = item.copy(qty = item.qty - 1) } }
                Box(Modifier.padding(horizontal = 14.dp)) { RollingNumber(item.qty, C.Text) }
                QtyBtn(Icons.Filled.Add) {
                    val max = prod?.stock ?: 999
                    if (item.qty < max) cart[idx] = item.copy(qty = item.qty + 1)
                }
                Spacer(Modifier.weight(1f))
                AnimatedMoney(item.price * item.qty, 14, C.Text, Hanken)
            }
        }
    }
    Text(tr(lang, "payMethod"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Muted)
    Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
    if (methods[method] == "QRIS") {
        A3Card(bg = C.SecondaryContainer) {
            Text(if (d.settings.qrisMerchant.isNotBlank()) "QRIS · " + d.settings.qrisMerchant else "QRIS", fontFamily = Hanken, fontWeight = FontWeight.Bold,
                fontSize = 14.sp, color = C.OnSecondaryContainer)
            Text(rp(if (tempo == 1) parseMoney(paidNowText) else total), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = C.OnSecondaryContainer)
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
    if (methods[method] == "Tunai" && tempo == 0) {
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
            AnimatedMoney(total, 20, C.Text)
        }
    }
    if (error.isNotEmpty())
        Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Error)
    PillButton(tr(lang, "saveReceipt"), C.Primary, modifier = Modifier.fillMaxWidth(), successSound = true) {
        val paidNow = parseMoney(paidNowText)
        val dueTs = if (dueText.isBlank()) 0L else parseDateInput(dueText)
        when {
            cart.isEmpty() -> error = tr(lang, "errNoItems")
            tempo == 0 && methods[method] == "Tunai" && received < total -> error = tr(lang, "errCashLess")
            tempo == 1 && (customer.isBlank() || digitsOnly(waText).length < 9) ->
                error = tr(lang, "errDebtCustomer")
            tempo == 1 && paidNow > total -> error = tr(lang, "errInstallment")
            tempo == 1 && dueText.isNotBlank() && dueTs == null -> error = tr(lang, "errDate")
            else -> {
                val nowTs = System.currentTimeMillis()
                val code = codePrefix("INV", d.nextInv); d.nextInv++
                cart.forEach { item ->
                    d.products.firstOrNull { it.id == item.productId }?.let {
                        it.stock = (it.stock - item.qty).coerceAtLeast(0)
                    }
                }
                val paidAmount = if (tempo == 1) paidNow else total
                val sale = Sale(code, nowTs,
                    customer.ifBlank { if (lang == "en") "Walk-in Customer" else "Pelanggan Umum" },
                    cart.map { it.copy() }.toMutableList(), methods[method], total,
                    if (tempo == 1) paidNow
                    else if (methods[method] == "Tunai") received else total,
                    if (tempo == 0 && methods[method] == "Tunai") change else 0,
                    customerWa = waText.trim(),
                    dueTs = if (tempo == 1) (dueTs ?: 0L) else 0L,
                    payments = if (paidAmount > 0)
                        mutableListOf(ServicePay(paidAmount, nowTs, methods[method],
                            UUID.randomUUID().toString()))
                        else mutableListOf(),
                    hasPayments = true,
                    customerId = if (customer.isNotBlank())
                        ensureCustomer(d, customer, waText) else "")
                d.sales.add(sale); h.save()
                cart.clear(); customer = ""; receivedText = ""; waText = ""
                dueText = ""; paidNowText = ""; tempo = 0; error = ""
                nav.saleCode = code
            }
        }
    }
    if (showCustPicker) CustomerPickerDialog(h, onDismiss = { showCustPicker = false }) { c ->
        customer = c.name; waText = c.wa; showCustPicker = false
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
        .pressClickable(0.88f) { Sfx.tap(); onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = C.Text, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ItemPicker(h: Holder, tick: Int, onDismiss: () -> Unit, onPick: (SaleItem) -> Unit) {
    val d = h.data; val lang = d.settings.lang
    var query by remember { mutableStateOf("") }
    var manualName by remember { mutableStateOf("") }
    var manualPrice by remember { mutableStateOf("") }
    var manualCost by remember { mutableStateOf("") }
    A3Dialog(onDismiss = onDismiss, title = tr(lang, "pickItem"),
        dismissText = tr(lang, "close")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(tr(lang, "searchProduct"), query, { query = it })
                if (d.products.isEmpty())
                    Text(tr(lang, "noCatalog"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
                d.products.filter { it.name.contains(query, true) }.forEach { p ->
                    val enabled = p.stock > 0
                    Row(Modifier.fillMaxWidth()
                        .background(C.Canvas, RoundedCornerShape(12.dp))
                        .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                        .clickable(enabled = enabled) { Sfx.tap(); onPick(SaleItem(p.id, p.name, p.price, 1, p.cost,
                            if (p.warrantyDays > 0) p.warrantyDays else d.settings.warrantySaleDays)) }
                        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                                color = if (enabled) C.Text else C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${rp(p.price)} · ${tr(lang, "stock")} ${p.stock} · ${tr(lang, "costPrice")} " +
                                (if (p.cost > 0) rp(p.cost) else tr(lang, "costMissing")) +
                                " · ${tr(lang, "warranty")} " +
                                (if (p.warrantyDays > 0) p.warrantyDays else d.settings.warrantySaleDays) +
                                " ${tr(lang, "daysAgo")}" +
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
                Field(tr(lang, "manualCost"), manualCost, { manualCost = digitsOnly(it) }, keyboard = KeyboardType.Number)
                PillButton(tr(lang, "addItem"), C.Secondary, modifier = Modifier.fillMaxWidth(),
                    enabled = manualName.isNotBlank() && parseMoney(manualPrice) > 0) {
                    onPick(SaleItem("", manualName.trim(), parseMoney(manualPrice), 1, parseMoney(manualCost),
                        d.settings.warrantySaleDays))
                }
            }
    }
}
