package com.a3cell.kasir

// Tutup kas harian: tunai seharusnya, uang fisik, selisih, riwayat.

import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import java.util.UUID
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

// ---------- tutup kas logic ----------
data class CashFlow(
    val cashIn: Long, val qris: Long, val transfer: Long,
    val cashExpenses: Long, val cashRefunds: Long, val cashVoidReturns: Long,
    val activity: Boolean
) {
    val cashOut: Long get() = cashExpenses + cashRefunds + cashVoidReturns
    val expected: Long get() = cashIn - cashOut
}
fun cashFlow(d: AppData, dayStart: Long): CashFlow {
    val end = dayStart + 86400000L
    fun inDay(ts: Long) = ts in dayStart until end
    var cashIn = 0L; var qris = 0L; var transfer = 0L; var activity = false
    fun addPay(p: ServicePay) {
        if (!inDay(p.ts)) return
        activity = true
        when (p.method) { "Tunai" -> cashIn += p.amount; "QRIS" -> qris += p.amount
            else -> transfer += p.amount }
    }
    d.sales.filter { !it.voided }.forEach { s -> s.grossEvents().forEach(::addPay) }
    d.services.filter { !it.voided }.forEach { s -> s.payments.forEach(::addPay) }
    var cashExpenses = 0L
    d.expenses.forEach { e -> if (inDay(e.ts)) {
        activity = true; if (e.method == "Tunai") cashExpenses += e.amount } }
    var cashRefunds = 0L
    d.sales.filter { !it.voided }.forEach { s -> s.refunds.forEach { r ->
        if (inDay(r.ts)) { activity = true; if (r.method == "Tunai") cashRefunds += r.amount } } }
    // Void today of money paid before today: cash leaves the drawer today.
    // (Paid+voided same day nets to zero via exclusion, no double count.)
    var cashVoidReturns = 0L
    fun voidReturn(voidedAt: Long, voidMethod: String, pays: List<ServicePay>, refunds: List<RefundEvent>) {
        if (!inDay(voidedAt)) return
        activity = true
        if (voidMethod != "Tunai") return
        val before = pays.filter { it.ts < dayStart }.sumOf { it.amount } -
            refunds.filter { it.ts < dayStart }.sumOf { it.amount }
        if (before > 0) cashVoidReturns += before
    }
    d.sales.filter { it.voided }.forEach { voidReturn(it.voidedAt, it.voidMethod, it.grossEvents(), it.refunds) }
    d.services.filter { it.voided }.forEach { voidReturn(it.voidedAt, it.voidMethod, it.payments, emptyList()) }
    if (d.sales.any { inDay(it.ts) } || d.services.any { inDay(it.ts) }) activity = true
    return CashFlow(cashIn, qris, transfer, cashExpenses, cashRefunds, cashVoidReturns, activity)
}

