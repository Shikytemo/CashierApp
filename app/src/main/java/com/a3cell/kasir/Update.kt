package com.a3cell.kasir

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// OTA auto-update from GitHub Releases of BuildConfig.OTA_REPO (Shikytemo/CashierApp).
// Tag scheme: build-<versionCode>; asset: a3-cell-<versionName>.apk.
// An update is offered ONLY when the release versionCode is greater than the
// installed one (anti-downgrade). Errors are reported honestly, never as
// "up to date".

data class UpdateInfo(
    val versionCode: Int, val versionName: String, val tag: String,
    val notes: String, val apkUrl: String, val apkName: String, val size: Long
)

sealed class CheckResult {
    data class Available(val info: UpdateInfo) : CheckResult()
    data class UpToDate(val latestTag: String) : CheckResult()
    object NoRelease : CheckResult()
    data class Error(val kind: String) : CheckResult() // offline | ratelimit | http | parse | noapk
}

object OtaPrefs {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("a3cell_ota", Context.MODE_PRIVATE)
    fun lastCheckMs(ctx: Context): Long = prefs(ctx).getLong("last_check_ms", 0L)
    fun lastResult(ctx: Context): String = prefs(ctx).getString("last_result", "none") ?: "none"
    fun dismissedTag(ctx: Context): String = prefs(ctx).getString("dismissed_tag", "") ?: ""
    fun saveCheck(ctx: Context, resultCode: String) {
        prefs(ctx).edit().putLong("last_check_ms", System.currentTimeMillis())
            .putString("last_result", resultCode).apply()
    }
    fun dismiss(ctx: Context, tag: String) {
        prefs(ctx).edit().putString("dismissed_tag", tag).apply()
    }
    const val AUTO_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000
}

private fun openConn(url: String): HttpURLConnection {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 12000
    conn.readTimeout = 30000
    conn.setRequestProperty("User-Agent", "A3Cell/${BuildConfig.VERSION_NAME} (Android; OTA)")
    conn.setRequestProperty("Accept", "application/vnd.github+json")
    return conn
}

suspend fun checkForUpdate(ctx: Context): CheckResult = withContext(Dispatchers.IO) {
    val result: CheckResult = try {
        val conn = openConn("https://api.github.com/repos/${BuildConfig.OTA_REPO}/releases/latest")
        val code = conn.responseCode
        when {
            code == 404 -> CheckResult.NoRelease
            code == 403 || code == 429 -> CheckResult.Error("ratelimit")
            code != 200 -> CheckResult.Error("http$code")
            else -> {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseRelease(JSONObject(body))
            }
        }
    } catch (e: Exception) {
        CheckResult.Error("offline")
    }
    OtaPrefs.saveCheck(ctx, when (result) {
        is CheckResult.Available -> "available:${result.info.tag}"
        is CheckResult.UpToDate -> "uptodate"
        is CheckResult.NoRelease -> "norelease"
        is CheckResult.Error -> "error:${result.kind}"
    })
    result
}

private fun parseRelease(o: JSONObject): CheckResult {
    return try {
        val tag = o.optString("tag_name")
        val m = Regex("""build-(\d+)""").find(tag) ?: return CheckResult.Error("parse")
        val vc = m.groupValues[1].toInt()
        val name = o.optString("name").ifBlank { tag }
        val versionName = name.removePrefix("A3 Cell").trim().ifBlank { tag }
        val notes = o.optString("body")
        var apkUrl = ""; var apkName = ""; var size = 0L
        val assets = o.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val n = a.optString("name")
                if (n.endsWith(".apk", ignoreCase = true)) {
                    apkName = n; apkUrl = a.optString("browser_download_url"); size = a.optLong("size")
                    break
                }
            }
        }
        if (vc <= BuildConfig.VERSION_CODE) return CheckResult.UpToDate(tag)
        if (apkUrl.isBlank()) return CheckResult.Error("noapk")
        CheckResult.Available(UpdateInfo(vc, versionName, tag, notes, apkUrl, apkName, size))
    } catch (e: Exception) {
        CheckResult.Error("parse")
    }
}

