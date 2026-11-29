/*
 * Sonora Listening Hub — Expressive Material 3 + Liquid Glass hero card for HomeScreen.
 */
@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.component

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.R
import java.util.Calendar

/** Sonora's expressive listening hub with liquid-glass depth and time-aware greeting. */
@Composable
fun SonoraWelcome(
    onExplore: () -> Unit,
    onLibrary: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val hubShape =
        remember {
            SonoraContinuousShape(
                topStart = 36.dp,
                topEnd = 36.dp,
                bottomEnd = 36.dp,
                bottomStart = 18.dp,
            )
        }
    val badgeShape = remember { SonoraContinuousShape(percent = 50) }
    val buttonShape = remember { SonoraContinuousShape(20.dp) }
    val greeting = remember { sonoraTimeGreeting() }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(hubShape)
                .drawWithCache {
                    val baseGradient =
                        Brush.linearGradient(
                            0f to colors.primaryContainer,
                            0.55f to colors.secondaryContainer.copy(alpha = 0.86f),
                            1f to colors.tertiaryContainer.copy(alpha = 0.92f),
                        )
                    val topAurora =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    colors.primary.copy(alpha = if (isDark) 0.34f else 0.22f),
                                    Color.Transparent,
                                ),
                            center = Offset(size.width * 0.86f, size.height * 0.14f),
                            radius = size.width * 0.72f,
                        )
                    val glassSheen =
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (isDark) 0.14f else 0.42f),
                            0.42f to Color.Transparent,
                            1f to Color.Black.copy(alpha = if (isDark) 0.12f else 0.03f),
                        )
                    onDrawBehind {
                        drawRect(baseGradient)
                        drawRect(topAurora)
                        drawRect(glassSheen)
                    }
                }.sonoraGlassRim(shape = hubShape, width = 1.dp, intensity = 0.9f, forceLightRim = isDark),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .sonoraLightweightGlass(
                                shape = badgeShape,
                                tintColor = colors.surface,
                                alpha = if (isDark) 0.34f else 0.62f,
                                rimIntensity = 0.75f,
                            ).padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sonora_identity),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                }
            }

            Text(
                text = greeting,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onPrimaryContainer,
            )

            Text(
                text = stringResource(R.string.sonora_welcome_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onPrimaryContainer.copy(alpha = 0.84f),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Button(
                    onClick = onExplore,
                    shape = buttonShape,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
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
                        text = stringResource(R.string.sonora_explore),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                FilledTonalButton(
                    onClick = onLibrary,
                    shape = buttonShape,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.surface.copy(alpha = if (isDark) 0.44f else 0.72f),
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
                        text = stringResource(R.string.sonora_library),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun sonoraTimeGreeting(): String =
    when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Late night listening"
    }
