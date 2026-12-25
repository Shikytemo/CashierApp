package com.a3cell.kasir

// Garansi penjualan/servis: cek garansi, klaim Rp0, mau habis.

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

// ---------- garansi logic ----------
data class WarrantyEntry(
    val code: String, val isSale: Boolean, val customer: String, val wa: String,
    val title: String, val startTs: Long, val endTs: Long, val days: Int,
    val voided: Boolean, val seed: Boolean,
    val sale: Sale? = null, val service: Service? = null
) {
    val daysLeft: Long get() = daysBetween(System.currentTimeMillis(), endTs)
    val active: Boolean get() = !voided && daysLeft >= 0
}
fun warrantyEntries(d: AppData): List<WarrantyEntry> {
    val out = mutableListOf<WarrantyEntry>()
    d.sales.forEach { s -> s.items.forEach { i ->
        if (i.warrantyDays > 0) out += WarrantyEntry(s.code, true, s.customer, s.customerWa,
            i.name, s.ts, startOfDay(s.ts) + i.warrantyDays * 86400000L, i.warrantyDays,
            s.voided, s.seed, sale = s)
    } }
    d.services.forEach { s ->
        if (s.warrantyDays > 0) {
            val start = if (s.status == "Selesai" || s.status == "Diambil") s.statusSince() else s.ts
            out += WarrantyEntry(s.code, false, s.customer, s.wa,
                "${s.phone} · ${s.complaint}", start,
                startOfDay(start) + s.warrantyDays * 86400000L, s.warrantyDays,
                s.voided, s.seed, service = s)
        }
    }
    return out.sortedWith(compareBy({ !it.active }, { it.endTs }))
}
fun expiringWarranties(d: AppData): List<WarrantyEntry> =
    warrantyEntries(d).filter { it.active && it.daysLeft in 0..7 }

fun createWarrantyClaim(h: Holder, e: WarrantyEntry): String {
    val d = h.data; val lang = d.settings.lang
    val now = System.currentTimeMillis()
    val code = codePrefix("SRV", d.nextSrv); d.nextSrv++
    val srcSvc = e.service
    val svc = Service(code, now, e.customer, e.wa,
        srcSvc?.phone ?: e.title, srcSvc?.imei4 ?: "",
        "${tr(lang, "warrantyClaimOf")} ${e.code} · ${e.title}", 0L, "Menunggu",
        mutableListOf(), seed = false, statusTs = now,
        customerId = srcSvc?.customerId ?: e.sale?.customerId
            ?: ensureCustomer(d, e.customer, e.wa),
        // Claim keeps the original warranty end date.
        warrantyDays = e.daysLeft.coerceIn(0, 3650).toInt(),
        warrantyClaimOf = e.code)
    d.services.add(svc); h.save()
    return code
}

// ---------- 2 garansi ----------
@Composable
fun WarrantyCard(e: WarrantyEntry, lang: String, index: Int, onClaim: (() -> Unit)?,
                 onOpen: () -> Unit) {
    A3Card(modifier = Modifier.staggerIn(index.coerceAtMost(6)), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.code, fontFamily = Mono, fontWeight = FontWeight.Bold,
                fontSize = 12.sp, color = C.Muted)
            Spacer(Modifier.width(8.dp))
            when {
                e.voided -> Badge("VOID", C.WarningContainer, C.OnWarningContainer)
                e.active -> Badge(tr(lang, "warrantyActive"), C.SuccessContainer, C.OnSuccessContainer)
                else -> Badge(tr(lang, "warrantyExpired"), C.SurfaceContainer, C.Muted)
            }
            if (e.seed) { Spacer(Modifier.width(6.dp)); Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted) }
            Spacer(Modifier.weight(1f))
            Text(when {
                e.voided -> "VOID"
                e.daysLeft >= 0 -> "${e.daysLeft} ${tr(lang, "warrantyDaysLeft")}"
                else -> "${-e.daysLeft} ${tr(lang, "warrantyDaysOver")}"
            }, fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
                color = if (e.active) C.Success else C.Error)
        }
        Spacer(Modifier.height(6.dp))
        Text(e.title, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${e.customer}" + if (e.wa.isNotBlank()) " · ${e.wa}" else "",
            fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${tr(lang, "warrantyUntil")} ${fmtDate(e.endTs, lang)} · ${e.days} ${tr(lang, "daysAgo")}",
            fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
        if (onClaim != null && e.active) {
            Spacer(Modifier.height(10.dp))
            PillButton(tr(lang, "warrantyClaim"), C.Secondary, icon = Icons.Filled.VerifiedUser,
                modifier = Modifier.fillMaxWidth()) { onClaim() }
        }
    }
}