// Downloads to cache/updates/*.apk.part, verifies size + package, renames on success.
// Throws on error/cancel and removes the .part file.
suspend fun downloadUpdate(ctx: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File =
    withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val part = File(dir, "a3-cell-${info.versionCode}.apk.part")
        val dest = File(dir, "a3-cell-${info.versionCode}.apk")
        try {
            var url = info.apkUrl
            var conn: HttpURLConnection
            var redirects = 0
            while (true) {
                conn = openConn(url)
                conn.instanceFollowRedirects = false
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: throw Exception("redirect")
                    conn.disconnect()
                    if (++redirects > 5) throw Exception("redirect")
                    url = loc
                } else if (code == 200) break
                else throw Exception("http$code")
            }
            val total = if (info.size > 0) info.size else conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt().coerceIn(0, 100)
                            withContext(Dispatchers.Main) { onProgress(pct) }
                        }
                    }
                }
            }
            if (done <= 0L) throw Exception("empty")
            if (info.size > 0 && done != info.size) throw Exception("size")
            // Verify it really is a newer A3 Cell APK before offering install.
            val archive = ctx.packageManager.getPackageArchiveInfo(part.absolutePath, 0)
                ?: throw Exception("badapk")
            val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode.toInt()
                else @Suppress("DEPRECATION") archive.versionCode
            if (archive.packageName != ctx.packageName || archiveCode <= BuildConfig.VERSION_CODE)
                throw Exception("badapk")
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) throw Exception("rename")
            dest
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }

// Returns true if the installer was launched; false if the user must first
// allow "install unknown apps" (settings screen is opened for them).
fun installUpdate(ctx: Context, file: File): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !ctx.packageManager.canRequestPackageInstalls()) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return false
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    ctx.startActivity(
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    return true
}

fun updateResultText(lang: String, code: String): String = when {
    code == "none" -> tr(lang, "updateNeverChecked")
    code == "uptodate" -> tr(lang, "updateUpToDate")
    code == "norelease" -> tr(lang, "updateNoRelease")
    // Stale-label fix: a remembered "available:build-N" must not survive the
    // OTA install of build N itself; installed >= known latest = up to date.
    code.startsWith("available:") -> {
        val known = Regex("""build-(\d+)""").find(code)?.groupValues?.get(1)?.toIntOrNull()
        if (known != null && known <= BuildConfig.VERSION_CODE) tr(lang, "updateUpToDate")
        else tr(lang, "updateAvailable") + " " + code.removePrefix("available:")
    }
    code.startsWith("error:ratelimit") -> tr(lang, "updateRateLimit")
    code.startsWith("error:") -> tr(lang, "updateCheckFailed")
    else -> code
}

