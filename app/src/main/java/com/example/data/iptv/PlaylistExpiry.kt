package com.example.data.iptv

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin playlist expiry date parser & remaining-days calculator (L2).
 * Handles Unix seconds/milliseconds, ISO/TR/EN date formats, and unlimited keywords.
 */
object PlaylistExpiry {
    private val unlimitedWords = listOf("unlimited", "ulimited", "sınırsız", "sinirsiz", "never", "null")
    private val patterns = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd",
        "yyyy/M/d",
        "dd.MM.yyyy HH:mm", "dd.MM.yyyy", "d.M.yyyy",
        "dd/MM/yyyy", "d/M/yyyy",
        "dd-MM-yyyy", "d-M-yyyy",
        "MMMM d, yyyy, h:mm a", "MMMM d, yyyy", "d MMMM yyyy"
    )
    private val locales = listOf(Locale.US, Locale.forLanguageTag("tr-TR"))

    /** null = bilinmiyor / sınırsız. Yıl 2000–2100 dışıysa (ör. bozuk "0002") bilinmiyor sayılır. */
    fun parseMs(raw: String?): Long? {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty() || v == "0" || unlimitedWords.any { v.equals(it, ignoreCase = true) }) return null
        v.toLongOrNull()?.let { n ->
            if (n <= 0L) return null
            val ms = if (n > 100_000_000_000L) n else n * 1000L
            return ms.takeIf { saneYear(it) }
        }
        for (p in patterns) {
            for (loc in locales) {
                val d = runCatching {
                    SimpleDateFormat(p, loc).apply {
                        isLenient = false
                        timeZone = TimeZone.getDefault()
                    }.parse(v)
                }.getOrNull() ?: continue
                if (saneYear(d.time)) return d.time
            }
        }
        return null
    }

    fun isUnlimited(raw: String?): Boolean {
        val v = raw?.trim().orEmpty()
        return v == "0" || unlimitedWords.any { v.equals(it, ignoreCase = true) }
    }

    fun remainingDays(expMs: Long, now: Long = System.currentTimeMillis()): Int =
        Math.floorDiv(expMs - now + 86_399_999L, 86_400_000L).toInt()

    fun formatDateTr(expMs: Long): String =
        SimpleDateFormat("dd.MM.yyyy", Locale.forLanguageTag("tr-TR")).format(Date(expMs))

    fun remainingDaysLabel(raw: String?, now: Long = System.currentTimeMillis()): String {
        val ms = parseMs(raw) ?: return if (isUnlimited(raw)) "Sınırsız" else ""
        val days = remainingDays(ms, now)
        return when {
            days < 0 -> "Süresi doldu"
            days == 0 -> "Bugün bitiyor"
            else -> "$days gün kaldı"
        }
    }

    private fun saneYear(ms: Long): Boolean {
        val y = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR)
        return y in 2000..2100
    }
}
