package com.a3cell.kasir

// Void transaksi & refund sebagian (stok/omzet/piutang disesuaikan).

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

// ---------- void / refund logic ----------
fun voidSale(h: Holder, sale: Sale, reason: String, method: String): Boolean {
    if (sale.voided) return false
    sale.items.forEach { item ->
        if (item.productId.isNotEmpty())
            h.data.products.firstOrNull { it.id == item.productId }?.let { it.stock += item.qty }
    }
    sale.voidedAt = System.currentTimeMillis()
    sale.voidReason = reason.trim(); sale.voidMethod = method
    h.save(); return true
}
fun voidService(h: Holder, svc: Service, reason: String, method: String): Boolean {
    if (svc.voided) return false
    if (svc.sparepartId.isNotEmpty() && svc.sparepartQty > 0)
        h.data.products.firstOrNull { it.id == svc.sparepartId }?.let { it.stock += svc.sparepartQty }
    svc.voidedAt = System.currentTimeMillis()
    svc.voidReason = reason.trim(); svc.voidMethod = method
    h.save(); return true
}

// ---------- 7 void / refund UI ----------
@Composable
fun VoidRefundSection(h: Holder, sale: Sale?, service: Service?) {
    val lang = h.data.settings.lang
    var showVoid by remember { mutableStateOf(false) }
    var showRefund by remember { mutableStateOf(false) }
    val voided = sale?.voided ?: service?.voided ?: false
    if (voided) {
        A3Card(bg = C.WarningContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Block, null, tint = C.OnWarningContainer,
                    modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("VOID", fontFamily = Outfit, fontWeight = FontWeight.Bold,
                        fontSize = 16.sp, color = C.OnWarningContainer)
                    Text("${tr(lang, "voidedAt")} ${fmtDateTime(sale?.voidedAt ?: service?.voidedAt ?: 0L, lang)}" +
                        " · ${sale?.voidReason ?: service?.voidReason ?: ""}",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.OnWarningContainer)
                }
            }
        }
        return
    }
    if (sale != null && sale.refundedTotal > 0) {
        A3Card {
            ReportRow(tr(lang, "refunded"), rp(sale.refundedTotal), C.Error)
            sale.refunds.forEach { r ->
                Text("${fmtDateTime(r.ts, lang)} · ${methodLabel(lang, r.method)} · " +
                    "-${rp(r.amount)} · ${r.reason}",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (sale != null && sale.paid - sale.refundedTotal > 0)
            PillButton(tr(lang, "refundPartial"), C.Warning, icon = Icons.Filled.CurrencyExchange,
                modifier = Modifier.weight(1f)) { showRefund = true }
        PillButton(tr(lang, "voidTx"), C.Card, fg = C.Error, icon = Icons.Filled.Block,
            modifier = Modifier.weight(1f)) { showVoid = true }
    }
    if (showVoid) {
        var reason by remember { mutableStateOf("") }
        var method by remember { mutableStateOf(
            listOf("Tunai", "QRIS", "Transfer").indexOf(sale?.method ?: "Tunai").coerceAtLeast(0)) }
        var error by remember { mutableStateOf("") }
        val methods = listOf("Tunai", "QRIS", "Transfer")
        A3Dialog(onDismiss = { showVoid = false }, title = tr(lang, "voidTx"),
            confirmText = tr(lang, "voidTx"), confirmColor = C.Error,
            dismissText = tr(lang, "cancel"),
            onConfirm = {
                if (reason.isBlank()) error = tr(lang, "errVoidReason")
                else {
                    if (sale != null) voidSale(h, sale, reason, methods[method])
                    else if (service != null) voidService(h, service, reason, methods[method])
                    Sfx.success(); showVoid = false
                }
            }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(lang, "voidConfirm"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
                Field(tr(lang, "voidReason"), reason, { reason = it })
                Text(tr(lang, "returnMethod"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
                if (error.isNotEmpty())
                    Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp, color = C.Error)
            }
        }
    }
    if (showRefund && sale != null) {
        val maxRefund = sale.paid - sale.refundedTotal
        var amountText by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("") }
        var method by remember { mutableStateOf(0) }
        var error by remember { mutableStateOf("") }
        val methods = listOf("Tunai", "QRIS", "Transfer")
        A3Dialog(onDismiss = { showRefund = false }, title = tr(lang, "refundPartial"),
            confirmText = tr(lang, "confirm"), confirmColor = C.Warning,
            dismissText = tr(lang, "cancel"),
            onConfirm = {
                val amt = parseMoney(amountText)
                if (amt <= 0 || amt > maxRefund || reason.isBlank()) error = tr(lang, "errRefund")
                else {
                    sale.refunds.add(RefundEvent(amt, System.currentTimeMillis(),
                        methods[method], reason.trim()))
                    h.save(); Sfx.success(); showRefund = false
                }
            }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${tr(lang, "paidAmount")}: ${rp(sale.paid)} · " +
                    "${tr(lang, "refunded")}: ${rp(sale.refundedTotal)}",
                    fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Text)
                Field(tr(lang, "refundAmount"), amountText, { amountText = digitsOnly(it) },
                    keyboard = KeyboardType.Number)
                Field(tr(lang, "refundReason"), reason, { reason = it })
                Text(tr(lang, "returnMethod"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
                Text(tr(lang, "refundNote"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                if (error.isNotEmpty())
                    Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp, color = C.Error)
            }
        }
    }
}
