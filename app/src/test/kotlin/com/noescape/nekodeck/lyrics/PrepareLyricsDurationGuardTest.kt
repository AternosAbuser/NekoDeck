package com.noescape.nekodeck.lyrics

import com.google.common.collect.ImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepareLyricsDurationGuardTest {

    private fun sampleLine(
        startMs: Long,
        endMs: Long,
        text: String = "Line",
    ): PreparedLyricsLine {
        val word = PreparedLyricsWord(text = text, startMs = startMs, endMs = endMs)
        return PreparedLyricsLine(
            id = "id:$startMs",
            startMs = startMs,
            endMs = endMs,
            text = text,
            alignment = LyricsLineAlignment.START,
            direction = LyricsTextDirection.LTR,
            main = PreparedLyricsTrack(text = text, language = null, words = ImmutableList.of(word)),
            backgrounds = ImmutableList.of(),
            translation = null,
            romanizedText = null,
            phonetics = ImmutableList.of(),
            isInstrumental = false,
        )
    }

    @Test
    fun `parseLrcLengthTagMs parses standard mm ss and fractional tags`() {
        assertEquals(228_000L, PrepareLyricsUseCase.parseLrcLengthTagMs("[length: 03:48]\n[00:18.00]Start"))
        assertEquals(210_500L, PrepareLyricsUseCase.parseLrcLengthTagMs("[length:3:30.50]\n[00:01.00]Start"))
        assertEquals(null, PrepareLyricsUseCase.parseLrcLengthTagMs("[00:01.00]No length tag"))
    }

    @Test
    fun `hasSyncedDurationMismatch flags lyrics extending more than 5s past track`() {
        val lines = listOf(
            sampleLine(startMs = 18_000L, endMs = 22_000L),
            sampleLine(startMs = 220_000L, endMs = 226_000L),
        )
        // Audio-only track is 210s, music video lyrics end at 226s (+16s > 5s)
        assertTrue(PrepareLyricsUseCase.hasSyncedDurationMismatch(lines, durationMs = 210_000L))
        // Within 5s tolerance (e.g. 222s vs 226s = +4s)
        assertFalse(PrepareLyricsUseCase.hasSyncedDurationMismatch(lines, durationMs = 222_000L))
        // Unknown duration does not trigger mismatch
        assertFalse(PrepareLyricsUseCase.hasSyncedDurationMismatch(lines, durationMs = 0L))
    }

    @Test
    fun `hasSyncedDurationMismatch flags declared LRC length differing by more than 5s`() {
        val lines = listOf(sampleLine(startMs = 5_000L, endMs = 10_000L))
        assertTrue(
            PrepareLyricsUseCase.hasSyncedDurationMismatch(
                lines = lines,
                durationMs = 210_000L,
                declaredLengthMs = 228_000L,
            ),
        )
        assertFalse(
            PrepareLyricsUseCase.hasSyncedDurationMismatch(
                lines = lines,
                durationMs = 210_000L,
                declaredLengthMs = 213_000L,
            ),
        )
    }

    @Test
    fun `downgradeToPlainIfMismatched strips sync timings when mismatched`() {
        val synced = PreparedLyrics(
            sourceFormat = LyricsSourceFormat.LRC,
            syncType = LyricsSyncType.WORD,
            lines = ImmutableList.of(
                sampleLine(startMs = 18_000L, endMs = 22_000L, text = "Intro"),
                sampleLine(startMs = 222_000L, endMs = 228_000L, text = "Outro"),
            ),
            preferences = LyricsRenderingPreferences(
                clickEnabled = true,
                scrollEnabled = true,
                textSizeSp = 24f,
                lineSpacing = 1.2f,
                lineBlurEnabled = true,
                v2BounceFactor = 1f,
                v2GlowFactor = 1f,
                v2FillTransitionWidthDp = 24f,
                v2LrcBounceEnabled = true,
                romanization = LyricsRomanizationPreferences(
                    romanizeJapanese = false,
                    romanizeKorean = false,
                    romanizeChinese = false,
                    romanizeHindi = false,
                    romanizeOther = false,
                ),
            ),
        )

        val downgraded = PrepareLyricsUseCase.downgradeToPlainIfMismatched(synced, durationMs = 210_000L)
        assertEquals(LyricsSyncType.PLAIN, downgraded.syncType)
        assertEquals(2, downgraded.lines.size)
        assertEquals(-1L, downgraded.lines[0].startMs)
        assertTrue(downgraded.lines[0].main.words.isEmpty())

        val kept = PrepareLyricsUseCase.downgradeToPlainIfMismatched(synced, durationMs = 228_000L)
        assertEquals(LyricsSyncType.WORD, kept.syncType)
        assertEquals(18_000L, kept.lines[0].startMs)
        assertEquals(1, kept.lines[0].main.words.size)
    }
}
