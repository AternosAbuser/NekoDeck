/*
 * NekoDeck Liquid Glass Rim & Optical Glass treatments.
 * Zero-allocation drawWithCache-backed specular rim and single-pass optical glass
 * surfaces that preserve NekoDeck's signature refraction aesthetic at 120fps.
 */
package com.noescape.nekodeck.ui.component

import android.graphics.Matrix as AndroidMatrix
import android.graphics.SweepGradient
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.ui.theme.LocalContourGlowEnabled
import com.noescape.nekodeck.ui.theme.LocalDevicePerformanceTier
import com.noescape.nekodeck.ui.theme.LocalPowerSaveMode
import com.noescape.nekodeck.ui.theme.SonoraMotion
import com.noescape.nekodeck.ui.theme.shouldAnimateContourGlow
import kotlinx.coroutines.launch

/**
 * Non-composable, drawWithCache-backed directional liquid-glass specular rim.
 * Caches both the Shape Outline and specular Brush across frames/scrolls.
 */
fun Modifier.nekodeckGlassRim(
    shape: Shape,
    isDark: Boolean,
    outlineColor: Color,
    width: Dp = 1.dp,
    intensity: Float = 1f,
): Modifier =
    drawWithCache {
        val strokePx = width.toPx().coerceAtLeast(1f)
        val outline = shape.createOutline(size, layoutDirection, this)
        val rimColor = Color.White
        val shadowRim = if (isDark) Color.White else outlineColor
        val clamped = intensity.coerceIn(0f, 1.25f)
        val topAlpha = ((if (isDark) 0.46f else 0.78f) * clamped).coerceIn(0f, 1f)
        val midAlpha = ((if (isDark) 0.09f else 0.18f) * clamped).coerceIn(0f, 1f)
        val lowAlpha = ((if (isDark) 0.03f else 0.06f) * clamped).coerceIn(0f, 1f)
        val bottomAlpha = ((if (isDark) 0.24f else 0.30f) * clamped).coerceIn(0f, 1f)
        val brush =
            Brush.linearGradient(
                0f to rimColor.copy(alpha = topAlpha),
                0.30f to rimColor.copy(alpha = midAlpha),
                0.68f to shadowRim.copy(alpha = lowAlpha),
                1f to shadowRim.copy(alpha = bottomAlpha),
            )
        val stroke = Stroke(width = strokePx)
        onDrawWithContent {
            drawContent()
            drawOutline(outline = outline, brush = brush, style = stroke)
        }
    }

/**
 * Directional liquid-glass specular rim without a second blur, capture layer,
 * or animation. Adapts highlight contrast automatically to light/dark themes.
 */
@Composable
fun Modifier.nekodeckGlassRim(
    shape: Shape,
    width: Dp = 1.dp,
    intensity: Float = 1f,
    forceLightRim: Boolean = true,
): Modifier {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = forceLightRim || colorScheme.surface.luminance() < 0.5f
    return nekodeckGlassRim(
        shape = shape,
        isDark = isDark,
        outlineColor = colorScheme.outline,
        width = width,
        intensity = intensity,
    )
}

/**
 * Single-pass Optical Glass surface for cards, chips, pills, and fallback docks:
 * combines translucent tonal fill, top caustic sheen, subtle bottom depth, and
 * directional specular rim in one cached draw pass with zero offscreen capture.
 */
