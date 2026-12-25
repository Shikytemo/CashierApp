package com.a3cell.kasir

// Layar Dashboard: omzet hari ini, statistik 7 hari, kartu fitur.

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
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import java.io.FileOutputStream

@Composable
fun DashboardScreen(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    val salesToday = d.sales.filter { isToday(it.ts) }
    val serviceIncome = d.services.flatMap { it.receivedEvents() }.filter { isToday(it.ts) }.sumOf { it.amount }
    // Omzet = uang diterima: tempo sales count only payments received today.
    val retail = d.sales.flatMap { it.receivedEvents() }.filter { isToday(it.ts) }.sumOf { it.amount }
    val txCount = salesToday.size + d.services.count { isToday(it.ts) }
    val low = d.products.filter { it.stock <= 2 }.sortedBy { it.stock }
    val queue = d.services.filter { !it.voided && (it.status == "Menunggu" || it.status == "Dikerjakan") }.sortedByDescending { it.ts }
    val recent = txEntries(d, lang).take(5)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        A3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(lang, "todayRevenue"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
                Badge("$txCount ${tr(lang, "transactions")}", C.SuccessContainer, C.OnSuccessContainer)
            }
            Spacer(Modifier.height(4.dp))
            AnimatedMoney(retail + serviceIncome, 30, C.Text)
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = C.Border)
            Spacer(Modifier.height(12.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "retailSales"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    AnimatedMoney(retail, 16, C.Primary, Hanken)
                }
                Box(Modifier.width(1.dp).height(36.dp).background(C.Border))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(tr(lang, "serviceIncome"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    AnimatedMoney(serviceIncome, 16, C.Secondary, Hanken)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(tr(lang, "recordSale"), C.Primary, icon = Icons.Filled.AddShoppingCart,
                modifier = Modifier.weight(1f)) { nav.catatMode = 0; nav.tab = 1 }
            PillButton(tr(lang, "recordService"), C.Secondary, icon = Icons.Filled.Build,
                modifier = Modifier.weight(1f)) { nav.catatMode = 1; nav.tab = 1 }
        }
        ReportDebtRow(h, nav)
        ExpenseClosingRow(h, nav)
        WarrantyExpiringCard(h, nav)
        ReminderCard(h, nav)
        if (low.isNotEmpty()) {
            A3Card(bg = C.WarningContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Inventory2, null, tint = C.OnWarningContainer, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tr(lang, "lowStockTitle"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp, color = C.OnWarningContainer)
                        Text(low.joinToString(" · ") { "${it.name} (${it.stock})" },
                            fontFamily = Hanken, fontSize = 13.sp, color = C.OnWarningContainer,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.background(Color.White.copy(alpha = .65f), RoundedCornerShape(999.dp))
                        .clickable { Sfx.tap(); nav.settingPage = "products"; nav.tab = 3 }
                        .padding(horizontal = 14.dp, vertical = 7.dp)) {
                        Text(tr(lang, "check"), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                            fontSize = 13.sp, color = C.OnWarningContainer)
                    }
                }
            }
        } else if (d.products.isNotEmpty()) {
            A3Card(bg = C.SuccessContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = C.OnSuccessContainer, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "stockSafe"), fontFamily = Hanken, fontSize = 13.sp, color = C.OnSuccessContainer)
                }
            }
        }
        StatistikCard(h, tick)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(lang, "serviceQueue"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp, color = C.Text)
            Spacer(Modifier.width(8.dp))
            Badge(queue.size.toString(), C.SecondaryContainer, C.OnSecondaryContainer)
            Spacer(Modifier.weight(1f))
            Text(tr(lang, "seeAll"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                color = C.Primary, modifier = Modifier.clickable { Sfx.tap(); nav.filter = 2; nav.tab = 2 }.padding(4.dp))
        }
        if (queue.isEmpty()) Text(tr(lang, "noQueue"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        queue.forEachIndexed { qi, s ->
            TxRow(s.code, s.status, lang, "${s.phone} · ${s.complaint}", s.customer, s.estimate, s.seed, qi) {
                nav.serviceCode = s.code
            }
        }
        SectionTitle(tr(lang, "recentActivity"), tr(lang, "history")) { nav.filter = 0; nav.tab = 2 }
        if (recent.isEmpty()) Text(tr(lang, "noActivity"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        recent.forEachIndexed { ri, e ->
            TxRow(e.code, e.status, lang, e.title, e.meta, e.amount, e.seed, ri) {
                if (e.sale != null) nav.saleCode = e.code else nav.serviceCode = e.code
            }
        }
        if (d.sales.any { it.seed } || d.services.any { it.seed })
            Text(tr(lang, "seedNote"), fontFamily = Hanken, fontSize = 11.sp, color = C.Muted,
                modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(8.dp))
    }
}

// ---------- dashboard cards ----------
@Composable
fun ReportDebtRow(h: Holder, nav: Nav) {
    val d = h.data; val lang = d.settings.lang
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        A3Card(modifier = Modifier.weight(1f), onClick = { nav.subPage = "laporan" }) {
            Icon(Icons.Filled.Assessment, null, tint = C.Primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(tr(lang, "report"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, color = C.Text)
            Text(tr(lang, "reportSub"), fontFamily = Hanken, fontSize = 11.sp, color = C.Muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        A3Card(modifier = Modifier.weight(1f), onClick = { nav.subPage = "piutang" }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AccountBalanceWallet, null, tint = C.Secondary,
                    modifier = Modifier.size(24.dp))
                Spacer(Modifier.weight(1f))
                Badge("${outstandingCount(d)} ${tr(lang, "debtCount")}",
                    C.WarningContainer, C.OnWarningContainer)
            }
            Spacer(Modifier.height(8.dp))
            Text(tr(lang, "debt"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, color = C.Text)
            AnimatedMoney(outstandingTotal(d), 15, if (outstandingTotal(d) > 0) C.WarningText else C.Success, Hanken)
        }
    }
}

// dashboard: pengeluaran bulan ini + tutup kas + reminder kemarin
@Composable
fun ExpenseClosingRow(h: Holder, nav: Nav) {
    val d = h.data; val lang = d.settings.lang
    val todayStart = startOfDay(System.currentTimeMillis())
    val closedToday = d.closings.any { it.dayTs == todayStart }
    val flow = cashFlow(d, todayStart)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        A3Card(modifier = Modifier.weight(1f), onClick = { nav.subPage = "pengeluaran" }) {
            Icon(Icons.Filled.Receipt, null, tint = C.Error, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(tr(lang, "expensesShort"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr(lang, "expensesMonth"), fontFamily = Hanken, fontSize = 11.sp, color = C.Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            AnimatedMoney(monthExpenses(d), 15, C.Error, Hanken)
        }
        A3Card(modifier = Modifier.weight(1f), onClick = { nav.subPage = "tutupkas" }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PointOfSale, null, tint = C.Primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.weight(1f))
                if (closedToday) Badge(tr(lang, "done"), C.SuccessContainer, C.OnSuccessContainer)
            }
            Spacer(Modifier.height(8.dp))
            Text(tr(lang, "cashClosingShort"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr(lang, "expectedCash"), fontFamily = Hanken, fontSize = 11.sp, color = C.Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            AnimatedMoney(flow.expected, 15, C.Text, Hanken)
        }
    }
    val yesterday = todayStart - 86400000L
    if (cashFlow(d, yesterday).activity && d.closings.none { it.dayTs == yesterday }) {
        A3Card(bg = C.WarningContainer, onClick = { nav.subPage = "tutupkas" }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = C.OnWarningContainer,
                    modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "closingReminder"), fontFamily = Hanken,
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        color = C.OnWarningContainer)
                    Text(tr(lang, "closingReminderSub"), fontFamily = Hanken, fontSize = 12.sp,
                        color = C.OnWarningContainer)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = C.OnWarningContainer,
                    modifier = Modifier.size(20.dp))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        A3Card(modifier = Modifier.weight(1f), onClick = { nav.subPage = "pelanggan" }) {
            Icon(Icons.Filled.People, null, tint = C.Secondary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(tr(lang, "customers"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${d.customers.size} · ${tr(lang, "customersSub")}", fontFamily = Hanken,
                fontSize = 11.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        A3Card(modifier = Modifier.weight(1f), onClick = { nav.subPage = "garansi" }) {
            Icon(Icons.Filled.VerifiedUser, null, tint = C.Success, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(tr(lang, "warrantyCheck"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr(lang, "warrantyCheckSub"), fontFamily = Hanken, fontSize = 11.sp, color = C.Muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

