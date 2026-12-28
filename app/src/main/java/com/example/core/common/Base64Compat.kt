package com.example.core.common

/**
 * Pure Kotlin RFC 4648 Base64 & URL-safe Base64 codec.
 * Works identically on Android API 24+ (unlike java.util.Base64 which requires API 26)
 * and in pure JVM unit tests (unlike android.util.Base64 which is stubbed outside Robolectric).
 */
object Base64Compat {
    private const val STD_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val STD_DECODE = IntArray(128) { -1 }.apply {
        for (i in STD_ALPHABET.indices) this[STD_ALPHABET[i].code] = i
    }
    private val URL_DECODE = IntArray(128) { -1 }.apply {
        for (i in URL_ALPHABET.indices) this[URL_ALPHABET[i].code] = i
        // Accept standard chars as well when parsing? Keep strict URL alphabet + optional '=' pad.
    }

    fun encode(data: ByteArray): String = encodeInternal(data, STD_ALPHABET, pad = true)

    fun encodeUrlNoPadding(data: ByteArray): String = encodeInternal(data, URL_ALPHABET, pad = false)

    fun decode(input: String): ByteArray = decodeInternal(input, STD_DECODE)

    fun decodeUrl(input: String): ByteArray = decodeInternal(input, URL_DECODE)

    private fun encodeInternal(data: ByteArray, alphabet: String, pad: Boolean): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(alphabet[(triple ushr 18) and 0x3F])
            sb.append(alphabet[(triple ushr 12) and 0x3F])
            if (hasB1) {
                sb.append(alphabet[(triple ushr 6) and 0x3F])
            } else if (pad) {
                sb.append('=')
            }
            if (hasB2) {
                sb.append(alphabet[triple and 0x3F])
            } else if (pad) {
                sb.append('=')
            }
            i += 3
        }
        return sb.toString()
    }

    private fun decodeInternal(raw: String, table: IntArray): ByteArray {
        val clean = raw.filter { !it.isWhitespace() }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var buffer = 0
        var bitsCollected = 0
        for (ch in clean) {
            if (ch == '=') break
            val code = ch.code
            val value = if (code in table.indices) table[code] else -1
            if (value < 0) {
                throw IllegalArgumentException("Illegal Base64 character: '$ch'")
            }
            buffer = (buffer shl 6) or value
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out.add(((buffer ushr bitsCollected) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
