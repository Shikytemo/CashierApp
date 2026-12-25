package com.a3cell.kasir

// Laporan omzet, laba kotor/bersih, pengeluaran, void, ekspor CSV/PDF.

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

// ---------- laporan ----------
data class PayEvent(val ts: Long, val code: String, val isSale: Boolean,
                    val customer: String, val method: String, val amount: Long)
data class ReportData(
    val start: Long, val end: Long, val events: List<PayEvent>,
    val omzet: Long, val salesReceived: Long, val serviceReceived: Long,
    val byMethod: Map<String, Long>, val salesCreated: Int, val servicesCreated: Int,
    val top: List<Triple<String, Int, Long>>, val statusCounts: Map<String, Int>,
    val salesProfit: Long, val missingCostItems: Int, val knownCostItems: Int,
    val serviceMargin: Long, val linkedServices: Int, val unlinkedServices: Int,
    val outstanding: Long, val outstandingCount: Int,
    val expenses: List<Expense> = emptyList(), val expenseTotal: Long = 0L,
    val voidSales: List<Sale> = emptyList(), val voidServices: List<Service> = emptyList(),
    val refundTotal: Long = 0L
) {
    val grossProfit: Long get() = salesProfit + serviceMargin
    val netProfit: Long get() = grossProfit - expenseTotal
    val hasKnownProfit: Boolean get() = knownCostItems > 0 || linkedServices > 0
}
fun computeReport(d: AppData, start: Long, end: Long): ReportData {
    val events = mutableListOf<PayEvent>()
    d.sales.forEach { s -> s.receivedEvents().forEach { p ->
        if (p.ts in start until end)
            events += PayEvent(p.ts, s.code, true, s.customer, p.method, p.amount)
    } }
    d.services.forEach { s -> s.receivedEvents().forEach { p ->
        if (p.ts in start until end)
            events += PayEvent(p.ts, s.code, false, s.customer, p.method, p.amount)
    } }
    events.sortBy { it.ts }
    val salesIn = d.sales.filter { !it.voided && it.ts in start until end }
    val servicesIn = d.services.filter { !it.voided && it.ts in start until end }
    val topMap = mutableMapOf<String, Pair<Int, Long>>()
    var salesProfit = 0L; var missing = 0; var known = 0
    salesIn.forEach { s -> s.items.forEach { i ->
        val cur = topMap[i.name] ?: (0 to 0L)
        topMap[i.name] = (cur.first + i.qty) to (cur.second + i.price * i.qty)
        if (i.cost > 0) { salesProfit += (i.price - i.cost) * i.qty; known++ } else missing++
    } }
    // Partial refunds in this period reduce sales profit pro-rata
    // (known-profit share of the refunded amount), matching omzet netting.
    d.sales.filter { !it.voided && it.total > 0 }.forEach { s ->
        val knownProfit = s.items.filter { it.cost > 0 }.sumOf { (it.price - it.cost) * it.qty }
        s.refunds.filter { it.ts in start until end }.forEach { r ->
            salesProfit -= knownProfit * r.amount / s.total
        }
    }
    var margin = 0L; var linked = 0; var unlinked = 0
    servicesIn.forEach { s ->
        if (s.sparepartCost > 0 && s.sparepartQty > 0) {
            margin += s.paid - s.sparepartCost * s.sparepartQty; linked++
        } else unlinked++
    }
    return ReportData(
        start, end, events,
        events.sumOf { it.amount },
        events.filter { it.isSale }.sumOf { it.amount },
        events.filter { !it.isSale }.sumOf { it.amount },
        listOf("Tunai", "QRIS", "Transfer").associateWith { m ->
            events.filter { it.method == m }.sumOf { it.amount } },
        salesIn.size, servicesIn.size,
        topMap.entries.map { Triple(it.key, it.value.first, it.value.second) }
            .sortedWith(compareByDescending<Triple<String, Int, Long>> { it.second }
                .thenByDescending { it.third }).take(5),
        listOf("Menunggu", "Dikerjakan", "Selesai", "Diambil")
            .associateWith { st -> servicesIn.count { it.status == st } },
        salesProfit, missing, known, margin, linked, unlinked,
        outstandingTotal(d), outstandingCount(d),
        d.expenses.filter { it.ts in start until end }.sortedBy { it.ts },
        d.expenses.filter { it.ts in start until end }.sumOf { it.amount },
        d.sales.filter { it.voided && it.voidedAt in start until end },
        d.services.filter { it.voided && it.voidedAt in start until end },
        d.sales.filter { !it.voided }.flatMap { it.refunds }
            .filter { it.ts in start until end }.sumOf { it.amount })
}


