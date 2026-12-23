package com.a3cell.kasir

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

// Theme palette (design v2): light Crimson Signal / dark Dark & Gold.
// Vars are swapped by applyTheme() before composition reads them; every
// screen/dialog/nav reads C.* so the whole app follows the chosen theme.
object C {
    var dark = false
    var Canvas = Color(0xFFF9F9F9); var Card = Color(0xFFFFFFFF)
    var Border = Color(0xFFE3BDBF); var Text = Color(0xFF1A1C1C); var Muted = Color(0xFF5B4041)
    var Primary = Color(0xFF95002A); var PrimaryContainer = Color(0xFFBE123C)
    var OnPrimary = Color(0xFFFFFFFF); var OnPrimaryContainer = Color(0xFFFFD0D2)
    var Secondary = Color(0xFF006398); var SecondaryContainer = Color(0xFFE0F2FE)
    var OnSecondary = Color(0xFFFFFFFF); var OnSecondaryContainer = Color(0xFF00476E)
    var Success = Color(0xFF006A61); var SuccessContainer = Color(0xFFD2F4EE)
    var OnSuccess = Color(0xFFFFFFFF); var OnSuccessContainer = Color(0xFF003732)
    var Warning = Color(0xFF8F4A00); var WarningContainer = Color(0xFFFFE2C4)
    var OnWarningContainer = Color(0xFF4A2400)
    var SurfaceLow = Color(0xFFF3F3F3); var SurfaceContainer = Color(0xFFEEEEEE)
    var NavIndicator = Color(0xFFFFDADB) // surface-variant
    var Error = Color(0xFFBA1A1A)
    // Receipt paper always stays light, in both themes.
    val Paper = Color(0xFFFFFFFF); val PaperText = Color(0xFF1A1C1C); val PaperBorder = Color(0xFFE3BDBF)
}
fun applyTheme(dark: Boolean) {
    C.dark = dark
    if (!dark) {
        C.Canvas = Color(0xFFF9F9F9); C.Card = Color(0xFFFFFFFF)
        C.Border = Color(0xFFE3BDBF); C.Text = Color(0xFF1A1C1C); C.Muted = Color(0xFF5B4041)
        C.Primary = Color(0xFF95002A); C.PrimaryContainer = Color(0xFFBE123C)
        C.OnPrimary = Color(0xFFFFFFFF); C.OnPrimaryContainer = Color(0xFFFFD0D2)
        C.Secondary = Color(0xFF006398); C.SecondaryContainer = Color(0xFFE0F2FE)
        C.OnSecondary = Color(0xFFFFFFFF); C.OnSecondaryContainer = Color(0xFF00476E)
        C.Success = Color(0xFF006A61); C.SuccessContainer = Color(0xFFD2F4EE)
        C.OnSuccess = Color(0xFFFFFFFF); C.OnSuccessContainer = Color(0xFF003732)
        C.Warning = Color(0xFF8F4A00); C.WarningContainer = Color(0xFFFFE2C4)
        C.OnWarningContainer = Color(0xFF4A2400)
        C.SurfaceLow = Color(0xFFF3F3F3); C.SurfaceContainer = Color(0xFFEEEEEE)
        C.NavIndicator = Color(0xFFFFDADB)
        C.Error = Color(0xFFBA1A1A)
    } else {
        // Dark & Gold tokens from design v2.
        C.Canvas = Color(0xFF141310); C.Card = Color(0xFF0F0E0B)
        C.Border = Color(0xFF4D4635); C.Text = Color(0xFFE6E2DC); C.Muted = Color(0xFFD0C5AF)
        C.Primary = Color(0xFFF2CA50); C.PrimaryContainer = Color(0xFFD4AF37)
        C.OnPrimary = Color(0xFF3C2F00); C.OnPrimaryContainer = Color(0xFF554300)
        C.Secondary = Color(0xFF7BD0FF); C.SecondaryContainer = Color(0xFF00A6E0)
        C.OnSecondary = Color(0xFF00354A); C.OnSecondaryContainer = Color(0xFF00374D)
        C.Success = Color(0xFF006A61); C.SuccessContainer = Color(0xFFD2F4EE)
        C.OnSuccess = Color(0xFFFFFFFF); C.OnSuccessContainer = Color(0xFF003732)
        C.Warning = Color(0xFF8F4A00); C.WarningContainer = Color(0xFFFFE2C4)
        C.OnWarningContainer = Color(0xFF4A2400)
        C.SurfaceLow = Color(0xFF1D1B18); C.SurfaceContainer = Color(0xFF211F1C)
        C.NavIndicator = Color(0xFF4D4635)
        C.Error = Color(0xFFFFB4AB)
    }
}
fun onColorFor(bg: Color): Color = when (bg) {
    C.Primary, C.PrimaryContainer -> C.OnPrimary
    C.Secondary, C.SecondaryContainer -> if (C.dark) C.OnSecondary else Color.White
    C.Success -> C.OnSuccess
    else -> Color.White
}
val Outfit = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold), Font(R.font.outfit_bold, FontWeight.Bold))
val Hanken = FontFamily(
    Font(R.font.hanken_regular, FontWeight.Normal), Font(R.font.hanken_medium, FontWeight.Medium),
    Font(R.font.hanken_semibold, FontWeight.SemiBold), Font(R.font.hanken_bold, FontWeight.Bold)
)
val Mono = FontFamily(Font(R.font.redhatmono_medium, FontWeight.Medium), Font(R.font.redhatmono_bold, FontWeight.Bold))

