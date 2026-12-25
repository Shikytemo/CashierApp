package com.a3cell.kasir

// Backup & Restore (Kaii 2026-12-24, offline-only, no cloud).
// One JSON file: header metadata + counts + SHA-256 checksum over a
// canonical (key-sorted) serialization of the data payload, so a
// corrupt/truncated file is rejected before anything is replaced.
// QRIS image bytes ride along base64 when present.

import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val BACKUP_KIND = "a3cell-backup"
const val BACKUP_FORMAT_VERSION = 3 // v3: pelanggan/garansi/foto/pengeluaran/tutup kas/void; v1/v2 still restore
const val MAX_PHOTO_BYTES = 3_000_000
const val MAX_PHOTOS_TOTAL_BYTES = 30_000_000

class BackupException(val key: String) : Exception(key)

data class ParsedBackup(
    val data: AppData,
    val exportedAt: Long,
    val qrisBytes: ByteArray?,
    val photos: Map<String, ByteArray> = emptyMap()
)

fun backupFileName(now: Long = System.currentTimeMillis()): String =
    "a3cell-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".json"

// Canonical serialization: object keys sorted recursively, so checksum
// verification does not depend on org.json key ordering.
private fun canonical(v: Any?): String = when (v) {
    null, JSONObject.NULL -> "null"
    is JSONObject -> v.keys().asSequence().toList().sorted()
        .joinToString(",", "{", "}") { k -> JSONObject.quote(k) + ":" + canonical(v.opt(k)) }
    is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canonical(v.opt(it)) }
    is String -> JSONObject.quote(v)
    is Boolean, is Number -> v.toString()
    else -> JSONObject.quote(v.toString())
}

