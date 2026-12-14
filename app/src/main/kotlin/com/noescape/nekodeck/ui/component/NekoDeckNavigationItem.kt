/*
 * NekoDeck Expressive Navigation Destination Pill.
 * Combines Material 3 Expressive spring physics with liquid glass highlight treatment.
 */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.noescape.nekodeck.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.ui.screens.Screens

@Composable
internal fun NekoDeckNavigationItem(
    screen: Screens,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val disableAnimations = LocalAnimationsDisabled.current
    val motionScheme = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val label = stringResource(screen.titleId)

    val corner by animateDpAsState(
        targetValue = if (selected) 20.dp else 28.dp,
        animationSpec = if (disableAnimations) snap() else motionScheme.fastSpatialSpec(),
        label = "nekodeckNavCorner",
    )
    val fill by animateColorAsState(
        targetValue =
            if (selected) {
                if (isDark) {
                    colorScheme.primaryContainer.copy(alpha = 0.72f)
                } else {
                    colorScheme.primaryContainer.copy(alpha = 0.88f)
                }
            } else {
                Color.Transparent
            },
        animationSpec = if (disableAnimations) snap() else motionScheme.fastEffectsSpec(),
        label = "nekodeckNavFill",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (selected) {
                colorScheme.onPrimaryContainer
            } else {
                colorScheme.onSurface.copy(alpha = 0.78f)
            },
        animationSpec = if (disableAnimations) snap() else motionScheme.fastEffectsSpec(),
        label = "nekodeckNavContent",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 0.96f,
        animationSpec = if (disableAnimations) snap() else motionScheme.fastSpatialSpec(),
        label = "nekodeckNavIconScale",
    )

    val pillShape = remember(corner) { NekoDeckContinuousShape(corner) }
    val activeSheen =
        remember(selected, isDark) {
            if (selected) {
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (isDark) 0.18f else 0.40f),
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = if (isDark) 0.08f else 0.03f),
                )
            } else {
                null
            }
        }

    Box(
        modifier =
            modifier
                .fillMaxHeight()
                .heightIn(min = 48.dp)
                .clip(pillShape)
                .background(fill, pillShape)
                .then(
                    if (activeSheen != null) {
                        Modifier
                            .background(activeSheen, pillShape)
                            .nekodeckGlassRim(shape = pillShape, width = 0.8.dp, intensity = 0.85f, forceLightRim = isDark)
                    } else {
                        Modifier
                    },
                ).selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(if (selected) screen.iconIdActive else screen.iconIdInactive),
                contentDescription = null,
                tint = contentColor,
                modifier =
                    Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        },
            )
            if (disableAnimations) {
                if (selected) {
                    Text(
                        text = label,
                        modifier = Modifier.padding(start = 7.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(motionScheme.fastEffectsSpec()) + expandHorizontally(motionScheme.fastSpatialSpec()),
                    exit = fadeOut(motionScheme.fastEffectsSpec()) + shrinkHorizontally(motionScheme.fastSpatialSpec()),
                ) {
                    Text(
                        text = label,
                        modifier = Modifier.padding(start = 7.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
