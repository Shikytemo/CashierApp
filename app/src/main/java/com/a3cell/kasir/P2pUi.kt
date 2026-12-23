package com.a3cell.kasir

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

// Decode a QR invite from a gallery image (screenshot/photo). Dense invite
// QRs in full-screen screenshots need help: try the bitmap as-is, upscaled,
// a centre-square crop upscaled, both binarizers, and 90-degree rotations.
// Null when no QR is found.
fun decodeQrFromBitmap(src: Bitmap): String? {
    var bmp = src
    val maxDim = 2000
    if (bmp.width > maxDim || bmp.height > maxDim) {
        val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height)
        bmp = Bitmap.createScaledBitmap(bmp,
            (bmp.width * scale).toInt().coerceAtLeast(1),
            (bmp.height * scale).toInt().coerceAtLeast(1), true)
    }
    val candidates = mutableListOf(bmp)
    if (bmp.width < 1600)
        candidates += Bitmap.createScaledBitmap(bmp, bmp.width * 2, bmp.height * 2, true)
    val side = minOf(bmp.width, bmp.height)
    val crop = Bitmap.createBitmap(bmp, (bmp.width - side) / 2,
        (bmp.height - side) / 2, side, side)
    candidates += Bitmap.createScaledBitmap(crop, 1400, 1400, true)
    candidates += crop
    val hints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
    for (candidate in candidates) {
        for (angle in listOf(0f, 90f, 180f, 270f)) {
            val rotated = if (angle == 0f) candidate else {
                val m = Matrix().apply { postRotate(angle) }
                Bitmap.createBitmap(candidate, 0, 0,
                    candidate.width, candidate.height, m, true)
            }
            val pixels = IntArray(rotated.width * rotated.height)
            rotated.getPixels(pixels, 0, rotated.width, 0, 0,
                rotated.width, rotated.height)
            val source = RGBLuminanceSource(rotated.width, rotated.height, pixels)
            for (binarizer in listOf(
                HybridBinarizer(source),
                com.google.zxing.common.GlobalHistogramBinarizer(source))) {
                try {
                    val result = MultiFormatReader().decode(
                        BinaryBitmap(binarizer), hints)
                    if (!result.text.isNullOrBlank()) return result.text
                } catch (e: Exception) { /* try next strategy */ }
            }
        }
    }
    return null
}


fun qrBitmap(text: String, size: Int = 640): Bitmap {
    val matrix = MultiFormatWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) for (y in 0 until size)
        bmp.setPixel(x, y, if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
    return bmp
}

fun roleLabel(lang: String, role: String): String = when (role) {
    "owner" -> tr(lang, "owner")
    "kasir" -> tr(lang, "cashierRole")
    "teknisi" -> tr(lang, "technician")
    "admin" -> tr(lang, "adminRole")
    else -> role
}

