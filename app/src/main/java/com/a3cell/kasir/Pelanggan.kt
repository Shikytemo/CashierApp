package com.a3cell.kasir

// Data pelanggan: CRUD, picker di Catat, riwayat & total, chat WA.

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

// ---------- pelanggan logic ----------
fun ensureCustomer(d: AppData, name: String, wa: String): String {
    val n = name.trim(); val w = wa.trim()
    if (n.isBlank() || digitsOnly(w).length < 9) return ""
    val norm = normalizeWa(w)
    val existing = d.customers.firstOrNull { normalizeWa(it.wa) == norm }
    if (existing != null) {
        if (existing.name.isBlank()) existing.name = n
        return existing.id
    }
    val c = Customer(UUID.randomUUID().toString(), n, w, createdTs = System.currentTimeMillis())
    d.customers.add(c)
    return c.id
}
fun customerMatches(customerId: String, wa: String, c: Customer): Boolean =
    customerId == c.id ||
        (customerId.isBlank() && wa.isNotBlank() && normalizeWa(wa) == normalizeWa(c.wa))
fun customerSales(d: AppData, c: Customer): List<Sale> =
    d.sales.filter { customerMatches(it.customerId, it.customerWa, c) }.sortedByDescending { it.ts }
fun customerServices(d: AppData, c: Customer): List<Service> =
    d.services.filter { customerMatches(it.customerId, it.wa, c) }.sortedByDescending { it.ts }

