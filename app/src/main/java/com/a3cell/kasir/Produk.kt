package com.a3cell.kasir

// Daftar barang & sparepart (tambah/edit/hapus, modal, garansi produk).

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
fun ProductsPage(h: Holder, nav: Nav, tick: Int) {
    val d = h.data; val lang = d.settings.lang
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Product?>(null) }
    var adding by remember { mutableStateOf(false) }
    SubPage(tr(lang, "productList"), lang, nav) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${d.products.size} ${tr(lang, "products")} · ${d.products.count { it.stock <= 2 }} ${tr(lang, "lowStockCount")}",
                fontFamily = Hanken, fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
            PillButton(tr(lang, "addProduct"), C.Primary, icon = Icons.Filled.Add) { adding = true }
        }
        PillButton(tr(lang, "addStockIn"), C.Success, icon = Icons.Filled.AddBox,
            modifier = Modifier.fillMaxWidth()) { nav.settingPage = "stockin" }
        Field(tr(lang, "searchProduct"), query, { query = it })
        d.products.filter { it.name.contains(query, true) }.forEach { p ->
            A3Card(onClick = { editing = p }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${if (p.category == "Sparepart") tr(lang, "sparepart") else tr(lang, "goods")} · ${tr(lang, "stock")} ${p.stock} · ${tr(lang, "costPrice")} " +
                            (if (p.cost > 0) rp(p.cost) else tr(lang, "costMissing")) +
                            " · ${tr(lang, "warranty")} " +
                            if (p.warrantyDays > 0) "${p.warrantyDays} ${tr(lang, "daysAgo")}"
                            else "${d.settings.warrantySaleDays} ${tr(lang, "daysAgo")}",
                            fontFamily = Hanken, fontSize = 12.sp,
                            color = if (p.stock <= 2) C.Warning else C.Muted)
                    }
                    Text(rp(p.price), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = C.Text)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Edit, tr(lang, "editProduct"), tint = C.Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
    if (adding || editing != null) {
        ProductDialog(h, tick, editing, onDismiss = { adding = false; editing = null })
    }
}

@Composable
fun ProductDialog(h: Holder, tick: Int, existing: Product?, onDismiss: () -> Unit) {
    val d = h.data; val lang = d.settings.lang
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var category by remember { mutableStateOf(if (existing?.category == "Sparepart") 1 else 0) }
    var priceText by remember { mutableStateOf(existing?.price?.toString() ?: "") }
    var stockText by remember { mutableStateOf(existing?.stock?.toString() ?: "0") }
    var costText by remember { mutableStateOf(existing?.cost?.takeIf { it > 0 }?.toString() ?: "") }
    var warrantyText by remember { mutableStateOf(
        existing?.warrantyDays?.takeIf { it > 0 }?.toString() ?: "") }
    var error by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    A3Dialog(onDismiss = onDismiss,
        title = if (existing == null) tr(lang, "addProduct") else tr(lang, "editProduct"),
        confirmText = tr(lang, "save"), dismissText = tr(lang, "cancel"),
        onConfirm = {
                val price = parseMoney(priceText); val stock = stockText.toIntOrNull() ?: -1
                if (name.isBlank() || price <= 0 || stock < 0) {
                    error = tr(lang, "errProduct")
                } else {
                    val cat = if (category == 1) "Sparepart" else "Barang"
                    val cost = parseMoney(costText)
                    val wDays = (warrantyText.toIntOrNull() ?: 0).coerceIn(0, 3650)
                    if (existing == null) d.products.add(Product(UUID.randomUUID().toString(), name.trim(), cat, price, stock, cost, wDays))
                    else { existing.name = name.trim(); existing.category = cat; existing.price = price; existing.stock = stock; existing.cost = cost; existing.warrantyDays = wDays }
                    h.save(); onDismiss()
                }
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(tr(lang, "productName"), name, { name = it })
                Segmented(listOf(tr(lang, "goods"), tr(lang, "sparepart")), category) { category = it }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(tr(lang, "price"), priceText, { priceText = digitsOnly(it) },
                        modifier = Modifier.weight(1.4f), keyboard = KeyboardType.Number)
                    Field(tr(lang, "stock"), stockText, { stockText = digitsOnly(it) },
                        modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
                }
                Field(tr(lang, "costPriceOpt"), costText, { costText = digitsOnly(it) },
                    keyboard = KeyboardType.Number)
                Field(tr(lang, "warrantyProductDays"), warrantyText,
                    { warrantyText = digitsOnly(it) }, keyboard = KeyboardType.Number)
                if (parseMoney(priceText) > 0 && parseMoney(costText) > 0)
                    Text("${tr(lang, "margin")}: ${rp(parseMoney(priceText) - parseMoney(costText))}",
                        fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        color = C.Success)
                if (error.isNotEmpty())
                    Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Error)
                if (existing != null) {
                    if (!confirmDelete) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, null, tint = C.Error, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "delete"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Error)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(lang, "deleteConfirm"), fontFamily = Hanken, fontSize = 13.sp,
                                color = C.Text, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                d.products.remove(existing); h.save(); onDismiss()
                            }) { Text(tr(lang, "delete"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Error) }
                            TextButton(onClick = { confirmDelete = false }) {
                                Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted)
                            }
                        }
                    }
                }
            }
    }
}
