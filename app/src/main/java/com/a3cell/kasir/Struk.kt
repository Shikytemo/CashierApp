package com.a3cell.kasir

// Struk 58mm: teks struk, cetak PrintManager, kirim WhatsApp.

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.FileOutputStream
import java.net.URLEncoder

// ---------- receipt text / print / WA ----------
fun cashierLine(s: Settings): String? = s.cashier.ifBlank { null }
fun receiptLines(data: AppData, sale: Sale?, service: Service?): List<String> {
    val s = data.settings; val lang = s.lang
    val w = 32
    fun center(t: String) = t.take(w).padStart((w + t.take(w).length) / 2).padEnd(w)
    fun row(l: String, r: String): String {
        val left = l.take(w - r.length - 1)
        return left + " ".repeat((w - left.length - r.length).coerceAtLeast(1)) + r
    }
    val lines = mutableListOf<String>()
    lines += center(s.storeName.ifBlank { "A3 Cell" }.uppercase())
    if (s.address.isNotBlank()) lines += center(s.address)
    if (s.storeWa.isNotBlank()) lines += center("WA " + s.storeWa)
    lines += "-".repeat(w)
    if (sale != null) {
        if (sale.voided) lines += center("*** VOID ***")
        lines += center("${statusLabel(lang, sale.debtStatus)} - ${methodLabel(lang, sale.method).uppercase()}")
        lines += row(tr(lang, "receiptNo"), sale.code)
        lines += row(tr(lang, "date"), fmtDateTime(sale.ts, lang))
        cashierLine(s)?.let { lines += row(tr(lang, "cashier"), it) }
        if (sale.customer.isNotBlank()) lines += row(tr(lang, "customerName"), sale.customer.take(18))
        lines += "-".repeat(w)
        sale.items.forEach { i ->
            lines += i.name.take(w)
            lines += row("  ${i.qty} x ${rp(i.price)}", rp(i.price * i.qty))
        }
        lines += "-".repeat(w)
        lines += row(tr(lang, "subtotal"), rp(sale.total))
        lines += row(tr(lang, "totalPay"), rp(sale.total))
        if (sale.remaining > 0) {
            lines += row(tr(lang, "paidAmount"), rp(sale.paid))
            lines += row(tr(lang, "remaining"), rp(sale.remaining))
            if (sale.dueTs > 0) lines += row(tr(lang, "dueDate"), fmtDate(sale.dueTs, lang))
        } else if (sale.method == "Tunai") {
            lines += row(tr(lang, "cashReceived"), rp(sale.received))
            lines += row(tr(lang, "change"), rp(sale.change))
        }
        if (sale.refundedTotal > 0)
            lines += row(tr(lang, "refunded"), "-" + rp(sale.refundedTotal))
        sale.items.filter { it.warrantyDays > 0 }.forEach { i ->
            lines += row("${tr(lang, "warrantyUntil")} ${i.name.take(12)}",
                fmtDate(startOfDay(sale.ts) + i.warrantyDays * 86400000L, lang))
        }
        if (sale.voided) lines += "${tr(lang, "voidedAt")}: ${sale.voidReason}".take(w)
    } else if (service != null) {
        if (service.voided) lines += center("*** VOID ***")
        lines += center(statusLabel(lang, service.status).uppercase())
        lines += row(tr(lang, "ticketNo"), service.code)
        lines += row(tr(lang, "date"), fmtDateTime(service.ts, lang))
        cashierLine(s)?.let { lines += row(tr(lang, "cashier"), it) }
        lines += "-".repeat(w)
        lines += row(tr(lang, "customerName"), service.customer.take(18))
        if (service.wa.isNotBlank()) lines += row("WA", service.wa.take(20))
        lines += row(tr(lang, "phoneType"), service.phone.take(18))
        if (service.imei4.isNotBlank()) lines += row("IMEI", "****" + service.imei4)
        if (service.warrantyClaimOf.isNotBlank())
            lines += "${tr(lang, "warrantyClaimOf")} ${service.warrantyClaimOf}".take(w)
        lines += service.complaint.take(w)
        lines += "-".repeat(w)
        lines += row(tr(lang, "estimate"), rp(service.estimate))
        lines += row(tr(lang, "paidAmount"), rp(service.paid))
        lines += row(tr(lang, "remaining"), rp(service.remaining))
        if (service.dueTs > 0 && service.remaining > 0)
            lines += row(tr(lang, "dueDate"), fmtDate(service.dueTs, lang))
        if (service.warrantyDays > 0) {
            val wStart = if (service.status == "Selesai" || service.status == "Diambil")
                service.statusSince() else service.ts
            lines += row(tr(lang, "warrantyUntil"),
                fmtDate(startOfDay(wStart) + service.warrantyDays * 86400000L, lang))
        }
        if (service.voided) lines += "${tr(lang, "voidedAt")}: ${service.voidReason}".take(w)
    }
    lines += "-".repeat(w)
    s.warranty.chunked(w).forEach { lines += center(it.trim()) }
    return lines
}

class ReceiptPrintAdapter(private val title: String, private val lines: List<String>) : PrintDocumentAdapter() {
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal?,
                          callback: LayoutResultCallback, extras: Bundle?) {
        val info = PrintDocumentInfo.Builder(title)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build()
        callback.onLayoutFinished(info, true)
    }
    override fun onWrite(pages: Array<out PageRange>, dest: ParcelFileDescriptor,
                         signal: CancellationSignal?, callback: WriteResultCallback) {
        val pageWidthPt = 164 // 58mm
        val lineH = 11f
        val pageHeightPt = (lines.size * lineH + 28).toInt().coerceAtLeast(200)
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, 1).create())
        val paint = Paint().apply { textSize = 8.2f; typeface = android.graphics.Typeface.MONOSPACE; color = android.graphics.Color.BLACK }
        var y = 18f
        lines.forEach { line -> page.canvas.drawText(line, 6f, y, paint); y += lineH }
        doc.finishPage(page)
        try {
            FileOutputStream(dest.fileDescriptor).use { doc.writeTo(it) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally { doc.close() }
    }
}

fun printReceipt(ctx: Context, title: String, lines: List<String>) {
    val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
    val attrs = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize("A3_58MM", "58mm", 2283, 11000))
        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
        .build()
    pm.print(title, ReceiptPrintAdapter(title, lines), attrs)
}

fun openWa(ctx: Context, rawNumber: String, text: String) {
    val num = normalizeWa(rawNumber)
    val enc = URLEncoder.encode(text, "UTF-8")
    val url = if (num.isNotEmpty()) "https://wa.me/$num?text=$enc" else "https://wa.me/?text=$enc"
    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}
