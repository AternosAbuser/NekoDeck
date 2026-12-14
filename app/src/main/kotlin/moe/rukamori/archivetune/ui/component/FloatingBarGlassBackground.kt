/*
 * Sonora Liquid Glass Backdrop Renderer.
 * Built on Haze 2.0 hazeGlass with tuned specular refraction, caustic sheen,
 * and automatic blur-disable / pure-black fallback.
 */
package moe.rukamori.archivetune.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import moe.rukamori.archivetune.ui.theme.LocalVisualEffects
import moe.rukamori.archivetune.ui.theme.VisualEffects

@OptIn(ExperimentalHazeApi::class)
@Composable
fun FloatingBarGlassBackground(
    hazeState: HazeState,
    shape: Shape,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
    artworkGlass: Boolean = false,
) {
    val effects = LocalVisualEffects.current
    val colorScheme = MaterialTheme.colorScheme
    val surfaceColor =
        when {
            artworkGlass -> Color(0xFF141824)
            pureBlack -> Color(0xFF0A0B0F)
            else -> colorScheme.surfaceContainerHigh
        }
    val isDarkSurface = artworkGlass || pureBlack || colorScheme.surface.luminance() < colorScheme.onSurface.luminance()

    if (effects == VisualEffects.Frosted) {
        FloatingBarBlurBackground(
            hazeState = hazeState,
            isAcrylic = true,
            pureBlack = pureBlack,
            modifier = modifier.clip(shape).sonoraGlassRim(shape, forceLightRim = isDarkSurface),
            tint = surfaceColor,
        )
        return
    }

    if (effects == VisualEffects.Tonal) {
        val fallbackFill =
            if (artworkGlass) {
                Color(0xFF141824).copy(alpha = 0.94f)
            } else if (pureBlack) {
                Color(0xFF0E1016).copy(alpha = 0.92f)
            } else {
                colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            }
        Box(
            modifier =
                modifier
                    .clip(shape)
                    .background(fallbackFill, shape)
                    .sonoraGlassRim(shape = shape, intensity = if (artworkGlass) 0.95f else 0.75f, forceLightRim = isDarkSurface),
        )
        return
    }

    val hazeInput = remember(hazeState) { HazeInput.Sources(hazeState) }
    val glassShape =
        remember(shape) {
            when (shape) {
                is RoundedCornerShape -> shape
                is CornerBasedShape ->
                    RoundedCornerShape(
                        topStart = shape.topStart,
                        topEnd = shape.topEnd,
                        bottomEnd = shape.bottomEnd,
                        bottomStart = shape.bottomStart,
                    )
                else -> RoundedCornerShape(28.dp)
            }
        }
    val glassStyle =
        remember(glassShape, surfaceColor, isDarkSurface, artworkGlass) {
            GlassStyle.clear.then {
                shape(glassShape)
                backgroundColor(surfaceColor)
                tint(
                    if (artworkGlass) {
                        Color.White.copy(alpha = 0.11f)
                    } else {
                        surfaceColor.copy(alpha = if (isDarkSurface) 0.28f else 0.22f)
                    },
                )
                whitePoint(if (isDarkSurface) -0.06f else 0.10f)
                contrast(0.04f)
                chromaMultiplier(if (artworkGlass) 1.22f else 1.16f)
                specularIntensity(if (artworkGlass) 0.85f else 0.62f)
                edgeShadow(Color.Black.copy(alpha = if (isDarkSurface) 0.14f else 0.06f))
                ambientResponse(if (artworkGlass) 0.28f else 0.22f)
            }
        }
    val causticSheen =
        remember(isDarkSurface, artworkGlass) {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (artworkGlass) 0.16f else if (isDarkSurface) 0.11f else 0.34f),
                0.38f to Color.Transparent,
                1f to Color.White.copy(alpha = if (artworkGlass) 0.05f else 0.03f),
            )
        }

    Box(
        modifier =
            modifier
                .hazeGlass(
                    input = hazeInput,
                    style = glassStyle,
                    performanceMode = HazePerformanceMode.Adaptive,
                    expandLayerBounds = false,
                ).background(brush = causticSheen, shape = shape)
                .sonoraGlassRim(
                    shape = shape,
                    intensity = if (artworkGlass) 1.0f else 0.85f,
                    forceLightRim = isDarkSurface,
                ),
    )
}
