package com.a3cell.kasir

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// ---------- encoding helpers ----------
fun b64(data: ByteArray): String = Base64.encodeToString(data, Base64.NO_WRAP)
fun unb64(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
fun b64url(data: ByteArray): String =
    Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
fun unb64url(s: String): ByteArray {
    val padded = s + "=".repeat((4 - s.length % 4) % 4)
    return Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)
}
fun hex(data: ByteArray): String = data.joinToString("") { "%02x".format(it) }
fun unhex(s: String): ByteArray = ByteArray(s.length / 2) {
    s.substring(it * 2, it * 2 + 2).toInt(16).toByte()
}
fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)
fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }

// Canonical JSON: sorted keys, no spaces (for signing).
fun canonicalJson(v: Any?): String = when (v) {
    null, JSONObject.NULL -> "null"
    is JSONObject -> v.keys().asSequence().sorted()
        .joinToString(",", "{", "}") { k -> JSONObject.quote(k) + ":" + canonicalJson(v.opt(k)) }
    is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canonicalJson(v.opt(it)) }
    is String -> JSONObject.quote(v)
    is Boolean, is Number -> v.toString()
    else -> JSONObject.quote(v.toString())
}

// HKDF-SHA256 (RFC 5869), salt = zeros.
fun hkdf(ikm: ByteArray, info: String, len: Int = 32): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
    val prk = mac.doFinal(ikm)
    val out = ByteArray(len)
    var t = ByteArray(0); var pos = 0; var counter = 1
    while (pos < len) {
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(t); mac.update(info.toByteArray(Charsets.UTF_8)); mac.update(counter.toByte())
        t = mac.doFinal()
        val take = minOf(t.size, len - pos)
        System.arraycopy(t, 0, out, pos, take); pos += take; counter++
    }
    return out
}

fun aesGcmEncrypt(key: ByteArray, plain: ByteArray, aad: String): String {
    val nonce = randomBytes(12)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
    return b64url(nonce + cipher.doFinal(plain))
}
fun aesGcmDecrypt(key: ByteArray, encoded: String, aad: String): ByteArray {
    val raw = unb64url(encoded)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
        GCMParameterSpec(128, raw.copyOfRange(0, 12)))
    cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
    return cipher.doFinal(raw.copyOfRange(12, raw.size))
}

// ---------- device identity ----------
// ECDSA P-256 signing key lives in Android Keystore (non-exportable).
// ECDH P-256 keypair is software-generated because Keystore key agreement
// (PURPOSE_AGREE_KEY) needs API 31+ and minSdk is 24; its private key is
// stored only inside the master-key-encrypted P2P state file.
object DeviceKeys {
    private const val SIGN_ALIAS = "a3cell_device_sign"
    private const val MASTER_ALIAS = "a3cell_master"

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun signPublicKey(): PublicKey {
        val ks = keyStore()
        (ks.getEntry(SIGN_ALIAS, null) as? KeyStore.PrivateKeyEntry)?.let { return it.certificate.publicKey }
        val gen = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        gen.initialize(
            KeyGenParameterSpec.Builder(SIGN_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build())
        return gen.generateKeyPair().public
    }
    private fun signPrivateKey(): PrivateKey {
        signPublicKey()
        val entry = keyStore().getEntry(SIGN_ALIAS, null) as KeyStore.PrivateKeyEntry
        return entry.privateKey
    }
    fun deviceId(): String = hex(sha256(signPublicKey().encoded)).take(16)
    fun fingerprint(): String = hex(sha256(signPublicKey().encoded)).take(8).uppercase()
    fun sign(data: ByteArray): String {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(signPrivateKey()); sig.update(data)
        return b64(sig.sign())
    }
    fun verify(pubSpkiB64: String, data: ByteArray, sigB64: String): Boolean = try {
        val pub = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(unb64(pubSpkiB64)))
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initVerify(pub); sig.update(data)
        sig.verify(unb64(sigB64))
    } catch (e: Exception) { false }

    // ECDH software keypair; returns (privatePkcs8B64, publicSpkiB64)
    fun newEcdhKeyPair(): Pair<String, String> {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"))
        val kp = gen.generateKeyPair()
        return b64(kp.private.encoded) to b64(kp.public.encoded)
    }
    fun ecdhSecret(myPrivPkcs8B64: String, theirPubSpkiB64: String): ByteArray {
        val kf = KeyFactory.getInstance("EC")
        val priv = kf.generatePrivate(PKCS8EncodedKeySpec(unb64(myPrivPkcs8B64)))
        val pub = kf.generatePublic(X509EncodedKeySpec(unb64(theirPubSpkiB64)))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(priv); ka.doPhase(pub, true)
        return ka.generateSecret()
    }
    fun wrapFor(myPrivB64: String, theirPubB64: String, plain: String, aad: String): String {
        val key = hkdf(ecdhSecret(myPrivB64, theirPubB64), "a3cell/pairing/v1")
        return aesGcmEncrypt(key, plain.toByteArray(Charsets.UTF_8), aad)
    }
    fun unwrapFrom(myPrivB64: String, theirPubB64: String, encoded: String, aad: String): String {
        val key = hkdf(ecdhSecret(myPrivB64, theirPubB64), "a3cell/pairing/v1")
        return String(aesGcmDecrypt(key, encoded, aad), Charsets.UTF_8)
    }