// ---------- 5 tutup kas ----------
@Composable
fun ClosingPage(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var dayIdx by remember { mutableStateOf(0) } // 0 hari ini, 1 kemarin
    val dayStart = startOfDay(System.currentTimeMillis()) - dayIdx * 86400000L
    val existing = d.closings.firstOrNull { it.dayTs == dayStart }
    val flow = cashFlow(d, dayStart)
    var physicalText by remember(dayStart, existing?.id) {
        mutableStateOf(existing?.physical?.toString() ?: "") }
    var note by remember(dayStart, existing?.id) { mutableStateOf(existing?.note ?: "") }
    var reopened by remember(dayStart) { mutableStateOf(false) }
    var reopenReason by remember(dayStart) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val locked = existing != null && !reopened
    val physical = parseMoney(physicalText)
    val diff = physical - flow.expected
    SubScreen(tr(lang, "cashClosing"), tr(lang, "cashClosingSub"), lang,
        onBack = { nav.subPage = null }) {
        Segmented(listOf(tr(lang, "periodToday"),
            if (lang == "en") "Yesterday" else "Kemarin"), dayIdx) { dayIdx = it; error = "" }
        Text(fmtDate(dayStart, lang), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp, color = C.Muted)
        if (existing != null && locked)
            A3Card(bg = C.SuccessContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, tint = C.OnSuccessContainer,
                        modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${tr(lang, "closingDoneToday")} · ${fmtDateTime(existing.closedAt, lang)}",
                        fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        color = C.OnSuccessContainer)
                }
            }
        A3Card(modifier = Modifier.staggerIn(0)) {
            ReportRow(tr(lang, "cashInToday"), rp(flow.cashIn), C.Success)
            if (flow.cashExpenses > 0)
                ReportRow("${tr(lang, "expenses")} (${tr(lang, "cash")})",
                    "-" + rp(flow.cashExpenses), C.Error)
            if (flow.cashRefunds > 0)
                ReportRow("${tr(lang, "refundPartial")} (${tr(lang, "cash")})",
                    "-" + rp(flow.cashRefunds), C.Error)
            if (flow.cashVoidReturns > 0)
                ReportRow("Void (${tr(lang, "cash")})", "-" + rp(flow.cashVoidReturns), C.Error)
            ReportRow(tr(lang, "cashOutToday"), "-" + rp(flow.cashOut), C.Error)
            Spacer(Modifier.height(6.dp)); HorizontalDivider(color = C.Border); Spacer(Modifier.height(6.dp))
            Text(tr(lang, "expectedCash"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = C.Muted)
            AnimatedMoney(flow.expected, 26, C.Text)
            Spacer(Modifier.height(6.dp)); HorizontalDivider(color = C.Border); Spacer(Modifier.height(6.dp))
            Text(tr(lang, "qrisTransferSeparate"), fontFamily = Hanken,
                fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Muted)
            ReportRow("QRIS", rp(flow.qris), C.Secondary)
            ReportRow(tr(lang, "transfer"), rp(flow.transfer), C.Secondary)
        }
        if (locked) {
            A3Card {
                ReportRow(tr(lang, "physicalCash"), rp(existing!!.physical), C.Text)
                ReportRow(tr(lang, "cashDiff"),
                    (if (existing.difference > 0) "+" else "") + rp(existing.difference) + " · " +
                        tr(lang, when {
                            existing.difference == 0L -> "diffMatch"
                            existing.difference < 0 -> "diffShort"; else -> "diffOver" }),
                    when { existing.difference == 0L -> C.Success
                        existing.difference < 0 -> C.Error else -> C.WarningText })
                if (existing.note.isNotBlank())
                    Text(existing.note, fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
                if (existing.editedAt > 0)
                    Text("${tr(lang, "editedAt")} ${fmtDateTime(existing.editedAt, lang)}" +
                        if (existing.reopenReason.isNotBlank()) " · ${existing.reopenReason}" else "",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            }
            PillButton(tr(lang, "reopenClosing"), C.Warning, icon = Icons.Filled.LockOpen,
                modifier = Modifier.fillMaxWidth()) { reopened = true }
        } else {
            if (existing != null)
                Field(tr(lang, "reopenReason"), reopenReason, { reopenReason = it })
            Field(tr(lang, "physicalCash"), physicalText,
                { physicalText = digitsOnly(it) }, hint = "0", keyboard = KeyboardType.Number)
            if (physicalText.isNotEmpty())
                Text("${tr(lang, "cashDiff")}: " + (if (diff > 0) "+" else "") + rp(diff) +
                    " · " + tr(lang, when {
                        diff == 0L -> "diffMatch"; diff < 0 -> "diffShort"; else -> "diffOver" }),
                    fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = when { diff == 0L -> C.Success; diff < 0 -> C.Error
                        else -> C.WarningText })
            Field(tr(lang, "noteOpt"), note, { note = it })
            if (error.isNotEmpty())
                Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Error)
            PillButton(tr(lang, "saveClosing"), C.Primary, icon = Icons.Filled.PointOfSale,
                modifier = Modifier.fillMaxWidth(), successSound = true) {
                when {
                    physicalText.isBlank() -> error = tr(lang, "errPhysical")
                    existing != null && reopenReason.isBlank() -> error = tr(lang, "errReopenReason")
                    else -> {
                        val now = System.currentTimeMillis()
                        if (existing == null) {
                            d.closings.add(CashClosing(UUID.randomUUID().toString(), dayStart,
                                flow.expected, physical, diff, note.trim(), now,
                                cashIn = flow.cashIn, cashOut = flow.cashOut,
                                qrisTotal = flow.qris, transferTotal = flow.transfer))
                        } else {
                            existing.expectedCash = flow.expected; existing.physical = physical
                            existing.difference = diff; existing.note = note.trim()
                            existing.editedAt = now; existing.reopenReason = reopenReason.trim()
                            existing.cashIn = flow.cashIn; existing.cashOut = flow.cashOut
                            existing.qrisTotal = flow.qris; existing.transferTotal = flow.transfer
                        }
                        h.save(); error = ""; reopened = false; reopenReason = ""
                    }
                }
            }
        }
        SectionTitle(tr(lang, "closingHistory"))
        if (d.closings.isEmpty())
            Text(tr(lang, "noClosing"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        d.closings.sortedByDescending { it.dayTs }.forEachIndexed { i, c ->
            A3Card(modifier = Modifier.staggerIn(i.coerceAtMost(6))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fmtDate(c.dayTs, lang), fontFamily = Hanken,
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text,
                        modifier = Modifier.weight(1f))
                    if (c.seed) { Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted); Spacer(Modifier.width(6.dp)) }
                    Badge((if (c.difference > 0) "+" else "") + rp(c.difference),
                        when { c.difference == 0L -> C.SuccessContainer
                            c.difference < 0 -> C.WarningContainer else -> C.SecondaryContainer },
                        when { c.difference == 0L -> C.OnSuccessContainer
                            c.difference < 0 -> C.OnWarningContainer else -> C.OnSecondaryContainer })
                }
                Spacer(Modifier.height(4.dp))
                Text("${tr(lang, "expectedCash")}: ${rp(c.expectedCash)} · " +
                    "${tr(lang, "physicalCash")}: ${rp(c.physical)}",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                Text("QRIS ${rp(c.qrisTotal)} · ${tr(lang, "transfer")} ${rp(c.transferTotal)}" +
                    if (c.note.isNotBlank()) " · ${c.note}" else "",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