private fun sha256Hex(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

fun buildBackupJson(d: AppData, qrisBytes: ByteArray?, store: Store? = null): JSONObject {
    val st = store ?: LocalContextHolder.store
    val payload = st.toJson(d)
    val exportedAt = System.currentTimeMillis()
    // The backup records its own export time, so a restored phone
    // shows when this backup was made instead of "never backed up".
    payload.optJSONObject("settings")?.put("lastBackupAt", exportedAt)
    val qrisB64 = qrisBytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: ""
    // v3: service condition photos ride along base64, size-guarded.
    // Refuse (honest backupFailed) rather than silently dropping photos.
    val photosArr = JSONArray()
    var photosTotal = 0L
    val ctx = LocalContextHolder.ctx
    d.services.forEach { svc -> svc.photos.forEach { ph ->
        val f = photoFile(ctx, ph.fileName)
        if (f.exists() && f.length() > 0) {
            if (f.length() > MAX_PHOTO_BYTES) throw IllegalStateException("photo too large")
            photosTotal += f.length()
            if (photosTotal > MAX_PHOTOS_TOTAL_BYTES)
                throw IllegalStateException("photos too large")
            photosArr.put(JSONObject().apply {
                put("serviceCode", svc.code); put("fileName", ph.fileName)
                put("base64", Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
            })
        }
    } }
    val checksum = sha256Hex(canonical(payload) + "|" + qrisB64 + "|" + canonical(photosArr))
    return JSONObject().apply {
        put("app", "A3 Cell")
        put("kind", BACKUP_KIND)
        put("formatVersion", BACKUP_FORMAT_VERSION)
        put("exportedAt", exportedAt)
        put("appVersion", BuildConfig.VERSION_NAME)
        put("counts", JSONObject().apply {
            put("sales", d.sales.size); put("services", d.services.size); put("products", d.products.size); put("stockIns", d.stockIns.size)
            put("customers", d.customers.size); put("expenses", d.expenses.size)
            put("closings", d.closings.size); put("photos", photosArr.length())
        })
        put("checksum", checksum)
        put("qrisImageBase64", qrisB64)
        put("photos", photosArr)
        put("data", payload)
    }
}

// Full validation BEFORE any state is touched. Throws BackupException
// with an i18n key for honest, specific error messages.
fun parseBackup(text: String, store: Store): ParsedBackup {
    val root = try { JSONObject(text) } catch (e: Exception) { throw BackupException("errBackupFormat") }
    if (root.optString("kind") != BACKUP_KIND) throw BackupException("errBackupFormat")
    val version = root.optInt("formatVersion", -1)
    if (version < 1) throw BackupException("errBackupFormat")
    if (version > BACKUP_FORMAT_VERSION) throw BackupException("errBackupVersion")
    val payload = root.optJSONObject("data") ?: throw BackupException("errBackupFormat")
    val qrisB64 = root.optString("qrisImageBase64", "")
    val photosArr = root.optJSONArray("photos") ?: JSONArray()
    val expected = root.optString("checksum", "")
    val actual = if (version >= 3)
        sha256Hex(canonical(payload) + "|" + qrisB64 + "|" + canonical(photosArr))
    else sha256Hex(canonical(payload) + "|" + qrisB64)
    if (expected.isEmpty() || actual != expected)
        throw BackupException("errBackupCorrupt")
    // Structural checks: required arrays, sane rows, unique codes.
    for (key in listOf("products", "sales", "services"))
        if (payload.optJSONArray(key) == null) throw BackupException("errBackupCorrupt")
    val d = try { store.fromJson(payload) } catch (e: Exception) { throw BackupException("errBackupCorrupt") }
    val counts = root.optJSONObject("counts")
    if (counts != null && (counts.optInt("sales", -1) != d.sales.size ||
            counts.optInt("services", -1) != d.services.size ||
            counts.optInt("products", -1) != d.products.size ||
            (counts.has("stockIns") && counts.optInt("stockIns", -1) != d.stockIns.size) ||
            (counts.has("customers") && counts.optInt("customers", -1) != d.customers.size) ||
            (counts.has("expenses") && counts.optInt("expenses", -1) != d.expenses.size) ||
            (counts.has("closings") && counts.optInt("closings", -1) != d.closings.size) ||
            (counts.has("photos") && counts.optInt("photos", -1) != photosArr.length())))
        throw BackupException("errBackupCorrupt")
    if (d.sales.any { it.code.isBlank() || it.ts <= 0 || it.total < 0 } ||
        d.services.any { it.code.isBlank() || it.ts <= 0 || it.estimate < 0 } ||
        d.products.any { it.name.isBlank() || it.price < 0 })
        throw BackupException("errBackupCorrupt")
    if (d.sales.map { it.code }.distinct().size != d.sales.size ||
        d.services.map { it.code }.distinct().size != d.services.size)
        throw BackupException("errBackupCorrupt")
    // Sanitize settings enums; numbering must continue past every
    // existing code suffix so no INV/SRV can ever repeat.
    if (d.settings.lang !in setOf("id", "en")) d.settings.lang = "id"
    if (d.settings.theme !in setOf("light", "dark")) d.settings.theme = "light"
    fun maxSuffix(codes: List<String>): Int =
        codes.mapNotNull { it.substringAfterLast('-').toIntOrNull() }.maxOrNull() ?: 0
    d.nextInv = maxOf(d.nextInv, maxSuffix(d.sales.map { it.code }) + 1, 1)
    d.nextSrv = maxOf(d.nextSrv, maxSuffix(d.services.map { it.code }) + 1, 1)
    val qrisBytes = if (qrisB64.isEmpty()) null else try {
        Base64.decode(qrisB64, Base64.DEFAULT)
    } catch (e: Exception) { throw BackupException("errBackupCorrupt") }
    // Photos: validate names (no paths) and sizes before anything is applied.
    val photos = mutableMapOf<String, ByteArray>()
    var photosTotal = 0L
    for (i in 0 until photosArr.length()) {
        val o = photosArr.optJSONObject(i) ?: throw BackupException("errBackupCorrupt")
        val fn = o.optString("fileName")
        if (fn.isBlank() || fn.contains("/") || fn.contains("\\") || fn.contains(".."))
            throw BackupException("errBackupCorrupt")
        val bytes = try { Base64.decode(o.optString("base64"), Base64.DEFAULT) }
            catch (e: Exception) { throw BackupException("errBackupCorrupt") }
        if (bytes.isEmpty() || bytes.size > MAX_PHOTO_BYTES)
            throw BackupException("errBackupCorrupt")
        photosTotal += bytes.size
        if (photosTotal > MAX_PHOTOS_TOTAL_BYTES) throw BackupException("errBackupCorrupt")
        photos[fn] = bytes
    }
    return ParsedBackup(d, root.optLong("exportedAt", 0L), qrisBytes, photos)
}

// Atomic apply: safety copy of current data first, write tmp + rename,
// roll everything back on any failure.
fun applyRestore(store: Store, parsed: ParsedBackup): AppData {
    val ctx = LocalContextHolder.ctx
    val dataFile = store.dataFile
    val safety = File(ctx.filesDir, "a3cell-before-restore.json")
    val qrisSafety = File(ctx.filesDir, "qris_image.before-restore")
    val hadData = dataFile.exists()
    val hadQris = store.qrisFile.exists()
    val photosDir = photoDir(ctx)
    val photosSafety = File(ctx.filesDir, "service-photos.before-restore")
    try {
        if (hadData) dataFile.copyTo(safety, overwrite = true)
        if (hadQris) store.qrisFile.copyTo(qrisSafety, overwrite = true)
        photosSafety.deleteRecursively(); photosSafety.mkdirs()
        photosDir.listFiles()?.forEach { it.copyTo(File(photosSafety, it.name), overwrite = true) }
        val newData = parsed.data
        // QRIS image: restored bytes win; no image in backup = clear it,
        // so settings never point at a stale file from previous data.
        if (parsed.qrisBytes != null) {
            store.qrisFile.writeBytes(parsed.qrisBytes)
            newData.settings.qrisImage = store.qrisFile.absolutePath
        } else {
            store.qrisFile.delete()
            newData.settings.qrisImage = ""
        }
        // Photos: backup set replaces current set exactly (v1/v2 = none,
        // so stale photos from previous data never linger).
        photosDir.listFiles()?.forEach { it.delete() }
        parsed.photos.forEach { (name, bytes) -> File(photosDir, name).writeBytes(bytes) }
        val tmp = File(ctx.filesDir, "a3cell.json.tmp")
        tmp.writeText(store.toJson(newData).toString())
        // Verify the tmp file parses back before it becomes the data.
        store.fromJson(JSONObject(tmp.readText()))
        if (!tmp.renameTo(dataFile)) {
            tmp.copyTo(dataFile, overwrite = true); tmp.delete()
        }
        return newData
    } catch (e: Exception) {
        // Rollback: current data must survive a failed restore intact.
        try {
            if (hadData && safety.exists()) safety.copyTo(dataFile, overwrite = true)
            if (hadQris && qrisSafety.exists()) qrisSafety.copyTo(store.qrisFile, overwrite = true)
            else if (!hadQris) store.qrisFile.delete()
            photoDir(ctx).listFiles()?.forEach { it.delete() }
            photosSafety.listFiles()?.forEach {
                it.copyTo(File(photoDir(ctx), it.name), overwrite = true) }
        } catch (ignored: Exception) { }
        throw e
    }
}

@Composable
fun BackupSection(h: Holder) {
    val d = h.data; val lang = d.settings.lang; val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var status by remember { mutableStateOf("") }
    var statusOk by remember { mutableStateOf(true) }
    var pending by remember { mutableStateOf<ParsedBackup?>(null) }

    fun fail(key: String) {
        statusOk = false; status = tr(lang, key)
        Toast.makeText(ctx, tr(lang, key), Toast.LENGTH_LONG).show()
    }
    fun exportText(): String = buildBackupJson(d, store.qrisBytes(), store).toString(2)
    fun markBackedUp() {
        d.settings.lastBackupAt = System.currentTimeMillis(); h.save()
    }

    val createDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(exportText().toByteArray()) }
                    ?: throw IllegalStateException("no stream")
                markBackedUp(); Sfx.success()
                statusOk = true; status = tr(lang, "backupSaved")
            } catch (e: Exception) { fail("backupFailed") }
        }
    }
    val openDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                val text = ctx.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: throw BackupException("errBackupFormat")
                if (text.length > 50_000_000) throw BackupException("errBackupFormat")
                pending = parseBackup(text, store)
            } catch (e: BackupException) { fail(e.key) }
              catch (e: Exception) { fail("errBackupFormat") }
        }
    }

    Text(tr(lang, "backupRestore"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp, color = C.Text)
    A3Card {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(C.SuccessContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Backup, null, tint = C.Success, modifier = Modifier.size(21.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr(lang, "backupRestore"), fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = C.Text)
                    Text(tr(lang, "backupSub"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                }
            }
            Text(
                if (d.settings.lastBackupAt > 0)
                    "${tr(lang, "lastBackup")}: ${fmtDateTime(d.settings.lastBackupAt, lang)}"
                else tr(lang, "neverBackup"),
                fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(tr(lang, "makeBackup"), C.Primary, icon = Icons.Filled.SaveAlt,
                    modifier = Modifier.weight(1f)) { createDoc.launch(backupFileName()) }
                PillButton(tr(lang, "shareBackup"), C.Secondary, icon = Icons.Filled.Share,
                    modifier = Modifier.weight(1f)) {
                    try {
                        val dir = File(ctx.cacheDir, "backups").apply { mkdirs() }
                        val file = File(dir, backupFileName())
                        file.writeText(exportText())
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(intent, tr(lang, "shareBackup")))
                        markBackedUp()
                    } catch (e: Exception) { fail("backupFailed") }
                }
            }
            PillButton(tr(lang, "restoreFile"), C.Card, fg = C.Text, icon = Icons.Filled.Restore,
                modifier = Modifier.fillMaxWidth()) {
                openDoc.launch(arrayOf("*/*"))
            }
            val auto = remember(h.tick) { store.autoSnapshots().firstOrNull() }
            if (auto != null) {
                HorizontalDivider(color = C.Border)
                Text("${tr(lang, "autoBackup")}: ${fmtDateTime(auto.lastModified(), lang)}",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                PillButton(tr(lang, "restoreAuto"), C.Card, fg = C.Text, icon = Icons.Filled.History,
                    modifier = Modifier.fillMaxWidth()) {
                    try { pending = parseBackup(auto.readText(), store) }
                    catch (e: BackupException) { fail(e.key) }
                    catch (e: Exception) { fail("errBackupFormat") }
                }
            }
            if (status.isNotEmpty())
                Text(status, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                    color = if (statusOk) C.Success else C.Error)
        }
    }

    pending?.let { p ->
        A3Dialog(onDismiss = { pending = null },
            title = tr(lang, "restorePreview"),
            confirmText = tr(lang, "restoreNow"), confirmColor = C.Error,
            dismissText = tr(lang, "cancel"),
            onConfirm = {
                try {
                    val restored = applyRestore(store, p)
                    h.data = restored; h.tick++
                    Sfx.success()
                    statusOk = true; status = tr(restored.settings.lang, "restoreDone")
                    Toast.makeText(ctx, status, Toast.LENGTH_LONG).show()
                } catch (e: Exception) { fail("restoreFailed") }
                pending = null
            }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.exportedAt > 0)
                    Text("${tr(lang, "backupDate")}: ${fmtDateTime(p.exportedAt, lang)}",
                        fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text)
                Text("${p.data.sales.size} ${tr(lang, "salesCount")} · " +
                     "${p.data.services.size} ${tr(lang, "servicesCount")} · " +
                     "${p.data.products.size} ${tr(lang, "productsCount")} · " +
                     "${p.data.customers.size} ${tr(lang, "customersShort")} · " +
                     "${p.photos.size} ${tr(lang, "photosShort")}",
                    fontFamily = Hanken, fontSize = 14.sp, color = C.Text)
                Text(tr(lang, "restoreWarning"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            }
        }
    }
}
