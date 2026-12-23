package com.a3cell.kasir

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service as AndroidService
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import livekit.org.webrtc.DataChannel
import livekit.org.webrtc.IceCandidate
import livekit.org.webrtc.MediaConstraints
import livekit.org.webrtc.MediaStream
import livekit.org.webrtc.PeerConnection
import livekit.org.webrtc.PeerConnectionFactory
import livekit.org.webrtc.RtpReceiver
import livekit.org.webrtc.SdpObserver
import livekit.org.webrtc.SessionDescription
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

private const val TAG = "A3P2P"
val RELAYS = listOf(
    "wss://relay.damus.io", "wss://nos.lol",
    "wss://relay.nostr.band", "wss://relay.snort.social"
)

data class Member(
    var deviceId: String, var pubkey: String, var ecdhPub: String,
    var nama: String, var peran: String, var kode: String
) {
    fun toJson() = JSONObject().apply {
        put("deviceId", deviceId); put("pubkey", pubkey); put("ecdhPub", ecdhPub)
        put("nama", nama); put("peran", peran); put("kode", kode)
    }
    companion object {
        fun fromJson(o: JSONObject) = Member(
            o.optString("deviceId"), o.optString("pubkey"), o.optString("ecdhPub"),
            o.optString("nama"), o.optString("peran", "kasir"), o.optString("kode"))
    }
}

data class JoinRequest(
    val deviceId: String, val pubkey: String, val ecdhPub: String,
    val nama: String, val ts: Long
)

// Persistent P2P state, encrypted at rest with a Keystore master key.
// Contains shop secret + ECDH private key: never logged, never in repo.
class P2pState {
    var myName = ""; var myRole = ""; var myCode = ""
    var groupId = ""; var shopSecretB64 = ""
    var membersVersion = 0
    var members: MutableList<Member> = mutableListOf()
    var ecdhPrivB64 = ""; var ecdhPubB64 = ""; var nostrPrivHex = ""
    var seq = 0L; var lamport = 0L
    var events: MutableList<JSONObject> = mutableListOf()
    var lastSyncAt = 0L
    var lastSeen: MutableMap<String, Long> = mutableMapOf()
    var ackedBy: MutableMap<String, JSONObject> = mutableMapOf()
    var alwaysConnected = true
    var publicTurn = true
    var turnUrl = ""; var turnUser = ""; var turnPass = ""
    var inviteToken = ""; var inviteCode = ""; var inviteExp = 0L
    var pendingJoinInvite = "" // invite text while waiting for owner approval
    val inGroup get() = groupId.isNotEmpty() && shopSecretB64.isNotEmpty()
    fun me(): Member? = members.firstOrNull { it.deviceId == DeviceKeys.deviceId() }
    fun shopSecret(): ByteArray = unb64(shopSecretB64)

    fun toJson() = JSONObject().apply {
        put("myName", myName); put("myRole", myRole); put("myCode", myCode)
        put("groupId", groupId); put("shopSecretB64", shopSecretB64)
        put("membersVersion", membersVersion)
        put("members", JSONArray().apply { members.forEach { put(it.toJson()) } })
        put("ecdhPrivB64", ecdhPrivB64); put("ecdhPubB64", ecdhPubB64)
        put("nostrPrivHex", nostrPrivHex); put("seq", seq); put("lamport", lamport)
        put("events", JSONArray().apply { events.forEach { put(it) } })
        put("lastSyncAt", lastSyncAt)
        put("lastSeen", JSONObject().apply { lastSeen.forEach { (k, v) -> put(k, v) } })
        put("ackedBy", JSONObject().apply { ackedBy.forEach { (k, v) -> put(k, v) } })
        put("alwaysConnected", alwaysConnected); put("publicTurn", publicTurn)
        put("turnUrl", turnUrl); put("turnUser", turnUser); put("turnPass", turnPass)
        put("inviteToken", inviteToken); put("inviteCode", inviteCode); put("inviteExp", inviteExp)
        put("pendingJoinInvite", pendingJoinInvite)
    }
    companion object {
        fun fromJson(o: JSONObject): P2pState {
            val s = P2pState()
            s.myName = o.optString("myName"); s.myRole = o.optString("myRole")
            s.myCode = o.optString("myCode"); s.groupId = o.optString("groupId")
            s.shopSecretB64 = o.optString("shopSecretB64")
            s.membersVersion = o.optInt("membersVersion")
            o.optJSONArray("members")?.let { a ->
                for (i in 0 until a.length()) s.members.add(Member.fromJson(a.getJSONObject(i))) }
            s.ecdhPrivB64 = o.optString("ecdhPrivB64"); s.ecdhPubB64 = o.optString("ecdhPubB64")
            s.nostrPrivHex = o.optString("nostrPrivHex")
            s.seq = o.optLong("seq"); s.lamport = o.optLong("lamport")
            o.optJSONArray("events")?.let { a ->
                for (i in 0 until a.length()) s.events.add(a.getJSONObject(i)) }
            s.lastSyncAt = o.optLong("lastSyncAt")
            o.optJSONObject("lastSeen")?.let { ls ->
                ls.keys().forEach { s.lastSeen[it] = ls.optLong(it) } }
            o.optJSONObject("ackedBy")?.let { ab ->
                ab.keys().forEach { ab.optJSONObject(it)?.let { v -> s.ackedBy[it] = v } } }
            s.alwaysConnected = o.optBoolean("alwaysConnected", true)
            s.publicTurn = o.optBoolean("publicTurn", true)
            s.turnUrl = o.optString("turnUrl"); s.turnUser = o.optString("turnUser")
            s.turnPass = o.optString("turnPass")
            s.inviteToken = o.optString("inviteToken"); s.inviteCode = o.optString("inviteCode")
            s.inviteExp = o.optLong("inviteExp")
            s.pendingJoinInvite = o.optString("pendingJoinInvite")
            return s
        }
    }
}

object P2p {
    lateinit var ctx: Context
    var state = P2pState()
    var uiTick by mutableStateOf(0)
    var onDataChanged: (() -> Unit)? = null
    var joinRequests: MutableList<JoinRequest> = mutableListOf()
    var joinWaiting = false
    var joinError = ""
    var directFailed = false
    private var joinTarget: JSONObject? = null // invite being joined
    private val lock = Any()
    private val exec = Executors.newSingleThreadExecutor()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val http = OkHttpClient.Builder()
        .pingInterval(30, TimeUnit.SECONDS).build()
    private val sockets = mutableMapOf<String, WebSocket>()
    var relaysConnected = 0
    private var factory: PeerConnectionFactory? = null
    private val peers = mutableMapOf<String, Peer>()
    private var started = false

    private class Peer(val deviceId: String, var sid: String) {
        var pc: PeerConnection? = null
        var dc: DataChannel? = null
        var remoteSet = false
        var verified = false
        var challenge = ""
        val pendingIce = mutableListOf<IceCandidate>()
        var lastAttempt = 0L
        var open = false
    }

