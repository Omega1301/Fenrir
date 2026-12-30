package com.fenrir.manager.data.apk

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object ChecksumUtils {
    fun sha256Hex(file: File): String {
        return file.inputStream().use { sha256Hex(it) }
    }

    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 2)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHexString()
    }

    fun normalizeSha256(value: String): String =
        value.trim().lowercase().removePrefix("sha256:").replace(" ", "")

    fun isValidSha256Hex(value: String): Boolean {
        val normalized = normalizeSha256(value)
        return normalized.length == 64 && normalized.all { it in '0'..'9' || it in 'a'..'f' }
    }

    fun matches(actualSha256: String, expectedSha256: String): Boolean {
        val a = normalizeSha256(actualSha256)
        val b = normalizeSha256(expectedSha256)
        if (a.length != 64 || b.length != 64) return false
        return MessageDigest.isEqual(a.toByteArray(Charsets.US_ASCII), b.toByteArray(Charsets.US_ASCII))
    }

    fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format("%.2f GB", bytes / gb)
            bytes >= mb -> String.format("%.1f MB", bytes / mb)
            bytes >= kb -> String.format("%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
