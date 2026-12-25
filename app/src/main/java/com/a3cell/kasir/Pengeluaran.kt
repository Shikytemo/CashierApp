package com.a3cell.kasir

// Pengeluaran toko: kategori, CRUD, total bulan ini.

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

fun monthExpenses(d: AppData): Long {
    val c = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val start = c.timeInMillis; c.add(Calendar.MONTH, 1)
    return d.expenses.filter { it.ts in start until c.timeInMillis }.sumOf { it.amount }
}

// ---------- 4 pengeluaran ----------
val EXPENSE_CATEGORIES = listOf("Sewa", "Listrik", "Gaji", "Kulakan Kecil", "Lainnya")

@Composable
fun ExpenseEditDialog(h: Holder, existing: Expense?, onDismiss: () -> Unit) {
    val d = h.data; val lang = d.settings.lang
    var category by remember { mutableStateOf(
        if (existing != null && existing.category in EXPENSE_CATEGORIES) existing.category
        else if (existing != null) "Lainnya" else EXPENSE_CATEGORIES[0]) }
    var customCat by remember { mutableStateOf(
        if (existing != null && existing.category !in EXPENSE_CATEGORIES) existing.category else "") }
    var amountText by remember { mutableStateOf(existing?.amount?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var dateText by remember { mutableStateOf(
        existing?.let { fmtDateInput(it.ts) } ?: "") }
    var method by remember { mutableStateOf(
        listOf("Tunai", "QRIS", "Transfer").indexOf(existing?.method ?: "Tunai").coerceAtLeast(0)) }
    var error by remember { mutableStateOf("") }
    val methods = listOf("Tunai", "QRIS", "Transfer")
    A3Dialog(onDismiss = onDismiss,
        title = if (existing == null) tr(lang, "addExpense") else tr(lang, "editExpense"),
        confirmText = tr(lang, "save"), dismissText = tr(lang, "cancel"),
        onConfirm = {
            val cat = customCat.trim().ifBlank { category }
            val amt = parseMoney(amountText)
            val ts = if (dateText.isBlank()) (existing?.ts ?: System.currentTimeMillis())
                     else parseDateInput(dateText)?.let { day ->
                         // Keep time-of-day so same-day ordering/tutup kas stays sane.
                         if (isToday(day)) System.currentTimeMillis() else day + 12 * 3600000L
                     }
            when {
                cat.isBlank() || amt <= 0 -> error = tr(lang, "errExpense")
                ts == null -> error = tr(lang, "errDate")
                else -> {
                    if (existing == null) d.expenses.add(Expense(UUID.randomUUID().toString(),
                        ts, cat, amt, note.trim(), methods[method]))
                    else { existing.ts = ts; existing.category = cat; existing.amount = amt
                        existing.note = note.trim(); existing.method = methods[method] }
                    h.save(); onDismiss()
                }
            }
        }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(lang, "expenseCategory"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp, color = C.Muted)
            EXPENSE_CATEGORIES.chunked(3).forEach { rowCats ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowCats.forEach { cat ->
                        val selected = category == cat && customCat.isBlank()
                        Box(Modifier.weight(1f)
                            .background(if (selected) C.Primary else C.SurfaceContainer,
                                RoundedCornerShape(999.dp))
                            .clickable { Sfx.tap(); category = cat; customCat = "" }
                            .padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text(cat, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (selected) C.OnPrimary else C.Muted)
                        }
                    }
                    repeat(3 - rowCats.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Field(tr(lang, "expenseCustomCat"), customCat, { customCat = it })
            Field(tr(lang, "amount"), amountText, { amountText = digitsOnly(it) },
                hint = "150000", keyboard = KeyboardType.Number)
            Field(tr(lang, "dateOpt"), dateText, { dateText = it }, keyboard = KeyboardType.Number)
            Field(tr(lang, "noteOpt"), note, { note = it })
            Text(tr(lang, "payMethod"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Segmented(listOf(tr(lang, "cash"), "QRIS", tr(lang, "transfer")), method) { method = it }
            if (error.isNotEmpty())
                Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Error)
        }
    }
}

@Composable
fun ExpensesPage(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Expense?>(null) }
    var deleting by remember { mutableStateOf<Expense?>(null) }
    SubScreen(tr(lang, "expenses"), tr(lang, "expensesSub"), lang,
        onBack = { nav.subPage = null }) {
        A3Card(modifier = Modifier.staggerIn(0)) {
            Text(tr(lang, "expensesMonth"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = C.Muted)
            AnimatedMoney(monthExpenses(d), 26, C.Error)
        }
        PillButton(tr(lang, "addExpense"), C.Primary, icon = Icons.Filled.Add,
            modifier = Modifier.fillMaxWidth()) { adding = true }
        if (d.expenses.isEmpty())
            Text(tr(lang, "noExpenses"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        d.expenses.sortedByDescending { it.ts }.forEachIndexed { i, e ->
            A3Card(modifier = Modifier.staggerIn(i.coerceAtMost(6)), onClick = { editing = e }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(C.WarningContainer, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Receipt, null, tint = C.OnWarningContainer,
                            modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.category, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp, color = C.Text, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text("${fmtDate(e.ts, lang)} · ${methodLabel(lang, e.method)}" +
                            if (e.note.isNotBlank()) " · ${e.note}" else "",
                            fontFamily = Hanken, fontSize = 12.sp, color = C.Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (e.seed) { Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted); Spacer(Modifier.width(6.dp)) }
                    Text("-" + rp(e.amount), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                        fontSize = 14.sp, color = C.Error)
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = { deleting = e }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Delete, tr(lang, "delete"), tint = C.Muted,
                            modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    if (adding) ExpenseEditDialog(h, null) { adding = false }
    editing?.let { e -> ExpenseEditDialog(h, e) { editing = null } }
    deleting?.let { e ->
        A3Dialog(onDismiss = { deleting = null }, title = tr(lang, "delete"),
            confirmText = tr(lang, "delete"), confirmColor = C.Error,
            dismissText = tr(lang, "cancel"),
            onConfirm = { d.expenses.remove(e); h.save(); deleting = null }) {
            Text("${tr(lang, "deleteExpenseConfirm")} ${e.category} · ${rp(e.amount)}",
                fontFamily = Hanken, color = C.Muted)
        }
    }
}
