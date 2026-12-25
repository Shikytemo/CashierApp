package com.a3cell.kasir

// Layar Catatan: daftar & cari transaksi penjualan/servis.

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

data class TxEntry(val ts: Long, val code: String, val status: String, val title: String,
                   val meta: String, val amount: Long, val seed: Boolean,
                   val sale: Sale? = null, val service: Service? = null)

fun txEntries(d: AppData, lang: String): List<TxEntry> {
    val list = mutableListOf<TxEntry>()
    d.sales.forEach { s ->
        val title = if (s.items.size > 1) s.items[0].name + " +" + (s.items.size - 1) else (s.items.firstOrNull()?.name ?: "-")
        list += TxEntry(s.ts, s.code, if (s.voided) "VOID" else s.debtStatus, title,
            if (s.voided) "${s.customer} · VOID · ${s.voidReason}"
            else if (s.remaining > 0) "${s.customer} · ${tr(lang, "remaining")} ${rp(s.remaining)}"
            else "${methodLabel(lang, s.method)} · ${fmtTime(s.ts)}",
            s.total, s.seed, sale = s)
    }
    d.services.forEach { s ->
        val meta = when (s.status) {
            "Selesai" -> "${s.customer} · ${tr(lang, "readyPickup")}"
            "Diambil" -> "${s.customer} · ${tr(lang, "pickedUp")}"
            else -> if (s.paid > 0) "${s.customer} · ${tr(lang, "dp")} ${rp(s.paid)}"
                    else "${s.customer} · ${fmtTime(s.ts)}"
        }
        list += TxEntry(s.ts, s.code, if (s.voided) "VOID" else s.status, "${s.phone} · ${s.complaint}",
            if (s.voided) "${s.customer} · VOID · ${s.voidReason}" else meta, s.estimate, s.seed, service = s)
    }
    return list.sortedByDescending { it.ts }
}

@Composable
fun CatatanScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var query by remember { mutableStateOf("") }
    val all = txEntries(d, lang)
    val salesCount = all.count { it.sale != null }; val svcCount = all.count { it.service != null }
    val filtered = all.filter { e ->
        val typeOk = when (nav.filter) { 1 -> e.sale != null; 2 -> e.service != null; else -> true }
        val q = query.trim().lowercase()
        val searchOk = q.isEmpty() || e.code.lowercase().contains(q) || e.title.lowercase().contains(q) ||
            e.meta.lowercase().contains(q) ||
            (e.sale?.customer?.lowercase()?.contains(q) == true) ||
            (e.service?.customer?.lowercase()?.contains(q) == true) ||
            (e.service?.phone?.lowercase()?.contains(q) == true)
        typeOk && searchOk
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(lang, "salesRecords"), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                color = C.Text, modifier = Modifier.weight(1f))
            Badge(fmtDate(System.currentTimeMillis(), lang), C.SurfaceContainer, C.Muted)
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(tr(lang, "searchHint"), fontFamily = Hanken, fontSize = 14.sp, color = C.Muted.copy(alpha = .6f)) },
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = C.Muted) },
            shape = RoundedCornerShape(999.dp), singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Primary,
                unfocusedBorderColor = C.Border, focusedContainerColor = C.Card,
                unfocusedContainerColor = C.Card, cursorColor = C.Primary))
        Segmented(listOf("${tr(lang, "all")} (${all.size})", "${tr(lang, "sale")} ($salesCount)",
            "${tr(lang, "service")} ($svcCount)"), nav.filter) { nav.filter = it }
        if (filtered.isEmpty())
            Text(tr(lang, "noResults"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        filtered.forEachIndexed { fi, e ->
            key(e.code + nav.filter) {
            TxRow(e.code, e.status, lang, e.title, e.meta, e.amount, e.seed, fi) {
                if (e.sale != null) nav.saleCode = e.code else nav.serviceCode = e.code
            }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