    // ---------- lifecycle / persistence ----------
    fun init(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext
        Log.i(TAG, "schnorr selftest=" + schnorrSelfTest())
        loadState()
        ensureIdentity()
        createChannels()
        if (state.inGroup) start()
        else if (state.pendingJoinInvite.isNotEmpty() && state.myName.isNotBlank()) {
            // Resume a join that was waiting for owner approval before the
            // process died; the owner re-sends the accept on our request.
            joinGroup(state.pendingJoinInvite, state.myName)
        }
    }
    private fun stateFile() = File(ctx.filesDir, "p2p-state.enc")
    private fun loadState() {
        try {
            val f = stateFile()
            if (f.exists()) state = P2pState.fromJson(
                JSONObject(DeviceKeys.decryptState(f.readText())))
        } catch (e: Exception) {
            Log.w(TAG, "state load failed: ${e.message}")
            state = P2pState()
        }
    }
    fun saveState() {
        try { stateFile().writeText(DeviceKeys.encryptState(state.toJson().toString())) }
        catch (e: Exception) { Log.w(TAG, "state save failed: ${e.message}") }
        uiTick++
    }
    private fun ensureIdentity() {
        var changed = false
        if (state.ecdhPrivB64.isEmpty()) {
            val (priv, pub) = DeviceKeys.newEcdhKeyPair()
            state.ecdhPrivB64 = priv; state.ecdhPubB64 = pub; changed = true
        }
        if (state.nostrPrivHex.isEmpty()) {
            state.nostrPrivHex = Secp256k1.newPrivateKey(); changed = true
        }
        DeviceKeys.deviceId()
        if (changed) saveState()
    }
    fun myId() = DeviceKeys.deviceId()
    fun isOwnerOrAdmin() = state.myRole == "owner" || state.myRole == "admin"
    fun serviceCode(d: AppData): String =
        if (state.inGroup && state.myCode.isNotEmpty())
            codePrefixDev("SRV", state.myCode, d.nextSrv)
        else codePrefix("SRV", d.nextSrv)

    fun start() {
        if (!state.inGroup) return
        connectRelays()
        if (!started) {
            started = true
            scheduler.scheduleWithFixedDelay({
                try {
                    if (joinWaiting) { if (sockets.isEmpty()) connectRelays(); sendJoinRequest() }
                    else tick()
                } catch (e: Exception) { Log.w(TAG, "tick: ${e.message}") }
            }, 5, 30, TimeUnit.SECONDS)
        }
        if (state.alwaysConnected) startService()
    }
    private fun tick() {
        if (!state.inGroup) return
        if (sockets.isEmpty()) connectRelays()
        publishPresence()
        val now = System.currentTimeMillis()
        state.members.filter { it.deviceId != myId() }.forEach { m ->
            val seen = state.lastSeen[m.deviceId] ?: 0
            if (now - seen < 150_000) maybeConnect(m.deviceId)
        }
        peers.values.filter { it.open }.forEach { sendDc(it, JSONObject()
            .put("v", 1).put("kind", "ping").put("ts", now)) }
        uiTick++
    }
    fun syncNow() {
        exec.execute {
            if (!state.inGroup) return@execute
            if (sockets.isEmpty()) connectRelays()
            publishPresence()
            // Presence nudges the smaller-id side to initiate; forcing both
            // sides to offer at once causes glare and neither connects.
            state.members.filter { it.deviceId != myId() }.forEach { maybeConnect(it.deviceId) }
            peers.values.filter { it.open && it.verified }.forEach { sendHeads(it) }
            uiTick++
        }
    }

    // ---------- group management ----------
    fun createGroup(name: String, code: String) {
        synchronized(lock) {
            state.myName = name; state.myRole = "owner"; state.myCode = code.uppercase()
            state.groupId = hex(randomBytes(16))
            state.shopSecretB64 = b64(randomBytes(32))
            state.membersVersion = 1
            state.members = mutableListOf(Member(myId(), b64(DeviceKeys.signPublicKey().encoded),
                state.ecdhPubB64, name, "owner", state.myCode))
            saveState()
        }
        start(); publishPresence()
        Log.i(TAG, "group created")
    }
    fun makeInvite(storeName: String): String {
        synchronized(lock) {
            state.inviteToken = b64url(randomBytes(18))
            state.inviteCode = "%06d".format((0..999999).random())
            state.inviteExp = System.currentTimeMillis() + 10 * 60 * 1000
            saveState()
            val inv = JSONObject().apply {
                put("v", 1); put("groupId", state.groupId); put("token", state.inviteToken)
                put("code", state.inviteCode); put("ownerId", myId())
                put("ownerPub", b64(DeviceKeys.signPublicKey().encoded))
                put("ownerEcdhPub", state.ecdhPubB64); put("storeName", storeName)
                put("exp", state.inviteExp)
            }
            return "a3cell-join:" + b64url(inv.toString().toByteArray(Charsets.UTF_8))
        }
    }
    fun parseInvite(text: String): JSONObject? = try {
        val raw = text.trim()
        val payload = when {
            raw.startsWith("a3cell-join:") -> raw.removePrefix("a3cell-join:")
            raw.contains("d=") -> raw.substringAfter("d=").substringBefore("&")
            else -> raw
        }
        JSONObject(String(unb64url(payload), Charsets.UTF_8))
    } catch (e: Exception) { null }

    fun joinGroup(inviteText: String, myName: String): Boolean {
        val inv = parseInvite(inviteText) ?: run { joinError = "invalid"; uiTick++; return false }
        if (inv.optLong("exp") < System.currentTimeMillis()) {
            joinError = "expired"; uiTick++; return false
        }
        synchronized(lock) {
            state.myName = myName; joinTarget = inv; joinWaiting = true; joinError = ""
            state.pendingJoinInvite = inviteText
            saveState()
        }
        connectRelays() // subscribe uses joinTarget groupId pre-join
        exec.execute {
            // give sockets a moment, then send (also resent on each tick while waiting)
            Thread.sleep(1200); sendJoinRequest()
        }
        if (!started) {
            started = true
            scheduler.scheduleWithFixedDelay({
                try {
                    if (joinWaiting) { if (sockets.isEmpty()) connectRelays(); sendJoinRequest() }
                    else tick()
                } catch (e: Exception) { Log.w(TAG, "join tick: ${e.message}") }
            }, 20, 30, TimeUnit.SECONDS)
        }
        uiTick++
        return true
    }
    private fun sendJoinRequest() {
        val inv = joinTarget ?: return
        val inner = JSONObject().apply {
            put("token", inv.optString("token")); put("code", inv.optString("code"))
            put("nama", state.myName); put("ts", System.currentTimeMillis())
        }
        val env = JSONObject().apply {
            put("v", 1); put("kind", "join-request"); put("from", myId())
            put("pubkey", b64(DeviceKeys.signPublicKey().encoded))
            put("ecdhPub", state.ecdhPubB64); put("nama", state.myName)
            put("enc", DeviceKeys.wrapFor(state.ecdhPrivB64,
                inv.optString("ownerEcdhPub"), inner.toString(), "join"))
        }
        publishRaw(topicGroup(inv.optString("groupId")), "J." +
            b64url(env.toString().toByteArray(Charsets.UTF_8)))
        Log.i(TAG, "join-request sent")
    }
    fun approveJoin(req: JoinRequest, role: String, code: String) {
        synchronized(lock) {
            if (state.members.any { it.deviceId == req.deviceId }) return
            val member = Member(req.deviceId, req.pubkey, req.ecdhPub,
                req.nama, role, code.uppercase())
            state.members.add(member)
            state.membersVersion++
            state.inviteToken = ""; state.inviteExp = 0 // single use
            joinRequests.removeAll { it.deviceId == req.deviceId }
            saveState()
            sendJoinAccept(member)
            broadcastMembers()
            Log.i(TAG, "join approved ${req.nama}")
        }
        uiTick++
    }

