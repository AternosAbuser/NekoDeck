package com.noescape.nekodeck.ml

import com.noescape.nekodeck.db.entities.ArtistEntity
import com.noescape.nekodeck.db.entities.Song
import com.noescape.nekodeck.db.entities.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NekoTasteSteerTest {
    private fun song(
        id: String,
        title: String,
        artistId: String = "UC_$id",
        artistName: String = "Artist $id",
        duration: Int = 180,
        liked: Boolean = false,
        albumName: String? = null,
    ): Song =
        Song(
            song =
                SongEntity(
                    id = id,
                    title = title,
                    duration = duration,
                    liked = liked,
                    albumName = albumName,
                ),
            artists = listOf(ArtistEntity(id = artistId, name = artistName)),
        )

    @Test
    fun neutralProfileProducesIdenticalRankings() {
        val candidates =
            listOf(
                song("a", "Midnight City", duration = 240, liked = true),
                song("b", "Gym Remix Bass", duration = 160),
                song("c", "Lofi Rain Ambient", duration = 260),
                song("d", "295", artistId = "UC_punjabi", artistName = "Sidhu"),
            )
        val baseScores = mapOf("a" to 0.85f, "b" to 0.72f, "c" to 0.65f, "d" to 0.58f)

        val baseline =
            NekoTasteSteerScorer.rankCandidates(
                candidates = candidates,
                baseScores = baseScores,
                steer = null,
            )
        val withNeutral =
            NekoTasteSteerScorer.rankCandidates(
                candidates = candidates,
                baseScores = baseScores,
                steer = SteerProfile.Neutral,
            )

        assertTrue(SteerProfile.Neutral.isNeutral)
        assertEquals(baseline.map { it.id }, withNeutral.map { it.id })
        assertEquals(listOf("a", "b", "c", "d"), withNeutral.map { it.id })
    }

    @Test
    fun moreEnergyChipPromotesHighEnergyAndLastFmTaggedTracks() {
        val chill = song("chill", "Late Night Acoustic Lofi", duration = 270)
        val hype = song("hype", "Club Bass Remix", duration = 165)
        val tagged = song("tagged", "Midnight Drive", duration = 175)
        val candidates = listOf(chill, hype, tagged)
        val baseScores = mapOf("chill" to 0.82f, "hype" to 0.70f, "tagged" to 0.71f)
        val lastFmTags = mapOf("tagged" to setOf("workout", "electronic"))

        val steer = SteerPresets.fromChip(SteerChipPreset.MORE_ENERGY)
        val ranked =
            NekoTasteSteerScorer.rankCandidates(
                candidates = candidates,
                baseScores = baseScores,
                steer = steer,
                lastFmTags = lastFmTags,
            )

        assertEquals("hype", ranked.first().id)
        assertTrue(ranked.indexOfFirst { it.id == "tagged" } < ranked.indexOfFirst { it.id == "chill" })
    }

    @Test
    fun chillItDownChipPromotesChillAndDemotesHighEnergyTracks() {
        val hype = song("hype", "Phonk Gym Workout Remix", duration = 150)
        val chill = song("chill", "Soft Piano Acoustic Sleep", duration = 260)
        val candidates = listOf(hype, chill)
        val baseScores = mapOf("hype" to 0.85f, "chill" to 0.68f)

        val steer = SteerPresets.fromChip(SteerChipPreset.CHILL_IT_DOWN)
        val ranked =
            NekoTasteSteerScorer.rankCandidates(
                candidates = candidates,
                baseScores = baseScores,
                steer = steer,
            )

        assertEquals(listOf("chill", "hype"), ranked.map { it.id })
    }

    @Test
    fun languageLockChipUsesScriptAndLearnedArtistLanguage() {
        val english = song("en", "Midnight Echoes", artistId = "UC_en")
        val punjabiScript = song("pa_script", "ਸਿੱਧੂ", artistId = "UC_pa1")
        val punjabiLatin = song("pa_latin", "So High", artistId = "UC_pa_learned")
        val learnedLanguages = mapOf("UC_pa_learned" to "punjabi")

        val steer =
            SteerPresets.fromChip(
                preset = SteerChipPreset.LANGUAGE_LOCK,
                currentSongTitle = "ਸਿੱਧੂ",
                currentArtistIds = listOf("UC_pa1"),
                learnedArtistLanguages = learnedLanguages,
            )
        assertEquals("punjabi", steer.languageFilter)

        val ranked =
            NekoTasteSteerScorer.rankCandidates(
                candidates = listOf(english, punjabiScript, punjabiLatin),
                baseScores = mapOf("en" to 0.90f, "pa_script" to 0.65f, "pa_latin" to 0.64f),
                steer = steer,
                learnedLanguages = learnedLanguages,
            )

        assertEquals("en", ranked.last().id)
        assertTrue(ranked.take(2).map { it.id }.containsAll(listOf("pa_script", "pa_latin")))
    }

    @Test
    fun surpriseMeChipPromotesNewDiscoveriesOverMostPlayed() {
        val overplayed = song("old_fav", "Overplayed Hit", artistId = "UC_fav")
        val discovery = song("fresh", "Brand New Gem", artistId = "UC_new")
        val baseScores = mapOf("old_fav" to 0.80f, "fresh" to 0.72f)

        val steer = SteerPresets.fromChip(SteerChipPreset.SURPRISE_ME)
        val ranked =
            NekoTasteSteerScorer.rankCandidates(
                candidates = listOf(overplayed, discovery),
                baseScores = baseScores,
                steer = steer,
                localIdSet = setOf("old_fav"),
                mostPlayedIds = setOf("old_fav"),
                ucbBySongId = mapOf("old_fav" to 0.01f, "fresh" to 0.09f),
            )

        assertEquals(listOf("fresh", "old_fav"), ranked.map { it.id })
    }

    @Test
    fun backToFavoritesChipPromotesLikedAndMostPlayedTracks() {
        val discovery = song("fresh", "Unknown Track", artistId = "UC_new", liked = false)
        val favorite = song("fav", "All Time Favorite", artistId = "UC_fav", liked = true)
        val baseScores = mapOf("fresh" to 0.80f, "fav" to 0.65f)

        val steer = SteerPresets.fromChip(SteerChipPreset.BACK_TO_FAVORITES)
        val ranked =
            NekoTasteSteerScorer.rankCandidates(
                candidates = listOf(discovery, favorite),
                baseScores = baseScores,
                steer = steer,
                localIdSet = setOf("fav"),
                mostPlayedIds = setOf("fav"),
            )

        assertEquals(listOf("fav", "fresh"), ranked.map { it.id })
    }

    @Test
    fun sessionSkipsExcludeTrackDuringSteerWithoutAffectingBaseline() {
        val s1 = song("s1", "Track 1")
        val s2 = song("s2", "Track 2")
        val steer = SteerPresets.fromChip(SteerChipPreset.MORE_ENERGY).copy(sessionSkippedIds = setOf("s1"))

        val steered =
            NekoTasteSteerScorer.rankCandidates(
                candidates = listOf(s1, s2),
                baseScores = mapOf("s1" to 0.9f, "s2" to 0.6f),
                steer = steer,
            )
        assertEquals(listOf("s2"), steered.map { it.id })

        val baseline =
            NekoTasteSteerScorer.rankCandidates(
                candidates = listOf(s1, s2),
                baseScores = mapOf("s1" to 0.9f, "s2" to 0.6f),
                steer = null,
            )
        assertEquals(listOf("s1", "s2"), baseline.map { it.id })
    }

    @Test
    fun manualQueueItemsAreNeverReplacedBySteer() {
        val queue =
            listOf(
                SteerableQueueItem("prev", isRecommended = true),
                SteerableQueueItem("current", isRecommended = true),
                SteerableQueueItem("manual_1", isRecommended = false),
                SteerableQueueItem("auto_1", isRecommended = true),
                SteerableQueueItem("manual_2", isRecommended = false),
                SteerableQueueItem("auto_2", isRecommended = true),
            )

        val steerableIndices = SteerQueuePartition.upcomingAutoRecommendedIndices(queue, currentIndex = 1)
        assertEquals(listOf(3, 5), steerableIndices)
        assertFalse(steerableIndices.contains(2))
        assertFalse(steerableIndices.contains(4))

        val updated =
            SteerQueuePartition.replaceUpcomingAutoRecommended(
                items = queue,
                currentIndex = 1,
                replacement =
                    listOf(
                        SteerableQueueItem("steered_1", isRecommended = true),
                        SteerableQueueItem("steered_2", isRecommended = true),
                    ),
            )
        assertEquals(
            listOf("prev", "current", "manual_1", "manual_2", "steered_1", "steered_2"),
            updated.map { it.mediaId },
        )
    }

    @Test
    fun romanizedTitleWithoutLyricsOrLearnedArtistIsUnknownNeverLatin() {
        val detected =
            SteerLanguageDetector.detectSongLanguage(
                title = "Same Beef",
                lyrics = null,
                artistIds = listOf("UC_sidhu"),
                learnedArtistLanguages = emptyMap(),
            )
        assertEquals(SteerLanguageDetector.UNKNOWN, detected)
        assertEquals("Unknown", SteerLanguageDetector.displayLabel(detected))
        assertEquals("Unknown", SteerLanguageDetector.displayLabel("latin"))
    }

    @Test
    fun sameBeefByArtistLearnedAsPunjabiDetectsPunjabi() {
        val detected =
            SteerLanguageDetector.detectSongLanguage(
                title = "Same Beef",
                lyrics = null,
                artistIds = listOf("UC_sidhu"),
                learnedArtistLanguages = mapOf("UC_sidhu" to "punjabi"),
            )
        assertEquals("punjabi", detected)
    }

    @Test
    fun romanizedLyricsWithPunjabiWordsDetectPunjabiAndHindiDetectHindi() {
        val punjabiLyrics =
            """
            [00:10.00] Jatt da muqabla dass mainu kithe hai
            [00:15.00] Yaar mere pind de, kudi sohni nakhre ni
            """.trimIndent()
        assertEquals(
            "punjabi",
            SteerLanguageDetector.detectSongLanguage(
                title = "Brown Munde",
                lyrics = punjabiLyrics,
            ),
        )

        val hindiLyrics =
            """
            Dil mera pyaar tera hai, tujhe yaad karta hoon zindagi bhar
            """.trimIndent()
        assertEquals(
            "hindi",
            SteerLanguageDetector.detectSongLanguage(
                title = "Tum Hi Ho",
                lyrics = hindiLyrics,
            ),
        )
    }

    @Test
    fun englishDetectedOnlyWhenLyricsAreClearlyEnglish() {
        val clearEnglishLyrics =
            "I am in the dark and you know that I miss you all the time when we are apart"
        assertEquals(
            "english",
            SteerLanguageDetector.detectSongLanguage(
                title = "Midnight Echoes",
                lyrics = clearEnglishLyrics,
            ),
        )

        // Short/ambiguous Latin text or title-only must stay unknown
        assertEquals(
            SteerLanguageDetector.UNKNOWN,
            SteerLanguageDetector.detectSongLanguage(
                title = "Midnight Echoes",
                lyrics = "Midnight echoes fading away",
            ),
        )
    }

    @Test
    fun languageLockFallsBackToRelatedArtistsWhenLanguageIsUnknown() {
        val steer =
            SteerPresets.fromChip(
                preset = SteerChipPreset.LANGUAGE_LOCK,
                currentSongTitle = "Same Beef",
                currentSongLyrics = null,
                currentArtistIds = listOf("UC_unknown"),
                learnedArtistLanguages = emptyMap(),
            )
        assertEquals(null, steer.languageFilter)
        assertTrue(steer.relatedArtistsFallback)
        assertEquals("Similar artists", steer.label)
    }
}