fun Modifier.nekodeckOpticalGlass(
    shape: Shape,
    isDark: Boolean,
    baseFill: Color,
    outlineColor: Color,
    alpha: Float = 0.62f,
    rimIntensity: Float = 0.85f,
    rimWidth: Dp = 1.dp,
): Modifier =
    clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val fillBrush =
            Brush.verticalGradient(
                0f to baseFill.copy(alpha = (alpha + 0.16f).coerceAtMost(0.96f)),
                0.45f to baseFill.copy(alpha = alpha.coerceIn(0.15f, 0.94f)),
                1f to baseFill.copy(alpha = (alpha + 0.12f).coerceAtMost(0.95f)),
            )
        val causticBrush =
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (isDark) 0.15f else 0.48f),
                0.34f to Color.White.copy(alpha = if (isDark) 0.03f else 0.10f),
                0.70f to Color.Transparent,
                1f to Color.Black.copy(alpha = if (isDark) 0.14f else 0.03f),
            )
        val strokePx = rimWidth.toPx().coerceAtLeast(1f)
        val shadowRim = if (isDark) Color.White else outlineColor
        val clamped = rimIntensity.coerceIn(0f, 1.25f)
        val rimBrush =
            Brush.linearGradient(
                0f to Color.White.copy(alpha = ((if (isDark) 0.48f else 0.82f) * clamped).coerceIn(0f, 1f)),
                0.30f to Color.White.copy(alpha = ((if (isDark) 0.10f else 0.20f) * clamped).coerceIn(0f, 1f)),
                0.68f to shadowRim.copy(alpha = ((if (isDark) 0.03f else 0.06f) * clamped).coerceIn(0f, 1f)),
                1f to shadowRim.copy(alpha = ((if (isDark) 0.24f else 0.30f) * clamped).coerceIn(0f, 1f)),
            )
        val stroke = Stroke(width = strokePx)
        onDrawBehind {
            drawOutline(outline = outline, brush = fillBrush)
            drawOutline(outline = outline, brush = causticBrush)
            drawOutline(outline = outline, brush = rimBrush, style = stroke)
        }
    }

/**
 * Lightweight liquid-glass surface for cards, chips, and pills sitting over a
 * stable background: translucent tonal fill + top caustic sheen + directional rim,
 * with zero offscreen backdrop capture cost.
 */
