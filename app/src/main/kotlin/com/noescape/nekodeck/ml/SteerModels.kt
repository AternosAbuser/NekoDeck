/*
 * NekoDeck (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package com.noescape.nekodeck.ml

import com.noescape.nekodeck.db.entities.Song

enum class SteerSource {
    CHIP,
    AI_TEXT,
    LOCAL_PARSE,
}

enum class SteerChipPreset(val label: String) {
    MORE_ENERGY("More energy"),
    CHILL_IT_DOWN("Chill it down"),
    LANGUAGE_LOCK("Only current language"),
    SURPRISE_ME("Surprise me"),
    BACK_TO_FAVORITES("Back to my favorites"),
}

/**
 * Transient, session-only steering overlay for [NekoTasteEngine].
 * All multipliers are neutral by default so a neutral profile produces
 * identical rankings to baseline Taste scoring.
 */
data class SteerProfile(
    val id: String = "neutral",
    val label: String = "",
    val source: SteerSource = SteerSource.CHIP,
    val energyDelta: Float = 0f,
    val noveltyBias: Float = 0f,
    val markovWeightMultiplier: Float = 1f,
    val diversityPenalty: Float = DEFAULT_DIVERSITY_PENALTY,
    val languageFilter: String? = null,
    val includeKeywords: List<String> = emptyList(),
    val excludeKeywords: List<String> = emptyList(),
    val moodSeedQueries: List<String> = emptyList(),
    val searchQueryHint: String? = null,
    val maxTracksRemaining: Int = DEFAULT_MAX_TRACKS,
    val sessionSkippedIds: Set<String> = emptySet(),
) {
    val isNeutral: Boolean
        get() =
            energyDelta == 0f &&
                noveltyBias == 0f &&
                markovWeightMultiplier == 1f &&
                diversityPenalty == DEFAULT_DIVERSITY_PENALTY &&
                languageFilter == null &&
                includeKeywords.isEmpty() &&
                excludeKeywords.isEmpty() &&
                moodSeedQueries.isEmpty() &&
                searchQueryHint == null &&
                sessionSkippedIds.isEmpty()

    companion object {
        const val DEFAULT_DIVERSITY_PENALTY = 0.085f
        const val DEFAULT_MAX_TRACKS = 12
        val Neutral = SteerProfile()
    }
}

object SteerPresets {
    fun fromChip(
        preset: SteerChipPreset,
        currentSongTitle: String? = null,
        currentArtistIds: List<String> = emptyList(),
        learnedArtistLanguages: Map<String, String> = emptyMap(),
    ): SteerProfile =
        when (preset) {
            SteerChipPreset.MORE_ENERGY ->
                SteerProfile(
                    id = "chip_more_energy",
                    label = preset.label,
                    source = SteerSource.CHIP,
                    energyDelta = 0.8f,
                    noveltyBias = 0.15f,
                    markovWeightMultiplier = 0.8f,
                    includeKeywords = HIGH_ENERGY_KEYWORDS,
                    moodSeedQueries = listOf("Energize", "Workout"),
                )

            SteerChipPreset.CHILL_IT_DOWN ->
                SteerProfile(
                    id = "chip_chill",
                    label = preset.label,
                    source = SteerSource.CHIP,
                    energyDelta = -0.8f,
                    noveltyBias = -0.1f,
                    markovWeightMultiplier = 1.3f,
                    includeKeywords = CHILL_KEYWORDS,
                    excludeKeywords = listOf("remix", "phonk", "workout", "gym"),
                    moodSeedQueries = listOf("Chill", "Sleep"),
                )

            SteerChipPreset.LANGUAGE_LOCK -> {
                val detected =
                    SteerLanguageDetector.detectFromTitleOrArtists(
                        title = currentSongTitle.orEmpty(),
                        artistIds = currentArtistIds,
                        learnedArtistLanguages = learnedArtistLanguages,
                    ) ?: "punjabi"
                val displayLang = detected.replaceFirstChar { it.uppercaseChar() }
                SteerProfile(
                    id = "chip_language_$detected",
                    label = "Only $displayLang",
                    source = SteerSource.CHIP,
                    markovWeightMultiplier = 1.1f,
                    diversityPenalty = 0.06f,
                    languageFilter = detected,
                    searchQueryHint = "$detected music",
                )
            }

            SteerChipPreset.SURPRISE_ME ->
                SteerProfile(
                    id = "chip_surprise",
                    label = preset.label,
                    source = SteerSource.CHIP,
                    noveltyBias = 0.9f,
                    markovWeightMultiplier = 0.4f,
                    diversityPenalty = 0.16f,
                )

            SteerChipPreset.BACK_TO_FAVORITES ->
                SteerProfile(
                    id = "chip_favorites",
                    label = preset.label,
                    source = SteerSource.CHIP,
                    noveltyBias = -0.85f,
                    markovWeightMultiplier = 1.2f,
                    diversityPenalty = 0.07f,
                )
        }