@Composable
fun ReportScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    var period by remember { mutableStateOf(0) }
    var fromText by remember { mutableStateOf(fmtDateInput(System.currentTimeMillis())) }
    var toText by remember { mutableStateOf(fmtDateInput(System.currentTimeMillis())) }
    var status by remember { mutableStateOf("") }
    val now = System.currentTimeMillis()
    val todayStart = startOfDay(now)
    var rangeError = false
    val (start, end) = when (period) {
        0 -> todayStart to todayStart + 86400000L
        1 -> (todayStart - 6 * 86400000L) to todayStart + 86400000L
        2 -> {
            val c = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val s0 = c.timeInMillis; c.add(Calendar.MONTH, 1); s0 to c.timeInMillis
        }
        else -> {
            val f = parseDateInput(fromText); val t = parseDateInput(toText)
            if (f == null || t == null || f > t) { rangeError = true; todayStart to todayStart + 86400000L }
            else f to t + 86400000L
        }
    }
    val r = remember(tick, period, fromText, toText) { computeReport(d, start, end) }
    val periodLabel = "${fmtDate(start, lang)} - ${fmtDate(end - 86400000L, lang)}"
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    fun shareFile(name: String, mime: String, bytes: ByteArray) {
        try {
            val dir = File(ctx.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, name); file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime; putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, name))
        } catch (e: Exception) { status = tr(lang, "exportFailed") }
    }
    val csvDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri)?.use {
                it.write(reportCsv(d, r, periodLabel).toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("no stream")
            Sfx.success(); status = tr(lang, "exportSaved")
        } catch (e: Exception) { status = tr(lang, "exportFailed") }
    }
    val pdfDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(reportPdf(d, r, periodLabel)) }
                ?: throw IllegalStateException("no stream")
            Sfx.success(); status = tr(lang, "exportSaved")
        } catch (e: Exception) { status = tr(lang, "exportFailed") }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackHeader(tr(lang, "report"), periodLabel, lang) { nav.subPage = null }
        Segmented(listOf(tr(lang, "periodToday"), tr(lang, "period7"),
            tr(lang, "periodMonth"), tr(lang, "periodCustom")), period) { period = it }
        if (period == 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(tr(lang, "dateFrom"), fromText, { fromText = it },
                    modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
                Field(tr(lang, "dateTo"), toText, { toText = it },
                    modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
            }
            if (rangeError)
                Text(tr(lang, "errDateRange"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Error)
        }
        A3Card(modifier = Modifier.staggerIn(0)) {
            Text(tr(lang, "omzet"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = C.Muted)
            AnimatedMoney(r.omzet, 28, C.Text)
            if (r.events.isEmpty())
                Text(tr(lang, "reportEmpty"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            Spacer(Modifier.height(10.dp)); HorizontalDivider(color = C.Border); Spacer(Modifier.height(10.dp))
            ReportRow(tr(lang, "salesReceived"), rp(r.salesReceived), C.Primary)
            ReportRow(tr(lang, "serviceReceived"), rp(r.serviceReceived), C.Secondary)
            Spacer(Modifier.height(6.dp))
            Text(tr(lang, "byMethod"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp, color = C.Muted)
            r.byMethod.forEach { (m, v) ->
                ReportRow(methodLabel(lang, m), rp(v), C.Text)
                val frac = if (r.omzet > 0) v.toFloat() / r.omzet else 0f
                Box(Modifier.fillMaxWidth().height(6.dp)
                    .background(C.SurfaceContainer, RoundedCornerShape(999.dp))) {
                    if (frac > 0f) Box(Modifier.fillMaxWidth(frac).height(6.dp)
                        .background(C.Primary, RoundedCornerShape(999.dp)))
                }
                Spacer(Modifier.height(4.dp))
            }
            ReportRow(tr(lang, "payCount"), r.events.size.toString(), C.Text)
            ReportRow(tr(lang, "avgPay"),
                rp(if (r.events.isEmpty()) 0L else r.omzet / r.events.size), C.Text)
            ReportRow(tr(lang, "salesCreated"), r.salesCreated.toString(), C.Text)
            ReportRow(tr(lang, "servicesCreated"), r.servicesCreated.toString(), C.Text)
        }
        A3Card(modifier = Modifier.staggerIn(1)) {
            Text(tr(lang, "grossProfit"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = C.Muted)
            if (r.hasKnownProfit) AnimatedMoney(r.grossProfit, 24, if (r.grossProfit >= 0) C.Success else C.Error)
            else Text(tr(lang, "costMissing"), fontFamily = Outfit, fontWeight = FontWeight.Bold,
                fontSize = 20.sp, color = C.WarningText)
            ReportRow(tr(lang, "salesProfit"), rp(r.salesProfit), C.Text)
            ReportRow(tr(lang, "serviceMargin"), rp(r.serviceMargin), if (r.serviceMargin >= 0) C.Text else C.Error)
            if (r.missingCostItems > 0)
                Text("${tr(lang, "costMissing")}: ${r.missingCostItems} ${tr(lang, "costMissingItems")}",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.WarningText)
            if (r.unlinkedServices > 0)
                Text("${tr(lang, "costMissing")}: ${r.unlinkedServices} ${tr(lang, "spareCostMissing")}",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.WarningText)
            Spacer(Modifier.height(6.dp)); HorizontalDivider(color = C.Border); Spacer(Modifier.height(6.dp))
            ReportRow(tr(lang, "expensesPeriod"), "-" + rp(r.expenseTotal), C.Error)
            if (r.refundTotal > 0)
                ReportRow(tr(lang, "refundPeriod"), rp(r.refundTotal), C.WarningText)
            Text(tr(lang, "netProfit"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = C.Muted)
            if (r.hasKnownProfit) AnimatedMoney(r.netProfit, 24,
                if (r.netProfit >= 0) C.Success else C.Error)
            else Text(tr(lang, "costMissing"), fontFamily = Outfit, fontWeight = FontWeight.Bold,
                fontSize = 20.sp, color = C.WarningText)
            Text(tr(lang, "netProfitSub"), fontFamily = Hanken, fontSize = 11.sp, color = C.Muted)
        }
        SectionTitle(tr(lang, "expenses"))
        A3Card(modifier = Modifier.staggerIn(2), onClick = { nav.subPage = "pengeluaran" }) {
            if (r.expenses.isEmpty())
                Text(tr(lang, "noExpenses"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            r.expenses.forEach { e ->
                ReportRow("${fmtDate(e.ts, lang)} · ${e.category}" +
                    if (e.note.isNotBlank()) " · ${e.note}" else "",
                    "-" + rp(e.amount), C.Error)
            }
            if (r.expenses.isNotEmpty())
                ReportRow(tr(lang, "expensesPeriod"), "-" + rp(r.expenseTotal), C.Error)
        }
        SectionTitle(tr(lang, "voidSection"))
        A3Card(modifier = Modifier.staggerIn(2)) {
            if (r.voidSales.isEmpty() && r.voidServices.isEmpty())
                Text(tr(lang, "noVoid"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            r.voidSales.forEach { v ->
                ReportRow("${v.code} · ${v.customer} · ${v.voidReason}", rp(v.total), C.Error)
            }
            r.voidServices.forEach { v ->
                ReportRow("${v.code} · ${v.customer} · ${v.voidReason}", rp(v.estimate), C.Error)
            }
        }
        A3Card(modifier = Modifier.staggerIn(2), onClick = { nav.subPage = "piutang" }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "outstandingNow"), fontFamily = Hanken,
                        fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Muted)
                    AnimatedMoney(r.outstanding, 20, if (r.outstanding > 0) C.WarningText else C.Success)
                }
                Badge("${r.outstandingCount} ${tr(lang, "debtCount")}",
                    C.WarningContainer, C.OnWarningContainer)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Filled.ChevronRight, null, tint = C.Muted, modifier = Modifier.size(20.dp))
            }
        }
        SectionTitle(tr(lang, "topProducts"))
        A3Card(modifier = Modifier.staggerIn(3)) {
            if (r.top.isEmpty())
                Text(tr(lang, "noTop"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            r.top.forEachIndexed { i, (name, qty, value) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", fontFamily = Mono, fontWeight = FontWeight.Bold,
                        fontSize = 13.sp, color = C.Primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, color = C.Text, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text("$qty ${tr(lang, "qtySold")}", fontFamily = Hanken,
                            fontSize = 12.sp, color = C.Muted)
                    }
                    Text(rp(value), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                        fontSize = 14.sp, color = C.Text)
                }
                if (i < r.top.size - 1) { Spacer(Modifier.height(8.dp)); HorizontalDivider(color = C.Border); Spacer(Modifier.height(8.dp)) }
            }
        }
        SectionTitle(tr(lang, "serviceByStatus"))
        A3Card(modifier = Modifier.staggerIn(4)) {
            r.statusCounts.entries.forEachIndexed { i, (st, n) ->
                val (bg, fg) = statusColors(st)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Badge(statusLabel(lang, st), bg, fg)
                    Spacer(Modifier.weight(1f))
                    Text(n.toString(), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                        fontSize = 15.sp, color = C.Text)
                }
                if (i < r.statusCounts.size - 1) Spacer(Modifier.height(8.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(tr(lang, "exportCsv"), C.Primary, icon = Icons.Filled.TableChart,
                modifier = Modifier.weight(1f), enabled = !rangeError) {
                csvDoc.launch("a3cell-laporan-$stamp.csv")
            }
            PillButton(tr(lang, "exportPdf"), C.Secondary, icon = Icons.Filled.PictureAsPdf,
                modifier = Modifier.weight(1f), enabled = !rangeError) {
                pdfDoc.launch("a3cell-laporan-$stamp.pdf")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(tr(lang, "shareCsv"), C.Card, fg = C.Text, icon = Icons.Filled.Share,
                modifier = Modifier.weight(1f), enabled = !rangeError) {
                shareFile("a3cell-laporan-$stamp.csv", "text/csv",
                    reportCsv(d, r, periodLabel).toByteArray(Charsets.UTF_8))
            }
            PillButton(tr(lang, "sharePdf"), C.Card, fg = C.Text, icon = Icons.Filled.Share,
                modifier = Modifier.weight(1f), enabled = !rangeError) {
                shareFile("a3cell-laporan-$stamp.pdf", "application/pdf",
                    reportPdf(d, r, periodLabel))
            }
        }
        if (status.isNotEmpty())
            Text(status, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                color = if (status == tr(lang, "exportSaved")) C.Success else C.Error)
        SectionTitle(tr(lang, "receivedPayments"))
        if (r.events.isEmpty())
            Text(tr(lang, "reportEmpty"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        r.events.reversed().forEachIndexed { i, e ->
            A3Card(modifier = Modifier.staggerIn(i.coerceAtMost(6))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${e.code} · ${e.customer}", fontFamily = Hanken,
                            fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Text,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${fmtDateTime(e.ts, lang)} · ${methodLabel(lang, e.method)} · " +
                            if (e.isSale) tr(lang, "sale") else tr(lang, "service"),
                            fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    }
                    Text(rp(e.amount), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                        fontSize = 14.sp, color = C.Text)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
@Composable
fun ReportRow(label: String, value: String, color: Color) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontFamily = Hanken, fontSize = 13.sp, color = C.Muted,
            modifier = Modifier.weight(1f))
        Text(value, fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = color)
    }
}
