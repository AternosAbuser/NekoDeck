/*
 * NekoDeck Floating Liquid Glass Navigation Dock.
 * Split capsule + detached Search orb with fluid spring-animated sliding glass lens.
 */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.noescape.nekodeck.ui.component

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.constants.NavigationBarBackgroundStyle
import com.noescape.nekodeck.constants.NavigationBarHeight
import com.noescape.nekodeck.constants.NavigationBarMaxWidth
import com.noescape.nekodeck.constants.NavigationBarMode
import com.noescape.nekodeck.ui.screens.Screens

@Composable
fun FloatingNavigationToolbar(
    items: List<Screens>,
    pureBlack: Boolean,
    backgroundStyle: NavigationBarBackgroundStyle,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    miniPlayerProximityProvider: () -> Float = { 0f },
    navigationBarMode: NavigationBarMode = NavigationBarMode.CONNECTED,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    onSearchItemDoubleClick: (() -> Unit)? = null,
) {
    val primaryTabs = remember(items) { items.filterNot { it == Screens.Search } }
    val hasSearch = remember(items) { Screens.Search in items }
    val pillShape = remember { NekoDeckContinuousShape(percent = 50) }
    val animationsDisabled = LocalAnimationsDisabled.current
    val motionScheme = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val isDark = pureBlack || colorScheme.surface.luminance() < 0.5f

    val selectedIndex = primaryTabs.indexOfFirst(isSelected)
    val crispSpring = remember { spring<Float>(dampingRatio = 0.88f, stiffness = 780f) }
    val lensPosition = animateFloatAsState(
        targetValue = selectedIndex.coerceAtLeast(0).toFloat(),
        animationSpec = if (animationsDisabled) snap() else crispSpring,
        label = "nekodeckDockLensPos",
    )
    val lensAlpha = animateFloatAsState(
        targetValue = if (selectedIndex >= 0) 1f else 0f,
        animationSpec = if (animationsDisabled) snap() else motionScheme.fastEffectsSpec(),
        label = "nekodeckDockLensAlpha",
    )

    val lensTopFill = if (isDark) Color.White.copy(alpha = 0.22f) else colorScheme.primary.copy(alpha = 0.16f)
    val lensBottomFill = if (isDark) Color.White.copy(alpha = 0.08f) else colorScheme.primary.copy(alpha = 0.06f)
    val lensRimTop = if (isDark) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.80f)
    val lensRimBottom = if (isDark) Color.White.copy(alpha = 0.12f) else colorScheme.primary.copy(alpha = 0.22f)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .widthIn(max = NavigationBarMaxWidth)
                    .fillMaxWidth()
                    .height(NavigationBarHeight)
                    .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (primaryTabs.isNotEmpty()) {
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .floatingDockRimAndGlow(pillShape, raised = isDark),
                ) {
                    NekoDeckDockSurface(
                        backgroundStyle = backgroundStyle,
                        hazeState = hazeState,
                        shape = pillShape,
                        pureBlack = pureBlack,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Row(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                                .drawWithCache {
                                    val count = primaryTabs.size.coerceAtLeast(1)
                                    val slotWidth = size.width / count
                                    val horizontalInset = 2.dp.toPx()
                                    val lensWidth = (slotWidth - horizontalInset * 2f).coerceAtLeast(0f)
                                    val lensHeight = size.height
                                    val cornerRadius = CornerRadius(lensHeight / 2f, lensHeight / 2f)
                                    val strokeWidth = 1.dp.toPx()
                                    val lensBrush =
                                        Brush.verticalGradient(
                                            0f to lensTopFill,
                                            1f to lensBottomFill,
                                        )
                                    val rimBrush =
                                        Brush.verticalGradient(
                                            0f to lensRimTop,
                                            1f to lensRimBottom,
                                        )
                                    onDrawBehind {
                                        val alpha = lensAlpha.value
                                        if (alpha > 0.01f && lensWidth > strokeWidth) {
                                            val clampedPos = lensPosition.value.coerceIn(0f, (count - 1).toFloat())
                                            val left =
                                                (
                                                    if (layoutDirection == LayoutDirection.Ltr) {
                                                        clampedPos * slotWidth
                                                    } else {
                                                        size.width - (clampedPos + 1f) * slotWidth
                                                    }
                                                ) + horizontalInset
                                            drawRoundRect(
                                                brush = lensBrush,
                                                topLeft = Offset(left, 0f),
                                                size = Size(lensWidth, lensHeight),
                                                cornerRadius = cornerRadius,
                                                alpha = alpha,
                                            )
                                            drawRoundRect(
                                                brush = rimBrush,
                                                topLeft = Offset(left + strokeWidth / 2f, strokeWidth / 2f),
                                                size = Size(lensWidth - strokeWidth, lensHeight - strokeWidth),
                                                cornerRadius = cornerRadius,
                                                style = Stroke(width = strokeWidth),
                                                alpha = alpha,
                                            )
                                        }
                                    }
                                },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        primaryTabs.forEach { screen ->
                            key(screen.route) {
                                val selected = isSelected(screen)
                                val onClick =
                                    rememberNavigationItemClick(
                                        screen = screen,
                                        selected = selected,
                                        onItemClick = onItemClick,
                                        onSearchItemDoubleClick = onSearchItemDoubleClick,
                                    )
                                NekoDeckDockTab(
                                    screen = screen,
                                    selected = selected,
                                    isDark = isDark,
                                    glassBackground = backgroundStyle == NavigationBarBackgroundStyle.GLASS,
                                    onClick = onClick,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                    }
                }
            }

            if (hasSearch) {
                val searchSelected = isSelected(Screens.Search)
                val onSearchClick =
                    rememberNavigationItemClick(
                        screen = Screens.Search,
                        selected = searchSelected,
                        onItemClick = onItemClick,
                        onSearchItemDoubleClick = onSearchItemDoubleClick,
                    )
                val searchScale by animateFloatAsState(
                    targetValue = if (searchSelected) 1.06f else 1f,
                    animationSpec = if (animationsDisabled) snap() else motionScheme.fastSpatialSpec(),
                    label = "nekodeckSearchOrbScale",
                )
                val searchTint by animateColorAsState(
                    targetValue =
                        if (searchSelected) {
                            colorScheme.primary
                        } else if (isDark) {
                            Color.White.copy(alpha = 0.88f)
                        } else {
                            colorScheme.onSurface.copy(alpha = 0.84f)
                        },
                    animationSpec = if (animationsDisabled) snap() else motionScheme.fastEffectsSpec(),
                    label = "nekodeckSearchOrbTint",
                )
                val searchTitle = stringResource(Screens.Search.titleId)

                Box(
                    modifier =
                        Modifier
                            .size(NavigationBarHeight)
                            .floatingDockRimAndGlow(pillShape, raised = isDark)
                            .then(
                                if (searchSelected) {
                                    Modifier.contourGlow(shape = pillShape, shimmer = false)
                                } else {
                                    Modifier
                                },
                            )
                            .selectable(selected = searchSelected, role = Role.Tab, onClick = onSearchClick)
                            .semantics { contentDescription = searchTitle },
                    contentAlignment = Alignment.Center,
                ) {
                    NekoDeckDockSurface(
                        backgroundStyle = backgroundStyle,
                        hazeState = hazeState,
                        shape = pillShape,
                        pureBlack = pureBlack,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (searchSelected) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(5.dp)
                                    .clip(pillShape)
                                    .background(colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.14f)),
                        )
                    }
                    FloatingGlassIcon(
                        shadowEnabled = backgroundStyle == NavigationBarBackgroundStyle.GLASS,
                        painter = painterResource(if (searchSelected) Screens.Search.iconIdActive else Screens.Search.iconIdInactive),
                        contentDescription = null,
                        tint = searchTint,
                        modifier =
                            Modifier
                                .size(24.dp)
                                .graphicsLayer {
                                    scaleX = searchScale
                                    scaleY = searchScale
                                },
                    )
                }
            }
        }
    }
}

