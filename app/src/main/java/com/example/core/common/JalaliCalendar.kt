package com.example.core.common

import com.example.core.model.AppLanguage
import com.example.core.model.CalendarSystem
import com.example.core.model.DigitStyle
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Kotlin Gregorian <-> Jalali (Solar Hijri / Shamsi) calendar converter.
 * Verified against standard astronomical JDN arithmetic (Borkowski / Jalaali algorithm).
 */
data class JalaliDate(val year: Int, val month: Int, val day: Int) {
    val monthNameFa: String
        get() = MONTH_NAMES_FA.getOrElse(month - 1) { "" }

    val monthNameEn: String
        get() = MONTH_NAMES_EN.getOrElse(month - 1) { "" }

    companion object {
        val MONTH_NAMES_FA = listOf(
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
        )
        val MONTH_NAMES_EN = listOf(
            "Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar",
            "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"
        )
    }
}

data class GregorianDate(val year: Int, val month: Int, val day: Int)

object JalaliCalendar {

    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): JalaliDate {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) +
            ((gy2 + 399) / 400) + gd + gdm[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return JalaliDate(jy, jm, jd)
    }

    fun jalaliToGregorian(jyInput: Int, jm: Int, jd: Int): GregorianDate {
        val jy = jyInput + 1595
        var days = -355668 + (365 * jy) + ((jy / 33) * 8) + (((jy % 33) + 3) / 4) + jd +
            (if (jm < 7) (jm - 1) * 31 else ((jm - 7) * 30) + 186)
        var gy = 400 * (days / 146097)
        days %= 146097
        if (days > 36524) {
            gy += 100 * (--days / 36524)
            days %= 36524
            if (days >= 365) days++
        }
        gy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            gy += (days - 1) / 365
            days = (days - 1) % 365
        }
        var gd = days + 1
        val salA = intArrayOf(
            0, 31, if ((gy % 4 == 0 && gy % 100 != 0) || (gy % 400 == 0)) 29 else 28,
            31, 30, 31, 30, 31, 31, 30, 31, 30, 31
        )
        var gm = 0
        while (gm < 13 && gd > salA[gm]) {
            gd -= salA[gm]
            gm++
        }
        return GregorianDate(gy, gm, gd)
    }

    fun formatTimestamp(
        timestampMillis: Long,
        language: AppLanguage,
        calendarSystem: CalendarSystem,
        digitStyle: DigitStyle,
        includeTime: Boolean = true,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = timestampMillis }
        val gy = cal.get(Calendar.YEAR)
        val gm = cal.get(Calendar.MONTH) + 1
        val gd = cal.get(Calendar.DAY_OF_MONTH)
        val hh = cal.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
        val mm = cal.get(Calendar.MINUTE).toString().padStart(2, '0')
        val ss = cal.get(Calendar.SECOND).toString().padStart(2, '0')

        val datePart = if (calendarSystem == CalendarSystem.JALALI) {
            val j = gregorianToJalali(gy, gm, gd)
            val mName = if (language == AppLanguage.PERSIAN) j.monthNameFa else j.monthNameEn
            "${j.day} $mName ${j.year}"
        } else {
            val gMonth = String.format(Locale.US, "%02d", gm)
            val gDay = String.format(Locale.US, "%02d", gd)
            "$gy-$gMonth-$gDay"
        }
        val raw = if (includeTime) "$datePart  $hh:$mm:$ss" else datePart
        return TextNormalizer.formatDigits(raw, digitStyle)
    }
}
