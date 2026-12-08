package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

val LocalKizilkanPalette = compositionLocalOf { KizilkanPalettes.Netflix }
val LocalIsTvMode = compositionLocalOf { false }

/** ELITE RADIUS: sm=6, md=12, lg=20 */
private val KizilkanShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

/** Açık zeminde koyu, koyu zeminde beyaz yazı (okunabilirlik). */
private fun Color.readableOn(): Color =
    if (luminance() > 0.5f) Color(0xFF111111) else Color.White

@Composable
fun KizilkanTheme(
    themeId: String = "netflix",
    isTvMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = KizilkanPalettes.byId(themeId)

    // Material3 1.2+ kart/diyalog/menü/alt çubuk için surfaceContainer* rollerini kullanır.
    // Verilmezse varsayılan MOR-GRİ Material renkleri görünür (tema rengi değil).
    val colorScheme = darkColorScheme(
        primary = palette.primary,
        onPrimary = palette.primary.readableOn(),
        primaryContainer = palette.primarySoft.compositeOver(palette.surface),
        onPrimaryContainer = palette.textPrimary,
        inversePrimary = palette.primary,
        secondary = palette.secondary,
        onSecondary = palette.secondary.readableOn(),
        secondaryContainer = palette.surfaceElevated,
        onSecondaryContainer = palette.textPrimary,
        tertiary = palette.warning,
        onTertiary = palette.warning.readableOn(),
        tertiaryContainer = palette.surfaceElevated,
        onTertiaryContainer = palette.textPrimary,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.textSecondary,
        surfaceTint = Color.Transparent,
        inverseSurface = palette.surfaceInverse,
        inverseOnSurface = palette.onSurfaceInverse,
        error = palette.danger,
        onError = palette.danger.readableOn(),
        errorContainer = palette.danger.copy(alpha = 0.22f).compositeOver(palette.surface),
        onErrorContainer = palette.textPrimary,
        outline = palette.border,
        outlineVariant = palette.border,
        scrim = Color(0xCC000000),
        surfaceBright = palette.surfaceElevated,
        surfaceDim = palette.background,
        surfaceContainerLowest = palette.background,
        surfaceContainerLow = palette.surface,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surfaceElevated,
        surfaceContainerHighest = palette.surfaceElevated
    )

    CompositionLocalProvider(
        LocalKizilkanPalette provides palette,
        LocalIsTvMode provides isTvMode
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildKizilkanTypography(isTvMode),
            shapes = KizilkanShapes,
            content = content
        )
    }
}
