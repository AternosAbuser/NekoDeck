/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.noescape.nekodeck.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.R
import com.noescape.nekodeck.constants.EnableHapticFeedbackKey
import com.noescape.nekodeck.constants.MiniPlayerHeight
import com.noescape.nekodeck.constants.NavigationBarHorizontalPadding
import com.noescape.nekodeck.extensions.togglePlayPause
import com.noescape.nekodeck.models.MediaMetadata
import com.noescape.nekodeck.playback.PlayerConnection
import com.noescape.nekodeck.together.isConnectedToSession
import com.noescape.nekodeck.ui.component.NekoDeckContinuousShape
import com.noescape.nekodeck.ui.component.FloatingGlassIcon
import com.noescape.nekodeck.ui.component.fadingMarquee
import com.noescape.nekodeck.ui.component.floatingGlassTextShadow
import com.noescape.nekodeck.ui.component.nekodeckGlassRim
import com.noescape.nekodeck.utils.rememberLowDataModeActive
import com.noescape.nekodeck.utils.rememberPreference
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

private val MiniPlayerTransportButtonSpacing = 4.dp

@Immutable
data class MiniPlayerContentColors(
    val title: Color,
    val secondary: Color,
    val progress: Color,
    val progressTrack: Color,
    val artworkContainer: Color,
    val artworkBorder: Color,
    val primaryButtonContainer: Color,
    val primaryButtonIcon: Color,
    val secondaryButtonContainer: Color,
    val buttonIcon: Color,
    val disabledButtonIcon: Color,
    val togetherContainer: Color,
    val togetherContent: Color,
)

