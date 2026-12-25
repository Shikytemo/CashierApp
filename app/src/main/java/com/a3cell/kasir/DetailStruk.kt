package com.a3cell.kasir

// Detail struk penjualan / tiket servis.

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
fun DetailScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    val sale = d.sales.firstOrNull { it.code == nav.saleCode }
    val service = d.services.firstOrNull { it.code == nav.serviceCode }
    var showSettle by remember { mutableStateOf(false) }
    var showPay by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackHeader(if (sale != null) tr(lang, "receiptTitle") else tr(lang, "ticketTitle"),
            sale?.code ?: service?.code ?: "", lang) { nav.saleCode = null; nav.serviceCode = null }
        val lines = receiptLines(d, sale, service)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(Modifier.staggerIn(1).widthIn(max = 340.dp).fillMaxWidth()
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
            when (if (service.voided) "VOID" else service.status) {
                "Menunggu" -> PillButton(tr(lang, "startWork"), C.Secondary, icon = Icons.Filled.Build,
                    modifier = Modifier.fillMaxWidth(), successSound = true) {
                    service.status = "Dikerjakan"; service.statusTs = System.currentTimeMillis(); h.save() }
                "Dikerjakan" -> PillButton(tr(lang, "markDone"), C.Success, icon = Icons.Filled.CheckCircle,
                    modifier = Modifier.fillMaxWidth(), successSound = true) {
                    service.status = "Selesai"; service.statusTs = System.currentTimeMillis(); h.save() }
                "Selesai" -> PillButton(tr(lang, "handover"), C.Primary, icon = Icons.Filled.PointOfSale,
                    modifier = Modifier.fillMaxWidth(), successSound = true) { showSettle = true }
            }
        }
        // Piutang / margin / riwayat pembayaran
        val debtRemaining = sale?.remaining ?: service?.remaining ?: 0L
        val debtPaid = sale?.paid ?: service?.paid ?: 0L
        val debtDue = sale?.dueTs ?: service?.dueTs ?: 0L
        val payHistory = sale?.grossEvents() ?: service?.payments ?: emptyList()
        A3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(lang, "debt"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
                Badge(statusLabel(lang, sale?.debtStatus ?: service?.debtStatus ?: "Lunas"),
                    if (debtRemaining > 0) C.WarningContainer else C.SuccessContainer,
                    if (debtRemaining > 0) C.OnWarningContainer else C.OnSuccessContainer)
            }
            Spacer(Modifier.height(6.dp))
            ReportRow(tr(lang, "paidAmount"), rp(debtPaid), C.Text)
            ReportRow(tr(lang, "remaining"), rp(debtRemaining),
                if (debtRemaining > 0) C.WarningText else C.Success)
            if (debtDue > 0)
                ReportRow(tr(lang, "dueDate"), fmtDate(debtDue, lang), C.Text)
            if (service != null) {
                if (service.sparepartName.isNotBlank()) {
                    ReportRow(tr(lang, "linkedSparepart"),
                        "${service.sparepartName} x${service.sparepartQty}", C.Text)
                    if (service.sparepartCost > 0)
                        ReportRow(tr(lang, "margin"),
                            rp(service.paid - service.sparepartCost * service.sparepartQty),
                            if (service.paid - service.sparepartCost * service.sparepartQty >= 0)
                                C.Success else C.Error)
                    else
                        Text("${tr(lang, "costMissing")}: ${tr(lang, "spareCostMissing")}",
                            fontFamily = Hanken, fontSize = 12.sp, color = C.WarningText)
                } else {
                    Text(tr(lang, "noSparepartLink"), fontFamily = Hanken,
                        fontSize = 12.sp, color = C.Muted)
                }
                if (service.lastRemindedTs > 0)
                    Text("${tr(lang, "alreadyReminded")} · ${fmtDateTime(service.lastRemindedTs, lang)}",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Success)
            }
            if (sale != null) {
                val knownProfit = sale.items.filter { it.cost > 0 }
                    .sumOf { (it.price - it.cost) * it.qty }
                val missingItems = sale.items.count { it.cost <= 0 }
                if (sale.items.any { it.cost > 0 })
                    ReportRow(tr(lang, "salesProfit"), rp(knownProfit), C.Success)
                if (missingItems > 0)
                    Text("${tr(lang, "costMissing")}: $missingItems ${tr(lang, "costMissingItems")}",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.WarningText)
            }
            Spacer(Modifier.height(8.dp))
            Text(tr(lang, "installmentHistory"), fontFamily = Hanken,
                fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Muted)
            if (payHistory.isEmpty())
                Text(tr(lang, "noPaymentsYet"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            payHistory.forEach { pay ->
                Text("${fmtDateTime(pay.ts, lang)} · ${methodLabel(lang, pay.method)} · ${rp(pay.amount)}",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Text)
            }
            if (debtRemaining > 0) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(tr(lang, "payInstallment"), C.Primary, icon = Icons.Filled.Payment,
                        modifier = Modifier.weight(1f)) { showPay = true }
                    PillButton(tr(lang, "remindWa"), C.Success, icon = Icons.Filled.Chat,
                        modifier = Modifier.weight(1f)) {
                        val entry = debtEntries(d).firstOrNull {
                            it.code == (sale?.code ?: service?.code) }
                        if (entry != null) sendDebtReminder(ctx, h, entry)
                    }
                }
            }
            if (service != null && service.status == "Selesai") {
                Spacer(Modifier.height(10.dp))
                PillButton(tr(lang, "remindWa"), C.Success, icon = Icons.Filled.NotificationsActive,
                    modifier = Modifier.fillMaxWidth()) { sendServiceReminder(ctx, h, service) }
            }
        }
        // Garansi info (end date + aktif/berakhir) for this transaction.
        val warranties = warrantyEntries(d).filter {
            it.code == (sale?.code ?: service?.code) }
        if (warranties.isNotEmpty() || service?.warrantyClaimOf?.isNotBlank() == true) {
            A3Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.VerifiedUser, null, tint = C.Success,
                        modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "warranty"), fontFamily = Hanken,
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text)
                }
                if (service?.warrantyClaimOf?.isNotBlank() == true)
                    Text("${tr(lang, "warrantyClaimOf")} ${service.warrantyClaimOf}",
                        fontFamily = Hanken, fontSize = 13.sp, color = C.Secondary)
                warranties.forEach { w ->
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(w.title, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp, color = C.Text, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text("${tr(lang, "warrantyUntil")} ${fmtDate(w.endTs, lang)}",
                                fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                        }
                        Badge(when {
                            w.voided -> "VOID"
                            w.active -> "${tr(lang, "activeShort")} · ${w.daysLeft} ${tr(lang, "warrantyDaysLeft")}"
                            else -> tr(lang, "warrantyExpired")
                        }, if (w.active) C.SuccessContainer else C.SurfaceContainer,
                            if (w.active) C.OnSuccessContainer else C.Muted)
                    }
                }
            }
        }
        if (service != null) PhotoSection(h, service)
        VoidRefundSection(h, sale, service)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(tr(lang, "print58"), C.Primary, icon = Icons.Filled.Print, modifier = Modifier.weight(1f)) {
                try { printReceipt(ctx, (sale?.code ?: service?.code ?: "A3 Cell"), lines) }
                catch (e: Exception) { Toast.makeText(ctx, e.message ?: "Print error", Toast.LENGTH_LONG).show() }
            }
            // Kirim WA (design v2): outlined secondary button, share icon secondary.
            Row(Modifier.weight(1f).height(48.dp)
                .background(C.Card, RoundedCornerShape(999.dp))
                .border(1.dp, C.Border, RoundedCornerShape(999.dp))
                .pressClickable(0.97f) {
                    Sfx.tap()
                    try { openWa(ctx, service?.wa ?: sale?.customerWa ?: "", lines.joinToString("\n")) }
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
    if (showPay) {
        val code = sale?.code ?: service?.code
        if (code != null) PayInstallmentDialog(h, code, sale != null) { showPay = false }
        else showPay = false
    }
    if (showSettle && service != null) {
        var method by remember { mutableStateOf(0) }
        var settleTempo by remember { mutableStateOf(0) }
        val methods = listOf("Tunai", "QRIS", "Transfer")
        A3Dialog(onDismiss = { showSettle = false }, title = tr(lang, "handover"),
            confirmText = tr(lang, "confirm"), dismissText = tr(lang, "cancel"),
            onConfirm = {
                    Sfx.success()
                    if (service.remaining > 0 && settleTempo == 0) {
                        val pay = ServicePay(service.remaining, System.currentTimeMillis(),
                            methods[method], java.util.UUID.randomUUID().toString())
                        service.payments.add(pay)
                    }
                    // Tempo: handed over with balance left as piutang.
                    service.status = "Diambil"; service.statusTs = System.currentTimeMillis(); h.save()
                    showSettle = false
            }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${tr(lang, "finalPay")}: ${rp(service.remaining)}",
                        fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.Text)
                    if (service.remaining > 0) {
                        Segmented(listOf(tr(lang, "payFull"), tr(lang, "payTempo")), settleTempo,
                            if (settleTempo == 0) C.Primary else C.Warning) { settleTempo = it }
                        if (settleTempo == 0) {
                            Text(tr(lang, "payMethod"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                            Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
                        } else {
                            Text("${tr(lang, "remaining")}: ${rp(service.remaining)} · ${tr(lang, "debt")}",
                                fontFamily = Hanken, fontSize = 13.sp, color = C.WarningText)
                        }
                    }
                }
        }
    }
}
