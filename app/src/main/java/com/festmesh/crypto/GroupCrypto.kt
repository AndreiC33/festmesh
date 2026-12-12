package com.festmesh.crypto

import android.net.Uri
import android.util.Base64
import com.festmesh.model.Group
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-128-GCM with one key per group (javax.crypto, no extra library).
 *
 * - Nonce: 12 random bytes from SecureRandom for EVERY packet, never a counter, never reused.
 *   At our volume (well under 2^32 packets per key) random nonces are safe.
 * - Tag: 128 bits. Associated data = the header's version | msgId | groupTag (see PacketCodec).
 * - groupTag: first 4 bytes of SHA-256(key). Lets phones skip other groups' packets cheaply.
 *   Outsiders can tell two packets belong to the same group, not who is in it.
 * - QR join link: festmesh://join?g=<groupId>&k=<base64url key>&n=<group name>
 *   Contains the key: anyone who photographs the QR can join. (UI hides the QR after 60 s.)
 */
object GroupCrypto {
    private const val NONCE_SIZE = 12
    private const val TAG_BITS = 128
    private val rng = SecureRandom()

    fun newGroup(name: String): Group {
        val key = ByteArray(16).also { rng.nextBytes(it) }
        val idBytes = ByteArray(6).also { rng.nextBytes(it) }
        val id = idBytes.joinToString("") { "%02x".format(it) }
        return Group(id, name, key)
    }

    /** First 4 bytes of SHA-256(key), as Int. */
    fun groupTag(key: ByteArray): Int {
        val digest = MessageDigest.getInstance("SHA-256").digest(key)
        return ByteBuffer.wrap(digest, 0, 4).int
    }

    /** Returns nonce (12 B) + ciphertext + tag (16 B). */
    fun encrypt(key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val nonce = ByteArray(NONCE_SIZE).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        if (aad != null) cipher.updateAAD(aad)
        return nonce + cipher.doFinal(plain)
    }

    /** null if the packet isn't ours, the header was swapped, or anything was tampered with. */
    fun decrypt(key: ByteArray, data: ByteArray, aad: ByteArray? = null): ByteArray? {
        if (data.size < NONCE_SIZE + TAG_BITS / 8) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, data, 0, NONCE_SIZE),
            )
            if (aad != null) cipher.updateAAD(aad)
            cipher.doFinal(data, NONCE_SIZE, data.size - NONCE_SIZE)
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    fun toQrString(group: Group): String {
        val k = Base64.encodeToString(group.key, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return "festmesh://join?g=${Uri.encode(group.id)}&k=$k&n=${Uri.encode(group.name)}"
    }

    fun fromQrString(text: String): Group? = try {
        val uri = Uri.parse(text.trim())
        if (uri.scheme != "festmesh" || uri.host != "join") {
            null
        } else {
            val id = uri.getQueryParameter("g")
            val k = uri.getQueryParameter("k")
            val name = uri.getQueryParameter("n") ?: "Group"
            val key = k?.let { Base64.decode(it, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }
            if (id == null || key == null || key.size !in setOf(16, 24, 32)) null else Group(id, name, key)
        }
    } catch (e: IllegalArgumentException) {
        null
    }
}
