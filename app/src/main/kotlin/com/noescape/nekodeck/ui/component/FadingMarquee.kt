/*
 * NekoDeck (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package com.noescape.nekodeck.ui.component

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.noescape.nekodeck.LocalAnimationsDisabled

fun Modifier.fadingMarquee(
    iterations: Int = Int.MAX_VALUE,
    initialDelayMillis: Int = 1500,
    fadeWidth: Dp = 12.dp,
    enabled: Boolean = true,
): Modifier = composed {
    val animationsDisabled = LocalAnimationsDisabled.current
    if (!enabled || animationsDisabled) {
        return@composed this
    }
    val edgeWidthPx = with(LocalDensity.current) { fadeWidth.toPx() }
    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val w = size.width
            val fade = edgeWidthPx.coerceAtMost(w * 0.2f)
            if (fade > 0f && w > 0f) {
                val leftFraction = (fade / w).coerceIn(0f, 0.4f)
                val rightFraction = (1f - leftFraction).coerceIn(0.6f, 1f)
                drawRect(
                    brush =
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            leftFraction to Color.Black,
                            rightFraction to Color.Black,
                            1f to Color.Transparent,
                        ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }.basicMarquee(
            iterations = iterations,
            spacing = MarqueeSpacing.fractionOfContainer(1f / 3f),
            initialDelayMillis = initialDelayMillis,
        )
}
