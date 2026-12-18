@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)

package com.noescape.nekodeck.ui.player

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.LocalDatabase
import com.noescape.nekodeck.LocalPlayerConnection
import com.noescape.nekodeck.R
import com.noescape.nekodeck.constants.EnableHapticFeedbackKey
import com.noescape.nekodeck.di.LyricsHelperEntryPoint
import com.noescape.nekodeck.extensions.togglePlayPause
import com.noescape.nekodeck.lyrics.LyricsSyncType
import com.noescape.nekodeck.lyrics.PreparedLyricsLine
import com.noescape.nekodeck.models.MediaMetadata
import com.noescape.nekodeck.ui.component.CachedBlurredArtwork
import com.noescape.nekodeck.ui.component.nekodeckGlassRim
import com.noescape.nekodeck.ui.theme.SonoraMotion
import com.noescape.nekodeck.ui.theme.rememberArchiveTuneLyricsFontFamily
import com.noescape.nekodeck.ui.theme.withTabularNumbers
import com.noescape.nekodeck.utils.makeTimeString
import com.noescape.nekodeck.utils.rememberPreference
import com.noescape.nekodeck.viewmodels.LyricsRenderScreenState
import com.noescape.nekodeck.viewmodels.LyricsRenderViewModel
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.pow

private val KaraokePillShape = RoundedCornerShape(18.dp)
private val KaraokeCardShape = RoundedCornerShape(26.dp)

