package com.a3cell.kasir

// Ekspor laporan CSV & PDF (total sama dengan layar Laporan).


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

private fun csvCell(v: String): String =
    if (v.any { it == ',' || it == '"' || it == '\n' || it == ';' })
        "\"" + v.replace("\"", "\"\"") + "\"" else v
private fun csvRow(vararg cells: String): String = cells.joinToString(",") { csvCell(it) }

fun reportCsv(d: AppData, r: ReportData, periodLabel: String): String {
    val lang = d.settings.lang
    fun L(id: String, en: String) = if (lang == "en") en else id
    val sb = StringBuilder()
    sb.append("\uFEFF") // BOM so Excel reads UTF-8 correctly
    sb.appendLine(csvRow(L("Laporan", "Report"), d.settings.storeName.ifBlank { "A3 Cell" }))
    sb.appendLine(csvRow(L("Periode", "Period"), periodLabel))
    sb.appendLine(csvRow(L("Dibuat", "Generated"), fmtDateTime(System.currentTimeMillis(), lang)))
    sb.appendLine()
    sb.appendLine(csvRow(L("Ringkasan", "Summary"), L("Jumlah (Rp)", "Amount (Rp)")))
    sb.appendLine(csvRow(tr(lang, "omzet"), r.omzet.toString()))
    sb.appendLine(csvRow(tr(lang, "salesReceived"), r.salesReceived.toString()))
    sb.appendLine(csvRow(tr(lang, "serviceReceived"), r.serviceReceived.toString()))
    r.byMethod.forEach { (m, v) ->
        sb.appendLine(csvRow("${tr(lang, "byMethod")}: ${methodLabel(lang, m)}", v.toString()))
    }
    sb.appendLine(csvRow(tr(lang, "payCount"), r.events.size.toString()))
    sb.appendLine(csvRow(tr(lang, "avgPay"),
        (if (r.events.isEmpty()) 0L else r.omzet / r.events.size).toString()))
    sb.appendLine(csvRow(tr(lang, "salesCreated"), r.salesCreated.toString()))
    sb.appendLine(csvRow(tr(lang, "servicesCreated"), r.servicesCreated.toString()))
    sb.appendLine(csvRow(tr(lang, "salesProfit"), r.salesProfit.toString()))
    sb.appendLine(csvRow(tr(lang, "serviceMargin"), r.serviceMargin.toString()))
    sb.appendLine(csvRow(tr(lang, "grossProfit"), r.grossProfit.toString()))
    sb.appendLine(csvRow(tr(lang, "expensesPeriod"), r.expenseTotal.toString()))
    sb.appendLine(csvRow(tr(lang, "netProfit"), r.netProfit.toString()))
    if (r.refundTotal > 0)
        sb.appendLine(csvRow(tr(lang, "refundPeriod"), r.refundTotal.toString()))
    if (r.missingCostItems > 0)
        sb.appendLine(csvRow(tr(lang, "costMissing"),
            "${r.missingCostItems} ${tr(lang, "costMissingItems")}"))
    if (r.unlinkedServices > 0)
        sb.appendLine(csvRow(tr(lang, "costMissing"),
            "${r.unlinkedServices} ${tr(lang, "spareCostMissing")}"))
    sb.appendLine(csvRow(tr(lang, "outstandingNow"), r.outstanding.toString()))
    sb.appendLine()
    sb.appendLine(csvRow(tr(lang, "topProducts"), "Qty", L("Nilai (Rp)", "Value (Rp)")))
    r.top.forEach { (name, qty, value) -> sb.appendLine(csvRow(name, qty.toString(), value.toString())) }
    sb.appendLine()
    sb.appendLine(csvRow(tr(lang, "serviceByStatus"), L("Jumlah", "Count")))
    r.statusCounts.forEach { (st, n) -> sb.appendLine(csvRow(statusLabel(lang, st), n.toString())) }
    sb.appendLine()
    sb.appendLine(csvRow(tr(lang, "date"), L("Kode", "Code"), L("Jenis", "Type"),
        tr(lang, "customerName"), tr(lang, "payMethod"), L("Jumlah (Rp)", "Amount (Rp)")))
    r.events.forEach { e ->
        sb.appendLine(csvRow(fmtDateTime(e.ts, lang), e.code,
            if (e.isSale) tr(lang, "sale") else tr(lang, "service"),
            e.customer, methodLabel(lang, e.method), e.amount.toString()))
    }
    sb.appendLine(csvRow("", "", "", "", L("TOTAL", "TOTAL"), r.omzet.toString()))
    sb.appendLine()
    sb.appendLine(csvRow(tr(lang, "expenses"), tr(lang, "date"), tr(lang, "expenseCategory"),
        tr(lang, "payMethod"), L("Catatan", "Note"), L("Jumlah (Rp)", "Amount (Rp)")))
    r.expenses.forEach { e ->
        sb.appendLine(csvRow("", fmtDateTime(e.ts, lang), e.category,
            methodLabel(lang, e.method), e.note, e.amount.toString()))
    }
    sb.appendLine(csvRow("", "", "", "", L("TOTAL", "TOTAL"), r.expenseTotal.toString()))
    sb.appendLine()
    sb.appendLine(csvRow(tr(lang, "voidSection"), L("Kode", "Code"), L("Jenis", "Type"),
        tr(lang, "customerName"), L("Alasan", "Reason"), L("Nilai (Rp)", "Value (Rp)")))
    r.voidSales.forEach { v ->
        sb.appendLine(csvRow("", v.code, tr(lang, "sale"), v.customer, v.voidReason, v.total.toString()))
    }
    r.voidServices.forEach { v ->
        sb.appendLine(csvRow("", v.code, tr(lang, "service"), v.customer, v.voidReason, v.estimate.toString()))
    }
    sb.appendLine()
    sb.appendLine(csvRow(tr(lang, "outstandingNow"), L("Kode", "Code"), L("Jenis", "Type"),
        tr(lang, "customerName"), "WA", L("Total (Rp)", "Total (Rp)"),
        L("Dibayar (Rp)", "Paid (Rp)"), L("Sisa (Rp)", "Balance (Rp)"),
        tr(lang, "dueDate"), tr(lang, "status")))
    debtEntries(d).forEach { e ->
        sb.appendLine(csvRow("", e.code, if (e.isSale) tr(lang, "sale") else tr(lang, "service"),
            e.customer, e.wa, e.total.toString(), e.paid.toString(), e.remaining.toString(),
            if (e.dueTs > 0) fmtDate(e.dueTs, lang) else "", statusLabel(lang, e.status)))
    }
    sb.appendLine(csvRow("", "", "", "", "", "", "",
        r.outstanding.toString(), "", ""))
    return sb.toString()
}

