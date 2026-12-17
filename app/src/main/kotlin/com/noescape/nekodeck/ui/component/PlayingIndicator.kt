/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.noescape.nekodeck.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.R
import com.noescape.nekodeck.constants.ThumbnailCornerRadius
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun PlayingIndicator(
    color: Color,
    modifier: Modifier = Modifier,
    bars: Int = 3,
    barWidth: Dp = 4.dp,
    cornerRadius: Dp = ThumbnailCornerRadius,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val phaseState =
        if (animationsDisabled) {
            null
        } else {
            val transition = rememberInfiniteTransition(label = "nekodeckPlayingPulse")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 1050, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "nekodeckPulsePhase",
            )
        }

    val barCount = bars.coerceAtLeast(1)
    val gap = 4.dp
    val totalWidth = barWidth * barCount + gap * (barCount - 1)

    Spacer(
        modifier =
            modifier
                .width(totalWidth)
                .drawWithCache {
                    val bw = barWidth.toPx()
                    val gapPx = gap.toPx()
                    val cr = CornerRadius(cornerRadius.toPx())
                    onDrawBehind {
                        val phase = phaseState?.value ?: 0.9f
                        for (i in 0 until barCount) {
                            val freqOffset = i * 1.45f
                            val wave =
                                if (phaseState == null) {
                                    when (i % 3) {
                                        0 -> 0.55f
                                        1 -> 0.90f
                                        else -> 0.68f
                                    }
                                } else {
                                    (0.22f + 0.78f * (0.5f + 0.5f * sin(phase + freqOffset)))
                                }
                            val h = (size.height * wave).coerceAtLeast(bw)
                            val left = i * (bw + gapPx)
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(left, size.height - h),
                                size = Size(bw, h),
                                cornerRadius = cr,
                            )
                        }
                    }
                },
    )
}

@Composable
fun PlayingIndicatorBox(
    modifier: Modifier = Modifier,
    isActive: Boolean,
    playWhenReady: Boolean,
    color: Color = LocalContentColor.current,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    AnimatedVisibility(
        visible = isActive,
        enter = if (animationsDisabled) EnterTransition.None else fadeIn(tween(500)),
        exit = if (animationsDisabled) ExitTransition.None else fadeOut(tween(500)),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier,
        ) {
            if (playWhenReady) {
                PlayingIndicator(
                    color = color,
                    modifier = Modifier.height(22.dp),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.play),
                    contentDescription = null,
                    tint = color,
                )
            }
        }
    }
}
