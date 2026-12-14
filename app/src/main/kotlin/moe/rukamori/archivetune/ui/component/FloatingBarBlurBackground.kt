/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import moe.rukamori.archivetune.ui.theme.LocalVisualEffects
import moe.rukamori.archivetune.ui.theme.VisualEffects

@OptIn(ExperimentalHazeApi::class)
@Composable
fun FloatingBarBlurBackground(
    hazeState: HazeState,
    isAcrylic: Boolean,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val surfaceColor = tint ?: if (pureBlack) Color(0xFF0A0B0F) else colorScheme.surfaceContainerHigh
    val isDark = pureBlack || colorScheme.surface.luminance() < 0.5f

    if (LocalVisualEffects.current == VisualEffects.Tonal) {
        Box(
            modifier =
                modifier.sonoraOpticalGlass(
                    shape = androidx.compose.ui.graphics.RectangleShape,
                    isDark = isDark,
                    baseFill = surfaceColor,
                    outlineColor = colorScheme.outline,
                    alpha = if (isAcrylic) 0.88f else 0.92f,
                    rimIntensity = 0f,
                ),
        )
        return
    }

    val hazeInput = remember(hazeState) { HazeInput.Sources(hazeState) }
    val blurStyle =
        remember(isAcrylic, surfaceColor) {
            HazeBlurStyle {
                backgroundColor(surfaceColor)
                // Tuned 12dp/7dp radius with zero noise for smooth mid-range GPU frame times
                blurRadius(if (isAcrylic) 14.dp else 8.dp)
                noiseFactor(0f)
                colorEffects(
                    listOf(
                        HazeColorEffect.tint(surfaceColor.copy(alpha = if (isAcrylic) 0.44f else 0.50f)),
                    ),
                )
                fallbackColorEffect(HazeColorEffect.tint(surfaceColor))
            }
        }
    Box(
        modifier =
            modifier.hazeBlur(
                input = hazeInput,
                style = blurStyle,
                performanceMode = HazePerformanceMode.Adaptive,
                expandLayerBounds = false,
            ),
    )
}
