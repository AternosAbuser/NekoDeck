/*
 * Sonora Liquid Glass Rim & Lightweight Glass treatments.
 * Directional rim treatment adapted from BitChord's lightweightLiquidGlass /
 * liquidGlassRim integration (kushagrasinghx/BitChord, GPL-3.0).
 * BitChord credits Echo-Music (GPL-3.0) and Kyant0/backdrop (Apache-2.0).
 */
package moe.rukamori.archivetune.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Directional liquid-glass specular rim without a second blur, capture layer,
 * or animation. Adapts highlight contrast automatically to light/dark themes.
 */
@Composable
fun Modifier.sonoraGlassRim(
    shape: Shape,
    width: Dp = 1.dp,
    intensity: Float = 1f,
    forceLightRim: Boolean = true,
): Modifier {
    val isDark = forceLightRim || MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val rimColor = if (isDark) Color.White else Color.White
    val shadowRim = if (isDark) Color.White else MaterialTheme.colorScheme.outline
    val brush = remember(isDark, intensity, shadowRim) {
        val topAlpha = (if (isDark) 0.42f else 0.72f) * intensity
        val midAlpha = (if (isDark) 0.06f else 0.14f) * intensity
        val lowAlpha = (if (isDark) 0.02f else 0.05f) * intensity
        val bottomAlpha = (if (isDark) 0.22f else 0.28f) * intensity
        Brush.linearGradient(
            0f to rimColor.copy(alpha = topAlpha.coerceIn(0f, 1f)),
            0.32f to rimColor.copy(alpha = midAlpha.coerceIn(0f, 1f)),
            0.68f to shadowRim.copy(alpha = lowAlpha.coerceIn(0f, 1f)),
            1f to shadowRim.copy(alpha = bottomAlpha.coerceIn(0f, 1f)),
        )
    }
    return border(width = width, brush = brush, shape = shape)
}

/**
 * Lightweight liquid-glass surface for cards, chips, and pills sitting over a
 * stable background: translucent tonal fill + top caustic sheen + directional rim,
 * with zero offscreen backdrop capture cost.
 */
@Composable
fun Modifier.sonoraLightweightGlass(
    shape: Shape,
    tintColor: Color? = null,
    alpha: Float = 0.56f,
    rimIntensity: Float = 0.85f,
): Modifier {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val baseFill = tintColor ?: if (isDark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLowest
    val sheenBrush = remember(isDark, baseFill, alpha) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (isDark) 0.11f else 0.42f),
            0.35f to baseFill.copy(alpha = alpha),
            1f to baseFill.copy(alpha = (alpha + 0.12f).coerceAtMost(0.92f)),
        )
    }
    return clip(shape)
        .background(brush = sheenBrush, shape = shape)
        .sonoraGlassRim(shape = shape, intensity = rimIntensity, forceLightRim = isDark)
}