@Composable
fun GaransiPage(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var claiming by remember { mutableStateOf<WarrantyEntry?>(null) }
    val q = query.trim().lowercase(); val qDigits = digitsOnly(query)
    val list = warrantyEntries(d).filter { e ->
        q.isEmpty() || e.code.lowercase().contains(q) || e.customer.lowercase().contains(q) ||
            e.title.lowercase().contains(q) ||
            (qDigits.length >= 4 && digitsOnly(e.wa).contains(qDigits)) ||
            (qDigits.length >= 4 && normalizeWa(e.wa).contains(qDigits))
    }
    SubScreen(tr(lang, "warrantyCheck"), tr(lang, "warrantyCheckSub"), lang,
        onBack = { nav.subPage = null }) {
        Field(tr(lang, "warrantyCheck"), query, { query = it }, hint = tr(lang, "warrantySearchHint"))
        if (list.isEmpty())
            Text(tr(lang, "warrantyNone"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        list.take(50).forEachIndexed { i, e ->
            WarrantyCard(e, lang, i, onClaim = { claiming = e }) {
                if (e.isSale) nav.saleCode = e.code else nav.serviceCode = e.code
            }
        }
    }
    claiming?.let { e ->
        A3Dialog(onDismiss = { claiming = null }, title = tr(lang, "warrantyClaim"),
            confirmText = tr(lang, "confirm"), dismissText = tr(lang, "cancel"),
            onConfirm = {
                val code = createWarrantyClaim(h, e)
                claiming = null
                Toast.makeText(ctx, tr(lang, "claimCreated"), Toast.LENGTH_LONG).show()
                nav.serviceCode = code
            }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${e.code} · ${e.title}", fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text)
                Text("${e.customer} · ${tr(lang, "warrantyUntil")} ${fmtDate(e.endTs, lang)} " +
                    "(${e.daysLeft} ${tr(lang, "warrantyDaysLeft")})",
                    fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
                Text(tr(lang, "claimCreated"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            }
        }
    }
}

// dashboard: garansi mau habis (only when there is something to show)
@Composable
fun WarrantyExpiringCard(h: Holder, nav: Nav) {
    val d = h.data; val lang = d.settings.lang
    val list = expiringWarranties(d)
    if (list.isEmpty()) return
    A3Card(bg = C.WarningContainer, onClick = { nav.subPage = "garansi" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.VerifiedUser, null, tint = C.OnWarningContainer,
                modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "warrantyExpiring"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.OnWarningContainer)
                Text(tr(lang, "warrantyExpiringSub"), fontFamily = Hanken, fontSize = 12.sp,
                    color = C.OnWarningContainer)
            }
            Badge(list.size.toString(), C.Card, C.OnWarningContainer)
        }
        list.take(5).forEach { e ->
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(12.dp))
                .border(1.dp, C.Border, RoundedCornerShape(12.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${e.code} · ${e.title}", fontFamily = Hanken,
                        fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${e.customer} · ${tr(lang, "warrantyUntil")} ${fmtDate(e.endTs, lang)}",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Badge("${e.daysLeft} ${tr(lang, "warrantyDaysLeft")}",
                    C.WarningContainer, C.OnWarningContainer)
            }
        }
    }
}
