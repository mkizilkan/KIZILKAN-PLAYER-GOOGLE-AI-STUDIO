package com.example.data.prefs

import java.text.Normalizer
import java.util.Locale

/**
 * Pure-JVM testable parental control and standalone +18 content filter evaluator
 * supporting:
 * - Keyword matching (Turkish-normalized)
 * - Explicit category locking with per-session PIN unlock
 * - Standalone PIN-free "+18 gizle" toggle (4b)
 */
object ParentalPolicy {

    private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val trLocale = Locale.forLanguageTag("tr-TR")

    private val adultKeywords = listOf(
        "adult", "xxx", "18+", "+18", "erotic", "erotik", "porno", "porn", "sex", "yetiskin", "nsfw"
    )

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

    fun isAdultText(raw: String): Boolean {
        val norm = normalizeText(raw)
        if (norm.isEmpty()) return false
        return adultKeywords.any { norm.contains(it) }
    }

    fun isCategoryExplicitlyLocked(
        categoryName: String,
        lockedCategories: Set<String>
    ): Boolean {
        val catNorm = normalizeCategoryKey(categoryName)
        if (catNorm.isEmpty()) return false
        return lockedCategories.any { normalizeCategoryKey(it) == catNorm }
    }

    fun isCategoryUnlockedInSession(
        categoryName: String,
        sessionUnlockedCategories: Set<String>
    ): Boolean {
        val catNorm = normalizeCategoryKey(categoryName)
        if (catNorm.isEmpty()) return false
        return sessionUnlockedCategories.any { normalizeCategoryKey(it) == catNorm }
    }

    fun isCategoryBlocked(
        categoryName: String,
        parentalEnabled: Boolean,
        blockedKeywordsRaw: String,
        lockedCategories: Set<String>,
        hideAdultEnabled: Boolean = false,
        sessionUnlockedCategories: Set<String> = emptySet()
    ): Boolean {
        val catNorm = normalizeCategoryKey(categoryName)
        if (catNorm.isEmpty()) return false
        if (hideAdultEnabled && isAdultText(catNorm)) return true
        if (!parentalEnabled) return false
        val unlocked = isCategoryUnlockedInSession(catNorm, sessionUnlockedCategories)
        if (unlocked) return false
        if (isCategoryExplicitlyLocked(catNorm, lockedCategories)) return true
        val keywords = parseKeywords(blockedKeywordsRaw)
        return keywords.any { catNorm.contains(it) }
    }

    fun isItemBlocked(
        itemName: String,
        categoryName: String,
        parentalEnabled: Boolean,
        blockedKeywordsRaw: String,
        lockedCategories: Set<String>,
        hideAdultEnabled: Boolean = false,
        sessionUnlockedCategories: Set<String> = emptySet()
    ): Boolean {
        if (hideAdultEnabled && (isAdultText(categoryName) || isAdultText(itemName))) return true
        if (!parentalEnabled) return false
        val catUnlocked = isCategoryUnlockedInSession(categoryName, sessionUnlockedCategories)
        if (catUnlocked) return false
        if (isCategoryExplicitlyLocked(categoryName, lockedCategories)) return true
        val keywords = parseKeywords(blockedKeywordsRaw)
        if (keywords.isEmpty()) return false
        val combined = normalizeText("${categoryName.trim()} ${itemName.trim()}")
        return keywords.any { combined.contains(it) }
    }
}