// ---------- 1 pelanggan ----------
@Composable
fun CustomerPickerDialog(h: Holder, onDismiss: () -> Unit, onPick: (Customer) -> Unit) {
    val d = h.data; val lang = d.settings.lang
    var query by remember { mutableStateOf("") }
    A3Dialog(onDismiss = onDismiss, title = tr(lang, "pickCustomer"),
        dismissText = tr(lang, "close")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(tr(lang, "searchCustomer"), query, { query = it })
            val q = query.trim().lowercase()
            val list = d.customers.filter {
                q.isEmpty() || it.name.lowercase().contains(q) || it.wa.contains(q)
            }.sortedBy { it.name.lowercase() }
            if (list.isEmpty())
                Text(tr(lang, "noCustomers"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            list.take(30).forEach { c ->
                Row(Modifier.fillMaxWidth().background(C.Canvas, RoundedCornerShape(12.dp))
                    .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                    .clickable { Sfx.tap(); onPick(c) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, color = C.Text, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(c.wa, fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    }
                    Icon(Icons.Filled.Person, null, tint = C.Primary, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
fun CustomerEditDialog(h: Holder, existing: Customer?, onDismiss: () -> Unit,
                       onSaved: (Customer) -> Unit = {}) {
    val d = h.data; val lang = d.settings.lang
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var wa by remember { mutableStateOf(existing?.wa ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var error by remember { mutableStateOf("") }
    A3Dialog(onDismiss = onDismiss,
        title = if (existing == null) tr(lang, "addCustomer") else tr(lang, "editCustomer"),
        confirmText = tr(lang, "save"), dismissText = tr(lang, "cancel"),
        onConfirm = {
            if (name.isBlank() || digitsOnly(wa).length < 9) error = tr(lang, "errCustomer")
            else {
                val c = existing ?: Customer(UUID.randomUUID().toString(), "", "",
                    createdTs = System.currentTimeMillis()).also { d.customers.add(it) }
                c.name = name.trim(); c.wa = wa.trim(); c.address = address.trim(); c.note = note.trim()
                h.save(); onSaved(c); onDismiss()
            }
        }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(tr(lang, "customerName"), name, { name = it })
            Field(tr(lang, "waNumber"), wa, { wa = it }, hint = "0812...", keyboard = KeyboardType.Phone)
            Field(tr(lang, "addressOpt"), address, { address = it })
            Field(tr(lang, "noteCustomer"), note, { note = it }, singleLine = false)
            if (error.isNotEmpty())
                Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Error)
        }
    }
}

@Composable
fun CustomersPage(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Customer?>(null) }
    var confirmDelete by remember { mutableStateOf<Customer?>(null) }
    val selected = d.customers.firstOrNull { it.id == selectedId }
    if (selected != null) {
        val sales = customerSales(d, selected); val services = customerServices(d, selected)
        val salesTotal = sales.filter { !it.voided }.sumOf { it.total }
        val svcTotal = services.filter { !it.voided }.sumOf { it.estimate }
        val debt = sales.sumOf { it.remaining } + services.sumOf { it.remaining }
        SubScreen(selected.name, selected.wa, lang, onBack = { selectedId = null }) {
            if (selected.seed) Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted)
            A3Card(modifier = Modifier.staggerIn(0)) {
                ReportRow(tr(lang, "waNumber"), selected.wa, C.Text)
                if (selected.address.isNotBlank())
                    ReportRow(tr(lang, "address"), selected.address, C.Text)
                if (selected.note.isNotBlank())
                    Text(selected.note, fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
                Spacer(Modifier.height(6.dp)); HorizontalDivider(color = C.Border); Spacer(Modifier.height(6.dp))
                ReportRow("${tr(lang, "totalSalesCust")} (${sales.count { !it.voided }})", rp(salesTotal), C.Primary)
                ReportRow("${tr(lang, "totalServiceCust")} (${services.count { !it.voided }})", rp(svcTotal), C.Secondary)
                ReportRow(tr(lang, "debt"), rp(debt), if (debt > 0) C.WarningText else C.Success)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(tr(lang, "chatWa"), C.Success, icon = Icons.Filled.Chat,
                    modifier = Modifier.weight(1f)) {
                    try { openWa(ctx, selected.wa, "") }
                    catch (e: Exception) { Toast.makeText(ctx, "WhatsApp tidak tersedia", Toast.LENGTH_LONG).show() }
                }
                PillButton(tr(lang, "editCustomer"), C.Card, fg = C.Text, icon = Icons.Filled.Edit,
                    modifier = Modifier.weight(1f)) { editing = selected }
            }
            PillButton(tr(lang, "delete"), C.Card, fg = C.Error, icon = Icons.Filled.Delete,
                modifier = Modifier.fillMaxWidth()) { confirmDelete = selected }
            SectionTitle(tr(lang, "customerHistory"))
            if (sales.isEmpty() && services.isEmpty())
                Text(tr(lang, "noActivity"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            val entries = (sales.map { Triple(it.ts, it.code, true) } +
                services.map { Triple(it.ts, it.code, false) }).sortedByDescending { it.first }
            entries.forEachIndexed { i, (_, code, isSale) ->
                if (isSale) {
                    val s = sales.first { it.code == code }
                    TxRow(s.code, if (s.voided) "VOID" else s.debtStatus, lang,
                        s.items.firstOrNull()?.name ?: "-",
                        "${fmtDate(s.ts, lang)} · ${methodLabel(lang, s.method)}" +
                            if (s.remaining > 0) " · ${tr(lang, "remaining")} ${rp(s.remaining)}" else "",
                        s.total, s.seed, i) { nav.saleCode = s.code }
                } else {
                    val s = services.first { it.code == code }
                    TxRow(s.code, if (s.voided) "VOID" else s.status, lang,
                        "${s.phone} · ${s.complaint}",
                        "${fmtDate(s.ts, lang)}" +
                            if (s.remaining > 0) " · ${tr(lang, "remaining")} ${rp(s.remaining)}" else "",
                        s.estimate, s.seed, i) { nav.serviceCode = s.code }
                }
            }
        }
    } else {
        SubScreen(tr(lang, "customers"), tr(lang, "customersSub"), lang,
            onBack = { nav.subPage = null }) {
            PillButton(tr(lang, "addCustomer"), C.Primary, icon = Icons.Filled.PersonAdd,
                modifier = Modifier.fillMaxWidth()) { adding = true }
            Field(tr(lang, "searchCustomer"), query, { query = it })
            val q = query.trim().lowercase()
            val list = d.customers.filter {
                q.isEmpty() || it.name.lowercase().contains(q) || it.wa.contains(q) ||
                    it.address.lowercase().contains(q)
            }.sortedBy { it.name.lowercase() }
            if (list.isEmpty())
                Text(tr(lang, "noCustomers"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            list.forEachIndexed { i, c ->
                val sales = customerSales(d, c); val services = customerServices(d, c)
                val debt = sales.sumOf { it.remaining } + services.sumOf { it.remaining }
                A3Card(modifier = Modifier.staggerIn(i.coerceAtMost(6)),
                    onClick = { selectedId = c.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).background(C.SecondaryContainer, RoundedCornerShape(999.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Person, null,
                                tint = if (C.dark) C.OnSecondaryContainer else C.Secondary,
                                modifier = Modifier.size(21.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp, color = C.Text, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text(c.wa + if (c.address.isNotBlank()) " · ${c.address}" else "",
                                fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (c.seed) { Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted); Spacer(Modifier.width(6.dp)) }
                        if (debt > 0) Badge("${tr(lang, "debt")} ${rp(debt)}",
                            C.WarningContainer, C.OnWarningContainer)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("${sales.count { !it.voided }} ${tr(lang, "salesCount")} · " +
                        "${services.count { !it.voided }} ${tr(lang, "servicesCount")}",
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                }
            }
        }
    }
    if (adding) CustomerEditDialog(h, null, onDismiss = { adding = false })
    editing?.let { c -> CustomerEditDialog(h, c, onDismiss = { editing = null }) }
    confirmDelete?.let { c ->
        A3Dialog(onDismiss = { confirmDelete = null }, title = tr(lang, "delete"),
            confirmText = tr(lang, "delete"), confirmColor = C.Error,
            dismissText = tr(lang, "cancel"),
            onConfirm = {
                d.sales.forEach { if (it.customerId == c.id) it.customerId = "" }
                d.services.forEach { if (it.customerId == c.id) it.customerId = "" }
                d.customers.remove(c); h.save()
                selectedId = null; confirmDelete = null
            }) {
            Text(tr(lang, "deleteCustomerConfirm"), fontFamily = Hanken, color = C.Muted)
        }
    }
}
