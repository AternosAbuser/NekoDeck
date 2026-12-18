/*
 * NekoDeck Liquid Glass Backdrop Renderer.
 * Adaptive 3-tier glass renderer:
 * - Tonal (Optical Glass): single-pass drawWithCache translucent fill + caustic sheen + specular rim (0 GPU capture cost).
 * - Frosted: lightweight Haze 2.0 blur (no noise) + specular rim.
 * - Refractive: rim-only Haze 2.0 refraction + caustic sheen + specular rim on flagship hardware.
 */
package com.noescape.nekodeck.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.hazeGlass
import com.noescape.nekodeck.ui.theme.LocalVisualEffects
import com.noescape.nekodeck.ui.theme.VisualEffects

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

    if (effects == VisualEffects.Tonal) {
        val baseFill =
            when {
                artworkGlass -> Color(0xFF131722)
                pureBlack -> Color(0xFF0C0E14)
                isDarkSurface -> colorScheme.surfaceContainerHigh
                else -> colorScheme.surfaceContainerLowest
            }
        Box(
            modifier =
                modifier.nekodeckOpticalGlass(
                    shape = shape,
                    isDark = isDarkSurface,
                    baseFill = baseFill,
                    outlineColor = colorScheme.outline,
                    alpha = if (artworkGlass) 0.80f else if (isDarkSurface) 0.86f else 0.88f,
                    rimIntensity = if (artworkGlass) 0.95f else 0.80f,
                ),
        )
        return
    }

    if (effects == VisualEffects.Frosted) {
        Box(modifier = modifier.clip(shape)) {
            FloatingBarBlurBackground(
                hazeState = hazeState,
                isAcrylic = true,
                pureBlack = pureBlack,
                modifier = Modifier.matchParentSize(),
                tint = surfaceColor,
                blurRadius = 16.dp,
                tintAlpha = 0.50f,
            )
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .drawWithCache {
                            val caustic =
                                Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = if (artworkGlass) 0.16f else if (isDarkSurface) 0.12f else 0.20f),
                                    0.40f to Color.Transparent,
                                    1f to Color.White.copy(alpha = if (artworkGlass) 0.05f else 0.03f),
                                )
                            onDrawBehind { drawRect(caustic) }
                        }.nekodeckGlassRim(
                            shape = shape,
                            isDark = isDarkSurface,
                            outlineColor = colorScheme.outline,
                            intensity = if (artworkGlass) 0.95f else 0.85f,
                        ),
            )
        }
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
                tint(surfaceColor.copy(alpha = 0.50f))
                optics(
                    refractionStrength = 0.50f,
                    refractionDisplacement = 3.dp,
                    blurRadius = 18.dp,
                    refractionProfile = RefractionProfile.Edge(6.dp),
                )
                contrast(0.02f)
                specularIntensity(if (artworkGlass) 0.80f else 0.58f)
                edgeShadow(Color.Black.copy(alpha = if (isDarkSurface) 0.14f else 0.06f))
                ambientResponse(if (artworkGlass) 0.26f else 0.20f)
            }
        }

    Box(
        modifier =
            modifier
                .hazeGlass(
                    input = hazeInput,
                    style = glassStyle,
                    performanceMode = HazePerformanceMode.Adaptive,
                    expandLayerBounds = false,
                ).drawWithCache {
                    val causticSheen =
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (artworkGlass) 0.16f else if (isDarkSurface) 0.11f else 0.20f),
                            0.38f to Color.Transparent,
                            1f to Color.White.copy(alpha = if (artworkGlass) 0.05f else 0.03f),
                        )
                    onDrawBehind {
                        drawRect(causticSheen)
                    }
                }.nekodeckGlassRim(
                    shape = shape,
                    isDark = isDarkSurface,
                    outlineColor = colorScheme.outline,
                    intensity = if (artworkGlass) 1.0f else 0.85f,
                ),
    )
}

@Composable
internal fun floatingGlassTextShadow(enabled: Boolean): Shadow? {
    if (!enabled) return null
    val density = LocalDensity.current
    return remember(density) {
        with(density) {
            Shadow(
                color = Color.Black.copy(alpha = 0.45f),
                offset = Offset(0f, 1.dp.toPx()),
                blurRadius = 2.dp.toPx(),
            )
        }
    }
}

@Composable
internal fun FloatingGlassIcon(
    painter: Painter,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    shadowEnabled: Boolean,
) {
    Box(modifier = modifier) {
        if (shadowEnabled) {
            Icon(
                painter = painter,
                contentDescription = null,
                tint = Color.Black.copy(alpha = tint.alpha * 0.35f),
                modifier = Modifier.matchParentSize().offset(y = 1.dp),
            )
        }
        Icon(painter = painter, contentDescription = contentDescription, tint = tint)
    }
}