internal fun Modifier.floatingSurface(shape: androidx.compose.ui.graphics.Shape, raised: Boolean): Modifier =
    shadow(
        elevation = if (raised) 12.dp else 8.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.24f),
        spotColor = Color.Black.copy(alpha = 0.20f),
    ).clip(shape)

@Composable
private fun NekoDeckDockSurface(
    backgroundStyle: NavigationBarBackgroundStyle,
    hazeState: HazeState,
    shape: NekoDeckContinuousShape,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
) {
    when (backgroundStyle) {
        NavigationBarBackgroundStyle.GLASS -> {
            FloatingBarGlassBackground(
                hazeState = hazeState,
                shape = shape,
                pureBlack = pureBlack,
                modifier = modifier,
            )
        }

        NavigationBarBackgroundStyle.BLUR,
        NavigationBarBackgroundStyle.ACRYLIC,
        -> {
            FloatingBarBlurBackground(
                hazeState = hazeState,
                isAcrylic = backgroundStyle == NavigationBarBackgroundStyle.ACRYLIC,
                pureBlack = pureBlack,
                modifier = modifier,
            )
        }

        NavigationBarBackgroundStyle.THEME -> {
            Box(
                modifier =
                    modifier
                        .background(
                            color = if (pureBlack) Color(0xFF0E1016) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = shape,
                        ).nekodeckGlassRim(shape = shape, intensity = 0.55f),
            )
        }
    }
}