    internal val HIGH_ENERGY_KEYWORDS =
        listOf("remix", "hype", "fast", "club", "gym", "bass", "phonk", "party", "workout", "dance", "edm", "bhangra")

    internal val CHILL_KEYWORDS =
        listOf("acoustic", "lofi", "lo-fi", "chill", "ambient", "slowed", "piano", "unplugged", "sleep", "soft", "rain")
}

object SteerLanguageDetector {
    fun detectScriptLanguage(text: String): String? {
        if (text.isBlank()) return null
        var gurmukhi = 0
        var devanagari = 0
        var hangul = 0
        var japanese = 0
        var arabic = 0
        var cyrillic = 0
        var latin = 0
        for (ch in text) {
            val code = ch.code
            when {
                code in 0x0A00..0x0A7F -> gurmukhi++
                code in 0x0900..0x097F -> devanagari++
                code in 0xAC00..0xD7AF || code in 0x1100..0x11FF -> hangul++
                code in 0x3040..0x30FF || code in 0x4E00..0x9FFF -> japanese++
                code in 0x0600..0x06FF -> arabic++
                code in 0x0400..0x04FF -> cyrillic++
                ch.isLetter() && code < 0x0250 -> latin++
            }
        }
        return when {
            gurmukhi > 0 -> "punjabi"
            devanagari > 0 -> "hindi"
            hangul > 0 -> "korean"
            japanese > 0 -> "japanese"
            arabic > 0 -> "arabic"
            cyrillic > 0 -> "russian"
            latin > 0 -> "latin"
            else -> null
        }
    }

    fun detectFromTitleOrArtists(
        title: String,
        artistIds: List<String>,
        learnedArtistLanguages: Map<String, String>,
    ): String? {
        val script = detectScriptLanguage(title)
        if (script != null && script != "latin") return script
        for (artistId in artistIds) {
            val learned = learnedArtistLanguages[artistId]
            if (!learned.isNullOrBlank() && learned != "latin") return learned
        }
        return script
    }

    fun matchesLanguage(
        song: Song,
        targetLanguage: String,
        learnedArtistLanguages: Map<String, String>,
    ): Boolean {
        val normalized = targetLanguage.trim().lowercase()
        val script = detectScriptLanguage(song.song.title)
        if (script == normalized) return true
        if (normalized == "english" && script == "latin") {
            val anyNonLatinArtist = song.artists.any { artist ->
                val learned = learnedArtistLanguages[artist.id]
                learned != null && learned != "latin" && learned != "english"
            }
            if (!anyNonLatinArtist) return true
        }
        return song.artists.any { artist ->
            learnedArtistLanguages[artist.id]?.equals(normalized, ignoreCase = true) == true
        }
    }
}

data class SteerableQueueItem(
    val mediaId: String,
    val isRecommended: Boolean,
)

object SteerQueuePartition {
    /**
     * Returns indices (in [items]) of upcoming auto-recommended items after [currentIndex].
     * Manually queued items (isRecommended == false) are never included.
     */
    fun upcomingAutoRecommendedIndices(
        items: List<SteerableQueueItem>,
        currentIndex: Int,
    ): List<Int> {
        if (currentIndex < 0 || currentIndex >= items.lastIndex) return emptyList()
        val result = ArrayList<Int>()
        for (i in (currentIndex + 1) until items.size) {
            if (items[i].isRecommended) {
                result.add(i)
            }
        }
        return result
    }

    /**
     * Replaces only upcoming auto-recommended items with [replacement], preserving the current
     * track, prior items, and all manually queued upcoming items in their relative order.
     */
    fun replaceUpcomingAutoRecommended(
        items: List<SteerableQueueItem>,
        currentIndex: Int,
        replacement: List<SteerableQueueItem>,
    ): List<SteerableQueueItem> {
        if (items.isEmpty() || currentIndex !in items.indices) return items
        val prefix = items.subList(0, currentIndex + 1)
        val manualUpcoming = items.subList(currentIndex + 1, items.size).filter { !it.isRecommended }
        return prefix + manualUpcoming + replacement
    }
}

