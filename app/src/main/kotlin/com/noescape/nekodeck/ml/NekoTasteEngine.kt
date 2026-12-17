/*
 * Neko Taste Engine — Multi-stage on-device music recommendation & preference model.
 *
 * Architecture synthesized from modern streaming recommendation research:
 * 1. Multi-signal labeling: 30s skip threshold & repeat skip memory, completion ratio,
 *    library/like conviction, and exponential recency decay.
 * 2. 3-Pillar 24-dim L2-normalized embeddings:
 *    - Session Markov co-occurrence transitions (artistA -> artistB within 20 min)
 *    - Metadata/NLP token hashing (title/album acoustic & mood cues)
 *    - Min-max standardized continuous features (duration, era, explicit, time-of-day)
 * 3. Momentum-accelerated 2-layer Dense MLP (24 -> 16 -> 1) + Voyager-style Cosine Centroid.
 * 4. UCB1 Explore-vs-Exploit bandit + MMR artist diversity re-ranking + parallel
 *    multi-source online discovery (YouTube.next + YouTube.related + YouTube.artist).
 */
package com.noescape.nekodeck.ml

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.noescape.nekodeck.db.MusicDatabase
import com.noescape.nekodeck.db.entities.ArtistEntity
import com.noescape.nekodeck.db.entities.EventWithSong
import com.noescape.nekodeck.db.entities.LyricsEntity
import com.noescape.nekodeck.db.entities.Song
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import com.noescape.nekodeck.models.toMediaMetadata
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val EMBEDDING_DIM = 24
private const val HIDDEN_DIM = 16
private const val PREFS_NAME = "neko_taste_feedback"
private const val KEY_BOOSTED_IDS = "boosted_song_ids"
private const val KEY_DISMISSED_IDS = "dismissed_song_ids"
private const val SKIP_THRESHOLD_MS = 30_000L
private const val MOMENTUM = 0.85f

enum class TasteFlowMode(val label: String, val subtitle: String) {
    CURRENT_VIBE("Now", "Current session"),
    REDISCOVERY("Rediscover", "Older favorites"),
    COMFORT("Favorites", "Most played"),
    FOCUS("Focus", "Steady flow"),
}

enum class ListeningWindow(val label: String, val shortLabel: String) {
    MORNING("Morning", "AM"),
    AFTERNOON("Afternoon", "PM"),
    EVENING("Evening", "EVE"),
    LATE_NIGHT("Late Night", "NIGHT"),
    ;

    companion object {
        fun fromHour(hour: Int): ListeningWindow =
            when (hour) {
                in 5..11 -> MORNING
                in 12..16 -> AFTERNOON
                in 17..21 -> EVENING
                else -> LATE_NIGHT
            }
    }
}

data class TimeWindowAffinity(
    val window: ListeningWindow,
    val weight: Float,
    val isCurrent: Boolean,
)

data class LearnedArtistAffinity(
    val id: String,
    val name: String,
    val thumbnailUrl: String?,
    val affinityScore: Float,
    val completionRate: Float,
)

data class LearnedRecommendation(
    val song: Song,
    val matchPercent: Int,
    val reasonTag: String,
    val isBoosted: Boolean,
)

data class NekoTasteSnapshot(
    val isReady: Boolean = false,
    val isTraining: Boolean = false,
    val eventsAnalyzed: Int = 0,
    val uniqueArtistsLearned: Int = 0,
    val confidencePercent: Int = 0,
    val trainingLoss: Float = 0f,
    val currentWindow: ListeningWindow = ListeningWindow.fromHour(LocalDateTime.now().hour),
    val timeOfDayAffinities: List<TimeWindowAffinity> = emptyList(),
    val topArtists: List<LearnedArtistAffinity> = emptyList(),
    val topEraLabel: String? = null,
    val discoveryScore: Float = 0.5f,
    val completionRatePercent: Int = 0,
    val recommendations: List<LearnedRecommendation> = emptyList(),
)

