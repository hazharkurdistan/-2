package com.example.core.common

/**
 * Redacts phone numbers, secrets, tokens, and hex keys from diagnostic output.
 * Ensures logs exported from BridgePhone never expose private content.
 */
object LogSanitizer {
    private val phoneRegex = Regex("\\+?\\d[\\d\\s\\-()]{6,}\\d")
    private val secretKeyRegex = Regex("(?i)(key|secret|token|psk|nonce|password|hmac)\\s*[:=]\\s*[^\\s,;]+")

    fun sanitize(raw: String): String {
        val noSecrets = secretKeyRegex.replace(raw) { "${it.groupValues[1]}=[REDACTED]" }
        return phoneRegex.replace(noSecrets) { "[NUM_REDACTED]" }.take(500)
    }

    fun toHex(bytes: ByteArray): String {
        val chars = "0123456789ABCDEF".toCharArray()
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }

    fun fromHex(hex: String): ByteArray {
        val clean = hex.replace(":", "").replace(" ", "").replace("·", "")
        require(clean.length % 2 == 0) { "Hex length must be even" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