@Composable
fun Modifier.nekodeckLightweightGlass(
    shape: Shape,
    tintColor: Color? = null,
    alpha: Float = 0.56f,
    rimIntensity: Float = 0.85f,
): Modifier {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val baseFill = tintColor ?: if (isDark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLowest
    return nekodeckOpticalGlass(
        shape = shape,
        isDark = isDark,
        baseFill = baseFill,
        outlineColor = colorScheme.outline,
        alpha = alpha,
        rimIntensity = rimIntensity,
    )
}

/**
 * ColorOS-inspired Contour Glow:
 * - Soft 1.25dp outline glow following [shape]
 * - Optional ~5s low-opacity edge shimmer (disabled in reduced motion, power-save, or low-tier)
 * - Optional radial touch glow from press point, fading out in the draw phase
 */
fun Modifier.contourGlow(
    shape: Shape,
    accentColor: Color? = null,
    shimmer: Boolean = true,
    touchGlow: Boolean = false,
    width: Dp = 1.25.dp,
    intensity: Float = 1f,
): Modifier = composed {
    val contourEnabled = LocalContourGlowEnabled.current
    if (!contourEnabled) {
        return@composed this
    }
    val animationsDisabled = LocalAnimationsDisabled.current
    val powerSaveMode = LocalPowerSaveMode.current
    val performanceTier = LocalDevicePerformanceTier.current
    val resolvedAccent = accentColor ?: MaterialTheme.colorScheme.primary

    val animateShimmer =
        shimmer &&
            shouldAnimateContourGlow(
                contourGlowEnabled = contourEnabled,
                animationsDisabled = animationsDisabled,
                powerSaveMode = powerSaveMode,
                tier = performanceTier,
            )

    val shimmerState: State<Float>? =
        if (animateShimmer) {
            val transition = rememberInfiniteTransition(label = "contourGlowShimmer")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation =
                            tween(
                                durationMillis = SonoraMotion.ContourShimmerDurationMs,
                                easing = LinearEasing,
                            ),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "contourGlowAngle",
            )
        } else {
            null
        }

    val animateTouch = touchGlow && !animationsDisabled
    val touchScope = if (animateTouch) rememberCoroutineScope() else null
    val touchAlpha = if (animateTouch) remember { Animatable(0f) } else null
    var touchOffset by remember { mutableStateOf(Offset.Unspecified) }

    val pointerModifier =
        if (animateTouch && touchScope != null && touchAlpha != null) {
            Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val downChange = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                        if (downChange != null) {
                            touchOffset = downChange.position
                            touchScope.launch {
                                touchAlpha.snapTo(1f)
                                touchAlpha.animateTo(0f, animationSpec = SonoraMotion.glowSpring())
                            }
                        }
                    }
                }
            }
        } else {
            Modifier
        }

    this
        .then(pointerModifier)
        .drawWithCache {
            val strokePx = width.toPx().coerceAtLeast(1f)
            val outline = shape.createOutline(size, layoutDirection, this)
            val clipOutlinePath = Path().apply { addOutline(outline) }
            val stroke = Stroke(width = strokePx)
            val clamped = intensity.coerceIn(0f, 1.5f)
            val staticBrush =
                Brush.linearGradient(
                    colors =
                        listOf(
                            resolvedAccent.copy(alpha = (0.34f * clamped).coerceIn(0f, 1f)),
                            resolvedAccent.copy(alpha = (0.14f * clamped).coerceIn(0f, 1f)),
                            resolvedAccent.copy(alpha = (0.28f * clamped).coerceIn(0f, 1f)),
                        ),
                )
            val shimmerMatrix = AndroidMatrix()
            val shimmerShader =
                SweepGradient(
                    size.width * 0.5f,
                    size.height * 0.5f,
                    intArrayOf(
                        resolvedAccent.copy(alpha = (0.14f * clamped).coerceIn(0f, 1f)).toArgb(),
                        resolvedAccent.copy(alpha = (0.56f * clamped).coerceIn(0f, 1f)).toArgb(),
                        resolvedAccent.copy(alpha = (0.14f * clamped).coerceIn(0f, 1f)).toArgb(),
                        resolvedAccent.copy(alpha = (0.14f * clamped).coerceIn(0f, 1f)).toArgb(),
                    ),
                    floatArrayOf(0f, 0.16f, 0.34f, 1f),
                )
            val shimmerBrush = ShaderBrush(shimmerShader)

            onDrawWithContent {
                drawContent()
                if (animateShimmer && shimmerState != null) {
                    shimmerMatrix.setRotate(shimmerState.value * 360f, size.width * 0.5f, size.height * 0.5f)
                    shimmerShader.setLocalMatrix(shimmerMatrix)
                    drawOutline(outline = outline, brush = shimmerBrush, style = stroke)
                } else {
                    drawOutline(outline = outline, brush = staticBrush, style = stroke)
                }
                if (touchAlpha != null && touchAlpha.value > 0.005f && touchOffset != Offset.Unspecified) {
                    val alpha = touchAlpha.value
                    val radius = size.maxDimension.coerceAtLeast(1f) * 0.65f
                    clipPath(clipOutlinePath) {
                        drawRect(
                            brush =
                                Brush.radialGradient(
                                    colors =
                                        listOf(
                                            resolvedAccent.copy(alpha = 0.34f * alpha),
                                            Color.Transparent,
                                        ),
                                    center = touchOffset,
                                    radius = radius,
                                ),
                        )
                    }
                }
            }
        }
}

@Composable
fun Modifier.floatingDockRimAndGlow(
    shape: Shape,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    raised: Boolean = false,
): Modifier =
    this
        .shadow(
            elevation = if (raised) 12.dp else 8.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.24f),
            spotColor = Color.Black.copy(alpha = 0.20f),
        ).clip(shape)
        .contourGlow(
            shape = shape,
            accentColor = accentColor,
            shimmer = true,
            width = 1.25.dp,
        )
