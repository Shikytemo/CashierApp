package com.a3cell.kasir

// Statistik omzet 7 hari (Sen-Min, penjualan + servis).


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

// Statistik 7 Hari (design v2): current week Mon-Sun, stacked bars
// Penjualan (primary, bottom) + Servis (secondary, top), real omzet only:
// sales totals + service payments received, same definition as Omzet Hari Ini.
@Composable
fun StatistikCard(h: Holder, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    val dayMs = 24L * 60 * 60 * 1000
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val todayIdx = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Mon=0 .. Sun=6
    val monday = cal.timeInMillis - todayIdx * dayMs
    fun daySums(start: Long): Pair<Long, Long> {
        val end = start + dayMs
        val sale = d.sales.flatMap { it.receivedEvents() }
            .filter { it.ts in start until end }.sumOf { it.amount }
        val svc = d.services.flatMap { it.receivedEvents() }
            .filter { it.ts in start until end }.sumOf { it.amount }
        return sale to svc
    }
    val days = (0..6).map { daySums(monday + it * dayMs) }
    val weekTotal = days.sumOf { it.first + it.second }
    val prevTotal = (0..6).sumOf {
        val (a, b) = daySums(monday - (7 - it) * dayMs); a + b
    }
    val maxDay = days.maxOf { it.first + it.second }.coerceAtLeast(1)
    val dayNames = if (lang == "en") listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                   else listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
    val (trendText, trendBg, trendFg) = when {
        prevTotal == 0L && weekTotal > 0L ->
            Triple(tr(lang, "statFirstWeek"), C.SuccessContainer, C.OnSuccessContainer)
        prevTotal == 0L ->
            Triple("0% ${tr(lang, "statThisWeek")}", C.SurfaceContainer, C.Muted)
        else -> {
            val pct = Math.round((weekTotal - prevTotal) * 100.0 / prevTotal)
            val sign = if (pct > 0) "+" else ""
            if (pct >= 0) Triple("$sign$pct% ${tr(lang, "statThisWeek")}",
                C.SuccessContainer, C.OnSuccessContainer)
            else Triple("$pct% ${tr(lang, "statThisWeek")}",
                C.WarningContainer, C.OnWarningContainer)
        }
    }
    A3Card {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "statTitle"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = C.Muted)
                AnimatedMoney(weekTotal, 22, C.Text)
            }
            Badge(trendText, trendBg, trendFg)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, (sale, svc) ->
                val total = sale + svc
                val grow = remember { Animatable(0f) }
                LaunchedEffect(total, maxDay) {
                    grow.snapTo(0f)
                    kotlinx.coroutines.delay(Motion.d(i * 55).toLong())
                    grow.animateTo(1f, tween(Motion.d(620), easing = FastOutSlowInEasing))
                }
                val barH = (total.toFloat() / maxDay * 84f) * grow.value
                val saleH = if (total > 0) (barH * sale / total).coerceAtLeast(if (sale > 0) 3f else 0f) else 0f
                val svcH = if (total > 0) (barH - saleH).coerceAtLeast(if (svc > 0) 3f else 0f) else 0f
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(88.dp), contentAlignment = Alignment.BottomCenter) {
                        if (total == 0L) {
                            Box(Modifier.width(20.dp).height(3.dp)
                                .background(C.SurfaceContainer, RoundedCornerShape(2.dp)))
                        } else {
                            Column(Modifier.width(20.dp),
                                verticalArrangement = Arrangement.Bottom) {
                                if (svc > 0)
                                    Box(Modifier.fillMaxWidth().height(svcH.dp)
                                        .background(C.Secondary, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)))
                                if (svc > 0 && sale > 0) Spacer(Modifier.height(2.dp))
                                if (sale > 0)
                                    Box(Modifier.fillMaxWidth().height(saleH.dp)
                                        .background(C.Primary, RoundedCornerShape(
                                            topStart = if (svc > 0) 0.dp else 3.dp,
                                            topEnd = if (svc > 0) 0.dp else 3.dp,
                                            bottomStart = 2.dp, bottomEnd = 2.dp)))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(dayNames[i], fontFamily = Hanken,
                        fontWeight = if (i == todayIdx) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.sp, color = if (i == todayIdx) C.Primary else C.Muted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = C.Border)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(C.Primary, RoundedCornerShape(999.dp)))
            Spacer(Modifier.width(6.dp))
            Text(tr(lang, "sale"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Spacer(Modifier.width(14.dp))
            Box(Modifier.size(10.dp).background(C.Secondary, RoundedCornerShape(999.dp)))
            Spacer(Modifier.width(6.dp))
            Text(tr(lang, "service"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Spacer(Modifier.weight(1f))
            Text("${tr(lang, "statToday")}: ${dayNames[todayIdx]}",
                fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
        }
    }
}
