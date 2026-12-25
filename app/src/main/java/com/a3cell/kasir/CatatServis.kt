package com.a3cell.kasir

// Form Catat Servis HP (pelanggan, sparepart, garansi, DP).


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
fun ServiceForm(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var name by remember { mutableStateOf("") }
    var wa by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var imei by remember { mutableStateOf("") }
    var complaint by remember { mutableStateOf("") }
    var estimateText by remember { mutableStateOf("") }
    var dpText by remember { mutableStateOf("") }
    var dueText by remember { mutableStateOf("") }
    var sparepart by remember { mutableStateOf<Product?>(null) }
    var showSparePicker by remember { mutableStateOf(false) }
    var showCustPicker by remember { mutableStateOf(false) }
    var warrantyText by remember { mutableStateOf(d.settings.warrantyServiceDays.toString()) }
    var error by remember { mutableStateOf("") }
    val estimate = parseMoney(estimateText); val dp = parseMoney(dpText)
    Field(tr(lang, "customerName"), name, { name = it }, hint = "Budi Santoso")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom) {
        Field(tr(lang, "waNumber"), wa, { wa = it }, modifier = Modifier.weight(1f),
            hint = "0812...", keyboard = KeyboardType.Phone)
        PillButton(tr(lang, "pickCustomer"), C.Card, fg = C.Text, icon = Icons.Filled.People,
            modifier = Modifier.weight(1f)) { showCustPicker = true }
    }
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
    A3Card(onClick = { showSparePicker = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Build, null, tint = C.Secondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "sparepartLink"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Text)
                Text(sparepart?.let { "${it.name} · ${tr(lang, "costPrice")} " +
                        if (it.cost > 0) rp(it.cost) else tr(lang, "costMissing") }
                    ?: tr(lang, "noSparepartLink"),
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = C.Muted, modifier = Modifier.size(20.dp))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(tr(lang, "dueOpt"), dueText, { dueText = it }, modifier = Modifier.weight(1.4f),
            hint = "31/12/2026", keyboard = KeyboardType.Number)
        Field(tr(lang, "warrantyDaysLabel"), warrantyText,
            { warrantyText = digitsOnly(it) }, modifier = Modifier.weight(1f),
            keyboard = KeyboardType.Number)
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
            dp < estimate && digitsOnly(wa).length < 9 -> tr(lang, "errDebtCustomer")
            dueText.isNotBlank() && parseDateInput(dueText) == null -> tr(lang, "errDate")
            else -> ""
        }
        if (error.isEmpty()) {
            val nowTs = System.currentTimeMillis()
            val code = codePrefix("SRV", d.nextSrv); d.nextSrv++
            val sp = sparepart
            if (sp != null) sp.stock = (sp.stock - 1).coerceAtLeast(0)
            val svc = Service(code, nowTs, name.trim(), wa.trim(), phone.trim(),
                imei, complaint.trim(), estimate, "Menunggu",
                if (dp > 0) mutableListOf(ServicePay(dp, nowTs, "Tunai",
                    UUID.randomUUID().toString())) else mutableListOf(),
                statusTs = nowTs,
                dueTs = if (dueText.isBlank()) 0L else (parseDateInput(dueText) ?: 0L),
                sparepartId = sp?.id ?: "", sparepartName = sp?.name ?: "",
                sparepartCost = sp?.cost ?: 0L, sparepartQty = if (sp != null) 1 else 0,
                customerId = ensureCustomer(d, name, wa),
                warrantyDays = (warrantyText.toIntOrNull() ?: d.settings.warrantyServiceDays)
                    .coerceIn(0, 3650))
            d.services.add(svc); h.save()
            name = ""; wa = ""; phone = ""; imei = ""; complaint = ""; estimateText = ""
            dpText = ""; dueText = ""; sparepart = null
            nav.serviceCode = code
        }
    }
    if (showCustPicker) CustomerPickerDialog(h, onDismiss = { showCustPicker = false }) { c ->
        name = c.name; wa = c.wa; showCustPicker = false
    }
    if (showSparePicker) SparepartPicker(h, onDismiss = { showSparePicker = false }) { p ->
        sparepart = p; showSparePicker = false
    }
}
