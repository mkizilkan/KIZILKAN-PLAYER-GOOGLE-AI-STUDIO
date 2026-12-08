package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalKizilkanPalette = compositionLocalOf { KizilkanPalettes.Netflix }
val LocalIsTvMode = compositionLocalOf { false }

private val KizilkanShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun KizilkanTheme(
    themeId: String = "netflix",
    isTvMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = KizilkanPalettes.byId(themeId)
    val colorScheme = darkColorScheme(
        primary = palette.primary,
        onPrimary = Color.White,
        primaryContainer = palette.primarySoft,
        onPrimaryContainer = Color.White,
        secondary = palette.secondary,
        onSecondary = Color.White,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.border,
        error = palette.danger,
        onError = Color.White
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
