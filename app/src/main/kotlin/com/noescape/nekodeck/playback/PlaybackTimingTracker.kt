package com.noescape.nekodeck.playback

import android.os.SystemClock
import android.util.Log
import com.noescape.nekodeck.BuildConfig
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Debug-only per-tap playback latency tracer (Log tag: `PlaybackTiming`).
 * Emits a single summary line per tap once first audio renders (or when superseded).
 */
internal object PlaybackTimingTracker {
    private const val TAG = "PlaybackTiming"

    private data class Session(
        val tapId: Long,
        val tapMs: Long,
        @Volatile var mediaId: String? = null,
        @Volatile var queueSetMs: Long? = null,
        @Volatile var streamResolveStartMs: Long? = null,
        @Volatile var streamResolveEndMs: Long? = null,
        @Volatile var clientName: String? = null,
        @Volatile var cacheHit: Boolean? = null,
        @Volatile var verifyMs: Long? = null,
        @Volatile var mediaItemSetMs: Long? = null,
        @Volatile var prepareMs: Long? = null,
        @Volatile var stateReadyMs: Long? = null,
        @Volatile var firstAudioMs: Long? = null,
        @Volatile var emitted: Boolean = false,
        val awaitedBeforePrepare: CopyOnWriteArrayList<String> = CopyOnWriteArrayList(),
    )

    @Volatile
    private var nextTapId = 0L

    @Volatile
    private var active: Session? = null

    fun startTap(mediaId: String? = null) {
        if (!BuildConfig.DEBUG) return
        val previous = active
        if (previous != null && !previous.emitted) {
            emit(previous, suffix = " (superseded)")
        }
        val id = ++nextTapId
        active = Session(tapId = id, tapMs = SystemClock.elapsedRealtime(), mediaId = mediaId)
    }

    fun markQueueSet(mediaId: String? = null) {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (mediaId != null && s.mediaId == null) s.mediaId = mediaId
        if (s.queueSetMs == null) s.queueSetMs = SystemClock.elapsedRealtime()
    }

    fun markAwaitedBeforePrepare(label: String) {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (s.prepareMs == null) {
            s.awaitedBeforePrepare.add(label)
        }
    }

    fun markMediaItemSet(mediaId: String? = null) {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (mediaId != null) s.mediaId = mediaId
        if (s.mediaItemSetMs == null) s.mediaItemSetMs = SystemClock.elapsedRealtime()
    }

    fun markPrepare() {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (s.prepareMs == null) s.prepareMs = SystemClock.elapsedRealtime()
    }

    fun markStreamResolveStart(mediaId: String) {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (s.mediaId != null && s.mediaId != mediaId) return
        if (s.streamResolveStartMs == null) s.streamResolveStartMs = SystemClock.elapsedRealtime()
    }

    fun markStreamResolveEnd(
        mediaId: String,
        clientName: String?,
        cacheHit: Boolean,
        verifyMs: Long? = null,
    ) {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (s.mediaId != null && s.mediaId != mediaId) return
        s.streamResolveEndMs = SystemClock.elapsedRealtime()
        s.clientName = clientName
        s.cacheHit = cacheHit
        if (verifyMs != null) s.verifyMs = verifyMs
    }

    fun markStateReady(mediaId: String?) {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (mediaId != null && s.mediaId != null && s.mediaId != mediaId) return
        if (s.stateReadyMs == null) s.stateReadyMs = SystemClock.elapsedRealtime()
    }

    fun markFirstAudio(mediaId: String?) {
        if (!BuildConfig.DEBUG) return
        val s = active ?: return
        if (mediaId != null && s.mediaId != null && s.mediaId != mediaId) return
        if (s.emitted) return
        s.firstAudioMs = SystemClock.elapsedRealtime()
        emit(s)
    }

    private fun emit(s: Session, suffix: String = "") {
        s.emitted = true
        val t0 = s.tapMs
        fun rel(ts: Long?): String = ts?.let { "${it - t0}ms" } ?: "-"
        val resolveDur =
            if (s.streamResolveStartMs != null && s.streamResolveEndMs != null) {
                "${s.streamResolveEndMs!! - s.streamResolveStartMs!!}ms"
            } else {
                "-"
            }
        val msg =
            "mediaId=${s.mediaId ?: "?"} " +
                "queueSet=${rel(s.queueSetMs)} " +
                "resolveStart=${rel(s.streamResolveStartMs)} " +
                "resolveEnd=${rel(s.streamResolveEndMs)}($resolveDur,client=${s.clientName ?: "?"},cache=${s.cacheHit ?: "?"}) " +
                "verify=${s.verifyMs?.let { "${it}ms" } ?: "0ms"} " +
                "mediaItemSet=${rel(s.mediaItemSetMs)} " +
                "prepare=${rel(s.prepareMs)} " +
                "STATE_READY=${rel(s.stateReadyMs)} " +
                "firstAudio=${rel(s.firstAudioMs)} " +
                "awaitedBeforePrepare=${s.awaitedBeforePrepare}$suffix"
        Log.d(TAG, msg)
    }
}