    // Send (or re-send) the join-accept envelope. Re-send matters: relays are
    // ephemeral, so a joiner whose app was backgrounded can miss the first
    // accept; its repeated join-request then triggers a fresh accept.
    private fun sendJoinAccept(member: Member) {
        val snapshot = JSONArray()
        val d = Store(ctx).load()
        d.services.filter { !it.seed }.takeLast(100).forEach { snapshot.put(serviceToJson(it)) }
        val payload = JSONObject().apply {
            put("shopSecretB64", state.shopSecretB64)
            put("membersVersion", state.membersVersion)
            put("members", JSONArray().apply { state.members.forEach { put(it.toJson()) } })
            put("snapshotServices", snapshot)
            put("turnUrl", state.turnUrl); put("turnUser", state.turnUser)
            put("turnPass", state.turnPass); put("publicTurn", state.publicTurn)
        }
        val env = JSONObject().apply {
            put("v", 1); put("kind", "join-accept"); put("to", member.deviceId)
            put("from", myId()); put("ecdhPub", state.ecdhPubB64)
            put("enc", DeviceKeys.wrapFor(state.ecdhPrivB64, member.ecdhPub,
                payload.toString(), "join"))
        }
        publishRaw(topicPeer(state.groupId, member.deviceId), "J." +
            b64url(env.toString().toByteArray(Charsets.UTF_8)))
    }
    fun rejectJoin(req: JoinRequest) {
        joinRequests.removeAll { it.deviceId == req.deviceId }
        val env = JSONObject().apply {
            put("v", 1); put("kind", "join-reject"); put("to", req.deviceId)
        }
        publishRaw(topicPeer(state.groupId, req.deviceId), "J." +
            b64url(env.toString().toByteArray(Charsets.UTF_8)))
        uiTick++
    }
    fun revokeMember(member: Member) {
        synchronized(lock) {
            state.members.removeAll { it.deviceId == member.deviceId }
            state.membersVersion++
            val newSecret = b64(randomBytes(32))
            // signed notice to revoked device (verified against owner pubkey)
            val notice = JSONObject().apply {
                put("v", 1); put("kind", "revoked"); put("to", member.deviceId)
                put("from", myId()); put("ts", System.currentTimeMillis())
            }
            notice.put("sig", DeviceKeys.sign(canonicalJson(notice).toByteArray(Charsets.UTF_8)))
            publishRaw(topicPeer(state.groupId, member.deviceId), "J." +
                b64url(notice.toString().toByteArray(Charsets.UTF_8)))
            // rotate secret to remaining members individually (ECDH)
            state.members.filter { it.deviceId != myId() }.forEach { m ->
                val payload = JSONObject().apply {
                    put("shopSecretB64", newSecret)
                    put("membersVersion", state.membersVersion)
                    put("members", JSONArray().apply { state.members.forEach { put(it.toJson()) } })
                }
                val env = JSONObject().apply {
                    put("v", 1); put("kind", "secret-rotate"); put("to", m.deviceId)
                    put("from", myId()); put("ecdhPub", state.ecdhPubB64)
                    put("enc", DeviceKeys.wrapFor(state.ecdhPrivB64, m.ecdhPub,
                        payload.toString(), "rotate"))
                }
                publishRaw(topicPeer(state.groupId, m.deviceId), "J." +
                    b64url(env.toString().toByteArray(Charsets.UTF_8)))
            }
            state.shopSecretB64 = newSecret
            peers.remove(member.deviceId)?.let { closePeer(it) }
            saveState()
            Log.i(TAG, "member revoked ${member.nama}, secret rotated")
        }
        reconnectRelays(); publishPresence(); uiTick++
    }
    fun leaveGroup() {
        synchronized(lock) {
            state.groupId = ""; state.shopSecretB64 = ""; state.members = mutableListOf()
            state.membersVersion = 0; state.myRole = ""; state.myCode = ""
            peers.values.forEach { closePeer(it) }; peers.clear()
            saveState()
        }
        stopService(); uiTick++
    }
    private fun broadcastMembers() {
        val payload = JSONObject().apply {
            put("v", 1); put("kind", "members"); put("from", myId())
            put("membersVersion", state.membersVersion)
            put("members", JSONArray().apply { state.members.forEach { put(it.toJson()) } })
            put("turnUrl", state.turnUrl); put("turnUser", state.turnUser)
            put("turnPass", state.turnPass); put("publicTurn", state.publicTurn)
        }
        publishGroup(payload)
    }
    private fun applyMembers(version: Int, membersArr: JSONArray, turn: JSONObject?) {
        synchronized(lock) {
            if (version <= state.membersVersion) return
            val newMembers = mutableListOf<Member>()
            for (i in 0 until membersArr.length())
                newMembers.add(Member.fromJson(membersArr.getJSONObject(i)))
            if (newMembers.none { it.deviceId == myId() }) {
                Log.w(TAG, "members update excludes me -> revoked")
                leaveGroup(); joinError = "revoked"; return
            }
            state.members = newMembers; state.membersVersion = version
            newMembers.firstOrNull { it.deviceId == myId() }?.let {
                state.myRole = it.peran; state.myCode = it.kode; state.myName = it.nama
            }
            if (turn != null && !isOwnerOrAdmin()) {
                state.turnUrl = turn.optString("turnUrl"); state.turnUser = turn.optString("turnUser")
                state.turnPass = turn.optString("turnPass")
                state.publicTurn = turn.optBoolean("publicTurn", true)
            }
            saveState()
        }
        uiTick++
    }

    // ---------- topics / signaling ----------
    private fun topicGroup(groupId: String) =
        hex(sha256("a3cell/v1/$groupId".toByteArray(Charsets.UTF_8)))
    private fun topicPeer(groupId: String, deviceId: String) =
        hex(sha256("a3cell/v1/$groupId/$deviceId".toByteArray(Charsets.UTF_8)))
    private fun activeGroupId(): String =
        if (state.inGroup) state.groupId else joinTarget?.optString("groupId") ?: ""
    private fun kSig() = hkdf(state.shopSecret(), "a3cell/signaling/v1")

