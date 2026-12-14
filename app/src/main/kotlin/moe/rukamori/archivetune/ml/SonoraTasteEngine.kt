/*
 * Sonora Neural Taste Engine — Compact on-device online-learning preference model.
 * Learns 16-dimensional artist/era/time-of-day embeddings and a 2-layer MLP scorer
 * directly from local listening history (play completion, skips, likes, and session time).
 */
package moe.rukamori.archivetune.ml

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.ArtistEntity
import moe.rukamori.archivetune.db.entities.EventWithSong
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.toMediaMetadata
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val EMBEDDING_DIM = 16
private const val HIDDEN_DIM = 12
private const val PREFS_NAME = "sonora_taste_feedback"
private const val KEY_BOOSTED_IDS = "boosted_song_ids"
private const val KEY_DISMISSED_IDS = "dismissed_song_ids"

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

data class SonoraTasteSnapshot(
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
class SonoraTasteEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val _snapshot = MutableStateFlow(SonoraTasteSnapshot())
    val snapshot: StateFlow<SonoraTasteSnapshot> = _snapshot.asStateFlow()

    // Compact 2-layer MLP weights (16 -> 12 -> 1)
    private val w1 = Array(HIDDEN_DIM) { FloatArray(EMBEDDING_DIM) }
    private val b1 = FloatArray(HIDDEN_DIM)
    private val w2 = FloatArray(HIDDEN_DIM)
    private var b2 = 0f

    private val artistEmbeddings = HashMap<String, FloatArray>()
    private val windowEmbeddings = Array(ListeningWindow.entries.size) { FloatArray(EMBEDDING_DIM) }
    private val boostedIds = LinkedHashSet<String>()
    private val dismissedIds = LinkedHashSet<String>()
    private var cachedDiscoverySeedKey: String? = null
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
                w1[h][d] = (((h * 31 + d * 17) % 19) - 9) * 0.04f
            }
            b1[h] = 0.02f
            w2[h] = (((h * 13) % 15) - 7) * 0.05f
        }
        b2 = 0f
        ListeningWindow.entries.forEachIndexed { idx, _ ->
            for (d in 0 until EMBEDDING_DIM) {
                windowEmbeddings[idx][d] = (((idx * 23 + d * 11) % 17) - 8) * 0.03f
            }
        }
    }

    private fun embeddingForArtist(artistId: String): FloatArray =
        artistEmbeddings.getOrPut(artistId) {
            val h = artistId.hashCode()
            FloatArray(EMBEDDING_DIM) { d ->
                val v = ((h xor (d * 0x9E3779B9.toInt())) and 0xFF) / 255f - 0.5f
                v * 0.25f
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

    private suspend fun runTrainingPass(): SonoraTasteSnapshot {
        val events = runCatching { database.events(limit = 600, offset = 0) }.getOrDefault(emptyList())
        val quickPicks = runCatching { database.quickPicks().first() }.getOrDefault(emptyList())
        val forgotten = runCatching { database.forgottenFavorites().first() }.getOrDefault(emptyList())
        val mostPlayed = runCatching { database.mostPlayedSongs(fromTimeStamp = 0L, limit = 60).first() }.getOrDefault(emptyList())
        val recentSongs = runCatching { database.recentSongs(limit = 50).first() }.getOrDefault(emptyList())
        val librarySongs = runCatching { database.allSongs().first().take(60) }.getOrDefault(emptyList())

        val now = LocalDateTime.now()
        val currentWindow = ListeningWindow.fromHour(now.hour)

        // Reset weights for clean reproducible pass
        artistEmbeddings.clear()
        initDeterministicWeights()

        val windowCounts = FloatArray(ListeningWindow.entries.size)
        val artistStats = HashMap<String, ArtistStatsAccumulator>()
        val eraCounts = HashMap<String, Int>()
        var totalCompletion = 0f
        var completionSamples = 0
        var totalLoss = 0f

        // Build training samples from events
        val learningRate = 0.045f
        val epochs = if (events.size > 120) 2 else 3

        val samples = events.map { ev ->
            val song = ev.song.song
            val durationMs = (song.duration.coerceAtLeast(1) * 1000L).toFloat()
            val completion = (ev.event.playTime.toFloat() / durationMs).coerceIn(0f, 1.2f)
            val baseTarget =
                when {
                    song.id in dismissedIds -> 0.05f
                    song.id in boostedIds -> 0.98f
                    song.liked -> 0.92f
                    completion >= 0.72f -> 0.85f
                    completion >= 0.35f -> 0.58f
                    else -> 0.16f
                }
            val daysAgo = ChronoUnit.DAYS.between(ev.event.timestamp, now).coerceIn(0L, 180L)
            val recencyWeight = exp(-daysAgo / 45.0).toFloat().coerceIn(0.2f, 1f)
            val win = ListeningWindow.fromHour(ev.event.timestamp.hour)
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

        // Online SGD updates over the 2-layer MLP + embeddings (reusing scratch buffers to avoid GC pressure)
        if (samples.isNotEmpty()) {
            val featureBuf = FloatArray(EMBEDDING_DIM)
            val hiddenBuf = FloatArray(HIDDEN_DIM)
            val dxBuf = FloatArray(EMBEDDING_DIM)
            repeat(epochs) {
                var epochLoss = 0f
                for (sample in samples) {
                    val artistIds = sample.event.song.artists.map { it.id }
                    fillFeatureVector(artistIds, sample.window, sample.event.song.song.year, featureBuf)
                    var z2 = b2
                    for (h in 0 until HIDDEN_DIM) {
                        var sum = b1[h]
                        val row = w1[h]
                        for (d in 0 until EMBEDDING_DIM) {
                            sum += row[d] * featureBuf[d]
                        }
                        val act = max(0f, sum) // ReLU
                        hiddenBuf[h] = act
                        z2 += w2[h] * act
                    }
                    val pred = sigmoid(z2)
                    val err = (pred - sample.target) * sample.recencyWeight
                    epochLoss += -(sample.target * ln(pred.coerceIn(1e-4f, 0.9999f)) +
                        (1f - sample.target) * ln((1f - pred).coerceIn(1e-4f, 0.9999f)))

                    // Backprop
                    val dZ2 = err
                    dxBuf.fill(0f)
                    for (h in 0 until HIDDEN_DIM) {
                        val dHidden = dZ2 * w2[h]
                        w2[h] -= learningRate * (dZ2 * hiddenBuf[h] + 0.001f * w2[h])
                        if (hiddenBuf[h] > 0f) {
                            b1[h] -= learningRate * dHidden * 0.5f
                            val row = w1[h]
                            for (d in 0 until EMBEDDING_DIM) {
                                dxBuf[d] += dHidden * row[d]
                                row[d] -= learningRate * (dHidden * featureBuf[d] + 0.001f * row[d])
                            }
                        }
                    }
                    b2 -= learningRate * dZ2 * 0.5f

                    // Update embeddings
                    val winEmb = windowEmbeddings[sample.window.ordinal]
                    for (d in 0 until EMBEDDING_DIM) {
                        winEmb[d] -= learningRate * 0.35f * dxBuf[d]
                    }
                    if (artistIds.isNotEmpty()) {
                        val share = learningRate * 0.5f / artistIds.size
                        artistIds.forEach { aId ->
                            val emb = embeddingForArtist(aId)
                            for (d in 0 until EMBEDDING_DIM) {
                                emb[d] -= share * dxBuf[d]
                            }
                        }
                    }
                }
                totalLoss = epochLoss / samples.size.coerceAtLeast(1)
            }
        }

        // Candidate pool for "Learned For You" (local + fresh same-artist / related online discovery)
        val localPool = forgotten + quickPicks + mostPlayed + recentSongs + events.map { it.song } + librarySongs
        val localSeedIds = (recentSongs.take(2) + mostPlayed.take(1) + events.take(1).map { it.song }).map { it.id }.distinct().take(2)
        val discoveredSongs = fetchOnlineDiscoverySongs(seedSongIds = localSeedIds)
        val localIdSet = localPool.mapTo(HashSet()) { it.id }

        val candidateMap = LinkedHashMap<String, Song>()
        (discoveredSongs + localPool).forEach { song ->
            if (song.id !in dismissedIds) {
                candidateMap.putIfAbsent(song.id, song)
            }
        }

        val topArtistIds =
            artistStats.entries
                .sortedByDescending { it.value.weightedScore }
                .take(4)
                .map { it.key }
                .toSet()

        val recentIds = events.take(6).map { it.song.id }.toSet()
        val scored =
            candidateMap.values.map { song ->
                val rawScore = scoreSong(song, currentWindow)
                val boostedBonus = if (song.id in boostedIds) 0.14f else 0f
                val isNewOnline = song.id !in localIdSet
                val isSameTopArtist = song.artists.any { it.id in topArtistIds }
                val discoveryBonus =
                    when {
                        isNewOnline && isSameTopArtist -> 0.16f
                        isNewOnline -> 0.10f
                        song in forgotten && song !in mostPlayed.take(5) -> 0.06f
                        else -> 0f
                    }
                val recentPenalty = if (song.id in recentIds) 0.14f else 0f
                val finalScore = (rawScore + boostedBonus + discoveryBonus - recentPenalty).coerceIn(0.35f, 0.99f)
                val matchPct = (finalScore * 100f).toInt().coerceIn(52, 99)
                val reason =
                    when {
                        song.id in boostedIds -> "Boosted"
                        isNewOnline && isSameTopArtist -> "Same artist"
                        isNewOnline -> "Discover"
                        song in forgotten -> "Rediscover"
                        song.song.liked -> "Liked"
                        else -> currentWindow.label
                    }
                LearnedRecommendation(
                    song = song,
                    matchPercent = matchPct,
                    reasonTag = reason,
                    isBoosted = song.id in boostedIds,
                )
            }.sortedByDescending { it.matchPercent }
                .take(14)

        // Normalize window affinities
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
        val avgCompletion =
            if (completionSamples > 0) ((totalCompletion / completionSamples) * 100f).toInt().coerceIn(0, 100) else 0

        return SonoraTasteSnapshot(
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
            recommendations = scored,
        )
    }

    private fun fillFeatureVector(
        artistIds: List<String>,
        window: ListeningWindow,
        year: Int?,
        out: FloatArray,
    ) {
        val winEmb = windowEmbeddings[window.ordinal]
        for (d in 0 until EMBEDDING_DIM) {
            out[d] = winEmb[d]
        }
        if (artistIds.isNotEmpty()) {
            val inv = 1f / artistIds.size
            artistIds.forEach { aId ->
                val emb = embeddingForArtist(aId)
                for (d in 0 until EMBEDDING_DIM) {
                    out[d] += emb[d] * inv
                }
            }
        }
        // Encode era signal into last dim
        val eraNorm = year?.let { ((it - 1970).coerceIn(0, 60) / 60f) - 0.5f } ?: 0f
        out[EMBEDDING_DIM - 1] += eraNorm * 0.3f

        // L2 normalize for stable gradients
        var normSq = 0f
        for (d in 0 until EMBEDDING_DIM) normSq += out[d] * out[d]
        val norm = sqrt(normSq).coerceAtLeast(1e-4f)
        for (d in 0 until EMBEDDING_DIM) out[d] /= norm
    }

    private fun scoreSong(
        song: Song,
        window: ListeningWindow,
    ): Float {
        val x = FloatArray(EMBEDDING_DIM)
        fillFeatureVector(song.artists.map { it.id }, window, song.song.year, x)
        var z2 = b2
        for (h in 0 until HIDDEN_DIM) {
            var sum = b1[h]
            val row = w1[h]
            for (d in 0 until EMBEDDING_DIM) {
                sum += row[d] * x[d]
            }
            val act = max(0f, sum)
            z2 += w2[h] * act
        }
        return sigmoid(z2)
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
            val seedIds = (recentSongs.take(2) + mostPlayed.take(1)).map { it.id }.distinct().take(2)
            val discoveredSongs = fetchOnlineDiscoverySongs(seedSongIds = seedIds)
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

            candidateMap.values
                .map { song ->
                    val base = scoreSongWithBuffer(song, currentWindow, featureBuf)
                    val modeBias =
                        when (mode) {
                            TasteFlowMode.CURRENT_VIBE -> if (song.id in recentIds) -0.10f else 0.04f
                            TasteFlowMode.REDISCOVERY ->
                                (if (song in forgotten) 0.18f else 0f) - (if (song.id in recentIds) 0.22f else 0f)
                            TasteFlowMode.COMFORT ->
                                (if (song.song.liked) 0.14f else 0f) + (if (song in mostPlayed.take(25)) 0.12f else 0f)
                            TasteFlowMode.FOCUS ->
                                (if (song.song.duration >= 210) 0.14f else -0.04f) - (if (song.id in recentIds) 0.08f else 0f)
                        }
                    val boost = if (song.id in boostedIds) 0.12f else 0f
                    song to (base + modeBias + boost)
                }.sortedByDescending { it.second }
                .take(limit)
                .map { it.first }
        }

    private fun scoreSongWithBuffer(
        song: Song,
        window: ListeningWindow,
        buffer: FloatArray,
    ): Float {
        fillFeatureVector(song.artists.map { it.id }, window, song.song.year, buffer)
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
        return sigmoid(z2)
    }

    private suspend fun fetchOnlineDiscoverySongs(seedSongIds: List<String>): List<Song> {
        if (seedSongIds.isEmpty()) return emptyList()
        val seedKey = seedSongIds.joinToString(",")
        val nowMs = System.currentTimeMillis()
        if (seedKey == cachedDiscoverySeedKey && nowMs - cachedDiscoveryAtMs < 10 * 60 * 1000L && cachedDiscoverySongs.isNotEmpty()) {
            return cachedDiscoverySongs
        }
        val collected = LinkedHashMap<String, Song>()
        withTimeoutOrNull(4500L) {
            withContext(Dispatchers.IO) {
                seedSongIds.forEach { videoId ->
                    runCatching {
                        YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull()?.items.orEmpty()
                    }.getOrDefault(emptyList())
                        .filter { it.id != videoId }
                        .forEach { item ->
                            collected.putIfAbsent(item.id, item.toDiscoverySong())
                        }
                }
            }
        }
        val result = collected.values.take(30)
        if (result.isNotEmpty()) {
            cachedDiscoverySeedKey = seedKey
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
