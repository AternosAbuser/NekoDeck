/*
 * NekoDeck (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package com.noescape.nekodeck.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.noescape.nekodeck.LocalAnimationsDisabled
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private data class MarqueeWidths(val content: Int, val viewport: Int)

fun Modifier.fadingMarquee(
    iterations: Int = Int.MAX_VALUE,
    initialDelayMillis: Int = 1500,
    fadeWidth: Dp = 12.dp,
    enabled: Boolean = true,
): Modifier = composed {
    val animationsDisabled = LocalAnimationsDisabled.current
    if (!enabled || animationsDisabled || iterations <= 0) {
        return@composed this
    }
    val density = LocalDensity.current
    val edgeWidthPx = with(density) { fadeWidth.toPx() }
    val velocityPx = with(density) { 30.dp.toPx() }
    var widths by remember { mutableStateOf(MarqueeWidths(0, 0)) }
    val scroll = remember(widths) { Animatable(0f) }

    LaunchedEffect(scroll, iterations, initialDelayMillis, velocityPx) {
        if (widths.content > widths.viewport && widths.viewport > 0) {
            val travel = widths.content + widths.viewport / 3f
            val duration = (travel / velocityPx * 1000f).roundToInt().coerceAtLeast(1)
            repeat(iterations) { iteration ->
                delay(if (iteration == 0) initialDelayMillis.toLong() else 1_200L)
                scroll.animateTo(travel, tween(durationMillis = duration, easing = LinearEasing))
                scroll.snapTo(0f)
            }
        }
    }

    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            val viewport = size.width
            val contentWidth = widths.content
            if (contentWidth <= viewport || viewport <= 0f) {
                drawContent()
            } else {
                val distance = scroll.value
                val travel = contentWidth + viewport / 3f
                val rtl = layoutDirection == LayoutDirection.Rtl
                val direction = if (rtl) 1f else -1f
                clipRect {
                    translate(left = direction * distance) { this@drawWithContent.drawContent() }
                    if (distance > travel - viewport) {
                        translate(left = direction * (distance - travel)) { this@drawWithContent.drawContent() }
                    }
                }

                val fade = (edgeWidthPx / viewport).coerceIn(0f, 0.2f)
                if (fade > 0f) {
                    val leading = if (distance > 0f) Color.Transparent else Color.Black
                    drawRect(
                        brush =
                            Brush.horizontalGradient(
                                0f to if (rtl) Color.Transparent else leading,
                                fade to Color.Black,
                                1f - fade to Color.Black,
                                1f to if (rtl) leading else Color.Transparent,
                            ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
        }.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
            val width = placeable.width.coerceAtMost(constraints.maxWidth)
            widths = MarqueeWidths(placeable.width, width)
            layout(width, placeable.height) {
                placeable.placeRelative(0, 0)
            }
        }
}