internal object NekoTasteSteerScorer {
    fun scoreAdjustment(
        song: Song,
        steer: SteerProfile,
        isNew: Boolean,
        isMostPlayed: Boolean,
        markovRaw: Float,
        ucbRaw: Float,
        isRecent: Boolean,
        lastFmTags: Set<String> = emptySet(),
        learnedLanguages: Map<String, String> = emptyMap(),
    ): Float {
        if (steer.isNeutral) return 0f

        val markovTerm = markovRaw * (steer.markovWeightMultiplier - 1f)
        val ucbMultiplier = (1f + steer.noveltyBias * 1.5f).coerceIn(0f, 2.5f)
        val noveltyTerm =
            (ucbRaw * (ucbMultiplier - 1f)) +
                (if (steer.noveltyBias > 0.15f && isNew) 0.22f * steer.noveltyBias else 0f) +
                (if (steer.noveltyBias < -0.15f) {
                    val favBonus = (if (song.song.liked) 0.20f else 0f) + (if (isMostPlayed) 0.18f else 0f)
                    favBonus * (-steer.noveltyBias)
                } else {
                    0f
                }) -
                (if (steer.noveltyBias > 0.4f && isMostPlayed) 0.15f else 0f)

        val metaLower = "${song.song.title} ${song.song.albumName.orEmpty()}".lowercase()
        val tagsLower = lastFmTags.map { it.lowercase() }
        val energyTerm =
            if (steer.energyDelta != 0f) {
                val highHit = SteerPresets.HIGH_ENERGY_KEYWORDS.count { kw -> kw in metaLower || tagsLower.any { kw in it } }
                val chillHit = SteerPresets.CHILL_KEYWORDS.count { kw -> kw in metaLower || tagsLower.any { kw in it } }
                val durationHint =
                    when {
                        song.song.duration in 90..210 -> 0.06f
                        song.song.duration >= 230 -> -0.06f
                        else -> 0f
                    }
                val rawEnergySignal = (highHit * 0.14f - chillHit * 0.14f + durationHint).coerceIn(-0.45f, 0.45f)
                rawEnergySignal * steer.energyDelta
            } else {
                0f
            }

        val includeTerm =
            if (steer.includeKeywords.isNotEmpty()) {
                val hits = steer.includeKeywords.count { kw -> kw in metaLower || tagsLower.any { kw in it } }
                (hits * 0.10f).coerceAtMost(0.28f)
            } else {
                0f
            }
        val excludeTerm =
            if (steer.excludeKeywords.isNotEmpty()) {
                val hits = steer.excludeKeywords.count { kw -> kw in metaLower || tagsLower.any { kw in it } }
                (hits * 0.22f).coerceAtMost(0.44f)
            } else {
                0f
            }

        val languageTerm =
            steer.languageFilter?.let { lang ->
                if (SteerLanguageDetector.matchesLanguage(song, lang, learnedLanguages)) 0.35f else -0.40f
            } ?: 0f

        val extraRecentPenalty = if (steer.noveltyBias > 0.4f && isRecent) 0.18f else 0f

        return markovTerm + noveltyTerm + energyTerm + includeTerm - excludeTerm + languageTerm - extraRecentPenalty
    }

    fun rankCandidates(
        candidates: List<Song>,
        baseScores: Map<String, Float>,
        steer: SteerProfile?,
        localIdSet: Set<String> = emptySet(),
        recentIds: Set<String> = emptySet(),
        mostPlayedIds: Set<String> = emptySet(),
        markovBySongId: Map<String, Float> = emptyMap(),
        ucbBySongId: Map<String, Float> = emptyMap(),
        lastFmTags: Map<String, Set<String>> = emptyMap(),
        learnedLanguages: Map<String, String> = emptyMap(),
        limit: Int = 18,
    ): List<Song> {
        val activeSteer = steer?.takeUnless { it.isNeutral }
        val filtered =
            if (activeSteer == null || activeSteer.sessionSkippedIds.isEmpty()) {
                candidates
            } else {
                candidates.filterNot { it.id in activeSteer.sessionSkippedIds }
            }

        val scored =
            filtered.map { song ->
                val base = baseScores[song.id] ?: 0.5f
                val delta =
                    if (activeSteer == null) {
                        0f
                    } else {
                        scoreAdjustment(
                            song = song,
                            steer = activeSteer,
                            isNew = song.id !in localIdSet,
                            isMostPlayed = song.id in mostPlayedIds,
                            markovRaw = markovBySongId[song.id] ?: 0f,
                            ucbRaw = ucbBySongId[song.id] ?: 0f,
                            isRecent = song.id in recentIds,
                            lastFmTags = lastFmTags[song.id].orEmpty(),
                            learnedLanguages = learnedLanguages,
                        )
                    }
                song to (base + delta)
            }

        val repeatPenalty = activeSteer?.diversityPenalty ?: SteerProfile.DEFAULT_DIVERSITY_PENALTY
        val remaining = scored.toMutableList()
        val artistCounts = HashMap<String, Int>()
        val selected = ArrayList<Song>(limit)

        while (selected.size < limit && remaining.isNotEmpty()) {
            var bestIdx = 0
            var bestAdjusted = Float.NEGATIVE_INFINITY
            for (i in remaining.indices) {
                val (song, score) = remaining[i]
                val primaryArtist = song.artists.firstOrNull()?.id
                val repeatCount = primaryArtist?.let { artistCounts[it] ?: 0 } ?: 0
                val adjusted = score - (repeatCount * repeatPenalty)
                if (adjusted > bestAdjusted) {
                    bestAdjusted = adjusted
                    bestIdx = i
                }
            }
            val (chosen, _) = remaining.removeAt(bestIdx)
            chosen.artists.firstOrNull()?.id?.let { artistId ->
                artistCounts[artistId] = (artistCounts[artistId] ?: 0) + 1
            }
            selected.add(chosen)
        }
        return selected
    }
}