@Singleton
class NekoTasteEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val _snapshot = MutableStateFlow(NekoTasteSnapshot())
    val snapshot: StateFlow<NekoTasteSnapshot> = _snapshot.asStateFlow()

    // Compact 2-layer Dense MLP (24 -> 16 -> 1) + Momentum velocity buffers
    private val w1 = Array(HIDDEN_DIM) { FloatArray(EMBEDDING_DIM) }
    private val vW1 = Array(HIDDEN_DIM) { FloatArray(EMBEDDING_DIM) }
    private val b1 = FloatArray(HIDDEN_DIM)
    private val vB1 = FloatArray(HIDDEN_DIM)
    private val w2 = FloatArray(HIDDEN_DIM)
    private val vW2 = FloatArray(HIDDEN_DIM)
    private var b2 = 0f
    private var vB2 = 0f

    // Learned embeddings, Voyager-style taste centroid, & Markov transitions
    private val artistEmbeddings = HashMap<String, FloatArray>()
    private val windowEmbeddings = Array(ListeningWindow.entries.size) { FloatArray(EMBEDDING_DIM) }
    private val userCentroid = FloatArray(EMBEDDING_DIM)
    private val artistTransitions = HashMap<String, HashMap<String, Float>>()
    private val artistPlayCounts = HashMap<String, Int>()
    private val artistLanguages = HashMap<String, String>()
    private val skipCounts = HashMap<String, Int>()

    private val boostedIds = LinkedHashSet<String>()
    private val dismissedIds = LinkedHashSet<String>()
    private val steerSuppressedSkipIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var cachedDiscoveryKey: String? = null
    private var cachedDiscoverySongs: List<Song> = emptyList()
    private var cachedDiscoveryAtMs: Long = 0L

    init {
        loadFeedbackPrefs()
        initDeterministicWeights()
    }

    private fun loadFeedbackPrefs() {
        boostedIds.clear()
        dismissedIds.clear()
        prefs.getStringSet(KEY_BOOSTED_IDS, emptySet())?.let { boostedIds.addAll(it) }
        prefs.getStringSet(KEY_DISMISSED_IDS, emptySet())?.let { dismissedIds.addAll(it) }
    }

    private fun saveFeedbackPrefs() {
        prefs.edit()
            .putStringSet(KEY_BOOSTED_IDS, boostedIds.toSet())
            .putStringSet(KEY_DISMISSED_IDS, dismissedIds.toSet())
            .apply()
    }

    private fun initDeterministicWeights() {
        for (h in 0 until HIDDEN_DIM) {
            for (d in 0 until EMBEDDING_DIM) {
                w1[h][d] = (((h * 31 + d * 17) % 19) - 9) * 0.035f
                vW1[h][d] = 0f
            }
            b1[h] = 0.02f
            vB1[h] = 0f
            w2[h] = (((h * 13) % 15) - 7) * 0.045f
            vW2[h] = 0f
        }
        b2 = 0f
        vB2 = 0f
        userCentroid.fill(0f)
        ListeningWindow.entries.forEachIndexed { idx, _ ->
            for (d in 0 until EMBEDDING_DIM) {
                windowEmbeddings[idx][d] = (((idx * 23 + d * 11) % 17) - 8) * 0.025f
            }
        }
    }

    private fun embeddingForArtist(artistId: String): FloatArray =
        artistEmbeddings.getOrPut(artistId) {
            val h = artistId.hashCode()
            FloatArray(EMBEDDING_DIM) { d ->
                val v = ((h xor (d * 0x9E3779B9.toInt())) and 0xFF) / 255f - 0.5f
                v * 0.22f
            }
        }

    suspend fun trainAndRefresh(force: Boolean = false) {
        if (_snapshot.value.isTraining) return
        if (!force && _snapshot.value.isReady && _snapshot.value.recommendations.isNotEmpty()) return

        _snapshot.value = _snapshot.value.copy(isTraining = true)
        val computed = withContext(Dispatchers.Default) {
            runTrainingPass()
        }
        _snapshot.value = computed
    }

    fun markSteerSessionSkip(songId: String) {
        steerSuppressedSkipIds.add(songId)
    }

    suspend fun recordFeedback(
        songId: String,
        positive: Boolean,
    ) {
        if (positive) {
            dismissedIds.remove(songId)
            boostedIds.add(songId)
        } else {
            boostedIds.remove(songId)
            dismissedIds.add(songId)
        }
        saveFeedbackPrefs()
        trainAndRefresh(force = true)
    }

    private suspend fun runTrainingPass(): NekoTasteSnapshot {
        val events = runCatching { database.events(limit = 600, offset = 0) }.getOrDefault(emptyList())
        val quickPicks = runCatching { database.quickPicks().first() }.getOrDefault(emptyList())
        val forgotten = runCatching { database.forgottenFavorites().first() }.getOrDefault(emptyList())
        val mostPlayed = runCatching { database.mostPlayedSongs(fromTimeStamp = 0L, limit = 60).first() }.getOrDefault(emptyList())
        val recentSongs = runCatching { database.recentSongs(limit = 50).first() }.getOrDefault(emptyList())
        val librarySongs = runCatching { database.allSongs().first().take(60) }.getOrDefault(emptyList())

        val now = LocalDateTime.now()
        val currentWindow = ListeningWindow.fromHour(now.hour)

        artistEmbeddings.clear()
        artistTransitions.clear()
        artistPlayCounts.clear()
        artistLanguages.clear()
        skipCounts.clear()
        initDeterministicWeights()

        val windowCounts = FloatArray(ListeningWindow.entries.size)
        val artistStats = HashMap<String, ArtistStatsAccumulator>()
        val artistLangSongs = HashMap<String, HashMap<String, MutableSet<String>>>()
        val cachedLyrics = loadCachedLyricsMap(events.map { it.song.id })
        val eraCounts = HashMap<String, Int>()
        var totalCompletion = 0f
        var completionSamples = 0
        var totalLoss = 0f

        // Stage 1: Multi-signal labeling (30s skip threshold, skip memory, completion, conviction)
        val samples = events.mapIndexed { idx, ev ->
            val song = ev.song.song
            val durationMs = (song.duration.coerceAtLeast(1) * 1000L).toFloat()
            val playMs = ev.event.playTime
            val completion = (playMs.toFloat() / durationMs).coerceIn(0f, 1.2f)
            val isEarlySkip =
                song.duration > 45 &&
                    playMs in 1L until SKIP_THRESHOLD_MS &&
                    song.id !in steerSuppressedSkipIds
            val isSavedOrLiked = song.liked || song.inLibrary != null

            if (isEarlySkip) {
                skipCounts[song.id] = (skipCounts[song.id] ?: 0) + 1
            } else {
                val detectedLang =
                    SteerLanguageDetector.detectFromSongText(
                        title = song.title,
                        lyrics = cachedLyrics[song.id],
                    )
                ev.song.artists.forEach { a ->
                    artistPlayCounts[a.id] = (artistPlayCounts[a.id] ?: 0) + 1
                    if (detectedLang != null) {
                        artistLangSongs
                            .getOrPut(a.id) { HashMap() }
                            .getOrPut(detectedLang) { HashSet() }
                            .add(song.id)
                    }
                }
            }

            val baseTarget =
                when {
                    song.id in dismissedIds -> 0.04f
                    song.id in boostedIds -> 0.98f
                    isEarlySkip -> 0.08f
                    song.liked -> 0.94f
                    completion >= 0.75f -> 0.88f
                    isSavedOrLiked && completion >= 0.40f -> 0.80f
                    completion >= 0.35f -> 0.56f
                    else -> 0.20f
                }

            val daysAgo = ChronoUnit.DAYS.between(ev.event.timestamp, now).coerceIn(0L, 180L)
            val recencyWeight = exp(-daysAgo / 40.0).toFloat().coerceIn(0.2f, 1f)
            val win = ListeningWindow.fromHour(ev.event.timestamp.hour)

            // Session Markov transition: events[idx] was played AFTER events[idx + 1] (DESC order)
            if (idx + 1 < events.size && !isEarlySkip) {
                val prev = events[idx + 1]
                val gapMin = abs(ChronoUnit.MINUTES.between(ev.event.timestamp, prev.event.timestamp))
                if (gapMin <= 20L) {
                    prev.song.artists.forEach { fromArtist ->
                        val row = artistTransitions.getOrPut(fromArtist.id) { HashMap() }
                        ev.song.artists.forEach { toArtist ->
                            row[toArtist.id] = ((row[toArtist.id] ?: 0f) + recencyWeight).coerceAtMost(6f)
                        }
                    }
                }
            }

            TrainingSample(ev, win, baseTarget, recencyWeight, completion)
        }

        // Accumulate interpretable stats
        samples.forEach { sample ->
            val ev = sample.event
            windowCounts[sample.window.ordinal] += sample.recencyWeight * (0.4f + sample.completion.coerceAtMost(1f))
            if (ev.song.song.duration > 0) {
                totalCompletion += sample.completion.coerceAtMost(1f)
                completionSamples++
            }
            ev.song.song.year?.let { y ->
                val era =
                    when {
                        y >= 2020 -> "2020s & Modern"
                        y >= 2010 -> "2010s"
                        y >= 2000 -> "2000s"
                        else -> "Classics"
                    }
                eraCounts[era] = (eraCounts[era] ?: 0) + 1
            }
            ev.song.artists.forEach { artist ->
                val acc =
                    artistStats.getOrPut(artist.id) {
                        ArtistStatsAccumulator(artist.id, artist.name, artist.thumbnailUrl)
                    }
                acc.weightedScore += sample.target * sample.recencyWeight
                acc.completionSum += sample.completion.coerceAtMost(1f)
                acc.count++
            }
        }

        // Stage 2 & 3: Momentum-accelerated online training with cosine LR annealing
        val featureBuf = FloatArray(EMBEDDING_DIM)
        val hiddenBuf = FloatArray(HIDDEN_DIM)
        val dxBuf = FloatArray(EMBEDDING_DIM)
        val epochs = if (samples.size > 120) 3 else 4
        val baseLr = 0.038f

        if (samples.isNotEmpty()) {
            for (epoch in 0 until epochs) {
                val cosineDecay = 0.5f * (1f + cos(PI * epoch / epochs.toDouble()).toFloat())
                val lr = baseLr * (0.35f + 0.65f * cosineDecay)
                var epochLoss = 0f

                for (sample in samples) {
                    val songObj = sample.event.song
                    fillFeatureVector(songObj, sample.window, featureBuf)
                    var z2 = b2
                    for (h in 0 until HIDDEN_DIM) {
                        var sum = b1[h]
                        val row = w1[h]
                        for (d in 0 until EMBEDDING_DIM) {
                            sum += row[d] * featureBuf[d]
                        }
                        val act = max(0f, sum)
                        hiddenBuf[h] = act
                        z2 += w2[h] * act
                    }
                    val pred = sigmoid(z2)
                    val err = (pred - sample.target) * sample.recencyWeight
                    epochLoss += -(sample.target * ln(pred.coerceIn(1e-4f, 0.9999f)) +
                        (1f - sample.target) * ln((1f - pred).coerceIn(1e-4f, 0.9999f)))

                    val dZ2 = err
                    dxBuf.fill(0f)
                    for (h in 0 until HIDDEN_DIM) {
                        val dHidden = dZ2 * w2[h]
                        val gradW2 = dZ2 * hiddenBuf[h] + 0.001f * w2[h]
                        vW2[h] = MOMENTUM * vW2[h] + gradW2
                        w2[h] -= lr * vW2[h]

                        if (hiddenBuf[h] > 0f) {
                            vB1[h] = MOMENTUM * vB1[h] + dHidden * 0.5f
                            b1[h] -= lr * vB1[h]
                            val row = w1[h]
                            val vRow = vW1[h]
                            for (d in 0 until EMBEDDING_DIM) {
                                dxBuf[d] += dHidden * row[d]
                                val gradW1 = dHidden * featureBuf[d] + 0.001f * row[d]
                                vRow[d] = MOMENTUM * vRow[d] + gradW1
                                row[d] -= lr * vRow[d]
                            }
                        }
                    }
                    vB2 = MOMENTUM * vB2 + dZ2 * 0.5f
                    b2 -= lr * vB2

                    val winEmb = windowEmbeddings[sample.window.ordinal]
                    for (d in 0 until EMBEDDING_DIM) {
                        winEmb[d] -= lr * 0.35f * dxBuf[d]
                    }
                    if (songObj.artists.isNotEmpty()) {
                        val share = lr * 0.55f / songObj.artists.size
                        songObj.artists.forEach { artist ->
                            val emb = embeddingForArtist(artist.id)
                            for (d in 0 until EMBEDDING_DIM) {
                                emb[d] -= share * dxBuf[d]
                            }
                        }
                    }
                }
                totalLoss = epochLoss / samples.size.coerceAtLeast(1)
            }

            // Build Voyager-style L2-normalized User Taste Centroid from positive samples
            var centroidWeightSum = 0f
            for (sample in samples) {
                if (sample.target >= 0.55f) {
                    val w = sample.target * sample.recencyWeight
                    fillFeatureVector(sample.event.song, sample.window, featureBuf)
                    for (d in 0 until EMBEDDING_DIM) {
                        userCentroid[d] += featureBuf[d] * w
                    }
                    centroidWeightSum += w
                }
            }
            if (centroidWeightSum > 0f) {
                normalizeInPlace(userCentroid)
            }
        }

        // Stage 4: Multi-source parallel online discovery + Markov + UCB1 Explore/Exploit + MMR
        val localPool = forgotten + quickPicks + mostPlayed + recentSongs + events.map { it.song } + librarySongs
        val seedSongIds = (recentSongs.take(2) + mostPlayed.take(1) + forgotten.take(1)).map { it.id }.distinct().take(3)
        val topLearnedArtistIds =
            artistStats.entries
                .sortedByDescending { it.value.weightedScore }
                .map { it.key }
                .filter { it.startsWith("UC") }
                .take(2)

        val discoveredSongs = fetchMultiSourceDiscovery(seedSongIds = seedSongIds, topArtistIds = topLearnedArtistIds)
        val localIdSet = localPool.mapTo(HashSet()) { it.id }

        val candidateMap = LinkedHashMap<String, Song>()
        (discoveredSongs + localPool).forEach { song ->
            if (song.id !in dismissedIds) {
                candidateMap.putIfAbsent(song.id, song)
            }
        }

        val topArtistSet =
            artistStats.entries
                .sortedByDescending { it.value.weightedScore }
                .take(5)
                .map { it.key }
                .toSet()

        val activeAnchorArtistIds =
            (recentSongs.firstOrNull()?.artists ?: events.firstOrNull()?.song?.artists).orEmpty().map { it.id }
        val recentIds = events.take(6).map { it.song.id }.toSet()
        val totalPlays = events.size.coerceAtLeast(1)

        val rawScored =
            candidateMap.values.map { song ->
                val hybridScore = scoreSongHybrid(song, currentWindow, featureBuf)
                val boostedBonus = if (song.id in boostedIds) 0.14f else 0f
                val isNewOnline = song.id !in localIdSet
                val isSameTopArtist = song.artists.any { it.id in topArtistSet }

                // Markov session continuity from active anchor artist
                val markovBoost =
                    activeAnchorArtistIds.maxOfOrNull { anchorId ->
                        val row = artistTransitions[anchorId] ?: return@maxOfOrNull 0f
                        val maxRow = row.values.maxOrNull()?.coerceAtLeast(1f) ?: 1f
                        song.artists.maxOfOrNull { target -> (row[target.id] ?: 0f) / maxRow } ?: 0f
                    }?.let { it * 0.10f } ?: 0f

                // UCB1 Explore-vs-Exploit bandit bonus for low-observation / new tracks
                val minArtistObs = song.artists.minOfOrNull { artistPlayCounts[it.id] ?: 0 } ?: 0
                val ucbExplore = (sqrt((2.0 * ln((totalPlays + 2).toDouble())) / (minArtistObs + 1).toDouble()).toFloat() * 0.045f).coerceAtMost(0.11f)

                val skipPenalty = ((skipCounts[song.id] ?: 0) * 0.14f).coerceAtMost(0.32f)
                val recentPenalty = if (song.id in recentIds) 0.14f else 0f
                val discoveryBonus =
                    when {
                        isNewOnline && isSameTopArtist -> 0.15f
                        isNewOnline -> 0.09f
                        song in forgotten && song !in mostPlayed.take(5) -> 0.06f
                        else -> 0f
                    }

                val baseScore =
                    (hybridScore + boostedBonus + discoveryBonus + markovBoost + ucbExplore - skipPenalty - recentPenalty)
                        .coerceIn(0.35f, 0.99f)

                val reason =
                    when {
                        song.id in boostedIds -> "Boosted"
                        markovBoost >= 0.06f -> "Next in flow"
                        isNewOnline && isSameTopArtist -> "Same artist"
                        isNewOnline -> "Discover"
                        song in forgotten -> "Rediscover"
                        song.song.liked -> "Liked"
                        else -> currentWindow.label
                    }
                CandidateScore(song = song, score = baseScore, reason = reason)
            }

        val diverseRanked = applyArtistDiversityRerank(rawScored, limit = 14)

        val maxWindow = windowCounts.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val windowAffinities =
            ListeningWindow.entries.map { w ->
                TimeWindowAffinity(
                    window = w,
                    weight = (windowCounts[w.ordinal] / maxWindow).coerceIn(0.08f, 1f),
                    isCurrent = w == currentWindow,
                )
            }

        val topArtists =
            artistStats.values
                .sortedByDescending { it.weightedScore }
                .take(5)
                .map { acc ->
                    LearnedArtistAffinity(
                        id = acc.id,
                        name = acc.name,
                        thumbnailUrl = acc.thumbnailUrl,
                        affinityScore = (acc.weightedScore / max(1f, artistStats.values.maxOfOrNull { it.weightedScore } ?: 1f)).coerceIn(0f, 1f),
                        completionRate = (acc.completionSum / acc.count.coerceAtLeast(1)).coerceIn(0f, 1f),
                    )
                }

        val uniqueArtists = artistStats.size
        val uniqueSongs = events.map { it.song.id }.toSet().size
        val discoveryScore =
            if (events.isEmpty()) 0.5f else (uniqueSongs.toFloat() / events.size.toFloat()).coerceIn(0.15f, 0.95f)
        val confidence =
            min(
                98,
                (18 + (ln((events.size + 1).toDouble()) * 13.5)).toInt(),
            ).coerceIn(if (events.isEmpty()) 12 else 22, 98)

        val topEra = eraCounts.maxByOrNull { it.value }?.key
        artistLangSongs.forEach { (artistId, langMap) ->
            val totalDistinctSongs = langMap.values.sumOf { it.size }
            if (totalDistinctSongs >= 3) {
                val dominant = langMap.maxByOrNull { it.value.size }?.key
                if (dominant != null &&
                    dominant != "latin" &&
                    dominant != SteerLanguageDetector.UNKNOWN
                ) {
                    artistLanguages[artistId] = dominant
                }
            }
        }
        val avgCompletion =
            if (completionSamples > 0) ((totalCompletion / completionSamples) * 100f).toInt().coerceIn(0, 100) else 0

        return NekoTasteSnapshot(
            isReady = true,
            isTraining = false,
            eventsAnalyzed = events.size,
            uniqueArtistsLearned = uniqueArtists,
            confidencePercent = confidence,
            trainingLoss = totalLoss,
            currentWindow = currentWindow,
            timeOfDayAffinities = windowAffinities,
            topArtists = topArtists,
            topEraLabel = topEra,
            discoveryScore = discoveryScore,
            completionRatePercent = avgCompletion,
            recommendations = diverseRanked,
        )
    }

    private fun applyArtistDiversityRerank(
        candidates: List<CandidateScore>,
        limit: Int,
        repeatPenalty: Float = SteerProfile.DEFAULT_DIVERSITY_PENALTY,
    ): List<LearnedRecommendation> {
        val remaining = candidates.toMutableList()
        val artistCounts = HashMap<String, Int>()
        val selected = ArrayList<LearnedRecommendation>(limit)

        while (selected.size < limit && remaining.isNotEmpty()) {
            var bestIdx = 0
            var bestAdjusted = Float.NEGATIVE_INFINITY
            for (i in remaining.indices) {
                val c = remaining[i]
                val primaryArtist = c.song.artists.firstOrNull()?.id
                val repeatCount = primaryArtist?.let { artistCounts[it] ?: 0 } ?: 0
                val penalty = repeatCount * repeatPenalty
                val adjusted = c.score - penalty
                if (adjusted > bestAdjusted) {
                    bestAdjusted = adjusted
                    bestIdx = i
                }
            }
            val chosen = remaining.removeAt(bestIdx)
            chosen.song.artists.firstOrNull()?.id?.let { artistId ->
                artistCounts[artistId] = (artistCounts[artistId] ?: 0) + 1
            }
            val pct = (chosen.score * 100f).toInt().coerceIn(52, 99)
            selected.add(
                LearnedRecommendation(
                    song = chosen.song,
                    matchPercent = pct,
                    reasonTag = chosen.reason,
                    isBoosted = chosen.song.id in boostedIds,
                ),
            )
        }
        return selected
    }

    private fun fillFeatureVector(
        song: Song,
        window: ListeningWindow,
        out: FloatArray,
    ) {
        val winEmb = windowEmbeddings[window.ordinal]
        for (d in 0 until EMBEDDING_DIM) {
            out[d] = winEmb[d]
        }

        if (song.artists.isNotEmpty()) {
            val inv = 1f / song.artists.size
            song.artists.forEach { artist ->
                val emb = embeddingForArtist(artist.id)
                for (d in 0 until EMBEDDING_DIM) {
                    out[d] += emb[d] * inv
                }
            }
        }

        // Metadata / NLP token hashing (dims 14..19)
        val metaText = "${song.song.title} ${song.song.albumName.orEmpty()}".lowercase()
        val tokens = metaText.split(' ', '-', '(', ')', '&', ',').filter { it.length >= 3 }
        if (tokens.isNotEmpty()) {
            val tokenWeight = 0.25f / tokens.size
            tokens.forEach { token ->
                val slot = 14 + (token.hashCode() and 0x7FFFFFFF) % 6
                out[slot] += tokenWeight
            }
        }

        // Min-Max standardized continuous features (dims 20..23)
        val durNorm = ((song.song.duration.coerceIn(60, 480) - 60) / 420f) - 0.5f
        val eraNorm = song.song.year?.let { ((it - 1970).coerceIn(0, 60) / 60f) - 0.5f } ?: 0f
        val explicitNorm = if (song.song.explicit) 0.25f else -0.1f
        val likedNorm = if (song.song.liked || song.song.inLibrary != null) 0.3f else 0f
        out[20] += durNorm * 0.4f
        out[21] += eraNorm * 0.4f
        out[22] += explicitNorm
        out[23] += likedNorm

        normalizeInPlace(out)
    }

    private fun normalizeInPlace(vec: FloatArray) {
        var normSq = 0f
        for (d in vec.indices) normSq += vec[d] * vec[d]
        val norm = sqrt(normSq).coerceAtLeast(1e-4f)
        for (d in vec.indices) vec[d] /= norm
    }

    private fun scoreSongHybrid(
        song: Song,
        window: ListeningWindow,
        buffer: FloatArray,
    ): Float {
        fillFeatureVector(song, window, buffer)

        var z2 = b2
        for (h in 0 until HIDDEN_DIM) {
            var sum = b1[h]
            val row = w1[h]
            for (d in 0 until EMBEDDING_DIM) {
                sum += row[d] * buffer[d]
            }
            val act = max(0f, sum)
            z2 += w2[h] * act
        }
        val mlpScore = sigmoid(z2)

        var dot = 0f
        var centroidActive = 0f
        for (d in 0 until EMBEDDING_DIM) {
            dot += buffer[d] * userCentroid[d]
            centroidActive += userCentroid[d] * userCentroid[d]
        }
        return if (centroidActive > 1e-4f) {
            val cosine01 = ((dot + 1f) * 0.5f).coerceIn(0f, 1f)
            (0.62f * mlpScore + 0.38f * cosine01)
        } else {
            mlpScore
        }
    }

    suspend fun generateFlowQueue(
        mode: TasteFlowMode,
        limit: Int = 25,
    ): List<Song> =
        withContext(Dispatchers.Default) {
            if (!_snapshot.value.isReady) {
                trainAndRefresh(force = false)
            }
            val events = runCatching { database.events(limit = 400, offset = 0) }.getOrDefault(emptyList())
            val quickPicks = runCatching { database.quickPicks().first() }.getOrDefault(emptyList())
            val forgotten = runCatching { database.forgottenFavorites().first() }.getOrDefault(emptyList())
            val mostPlayed = runCatching { database.mostPlayedSongs(fromTimeStamp = 0L, limit = 80).first() }.getOrDefault(emptyList())
            val recentSongs = runCatching { database.recentSongs(limit = 50).first() }.getOrDefault(emptyList())
            val librarySongs = runCatching { database.allSongs().first().take(60) }.getOrDefault(emptyList())

            val localPool = quickPicks + recentSongs + forgotten + mostPlayed + events.map { it.song } + librarySongs
            val seedIds = (recentSongs.take(2) + mostPlayed.take(1)).map { it.id }.distinct().take(3)
            val topArtistIds = artistPlayCounts.entries.sortedByDescending { it.value }.map { it.key }.filter { it.startsWith("UC") }.take(2)
            val discoveredSongs = fetchMultiSourceDiscovery(seedSongIds = seedIds, topArtistIds = topArtistIds)
            val localIdSet = localPool.mapTo(HashSet()) { it.id }

            val candidateMap = LinkedHashMap<String, Song>()
            val sourceOrder =
                when (mode) {
                    TasteFlowMode.CURRENT_VIBE -> discoveredSongs + localPool
                    TasteFlowMode.REDISCOVERY -> forgotten + discoveredSongs + librarySongs + quickPicks + events.map { it.song } + mostPlayed
                    TasteFlowMode.COMFORT -> mostPlayed + quickPicks + recentSongs + discoveredSongs + events.map { it.song } + librarySongs
                    TasteFlowMode.FOCUS -> discoveredSongs + quickPicks + mostPlayed + forgotten + recentSongs + events.map { it.song } + librarySongs
                }
            sourceOrder.forEach { song ->
                if (song.id !in dismissedIds) {
                    candidateMap.putIfAbsent(song.id, song)
                }
            }

            val currentWindow = ListeningWindow.fromHour(LocalDateTime.now().hour)
            val recentIds = events.take(10).map { it.song.id }.toSet()
            val featureBuf = FloatArray(EMBEDDING_DIM)

            val scored =
                candidateMap.values.map { song ->
                    val base = scoreSongHybrid(song, currentWindow, featureBuf)
                    val isNew = song.id !in localIdSet
                    val modeBias =
                        when (mode) {
                            TasteFlowMode.CURRENT_VIBE ->
                                (if (isNew) 0.08f else 0f) - (if (song.id in recentIds) 0.12f else 0f)
                            TasteFlowMode.REDISCOVERY ->
                                (if (song in forgotten) 0.18f else 0f) + (if (isNew) 0.06f else 0f) - (if (song.id in recentIds) 0.22f else 0f)
                            TasteFlowMode.COMFORT ->
                                (if (song.song.liked) 0.14f else 0f) + (if (song in mostPlayed.take(25)) 0.12f else 0f)
                            TasteFlowMode.FOCUS ->
                                (if (song.song.duration >= 210) 0.14f else -0.04f) - (if (song.id in recentIds) 0.08f else 0f)
                        }
                    val boost = if (song.id in boostedIds) 0.12f else 0f
                    CandidateScore(song = song, score = base + modeBias + boost, reason = mode.label)
                }

            applyArtistDiversityRerank(scored, limit = limit).map { it.song }
        }

    fun learnedArtistLanguages(): Map<String, String> = artistLanguages.toMap()

    suspend fun generateSteeredQueue(
        steer: SteerProfile,
        seedSong: Song? = null,
        lastFmTags: Map<String, Set<String>> = emptyMap(),
        limit: Int = 18,
    ): List<Song> =
        withContext(Dispatchers.Default) {
            if (steer.isNeutral) {
                return@withContext generateFlowQueue(TasteFlowMode.CURRENT_VIBE, limit = limit)
            }
            if (!_snapshot.value.isReady) {
                trainAndRefresh(force = false)
            }
            val events = runCatching { database.events(limit = 400, offset = 0) }.getOrDefault(emptyList())
            val quickPicks = runCatching { database.quickPicks().first() }.getOrDefault(emptyList())
            val forgotten = runCatching { database.forgottenFavorites().first() }.getOrDefault(emptyList())
            val mostPlayed = runCatching { database.mostPlayedSongs(fromTimeStamp = 0L, limit = 80).first() }.getOrDefault(emptyList())
            val recentSongs = runCatching { database.recentSongs(limit = 50).first() }.getOrDefault(emptyList())
            val librarySongs = runCatching { database.allSongs().first().take(60) }.getOrDefault(emptyList())

            val localPool = quickPicks + recentSongs + forgotten + mostPlayed + events.map { it.song } + librarySongs
            val seedIds =
                buildList {
                    seedSong?.id?.let(::add)
                    recentSongs.take(2).forEach { add(it.id) }
                    mostPlayed.take(1).forEach { add(it.id) }
                }.distinct().take(3)
            val topArtistIds = artistPlayCounts.entries.sortedByDescending { it.value }.map { it.key }.filter { it.startsWith("UC") }.take(2)
            val discoveredSongs = fetchMultiSourceDiscovery(seedSongIds = seedIds, topArtistIds = topArtistIds)
            val anchorArtistIds =
                (seedSong?.artists ?: recentSongs.firstOrNull()?.artists).orEmpty().map { it.id }
            val (relatedArtistIds, relatedArtistSongs) =
                if (steer.relatedArtistsFallback) {
                    fetchRelatedArtistSongs(anchorArtistIds = anchorArtistIds, seedSongId = seedSong?.id)
                } else {
                    emptySet<String>() to emptyList()
                }
            val steerSeeds = fetchSteerSeedSongs(steer)

            val candidates =
                (relatedArtistSongs + steerSeeds + discoveredSongs + localPool)
                    .distinctBy { it.id }
                    .filter { it.id !in dismissedIds && it.id != seedSong?.id }
            val candidateLyrics = loadCachedLyricsMap(candidates.map { it.id })

            val recentIds = events.take(10).map { it.song.id }.toSet()
            val localIdSet = localPool.mapTo(HashSet()) { it.id }
            val mostPlayedIds = mostPlayed.take(25).mapTo(HashSet()) { it.id }

            rankCandidatesWithSteer(
                candidates = candidates,
                steer = steer,
                anchorArtistIds = anchorArtistIds,
                localIdSet = localIdSet,
                recentIds = recentIds,
                mostPlayedIds = mostPlayedIds,
                totalPlays = events.size.coerceAtLeast(1),
                lastFmTags = lastFmTags,
                lyricsBySongId = candidateLyrics,
                relatedArtistIds = relatedArtistIds,
                limit = limit,
            )
        }

    internal fun rankCandidatesWithSteer(
        candidates: List<Song>,
        steer: SteerProfile?,
        anchorArtistIds: List<String> = emptyList(),
        localIdSet: Set<String> = emptySet(),
        recentIds: Set<String> = emptySet(),
        mostPlayedIds: Set<String> = emptySet(),
        totalPlays: Int = 1,
        lastFmTags: Map<String, Set<String>> = emptyMap(),
        learnedLanguages: Map<String, String> = artistLanguages,
        lyricsBySongId: Map<String, String> = emptyMap(),
        relatedArtistIds: Set<String> = emptySet(),
        limit: Int = 18,
    ): List<Song> {
        val currentWindow = ListeningWindow.fromHour(LocalDateTime.now().hour)
        val featureBuf = FloatArray(EMBEDDING_DIM)
        val activeSteer = steer?.takeUnless { it.isNeutral }
        val filtered =
            if (activeSteer == null || activeSteer.sessionSkippedIds.isEmpty()) {
                candidates
            } else {
                candidates.filterNot { it.id in activeSteer.sessionSkippedIds }
            }

        val scored =
            filtered.map { song ->
                val base = scoreSongHybrid(song, currentWindow, featureBuf)
                val isNew = song.id !in localIdSet
                val recentPenalty = if (song.id in recentIds) 0.12f else 0f
                val boost = if (song.id in boostedIds) 0.12f else 0f

                if (activeSteer == null) {
                    val modeBias = (if (isNew) 0.08f else 0f) - recentPenalty
                    CandidateScore(song = song, score = base + modeBias + boost, reason = TasteFlowMode.CURRENT_VIBE.label)
                } else {
                    val markovRaw =
                        anchorArtistIds.maxOfOrNull { anchorId ->
                            val row = artistTransitions[anchorId] ?: return@maxOfOrNull 0f
                            val maxRow = row.values.maxOrNull()?.coerceAtLeast(1f) ?: 1f
                            song.artists.maxOfOrNull { target -> (row[target.id] ?: 0f) / maxRow } ?: 0f
                        }?.let { it * 0.10f } ?: 0f
                    val minArtistObs = song.artists.minOfOrNull { artistPlayCounts[it.id] ?: 0 } ?: 0
                    val ucbRaw = (sqrt((2.0 * ln((totalPlays + 2).toDouble())) / (minArtistObs + 1).toDouble()).toFloat() * 0.045f).coerceAtMost(0.11f)
                    val baselineScore = base + boost - recentPenalty + markovRaw + ucbRaw
                    val steerDelta =
                        NekoTasteSteerScorer.scoreAdjustment(
                            song = song,
                            steer = activeSteer,
                            isNew = isNew,
                            isMostPlayed = song.id in mostPlayedIds,
                            markovRaw = markovRaw,
                            ucbRaw = ucbRaw,
                            isRecent = song.id in recentIds,
                            lastFmTags = lastFmTags[song.id].orEmpty(),
                            learnedLanguages = learnedLanguages,
                            lyrics = lyricsBySongId[song.id],
                            relatedArtistIds = relatedArtistIds,
                        )
                    CandidateScore(song = song, score = baselineScore + steerDelta, reason = activeSteer.label)
                }
            }

        val penalty = activeSteer?.diversityPenalty ?: SteerProfile.DEFAULT_DIVERSITY_PENALTY
        return applyArtistDiversityRerank(scored, limit = limit, repeatPenalty = penalty).map { it.song }
    }

    private suspend fun loadCachedLyricsMap(songIds: Collection<String>): Map<String, String> {
        if (songIds.isEmpty()) return emptyMap()
        val result = HashMap<String, String>()
        songIds.distinct().chunked(250).forEach { chunk ->
            runCatching { database.getLyricsByIds(chunk) }
                .getOrDefault(emptyList())
                .forEach { entity ->
                    if (!entity.hasTranslationSource() &&
                        entity.lyrics.isNotBlank() &&
                        entity.lyrics != LyricsEntity.LYRICS_NOT_FOUND
                    ) {
                        result[entity.id] = entity.lyrics
                    }
                }
        }
        return result
    }

    private suspend fun fetchRelatedArtistSongs(
        anchorArtistIds: List<String>,
        seedSongId: String?,
    ): Pair<Set<String>, List<Song>> {
        val relatedArtistIds = LinkedHashSet<String>()
        val collectedSongs = LinkedHashMap<String, Song>()

        // 1. Learned Markov co-listening neighbors
        anchorArtistIds.forEach { anchorId ->
            artistTransitions[anchorId]
                ?.entries
                ?.sortedByDescending { it.value }
                ?.take(5)
                ?.forEach { relatedArtistIds.add(it.key) }
        }

        // 2. YouTube artist page related artists + YouTube.related cluster
        withTimeoutOrNull(4_000L) {
            withContext(Dispatchers.IO) {
                val primaryArtistId = anchorArtistIds.firstOrNull { it.startsWith("UC") }
                if (primaryArtistId != null) {
                    val artistPage = runCatching { YouTube.artist(primaryArtistId).getOrNull() }.getOrNull()
                    artistPage?.sections?.forEach { section ->
                        section.items.forEach { item ->
                            when (item) {
                                is ArtistItem -> relatedArtistIds.add(item.id)
                                is SongItem -> collectedSongs.putIfAbsent(item.id, item.toDiscoverySong())
                                else -> Unit
                            }
                        }
                    }
                }
                if (seedSongId != null) {
                    val nextRes = runCatching { YouTube.next(WatchEndpoint(videoId = seedSongId)).getOrNull() }.getOrNull()
                    nextRes?.relatedEndpoint?.let { relEp ->
                        val related = runCatching { YouTube.related(relEp).getOrNull() }.getOrNull()
                        related?.artists?.forEach { relatedArtistIds.add(it.id) }
                        related?.songs?.forEach { item -> collectedSongs.putIfAbsent(item.id, item.toDiscoverySong()) }
                    }
                }
                val ucRelated = relatedArtistIds.filter { it.startsWith("UC") && it !in anchorArtistIds }.take(3)
                coroutineScope {
                    ucRelated
                        .map { relId ->
                            async {
                                runCatching {
                                    YouTube.artist(relId).getOrNull()
                                        ?.sections
                                        ?.flatMap { it.items }
                                        ?.filterIsInstance<SongItem>()
                                        .orEmpty()
                                }.getOrDefault(emptyList())
                            }
                        }.awaitAll()
                        .flatten()
                        .forEach { item -> collectedSongs.putIfAbsent(item.id, item.toDiscoverySong()) }
                }
            }
        }
        return relatedArtistIds to collectedSongs.values.take(24)
    }

    private suspend fun fetchSteerSeedSongs(steer: SteerProfile): List<Song> {
        val queries =
            buildList {
                steer.searchQueryHint?.takeIf { it.isNotBlank() }?.let(::add)
                steer.moodSeedQueries.forEach { mood -> add("$mood music") }
            }.distinct().take(2)
        if (queries.isEmpty()) return emptyList()
        val collected = LinkedHashMap<String, Song>()
        withTimeoutOrNull(4_000L) {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    queries
                        .map { q ->
                            async {
                                runCatching {
                                    YouTube.search(q, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items
                                        ?.filterIsInstance<SongItem>()
                                        .orEmpty()
                                }.getOrDefault(emptyList())
                            }
                        }.awaitAll()
                        .flatten()
                        .forEach { item -> collected.putIfAbsent(item.id, item.toDiscoverySong()) }
                }
            }
        }
        return collected.values.take(24)
    }

    private suspend fun fetchMultiSourceDiscovery(
        seedSongIds: List<String>,
        topArtistIds: List<String>,
    ): List<Song> {
        if (seedSongIds.isEmpty() && topArtistIds.isEmpty()) return emptyList()
        val key = "${seedSongIds.joinToString(",")}|${topArtistIds.joinToString(",")}"
        val nowMs = System.currentTimeMillis()
        if (key == cachedDiscoveryKey && nowMs - cachedDiscoveryAtMs < 10 * 60 * 1000L && cachedDiscoverySongs.isNotEmpty()) {
            return cachedDiscoverySongs
        }

        val collected = LinkedHashMap<String, Song>()
        val seedSet = seedSongIds.toSet()

        withTimeoutOrNull(5000L) {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    val nextJobs =
                        seedSongIds.mapIndexed { idx, videoId ->
                            async {
                                val nextRes = runCatching { YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull() }.getOrNull()
                                val items = nextRes?.items.orEmpty().toMutableList()
                                // Expand primary seed into YouTube.related cluster
                                if (idx == 0) {
                                    nextRes?.relatedEndpoint?.let { relEp ->
                                        runCatching { YouTube.related(relEp).getOrNull()?.songs.orEmpty() }
                                            .getOrDefault(emptyList())
                                            .let { items.addAll(it) }
                                    }
                                }
                                items
                            }
                        }
                    val artistJobs =
                        topArtistIds.map { artistId ->
                            async {
                                runCatching {
                                    YouTube.artist(artistId).getOrNull()
                                        ?.sections
                                        ?.flatMap { it.items }
                                        ?.filterIsInstance<SongItem>()
                                        .orEmpty()
                                }.getOrDefault(emptyList())
                            }
                        }

                    (nextJobs + artistJobs).awaitAll().flatten()
                        .filter { it.id !in seedSet }
                        .forEach { item ->
                            collected.putIfAbsent(item.id, item.toDiscoverySong())
                        }
                }
            }
        }

        val result = collected.values.take(40)
        if (result.isNotEmpty()) {
            cachedDiscoveryKey = key
            cachedDiscoverySongs = result
            cachedDiscoveryAtMs = nowMs
        }
        return result
    }

    private fun SongItem.toDiscoverySong(): Song {
        val metadata = toMediaMetadata()
        return Song(
            song = metadata.toSongEntity(),
            artists =
                metadata.artists.mapIndexed { index, artist ->
                    ArtistEntity(
                        id = artist.id ?: "discover_${metadata.id}_artist_$index",
                        name = artist.name,
                        thumbnailUrl = artist.thumbnailUrl,
                    )
                },
        )
    }

    private fun sigmoid(x: Float): Float = (1f / (1f + exp(-x.coerceIn(-12f, 12f))))

    private data class CandidateScore(
        val song: Song,
        val score: Float,
        val reason: String,
    )

    private data class TrainingSample(
        val event: EventWithSong,
        val window: ListeningWindow,
        val target: Float,
        val recencyWeight: Float,
        val completion: Float,
    )

    private class ArtistStatsAccumulator(
        val id: String,
        val name: String,
        val thumbnailUrl: String?,
        var weightedScore: Float = 0f,
        var completionSum: Float = 0f,
        var count: Int = 0,
    )
}
