package com.example.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * KIZILKAN tema paleti — ELITE v18.7.42 frontend/src/theme/themes.ts ile birebir.
 *
 * ELITE alan adı  ->  burada
 *   surface            -> background
 *   surfaceSecondary   -> surface
 *   surfaceTertiary    -> surfaceElevated
 *   onSurface          -> textPrimary
 *   onSurfaceSecondary -> textSecondary
 *   onSurfaceTertiary  -> textTertiary   (YENİ — önceki sürümde yoktu)
 *   surfaceInverse     -> surfaceInverse (YENİ)
 *   onSurfaceInverse   -> onSurfaceInverse (YENİ)
 *   brandPrimary       -> primary
 *   border / success / error -> border / success / danger
 *
 * Yeni alanlar varsayılan değerli SONA eklendi: mevcut çağrılar derlenmeye devam eder.
 */
data class KizilkanPalette(
    val id: String,
    val displayName: String,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val primary: Color,
    val primarySoft: Color,
    val secondary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val focusRing: Color,
    val focusFill: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val textTertiary: Color = textSecondary,
    val surfaceInverse: Color = Color(0xFFFFFFFF),
    val onSurfaceInverse: Color = background
)

object KizilkanPalettes {
    val Netflix = KizilkanPalette(
        id = "netflix",
        displayName = "Netflix",
        background = Color(0xFF000000),
        surface = Color(0xFF141414),
        surfaceElevated = Color(0xFF262626),
        primary = Color(0xFFE50914),
        primarySoft = Color(0x33E50914),
        secondary = Color(0xFFB81D24),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFB3B3B3),
        border = Color(0xFF262626),
        // TV odağı: kırmızı düğme üstünde kırmızı çerçeve kaybolur -> beyaz çerçeve + kırmızı dolgu
        focusRing = Color(0xFFFFFFFF),
        focusFill = Color(0x40E50914),
        success = Color(0xFF2E7D32),
        warning = Color(0xFFF59E0B),
        danger = Color(0xFFD32F2F),
        textTertiary = Color(0xFF999999),
        surfaceInverse = Color(0xFFFFFFFF),
        onSurfaceInverse = Color(0xFF000000)
    )

    val TurkishFlag = KizilkanPalette(
        id = "turkish_flag",
        displayName = "Türk Bayrağı",
        background = Color(0xFF1A0205),
        surface = Color(0xFF2E040C),
        surfaceElevated = Color(0xFF4A0A16),
        primary = Color(0xFFE30A17),
        primarySoft = Color(0x38E30A17),
        secondary = Color(0xFFF2D8DC),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFE0B3B9),
        border = Color(0xFF4A0A16),
        focusRing = Color(0xFFFFFFFF),
        focusFill = Color(0x40E30A17),
        success = Color(0xFF2E7D32),
        warning = Color(0xFFFBBF24),
        danger = Color(0xFFFF4D4D),
        textTertiary = Color(0xFFF2D8DC),
        surfaceInverse = Color(0xFFFFFFFF),
        onSurfaceInverse = Color(0xFF1A0205)
    )

    val Modern = KizilkanPalette(
        id = "modern",
        displayName = "Modern",
        background = Color(0xFF121212),
        surface = Color(0xFF1E2024),
        surfaceElevated = Color(0xFF2A2E35),
        primary = Color(0xFF0A84FF),
        primarySoft = Color(0x330A84FF),
        secondary = Color(0xFFC8D0D8),
        textPrimary = Color(0xFFF5F5F5),
        textSecondary = Color(0xFFA0AAB5),
        border = Color(0xFF2A2E35),
        focusRing = Color(0xFF0A84FF),
        focusFill = Color(0x300A84FF),
        success = Color(0xFF32D74B),
        warning = Color(0xFFFFD60A),
        danger = Color(0xFFFF453A),
        textTertiary = Color(0xFFC8D0D8),
        surfaceInverse = Color(0xFFF5F5F5),
        onSurfaceInverse = Color(0xFF121212)
    )

    val VuIptv = KizilkanPalette(
        id = "vu_iptv",
        displayName = "Vu IPTV",
        background = Color(0xFF070D1F),
        surface = Color(0xFF0F1934),
        surfaceElevated = Color(0xFF1A2547),
        primary = Color(0xFFFF7A00),
        primarySoft = Color(0x33FF7A00),
        secondary = Color(0xFFB5C1DE),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFF8E9BB8),
        border = Color(0xFF1A2547),
        focusRing = Color(0xFFFF7A00),
        focusFill = Color(0x33FF7A00),
        success = Color(0xFF00C853),
        warning = Color(0xFFFACC15),
        danger = Color(0xFFFF3D00),
        textTertiary = Color(0xFFB5C1DE),
        surfaceInverse = Color(0xFFFFFFFF),
        onSurfaceInverse = Color(0xFF070D1F)
    )

    val all = listOf(Netflix, TurkishFlag, Modern, VuIptv)

    fun byId(id: String): KizilkanPalette = all.firstOrNull { it.id == id } ?: Netflix
}
