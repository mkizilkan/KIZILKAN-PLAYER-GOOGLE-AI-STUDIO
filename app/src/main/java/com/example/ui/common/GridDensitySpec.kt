package com.example.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.prefs.PosterGridDensity
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface
import java.util.Locale

data class GridDensitySpec(
    val columns: Int,
    val cardAspectRatio: Float,
    val horizontalSpacing: Dp,
    val verticalSpacing: Dp,
    val titleMaxLines: Int,
    val isCompact: Boolean,
    val isUltraCompact: Boolean
)

/**
 * Computes responsive grid column count and visual density from the container's real
 * width/height (portrait phone, landscape phone, tablet, or TV Box) and the user's
 * selected [PosterGridDensity] (4 / 8 / 12 / 16 target items per screen).
 */
object GridDensityCalculator {

    fun calculate(
        availableWidthDp: Float,
        availableHeightDp: Float,
        density: PosterGridDensity,
        isTvMode: Boolean,
        isLiveCard: Boolean = false
    ): GridDensitySpec {
        val safeW = availableWidthDp.coerceAtLeast(280f)
        val safeH = availableHeightDp.coerceAtLeast(240f)
        val isLandscape = safeW > safeH || isTvMode
        val isLargeScreen = safeW >= 720f || isTvMode

        val columns = when {
            isLiveCard -> when (density) {
                PosterGridDensity.D4 -> if (isLargeScreen) 2 else if (isLandscape) 2 else 1
                PosterGridDensity.D8 -> if (isLargeScreen) 4 else if (isLandscape) 3 else 2
                PosterGridDensity.D12 -> if (isLargeScreen) 5 else if (isLandscape) 4 else 2
                PosterGridDensity.D16 -> if (isLargeScreen) 6 else if (isLandscape) 4 else 3
            }
            isLargeScreen -> when (density) {
                PosterGridDensity.D4 -> 4
                PosterGridDensity.D8 -> 5
                PosterGridDensity.D12 -> 6
                PosterGridDensity.D16 -> 8
            }
            isLandscape -> when (density) {
                PosterGridDensity.D4 -> 3
                PosterGridDensity.D8 -> 4
                PosterGridDensity.D12 -> 6
                PosterGridDensity.D16 -> 7
            }
            else -> when (density) {
                // Portrait phone: D4 -> 2 cols (~4 visible), D8 -> 3 cols (~6-9 visible),
                // D12 -> 4 cols (~12 visible), D16 -> 4 cols with tighter poster ratio (~16 visible)
                PosterGridDensity.D4 -> 2
                PosterGridDensity.D8 -> 3
                PosterGridDensity.D12 -> 4
                PosterGridDensity.D16 -> if (safeW >= 410f) 5 else 4
            }
        }.coerceAtLeast(1)

        val aspectRatio = when {
            isLiveCard -> when (density) {
                PosterGridDensity.D4 -> 16f / 9f
                PosterGridDensity.D8 -> 16f / 9f
                PosterGridDensity.D12 -> 16f / 10f
                PosterGridDensity.D16 -> 16f / 10f
            }
            density == PosterGridDensity.D16 && !isLandscape -> 0.78f
            else -> 2f / 3f
        }

        val hSpacing = when (density) {
            PosterGridDensity.D4 -> if (isTvMode) 14.dp else 12.dp
            PosterGridDensity.D8 -> if (isTvMode) 12.dp else 9.dp
            PosterGridDensity.D12 -> if (isTvMode) 10.dp else 7.dp
            PosterGridDensity.D16 -> if (isTvMode) 8.dp else 5.dp
        }
        val vSpacing = when (density) {
            PosterGridDensity.D4 -> if (isTvMode) 16.dp else 12.dp
            PosterGridDensity.D8 -> if (isTvMode) 12.dp else 10.dp
            PosterGridDensity.D12 -> if (isTvMode) 10.dp else 8.dp
            PosterGridDensity.D16 -> if (isTvMode) 8.dp else 6.dp
        }

        return GridDensitySpec(
            columns = columns,
            cardAspectRatio = aspectRatio,
            horizontalSpacing = hSpacing,
            verticalSpacing = vSpacing,
            titleMaxLines = if (density == PosterGridDensity.D12 || density == PosterGridDensity.D16) 1 else 2,
            isCompact = density == PosterGridDensity.D12 || density == PosterGridDensity.D16,
            isUltraCompact = density == PosterGridDensity.D16
        )
    }

    /** Formats large catalog counts onto a clean single line (e.g. 43095 -> "43.1K", 6132 -> "6.1K"). */
    fun formatCompactCount(count: Int): String {
        return when {
            count >= 100_000 -> String.format(Locale.US, "%.0fK", count / 1000f)
            count >= 1_000 -> {
                val k = count / 1000f
                val formatted = String.format(Locale.US, "%.1fK", k)
                formatted.replace(".0K", "K")
            }
            else -> count.toString()
        }
    }
}

@Composable
fun GridDensityQuickButton(
    density: PosterGridDensity,
    onSelect: (PosterGridDensity) -> Unit,
    isTv: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = LocalKizilkanPalette.current
    val nextDensity = density.next()
    val baseModifier = if (isTv) {
        modifier
            .tvFocusSurface(
                selected = false,
                baseBackground = palette.surfaceElevated,
                onClick = { onSelect(nextDensity) }
            )
            .testTag("tv_grid_density_btn")
    } else {
        modifier
            .clickable { onSelect(nextDensity) }
            .testTag("mobile_grid_density_btn")
    }

    Surface(
        color = palette.surfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f)),
        modifier = baseModifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.GridView,
                contentDescription = "Izgara Yoğunluğu: ${density.label}",
                tint = palette.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "${density.shortLabel}'lü",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
