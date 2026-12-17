/*
 * Neko Taste & Learning Screen — Visualizes what the on-device neural preference
 * model has learned from local listening history and lets users refine it live.
 */
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.noescape.nekodeck.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.LocalPlayerAwareWindowInsets
import com.noescape.nekodeck.LocalPlayerConnection
import com.noescape.nekodeck.R
import com.noescape.nekodeck.extensions.toMediaItem
import com.noescape.nekodeck.ml.LearnedArtistAffinity
import com.noescape.nekodeck.ml.LearnedRecommendation
import com.noescape.nekodeck.ml.NekoTasteSnapshot
import com.noescape.nekodeck.ml.TasteFlowMode
import com.noescape.nekodeck.playback.queues.ListQueue
import com.noescape.nekodeck.ui.component.IconButton as NekoDeckIconButton
import com.noescape.nekodeck.ui.component.NekoDeckContinuousShape
import com.noescape.nekodeck.ui.component.nekodeckGlassRim
import com.noescape.nekodeck.ui.component.nekodeckOpticalGlass
import com.noescape.nekodeck.ui.theme.withTabularNumbers
import com.noescape.nekodeck.ui.utils.backToMain
import com.noescape.nekodeck.viewmodels.NekoTasteViewModel
import kotlin.math.roundToInt

private val TasteCardShape = NekoDeckContinuousShape(28.dp)
private val TasteItemShape = NekoDeckContinuousShape(20.dp)
private val TasteThumbShape = NekoDeckContinuousShape(14.dp)
private val TastePillShape = NekoDeckContinuousShape(14.dp)