    private fun connectRelays() {
        val gid = activeGroupId(); if (gid.isEmpty()) return
        RELAYS.forEach { url ->
            if (sockets.containsKey(url)) return@forEach
            val req = Request.Builder().url(url).build()
            val ws = http.newWebSocket(req, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    relaysConnected = sockets.size
                    val topics = JSONArray().put(topicGroup(gid)).put(topicPeer(gid, myId()))
                    val filter = JSONObject().apply {
                        put("kinds", JSONArray().put(20001)); put("#t", topics)
                        put("since", System.currentTimeMillis() / 1000 - 120)
                    }
                    webSocket.send(JSONArray().put("REQ").put("a3cell").put(filter).toString())
                    Log.i(TAG, "relay open $url")
                    uiTick++
                    if (state.inGroup) publishPresence()
                    if (joinWaiting) sendJoinRequest()
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    try { onRelayMessage(text) }
                    catch (e: Exception) { Log.w(TAG, "relay msg: ${e.message}") }
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    sockets.remove(url); relaysConnected = sockets.size
                    Log.w(TAG, "relay fail $url: ${t.message}"); uiTick++
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    sockets.remove(url); relaysConnected = sockets.size; uiTick++
                }
            })
            sockets[url] = ws
        }
        relaysConnected = sockets.size
    }
    private fun reconnectRelays() {
        sockets.values.forEach { try { it.close(1000, "reconnect") } catch (e: Exception) {} }
        sockets.clear(); relaysConnected = 0
        connectRelays()
    }
    private fun publishRaw(topic: String, content: String) {
        if (sockets.isEmpty()) connectRelays()
        val event = nostrEvent(state.nostrPrivHex, topic, content)
        val msg = JSONArray().put("EVENT").put(JSONObject(event)).toString()
        sockets.values.forEach { try { it.send(msg) } catch (e: Exception) {} }
    }
    private fun publishGroup(payload: JSONObject) {
        if (!state.inGroup) return
        val topic = topicGroup(state.groupId)
        publishRaw(topic, aesGcmEncrypt(kSig(),
            payload.toString().toByteArray(Charsets.UTF_8), topic))
    }
    private fun publishToPeer(deviceId: String, payload: JSONObject) {
        if (!state.inGroup) return
        val topic = topicPeer(state.groupId, deviceId)
        publishRaw(topic, aesGcmEncrypt(kSig(),
            payload.toString().toByteArray(Charsets.UTF_8), topic))
    }
    private fun publishPresence() {
        if (!state.inGroup) return
        publishGroup(JSONObject().apply {
            put("v", 1); put("kind", "presence"); put("from", myId())
            put("ts", System.currentTimeMillis()); put("heads", headsJson())
            put("membersVersion", state.membersVersion)
        })
    }
    private fun onRelayMessage(text: String) {
        val arr = JSONArray(text)
        if (arr.optString(0) != "EVENT") return
        val event = arr.optJSONObject(2) ?: return
        val content = event.optString("content")
        val tags = event.optJSONArray("tags") ?: JSONArray()
        var topic = ""
        for (i in 0 until tags.length()) {
            val t = tags.optJSONArray(i) ?: continue
            if (t.optString(0) == "t") topic = t.optString(1)
        }
        if (content.startsWith("J.")) {
            val env = JSONObject(String(unb64url(content.removePrefix("J.")), Charsets.UTF_8))
            onJoinEnvelope(env); return
        }
        if (!state.inGroup) return
        val plain = try {
            String(aesGcmDecrypt(kSig(), content, topic), Charsets.UTF_8)
        } catch (e: Exception) { return } // not for us / old secret
        val payload = JSONObject(plain)
        val from = payload.optString("from")
        if (from == myId() || from.isEmpty()) return
        if (state.members.none { it.deviceId == from }) return
        when (payload.optString("kind")) {
            "presence" -> {
                state.lastSeen[from] = System.currentTimeMillis()
                saveState()
                if (payload.optInt("membersVersion") > state.membersVersion) {
                    // ask via connection; members doc exchanged in hello
                }
                maybeConnect(from)
            }
            "offer" -> if (payload.optString("to") == myId()) onOffer(from, payload)
            "answer" -> if (payload.optString("to") == myId()) onAnswer(from, payload)
            "ice" -> if (payload.optString("to") == myId()) onIce(from, payload)
            "members" -> applyMembers(payload.optInt("membersVersion"),
                payload.optJSONArray("members") ?: JSONArray(), payload)
        }
    }
    private fun onJoinEnvelope(env: JSONObject) {
        when (env.optString("kind")) {
            "join-request" -> {
                if (!state.inGroup || !isOwnerOrAdmin()) return
                val from = env.optString("from")
                if (from == myId()) return
                val inner = try {
                    JSONObject(DeviceKeys.unwrapFrom(state.ecdhPrivB64,
                        env.optString("ecdhPub"), env.optString("enc"), "join"))
                } catch (e: Exception) { Log.w(TAG, "join unwrap fail"); return }
                // Already approved but still asking: the accept was missed
                // (ephemeral relay / backgrounded app). Re-send it.
                state.members.firstOrNull { it.deviceId == from }?.let { existing ->
                    Log.i(TAG, "re-sending join-accept to ${existing.nama}")
                    sendJoinAccept(existing); return
                }
                val ok = state.inviteToken.isNotEmpty() &&
                    inner.optString("token") == state.inviteToken &&
                    inner.optString("code") == state.inviteCode &&
                    System.currentTimeMillis() < state.inviteExp
                if (!ok) { Log.w(TAG, "join-request invalid token"); return }
                synchronized(lock) {
                    if (joinRequests.none { it.deviceId == from })
                        joinRequests.add(JoinRequest(from, env.optString("pubkey"),
                            env.optString("ecdhPub"), inner.optString("nama", env.optString("nama")),
                            System.currentTimeMillis()))
                }
                Log.i(TAG, "join-request from ${inner.optString("nama")}")
                uiTick++
            }
            "join-accept" -> {
                if (env.optString("to") != myId() || !joinWaiting) return
                val payload = try {
                    JSONObject(DeviceKeys.unwrapFrom(state.ecdhPrivB64,
                        env.optString("ecdhPub"), env.optString("enc"), "join"))
                } catch (e: Exception) { Log.w(TAG, "accept unwrap fail"); return }
                synchronized(lock) {
                    val inv = joinTarget
                    state.groupId = inv?.optString("groupId") ?: ""
                    state.shopSecretB64 = payload.optString("shopSecretB64")
                    state.membersVersion = payload.optInt("membersVersion")
                    state.members = mutableListOf()
                    payload.optJSONArray("members")?.let { a ->
                        for (i in 0 until a.length())
                            state.members.add(Member.fromJson(a.getJSONObject(i))) }
                    state.me()?.let {
                        state.myRole = it.peran; state.myCode = it.kode; state.myName = it.nama }
                    state.turnUrl = payload.optString("turnUrl")
                    state.turnUser = payload.optString("turnUser")
                    state.turnPass = payload.optString("turnPass")
                    state.publicTurn = payload.optBoolean("publicTurn", true)
                    joinWaiting = false; joinTarget = null; joinError = ""; state.pendingJoinInvite = ""
                    saveState()
                }
                // merge snapshot services
                payload.optJSONArray("snapshotServices")?.let { arr ->
                    val d = Store(ctx).load(); var changed = false
                    for (i in 0 until arr.length()) {
                        val svc = serviceFromJson(arr.getJSONObject(i))
                        if (d.services.none { it.code == svc.code }) {
                            d.services.add(svc); changed = true
                        }
                    }
                    if (changed) { Store(ctx).save(d); onDataChanged?.invoke() }
                }
                Log.i(TAG, "joined group as ${state.myRole}/${state.myCode}")
                reconnectRelays(); start(); publishPresence(); syncNow()
                uiTick++
            }
            "join-reject" -> if (env.optString("to") == myId()) {
                joinWaiting = false; joinError = "rejected"; state.pendingJoinInvite = ""; saveState(); uiTick++
            }
            "secret-rotate" -> {
                if (env.optString("to") != myId() || !state.inGroup) return
                val payload = try {
                    JSONObject(DeviceKeys.unwrapFrom(state.ecdhPrivB64,
                        env.optString("ecdhPub"), env.optString("enc"), "rotate"))
                } catch (e: Exception) { return }
                synchronized(lock) {
                    state.shopSecretB64 = payload.optString("shopSecretB64")
                    saveState()
                }
                applyMembers(payload.optInt("membersVersion"),
                    payload.optJSONArray("members") ?: JSONArray(), null)
                reconnectRelays(); publishPresence()
                Log.i(TAG, "secret rotated")
            }
            "revoked" -> {
                if (env.optString("to") != myId() || !state.inGroup) return
                val owner = state.members.firstOrNull {
                    it.deviceId == env.optString("from") && (it.peran == "owner" || it.peran == "admin") }
                    ?: return
                val copy = JSONObject(env.toString()); val sig = copy.optString("sig")
                copy.remove("sig")
                if (DeviceKeys.verify(owner.pubkey,
                        canonicalJson(copy).toByteArray(Charsets.UTF_8), sig)) {
                    leaveGroup(); joinError = "revoked"; uiTick++
                    Log.w(TAG, "revoked by owner")
                }
            }
        }
    }

    // ---------- WebRTC ----------
    private fun ensureFactory(): PeerConnectionFactory {
        factory?.let { return it }
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(ctx)
                .createInitializationOptions())
        val f = PeerConnectionFactory.builder().createPeerConnectionFactory()
        factory = f; return f
    }
    private fun iceServers(): List<PeerConnection.IceServer> {
        val list = mutableListOf<PeerConnection.IceServer>()
        list.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        list.add(PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer())
        if (state.publicTurn) {
            // Public demo TURN (Open Relay static credentials published by the
            // provider). Best-effort only, labelled in UI; relay sees DTLS only.
            listOf("turn:openrelay.metered.ca:80", "turn:openrelay.metered.ca:443",
                "turn:openrelay.metered.ca:443?transport=tcp").forEach { url ->
                list.add(PeerConnection.IceServer.builder(url)
                    .setUsername("openrelayproject").setPassword("openrelayproject")
                    .createIceServer())
            }
        }
        if (state.turnUrl.isNotBlank()) {
            list.add(PeerConnection.IceServer.builder(state.turnUrl)
                .setUsername(state.turnUser).setPassword(state.turnPass).createIceServer())
        }
        return list
    }
    private fun newPeer(deviceId: String, sid: String): Peer {
        val peer = Peer(deviceId, sid)
        val config = PeerConnection.RTCConfiguration(iceServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy =
                PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val pc = ensureFactory().createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(s: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) {
                Log.i(TAG, "ice $deviceId $s")
                if (s == PeerConnection.IceConnectionState.DISCONNECTED ||
                    s == PeerConnection.IceConnectionState.CLOSED) {
                    peer.open = false; peer.verified = false; uiTick++
                }
                if (s == PeerConnection.IceConnectionState.FAILED) {
                    directFailed = true; uiTick++
                    exec.execute { closePeer(peer); peers.remove(deviceId) }
                }
                if (s == PeerConnection.IceConnectionState.CONNECTED ||
                    s == PeerConnection.IceConnectionState.COMPLETED) {
                    directFailed = false
                }
            }
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(c: IceCandidate?) {
                c ?: return
                Log.i(TAG, "ice candidate ${c.sdp.take(60)}")
                publishToPeer(deviceId, JSONObject().apply {
                    put("v", 1); put("kind", "ice"); put("from", myId()); put("to", deviceId)
                    put("sid", peer.sid); put("candidate", c.sdp)
                    put("sdpMid", c.sdpMid); put("sdpMLineIndex", c.sdpMLineIndex)
                })
            }
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) {}
            override fun onAddStream(s: MediaStream?) {}
            override fun onRemoveStream(s: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {
                dc ?: return
                peer.dc = dc; registerDc(peer, dc)
            }
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?,
                streams: Array<out livekit.org.webrtc.MediaStream>?) {}
        })!!
        peer.pc = pc
        peers[deviceId] = peer
        return peer
    }
    private fun closePeer(peer: Peer) {
        try { peer.dc?.close() } catch (e: Exception) {}
        try { peer.pc?.close() } catch (e: Exception) {}
        peer.open = false; peer.verified = false
    }
    fun peerOnline(deviceId: String): Boolean {
        if (peers[deviceId]?.open == true) return true
        val seen = state.lastSeen[deviceId] ?: 0
        return System.currentTimeMillis() - seen < 150_000
    }
    fun anyPeerConnected() = peers.values.any { it.open }
    fun waitingCount(): Long {
        val maxAck = state.ackedBy.values.maxOfOrNull { it.optLong(myId()) } ?: 0
        return (state.seq - maxAck).coerceAtLeast(0)
    }
    private fun maybeConnect(deviceId: String, force: Boolean = false) {
        if (!state.inGroup || deviceId == myId()) return
        if (myId() > deviceId) return // smaller id initiates (anti-glare)
        val existing = peers[deviceId]
        if (existing?.open == true) return
        val now = System.currentTimeMillis()
        if (existing != null && now - existing.lastAttempt < 20_000 && !force) return
        exec.execute {
            synchronized(lock) {
                val cur = peers[deviceId]
                if (cur?.open == true) return@execute
                if (cur != null && System.currentTimeMillis() - cur.lastAttempt < 20_000 && !force)
                    return@execute
                cur?.let { closePeer(it) }
                val peer = newPeer(deviceId, UUID.randomUUID().toString())
                peer.lastAttempt = System.currentTimeMillis()
                val dc = peer.pc!!.createDataChannel("a3cell-sync", DataChannel.Init())
                peer.dc = dc; registerDc(peer, dc)
                peer.pc!!.createOffer(object : SdpObserver {
                    override fun onCreateSuccess(sdp: SessionDescription?) {
                        sdp ?: return
                        peer.pc?.setLocalDescription(sdpObserver {}, sdp)
                        publishToPeer(deviceId, JSONObject().apply {
                            put("v", 1); put("kind", "offer"); put("from", myId())
                            put("to", deviceId); put("sid", peer.sid); put("sdp", sdp.description)
                        })
                        Log.i(TAG, "offer -> $deviceId")
                    }
                    override fun onSetSuccess() {}
                    override fun onCreateFailure(e: String?) { Log.w(TAG, "offer fail $e") }
                    override fun onSetFailure(e: String?) { Log.w(TAG, "setLocal fail $e") }
                }, MediaConstraints())
            }
        }
    }
    private fun sdpObserver(onOk: () -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(s: SessionDescription?) {}
        override fun onSetSuccess() { onOk() }
        override fun onCreateFailure(e: String?) {}
        override fun onSetFailure(e: String?) { Log.w(TAG, "sdp set fail $e") }
    }
    private fun onOffer(from: String, payload: JSONObject) {
        if (peers[from]?.open == true) return
        exec.execute {
            synchronized(lock) {
                peers[from]?.let { closePeer(it) }
                val peer = newPeer(from, payload.optString("sid"))
                peer.lastAttempt = System.currentTimeMillis()
                val remote = SessionDescription(SessionDescription.Type.OFFER,
                    payload.optString("sdp"))
                peer.pc!!.setRemoteDescription(sdpObserver {
                    peer.remoteSet = true
                    peer.pendingIce.forEach { peer.pc?.addIceCandidate(it) }
                    peer.pendingIce.clear()
                    peer.pc?.createAnswer(object : SdpObserver {
                        override fun onCreateSuccess(sdp: SessionDescription?) {
                            sdp ?: return
                            peer.pc?.setLocalDescription(sdpObserver {}, sdp)
                            publishToPeer(from, JSONObject().apply {
                                put("v", 1); put("kind", "answer"); put("from", myId())
                                put("to", from); put("sid", peer.sid)
                                put("sdp", sdp.description)
                            })
                            Log.i(TAG, "answer -> $from")
                        }
                        override fun onSetSuccess() {}
                        override fun onCreateFailure(e: String?) { Log.w(TAG, "answer fail $e") }
                        override fun onSetFailure(e: String?) {}
                    }, MediaConstraints())
                }, remote)
            }
        }
    }
    private fun onAnswer(from: String, payload: JSONObject) {
        val peer = peers[from] ?: return
        if (payload.optString("sid") != peer.sid) return
        peer.pc?.setRemoteDescription(sdpObserver {
            peer.remoteSet = true
            peer.pendingIce.forEach { peer.pc?.addIceCandidate(it) }
            peer.pendingIce.clear()
        }, SessionDescription(SessionDescription.Type.ANSWER, payload.optString("sdp")))
    }
    private fun onIce(from: String, payload: JSONObject) {
        val peer = peers[from] ?: return
        if (payload.optString("sid") != peer.sid) return
        val cand = IceCandidate(payload.optString("sdpMid"),
            payload.optInt("sdpMLineIndex"), payload.optString("candidate"))
        if (peer.remoteSet) peer.pc?.addIceCandidate(cand) else peer.pendingIce.add(cand)
    }
    private fun registerDc(peer: Peer, dc: DataChannel) {
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(amount: Long) {}
            override fun onStateChange() {
                Log.i(TAG, "dc ${peer.deviceId} ${dc.state()}")
                if (dc.state() == DataChannel.State.OPEN) {
                    peer.open = true; directFailed = false
                    state.lastSeen[peer.deviceId] = System.currentTimeMillis()
                    sendHello(peer); uiTick++; updateServiceNotification()
                } else if (dc.state() == DataChannel.State.CLOSED) {
                    peer.open = false; peer.verified = false; uiTick++
                    updateServiceNotification()
                }
            }
            override fun onMessage(buffer: DataChannel.Buffer?) {
                buffer ?: return
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                try { onDcMessage(peer, JSONObject(String(bytes, Charsets.UTF_8))) }
                catch (e: Exception) { Log.w(TAG, "dc msg: ${e.message}") }
            }
        })
    }
    private fun sendDc(peer: Peer, msg: JSONObject) {
        val dc = peer.dc ?: return
        if (dc.state() != DataChannel.State.OPEN) return
        val bytes = msg.toString().toByteArray(Charsets.UTF_8)
        try { dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false)) }
        catch (e: Exception) { Log.w(TAG, "dc send: ${e.message}") }
    }
    private fun sendHello(peer: Peer) {
        peer.challenge = b64url(randomBytes(32))
        sendDc(peer, JSONObject().apply {
            put("v", 1); put("kind", "hello"); put("deviceId", myId())
            put("nama", state.myName); put("peran", state.myRole); put("kode", state.myCode)
            put("membersVersion", state.membersVersion); put("heads", headsJson())
            put("challenge", peer.challenge); put("appVersion", BuildConfig.VERSION_NAME)
        })
    }
    private fun onDcMessage(peer: Peer, msg: JSONObject) {
        when (msg.optString("kind")) {
            "hello" -> {
                val member = state.members.firstOrNull { it.deviceId == peer.deviceId }
                if (member == null || msg.optString("deviceId") != peer.deviceId) {
                    Log.w(TAG, "hello from non-member, closing")
                    closePeer(peer); peers.remove(peer.deviceId); return
                }
                val sig = DeviceKeys.sign(
                    (msg.optString("challenge") + myId()).toByteArray(Charsets.UTF_8))
                sendDc(peer, JSONObject().apply {
                    put("v", 1); put("kind", "hello-ack"); put("deviceId", myId())
                    put("sig", sig); put("heads", headsJson())
                    put("membersVersion", state.membersVersion)
                })
                if (msg.optInt("membersVersion") < state.membersVersion) {
                    sendDc(peer, JSONObject().apply {
                        put("v", 1); put("kind", "members-doc")
                        put("membersVersion", state.membersVersion)
                        put("members", JSONArray().apply {
                            state.members.forEach { put(it.toJson()) } })
                        put("turnUrl", state.turnUrl); put("turnUser", state.turnUser)
                        put("turnPass", state.turnPass); put("publicTurn", state.publicTurn)
                    })
                }
            }
            "hello-ack" -> {
                val member = state.members.firstOrNull { it.deviceId == peer.deviceId }
                    ?: run { closePeer(peer); return }
                val ok = DeviceKeys.verify(member.pubkey,
                    (peer.challenge + peer.deviceId).toByteArray(Charsets.UTF_8),
                    msg.optString("sig"))
                if (!ok) {
                    Log.w(TAG, "hello-ack bad signature, closing")
                    closePeer(peer); peers.remove(peer.deviceId); return
                }
                peer.verified = true
                Log.i(TAG, "peer verified ${member.nama}")
                sendHeads(peer)
                requestMissing(peer, msg.optJSONObject("heads"))
                uiTick++
            }
            "members-doc" -> applyMembers(msg.optInt("membersVersion"),
                msg.optJSONArray("members") ?: JSONArray(), msg)
            "heads" -> if (peer.verified) requestMissing(peer, msg.optJSONObject("heads"))
            "want" -> if (peer.verified) {
                val ranges = msg.optJSONArray("ranges") ?: JSONArray()
                for (i in 0 until ranges.length()) {
                    val r = ranges.getJSONObject(i)
                    sendEvents(peer, r.optString("deviceId"),
                        r.optLong("from"), r.optLong("to"))
                }
            }
            "events" -> if (peer.verified) {
                val arr = msg.optJSONArray("events") ?: JSONArray()
                var applied = 0
                for (i in 0 until arr.length())
                    if (applyRemoteEvent(arr.getJSONObject(i))) applied++
                state.lastSyncAt = System.currentTimeMillis()
                saveState()
                sendDc(peer, JSONObject().apply {
                    put("v", 1); put("kind", "ack"); put("heads", headsJson()) })
                Log.i(TAG, "events received ${arr.length()} applied $applied")
                uiTick++
            }
            "ack" -> {
                msg.optJSONObject("heads")?.let { state.ackedBy[peer.deviceId] = it }
                state.lastSyncAt = System.currentTimeMillis()
                saveState(); uiTick++
            }
            "ping" -> sendDc(peer, JSONObject().put("v", 1).put("kind", "pong")
                .put("ts", msg.optLong("ts")))
            "pong" -> { state.lastSeen[peer.deviceId] = System.currentTimeMillis() }
        }
    }
    private fun headsJson(): JSONObject {
        val heads = mutableMapOf<String, Long>()
        state.events.forEach { e ->
            val dev = e.optString("deviceId"); val seq = e.optLong("seq")
            if (seq > (heads[dev] ?: 0)) heads[dev] = seq
        }
        if (state.seq > (heads[myId()] ?: 0)) heads[myId()] = state.seq
        return JSONObject().apply { heads.forEach { (k, v) -> put(k, v) } }
    }
    private fun sendHeads(peer: Peer) {
        sendDc(peer, JSONObject().apply {
            put("v", 1); put("kind", "heads"); put("heads", headsJson()) })
    }
    private fun requestMissing(peer: Peer, theirHeads: JSONObject?) {
        theirHeads ?: return
        val mine = headsJson()
        val ranges = JSONArray()
        theirHeads.keys().forEach { dev ->
            val theirs = theirHeads.optLong(dev)
            val my = mine.optLong(dev)
            if (theirs > my) ranges.put(JSONObject().apply {
                put("deviceId", dev); put("from", my + 1); put("to", theirs) })
        }
        if (ranges.length() > 0) {
            sendDc(peer, JSONObject().apply {
                put("v", 1); put("kind", "want"); put("ranges", ranges) })
            Log.i(TAG, "want $ranges")
        } else {
            state.lastSyncAt = System.currentTimeMillis(); saveState()
        }
        // also push anything they are missing from us
        mine.keys().forEach { dev ->
            val my = mine.optLong(dev); val theirs = theirHeads.optLong(dev)
            if (my > theirs) sendEvents(peer, dev, theirs + 1, my)
        }
    }
    private fun sendEvents(peer: Peer, deviceId: String, from: Long, to: Long) {
        val evs = state.events.filter {
            it.optString("deviceId") == deviceId && it.optLong("seq") in from..to
        }.sortedBy { it.optLong("seq") }
        evs.chunked(20).forEach { chunk ->
            sendDc(peer, JSONObject().apply {
                put("v", 1); put("kind", "events")
                put("events", JSONArray().apply { chunk.forEach { put(it) } })
            })
        }
        if (evs.isNotEmpty()) Log.i(TAG, "sent ${evs.size} events to ${peer.deviceId}")
    }

    // ---------- events ----------
    fun serviceToJson(s: Service) = JSONObject().apply {
        put("syncId", s.syncId); put("nomor", s.code); put("ts", s.ts)
        put("pelanggan", s.customer); put("wa", s.wa); put("tipeHp", s.phone)
        put("imei4", s.imei4); put("keluhan", s.complaint); put("estimasi", s.estimate)
        put("status", s.status); put("actor", s.actor)
        put("pembayaran", JSONArray().apply { s.payments.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id); put("jumlah", p.amount); put("ts", p.ts)
                put("metode", p.method) }) } })
    }
    fun serviceFromJson(o: JSONObject): Service {
        val pays = mutableListOf<ServicePay>()
        o.optJSONArray("pembayaran")?.let { a ->
            for (i in 0 until a.length()) { val p = a.getJSONObject(i)
                pays.add(ServicePay(p.optLong("jumlah"), p.optLong("ts"),
                    p.optString("metode", "Tunai"), p.optString("id"))) } }
        return Service(o.optString("nomor"), o.optLong("ts"), o.optString("pelanggan"),
            o.optString("wa"), o.optString("tipeHp"), o.optString("imei4"),
            o.optString("keluhan"), o.optLong("estimasi"),
            o.optString("status", "Menunggu"), pays, false,
            o.optString("syncId"), o.optString("actor"))
    }
    private fun emit(type: String, payload: JSONObject) {
        if (!state.inGroup) return
        synchronized(lock) {
            state.seq++; state.lamport++
            val event = JSONObject().apply {
                put("v", 1); put("eventId", UUID.randomUUID().toString())
                put("deviceId", myId()); put("seq", state.seq)
                put("lamport", state.lamport); put("ts", System.currentTimeMillis())
                put("type", type); put("actorNama", state.myName); put("payload", payload)
            }
            event.put("sig", DeviceKeys.sign(
                canonicalJson(event).toByteArray(Charsets.UTF_8)))
            state.events.add(event)
            saveState()
            peers.values.filter { it.open && it.verified }.forEach { peer ->
                sendDc(peer, JSONObject().apply {
                    put("v", 1); put("kind", "events")
                    put("events", JSONArray().put(event)) })
            }
            publishPresence()
            Log.i(TAG, "emit $type seq=${state.seq}")
        }
        uiTick++
    }
    fun onLocalServiceCreated(svc: Service) {
        if (svc.seed) return
        if (svc.syncId.isEmpty()) svc.syncId = UUID.randomUUID().toString()
        if (svc.actor.isEmpty()) svc.actor = state.myName
        svc.payments.forEach { if (it.id.isEmpty()) it.id = UUID.randomUUID().toString() }
        emit("servis.dibuat", serviceToJson(svc))
    }
    fun onLocalServiceStatus(svc: Service) {
        if (svc.seed) return
        emit("servis.status", JSONObject().apply {
            put("syncId", svc.syncId); put("nomor", svc.code); put("status", svc.status) })
    }
    fun onLocalServicePayment(svc: Service, pay: ServicePay) {
        if (svc.seed) return
        if (pay.id.isEmpty()) pay.id = UUID.randomUUID().toString()
        emit("pembayaran.dicatat", JSONObject().apply {
            put("syncId", svc.syncId); put("nomor", svc.code)
            put("pembayaran", JSONObject().apply {
                put("id", pay.id); put("jumlah", pay.amount); put("ts", pay.ts)
                put("metode", pay.method) })
        })
    }
    private val statusOrder = mapOf("Menunggu" to 0, "Dikerjakan" to 1,
        "Selesai" to 2, "Diambil" to 3)
    private fun applyRemoteEvent(event: JSONObject): Boolean {
        val deviceId = event.optString("deviceId")
        val member = state.members.firstOrNull { it.deviceId == deviceId } ?: return false
        synchronized(lock) {
            if (state.events.any { it.optString("eventId") == event.optString("eventId") ||
                    (it.optString("deviceId") == deviceId &&
                     it.optLong("seq") == event.optLong("seq")) }) return false
            val copy = JSONObject(event.toString()); val sig = copy.optString("sig")
            copy.remove("sig")
            if (!DeviceKeys.verify(member.pubkey,
                    canonicalJson(copy).toByteArray(Charsets.UTF_8), sig)) {
                Log.w(TAG, "event bad signature from $deviceId"); return false
            }
            state.events.add(event)
            if (event.optLong("lamport") > state.lamport)
                state.lamport = event.optLong("lamport")
            saveState()
        }
        val payload = event.optJSONObject("payload") ?: JSONObject()
        val actor = event.optString("actorNama", member.nama)
        val d = Store(ctx).load()
        var changed = false
        var notifyTitle = ""; var notifyBody = ""; var openCode = ""
        when (event.optString("type")) {
            "servis.dibuat" -> {
                val svc = serviceFromJson(payload)
                if (d.services.none { it.code == svc.code ||
                        (svc.syncId.isNotEmpty() && it.syncId == svc.syncId) }) {
                    d.services.add(svc); changed = true
                    val lang = d.settings.lang
                    notifyTitle = tr(lang, "serviceIn")
                    notifyBody = "${svc.code} · ${svc.phone} · ${svc.customer} — " +
                        "${tr(lang, "enteredBy")} $actor"
                    openCode = svc.code
                }
            }
            "servis.status" -> {
                val svc = d.services.firstOrNull {
                    it.code == payload.optString("nomor") ||
                    (payload.optString("syncId").isNotEmpty() &&
                     it.syncId == payload.optString("syncId")) }
                val newStatus = payload.optString("status")
                if (svc != null && (statusOrder[newStatus] ?: -1) >
                        (statusOrder[svc.status] ?: -1)) {
                    svc.status = newStatus; changed = true
                    val lang = d.settings.lang
                    notifyTitle = tr(lang, "statusChanged")
                    notifyBody = "${svc.code} · ${svc.phone} · " +
                        "${statusLabel(lang, newStatus)} — ${tr(lang, "enteredBy")} $actor"
                    openCode = svc.code
                }
            }
            "pembayaran.dicatat" -> {
                val svc = d.services.firstOrNull {
                    it.code == payload.optString("nomor") ||
                    (payload.optString("syncId").isNotEmpty() &&
                     it.syncId == payload.optString("syncId")) }
                val p = payload.optJSONObject("pembayaran")
                if (svc != null && p != null &&
                        svc.payments.none { it.id.isNotEmpty() && it.id == p.optString("id") }) {
                    svc.payments.add(ServicePay(p.optLong("jumlah"), p.optLong("ts"),
                        p.optString("metode", "Tunai"), p.optString("id")))
                    changed = true
                }
            }
            else -> Log.i(TAG, "unknown event type ${event.optString("type")} stored")
        }
        if (changed) {
            Store(ctx).save(d)
            onDataChanged?.invoke()
            if (notifyTitle.isNotEmpty() && deviceId != myId())
                notifyTing(notifyTitle, notifyBody, openCode)
        }
        return true
    }

    // ---------- notifications / ting / service ----------
    private fun createChannels() {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("a3cell_sync",
            "A3 Cell Sync", NotificationManager.IMPORTANCE_LOW))
        val ting = NotificationChannel("a3cell_ting", "A3 Cell Ting",
            NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true); vibrationPattern = longArrayOf(0, 120, 80, 120)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        }
        nm.createNotificationChannel(ting)
    }
    fun playTing() {
        try {
            val sampleRate = 44100; val durMs = 450
            val count = sampleRate * durMs / 1000
            val samples = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / sampleRate
                val env = exp(-t * 9.0)
                val v = (sin(2 * PI * 1568 * t) * 0.7 + sin(2 * PI * 2093 * t) * 0.3) * env
                samples[i] = (v * Short.MAX_VALUE * 0.8).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC).build()
            track.write(samples, 0, samples.size)
            track.play()
            scheduler.schedule({ try { track.release() } catch (e: Exception) {} },
                1, TimeUnit.SECONDS)
        } catch (e: Exception) { Log.w(TAG, "ting: ${e.message}") }
    }
    private fun notifyTing(title: String, body: String, serviceCode: String) {
        playTing()
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("openService", serviceCode)
        }
        val pi = PendingIntent.getActivity(ctx, serviceCode.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notif = Notification.Builder(ctx, "a3cell_ting")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title).setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pi).setAutoCancel(true)
            .setVibrate(longArrayOf(0, 120, 80, 120))
            .build()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(serviceCode.hashCode(), notif)
        Log.i(TAG, "ting: $title $body")
    }
    fun syncNotification(): Notification {
        val online = state.members.filter { it.deviceId != myId() && peerOnline(it.deviceId) }
        val lang = try { Store(ctx).load().settings.lang } catch (e: Exception) { "id" }
        val text = when {
            online.isNotEmpty() -> online.joinToString(", ") { it.nama } +
                " ${tr(lang, "online")}" +
                if (state.lastSyncAt > 0) " · ${tr(lang, "lastSync")} ${fmtTime(state.lastSyncAt)}" else ""
            else -> tr(lang, "connecting")
        }
        val intent = Intent(ctx, MainActivity::class.java)
        val pi = PendingIntent.getActivity(ctx, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(ctx, "a3cell_sync")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("A3 Cell · ${tr(lang, "devices")}")
            .setContentText(text).setContentIntent(pi).setOngoing(true)
            .build()
    }
    private var serviceRunning = false
    fun startService() {
        if (!state.inGroup) return
        try {
            val intent = Intent(ctx, P2pService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent)
            else ctx.startService(intent)
            serviceRunning = true
        } catch (e: Exception) { Log.w(TAG, "startService: ${e.message}") }
    }
    fun stopService() {
        try { ctx.stopService(Intent(ctx, P2pService::class.java)) } catch (e: Exception) {}
        serviceRunning = false
    }
    private fun updateServiceNotification() {
        if (!serviceRunning) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(42, syncNotification())
    }
    fun setAlwaysConnected(on: Boolean) {
        state.alwaysConnected = on; saveState()
        if (on) { start(); startService() } else stopService()
        uiTick++
    }
}

class P2pService : AndroidService() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        P2p.init(applicationContext)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notif = P2p.syncNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(42, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(42, notif)
        }
        P2p.start()
        Log.i(TAG, "foreground service started")
        return START_STICKY
    }
}
