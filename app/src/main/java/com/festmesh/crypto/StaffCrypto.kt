package com.festmesh.crypto

import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPrivateKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * SOS to festival staff (see model/Sos.kt). Owned by person A.
 *
 * - The app ships the staff PUBLIC key (P-256) below. The PRIVATE key exists only in the staff QR
 *   (festmesh://staff?k=<base64url 32-byte scalar>&n=<staff name>), never in the repo.
 * - Each SOS gets a one-time key pair: ECDH(one-time private, staff public) -> HKDF-SHA256 ->
 *   32 bytes = 16 B body key (AES-128-GCM for the SOS) + 16 B receipt key (for DELIVERED / COMING).
 *   Re-sends of the same SOS reuse the one-time key, so the receipt key stays the same.
 * - Wire body of a staff SOS: u16 length | one-time public key (X.509) | nonce | ciphertext | tag.
 *   Wire body of a receipt:  nonce | ciphertext | tag (receipt key). The header stays the normal
 *   15 bytes, with groupTag = SOS_TAG or RECEIPT_TAG so every phone relays them whatever its crew.
 * - Only staff phones can read an SOS; only the person who sent it (and staff who read it) can read
 *   or fake a receipt, so nobody else can fake "help is coming".
 */
object StaffCrypto {
    /** Festival staff public key, X.509 SubjectPublicKeyInfo, base64. */
    private const val STAFF_PUBLIC_KEY_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAELvU3itq+uBPXrFyE8nXZ38Q/V7STv7VxDs/F9c1N5F/l8jK9CsmUcJNryQdGXxG+88g9sS8zp2lOxpryktVoqw=="

    const val SOS_TAG = 0x534F5321       // "SOS!"
    const val RECEIPT_TAG = 0x52435054   // "RCPT"

    private val HKDF_SALT = "festmesh-sos-v1".encodeToByteArray()
    private val rng = SecureRandom()

    val staffPublicKey: PublicKey by lazy {
        KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(Base64.decode(STAFF_PUBLIC_KEY_B64, Base64.NO_WRAP)))
    }

    /**
     * The two keys of one SOS, and its id: the first 8 bytes of SHA-256(one-time public key).
     * The id names the SOS everywhere (SosAlert.msgId, receipts). Nobody can reuse someone else's
     * one-time key without its private half, so nobody can take over someone else's SOS.
     */
    class SosKeys(val bodyKey: ByteArray, val receiptKey: ByteArray, val id: Long)

    /** Sender side: the one-time public key (sent along) and the derived keys. */
    class Outgoing(val oneTimePublic: ByteArray, val keys: SosKeys)

    fun newOutgoing(): Outgoing {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), rng)
        val kp = kpg.generateKeyPair()
        val pub = kp.public.encoded
        return Outgoing(pub, derive(ecdh(kp.private, staffPublicKey), pub))
    }

    fun sealSos(out: Outgoing, plain: ByteArray, aad: ByteArray): ByteArray =
        ByteBuffer.allocate(2).putShort(out.oneTimePublic.size.toShort()).array() +
            out.oneTimePublic +
            GroupCrypto.encrypt(out.keys.bodyKey, plain, aad)

    /** Staff side. null if it wasn't encrypted to our staff key or was tampered with. */
    fun openSos(staffKey: PrivateKey, data: ByteArray, aad: ByteArray): Pair<SosKeys, ByteArray>? {
        if (data.size < 2) return null
        val len = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        if (len < 32 || data.size < 2 + len + 28) return null
        return try {
            val pub = data.copyOfRange(2, 2 + len)
            val oneTimeKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(pub))
            val keys = derive(ecdh(staffKey, oneTimeKey), pub)
            GroupCrypto.decrypt(keys.bodyKey, data.copyOfRange(2 + len, data.size), aad)?.let { keys to it }
        } catch (e: Exception) {
            null   // not a valid P-256 point, wrong curve, ...
        }
    }

    fun sealReceipt(keys: SosKeys, plain: ByteArray, aad: ByteArray): ByteArray =
        GroupCrypto.encrypt(keys.receiptKey, plain, aad)

    fun openReceipt(keys: SosKeys, data: ByteArray, aad: ByteArray): ByteArray? =
        GroupCrypto.decrypt(keys.receiptKey, data, aad)

    /**
     * Parses a staff QR. Returns (private key, staff name), or null if the text isn't a staff QR
     * or its key doesn't match the staff public key built into the app.
     */
    fun fromQrString(text: String): Pair<PrivateKey, String>? = try {
        val uri = Uri.parse(text.trim())
        val k = uri.getQueryParameter("k")
        if (uri.scheme != "festmesh" || uri.host != "staff" || k == null) {
            null
        } else {
            val raw = Base64.decode(k, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val key = privateKeyFromRaw(raw)
            val name = uri.getQueryParameter("n")?.trim()?.take(30)?.ifEmpty { null } ?: "Staff"
            if (matchesStaffPublicKey(key)) key to name else null
        }
    } catch (e: Exception) {
        null
    }

    /** For Prefs: the 32-byte scalar of a staff private key. */
    fun rawOf(key: PrivateKey): ByteArray {
        val s = (key as java.security.interfaces.ECPrivateKey).s.toByteArray()
        return when {
            s.size == 32 -> s
            s.size > 32 -> s.copyOfRange(s.size - 32, s.size)    // leading sign byte
            else -> ByteArray(32 - s.size) + s
        }
    }

    fun privateKeyFromRaw(raw: ByteArray): PrivateKey {
        require(raw.size == 32) { "staff key must be 32 bytes" }
        val params = (staffPublicKey as ECPublicKey).params
        return KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, raw), params))
    }

    /** Round trip: seal a test message to the built-in public key, open it with [key]. */
    private fun matchesStaffPublicKey(key: PrivateKey): Boolean {
        val aad = byteArrayOf(1)
        val sealed = sealSos(newOutgoing(), "check".encodeToByteArray(), aad)
        return openSos(key, sealed, aad)?.second?.decodeToString() == "check"
    }

    private fun ecdh(priv: PrivateKey, pub: PublicKey): ByteArray {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(priv)
        ka.doPhase(pub, true)
        return ka.generateSecret()
    }

    private fun derive(shared: ByteArray, oneTimePublic: ByteArray): SosKeys {
        val okm = hkdf(shared, HKDF_SALT, oneTimePublic, 32)
        val id = ByteBuffer.wrap(java.security.MessageDigest.getInstance("SHA-256").digest(oneTimePublic), 0, 8).long
        return SosKeys(okm.copyOfRange(0, 16), okm.copyOfRange(16, 32), id)
    }

    /** HKDF-SHA256 (RFC 5869). */
    private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val out = ByteArrayOutputStream()
        var t = ByteArray(0)
        var i = 1
        while (out.size() < length) {
            mac.update(t)
            mac.update(info)
            mac.update(i.toByte())
            t = mac.doFinal()
            out.write(t)
            i++
        }
        return out.toByteArray().copyOf(length)
    }
}