@Composable
fun NekoTasteScreen(
    navController: NavController,
    viewModel: NekoTasteViewModel = hiltViewModel(),
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val playerConnection = LocalPlayerConnection.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val topBarContainerColor by animateColorAsState(
        targetValue = if (isScrolled) colors.surfaceContainer else Color.Transparent,
        label = "tasteTopBarBg",
    )

    Scaffold(
        modifier =
            Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "Taste",
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    NekoDeckIconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.back_button_desc),
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = { viewModel.retrain() },
                        shape = TastePillShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.replay),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (snapshot.isTraining) "Syncing…" else "Refresh",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = topBarContainerColor,
                        scrolledContainerColor = topBarContainerColor,
                    ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        LocalPlayerAwareWindowInsets.current.only(
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                        ),
                    ),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = 32.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "telemetry") {
                TasteTelemetryCard(snapshot = snapshot, isDark = isDark)
            }

            if (playerConnection != null) {
                item(key = "smart_flow") {
                    SmartFlowLauncherCard(
                        isDark = isDark,
                        onLaunchMode = { mode ->
                            viewModel.launchSmartFlow(
                                mode = mode,
                                onEmpty = {
                                    val seed = playerConnection.mediaMetadata.value
                                    if (seed != null) {
                                        playerConnection.playQueue(com.noescape.nekodeck.playback.queues.YouTubeQueue.radio(seed))
                                    }
                                },
                            ) { title, songs ->
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = title,
                                        items = songs.map { it.toMediaItem() },
                                        startIndex = 0,
                                    ),
                                )
                            }
                        },
                    )
                }
            }

            if (snapshot.timeOfDayAffinities.isNotEmpty()) {
                item(key = "rhythm") {
                    TimeOfDayRhythmCard(snapshot = snapshot, isDark = isDark)
                }
            }

            if (snapshot.topArtists.isNotEmpty()) {
                item(key = "artists") {
                    TopLearnedArtistsCard(snapshot = snapshot, isDark = isDark)
                }
            }

            item(key = "mix_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FOR YOU",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                            color = colors.primary,
                        )
                        Text(
                            text = snapshot.currentWindow.label,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                    }
                    if (snapshot.recommendations.isNotEmpty() && playerConnection != null) {
                        Button(
                            onClick = {
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = "Learned For You · ${snapshot.currentWindow.label}",
                                        items = snapshot.recommendations.map { it.song.toMediaItem() },
                                        startIndex = 0,
                                    ),
                                )
                            },
                            shape = TastePillShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Play", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (snapshot.recommendations.isEmpty()) {
                item(key = "empty_recs") {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .nekodeckOpticalGlass(
                                    shape = TasteItemShape,
                                    isDark = isDark,
                                    baseFill = colors.surfaceContainerLow,
                                    outlineColor = colors.outline,
                                    alpha = 0.85f,
                                    rimIntensity = 0.6f,
                                ).padding(20.dp),
                    ) {
                        Text(
                            text = "Play a few tracks to build your taste profile.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item(key = "learned_recs_section") {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .nekodeckOpticalGlass(
                                    shape = TasteCardShape,
                                    isDark = isDark,
                                    baseFill = colors.surfaceContainerLow,
                                    outlineColor = colors.outline,
                                    alpha = 0.85f,
                                    rimIntensity = 0.6f,
                                ).padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        snapshot.recommendations.forEach { rec ->
                            LearnedRecommendationRow(
                                rec = rec,
                                isDark = isDark,
                                onPlay = {
                                    playerConnection?.playQueue(
                                        ListQueue(
                                            title = "Learned For You",
                                            items = snapshot.recommendations.map { it.song.toMediaItem() },
                                            startIndex = snapshot.recommendations.indexOf(rec).coerceAtLeast(0),
                                        ),
                                    )
                                },
                                onBoost = { viewModel.recordFeedback(rec.song.id, positive = true) },
                                onDismiss = { viewModel.recordFeedback(rec.song.id, positive = false) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartFlowLauncherCard(
    isDark: Boolean,
    onLaunchMode: (TasteFlowMode) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .nekodeckOpticalGlass(
                    shape = TasteCardShape,
                    isDark = isDark,
                    baseFill = colors.surfaceContainerLow,
                    outlineColor = colors.outline,
                    alpha = 0.88f,
                    rimIntensity = 0.65f,
                ).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text(
                text = "FLOW",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                color = colors.primary,
            )
            Text(
                text = "Quick Mixes",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TasteFlowMode.entries.chunked(2).forEach { rowModes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowModes.forEach { mode ->
                        Row(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .clip(TastePillShape)
                                    .background(colors.surfaceContainerHigh.copy(alpha = 0.82f))
                                    .nekodeckGlassRim(shape = TastePillShape, isDark = isDark, outlineColor = colors.outline, width = 0.7.dp, intensity = 0.55f)
                                    .clickable { onLaunchMode(mode) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = mode.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TasteTelemetryCard(
    snapshot: NekoTasteSnapshot,
    isDark: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val animationsDisabled = LocalAnimationsDisabled.current
    val targetSweep = (snapshot.confidencePercent / 100f).coerceIn(0.05f, 1f)
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = if (animationsDisabled) snap() else tween(700),
        label = "tasteConfidenceSweep",
    )

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .nekodeckOpticalGlass(
                    shape = TasteCardShape,
                    isDark = isDark,
                    baseFill = colors.surfaceContainer,
                    outlineColor = colors.outline,
                    alpha = 0.90f,
                    rimIntensity = 0.85f,
                ).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(76.dp)
                        .drawWithCache {
                            val trackColor = colors.outlineVariant.copy(alpha = 0.45f)
                            val arcBrush =
                                Brush.sweepGradient(
                                    listOf(colors.primary, colors.tertiary, colors.primary),
                                )
                            val strokePx = 7.dp.toPx()
                            val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                            onDrawBehind {
                                val inset = strokePx / 2f
                                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                                drawArc(
                                    color = trackColor,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = stroke,
                                )
                                drawArc(
                                    brush = arcBrush,
                                    startAngle = -90f,
                                    sweepAngle = 360f * animatedSweep,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = stroke,
                                )
                            }
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${snapshot.confidencePercent}%",
                    style = MaterialTheme.typography.titleMedium.withTabularNumbers(),
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "PROFILE",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                    color = colors.primary,
                )
                Text(
                    text = snapshot.currentWindow.label,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    text = "${snapshot.eventsAnalyzed} plays · ${snapshot.uniqueArtistsLearned} artists",
                    style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                    color = colors.onSurfaceVariant,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TelemetryStatPill(
                label = "PLAYS",
                value = snapshot.eventsAnalyzed.toString(),
                modifier = Modifier.weight(1f),
            )
            TelemetryStatPill(
                label = "ARTISTS",
                value = snapshot.uniqueArtistsLearned.toString(),
                modifier = Modifier.weight(1f),
            )
            TelemetryStatPill(
                label = "COMPLETION",
                value = "${snapshot.completionRatePercent}%",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TelemetryStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            modifier
                .clip(TastePillShape)
                .background(colors.surfaceContainerHigh.copy(alpha = 0.72f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.withTabularNumbers(),
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.7.sp),
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TimeOfDayRhythmCard(
    snapshot: NekoTasteSnapshot,
    isDark: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .nekodeckOpticalGlass(
                    shape = TasteCardShape,
                    isDark = isDark,
                    baseFill = colors.surfaceContainerLow,
                    outlineColor = colors.outline,
                    alpha = 0.88f,
                    rimIntensity = 0.65f,
                ).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "RHYTHM",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                    color = colors.primary,
                )
                Text(
                    text = "By Time of Day",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
            }
            snapshot.topEraLabel?.let { era ->
                Box(
                    modifier =
                        Modifier
                            .clip(TastePillShape)
                            .background(colors.primaryContainer.copy(alpha = 0.75f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = era,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onPrimaryContainer,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().height(92.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            snapshot.timeOfDayAffinities.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(item.weight.coerceIn(0.14f, 1f))
                                    .clip(NekoDeckContinuousShape(12.dp))
                                    .background(
                                        if (item.isCurrent) {
                                            Brush.verticalGradient(
                                                listOf(colors.primary, colors.tertiary),
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                listOf(
                                                    colors.surfaceContainerHighest,
                                                    colors.surfaceContainerHigh,
                                                ),
                                            )
                                        },
                                    ),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.window.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (item.isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = if (item.isCurrent) colors.primary else colors.onSurfaceVariant,
                    )
                }
            }
        }

        // Discovery vs Comfort gauge
        val discoveryPct = (snapshot.discoveryScore * 100f).roundToInt()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Familiar",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = "New $discoveryPct%",
                    style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                    color = colors.primary,
                )
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceContainerHighest),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(snapshot.discoveryScore.coerceIn(0.1f, 0.95f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(listOf(colors.primary, colors.tertiary)),
                            ),
                )
            }
        }
    }
}

@Composable
private fun TopLearnedArtistsCard(
    snapshot: NekoTasteSnapshot,
    isDark: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .nekodeckOpticalGlass(
                    shape = TasteCardShape,
                    isDark = isDark,
                    baseFill = colors.surfaceContainerLow,
                    outlineColor = colors.outline,
                    alpha = 0.88f,
                    rimIntensity = 0.65f,
                ).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "TOP ARTISTS",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
            color = colors.primary,
        )
        snapshot.topArtists.forEach { artist ->
            ArtistAffinityRow(artist = artist)
        }
    }
}

@Composable
private fun ArtistAffinityRow(artist: LearnedArtistAffinity) {
    val colors = MaterialTheme.colorScheme
    val pct = (artist.affinityScore * 100f).roundToInt()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (artist.thumbnailUrl != null) {
                AsyncImage(
                    model = artist.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelMedium.withTabularNumbers(),
                    color = colors.primary,
                )
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceContainerHighest),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(artist.affinityScore.coerceIn(0.08f, 1f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(colors.primary),
                )
            }
        }
    }
}

@Composable
private fun LearnedRecommendationRow(
    rec: LearnedRecommendation,
    isDark: Boolean,
    onPlay: () -> Unit,
    onBoost: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(TasteItemShape)
                .clickable(onClick = onPlay)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(52.dp)
                    .clip(TasteThumbShape)
                    .background(colors.surfaceContainerHighest)
                    .nekodeckGlassRim(shape = TasteThumbShape, isDark = isDark, outlineColor = colors.outline, width = 0.8.dp, intensity = 0.6f),
            contentAlignment = Alignment.Center,
        ) {
            if (rec.song.song.thumbnailUrl != null) {
                AsyncImage(
                    model = rec.song.song.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = rec.song.song.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = rec.song.artists.joinToString { it.name }.ifBlank { rec.song.song.albumName.orEmpty() },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${rec.matchPercent}% match",
                    style = MaterialTheme.typography.labelSmall.withTabularNumbers(),
                    color = colors.primary,
                )
                Text(
                    text = "· ${rec.reasonTag}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        IconButton(onClick = onBoost, modifier = Modifier.size(36.dp)) {
            Icon(
                painter = painterResource(if (rec.isBoosted) R.drawable.favorite else R.drawable.favorite_border),
                contentDescription = "Boost",
                tint = if (rec.isBoosted) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
            Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = "Less like this",
                tint = colors.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
