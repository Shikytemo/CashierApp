package com.a3cell.kasir

// Pengingat servis selesai/lama + template WA.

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

fun reminderServices(d: AppData, now: Long = System.currentTimeMillis()): List<Service> {
    val t = d.settings.reminderDays
    fun oldEnough(since: Long): Boolean =
        if (t == 0) true else daysBetween(since, now) > t
    return d.services.filter { s -> !s.voided && (
        (s.status == "Selesai" && oldEnough(s.statusSince())) ||
            ((s.status == "Menunggu" || s.status == "Dikerjakan") && oldEnough(s.ts)))
    }.sortedBy { it.statusSince() }
}

fun renderTemplate(tpl: String, vars: Map<String, String>): String {
    var out = tpl
    vars.forEach { (k, v) -> out = out.replace("{$k}", v) }
    return out
}
fun dueVar(d: AppData, dueTs: Long): String {
    if (dueTs <= 0L) return ""
    val lang = d.settings.lang
    val label = if (lang == "en") "due" else "jatuh tempo"
    return " ($label ${fmtDate(dueTs, lang)})"
}
fun serviceWaText(d: AppData, s: Service): String {
    val lang = d.settings.lang
    val tpl = if (lang == "en" && d.settings.waServiceTemplate == DEFAULT_WA_SERVICE)
        DEFAULT_WA_SERVICE_EN else d.settings.waServiceTemplate
    return renderTemplate(tpl, mapOf(
        "nama" to s.customer, "tipe" to s.phone, "kode" to s.code,
        "toko" to d.settings.storeName.ifBlank { "A3 Cell" },
        "sisa" to rp(s.remaining), "jatuh_tempo" to dueVar(d, s.dueTs)))
}

fun sendServiceReminder(ctx: Context, h: Holder, s: Service) {
    val lang = h.data.settings.lang
    if (s.wa.isBlank()) {
        Toast.makeText(ctx, tr(lang, "errWaEmpty"), Toast.LENGTH_LONG).show(); return
    }
    s.lastRemindedTs = System.currentTimeMillis(); h.save()
    try { openWa(ctx, s.wa, serviceWaText(h.data, s)) }
    catch (e: Exception) { Toast.makeText(ctx, "WhatsApp tidak tersedia", Toast.LENGTH_LONG).show() }
}

@Composable
fun ReminderCard(h: Holder, nav: Nav) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    val list = reminderServices(d)
    A3Card(bg = if (list.isEmpty()) C.Card else C.WarningContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.NotificationsActive, null,
                tint = if (list.isEmpty()) C.Muted else C.OnWarningContainer,
                modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tr(lang, "reminder"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, color = if (list.isEmpty()) C.Text else C.OnWarningContainer)
                Text(if (list.isEmpty()) tr(lang, "reminderNone")
                     else "${list.size} ${tr(lang, "needReminder")}",
                    fontFamily = Hanken, fontSize = 12.sp,
                    color = if (list.isEmpty()) C.Muted else C.OnWarningContainer)
            }
            if (list.isNotEmpty())
                Badge(list.size.toString(), C.Card, C.OnWarningContainer)
        }
        list.forEachIndexed { i, s ->
            Spacer(Modifier.height(10.dp))
            val age = daysBetween(if (s.status == "Selesai") s.statusSince() else s.ts,
                System.currentTimeMillis()).coerceAtLeast(0)
            Column(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(12.dp))
                .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                .pressClickable(0.98f) { Sfx.tap(); nav.serviceCode = s.code }
                .padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.code, fontFamily = Mono, fontWeight = FontWeight.Bold,
                        fontSize = 11.sp, color = C.Muted)
                    Spacer(Modifier.width(8.dp))
                    val (bg, fg) = statusColors(s.status)
                    Badge(statusLabel(lang, s.status), bg, fg)
                    if (s.seed) { Spacer(Modifier.width(6.dp)); Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted) }
                    Spacer(Modifier.weight(1f))
                    Text("$age ${tr(lang, "daysAgo")}", fontFamily = Hanken,
                        fontWeight = FontWeight.Bold, fontSize = 12.sp, color = C.WarningText)
                }
                Spacer(Modifier.height(4.dp))
                Text("${s.phone} · ${s.complaint}", fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.customer, fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                if (s.lastRemindedTs > 0) {
                    Spacer(Modifier.height(6.dp))
                    Badge("${tr(lang, "alreadyReminded")} · ${fmtDate(s.lastRemindedTs, lang)}",
                        C.SuccessContainer, C.OnSuccessContainer)
                }
                Spacer(Modifier.height(8.dp))
                PillButton(tr(lang, "remindWa"), C.Success, icon = Icons.Filled.Chat,
                    modifier = Modifier.fillMaxWidth().staggerIn(i)) {
                    sendServiceReminder(ctx, h, s)
                }
            }
        }
    }
}

// ---------- reminder settings ----------
@Composable
fun ReminderSettingsPage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang
    var daysText by remember { mutableStateOf(s.reminderDays.toString()) }
    var svcTpl by remember { mutableStateOf(s.waServiceTemplate) }
    var debtTpl by remember { mutableStateOf(s.waDebtTemplate) }
    var error by remember { mutableStateOf("") }
    SubPage(tr(lang, "reminderSettings"), lang, nav) {
        Field(tr(lang, "reminderThreshold"), daysText, { daysText = digitsOnly(it) },
            keyboard = KeyboardType.Number)
        Text(tr(lang, "thresholdHint"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
        Field(tr(lang, "waServiceTemplate"), svcTpl, { svcTpl = it }, singleLine = false)
        Field(tr(lang, "waDebtTemplate"), debtTpl, { debtTpl = it }, singleLine = false)
        Text(tr(lang, "templateVars"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
        if (error.isNotEmpty())
            Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = C.Error)
        SaveButton(lang, 0) {
            val days = daysText.toIntOrNull()
            if (days == null || days !in 0..365) error = tr(lang, "thresholdHint")
            else {
                error = ""; s.reminderDays = days
                s.waServiceTemplate = svcTpl.trim().ifBlank { DEFAULT_WA_SERVICE }
                s.waDebtTemplate = debtTpl.trim().ifBlank { DEFAULT_WA_DEBT }
                h.save()
            }
        }
    }
}
