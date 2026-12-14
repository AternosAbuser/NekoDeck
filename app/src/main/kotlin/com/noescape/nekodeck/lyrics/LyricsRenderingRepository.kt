/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.noescape.nekodeck.lyrics

import android.content.Context
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.noescape.nekodeck.constants.LyricsClickKey
import com.noescape.nekodeck.constants.LyricsLineBlurKey
import com.noescape.nekodeck.constants.LyricsLineSpacingKey
import com.noescape.nekodeck.constants.LyricsRomanizeChineseKey
import com.noescape.nekodeck.constants.LyricsRomanizeHindiKey
import com.noescape.nekodeck.constants.LyricsRomanizeJapaneseKey
import com.noescape.nekodeck.constants.LyricsRomanizeKoreanKey
import com.noescape.nekodeck.constants.LyricsRomanizeOtherLanguagesKey
import com.noescape.nekodeck.constants.LyricsScrollKey
import com.noescape.nekodeck.constants.LyricsTextSizeKey
import com.noescape.nekodeck.constants.LyricsV2BounceFactorKey
import com.noescape.nekodeck.constants.LyricsV2FillTransitionWidthKey
import com.noescape.nekodeck.constants.LyricsV2GlowFactorKey
import com.noescape.nekodeck.constants.LyricsV2LrcBounceEnabledKey
import com.noescape.nekodeck.constants.TranslateLyricsKey
import com.noescape.nekodeck.db.MusicDatabase
import com.noescape.nekodeck.utils.dataStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsRenderingRepository
    @Inject
    constructor(
        private val database: MusicDatabase,
        @ApplicationContext context: Context,
    ) {
        private val dataStore = context.dataStore
        private val preferences = dataStore.data

        suspend fun setShowTranslations(show: Boolean) {
            dataStore.edit { values -> values[TranslateLyricsKey] = show }
        }

        fun observeLyrics(mediaId: String): Flow<String?> =
            database
                .lyrics(mediaId)
                .map { entity -> entity?.lyrics }
                .distinctUntilChanged()

        fun observePreferences(): Flow<LyricsRenderingPreferences> =
            preferences
                .map { values ->
                    LyricsRenderingPreferences(
                        clickEnabled = values[LyricsClickKey] ?: true,
                        showTranslations = values[TranslateLyricsKey] ?: true,
                        scrollEnabled = values[LyricsScrollKey] ?: true,
                        textSizeSp = values[LyricsTextSizeKey] ?: 26f,
                        lineSpacing = values[LyricsLineSpacingKey] ?: 1.3f,
                        lineBlurEnabled = values[LyricsLineBlurKey] ?: true,
                        v2BounceFactor = values[LyricsV2BounceFactorKey] ?: 1f,
                        v2GlowFactor = values[LyricsV2GlowFactorKey] ?: 1f,
                        v2FillTransitionWidthDp = values[LyricsV2FillTransitionWidthKey] ?: 8f,
                        v2LrcBounceEnabled = values[LyricsV2LrcBounceEnabledKey] ?: true,
                        romanization =
                            LyricsRomanizationPreferences(
                                romanizeJapanese = values[LyricsRomanizeJapaneseKey] ?: true,
                                romanizeKorean = values[LyricsRomanizeKoreanKey] ?: true,
                                romanizeChinese = values[LyricsRomanizeChineseKey] ?: true,
                                romanizeHindi = values[LyricsRomanizeHindiKey] ?: true,
                                romanizeOther = values[LyricsRomanizeOtherLanguagesKey] ?: true,
                            ),
                    )
                }.distinctUntilChanged()
    }
