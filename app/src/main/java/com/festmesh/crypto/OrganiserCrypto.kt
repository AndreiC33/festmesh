package com.festmesh.crypto

import android.net.Uri
import android.util.Base64
import java.math.BigInteger
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECPrivateKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * Festival offers and notices (model/Offer.kt) are signed by the organisers. Owned by person A.
 *
 * - ECDSA P-256 with SHA-256 (java.security, works on Android 8). The app ships the organiser
 *   PUBLIC key below; the PRIVATE key is only in the control-room QR
 *   (festmesh://staff?k=<staff key>&o=<base64url 32-byte organiser key>&n=<name>), never in the repo.
 * - A separate key from the staff key on purpose: there are many staff phones, and a lost one must
 *   not be able to send offers to the whole festival.
 * - Offers are not encrypted (everyone must read them); the signature only proves who sent them.
 */
object OrganiserCrypto {
    private const val ORGANISER_PUBLIC_KEY_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEA1w+e369J9rlizk1X4PjAv8Cw/XJy5wB5H6LNyjKqNvSWVxoGx0ujBoj1t3EUVvq/3xaXTLCbyDU0biitwBZjA=="

    val publicKey: PublicKey by lazy {
        KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(Base64.decode(ORGANISER_PUBLIC_KEY_B64, Base64.NO_WRAP)))
    }

    fun sign(key: PrivateKey, data: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run { initSign(key); update(data); sign() }

    fun verify(data: ByteArray, signature: ByteArray): Boolean = try {
        Signature.getInstance("SHA256withECDSA").run { initVerify(publicKey); update(data); verify(signature) }
    } catch (e: Exception) {
        false
    }

    /** The organiser key from a control-room QR (its "o" parameter), or null if absent or not ours. */
    fun fromQrString(text: String): PrivateKey? = try {
        val uri = Uri.parse(text.trim())
        val o = uri.getQueryParameter("o")
        if (uri.scheme != "festmesh" || uri.host != "staff" || o == null) null
        else privateKeyFromRaw(Base64.decode(o, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
            .takeIf { matches(it) }
    } catch (e: Exception) {
        null
    }

    fun privateKeyFromRaw(raw: ByteArray): PrivateKey {
        require(raw.size == 32) { "organiser key must be 32 bytes" }
        val params = (publicKey as ECPublicKey).params
        return KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, raw), params))
    }

    fun rawOf(key: PrivateKey): ByteArray {
        val s = (key as java.security.interfaces.ECPrivateKey).s.toByteArray()
        return when {
            s.size == 32 -> s
            s.size > 32 -> s.copyOfRange(s.size - 32, s.size)
            else -> ByteArray(32 - s.size) + s
        }
    }

    private fun matches(key: PrivateKey): Boolean {
        val probe = "festmesh-organiser-check".encodeToByteArray()
        return verify(probe, sign(key, probe))
    }
}
