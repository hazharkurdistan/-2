package com.example.core.common

import com.example.core.model.DigitStyle

/**
 * Digit, Persian/Arabic character, phone number, and T9 normalization utilities.
 */
object TextNormalizer {

    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    private val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    /**
     * Converts Persian (۰-۹) and Arabic-Indic (٠-٩) digits to Western ASCII digits (0-9).
     */
    fun toWesternDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Formats Western ASCII digits (0-9) as Persian digits (۰-۹) when [style] is PERSIAN.
     */
    fun formatDigits(input: String, style: DigitStyle): String {
        if (style == DigitStyle.WESTERN) return toWesternDigits(input)
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '0'..'9' -> sb.append(persianDigits[ch.code - '0'.code])
                in '٠'..'٩' -> sb.append(persianDigits[ch.code - '٠'.code])
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatNumber(value: Long, style: DigitStyle): String = formatDigits(value.toString(), style)
    fun formatNumber(value: Int, style: DigitStyle): String = formatDigits(value.toString(), style)

    /**
     * Normalizes Persian/Arabic variants (ي/ی, ك/ک, ة/ه, ZWNJ, diacritics, digits) for reliable search.
     */
    fun normalizeForSearch(input: String): String {
        val western = toWesternDigits(input)
        val sb = StringBuilder(western.length)
        for (ch in western) {
            when (ch) {
                'ي', 'ى', 'ئ' -> sb.append('ی')
                'ك' -> sb.append('ک')
                'ة', 'ۀ' -> sb.append('ه')
                'أ', 'إ', 'آ' -> sb.append('ا')
                'ؤ' -> sb.append('و')
                '\u200C', '\u200D', '\u200E', '\u200F' -> sb.append(' ')
                // Strip Arabic diacritics (harakat)
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Normalizes phone numbers preserving leading '+' and digits only.
     */
    fun normalizePhoneNumber(input: String): String {
        val western = toWesternDigits(input).trim()
        val hasPlus = western.startsWith("+")
        val digits = western.filter { it in '0'..'9' }
        return if (hasPlus) "+$digits" else digits
    }

    /**
     * Maps both English and Persian letters to standard ITU T9 keypad digits (2..9).
     */
    fun toT9Digits(input: String): String {
        val normalized = normalizeForSearch(input)
        val sb = StringBuilder(normalized.length)
        for (ch in normalized) {
            val digit = when (ch) {
                in '0'..'9' -> ch
                'a', 'b', 'c', 'آ', 'ا', 'ب', 'پ' -> '2'
                'd', 'e', 'f', 'ت', 'ث', 'ج', 'چ' -> '3'
                'g', 'h', 'i', 'ح', 'خ', 'د', 'ذ' -> '4'
                'j', 'k', 'l', 'ر', 'ز', 'ژ', 'س' -> '5'
                'm', 'n', 'o', 'ش', 'ص', 'ض', 'ط' -> '6'
                'p', 'q', 'r', 's', 'ظ', 'ع', 'غ', 'ف' -> '7'
                't', 'u', 'v', 'ق', 'ک', 'گ', 'ل' -> '8'
                'w', 'x', 'y', 'z', 'م', 'ن', 'و', 'ه', 'ی' -> '9'
                else -> continue
            }
            sb.append(digit)
        }
        return sb.toString()
    }

    /**
     * Simple display grouping for phone numbers (keeps international prefixes readable).
     */
    fun groupPhoneNumber(input: String): String {
        val norm = normalizePhoneNumber(input)
        if (norm.length <= 4) return norm
        return if (norm.startsWith("+") && norm.length >= 12) {
            "${norm.substring(0, 3)} ${norm.substring(3, 6)} ${norm.substring(6, 9)} ${norm.substring(9)}"
        } else if (norm.length == 11 && norm.startsWith("09")) {
            "${norm.substring(0, 4)} ${norm.substring(4, 7)} ${norm.substring(7)}"
        } else {
            norm.chunked(3).joinToString(" ")
        }
    }

    /**
     * Detects 4-8 digit OTP codes containing Western, Persian, or Arabic digits.
     */
    fun extractOtpCode(message: String): String? {
        val western = toWesternDigits(message)
        val otpKeywords = listOf("code", "otp", "pin", "verify", "رمز", "کد", "تایید", "تأیید", "پویا")
        val lower = normalizeForSearch(western)
        val hasKeyword = otpKeywords.any { lower.contains(it) }
        val match = Regex("\\b(\\d{4,8})\\b").find(western) ?: return null
        return if (hasKeyword || western.trim().length <= 16) match.groupValues[1] else null
    }
}
