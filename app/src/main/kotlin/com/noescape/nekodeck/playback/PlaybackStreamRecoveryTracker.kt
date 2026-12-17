/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.noescape.nekodeck.playback

internal class PlaybackStreamRecoveryTracker(
    private val maxRetriesPerMediaId: Int = DEFAULT_MAX_RETRIES,
) {
    private var attemptedMediaId: String? = null
    private var attemptCount: Int = 0

    fun hasPendingFirstRetry(mediaId: String): Boolean = attemptedMediaId != mediaId

    fun registerRetryAttempt(mediaId: String): Boolean {
        if (attemptedMediaId != mediaId) {
            attemptedMediaId = mediaId
            attemptCount = 1
            return true
        }
        if (attemptCount >= maxRetriesPerMediaId) return false
        attemptCount += 1
        return true
    }

    fun onPlaybackRecovered(mediaId: String?) {
        if (mediaId != null && attemptedMediaId == mediaId) {
            attemptedMediaId = null
            attemptCount = 0
        }
    }

    fun onMediaItemChanged(currentMediaId: String?) {
        if (attemptedMediaId != currentMediaId) {
            attemptedMediaId = null
            attemptCount = 0
        }
    }

    fun reset(mediaId: String? = null) {
        if (mediaId == null || attemptedMediaId == mediaId) {
            attemptedMediaId = null
            attemptCount = 0
        }
    }

    companion object {
        private const val DEFAULT_MAX_RETRIES = 2
    }
}