fun reportPdf(d: AppData, r: ReportData, periodLabel: String): ByteArray {
    val lang = d.settings.lang
    fun L(id: String, en: String) = if (lang == "en") en else id
    val lines = mutableListOf<Pair<String, Float>>() // text to size, 16=title 12=head 10=body
    lines += "${tr(lang, "report")} ${d.settings.storeName.ifBlank { "A3 Cell" }}" to 16f
    lines += "${L("Periode", "Period")}: $periodLabel" to 10f
    lines += "${L("Dibuat", "Generated")}: ${fmtDateTime(System.currentTimeMillis(), lang)}" to 10f
    lines += "" to 10f
    lines += "${tr(lang, "omzet")}: ${rp(r.omzet)}" to 12f
    lines += "${tr(lang, "salesReceived")}: ${rp(r.salesReceived)}" to 10f
    lines += "${tr(lang, "serviceReceived")}: ${rp(r.serviceReceived)}" to 10f
    r.byMethod.forEach { (m, v) ->
        lines += "  ${methodLabel(lang, m)}: ${rp(v)}" to 10f
    }
    lines += "${tr(lang, "payCount")}: ${r.events.size}" to 10f
    lines += "${tr(lang, "avgPay")}: ${rp(if (r.events.isEmpty()) 0L else r.omzet / r.events.size)}" to 10f
    lines += "${tr(lang, "salesCreated")}: ${r.salesCreated} · ${tr(lang, "servicesCreated")}: ${r.servicesCreated}" to 10f
    lines += "" to 10f
    lines += "${tr(lang, "grossProfit")}: " +
        (if (r.hasKnownProfit) rp(r.grossProfit) else tr(lang, "costMissing")) to 12f
    lines += "${tr(lang, "salesProfit")}: ${rp(r.salesProfit)}" to 10f
    lines += "${tr(lang, "serviceMargin")}: ${rp(r.serviceMargin)}" to 10f
    lines += "${tr(lang, "expensesPeriod")}: -${rp(r.expenseTotal)}" to 10f
    lines += "${tr(lang, "netProfit")}: " +
        (if (r.hasKnownProfit) rp(r.netProfit) else tr(lang, "costMissing")) to 12f
    if (r.refundTotal > 0)
        lines += "${tr(lang, "refundPeriod")}: ${rp(r.refundTotal)}" to 10f
    if (r.missingCostItems > 0)
        lines += "${tr(lang, "costMissing")}: ${r.missingCostItems} ${tr(lang, "costMissingItems")}" to 10f
    if (r.unlinkedServices > 0)
        lines += "${tr(lang, "costMissing")}: ${r.unlinkedServices} ${tr(lang, "spareCostMissing")}" to 10f
    lines += "${tr(lang, "outstandingNow")}: ${rp(r.outstanding)} (${r.outstandingCount} ${tr(lang, "debtCount")})" to 10f
    lines += "" to 10f
    lines += tr(lang, "topProducts") to 12f
    if (r.top.isEmpty()) lines += tr(lang, "noTop") to 10f
    r.top.forEach { (name, qty, value) -> lines += "  $name — $qty ${tr(lang, "qtySold")} · ${rp(value)}" to 10f }
    lines += "" to 10f
    lines += tr(lang, "serviceByStatus") to 12f
    r.statusCounts.forEach { (st, n) -> lines += "  ${statusLabel(lang, st)}: $n" to 10f }
    lines += "" to 10f
    lines += tr(lang, "receivedPayments") to 12f
    r.events.forEach { e ->
        lines += "${fmtDateTime(e.ts, lang)}  ${e.code}  ${e.customer}  " +
            "${methodLabel(lang, e.method)}  ${rp(e.amount)}" to 10f
    }
    lines += "TOTAL: ${rp(r.omzet)}" to 12f
    if (r.expenses.isNotEmpty()) {
        lines += "" to 10f
        lines += tr(lang, "expenses") to 12f
        r.expenses.forEach { e ->
            lines += ("${fmtDate(e.ts, lang)}  ${e.category}  ${methodLabel(lang, e.method)}  " +
                "-${rp(e.amount)}" + if (e.note.isNotBlank()) "  ${e.note}" else "") to 10f
        }
        lines += "TOTAL: -${rp(r.expenseTotal)}" to 12f
    }
    if (r.voidSales.isNotEmpty() || r.voidServices.isNotEmpty()) {
        lines += "" to 10f
        lines += tr(lang, "voidSection") to 12f
        r.voidSales.forEach { v -> lines += "${v.code}  ${v.customer}  VOID  ${v.voidReason}  ${rp(v.total)}" to 10f }
        r.voidServices.forEach { v -> lines += "${v.code}  ${v.customer}  VOID  ${v.voidReason}  ${rp(v.estimate)}" to 10f }
    }
    val debts = debtEntries(d)
    if (debts.isNotEmpty()) {
        lines += "" to 10f
        lines += tr(lang, "outstandingNow") to 12f
        debts.forEach { e ->
            lines += "${e.code}  ${e.customer}  ${L("sisa", "balance")} ${rp(e.remaining)}" +
                (if (e.dueTs > 0) "  ${tr(lang, "dueDate")} ${fmtDate(e.dueTs, lang)}" else "") to 10f
        }
    }
    val doc = PdfDocument()
    val pageW = 595; val pageH = 842; val margin = 42f
    var pageNo = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
    var y = 56f
    val paint = Paint().apply { color = android.graphics.Color.BLACK; isAntiAlias = true }
    for ((text, size) in lines) {
        paint.textSize = size
        paint.typeface = if (size >= 12f) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val wrapped = mutableListOf<String>()
        var rest = text
        if (rest.isEmpty()) wrapped += ""
        while (rest.isNotEmpty()) {
            val n = paint.breakText(rest, true, pageW - margin * 2, null).coerceAtLeast(1)
            wrapped += rest.substring(0, n); rest = rest.substring(n).trimStart()
        }
        for (w in wrapped) {
            if (y > pageH - 48f) {
                doc.finishPage(page); pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
                y = 56f
            }
            if (w.isNotEmpty()) page.canvas.drawText(w, margin, y, paint)
            y += size + 5f
        }
    }
    doc.finishPage(page)
    val out = ByteArrayOutputStream()
    doc.writeTo(out); doc.close()
    return out.toByteArray()
}
