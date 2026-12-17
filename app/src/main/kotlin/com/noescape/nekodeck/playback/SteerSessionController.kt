/*
 * NekoDeck (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package com.noescape.nekodeck.playback

import com.noescape.nekodeck.ml.SteerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Session-only controller for queue steering:
 * - Debounces steer changes (~1s) so only the latest applies.
 * - Tracks 12-track auto-recommended expiry.
 * - Records session-only skips without polluting global Taste weights.
 */
class SteerSessionController(
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
) {
    private val _activeSteer = MutableStateFlow<SteerProfile?>(null)
    val activeSteer: StateFlow<SteerProfile?> = _activeSteer.asStateFlow()

    private var debounceJob: Job? = null
    private var refillJob: Job? = null

    fun applySteer(
        profile: SteerProfile,
        scope: CoroutineScope,
        onExecute: suspend (SteerProfile) -> Unit,
    ) {
        debounceJob?.cancel()
        refillJob?.cancel()
        _activeSteer.value = profile
        debounceJob =
            scope.launch {
                if (debounceMs > 0L) {
                    delay(debounceMs)
                }
                val current = _activeSteer.value ?: return@launch
                refillJob =
                    scope.launch {
                        onExecute(current)
                    }
            }
    }

    fun updateActiveSteer(profile: SteerProfile) {
        if (_activeSteer.value != null) {
            _activeSteer.value = profile
        }
    }

    fun clearSteer(
        scope: CoroutineScope,
        onRefillNormal: suspend () -> Unit,
    ) {
        debounceJob?.cancel()
        refillJob?.cancel()
        _activeSteer.value = null
        refillJob =
            scope.launch {
                onRefillNormal()
            }
    }

    fun onExplicitQueueStarted() {
        debounceJob?.cancel()
        refillJob?.cancel()
        _activeSteer.value = null
    }

    fun onServiceDestroy() {
        debounceJob?.cancel()
        refillJob?.cancel()
        _activeSteer.value = null
    }

    fun recordSessionSkip(mediaId: String): Boolean {
        val current = _activeSteer.value ?: return false
        _activeSteer.value = current.copy(sessionSkippedIds = current.sessionSkippedIds + mediaId)
        return true
    }

    fun onRecommendedTrackEntered() {
        val current = _activeSteer.value ?: return
        val remaining = current.maxTracksRemaining - 1
        _activeSteer.value =
            if (remaining <= 0) {
                null
            } else {
                current.copy(maxTracksRemaining = remaining)
            }
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 1_000L
    }
}
