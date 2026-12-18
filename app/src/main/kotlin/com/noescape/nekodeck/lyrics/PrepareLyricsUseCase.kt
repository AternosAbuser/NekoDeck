/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.noescape.nekodeck.lyrics

import com.google.common.collect.ImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.betterlyrics.QRCParser
import moe.rukamori.archivetune.betterlyrics.TTMLParser
import moe.rukamori.archivetune.betterlyrics.TtmlAgent
import moe.rukamori.archivetune.betterlyrics.TtmlAgentType
import moe.rukamori.archivetune.betterlyrics.TtmlDocument
import moe.rukamori.archivetune.betterlyrics.TtmlLine
import moe.rukamori.archivetune.betterlyrics.TtmlTimingMode
import moe.rukamori.archivetune.betterlyrics.TtmlTrack
import kotlin.math.roundToLong
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
class PrepareLyricsUseCase
    @Inject
    constructor(
        private val repository: LyricsRenderingRepository,
    ) {
        suspend fun setShowTranslations(show: Boolean) {
            repository.setShowTranslations(show)
        }

        fun observe(
            mediaId: String,
            durationMs: Long,
        ): Flow<Result<PreparedLyrics?>> =
            combine(
                repository.observeLyrics(mediaId),
                repository.observePreferences(),
            ) { entity, preferences -> entity to preferences }
                .mapLatest { (entity, preferences) ->
                    withContext(Dispatchers.Default) {
                        prepare(entity, durationMs, preferences)
                    }
                }

        private suspend fun prepare(
            storedLyrics: String?,
            durationMs: Long,
            preferences: LyricsRenderingPreferences,
        ): Result<PreparedLyrics?> {
            if (storedLyrics == null) return Result.success(null)
            val normalizedSource = LyricsUtils.normalizeLyricsText(storedLyrics)
            val source =
                if (RAW_TTML_ROOT_REGEX.containsMatchIn(storedLyrics.take(TTML_ROOT_SCAN_LENGTH))) {
                    storedLyrics.removePrefix("\uFEFF").trimStart()
                } else {
                    normalizedSource
                }
            if (source.isBlank() || source == LYRICS_NOT_FOUND) {
                return Result.success(
                    PreparedLyrics(
                        sourceFormat = LyricsSourceFormat.PLAIN,
                        syncType = LyricsSyncType.PLAIN,
                        lines = ImmutableList.of(),
                        preferences = preferences,
                    ),
                )
            }

            return try {
                val prepared =
                    when {
                        LyricsUtils.isTtml(source) -> prepareTtml(source, durationMs, preferences)
                        LyricsUtils.isLineSyncedLrc(source) -> prepareSyncedText(source, durationMs, preferences)
                        else -> preparePlainText(source, preferences)
                    }
                Result.success(prepared)
            } catch (throwable: Throwable) {
                if (throwable is CancellationException) throw throwable
                Result.failure(throwable)
            }
        }

        private suspend fun prepareTtml(
            source: String,
            durationMs: Long,
            preferences: LyricsRenderingPreferences,
        ): PreparedLyrics {
            val document = TTMLParser.parseDocument(source).getOrThrow()
            val lines =
                document.lines.map { line ->
                    line.toPreparedLine(document, preferences.romanization)
                }
            return downgradeToPlainIfMismatched(
                prepared =
                    PreparedLyrics(
                        sourceFormat = LyricsSourceFormat.TTML,
                        syncType = if (document.timingMode == TtmlTimingMode.WORD) LyricsSyncType.WORD else LyricsSyncType.LINE,
                        lines = ImmutableList.copyOf(lines),
                        preferences = preferences,
                    ),
                durationMs = durationMs,
            )
        }

        private suspend fun TtmlLine.toPreparedLine(
            document: TtmlDocument,
            romanizationPreferences: LyricsRomanizationPreferences,
        ): PreparedLyricsLine {
            val mainTrack = main.toPreparedTrack()
            val backgroundTracks = backgrounds.map { track -> track.toPreparedTrack() }
            val romanizationTrack = chooseRomanization(romanizations)
            val providerRomanization =
                romanizationTrack
                    ?.text
                    ?.normalizedSupplementaryText()
                    ?.takeIf {
                        LyricsUtils.shouldUseProvidedRomanization(
                            originalText = text,
                            providerRomanizedText = it,
                            providerRomanizedLanguage = romanizationTrack.language,
                            preferences = romanizationPreferences,
                        )
                    }
            val romanizedWords =
                when {
                    providerRomanization != null && romanizationTrack.segments.size == mainTrack.words.size -> {
                        romanizationTrack.segments.map { it.text.normalizedSupplementaryText().takeIf(String::isNotEmpty) }
                    }

                    romanizationPreferences.isEnabled && mainTrack.words.isNotEmpty() -> {
                        mainTrack.words.map { word ->
                            LyricsUtils.romanizeLyricsWordWithLineContext(word.text, text, romanizationPreferences)
                        }
                    }

                    else -> emptyList()
                }
            val lineRomanization =
                providerRomanization
                    ?: LyricsUtils.romanizeLyricsLine(text, romanizationPreferences)
            val phonetics =
                if (romanizedWords.size == mainTrack.words.size) {
                    romanizedWords.mapIndexedNotNull { wordIndex, value ->
                        value?.takeIf(String::isNotBlank)?.let { text ->
                            PreparedLyricsPhonetic(wordIndex, text)
                        }
                    }
                } else {
                    emptyList()
                }
            val language = main.language ?: document.language

            return PreparedLyricsLine(
                id = key?.takeIf(String::isNotBlank) ?: "$sourceOrder:${timing.startMs}:${timing.endMs}",
                startMs = timing.startMs,
                endMs = timing.endMs,
                text = text,
                alignment = agent.toAlignment(),
                direction = resolveDirection(language, text),
                main = mainTrack,
                backgrounds = ImmutableList.copyOf(backgroundTracks),
                translation = translations.firstOrNull()?.text?.normalizedSupplementaryText()?.takeIf(String::isNotEmpty),
                romanizedText = lineRomanization,
                phonetics = ImmutableList.copyOf(phonetics),
                isInstrumental = false,
            )
        }

        private suspend fun prepareSyncedText(
            source: String,
            durationMs: Long,
            preferences: LyricsRenderingPreferences,
        ): PreparedLyrics {
            val entries = LyricsUtils.insertInstrumentalBreaks(LyricsUtils.parseLyrics(source), durationMs)
            val syncType = if (entries.any { !it.words.isNullOrEmpty() }) LyricsSyncType.WORD else LyricsSyncType.LINE
            val prepared =
                entries.mapIndexed { index, entry ->
                    val words =
                        entry.words.orEmpty().filterNot(WordTimestamp::isBackground).map { word ->
                            val startMs = word.startTime.toMilliseconds()
                            PreparedLyricsWord(
                                text = word.text,
                                startMs = startMs,
                                endMs = word.endTime.toMilliseconds().coerceAtLeast(startMs + 1L),
                            )
                        }
                    val backgroundWords =
                        entry.words.orEmpty().filter(WordTimestamp::isBackground).map { word ->
                            val startMs = word.startTime.toMilliseconds()
                            PreparedLyricsWord(
                                text = word.text,
                                startMs = startMs,
                                endMs = word.endTime.toMilliseconds().coerceAtLeast(startMs + 1L),
                            )
                        }
                    val endMs =
                        when {
                            entry.durationMs > 0L -> entry.time + entry.durationMs
                            words.isNotEmpty() -> words.maxOf(PreparedLyricsWord::endMs)
                            else -> entries.getOrNull(index + 1)?.time?.minus(1L) ?: entry.time + DEFAULT_LINE_DURATION_MS
                        }.coerceAtLeast(entry.time + 1L)
                    val romanizedWords =
                        if (preferences.romanization.isEnabled && words.isNotEmpty()) {
                            words.map { word ->
                                LyricsUtils.romanizeLyricsWordWithLineContext(word.text, entry.text, preferences.romanization)
                            }
                        } else {
                            emptyList()
                        }
                    val phonetics =
                        romanizedWords.mapIndexedNotNull { wordIndex, value ->
                            value?.takeIf(String::isNotBlank)?.let { text ->
                                PreparedLyricsPhonetic(wordIndex, text)
                            }
                        }
                    PreparedLyricsLine(
                        id = "lrc:$index:${entry.time}:${entry.text.hashCode()}",
                        startMs = entry.time,
                        endMs = endMs,
                        text = entry.text,
                        alignment = entry.agent.toAlignment(),
                        direction = resolveDirection(null, entry.text),
                        main = PreparedLyricsTrack(entry.text, null, ImmutableList.copyOf(words)),
                        backgrounds =
                            if (backgroundWords.isEmpty()) {
                                ImmutableList.of()
                            } else {
                                ImmutableList.of(
                                    PreparedLyricsTrack(
                                        text = backgroundWords.joinToString(separator = "") { it.text },
                                        language = null,
                                        words = ImmutableList.copyOf(backgroundWords),
                                    ),
                                )
                            },
                        translation = LyricsUtils.providedTranslationTextForEntry(entry),
                        romanizedText = LyricsUtils.romanizeLyricsLine(entry.text, preferences.romanization),
                        phonetics = ImmutableList.copyOf(phonetics),
                        isInstrumental = entry.isInstrumental,
                    )
                }
            return downgradeToPlainIfMismatched(
                prepared =
                    PreparedLyrics(
                        sourceFormat = if (QRCParser.isQrc(source)) LyricsSourceFormat.QRC else LyricsSourceFormat.LRC,
                        syncType = syncType,
                        lines = ImmutableList.copyOf(prepared),
                        preferences = preferences,
                    ),
                durationMs = durationMs,
                declaredLengthMs = parseLrcLengthTagMs(source),
            )
        }

        private suspend fun preparePlainText(
            source: String,
            preferences: LyricsRenderingPreferences,
        ): PreparedLyrics {
            val lines =
                source.lineSequence()
                    .map(String::trim)
                    .filter(String::isNotEmpty)
                    .toList()
                    .mapIndexed { index, text ->
                        val romanization = LyricsUtils.romanizeLyricsLine(text, preferences.romanization)
                        PreparedLyricsLine(
                            id = "plain:$index:${text.hashCode()}",
                            startMs = -1L,
                            endMs = -1L,
                            text = text,
                            alignment = LyricsLineAlignment.START,
                            direction = resolveDirection(null, text),
                            main = PreparedLyricsTrack(text, null, ImmutableList.of()),
                            backgrounds = ImmutableList.of(),
                            translation = null,
                            romanizedText = romanization,
                            phonetics = ImmutableList.of(),
                            isInstrumental = false,
                        )
                    }
            return PreparedLyrics(
                sourceFormat = LyricsSourceFormat.PLAIN,
                syncType = LyricsSyncType.PLAIN,
                lines = ImmutableList.copyOf(lines),
                preferences = preferences,
            )
        }

        private fun TtmlTrack.toPreparedTrack(): PreparedLyricsTrack =
            PreparedLyricsTrack(
                text = text,
                language = language,
                words =
                    ImmutableList.copyOf(
                        segments.mapNotNull { segment ->
                            segment.timing?.let { timing ->
                                PreparedLyricsWord(segment.text, timing.startMs, timing.endMs)
                            }
                        },
                    ),
            )

        private fun chooseRomanization(tracks: List<TtmlTrack>): TtmlTrack? =
            tracks.firstOrNull { it.language?.contains("Latn", ignoreCase = true) == true }
                ?: tracks.firstOrNull()

        private fun TtmlAgent?.toAlignment(): LyricsLineAlignment =
            when {
                this == null -> LyricsLineAlignment.START
                id.equals("v1", ignoreCase = true) -> LyricsLineAlignment.START
                id.equals("v2", ignoreCase = true) -> LyricsLineAlignment.END
                id.equals("v1000", ignoreCase = true) || id.equals("v2000", ignoreCase = true) -> {
                    LyricsLineAlignment.CENTER
                }

                type == TtmlAgentType.GROUP || type == TtmlAgentType.ORGANIZATION || type == TtmlAgentType.OTHER -> {
                    LyricsLineAlignment.CENTER
                }

                order == 0 -> LyricsLineAlignment.START
                order == 1 -> LyricsLineAlignment.END
                else -> LyricsLineAlignment.CENTER
            }

        private fun String?.toAlignment(): LyricsLineAlignment =
            when (this?.lowercase()) {
                "v2" -> LyricsLineAlignment.END
                null, "v1" -> LyricsLineAlignment.START
                else -> LyricsLineAlignment.CENTER
            }

        private fun resolveDirection(
            language: String?,
            text: String,
        ): LyricsTextDirection {
            val languageCode = language?.substringBefore('-')?.substringBefore('_')?.lowercase()
            if (languageCode in RTL_LANGUAGES) return LyricsTextDirection.RTL
            val firstStrongDirection =
                text.firstNotNullOfOrNull { character ->
                    when (Character.getDirectionality(character)) {
                        Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                        Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
                        Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
                        Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE,
                        -> LyricsTextDirection.RTL

                        Character.DIRECTIONALITY_LEFT_TO_RIGHT,
                        Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
                        Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE,
                        -> LyricsTextDirection.LTR

                        else -> null
                    }
                }
            return firstStrongDirection ?: LyricsTextDirection.LTR
        }

        private fun Double.toMilliseconds(): Long = (this * 1000.0).roundToLong().coerceAtLeast(0L)

        private fun String.normalizedSupplementaryText(): String = replace(WHITESPACE_REGEX, " ").trim()

        internal companion object {
            const val DEFAULT_LINE_DURATION_MS = 4000L
            const val MAX_DURATION_MISMATCH_MS = 5_000L
            const val LYRICS_NOT_FOUND = "LYRICS_NOT_FOUND"
            const val TTML_ROOT_SCAN_LENGTH = 4096
            val WHITESPACE_REGEX = Regex("\\s+")
            val RAW_TTML_ROOT_REGEX = Regex("""<(?:[A-Za-z_][\w.-]*:)?tt(?:\s|>)""", RegexOption.IGNORE_CASE)
            val LRC_LENGTH_TAG_REGEX = Regex("""\[length:\s*(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\s*]""", RegexOption.IGNORE_CASE)
            val RTL_LANGUAGES = setOf("ar", "dv", "fa", "he", "ku", "ps", "sd", "ug", "ur", "yi")

            internal fun parseLrcLengthTagMs(source: String): Long? {
                val match = LRC_LENGTH_TAG_REGEX.find(source) ?: return null
                val minutes = match.groupValues[1].toLongOrNull() ?: return null
                val seconds = match.groupValues[2].toLongOrNull() ?: return null
                val fracRaw = match.groupValues[3]
                val millis =
                    when (fracRaw.length) {
                        0 -> 0L
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                        else -> fracRaw.take(3).toLongOrNull() ?: 0L
                    }
                return (minutes * 60L + seconds) * 1_000L + millis
            }

            internal fun hasSyncedDurationMismatch(
                lines: List<PreparedLyricsLine>,
                durationMs: Long,
                declaredLengthMs: Long? = null,
            ): Boolean {
                if (durationMs <= 0L) return false
                if (declaredLengthMs != null &&
                    declaredLengthMs > 0L &&
                    kotlin.math.abs(declaredLengthMs - durationMs) > MAX_DURATION_MISMATCH_MS
                ) {
                    return true
                }
                val maxLyricTimeMs =
                    lines
                        .filterNot { it.isInstrumental }
                        .maxOfOrNull { line -> maxOf(line.startMs, line.endMs) }
                        ?: return false
                return maxLyricTimeMs > durationMs + MAX_DURATION_MISMATCH_MS
            }

            internal fun downgradeToPlainIfMismatched(
                prepared: PreparedLyrics,
                durationMs: Long,
                declaredLengthMs: Long? = null,
            ): PreparedLyrics {
                if (prepared.syncType == LyricsSyncType.PLAIN) return prepared
                if (!hasSyncedDurationMismatch(prepared.lines, durationMs, declaredLengthMs)) return prepared
                val plainLines =
                    prepared.lines
                        .filterNot { it.isInstrumental || it.text.isBlank() }
                        .map { line ->
                            line.copy(
                                startMs = -1L,
                                endMs = -1L,
                                main = line.main.copy(words = ImmutableList.of()),
                                backgrounds =
                                    ImmutableList.copyOf(
                                        line.backgrounds.map { bg -> bg.copy(words = ImmutableList.of()) },
                                    ),
                            )
                        }
                return prepared.copy(
                    syncType = LyricsSyncType.PLAIN,
                    lines = ImmutableList.copyOf(plainLines),
                )
            }
        }
    }