@Composable
private fun NekoDeckDockTab(
    screen: Screens,
    selected: Boolean,
    isDark: Boolean,
    glassBackground: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    val motionScheme = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val label = stringResource(screen.titleId)

    val tint by animateColorAsState(
        targetValue =
            if (selected) {
                if (isDark) Color.White else colorScheme.primary
            } else {
                if (isDark) Color.White.copy(alpha = 0.62f) else colorScheme.onSurface.copy(alpha = 0.62f)
            },
        animationSpec = if (animationsDisabled) snap() else motionScheme.fastEffectsSpec(),
        label = "nekodeckDockTabTint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.05f else 0.96f,
        animationSpec = if (animationsDisabled) snap() else com.noescape.nekodeck.ui.theme.SonoraMotion.buttonSpring(),
        label = "nekodeckDockTabScale",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val tabShape = remember { NekoDeckContinuousShape(percent = 50) }

    Column(
        modifier =
            modifier
                .then(
                    if (selected) {
                        Modifier.contourGlow(shape = tabShape, shimmer = false)
                    } else {
                        Modifier
                    },
                )
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Tab,
                    onClick = onClick,
                ).semantics { contentDescription = label }
                .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        FloatingGlassIcon(
            shadowEnabled = glassBackground,
            painter = painterResource(if (selected) screen.iconIdActive else screen.iconIdInactive),
            contentDescription = null,
            tint = tint,
            modifier =
                Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    },
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(shadow = floatingGlassTextShadow(glassBackground)),
            color = tint,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun rememberNavigationItemClick(
    screen: Screens,
    selected: Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    onSearchItemDoubleClick: (() -> Unit)?,
): () -> Unit {
    val lastClickTime = remember(screen) { mutableLongStateOf(0L) }
    val onDoubleClick = if (screen == Screens.Search) onSearchItemDoubleClick else null
    return remember(screen, selected, onItemClick, onDoubleClick) {
        {
            val currentTime = SystemClock.uptimeMillis()
            val isDoubleClick =
                onDoubleClick != null &&
                    lastClickTime.longValue != 0L &&
                    currentTime - lastClickTime.longValue <= ViewConfiguration.getDoubleTapTimeout()
            lastClickTime.longValue = if (isDoubleClick) 0L else currentTime
            if (isDoubleClick) {
                onDoubleClick?.invoke()
                Unit
            } else {
                onItemClick(screen, selected)
            }
        }
    }
}