@Composable
fun DevicesPage(h: Holder, nav: Nav, tick: Int) {
    val lang = h.data.settings.lang
    val ctx = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") P2p.uiTick
    val st = P2p.state
    var myName by remember { mutableStateOf(st.myName) }
    var myCode by remember { mutableStateOf(st.myCode.ifBlank { "KI" }) }
    var inviteText by remember { mutableStateOf("") }
    var pasteText by remember { mutableStateOf(PendingJoin.invite) }
    var showInvite by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var revokeTarget by remember { mutableStateOf<Member?>(null) }
    var approveTarget by remember { mutableStateOf<JoinRequest?>(null) }
    var turnUrl by remember { mutableStateOf(st.turnUrl) }
    var turnUser by remember { mutableStateOf(st.turnUser) }
    var turnPass by remember { mutableStateOf(st.turnPass) }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result?.contents
        if (!contents.isNullOrBlank()) {
            pasteText = contents
            if (myName.isNotBlank()) P2p.joinGroup(contents, myName.trim())
        }
    }
    var galleryError by remember { mutableStateOf(false) }
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            galleryError = false
            try {
                val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
                val contents = bmp?.let { decodeQrFromBitmap(it) }
                if (contents.isNullOrBlank()) {
                    galleryError = true
                    Toast.makeText(ctx, tr(lang, "noQrFound"), Toast.LENGTH_LONG).show()
                } else {
                    pasteText = contents
                    if (myName.isNotBlank()) P2p.joinGroup(contents, myName.trim())
                }
            } catch (e: Exception) {
                galleryError = true
                Toast.makeText(ctx, tr(lang, "noQrFound"), Toast.LENGTH_LONG).show()
            }
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { }
    fun requestNotif() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    SubPage(tr(lang, "devices"), lang, nav) {
        A3Card(bg = C.SecondaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Sync, null, tint = C.OnSecondaryContainer,
                    modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr(lang, "p2pNote"), fontFamily = Hanken, fontSize = 13.sp,
                    color = C.OnSecondaryContainer)
            }
        }
        if (!st.inGroup) {
            Text(tr(lang, "notInGroup"), fontFamily = Hanken, fontSize = 14.sp, color = C.Muted)
            if (P2p.joinError == "revoked")
                Text(tr(lang, "revokedMsg"), fontFamily = Hanken, fontWeight = FontWeight.Bold,
                    fontSize = 14.sp, color = C.Error)
            Field(tr(lang, "deviceName"), myName, { myName = it }, hint = "Kaii / Ridho / Ryo")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(tr(lang, "deviceCode"), myCode,
                    { myCode = it.uppercase().filter { c -> c.isLetter() }.take(2) },
                    modifier = Modifier.weight(1f), hint = "KI")
                Column(Modifier.weight(1.4f)) {
                    Spacer(Modifier.height(18.dp))
                    PillButton(tr(lang, "createGroup"), C.Primary, icon = Icons.Filled.GroupAdd,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = myName.isNotBlank() && myCode.length == 2) {
                        requestNotif()
                        P2p.createGroup(myName.trim(), myCode)
                        Toast.makeText(ctx, tr(lang, "groupCreated"), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            HorizontalDivider(color = C.Border)
            Text(tr(lang, "joinGroup"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp, color = C.Text)
            Text(tr(lang, "scanOwnerQr"), fontFamily = Hanken, fontSize = 13.sp, color = C.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(tr(lang, "scanQr"), C.Secondary, icon = Icons.Filled.QrCodeScanner,
                    modifier = Modifier.weight(1f), enabled = myName.isNotBlank()) {
                    requestNotif()
                    val options = ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt(tr(lang, "scanOwnerQr"))
                        setBeepEnabled(false); setOrientationLocked(true)
                    }
                    scanLauncher.launch(options)
                }
                PillButton(tr(lang, "pickGallery"), C.Primary, icon = Icons.Filled.PhotoLibrary,
                    modifier = Modifier.weight(1f), enabled = myName.isNotBlank()) {
                    requestNotif()
                    galleryLauncher.launch("image/*")
                }
            }
            if (galleryError)
                Text(tr(lang, "noQrFound"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Error)
            Field(tr(lang, "pasteInvite"), pasteText, { pasteText = it }, singleLine = false)
            if (P2p.joinWaiting)
                Text(tr(lang, "waitingApproval"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Secondary)
            if (P2p.joinError == "invalid" || P2p.joinError == "expired")
                Text(tr(lang, "invalidInvite"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Error)
            if (P2p.joinError == "rejected")
                Text(tr(lang, "reject"), fontFamily = Hanken,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = C.Error)
            PillButton(tr(lang, "join"), C.Primary, icon = Icons.Filled.Login,
                modifier = Modifier.fillMaxWidth(),
                enabled = myName.isNotBlank() && pasteText.isNotBlank() && !P2p.joinWaiting) {
                requestNotif()
                P2p.joinGroup(pasteText.trim(), myName.trim())
            }
            Text("${tr(lang, "fingerprint")}: ${DeviceKeys.fingerprint()}",
                fontFamily = Mono, fontSize = 12.sp, color = C.Muted)
        } else {
            // status card
            A3Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(
                        if (P2p.anyPeerConnected()) C.Success
                        else if (P2p.relaysConnected > 0) C.Warning else C.Muted,
                        RoundedCornerShape(999.dp)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${tr(lang, "inGroupAs")} ${st.myName} · " +
                            "${roleLabel(lang, st.myRole)} · ${st.myCode}",
                            fontFamily = Hanken, fontWeight = FontWeight.Bold,
                            fontSize = 14.sp, color = C.Text)
                        Text(buildString {
                            append(if (P2p.relaysConnected > 0)
                                "${tr(lang, "relayConnected")} (${P2p.relaysConnected})"
                                else tr(lang, "relayOff"))
                            append(" · ")
                            append(if (st.lastSyncAt > 0)
                                "${tr(lang, "lastSync")} ${fmtTime(st.lastSyncAt)}"
                                else tr(lang, "neverSynced"))
                            val waiting = P2p.waitingCount()
                            if (waiting > 0) append(" · $waiting ${tr(lang, "waitingSend")}")
                        }, fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    }
                }
                if (P2p.directFailed) {
                    Spacer(Modifier.height(8.dp))
                    Text(tr(lang, "cannotDirect"), fontFamily = Hanken, fontSize = 12.sp,
                        color = C.Warning)
                }
                Spacer(Modifier.height(10.dp))
                PillButton(tr(lang, "syncNow"), C.Secondary, icon = Icons.Filled.Sync,
                    modifier = Modifier.fillMaxWidth()) { P2p.syncNow() }
            }
            // always connected toggle
            A3Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(C.SecondaryContainer,
                        RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.NotificationsActive, null,
                            tint = if (C.dark) C.OnSecondaryContainer else C.Secondary,
                            modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tr(lang, "alwaysConnected"), fontFamily = Hanken,
                            fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text)
                        Text(tr(lang, "alwaysConnectedSub"), fontFamily = Hanken,
                            fontSize = 12.sp, color = C.Muted)
                    }
                    Switch(checked = st.alwaysConnected, onCheckedChange = { on ->
                        if (on) requestNotif()
                        P2p.setAlwaysConnected(on)
                    }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                        checkedTrackColor = C.Primary,
                        uncheckedTrackColor = C.SurfaceContainer))
                }
            }
            // pending join requests (owner/admin)
            if (P2p.joinRequests.isNotEmpty()) {
                Text(tr(lang, "joinRequestFrom"), fontFamily = Outfit,
                    fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = C.Text)
                P2p.joinRequests.forEach { req ->
                    A3Card(bg = C.WarningContainer) {
                        Text(req.nama, fontFamily = Hanken, fontWeight = FontWeight.Bold,
                            fontSize = 15.sp, color = C.OnWarningContainer)
                        Text("${tr(lang, "confirmCode")}: " +
                            hex(sha256(unb64(req.pubkey))).take(4).uppercase() +
                            " · ${tr(lang, "compareFingerprint")}",
                            fontFamily = Hanken, fontSize = 12.sp, color = C.OnWarningContainer)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PillButton(tr(lang, "approve"), C.Primary,
                                modifier = Modifier.weight(1f)) { approveTarget = req }
                            PillButton(tr(lang, "reject"), C.SurfaceContainer, fg = C.Text,
                                modifier = Modifier.weight(1f)) { P2p.rejectJoin(req) }
                        }
                    }
                }
            }
            // members
            Text(tr(lang, "members"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp, color = C.Text)
            st.members.forEach { m ->
                val isMe = m.deviceId == P2p.myId()
                A3Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(
                            if (isMe || P2p.peerOnline(m.deviceId)) C.Success else C.Muted,
                            RoundedCornerShape(999.dp)))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.nama + if (isMe) " (${tr(lang, "you")})" else "",
                                fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp, color = C.Text, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text("${roleLabel(lang, m.peran)} · ${m.kode} · " +
                                if (isMe || P2p.peerOnline(m.deviceId)) tr(lang, "online")
                                else tr(lang, "offline") +
                                (st.lastSeen[m.deviceId]?.let {
                                    " · ${tr(lang, "lastSync")} ${fmtTime(it)}" } ?: ""),
                                fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                        }
                        if (!isMe && P2p.isOwnerOrAdmin()) {
                            IconButton(onClick = { Sfx.tap(); revokeTarget = m }) {
                                Icon(Icons.Filled.PersonRemove, tr(lang, "revokeDevice"),
                                    tint = C.Error, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
            if (P2p.isOwnerOrAdmin()) {
                PillButton(tr(lang, "addDevice"), C.Primary, icon = Icons.Filled.QrCode2,
                    modifier = Modifier.fillMaxWidth()) {
                    inviteText = P2p.makeInvite(h.data.settings.storeName)
                    showInvite = true
                }
            }
            // TURN settings
            Text(tr(lang, "customTurn"), fontFamily = Outfit, fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp, color = C.Text)
            A3Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr(lang, "publicTurn"), fontFamily = Hanken,
                            fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text)
                        Text(tr(lang, "publicTurnSub"), fontFamily = Hanken,
                            fontSize = 12.sp, color = C.Muted)
                    }
                    Switch(checked = st.publicTurn, onCheckedChange = { on ->
                        st.publicTurn = on; P2p.saveState()
                    }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                        checkedTrackColor = C.Primary,
                        uncheckedTrackColor = C.SurfaceContainer))
                }
                Spacer(Modifier.height(8.dp))
                Text(if (st.publicTurn) tr(lang, "turnActive") else tr(lang, "turnOff"),
                    fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            }
            Text(tr(lang, "customTurnSub"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
            Field(tr(lang, "turnUrl"), turnUrl, { turnUrl = it }, hint = "turn:host:3478")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(tr(lang, "turnUser"), turnUser, { turnUser = it },
                    modifier = Modifier.weight(1f))
                Field(tr(lang, "turnPass"), turnPass, { turnPass = it },
                    modifier = Modifier.weight(1f))
            }
            SaveButton(lang, 0) {
                st.turnUrl = turnUrl.trim(); st.turnUser = turnUser.trim()
                st.turnPass = turnPass; P2p.saveState(); P2p.syncNow()
            }
            Text("${tr(lang, "myDevice")}: ${st.myName} · " +
                "${tr(lang, "fingerprint")}: ${DeviceKeys.fingerprint()}",
                fontFamily = Mono, fontSize = 12.sp, color = C.Muted)
            SettingsRow(Icons.Filled.Logout, C.SurfaceContainer, C.Error,
                tr(lang, "leaveGroup"), "") { confirmLeave = true }
        }
    }

    if (showInvite && inviteText.isNotEmpty()) {
        val bmp = remember(inviteText) { qrBitmap(inviteText) }
        AlertDialog(onDismissRequest = { showInvite = false }, containerColor = C.Card,
            shape = RoundedCornerShape(16.dp),
            title = { Text(tr(lang, "addDevice"), fontFamily = Outfit,
                fontWeight = FontWeight.Bold, color = C.Text) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr(lang, "scanOwnerQr"), fontFamily = Hanken, fontSize = 13.sp,
                        color = C.Muted)
                    if (bmp != null) Image(bmp.asImageBitmap(), "QR",
                        Modifier.size(240.dp).background(Color.White, RoundedCornerShape(12.dp))
                            .padding(8.dp))
                    Text("${tr(lang, "confirmCode")}: ${st.inviteCode}",
                        fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        color = C.Text)
                    Text(tr(lang, "inviteExpires"), fontFamily = Hanken, fontSize = 12.sp,
                        color = C.Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("A3 Cell invite", inviteText))
                    Toast.makeText(ctx, tr(lang, "copyInvite"), Toast.LENGTH_SHORT).show()
                }) { Text(tr(lang, "copyInvite"), fontFamily = Hanken,
                    fontWeight = FontWeight.Bold, color = C.Primary) }
            },
            dismissButton = {
                TextButton(onClick = { showInvite = false }) {
                    Text(tr(lang, "close"), fontFamily = Hanken, color = C.Muted) }
            })
    }
    approveTarget?.let { req ->
        var roleIdx by remember(req.deviceId) { mutableStateOf(0) }
        var code by remember(req.deviceId) {
            mutableStateOf(req.nama.filter { it.isLetter() }.take(2).uppercase()
                .padEnd(2, 'X')) }
        val roles = listOf("kasir", "teknisi", "admin")
        AlertDialog(onDismissRequest = { approveTarget = null }, containerColor = C.Card,
            shape = RoundedCornerShape(16.dp),
            title = { Text(tr(lang, "approveDevice"), fontFamily = Outfit,
                fontWeight = FontWeight.Bold, color = C.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${req.nama} · ${tr(lang, "confirmCode")}: " +
                        hex(sha256(unb64(req.pubkey))).take(4).uppercase(),
                        fontFamily = Hanken, fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp, color = C.Text)
                    Text(tr(lang, "role"), fontFamily = Hanken, fontSize = 12.sp, color = C.Muted)
                    Segmented(roles.map { roleLabel(lang, it) }, roleIdx) { roleIdx = it }
                    Field(tr(lang, "deviceCode"), code,
                        { code = it.uppercase().filter { c -> c.isLetter() }.take(2) })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (code.length == 2) {
                        P2p.approveJoin(req, roles[roleIdx], code)
                        approveTarget = null; showInvite = false
                    }
                }) { Text(tr(lang, "approve"), fontFamily = Hanken,
                    fontWeight = FontWeight.Bold, color = C.Primary) }
            },
            dismissButton = {
                TextButton(onClick = { approveTarget = null }) {
                    Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted) }
            })
    }
    revokeTarget?.let { m ->
        AlertDialog(onDismissRequest = { revokeTarget = null }, containerColor = C.Card,
            shape = RoundedCornerShape(16.dp),
            title = { Text(tr(lang, "revokeDevice"), fontFamily = Outfit,
                fontWeight = FontWeight.Bold, color = C.Text) },
            text = { Text("${m.nama} — ${tr(lang, "revokeConfirm")}",
                fontFamily = Hanken, color = C.Muted) },
            confirmButton = {
                TextButton(onClick = { P2p.revokeMember(m); revokeTarget = null }) {
                    Text(tr(lang, "revokeDevice"), fontFamily = Hanken,
                        fontWeight = FontWeight.Bold, color = C.Error) }
            },
            dismissButton = {
                TextButton(onClick = { revokeTarget = null }) {
                    Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted) }
            })
    }
    if (confirmLeave) {
        AlertDialog(onDismissRequest = { confirmLeave = false }, containerColor = C.Card,
            shape = RoundedCornerShape(16.dp),
            title = { Text(tr(lang, "leaveGroup"), fontFamily = Outfit,
                fontWeight = FontWeight.Bold, color = C.Text) },
            text = { Text(tr(lang, "leaveConfirm"), fontFamily = Hanken, color = C.Muted) },
            confirmButton = {
                TextButton(onClick = { P2p.leaveGroup(); confirmLeave = false }) {
                    Text(tr(lang, "leaveGroup"), fontFamily = Hanken,
                        fontWeight = FontWeight.Bold, color = C.Error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text(tr(lang, "cancel"), fontFamily = Hanken, color = C.Muted) }
            })
    }
}

// Deep-link invite handed from MainActivity (a3cell://join?d=...)
object PendingJoin {
    var invite = ""
    var openService = ""
}