@Composable
fun A3Card(modifier: Modifier = Modifier, bg: Color = C.Card, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().background(bg, RoundedCornerShape(16.dp))
        .border(1.dp, C.Border, RoundedCornerShape(16.dp))
        .then(if (onClick != null) Modifier.clickable { Sfx.tap(); onClick() } else Modifier)
    Column(m.padding(16.dp), content = content)
}

@Composable
fun Badge(text: String, bg: Color, fg: Color) {
    Box(Modifier.background(bg, RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = fg, maxLines = 1)
    }
}
fun statusColors(status: String): Pair<Color, Color> = when (status) {
    "Lunas", "Selesai" -> C.SuccessContainer to C.OnSuccessContainer
    "Dikerjakan" -> C.SecondaryContainer to C.OnSecondaryContainer
    "Menunggu" -> C.WarningContainer to C.OnWarningContainer
    else -> C.SurfaceContainer to C.Muted
}

@Composable
fun PillButton(text: String, bg: Color, fg: Color? = null, icon: ImageVector? = null,
               modifier: Modifier = Modifier, enabled: Boolean = true,
               successSound: Boolean = false, onClick: () -> Unit) {
    val content = fg ?: onColorFor(bg)
    Button(onClick = { if (successSound) Sfx.success() else Sfx.tap(); onClick() },
        enabled = enabled, modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = content,
            disabledContainerColor = bg.copy(alpha = 0.4f), disabledContentColor = content),
        contentPadding = PaddingValues(horizontal = 16.dp)) {
        if (icon != null) { Icon(icon, null, Modifier.size(19.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
          hint: String = "", keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true) {
    Column(modifier) {
        Text(label, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Muted)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = value, onValueChange = onChange, modifier = Modifier.fillMaxWidth(),
            placeholder = { if (hint.isNotEmpty()) Text(hint, fontFamily = Hanken, fontSize = 14.sp, color = C.Muted.copy(alpha = .6f)) },
            shape = RoundedCornerShape(12.dp), singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            textStyle = TextStyle(fontFamily = Hanken, fontSize = 15.sp, color = C.Text),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = C.Primary, unfocusedBorderColor = C.Border,
                focusedContainerColor = C.Card, unfocusedContainerColor = C.Card,
                cursorColor = C.Primary))
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, activeColor: Color = C.Primary, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(C.SurfaceContainer, RoundedCornerShape(999.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, label ->
            val active = i == selected
            Box(Modifier.weight(1f).background(if (active) activeColor else Color.Transparent, RoundedCornerShape(999.dp))
                .clickable { Sfx.tap(); onSelect(i) }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(label, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    color = if (active) onColorFor(activeColor) else C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun SectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = C.Text,
            modifier = Modifier.weight(1f))
        if (action != null && onAction != null)
            Text(action, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                color = C.Primary, modifier = Modifier.clickable { Sfx.tap(); onAction() }.padding(4.dp))
    }
}

@Composable
fun TxRow(code: String, status: String, lang: String, title: String, meta: String, amount: Long,
          seed: Boolean, onClick: () -> Unit) {
    val (bg, fg) = statusColors(status)
    A3Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(code, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = C.Muted)
            Spacer(Modifier.width(8.dp)); Badge(statusLabel(lang, status), bg, fg)
            if (seed) { Spacer(Modifier.width(6.dp)); Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted) }
            Spacer(Modifier.weight(1f))
            Text(rp(amount), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = C.Text)
        }
        Spacer(Modifier.height(6.dp))
        Text(title, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = C.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(meta, fontFamily = Hanken, fontSize = 12.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- receipt text / print / WA ----------
fun cashierLine(s: Settings): String? = when {
    s.cashier.isNotBlank() && s.shift.isNotBlank() -> "${s.cashier} (${s.shift})"
    s.cashier.isNotBlank() -> s.cashier
    s.shift.isNotBlank() -> s.shift
    else -> null
}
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
        lines += center("${tr(lang, "paid")} - ${methodLabel(lang, sale.method).uppercase()}")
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
        if (sale.method == "Tunai") {
            lines += row(tr(lang, "cashReceived"), rp(sale.received))
            lines += row(tr(lang, "change"), rp(sale.change))
        }
    } else if (service != null) {
        lines += center(statusLabel(lang, service.status).uppercase())
        lines += row(tr(lang, "ticketNo"), service.code)
        lines += row(tr(lang, "date"), fmtDateTime(service.ts, lang))
        cashierLine(s)?.let { lines += row(tr(lang, "cashier"), it) }
        lines += "-".repeat(w)
        lines += row(tr(lang, "customerName"), service.customer.take(18))
        if (service.wa.isNotBlank()) lines += row("WA", service.wa.take(20))
        lines += row(tr(lang, "phoneType"), service.phone.take(18))
        lines += row("IMEI", "****" + service.imei4)
        lines += service.complaint.take(w)
        lines += "-".repeat(w)
        lines += row(tr(lang, "estimate"), rp(service.estimate))
        lines += row(tr(lang, "paidAmount"), rp(service.paid))
        lines += row(tr(lang, "remaining"), rp(service.remaining))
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
