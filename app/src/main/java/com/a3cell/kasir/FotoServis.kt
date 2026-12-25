package com.a3cell.kasir

// Foto kondisi HP di tiket servis: kamera, galeri, kompres, thumbnail.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

// ---------- 3 foto kondisi ----------
fun photoDir(ctx: Context): File = File(ctx.filesDir, "service-photos").apply { mkdirs() }
fun photoFile(ctx: Context, fileName: String): File = File(photoDir(ctx), fileName)

fun loadBitmapSampled(file: File, maxDim: Int): Bitmap? {
    if (!file.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim)
        sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return try { BitmapFactory.decodeFile(file.absolutePath, opts) } catch (e: Exception) { null }
}

// Compress to max 1280px JPEG 80 into internal storage. Returns filename.
// Reads the source bytes once (photo-picker URIs are one-shot grants in
// practice); camera temp files come through the same path.
fun storeServicePhoto(ctx: Context, uri: Uri, serviceCode: String, label: String): String? {
    return try {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return null
        if (bytes.isEmpty() || bytes.size > 25_000_000) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1280 || bounds.outHeight / (sample * 2) >= 1280)
            sample *= 2
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        // Respect EXIF rotation (camera photos).
        try {
            val exif = ExifInterface(java.io.ByteArrayInputStream(bytes))
            val rot = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rot != 0f) {
                val m = Matrix().apply { postRotate(rot) }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
        } catch (e: Exception) { /* rotation is best-effort */ }
        val scale = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        if (scale < 1f) bmp = Bitmap.createScaledBitmap(bmp,
            (bmp.width * scale).toInt().coerceAtLeast(1),
            (bmp.height * scale).toInt().coerceAtLeast(1), true)
        val name = serviceCode.replace(Regex("[^A-Za-z0-9-]"), "_") + "-" + label + "-" +
            System.currentTimeMillis() + ".jpg"
        FileOutputStream(photoFile(ctx, name)).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        }
        name
    } catch (e: Exception) {
        android.util.Log.e("A3Cell", "storeServicePhoto failed", e); null
    }
}

@Composable
fun PhotoSection(h: Holder, service: Service) {
    val lang = h.data.settings.lang; val ctx = LocalContext.current
    var labelIdx by remember { mutableStateOf(0) } // 0 masuk, 1 selesai
    var viewing by remember { mutableStateOf<ServicePhoto?>(null) }
    var deleting by remember { mutableStateOf<ServicePhoto?>(null) }
    var cameraTemp by remember { mutableStateOf<File?>(null) }
    fun addPhoto(uri: Uri) {
        val label = if (labelIdx == 0) "masuk" else "selesai"
        val name = storeServicePhoto(ctx, uri, service.code, label)
        if (name == null) {
            Toast.makeText(ctx, tr(lang, "photoFailed"), Toast.LENGTH_LONG).show()
        } else {
            service.photos.add(ServicePhoto(UUID.randomUUID().toString(), name, label,
                System.currentTimeMillis()))
            h.save(); Sfx.success()
        }
    }
    // TakePicture contract: system camera writes to our FileProvider URI,
    // no CAMERA permission needed.
    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraTemp
        if (ok && f != null && f.exists() && f.length() > 0) addPhoto(Uri.fromFile(f))
        f?.delete(); cameraTemp = null
    }
    val gallery = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) addPhoto(uri)
    }
    A3Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.PhotoCamera, null, tint = C.Secondary, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr(lang, "photos"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp, color = C.Text, modifier = Modifier.weight(1f))
            Badge(service.photos.size.toString(), C.SecondaryContainer, C.OnSecondaryContainer)
        }
        Spacer(Modifier.height(10.dp))
        if (service.photos.isEmpty())
            Text(tr(lang, "photoNone"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
        service.photos.chunked(3).forEach { rowPhotos ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowPhotos.forEach { ph ->
                    val file = photoFile(ctx, ph.fileName)
                    val bmp = remember(ph.fileName, file.lastModified()) {
                        loadBitmapSampled(file, 400) }
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth().height(92.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(C.SurfaceContainer, RoundedCornerShape(12.dp))
                            .border(1.dp, C.Border, RoundedCornerShape(12.dp))
                            .clickable { Sfx.tap(); viewing = ph },
                            contentAlignment = Alignment.Center) {
                            if (bmp != null) Image(bmp.asImageBitmap(), ph.label,
                                Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Filled.BrokenImage, null, tint = C.Muted,
                                modifier = Modifier.size(26.dp))
                            Box(Modifier.align(Alignment.TopEnd).padding(4.dp)
                                .background(C.Card, RoundedCornerShape(999.dp))
                                .clickable { Sfx.tap(); deleting = ph }.padding(4.dp)) {
                                Icon(Icons.Filled.Close, tr(lang, "delete"),
                                    tint = C.Error, modifier = Modifier.size(15.dp))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Badge(tr(lang, if (ph.label == "selesai") "photoDone" else "photoIn"),
                            if (ph.label == "selesai") C.SuccessContainer else C.SecondaryContainer,
                            if (ph.label == "selesai") C.OnSuccessContainer else C.OnSecondaryContainer)
                    }
                }
                repeat(3 - rowPhotos.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
        Segmented(listOf(tr(lang, "photoIn"), tr(lang, "photoDone")), labelIdx, C.Secondary) {
            labelIdx = it
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(tr(lang, "takePhoto"), C.Secondary, icon = Icons.Filled.PhotoCamera,
                modifier = Modifier.weight(1f)) {
                try {
                    val dir = File(ctx.cacheDir, "photos").apply { mkdirs() }
                    val f = File(dir, "capture-" + System.currentTimeMillis() + ".jpg")
                    cameraTemp = f
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                    camera.launch(uri)
                } catch (e: Exception) {
                    Toast.makeText(ctx, tr(lang, "photoFailed"), Toast.LENGTH_LONG).show()
                }
            }
            PillButton(tr(lang, "pickGallery"), C.Card, fg = C.Text, icon = Icons.Filled.PhotoLibrary,
                modifier = Modifier.weight(1f)) { gallery.launch("image/*") }
        }
    }
    viewing?.let { ph ->
        val file = photoFile(ctx, ph.fileName)
        val bmp = remember(ph.fileName, file.lastModified()) { loadBitmapSampled(file, 1400) }
        A3Dialog(onDismiss = { viewing = null },
            title = tr(lang, if (ph.label == "selesai") "photoDone" else "photoIn"),
            dismissText = tr(lang, "close")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bmp != null) Image(bmp.asImageBitmap(), ph.label,
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.FillWidth)
                else Text(tr(lang, "photoFailed"), fontFamily = Hanken, color = C.Error)
                Text(fmtDateTime(ph.ts, lang), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            }
        }
    }
    deleting?.let { ph ->
        A3Dialog(onDismiss = { deleting = null }, title = tr(lang, "delete"),
            confirmText = tr(lang, "delete"), confirmColor = C.Error,
            dismissText = tr(lang, "cancel"),
            onConfirm = {
                service.photos.remove(ph)
                try { photoFile(ctx, ph.fileName).delete() } catch (e: Exception) { }
                h.save(); deleting = null
            }) {
            Text(tr(lang, "deletePhoto"), fontFamily = Hanken, color = C.Muted)
        }
    }
}
