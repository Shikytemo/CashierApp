package com.a3cell.kasir

// Piutang pelanggan: sisa, cicilan, ingatkan WA.

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

// ---------- shared helpers ----------
fun outstandingTotal(d: AppData): Long =
    d.sales.sumOf { it.remaining } + d.services.sumOf { it.remaining }
fun outstandingCount(d: AppData): Int =
    d.sales.count { it.remaining > 0 } + d.services.count { it.remaining > 0 }

data class DebtEntry(
    val code: String, val isSale: Boolean, val customer: String, val wa: String,
    val total: Long, val paid: Long, val remaining: Long, val dueTs: Long,
    val status: String, val seed: Boolean, val title: String, val ts: Long,
    val payments: List<ServicePay>
)
fun debtEntries(d: AppData): List<DebtEntry> {
    val out = mutableListOf<DebtEntry>()
    d.sales.filter { it.remaining > 0 }.forEach { s ->
        out += DebtEntry(s.code, true, s.customer, s.customerWa, s.total, s.paid,
            s.remaining, s.dueTs, s.debtStatus, s.seed,
            s.items.firstOrNull()?.name ?: "-", s.ts, s.receivedEvents())
    }
    d.services.filter { it.remaining > 0 }.forEach { s ->
        out += DebtEntry(s.code, false, s.customer, s.wa, s.estimate, s.paid,
            s.remaining, s.dueTs, s.debtStatus, s.seed,
            "${s.phone} · ${s.complaint}", s.ts, s.payments)
    }
    return out.sortedWith(compareBy({ if (it.dueTs > 0) it.dueTs else Long.MAX_VALUE }, { it.ts }))
}

fun debtWaText(d: AppData, e: DebtEntry): String {
    val lang = d.settings.lang
    val tpl = if (lang == "en" && d.settings.waDebtTemplate == DEFAULT_WA_DEBT)
        DEFAULT_WA_DEBT_EN else d.settings.waDebtTemplate
    return renderTemplate(tpl, mapOf(
        "nama" to e.customer, "tipe" to e.title, "kode" to e.code,
        "toko" to d.settings.storeName.ifBlank { "A3 Cell" },
        "sisa" to rp(e.remaining), "jatuh_tempo" to dueVar(d, e.dueTs)))
}
fun sendDebtReminder(ctx: Context, h: Holder, e: DebtEntry) {
    val lang = h.data.settings.lang
    if (e.wa.isBlank()) {
        Toast.makeText(ctx, tr(lang, "errWaEmpty"), Toast.LENGTH_LONG).show(); return
    }
    try { openWa(ctx, e.wa, debtWaText(h.data, e)) }
    catch (ex: Exception) { Toast.makeText(ctx, "WhatsApp tidak tersedia", Toast.LENGTH_LONG).show() }
}

// ---------- dashboard cards ----------

// ---------- piutang ----------
@Composable
fun PayInstallmentDialog(h: Holder, code: String, isSale: Boolean, onDismiss: () -> Unit) {
    val d = h.data; val lang = d.settings.lang
    val remaining = if (isSale) d.sales.firstOrNull { it.code == code }?.remaining ?: 0L
                    else d.services.firstOrNull { it.code == code }?.remaining ?: 0L
    var amountText by remember(code) { mutableStateOf(remaining.toString()) }
    var method by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf("") }
    val methods = listOf("Tunai", "QRIS", "Transfer")
    A3Dialog(onDismiss = onDismiss, title = "${tr(lang, "payInstallment")} · $code",
        confirmText = tr(lang, "confirm"), dismissText = tr(lang, "cancel"),
        onConfirm = {
            val amt = parseMoney(amountText)
            if (amt <= 0 || amt > remaining) { error = tr(lang, "errInstallment") }
            else {
                val pay = ServicePay(amt, System.currentTimeMillis(), methods[method],
                    UUID.randomUUID().toString())
                if (isSale) d.sales.firstOrNull { it.code == code }?.let {
                    it.payments.add(pay); it.hasPayments = true
                } else d.services.firstOrNull { it.code == code }?.payments?.add(pay)
                h.save(); Sfx.success(); onDismiss()
            }
        }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${tr(lang, "remaining")}: ${rp(remaining)}", fontFamily = Hanken,
                fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.Text)
            Field(tr(lang, "amount"), amountText, { amountText = digitsOnly(it) },
                keyboard = KeyboardType.Number)
            Text(tr(lang, "payMethod"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
            if (error.isNotEmpty())
                Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Error)
        }
    }
}

