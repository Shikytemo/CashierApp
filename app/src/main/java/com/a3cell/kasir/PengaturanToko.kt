package com.a3cell.kasir

// Pengaturan toko, template struk/garansi, printer, QRIS.


import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.UUID

@Composable
fun StorePage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang
    var storeName by remember { mutableStateOf(s.storeName) }
    var address by remember { mutableStateOf(s.address) }
    var storeWa by remember { mutableStateOf(s.storeWa) }
    var cashier by remember { mutableStateOf(s.cashier) }
    SubPage(tr(lang, "storeSettings"), lang, nav) {
        Field(tr(lang, "storeName"), storeName, { storeName = it })
        Field(tr(lang, "address"), address, { address = it })
        Field(tr(lang, "storeWa"), storeWa, { storeWa = it }, keyboard = KeyboardType.Phone)
        Field(tr(lang, "cashier"), cashier, { cashier = it })
        SaveButton(lang, 0) {
            s.storeName = storeName.trim().ifBlank { s.storeName }; s.address = address.trim()
            s.storeWa = storeWa.trim(); s.cashier = cashier.trim(); h.save()
        }
    }
}

@Composable
fun TemplatePage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang
    var warranty by remember { mutableStateOf(s.warranty) }
    var svcDays by remember { mutableStateOf(s.warrantyServiceDays.toString()) }
    var saleDays by remember { mutableStateOf(s.warrantySaleDays.toString()) }
    SubPage(tr(lang, "receiptTemplate"), lang, nav) {
        A3Card {
            Text(s.storeName.ifBlank { "A3 Cell" }.uppercase(), fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = C.Text)
            val sub = listOf(s.address, if (s.storeWa.isNotBlank()) "WA ${s.storeWa}" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank())
                Text(sub, fontFamily = Mono, fontSize = 12.sp, color = C.Muted)
        }
        Field(tr(lang, "warrantyNote"), warranty, { warranty = it }, singleLine = false)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(tr(lang, "warrantyServiceDays"), svcDays, { svcDays = digitsOnly(it) },
                modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
            Field(tr(lang, "warrantySaleDays"), saleDays, { saleDays = digitsOnly(it) },
                modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
        }
        SaveButton(lang, 0) {
            s.warranty = warranty.trim()
            s.warrantyServiceDays = (svcDays.toIntOrNull() ?: 30).coerceIn(0, 3650)
            s.warrantySaleDays = (saleDays.toIntOrNull() ?: 7).coerceIn(0, 3650)
            h.save()
        }
    }
}

@Composable
fun PrinterPage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang; val ctx = LocalContext.current
    var printerName by remember { mutableStateOf(s.printerName) }
    SubPage(tr(lang, "printer"), lang, nav) {
        A3Card(bg = C.SecondaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Print, null, tint = C.OnSecondaryContainer, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr(lang, "printerVia"), fontFamily = Hanken, fontSize = 13.sp, color = C.OnSecondaryContainer)
            }
        }
        Field(tr(lang, "printerName"), printerName, { printerName = it }, hint = "RPP02N")
        SaveButton(lang, 0) { s.printerName = printerName.trim(); h.save() }
        PillButton(tr(lang, "testPrint"), C.Secondary, icon = Icons.Filled.Print,
            modifier = Modifier.fillMaxWidth()) {
            val lines = listOf(s.storeName.ifBlank { "A3 Cell" }.uppercase(), tr(lang, "testReceipt"), "-".repeat(32),
                "58mm · A3 Cell", fmtDateTime(System.currentTimeMillis(), lang))
            try { printReceipt(ctx, tr(lang, "testReceipt"), lines) }
            catch (e: Exception) { Toast.makeText(ctx, e.message ?: "Print error", Toast.LENGTH_LONG).show() }
        }
    }
}

@Composable
fun QrisPage(h: Holder, nav: Nav, tick: Int) {
    val s = h.data.settings; val lang = s.lang; val ctx = LocalContext.current
    var merchant by remember { mutableStateOf(s.qrisMerchant) }
    var active by remember { mutableStateOf(s.qrisActive) }
    var imagePath by remember { mutableStateOf(s.qrisImage) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val dest = File(ctx.filesDir, "qris_image")
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { input.copyTo(it) }
                }
                imagePath = dest.absolutePath; s.qrisImage = imagePath; h.save()
            } catch (e: Exception) {
                Toast.makeText(ctx, e.message ?: "Error", Toast.LENGTH_LONG).show()
            }
        }
    }
    SubPage(tr(lang, "qrisStore"), lang, nav) {
        A3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "qrisStore"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = C.Text)
                    Text(if (active) tr(lang, "qrisActive") else tr(lang, "qrisInactive"),
                        fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                }
                Switch(checked = active, onCheckedChange = { active = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                        checkedTrackColor = C.Success, uncheckedTrackColor = C.SurfaceContainer))
            }
        }
        Field(tr(lang, "merchantName"), merchant, { merchant = it })
        val imgFile = File(imagePath)
        if (imagePath.isNotEmpty() && imgFile.exists()) {
            val bmp = remember(imagePath, imgFile.lastModified()) { BitmapFactory.decodeFile(imgFile.absolutePath) }
            if (bmp != null) Image(bmp.asImageBitmap(), "QRIS",
                Modifier.size(220.dp).align(Alignment.CenterHorizontally))
        } else {
            Text(tr(lang, "qrisNoImage"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        }
        PillButton(tr(lang, "pickQrisImage"), C.Secondary, icon = Icons.Filled.QrCode2,
            modifier = Modifier.fillMaxWidth()) { picker.launch("image/*") }
        SaveButton(lang, 0) { s.qrisActive = active; s.qrisMerchant = merchant.trim(); h.save() }
    }
}