@Composable
fun SwipeableMiniPlayerBox(
    modifier: Modifier = Modifier,
    contentMaxWidth: Dp? = null,
    swipeSensitivity: Float,
    swipeThumbnail: Boolean,
    playerConnection: PlayerConnection,
    layoutDirection: LayoutDirection,
    coroutineScope: CoroutineScope,
    pureBlack: Boolean = false,
    useLegacyBackground: Boolean = false,
    content: @Composable (Float) -> Unit,
) {
    val offsetXAnimatable = remember { Animatable(0f) }
    var dragStartTime by remember { mutableStateOf(0L) }
    var totalDragDistance by remember { mutableFloatStateOf(0f) }

    val view = LocalView.current
    val (enableHapticFeedback) = rememberPreference(EnableHapticFeedbackKey, true)

    val animationSpec =
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        )

    fun calculateAutoSwipeThreshold(swipeSensitivity: Float): Int =
        (600 / (1f + kotlin.math.exp(-(-11.44748 * swipeSensitivity + 9.04945)))).roundToInt()
    val autoSwipeThreshold = calculateAutoSwipeThreshold(swipeSensitivity)
    val containerMaxWidth =
        if (useLegacyBackground) {
            null
        } else {
            contentMaxWidth?.let {
                it + NavigationBarHorizontalPadding + NavigationBarHorizontalPadding
            }
        }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(MiniPlayerHeight)
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .let { baseModifier ->
                        if (containerMaxWidth == null) {
                            baseModifier.fillMaxWidth()
                        } else {
                            baseModifier
                                .widthIn(max = containerMaxWidth)
                                .fillMaxWidth()
                        }
                    }.height(MiniPlayerHeight)
                    .let { baseModifier ->
                        if (useLegacyBackground) {
                            baseModifier.background(
                                if (pureBlack) {
                                    Color.Black
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                            )
                        } else {
                            baseModifier.padding(horizontal = NavigationBarHorizontalPadding)
                        }
                    }.let { baseModifier ->
                        if (swipeThumbnail) {
                            baseModifier.pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        dragStartTime = System.currentTimeMillis()
                                        totalDragDistance = 0f
                                    },
                                    onDragCancel = {
                                        coroutineScope.launch {
                                            offsetXAnimatable.animateTo(
                                                targetValue = 0f,
                                                animationSpec = animationSpec,
                                            )
                                        }
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        val adjustedDragAmount =
                                            if (layoutDirection == LayoutDirection.Rtl) -dragAmount else dragAmount
                                        val canSkipPrevious = playerConnection.player.previousMediaItemIndex != -1
                                        val canSkipNext = playerConnection.player.nextMediaItemIndex != -1
                                        val allowLeft = adjustedDragAmount < 0 && canSkipNext
                                        val allowRight = adjustedDragAmount > 0 && canSkipPrevious
                                        if (allowLeft || allowRight) {
                                            totalDragDistance += kotlin.math.abs(adjustedDragAmount)
                                            coroutineScope.launch {
                                                offsetXAnimatable.snapTo(offsetXAnimatable.value + adjustedDragAmount)
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        val dragDuration = System.currentTimeMillis() - dragStartTime
                                        val velocity = if (dragDuration > 0) totalDragDistance / dragDuration else 0f
                                        val currentOffset = offsetXAnimatable.value

                                        val minDistanceThreshold = 50f
                                        val velocityThreshold = (swipeSensitivity * -8.25f) + 8.5f

                                        val shouldChangeSong =
                                            (
                                                kotlin.math.abs(currentOffset) > minDistanceThreshold &&
                                                    velocity > velocityThreshold
                                            ) || (kotlin.math.abs(currentOffset) > autoSwipeThreshold)

                                        if (shouldChangeSong) {
                                            val isRightSwipe = currentOffset > 0
                                            val canSkipPrevious = playerConnection.player.previousMediaItemIndex != -1
                                            val canSkipNext = playerConnection.player.nextMediaItemIndex != -1

                                            if (isRightSwipe && canSkipPrevious) {
                                                if (enableHapticFeedback) {
                                                    view.performHapticFeedback(
                                                        android.view.HapticFeedbackConstants.CONTEXT_CLICK,
                                                        android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                                                    )
                                                }
                                                playerConnection.player.seekToPreviousMediaItem()
                                            } else if (!isRightSwipe && canSkipNext) {
                                                if (enableHapticFeedback) {
                                                    view.performHapticFeedback(
                                                        android.view.HapticFeedbackConstants.CONTEXT_CLICK,
                                                        android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                                                    )
                                                }
                                                playerConnection.player.seekToNext()
                                            }
                                        }

                                        coroutineScope.launch {
                                            offsetXAnimatable.animateTo(
                                                targetValue = 0f,
                                                animationSpec = animationSpec,
                                            )
                                        }
                                    },
                                )
                            }
                        } else {
                            baseModifier
                        }
                    },
        ) {
            content(offsetXAnimatable.value)

            if (offsetXAnimatable.value.absoluteValue > 50f) {
                Box(
                    modifier =
                        Modifier
                            .align(if (offsetXAnimatable.value > 0) Alignment.CenterStart else Alignment.CenterEnd)
                            .padding(horizontal = 16.dp),
                ) {
                    Icon(
                        painter =
                            painterResource(
                                if (offsetXAnimatable.value > 0) R.drawable.skip_previous else R.drawable.skip_next,
                            ),
                        contentDescription = null,
                        tint =
                            MaterialTheme.colorScheme.primary.copy(
                                alpha = (offsetXAnimatable.value.absoluteValue / autoSwipeThreshold).coerceIn(0f, 1f),
                            ),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun RowScope.MiniPlayerInfo(
    mediaMetadata: MediaMetadata,
    colors: MiniPlayerContentColors,
    glassBackground: Boolean,
) {
    val animationsDisabled = LocalAnimationsDisabled.current
    Column(
        modifier =
            Modifier
                .weight(1f)
                .padding(start = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        AnimatedContent(
            targetState = mediaMetadata.title,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = {
                if (animationsDisabled) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn() togetherWith fadeOut()
                }
            },
            label = "title",
        ) { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized.copy(shadow = floatingGlassTextShadow(glassBackground)),
                color = colors.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fadingMarquee(),
            )
        }

        AnimatedContent(
            targetState = mediaMetadata.artists,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = {
                if (animationsDisabled) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn() togetherWith fadeOut()
                }
            },
            label = "artist",
        ) { artists ->
            Text(
                text = artists.joinToString { it.name },
                style = MaterialTheme.typography.bodySmall.copy(shadow = floatingGlassTextShadow(glassBackground)),
                color = colors.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fadingMarquee(),
            )
        }
    }
}

@Composable
private fun MiniPlayerArtwork(
    mediaMetadata: MediaMetadata?,
    progress: () -> Float,
    isLoading: Boolean,
    isPlaying: Boolean,
    colors: MiniPlayerContentColors,
    modifier: Modifier = Modifier,
) {
    val coverTransition = LocalPlayerCoverTransition.current
    val coverRadius = if (coverTransition != null) MiniSharedCoverRadius else 14.dp
    val artworkShape = remember(coverRadius) { NekoDeckContinuousShape(coverRadius) }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(48.dp)
                .then(coverTransition?.miniArtworkModifier ?: Modifier)
                .clip(artworkShape)
                .background(colors.artworkContainer, artworkShape)
                .nekodeckGlassRim(shape = artworkShape, width = 1.dp, intensity = 0.9f),
    ) {
        val baseThumbnailUrl = mediaMetadata?.thumbnailUrl
        if (baseThumbnailUrl != null) {
            val thumbnailSwapState =
                rememberThumbnailSwapState(
                    videoId = mediaMetadata.id,
                    ytmUrl = baseThumbnailUrl,
                    lowDataMode = rememberLowDataModeActive(),
                    isMusicVideo = mediaMetadata.isMusicVideo,
                )
            AsyncImage(
                model = thumbnailSwapState.displayUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.about_splash),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
        }
        if (isLoading) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    color = colors.progress,
                    trackColor = colors.progressTrack,
                )
            }
        } else if (isPlaying) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                com.noescape.nekodeck.ui.component.PlayingIndicator(
                    color = Color.White,
                    bars = 3,
                    barWidth = 2.dp,
                    modifier = Modifier.height(9.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerTransportButton(
    iconResId: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = false,
    colors: MiniPlayerContentColors,
    glassBackground: Boolean,
) {
    val view = LocalView.current
    val (enableHapticFeedback) = rememberPreference(EnableHapticFeedbackKey, true)

    val buttonColors =
        IconButtonDefaults.iconButtonColors(
            containerColor = Color.Transparent,
            contentColor = if (isPrimary) colors.title else colors.buttonIcon,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = colors.disabledButtonIcon,
        )
    val handleClick =
        remember(enableHapticFeedback, onClick, view) {
            {
                if (enableHapticFeedback) {
                    view.performHapticFeedback(
                        android.view.HapticFeedbackConstants.CONTEXT_CLICK,
                        android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                    )
                }
                onClick()
            }
        }
    IconButton(
        onClick = handleClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier.size(48.dp),
        enabled = enabled,
        colors = buttonColors,
    ) {
        FloatingGlassIcon(
            painter = painterResource(iconResId),
            contentDescription = contentDescription,
            tint = androidx.compose.material3.LocalContentColor.current,
            modifier = Modifier.size(if (isPrimary) 24.dp else 22.dp),
            shadowEnabled = glassBackground,
        )
    }
}

@Composable
private fun MiniPlayerTransportControls(
    isPlaying: Boolean,
    playbackState: Int,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    playerConnection: PlayerConnection,
    colors: MiniPlayerContentColors,
    glassBackground: Boolean,
) {
    val onNext = remember(playerConnection) { { playerConnection.seekToNext() } }
    val onPlayPause =
        remember(playbackState, playerConnection) {
            {
                if (playbackState == Player.STATE_ENDED) {
                    playerConnection.player.seekTo(0, 0)
                    playerConnection.player.playWhenReady = true
                } else {
                    playerConnection.player.togglePlayPause()
                }
            }
        }

    Row(
        horizontalArrangement = Arrangement.spacedBy(MiniPlayerTransportButtonSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniPlayerTransportButton(
            iconResId =
                when {
                    playbackState == Player.STATE_ENDED -> R.drawable.replay
                    isPlaying -> R.drawable.pause
                    else -> R.drawable.play
                },
            contentDescription =
                stringResource(
                    if (playbackState == Player.STATE_ENDED || !isPlaying) R.string.play else R.string.widget_pause,
                ),
            onClick = onPlayPause,
            isPrimary = true,
            colors = colors,
            glassBackground = glassBackground,
        )

        MiniPlayerTransportButton(
            iconResId = R.drawable.skip_next,
            contentDescription = stringResource(R.string.next),
            onClick = onNext,
            enabled = canSkipNext,
            colors = colors,
            glassBackground = glassBackground,
        )
    }
}

@Composable
fun NewMiniPlayerContent(
    position: Long,
    duration: Long,
    playerConnection: PlayerConnection,
    colors: MiniPlayerContentColors,
    glassBackground: Boolean,
) {
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val playbackState by playerConnection.playbackState.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val togetherSessionState by playerConnection.service.togetherSessionState.collectAsStateWithLifecycle()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsStateWithLifecycle()
    val canSkipNext by playerConnection.canSkipNext.collectAsStateWithLifecycle()

    val isLoading = playbackState == Player.STATE_BUFFERING
    val progressProvider =
        remember(position, duration) {
            { if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f }
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val trackHeight = 2.5.dp.toPx()
                    val horizontalInset = 18.dp.toPx()
                    val y = size.height - trackHeight
                    val cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                    val activeBrush =
                        Brush.horizontalGradient(
                            0f to colors.progress.copy(alpha = 0.72f),
                            0.75f to colors.progress,
                            1f to Color.White.copy(alpha = 0.92f),
                        )
                    onDrawWithContent {
                        drawContent()
                        val trackWidth = (size.width - horizontalInset * 2f).coerceAtLeast(0f)
                        if (trackWidth > 0f) {
                            drawRoundRect(
                                color = colors.progressTrack,
                                topLeft = Offset(horizontalInset, y),
                                size = Size(trackWidth, trackHeight),
                                cornerRadius = cornerRadius,
                            )
                            val fraction = progressProvider().coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                drawRoundRect(
                                    brush = activeBrush,
                                    topLeft = Offset(horizontalInset, y),
                                    size = Size(trackWidth * fraction, trackHeight),
                                    cornerRadius = cornerRadius,
                                )
                            }
                        }
                    }
                },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, end = 8.dp, top = 7.dp, bottom = 9.dp),
        ) {
            MiniPlayerArtwork(
                mediaMetadata = mediaMetadata,
                progress = progressProvider,
                isLoading = isLoading,
                isPlaying = isPlaying,
                colors = colors,
            )

            mediaMetadata?.let {
                MiniPlayerInfo(
                    mediaMetadata = it,
                    colors = colors,
                    glassBackground = glassBackground,
                )
            } ?: Spacer(Modifier.weight(1f))

            if (togetherSessionState.isConnectedToSession) {
                Surface(
                    shape = CircleShape,
                    color = colors.togetherContainer,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.all_inclusive),
                        contentDescription = stringResource(R.string.music_together),
                        tint = colors.togetherContent,
                        modifier =
                            Modifier
                                .padding(7.dp)
                                .size(14.dp),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            MiniPlayerTransportControls(
                isPlaying = isPlaying,
                playbackState = playbackState,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
                playerConnection = playerConnection,
                colors = colors,
                glassBackground = glassBackground,
            )
        }
    }
}
