package com.festmesh.crypto

import com.festmesh.model.Group

/**
 * AES-GCM with a per-group key (javax.crypto, no extra library).
 * QR payload: festmesh://join?g=<groupId>&k=<base64 key>&n=<group name>
 */
object GroupCrypto {

    fun newGroup(name: String): Group =
        TODO("random 128-bit key (SecureRandom), random groupId")

    /** First 4 bytes of SHA-256(key), as Int: lets relays skip other groups' packets. */
    fun groupTag(key: ByteArray): Int =
        TODO("MessageDigest.getInstance(\"SHA-256\")")

    /** Returns nonce (12 B) + ciphertext + tag (16 B). */
    fun encrypt(key: ByteArray, plain: ByteArray): ByteArray =
        TODO("Cipher.getInstance(\"AES/GCM/NoPadding\"), GCMParameterSpec(128, nonce)")

    /** Returns null if the packet isn't ours or was tampered with. */
    fun decrypt(key: ByteArray, data: ByteArray): ByteArray? =
        TODO("split nonce, decrypt, catch AEADBadTagException -> null")

    fun toQrString(group: Group): String =
        TODO("festmesh://join?... with Base64.URL_SAFE key")

    fun fromQrString(text: String): Group? =
        TODO("parse with Uri.parse")
}
