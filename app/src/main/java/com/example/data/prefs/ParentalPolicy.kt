package com.example.data.prefs

import java.text.Normalizer
import java.util.Locale

/**
 * Pure-JVM testable parental control evaluator combining keyword matching
 * and explicit category-based locking (A6).
 */
object ParentalPolicy {

    private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val trLocale = Locale.forLanguageTag("tr-TR")

    fun normalizeText(raw: String): String {
        val lower = raw.trim()
            .replace('İ', 'i')
            .replace('I', 'i')
            .replace('ı', 'i')
            .lowercase(trLocale)
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(combiningMarks, "")
    }

    fun parseKeywords(raw: String): List<String> =
        raw.split(',', ';')
            .map { normalizeText(it) }
            .filter { it.isNotEmpty() }

    fun normalizeCategoryKey(categoryName: String): String =
        normalizeText(categoryName)

    fun isCategoryBlocked(
        categoryName: String,
        parentalEnabled: Boolean,
        blockedKeywordsRaw: String,
        lockedCategories: Set<String>
    ): Boolean {
        if (!parentalEnabled) return false
        val catNorm = normalizeCategoryKey(categoryName)
        if (catNorm.isEmpty()) return false
        if (lockedCategories.any { normalizeCategoryKey(it) == catNorm }) return true
        val keywords = parseKeywords(blockedKeywordsRaw)
        return keywords.any { catNorm.contains(it) }
    }

    fun isItemBlocked(
        itemName: String,
        categoryName: String,
        parentalEnabled: Boolean,
        blockedKeywordsRaw: String,
        lockedCategories: Set<String>
    ): Boolean {
        if (!parentalEnabled) return false
        if (isCategoryBlocked(categoryName, true, blockedKeywordsRaw, lockedCategories)) return true
        val keywords = parseKeywords(blockedKeywordsRaw)
        if (keywords.isEmpty()) return false
        val combined = normalizeText("${categoryName.trim()} ${itemName.trim()}")
        return keywords.any { combined.contains(it) }
    }
}