    // Master AES key in Keystore encrypts the P2P state file at rest.
    private fun masterKey(): javax.crypto.SecretKey {
        val ks = keyStore()
        (ks.getEntry(MASTER_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = javax.crypto.KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(MASTER_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return gen.generateKey()
    }
    fun encryptState(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        return b64(cipher.iv) + "." + b64(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }
    fun decryptState(encoded: String): String {
        val parts = encoded.split(".", limit = 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(),
            GCMParameterSpec(128, unb64(parts[0])))
        return String(cipher.doFinal(unb64(parts[1])), Charsets.UTF_8)
    }
}

// ---------- secp256k1 + BIP340 Schnorr (for Nostr relay events) ----------
// Android has no secp256k1; this is a compact pure-Kotlin implementation.
// Only signing is needed (relays verify); incoming authenticity comes from
// the AES-GCM group encryption, so we do not verify Schnorr on receive.
object Secp256k1 {
    private val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    private val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val Gx = BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16)
    private val Gy = BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16)

    private data class Pt(val x: BigInteger, val y: BigInteger)
    private fun add(a: Pt?, b: Pt?): Pt? {
        if (a == null) return b
        if (b == null) return a
        if (a.x == b.x && (a.y + b.y).mod(P) == BigInteger.ZERO) return null
        val lam = if (a == b) {
            (BigInteger.valueOf(3) * a.x * a.x).mod(P) *
                (BigInteger.TWO * a.y).modInverse(P)
        } else {
            (b.y - a.y).mod(P) * (b.x - a.x).mod(P).modInverse(P)
        }.mod(P)
        val x = (lam * lam - a.x - b.x).mod(P)
        val y = (lam * (a.x - x) - a.y).mod(P)
        return Pt(x, y)
    }
    private fun mul(k: BigInteger, p: Pt = Pt(Gx, Gy)): Pt? {
        var result: Pt? = null
        var addend: Pt? = p
        var scalar = k.mod(N)
        while (scalar > BigInteger.ZERO) {
            if (scalar.testBit(0)) result = add(result, addend)
            addend = add(addend, addend)
            scalar = scalar.shiftRight(1)
        }
        return result
    }
    private fun bytes32(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        val out = ByteArray(32)
        val src = if (raw.size > 32) raw.copyOfRange(raw.size - 32, raw.size) else raw
        System.arraycopy(src, 0, out, 32 - src.size, src.size)
        return out
    }
    private fun taggedHash(tag: String, msg: ByteArray): ByteArray {
        val th = sha256(tag.toByteArray(Charsets.UTF_8))
        return sha256(th + th + msg)
    }
    fun newPrivateKey(): String {
        while (true) {
            val d = BigInteger(1, randomBytes(32))
            if (d > BigInteger.ZERO && d < N) return hex(bytes32(d))
        }
    }
    fun publicKeyHex(privHex: String): String {
        val p = mul(BigInteger(privHex, 16))!!
        return hex(bytes32(p.x))
    }
    // BIP340 Schnorr sign over 32-byte message hash.
    fun schnorrSign(privHex: String, msg32: ByteArray, auxOverride: ByteArray? = null): String {
        var d = BigInteger(privHex, 16)
        val pub = mul(d)!!
        if (pub.y.testBit(0)) d = N - d
        val aux = auxOverride ?: randomBytes(32)
        val t = bytes32(d).mapIndexed { i, byte ->
            (byte.toInt() xor taggedHash("BIP0340/aux", aux)[i].toInt()).toByte()
        }.toByteArray()
        val rand = taggedHash("BIP0340/nonce", t + bytes32(pub.x) + msg32)
        var k = BigInteger(1, rand).mod(N)
        require(k != BigInteger.ZERO) { "schnorr nonce zero" }
        val r = mul(k)!!
        if (r.y.testBit(0)) k = N - k
        val e = BigInteger(1, taggedHash("BIP0340/challenge",
            bytes32(r.x) + bytes32(pub.x) + msg32)).mod(N)
        val sig = bytes32(r.x) + bytes32((k + e * d).mod(N))
        return hex(sig)
    }
}

// Build a signed Nostr ephemeral event (kind 20001) with a topic tag.
fun nostrEvent(privHex: String, topic: String, content: String): String {
    val pub = Secp256k1.publicKeyHex(privHex)
    val createdAt = System.currentTimeMillis() / 1000
    val tags = JSONArray().put(JSONArray().put("t").put(topic))
    val serialized = JSONArray().put(0).put(pub).put(createdAt).put(20001)
        .put(tags).put(content).toString()
    val id = hex(sha256(serialized.toByteArray(Charsets.UTF_8)))
    val sig = Secp256k1.schnorrSign(privHex, unhex(id))
    return JSONObject().apply {
        put("id", id); put("pubkey", pub); put("created_at", createdAt)
        put("kind", 20001); put("tags", tags); put("content", content); put("sig", sig)
    }.toString()
}

// BIP340 official test vector 0: seckey=3, aux=0, msg=0 -> known pubkey+sig.
fun schnorrSelfTest(): Boolean {
    val priv = "0000000000000000000000000000000000000000000000000000000000000003"
    val pubOk = Secp256k1.publicKeyHex(priv) ==
        "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"
    val sig = Secp256k1.schnorrSign(priv, ByteArray(32), ByteArray(32))
    val sigOk = sig ==
        "e907831f80848d1069a5371b402410364bdf1c5f8307b0084c55f1ce2dca8215" +
        "25f66a4a85ea8b71e482a74f382d2ce5ebeee8fdb2172f477df4900d310536c0"
    return pubOk && sigOk
}
