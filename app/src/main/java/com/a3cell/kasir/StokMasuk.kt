package com.a3cell.kasir

// Stok masuk + harga modal (dasar laba) + picker sparepart servis.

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

// ---------- stok masuk ----------
@Composable
fun StockInPage(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var selected by remember { mutableStateOf<Product?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    var qtyText by remember { mutableStateOf("") }
    var costText by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var savedMsg by remember { mutableStateOf("") }
    SubPage(tr(lang, "stockIn"), lang, nav) {
        Text(tr(lang, "stockInSub"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        if (d.products.isEmpty()) {
            Text(tr(lang, "noCatalog"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            PillButton(tr(lang, "addProduct"), C.Primary, icon = Icons.Filled.Add,
                modifier = Modifier.fillMaxWidth()) { nav.settingPage = "products" }
        } else {
            A3Card(onClick = { showPicker = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Inventory2, null, tint = C.Primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selected?.name ?: tr(lang, "selectProduct"), fontFamily = Hanken,
                            fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(selected?.let {
                            "${tr(lang, "stock")} ${it.stock} · ${tr(lang, "costPrice")} " +
                                if (it.cost > 0) rp(it.cost) else tr(lang, "costMissing")
                        } ?: tr(lang, "productList"),
                            fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = C.Muted, modifier = Modifier.size(20.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(tr(lang, "qty"), qtyText, { qtyText = digitsOnly(it) },
                    modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
                Field(tr(lang, "unitCost"), costText, { costText = digitsOnly(it) },
                    modifier = Modifier.weight(1.4f), keyboard = KeyboardType.Number)
            }
            val qty = qtyText.toIntOrNull() ?: 0; val unit = parseMoney(costText)
            if (qty > 0 && unit > 0)
                Text("${tr(lang, "totalCost")}: ${rp(qty * unit)}", fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Secondary)
            Field(tr(lang, "supplier"), supplier, { supplier = it })
            Field(tr(lang, "noteOpt"), note, { note = it })
            Field(tr(lang, "dateOpt"), dateText, { dateText = it }, keyboard = KeyboardType.Number)
            if (error.isNotEmpty())
                Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Error)
            if (savedMsg.isNotEmpty())
                Text(savedMsg, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Success)
            PillButton(tr(lang, "addStockIn"), C.Primary, icon = Icons.Filled.AddBox,
                modifier = Modifier.fillMaxWidth(), successSound = true) {
                val p = selected
                val ts = if (dateText.isBlank()) System.currentTimeMillis()
                         else parseDateInput(dateText)
                when {
                    p == null || qty <= 0 || unit <= 0 -> error = tr(lang, "errStockIn")
                    ts == null -> error = tr(lang, "errDate")
                    else -> {
                        p.stock += qty; p.cost = unit
                        d.stockIns.add(StockIn(UUID.randomUUID().toString(), ts, p.id, p.name,
                            qty, unit, supplier.trim(), note.trim()))
                        h.save(); error = ""
                        savedMsg = "${tr(lang, "saved")}: ${p.name} +$qty · ${tr(lang, "stock")} ${p.stock}"
                        qtyText = ""; note = ""; dateText = ""
                    }
                }
            }
        }
        SectionTitle(tr(lang, "stockInHistory"))
        if (d.stockIns.isEmpty())
            Text(tr(lang, "noStockIn"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        d.stockIns.sortedByDescending { it.ts }.forEachIndexed { i, si ->
            A3Card(modifier = Modifier.staggerIn(i.coerceAtMost(6))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(si.productName, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = C.Text, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (si.seed) { Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted); Spacer(Modifier.width(8.dp)) }
                    Text(rp(si.qty * si.unitCost), fontFamily = Hanken,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp, color = C.Text)
                }
                Spacer(Modifier.height(4.dp))
                Text("${fmtDate(si.ts, lang)} · +${si.qty} x ${rp(si.unitCost)}" +
                    if (si.supplier.isNotBlank()) " · ${si.supplier}" else "",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                if (si.note.isNotBlank())
                    Text(si.note, fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            }
        }
    }
    if (showPicker) {
        A3Dialog(onDismiss = { showPicker = false }, title = tr(lang, "selectProduct"),
            dismissText = tr(lang, "close")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                d.products.forEach { p ->
                    Row(Modifier.fillMaxWidth()
                        .background(C.Canvas, RoundedCornerShape(12.dp))
                        .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                        .clickable { Sfx.tap(); selected = p
                            if (p.cost > 0) costText = p.cost.toString(); showPicker = false }
                        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp, color = C.Text, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text("${tr(lang, "stock")} ${p.stock} · ${rp(p.price)}",
                                fontFamily = Hanken, fontSize = 11.sp, color = C.Muted)
                        }
                        Icon(Icons.Filled.AddCircle, null, tint = C.Primary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

// ---------- sparepart picker (service form) ----------
@Composable
fun SparepartPicker(h: Holder, onDismiss: () -> Unit, onPick: (Product?) -> Unit) {
    val d = h.data; val lang = d.settings.lang
    A3Dialog(onDismiss = onDismiss, title = tr(lang, "pickSparepart"),
        dismissText = tr(lang, "close")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().background(C.Canvas, RoundedCornerShape(12.dp))
                .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                .clickable { Sfx.tap(); onPick(null) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(tr(lang, "noSparepartLink"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Muted,
                    modifier = Modifier.weight(1f))
                Icon(Icons.Filled.Close, null, tint = C.Muted, modifier = Modifier.size(18.dp))
            }
            val parts = d.products.filter { it.category == "Sparepart" }
            if (parts.isEmpty())
                Text(tr(lang, "noCatalog"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            parts.forEach { p ->
                val enabled = p.stock > 0
                Row(Modifier.fillMaxWidth().background(C.Canvas, RoundedCornerShape(12.dp))
                    .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { Sfx.tap(); onPick(p) }
                    .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp, color = if (enabled) C.Text else C.Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${tr(lang, "stock")} ${p.stock} · ${tr(lang, "costPrice")} " +
                            if (p.cost > 0) rp(p.cost) else tr(lang, "costMissing"),
                            fontFamily = Hanken, fontSize = 11.sp, color = C.Muted)
                    }
                    if (enabled) Icon(Icons.Filled.AddCircle, null, tint = C.Primary,
                        modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