@Composable
fun PiutangScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    val debts = debtEntries(d)
    var paying by remember { mutableStateOf<DebtEntry?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackHeader(tr(lang, "debt"), tr(lang, "debtSub"), lang) { nav.subPage = null }
        A3Card(modifier = Modifier.staggerIn(0)) {
            Text(tr(lang, "outstandingNow"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = C.Muted)
            AnimatedMoney(outstandingTotal(d), 28,
                if (outstandingTotal(d) > 0) C.WarningText else C.Success)
            Text("${debts.size} ${tr(lang, "debtCount")}", fontFamily = Hanken,
                fontSize = 12.sp, color = C.Muted)
        }
        if (debts.isEmpty())
            Text(tr(lang, "noDebt"), fontFamily = Hanken, fontSize = 14.sp, color = C.Muted)
        debts.forEachIndexed { i, e ->
            val overdue = e.dueTs > 0 && startOfDay(e.dueTs) < startOfDay(System.currentTimeMillis())
            A3Card(modifier = Modifier.staggerIn(i.coerceAtMost(6)), onClick = {
                if (e.isSale) nav.saleCode = e.code else nav.serviceCode = e.code
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.code, fontFamily = Mono, fontWeight = FontWeight.Bold,
                        fontSize = 12.sp, color = C.Muted)
                    Spacer(Modifier.width(8.dp))
                    Badge(statusLabel(lang, e.status),
                        if (e.status == "Sebagian") C.SecondaryContainer else C.WarningContainer,
                        if (e.status == "Sebagian") C.OnSecondaryContainer else C.OnWarningContainer)
                    if (e.seed) { Spacer(Modifier.width(6.dp)); Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted) }
                    Spacer(Modifier.weight(1f))
                    Text(rp(e.remaining), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                        fontSize = 15.sp, color = C.WarningText)
                }
                Spacer(Modifier.height(6.dp))
                Text(e.customer, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${if (e.isSale) tr(lang, "sale") else tr(lang, "service")} · ${e.title}",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                ReportRow(tr(lang, "totalBill"), rp(e.total), C.Text)
                ReportRow(tr(lang, "paidAmount"), rp(e.paid), C.Text)
                if (e.dueTs > 0)
                    Text("${tr(lang, "dueDate")}: ${fmtDate(e.dueTs, lang)}" +
                        if (overdue) " · ${tr(lang, "overdue")}" else "",
                        fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                        color = if (overdue) C.Error else C.Muted)
                Spacer(Modifier.height(8.dp))
                Text(tr(lang, "installmentHistory"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Muted)
                if (e.payments.isEmpty())
                    Text(tr(lang, "noPaymentsYet"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                e.payments.forEach { p ->
                    Text("${fmtDateTime(p.ts, lang)} · ${methodLabel(lang, p.method)} · ${rp(p.amount)}",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Text)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(tr(lang, "payInstallment"), C.Primary, icon = Icons.Filled.Payment,
                        modifier = Modifier.weight(1f)) { paying = e }
                    PillButton(tr(lang, "remindWa"), C.Success, icon = Icons.Filled.Chat,
                        modifier = Modifier.weight(1f)) { sendDebtReminder(ctx, h, e) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    paying?.let { e -> PayInstallmentDialog(h, e.code, e.isSale) { paying = null } }
}
