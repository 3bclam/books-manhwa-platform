package com.booksmanhwa.platform.core.security

import com.google.crypto.tink.subtle.Ed25519Verify
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64

/**
 * Verifies detached Ed25519 signatures over raw canonical payload bytes or extension bundles
 * using Google Tink (pure-Java Curve25519 verification, API 24+ and JVM JDK 17 compatible).
 */
object Ed25519SignatureVerifier {
    const val PUBLIC_KEY_BYTES = 32
    const val SIGNATURE_BYTES = 64

    fun verify(
        payload: ByteArray,
        signatureBase64: String,
        publicKeyBase64: String
    ): Boolean {
        val publicKey = decodeStrictBase64(publicKeyBase64) ?: return false
        val signature = decodeStrictBase64(signatureBase64) ?: return false
        if (publicKey.size != PUBLIC_KEY_BYTES || signature.size != SIGNATURE_BYTES) {
            return false
        }
        return try {
            Ed25519Verify(publicKey).verify(signature, payload)
            true
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun keyFingerprintSha256(publicKeyBase64: String): String? {
        val keyBytes = decodeStrictBase64(publicKeyBase64) ?: return null
        if (keyBytes.size != PUBLIC_KEY_BYTES) return null
        return "sha256:" + StreamingSha256Digest.sha256Hex(keyBytes)
    }

    fun isValidPublicKeyBase64(publicKeyBase64: String): Boolean {
        val keyBytes = decodeStrictBase64(publicKeyBase64) ?: return false
        return keyBytes.size == PUBLIC_KEY_BYTES
    }

    private fun decodeStrictBase64(value: String): ByteArray? {
        val cleaned = value.trim()
        if (cleaned.isEmpty()) return null
        return try {
            Base64.getDecoder().decode(cleaned)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

class PayloadTooLargeException(message: String) : Exception(message)

/**
 * Computes lowercase hexadecimal SHA-256 digests with optional streaming byte caps.
 */
object StreamingSha256Digest {
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.toHex()
    }

    fun sha256Hex(input: InputStream, maxBytes: Long): String {
        require(maxBytes > 0L) { "maxBytes must be positive" }
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var total = 0L
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw PayloadTooLargeException("Stream exceeded maximum allowed size of $maxBytes bytes")
                }
                md.update(buffer, 0, read)
            }
        }
        return md.digest().toHex()
    }

    fun matchesSha256(bytes: ByteArray, expectedHex: String): Boolean {
        val normalized = expectedHex.trim().lowercase()
        if (normalized.length != 64 || !normalized.all { it in '0'..'9' || it in 'a'..'f' }) {
            return false
        }
        val actual = sha256Hex(bytes)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.US_ASCII),
            normalized.toByteArray(Charsets.US_ASCII)
        )
    }

    private fun ByteArray.toHex(): String {
        val chars = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }
}