@Composable
fun KaraokeStageScreen(
    mediaMetadata: MediaMetadata,
    onDismiss: () -> Unit,
    lyricsSyncOffset: Int = 0,
    backHandlerEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    lyricsRenderViewModel: LyricsRenderViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val player = playerConnection.player
    val context = LocalContext.current
    val database = LocalDatabase.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reduceMotion = LocalAnimationsDisabled.current
    val (enableHapticFeedback) = rememberPreference(EnableHapticFeedbackKey, true)

    BackHandler(enabled = backHandlerEnabled, onBack = onDismiss)

    // Keep screen awake on the Karaoke stage
    DisposableEffect(view) {
        val previousKeepScreenOn = view.keepScreenOn
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = previousKeepScreenOn
        }
    }

    var pitchSemitones by rememberSaveable { mutableIntStateOf(0) }

    // Reset pitch on song change
    LaunchedEffect(mediaMetadata.id) {
        pitchSemitones = 0
    }

    // Apply pitch via existing SonicAudioProcessor (pitch-only, preserving current speed)
    LaunchedEffect(pitchSemitones, player) {
        val currentSpeed = player.playbackParameters.speed.coerceAtLeast(0.25f)
        val pitchFactor = 2.0.pow(pitchSemitones / 12.0).toFloat()
        player.playbackParameters = PlaybackParameters(currentSpeed, pitchFactor)
    }

    // Reset pitch to 1.0f and turn off vocal reducer when leaving Karaoke stage
    DisposableEffect(player, playerConnection) {
        onDispose {
            val currentSpeed = player.playbackParameters.speed.coerceAtLeast(0.25f)
            if (player.playbackParameters.pitch != 1f) {
                player.playbackParameters = PlaybackParameters(currentSpeed, 1f)
            }
            playerConnection.setVocalReducerEnabled(false)
        }
    }

    val vocalReducerEnabled by playerConnection.vocalReducerEnabled.collectAsStateWithLifecycle()
    val isMonoAudio by playerConnection.isMonoAudioSource.collectAsStateWithLifecycle()

    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsStateWithLifecycle()
    val canSkipNext by playerConnection.canSkipNext.collectAsStateWithLifecycle()
    val playbackState by playerConnection.playbackState.collectAsStateWithLifecycle()
    val currentLyrics by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)

    val lyricsHelper =
        remember(context) {
            EntryPointAccessors
                .fromApplication(
                    context.applicationContext,
                    LyricsHelperEntryPoint::class.java,
                ).lyricsHelper()
        }

    LaunchedEffect(mediaMetadata.id, currentLyrics?.lyrics) {
        if (mediaMetadata.isPodcast) return@LaunchedEffect
        if (currentLyrics != null) return@LaunchedEffect
        try {
            val existingLyrics =
                withContext(Dispatchers.IO) {
                    database.lyrics(mediaMetadata.id).first()
                }
            if (existingLyrics != null) return@LaunchedEffect

            val lyrics =
                withContext(Dispatchers.IO) {
                    lyricsHelper.getLyrics(mediaMetadata)
                }
            withContext(Dispatchers.IO) {
                database.query {
                    insertLyricsIfAbsent(
                        id = mediaMetadata.id,
                        lyrics = lyrics,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    var positionMs by remember { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var durationMs by remember { mutableLongStateOf(player.duration.takeIf { it != C.TIME_UNSET } ?: 0L) }
    var sliderPositionMs by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(player, mediaMetadata.id) {
        while (isActive) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            delay(150L)
        }
    }

    LaunchedEffect(mediaMetadata.id, durationMs) {
        lyricsRenderViewModel.bind(mediaMetadata.id, durationMs)
    }

    LaunchedEffect(player, lifecycleOwner, lyricsRenderViewModel) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            lyricsRenderViewModel.onPlaybackPositionChanged(sliderPositionMs ?: player.currentPosition)
            while (isActive) {
                withFrameNanos {
                    lyricsRenderViewModel.onPlaybackFrame(
                        positionMs = sliderPositionMs ?: player.currentPosition,
                        sampleTimeNanos = SystemClock.elapsedRealtimeNanos(),
                        playbackSpeed = player.playbackParameters.speed,
                        isAdvancing = player.isPlaying && sliderPositionMs == null,
                        durationMs = player.duration,
                    )
                }
            }
        }
    }

    val lyricsState by lyricsRenderViewModel.state.collectAsStateWithLifecycle()
    val livePositionMs by lyricsRenderViewModel.playbackPositionMs.collectAsStateWithLifecycle()
    val effectivePosMs = (livePositionMs + lyricsSyncOffset.toLong()).coerceAtLeast(0L)

    val scrimBrush =
        remember {
            Brush.verticalGradient(
                0f to Color(0xCC06080D),
                0.45f to Color(0xB8080B12),
                1f to Color(0xEE05070B),
            )
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color(0xFF06080D))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
    ) {
        // Reuse blurred artwork backdrop
        if (!mediaMetadata.thumbnailUrl.isNullOrBlank()) {
            CachedBlurredArtwork(
                model = mediaMetadata.thumbnailUrl,
                blurIntensity = 0.95f,
                alpha = 0.65f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(scrimBrush),
        )

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: Track title + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "KARAOKE MODE",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = mediaMetadata.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = mediaMetadata.artists.joinToString { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = stringResource(R.string.close),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Center Stage: Previous, Current (word fill / line highlight), Next
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (val state = lyricsState) {
                    LyricsRenderScreenState.Loading -> {
                        CircularWavyProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    LyricsRenderScreenState.Empty,
                    is LyricsRenderScreenState.Error -> {
                        KaraokeEmptyState(onDismiss = onDismiss)
                    }
                    is LyricsRenderScreenState.Success -> {
                        val prepared = state.lyrics
                        if (prepared.syncType == LyricsSyncType.PLAIN || prepared.lines.isEmpty()) {
                            KaraokeEmptyState(onDismiss = onDismiss)
                        } else {
                            KaraokeStageLyricsBody(
                                lines = prepared.lines,
                                isWordSynced = prepared.syncType == LyricsSyncType.WORD,
                                positionMs = effectivePosMs,
                                reduceMotion = reduceMotion,
                                onSeekToLine = { lineStartMs ->
                                    player.seekTo(lineStartMs)
                                },
                            )
                        }
                    }
                }
            }

            // Hidden placeholder area for future stem sliders (Phase 3)
            if (false) {
                Box(modifier = Modifier.fillMaxWidth().height(0.dp))
            }

            // Bottom Stage Controls: Key Shift (-6..+6) + Progress + Transport
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .clip(KaraokeCardShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .nekodeckGlassRim(shape = KaraokeCardShape, width = 1.dp, intensity = 0.45f)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Reduce vocals toggle (lightweight band-limited mid/side)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Reduce vocals",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = if (isMonoAudio) 0.5f else 0.85f),
                        )
                        if (isMonoAudio) {
                            Text(
                                text = "Mono source — vocal reduction unavailable",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                    }
                    Switch(
                        checked = vocalReducerEnabled && !isMonoAudio,
                        onCheckedChange = { checked ->
                            if (enableHapticFeedback) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            playerConnection.setVocalReducerEnabled(checked)
                        },
                        enabled = !isMonoAudio,
                        colors =
                            SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                                disabledCheckedTrackColor = Color.White.copy(alpha = 0.08f),
                                disabledUncheckedTrackColor = Color.White.copy(alpha = 0.08f),
                            ),
                    )
                }

                // Key Shift stepper (-6..+6 semitones)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Key shift",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            onClick = {
                                if (pitchSemitones > -6) {
                                    if (enableHapticFeedback) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    pitchSemitones--
                                }
                            },
                            enabled = pitchSemitones > -6,
                            shape = KaraokePillShape,
                            color = Color.White.copy(alpha = if (pitchSemitones > -6) 0.14f else 0.05f),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("−", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                        }

                        val keyText =
                            when {
                                pitchSemitones > 0 -> "+$pitchSemitones st"
                                pitchSemitones < 0 -> "$pitchSemitones st"
                                else -> "0 st"
                            }
                        Text(
                            text = keyText,
                            style = MaterialTheme.typography.labelLarge.withTabularNumbers(),
                            color = if (pitchSemitones != 0) MaterialTheme.colorScheme.primary else Color.White,
                            modifier =
                                Modifier
                                    .clip(KaraokePillShape)
                                    .clickable(enabled = pitchSemitones != 0) { pitchSemitones = 0 }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                        )

                        Surface(
                            onClick = {
                                if (pitchSemitones < 6) {
                                    if (enableHapticFeedback) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    pitchSemitones++
                                }
                            },
                            enabled = pitchSemitones < 6,
                            shape = KaraokePillShape,
                            color = Color.White.copy(alpha = if (pitchSemitones < 6) 0.14f else 0.05f),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("+", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                        }
                    }
                }

                // Seekbar + Tabular Timers
                val activePos = sliderPositionMs ?: positionMs
                val maxDur = durationMs.coerceAtLeast(1L)
                Slider(
                    value = (activePos.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        sliderPositionMs = (frac * maxDur).toLong()
                    },
                    onValueChangeFinished = {
                        sliderPositionMs?.let { target ->
                            player.seekTo(target)
                            positionMs = target
                        }
                        sliderPositionMs = null
                    },
                    colors =
                        SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                        ),
                    modifier = Modifier.fillMaxWidth().height(26.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = makeTimeString(activePos),
                        style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                        color = Color.White.copy(alpha = 0.7f),
                    )
                    Text(
                        text = if (durationMs > 0L) makeTimeString(durationMs) else "",
                        style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }

                // Transport buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = playerConnection::seekToPrevious,
                        enabled = canSkipPrevious,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.skip_previous),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = if (canSkipPrevious) 0.92f else 0.3f),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Spacer(Modifier.width(20.dp))
                    IconButton(
                        onClick = {
                            if (enableHapticFeedback) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            when (player.playbackState) {
                                Player.STATE_ENDED -> {
                                    player.seekTo(0L)
                                    player.playWhenReady = true
                                }
                                Player.STATE_IDLE -> {
                                    player.prepare()
                                    player.playWhenReady = true
                                }
                                else -> {
                                    player.togglePlayPause()
                                }
                            }
                        },
                        modifier =
                            Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                    ) {
                        Icon(
                            painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.width(20.dp))
                    IconButton(
                        onClick = playerConnection::seekToNext,
                        enabled = canSkipNext,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.skip_next),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = if (canSkipNext) 0.92f else 0.3f),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KaraokeStageLyricsBody(
    lines: List<PreparedLyricsLine>,
    isWordSynced: Boolean,
    positionMs: Long,
    reduceMotion: Boolean,
    onSeekToLine: (Long) -> Unit,
) {
    val lyricsFontFamily = rememberArchiveTuneLyricsFontFamily()
    val currentIndex =
        remember(lines, positionMs) {
            val idx = lines.indexOfLast { it.startMs <= positionMs }
            if (idx < 0) 0 else idx
        }
    val prevLine = lines.getOrNull(currentIndex - 1)
    val currentLine = lines.getOrNull(currentIndex)
    val nextLine = lines.getOrNull(currentIndex + 1)

    val inactiveBlurModifier =
        if (!reduceMotion && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.blur(1.5.dp)
        } else {
            Modifier
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
    ) {
        // Previous line (faded + soft iOS depth blur)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(inactiveBlurModifier)
                    .clickable(enabled = prevLine != null) {
                        prevLine?.let { onSeekToLine(it.startMs) }
                    },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = prevLine?.text.orEmpty(),
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (slideInVertically(SonoraMotion.coverSpring()) { it / 3 } + fadeIn(SonoraMotion.glowSpring())) togetherWith
                            (slideOutVertically(SonoraMotion.glowSpring()) { -it / 3 } + fadeOut(SonoraMotion.glowSpring()))
                    }
                },
                label = "karaokePrevLine",
            ) { text ->
                Text(
                    text = text,
                    fontFamily = lyricsFontFamily,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.34f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Current line (iOS-style upward spring glide + scale + word lift)
        AnimatedContent(
            targetState = currentLine,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (slideInVertically(SonoraMotion.coverSpring()) { it / 3 } +
                        scaleIn(SonoraMotion.coverSpring(), initialScale = 0.94f) +
                        fadeIn(SonoraMotion.coverSpring())) togetherWith
                        (slideOutVertically(SonoraMotion.glowSpring()) { -it / 3 } +
                            scaleOut(SonoraMotion.glowSpring(), targetScale = 0.94f) +
                            fadeOut(SonoraMotion.glowSpring()))
                }
            },
            label = "karaokeCurrentLine",
        ) { line ->
            if (line == null) return@AnimatedContent
            if (isWordSynced && line.main.words.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    line.main.words.forEach { word ->
                        val wordDur = (word.endMs - word.startMs).coerceAtLeast(1L)
                        val rawProgress = ((positionMs - word.startMs).toFloat() / wordDur.toFloat()).coerceIn(0f, 1f)
                        val progress by animateFloatAsState(
                            targetValue = rawProgress,
                            animationSpec = if (reduceMotion) snap() else SonoraMotion.glowSpring(),
                            label = "karaokeWordProgress",
                        )
                        val isActiveWord = positionMs in word.startMs..word.endMs
                        val scale by animateFloatAsState(
                            targetValue = if (isActiveWord && !reduceMotion) 1.07f else 1f,
                            animationSpec = if (reduceMotion) snap() else SonoraMotion.buttonSpring(),
                            label = "karaokeWordScale",
                        )
                        val liftPx by animateFloatAsState(
                            targetValue = if (isActiveWord && !reduceMotion) -5f else 0f,
                            animationSpec = if (reduceMotion) snap() else SonoraMotion.buttonSpring(),
                            label = "karaokeWordLift",
                        )
                        Text(
                            text = word.text,
                            fontFamily = lyricsFontFamily,
                            fontSize = 32.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.38f + 0.62f * progress),
                            modifier =
                                Modifier
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationY = liftPx
                                    }.drawBehind {
                                        if (progress > 0.02f) {
                                            drawLine(
                                                color = Color.White.copy(alpha = 0.85f * progress),
                                                start = Offset(0f, size.height - 2.dp.toPx()),
                                                end = Offset(size.width * progress, size.height - 2.dp.toPx()),
                                                strokeWidth = 2.5.dp.toPx(),
                                            )
                                        }
                                    },
                        )
                    }
                }
            } else {
                Text(
                    text = line.text,
                    fontFamily = lyricsFontFamily,
                    fontSize = 30.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Next line (smaller, dimmed)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = nextLine != null) {
                        nextLine?.let { onSeekToLine(it.startMs) }
                    },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = nextLine?.text.orEmpty(),
                fontFamily = lyricsFontFamily,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.64f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun KaraokeEmptyState(onDismiss: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(24.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.mic),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(44.dp),
        )
        Text(
            text = "No synced lyrics for this track",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Word or line-synced lyrics are needed for Karaoke mode.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
        )
        FilledTonalButton(
            onClick = onDismiss,
            shape = KaraokePillShape,
        ) {
            Text("Back to Player")
        }
    }
}
