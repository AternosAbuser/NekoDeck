/*
 * NekoDeck Listening Hub — Signature editorial hero card for HomeScreen.
 * Features time-aware greeting, cached harmonic wave motif, and optical glass rim.
 */
@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)

package com.noescape.nekodeck.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noescape.nekodeck.R
import java.util.Calendar

private val HeroHubShape =
    NekoDeckContinuousShape(
        topStart = 32.dp,
        topEnd = 32.dp,
        bottomEnd = 32.dp,
        bottomStart = 18.dp,
    )
private val HeroButtonShape = NekoDeckContinuousShape(18.dp)

@Composable
fun NekoDeckWelcome(
    onExplore: () -> Unit,
    onLibrary: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val greetingEyebrow =
        remember {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            when (hour) {
                in 5..11 -> "MORNING SESSION"
                in 12..16 -> "AFTERNOON MIX"
                in 17..21 -> "EVENING LISTENING"
                else -> "LATE NIGHT"
            }
        }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(HeroHubShape)
                .drawWithCache {
                    val baseGradient =
                        Brush.linearGradient(
                            0f to colors.primaryContainer.copy(alpha = if (isDark) 0.92f else 0.96f),
                            0.55f to colors.secondaryContainer.copy(alpha = if (isDark) 0.88f else 0.92f),
                            1f to colors.tertiaryContainer.copy(alpha = if (isDark) 0.90f else 0.94f),
                        )
                    val radialGlow =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    colors.primary.copy(alpha = if (isDark) 0.24f else 0.16f),
                                    Color.Transparent,
                                ),
                            center = Offset(size.width * 0.88f, size.height * 0.24f),
                            radius = size.maxDimension * 0.65f,
                        )
                    val glassSheen =
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (isDark) 0.14f else 0.45f),
                            0.42f to Color.Transparent,
                            1f to Color.Black.copy(alpha = if (isDark) 0.14f else 0.03f),
                        )
                    // Signature NekoDeck harmonic acoustic arcs
                    val waveColor = colors.onPrimaryContainer.copy(alpha = if (isDark) 0.11f else 0.09f)
                    val waveStroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    val wavePaths =
                        List(3) { idx ->
                            val yBase = size.height * (0.34f + idx * 0.16f)
                            val amp = (14f - idx * 3f).dp.toPx()
                            Path().apply {
                                moveTo(size.width * 0.50f, yBase)
                                cubicTo(
                                    size.width * 0.66f,
                                    yBase - amp,
                                    size.width * 0.80f,
                                    yBase + amp,
                                    size.width * 1.04f,
                                    yBase - amp * 0.35f,
                                )
                            }
                        }
                    onDrawBehind {
                        drawRect(baseGradient)
                        drawRect(radialGlow)
                        wavePaths.forEach { path ->
                            drawPath(path = path, color = waveColor, style = waveStroke)
                        }
                        drawRect(glassSheen)
                    }
                }.nekodeckGlassRim(
                    shape = HeroHubShape,
                    isDark = isDark,
                    outlineColor = colors.outline,
                    width = 1.dp,
                    intensity = 0.92f,
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_neko_mascot),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = greetingEyebrow,
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }

            Text(
                text = stringResource(R.string.nekodeck_home_title),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = colors.onPrimaryContainer,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Button(
                    onClick = onExplore,
                    shape = HeroButtonShape,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.explore_outlined),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.nekodeck_explore),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                FilledTonalButton(
                    onClick = onLibrary,
                    shape = HeroButtonShape,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.surface.copy(alpha = if (isDark) 0.46f else 0.76f),
                            contentColor = colors.onSurface,
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.library_outlined),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.nekodeck_library),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