@Composable
fun UpdateDialog(lang: String, info: UpdateInfo, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Int?>(null) }
    var downloaded by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf("") }
    var needPermission by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun startInstall(file: File) {
        try {
            needPermission = !installUpdate(ctx, file)
            if (!needPermission) onDismiss()
        } catch (e: Exception) {
            error = tr(lang, "updateInstallFailed")
        }
    }

    AlertDialog(
        onDismissRequest = { if (progress == null) onDismiss() },
        containerColor = C.Card, shape = RoundedCornerShape(16.dp),
        title = {
            Text("${tr(lang, "updateAvailable")} ${info.versionName}",
                fontFamily = Outfit, fontWeight = FontWeight.Bold, color = C.Text)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${tr(lang, "currentVersion")}: ${BuildConfig.VERSION_NAME} · " +
                    "${tr(lang, "newVersion")}: ${info.versionName} (${info.tag})",
                    fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
                if (info.notes.isNotBlank())
                    Text(info.notes.take(600), fontFamily = Hanken, fontSize = 13.sp, color = C.Text)
                val p = progress
                if (p != null) {
                    LinearProgressIndicator(progress = { p / 100f },
                        modifier = Modifier.fillMaxWidth(), color = C.Primary,
                        trackColor = C.SurfaceContainer)
                    Text("${tr(lang, "downloading")} $p%",
                        fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp, color = C.Text)
                }
                if (needPermission)
                    Text(tr(lang, "updateNeedPermission"),
                        fontFamily = Hanken, fontSize = 13.sp, color = C.Warning)
                if (error.isNotEmpty())
                    Text(error, fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp, color = C.Error)
            }
        },
        confirmButton = {
            val file = downloaded
            if (progress != null) {
                TextButton(onClick = { job?.cancel(); job = null; progress = null }) {
                    Text(tr(lang, "cancel"), fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Error)
                }
            } else {
                TextButton(onClick = {
                    error = ""
                    if (file != null) {
                        startInstall(file)
                    } else {
                        progress = 0
                        job = scope.launch {
                            try {
                                val f = downloadUpdate(ctx, info) { progress = it }
                                downloaded = f; progress = null
                                startInstall(f)
                            } catch (e: CancellationException) {
                                progress = null
                            } catch (e: Exception) {
                                progress = null
                                error = tr(lang, "updateDownloadFailed")
                            }
                        }
                    }
                }) {
                    Text(if (file != null) tr(lang, "installUpdate") else tr(lang, "downloadInstall"),
                        fontFamily = Hanken, fontWeight = FontWeight.Bold, color = C.Primary)
                }
            }
        },
        dismissButton = {
            if (progress == null) TextButton(onClick = onDismiss) {
                Text(tr(lang, "later"), fontFamily = Hanken, color = C.Muted)
            }
        })
}

// Settings "Pembaruan" section: current version, manual check, last result.
@Composable
fun UpdateSection(lang: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var resultCode by remember { mutableStateOf(OtaPrefs.lastResult(ctx)) }
    var lastMs by remember { mutableStateOf(OtaPrefs.lastCheckMs(ctx)) }
    var available by remember { mutableStateOf<UpdateInfo?>(null) }

    Text(tr(lang, "updates"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp, color = C.Text)
    A3Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).let { it }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.SystemUpdate, null, tint = C.Secondary, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("A3 Cell ${BuildConfig.VERSION_NAME}",
                    fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text)
                Text(updateResultText(lang, resultCode) +
                    if (lastMs > 0) " · ${fmtDateTime(lastMs, lang)}" else "",
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        PillButton(
            if (checking) tr(lang, "checkingUpdate") else tr(lang, "checkUpdate"),
            C.Secondary, icon = Icons.Filled.Refresh,
            modifier = Modifier.fillMaxWidth(), enabled = !checking) {
            checking = true
            scope.launch {
                when (val r = checkForUpdate(ctx)) {
                    is CheckResult.Available -> available = r.info
                    else -> Unit
                }
                resultCode = OtaPrefs.lastResult(ctx)
                lastMs = OtaPrefs.lastCheckMs(ctx)
                checking = false
            }
        }
    }
    available?.let { info ->
        UpdateDialog(lang, info) { available = null }
    }
}

// Auto-check on launch, at most once per 6 hours; dialog only for a newer
// release the user has not already postponed.
@Composable
fun AutoUpdateCheck(lang: String) {
    val ctx = LocalContext.current
    var available by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        val due = System.currentTimeMillis() - OtaPrefs.lastCheckMs(ctx) >=
            OtaPrefs.AUTO_CHECK_INTERVAL_MS
        if (due) {
            val r = checkForUpdate(ctx)
            if (r is CheckResult.Available && r.info.tag != OtaPrefs.dismissedTag(ctx))
                available = r.info
        }
    }
    available?.let { info ->
        UpdateDialog(lang, info) {
            OtaPrefs.dismiss(ctx, info.tag)
            available = null
        }
    }
}
