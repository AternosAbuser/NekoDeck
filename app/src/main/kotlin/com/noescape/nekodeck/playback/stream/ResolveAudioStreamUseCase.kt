/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.noescape.nekodeck.playback.stream

import android.content.Context
import android.net.ConnectivityManager
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.WorkerThread
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.guava.future
import com.noescape.nekodeck.constants.AudioQuality
import com.noescape.nekodeck.constants.PlayerStreamClient
import com.noescape.nekodeck.utils.StreamClientUtils
import com.noescape.nekodeck.utils.YTPlayerUtils
import timber.log.Timber
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@Singleton
class ResolveAudioStreamUseCase
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val youtubeiRepository: YoutubeiStreamRepository,
        private val moduleAudio: com.noescape.nekodeck.modules.ResolveModuleAudioUseCase,
        private val playbackHttp: PlaybackStreamHttp,
    ) {
        private data class CacheKey(
            val mediaId: String,
            val quality: String,
            val networkMetered: Boolean,
            val purpose: StreamPurpose,
            val authFingerprint: String,
            val pinnedFormatId: Int?,
            val requiresSongMetadata: Boolean,
        )

        private data class InFlightKey(
            val cacheKey: CacheKey,
            val priority: StreamResolutionPriority,
        )

        private enum class ResolutionConsumer {
            PLAYBACK,
            PRELOAD,
        }

        private class InFlightResolution(
            val deferred: Deferred<ResolvedAudioStream>,
            var playbackOwners: Int = 0,
            var preloadOwners: Int = 0,
        )

        private sealed interface ResolutionLease {
            data class Cached(val stream: ResolvedAudioStream) : ResolutionLease

            data class Active(
                val key: InFlightKey,
                val resolution: InFlightResolution,
            ) : ResolutionLease
        }

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val cache = ConcurrentHashMap<CacheKey, ResolvedAudioStream>()
        private val legacyFallbackMediaIds = ConcurrentHashMap.newKeySet<String>()
        private val inFlightLock = Any()
        private val inFlight = mutableMapOf<InFlightKey, InFlightResolution>()

        suspend operator fun invoke(request: AudioStreamRequest): ResolvedAudioStream =
            resolve(request, ResolutionConsumer.PLAYBACK)

        suspend fun preload(request: AudioStreamRequest) {
            resolve(request, ResolutionConsumer.PRELOAD)
        }

        private suspend fun resolve(
            request: AudioStreamRequest,
            consumer: ResolutionConsumer,
        ): ResolvedAudioStream {
            if (request.allowModules && request.pinnedFormatId == null) {
                moduleAudio.resolve(request.mediaId, request.moduleMetadata)?.let { return it.toResolvedAudioStream() }
            }
            val key = request.cacheKey()
            val priority = request.resolutionPriority(consumer)
            val isForegroundPlayback = consumer == ResolutionConsumer.PLAYBACK
            if (isForegroundPlayback) {
                com.noescape.nekodeck.playback.PlaybackTimingTracker.markStreamResolveStart(request.mediaId)
            }
            val lease = acquireResolution(key, request, consumer, priority)
            if (lease is ResolutionLease.Cached) {
                if (isForegroundPlayback) {
                    val clientKey = StreamClientUtils.resolveRequestProfile(lease.stream.url).clientKey
                    com.noescape.nekodeck.playback.PlaybackTimingTracker.markStreamResolveEnd(
                        mediaId = request.mediaId,
                        clientName = clientKey,
                        cacheHit = true,
                        verifyMs = 0L,
                    )
                }
                return lease.stream
            }

            val activeLease = lease as ResolutionLease.Active
            val resolution = activeLease.resolution
            return try {
                resolution.deferred.start()
                resolution.deferred.await().also { resolved ->
                    if (isForegroundPlayback) {
                        val clientKey = StreamClientUtils.resolveRequestProfile(resolved.url).clientKey
                        com.noescape.nekodeck.playback.PlaybackTimingTracker.markStreamResolveEnd(
                            mediaId = request.mediaId,
                            clientName = clientKey,
                            cacheHit = false,
                        )
                    }
                }
            } finally {
                releaseResolution(activeLease.key, resolution, consumer)
            }
        }

        private fun acquireResolution(
            key: CacheKey,
            request: AudioStreamRequest,
            consumer: ResolutionConsumer,
            priority: StreamResolutionPriority,
        ): ResolutionLease {
            var preloadsToCancel: List<Deferred<ResolvedAudioStream>> = emptyList()
            val lease =
                synchronized(inFlightLock) {
                    cachedStream(key)?.let { return@synchronized ResolutionLease.Cached(it) }

                    val requestedInFlightKey = InFlightKey(key, priority)
                    val alternateInFlightKey =
                        InFlightKey(
                            cacheKey = key,
                            priority =
                                when (priority) {
                                    StreamResolutionPriority.FOREGROUND -> StreamResolutionPriority.BACKGROUND
                                    StreamResolutionPriority.BACKGROUND -> StreamResolutionPriority.FOREGROUND
                                },
                        )
                    val reusableInFlightKey =
                        requestedInFlightKey.takeIf(inFlight::containsKey)
                            ?: alternateInFlightKey.takeIf(inFlight::containsKey)
                    if (reusableInFlightKey != null) {
                        inFlight[reusableInFlightKey]?.let { resolution ->
                            resolution.addOwner(consumer)
                            return@synchronized ResolutionLease.Active(reusableInFlightKey, resolution)
                        }
                    }

                    if (priority == StreamResolutionPriority.FOREGROUND) {
                        val obsoletePreloads =
                            inFlight.entries
                                .filter { (inFlightKey, resolution) ->
                                    inFlightKey.priority == StreamResolutionPriority.BACKGROUND &&
                                        resolution.hasOnlyPreloadOwners() &&
                                        !resolution.deferred.isCompleted
                                }.map { (inFlightKey, resolution) -> inFlightKey to resolution }
                        preloadsToCancel =
                            obsoletePreloads.mapNotNull { (inFlightKey, resolution) ->
                                if (inFlight.remove(inFlightKey, resolution)) {
                                    resolution.deferred
                                } else {
                                    null
                                }
                            }
                    }

                    lateinit var resolution: InFlightResolution
                    val deferred =
                        scope.async(start = CoroutineStart.LAZY) {
                            val resolved =
                                resolveUncached(
                                    request = request,
                                    priority = priority,
                                )
                            val resolutionContext = coroutineContext
                            resolutionContext.ensureActive()
                            synchronized(inFlightLock) {
                                resolutionContext.ensureActive()
                                if (
                                    inFlight[requestedInFlightKey] !== resolution ||
                                    !resolution.hasOwners()
                                ) {
                                    throw CancellationException(
                                        "Audio stream resolution no longer has active consumers",
                                    )
                                }
                                storeResolvedStream(key, resolved)
                            }
                            resolved
                        }

                    resolution = InFlightResolution(deferred)
                    resolution.addOwner(consumer)
                    deferred.invokeOnCompletion {
                        synchronized(inFlightLock) {
                            if (inFlight[requestedInFlightKey] === resolution) {
                                inFlight.remove(requestedInFlightKey)
                            }
                        }
                    }
                    inFlight[requestedInFlightKey] = resolution
                    ResolutionLease.Active(requestedInFlightKey, resolution)
                }
            preloadsToCancel.forEach { deferred -> deferred.cancel() }
            return lease
        }

        private fun releaseResolution(
            key: InFlightKey,
            resolution: InFlightResolution,
            consumer: ResolutionConsumer,
        ) {
            val deferredToCancel =
                synchronized(inFlightLock) {
                    resolution.removeOwner(consumer)
                    if (
                        resolution.playbackOwners == 0 &&
                        resolution.preloadOwners == 0 &&
                        !resolution.deferred.isCompleted &&
                        inFlight[key] === resolution
                    ) {
                        inFlight.remove(key)
                        resolution.deferred
                    } else {
                        null
                    }
                }
            deferredToCancel?.cancel()
        }

        private fun InFlightResolution.addOwner(consumer: ResolutionConsumer) {
            when (consumer) {
                ResolutionConsumer.PLAYBACK -> playbackOwners += 1
                ResolutionConsumer.PRELOAD -> preloadOwners += 1
            }
        }

        private fun InFlightResolution.hasOwners(): Boolean =
            playbackOwners > 0 || preloadOwners > 0

        private fun InFlightResolution.hasOnlyPreloadOwners(): Boolean =
            playbackOwners == 0 && preloadOwners > 0

        private fun InFlightResolution.removeOwner(consumer: ResolutionConsumer) {
            when (consumer) {
                ResolutionConsumer.PLAYBACK -> playbackOwners -= 1
                ResolutionConsumer.PRELOAD -> preloadOwners -= 1
            }
        }

        @WorkerThread
        fun resolveBlocking(request: AudioStreamRequest): ResolvedAudioStream {
            check(Looper.myLooper() != Looper.getMainLooper())
            val startedAt = SystemClock.elapsedRealtime()
            Timber.tag(TAG).d(
                "Resolving mediaId=%s purpose=%s",
                request.mediaId,
                request.purpose,
            )
            val future = scope.future { invoke(request) }
            return try {
                future.get(BLOCKING_RESOLUTION_TIMEOUT_SECONDS, TimeUnit.SECONDS).also {
                    Timber.tag(TAG).d("Resolution delivered elapsedMs=%d", SystemClock.elapsedRealtime() - startedAt)
                }
            } catch (throwable: TimeoutException) {
                future.cancel(true)
                throw InterruptedIOException("Audio stream resolution timed out").apply {
                    initCause(throwable)
                }
            } catch (throwable: InterruptedException) {
                future.cancel(true)
                Thread.currentThread().interrupt()
                throw InterruptedIOException("Audio stream resolution interrupted").apply {
                    initCause(throwable)
                }
            } catch (throwable: ExecutionException) {
                future.cancel(true)
                val cause = throwable.cause ?: throwable
                if (cause is CancellationException) {
                    throw InterruptedIOException("Audio stream resolution was invalidated").apply {
                        initCause(cause)
                    }
                }
                throw cause
            } catch (throwable: CancellationException) {
                future.cancel(true)
                throw InterruptedIOException("Audio stream resolution was cancelled").apply {
                    initCause(throwable)
                }
            } catch (throwable: Throwable) {
                future.cancel(true)
                throw throwable
            }
        }

        fun invalidate(mediaId: String, purpose: StreamPurpose? = null) {
            val deferredsToCancel =
                synchronized(inFlightLock) {
                    cache.keys.removeIf { it.mediaId == mediaId && (purpose == null || it.purpose == purpose) }
                    inFlight.keys
                        .filter {
                            it.cacheKey.mediaId == mediaId &&
                                (purpose == null || it.cacheKey.purpose == purpose)
                        }
                        .mapNotNull { inFlight.remove(it)?.deferred }
                }
            deferredsToCancel.forEach { it.cancel() }
        }

        fun invalidateUrl(url: String) {
            cache.entries.removeIf { it.value.url == url }
        }

        fun peek(request: AudioStreamRequest): ResolvedAudioStream? {
            if (request.allowModules && request.pinnedFormatId == null && moduleAudio.enabled()) {
                return moduleAudio.peek(request.mediaId, request.moduleMetadata)?.toResolvedAudioStream()
            }
            return cachedStream(request.cacheKey())
        }

        private fun cachedStream(key: CacheKey): ResolvedAudioStream? {
            freshStream(key)?.let { return it }
            val pinnedFormat = key.pinnedFormatId ?: return null
            // A range reopen can pin the format selected by the original unpinned resolution.
            return freshStream(key.copy(pinnedFormatId = null))?.takeIf { it.formatId == pinnedFormat }
        }

        private fun freshStream(key: CacheKey): ResolvedAudioStream? {
            val resolved = cache[key] ?: return null
            if (isFresh(resolved)) return resolved
            cache.remove(key, resolved)
            return null
        }

        fun clear() {
            val deferredsToCancel =
                synchronized(inFlightLock) {
                    cache.clear()
                    inFlight.values.map(InFlightResolution::deferred).also { inFlight.clear() }
                }
            deferredsToCancel.forEach { it.cancel() }
        }

        fun markPreferLegacyFallback(mediaId: String) {
            legacyFallbackMediaIds.add(mediaId)
        }

        fun clearLegacyFallback(mediaId: String) {
            legacyFallbackMediaIds.remove(mediaId)
        }

        private suspend fun resolveUncached(
            request: AudioStreamRequest,
            priority: StreamResolutionPriority,
        ): ResolvedAudioStream {
            val recovering = request.mediaId in legacyFallbackMediaIds
            val fastStart = priority == StreamResolutionPriority.FOREGROUND && !recovering
            val legacy: suspend () -> ResolvedAudioStream = {
                resolveVerifiedLegacyStream(
                    request = request,
                    fastStart = fastStart,
                    raceTopClients = priority == StreamResolutionPriority.FOREGROUND,
                )
            }
            val youtubei: suspend () -> ResolvedAudioStream = {
                val authState = YTPlayerUtils.ensureYoutubeiPoTokensForPlayback(request.mediaId, request.authState)
                youtubeiRepository.resolve(request.copy(authState = authState), priority).also { stream ->
                    if (!fastStart) {
                        verify(stream, fastStart = false)
                    }
                }
            }
            // Background/touch preloads use only the single best client (no 4-way race).
            if (priority == StreamResolutionPriority.BACKGROUND && !recovering &&
                request.quality != AudioQuality.AAC && request.quality != AudioQuality.DOLBY_ATMOS
            ) {
                return resolveViaLegacyClients(request, raceTopClients = false)
            }
            // The legacy resolver supports explicit AAC/Atmos selection; Youtubei only has bitrate tiers.
            val legacyFirst = recovering ||
                request.quality == AudioQuality.AAC || request.quality == AudioQuality.DOLBY_ATMOS
            if (fastStart && !legacyFirst) {
                return racePlayableStreams(
                    first = legacy,
                    second = youtubei,
                    isTerminal = { it is YTPlayerUtils.LoginRequiredForPlaybackException },
                )
            }
            return firstPlayableStream(
                primary = if (legacyFirst) legacy else youtubei,
                fallback = if (legacyFirst) youtubei else legacy,
                isTerminal = { it is YTPlayerUtils.LoginRequiredForPlaybackException },
            )
        }

        private suspend fun racePlayableStreams(
            first: suspend () -> ResolvedAudioStream,
            second: suspend () -> ResolvedAudioStream,
            isTerminal: (Throwable) -> Boolean,
        ): ResolvedAudioStream =
            coroutineScope {
                val channel = Channel<Result<ResolvedAudioStream>>(2)
                val jobs =
                    listOf(first, second).map { resolver ->
                        launch {
                            val result =
                                try {
                                    Result.success(resolver())
                                } catch (cancellation: CancellationException) {
                                    throw cancellation
                                } catch (throwable: Throwable) {
                                    Result.failure(throwable)
                                }
                            channel.trySend(result)
                        }
                    }
                var firstFailure: Throwable? = null
                repeat(2) {
                    val result = channel.receive()
                    result.getOrNull()?.let { stream ->
                        jobs.forEach { it.cancel() }
                        return@coroutineScope stream
                    }
                    val failure = result.exceptionOrNull()
                    if (failure != null) {
                        if (isTerminal(failure)) {
                            jobs.forEach { it.cancel() }
                            throw failure
                        }
                        if (firstFailure == null) {
                            firstFailure = failure
                        } else {
                            failure.addSuppressed(firstFailure)
                            throw failure
                        }
                    }
                }
                throw firstFailure ?: IllegalStateException("No playable stream resolved")
            }

        private suspend fun resolveVerifiedLegacyStream(
            request: AudioStreamRequest,
            fastStart: Boolean,
            raceTopClients: Boolean = true,
        ): ResolvedAudioStream {
            val stream = resolveViaLegacyClients(request, raceTopClients = raceTopClients)
            // Skip verification for the client that won the fast-start race.
            if (fastStart && raceTopClients) return stream
            val shouldVerify = !fastStart || YTPlayerUtils.shouldVerifyStreamUrl(stream.url)
            if (!shouldVerify) return stream
            try {
                verify(stream, fastStart = fastStart)
                return stream
            } catch (failure: StreamProbeException) {
                if (failure.statusCode !in setOf(403, 404, 410)) throw failure
                val profile = StreamClientUtils.resolveRequestProfile(stream.url)
                YTPlayerUtils.invalidateCachedStreamUrls(request.mediaId)
                if (!YTPlayerUtils.isExpiredOrNearExpiredStreamUrl(stream.url)) {
                    YTPlayerUtils.markStreamClientFailed(
                        request.mediaId, profile.clientKey, failure.statusCode, stream.authFingerprint,
                    )
                }
                return resolveViaLegacyClients(request, raceTopClients = raceTopClients).also {
                    verify(it, fastStart = fastStart)
                }
            }
        }

        private suspend fun verify(stream: ResolvedAudioStream, fastStart: Boolean) {
            val startedAt = SystemClock.elapsedRealtime()
            val probe = playbackHttp.probe
            val verified = if (fastStart) {
                probe.verifyWithin(stream.url, stream.requestHeaders, stream.contentLength, budgetMs = 300)
            } else {
                probe.verify(stream.url, stream.requestHeaders, stream.contentLength)
                true
            }
            Timber.tag(TAG).d("Stream probe verified=%s elapsedMs=%d", verified, SystemClock.elapsedRealtime() - startedAt)
        }

        private suspend fun resolveViaLegacyClients(
            request: AudioStreamRequest,
            raceTopClients: Boolean = true,
        ): ResolvedAudioStream {
            val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
                ?: throw IllegalStateException("ConnectivityManager unavailable")
            val playbackData =
                YTPlayerUtils
                    .playerResponseForPlayback(
                        videoId = request.mediaId,
                        playlistId = request.playlistId,
                        audioQuality = request.quality,
                        connectivityManager = connectivityManager,
                        preferredStreamClient = PlayerStreamClient.ANDROID_VR,
                        networkMetered = request.networkMetered,
                        raceTopClients = raceTopClients,
                    ).getOrThrow()
            val format = playbackData.format
            val profile = StreamClientUtils.resolveRequestProfile(playbackData.streamUrl)
            val headers =
                buildMap {
                    put("User-Agent", profile.userAgent)
                    profile.origin?.let { put("Origin", it) }
                    profile.referer?.let { put("Referer", it) }
                }
            val mimeParts = format.mimeType.split(';')
            val baseMime = mimeParts.firstOrNull()?.trim().orEmpty().ifBlank { "audio/webm" }
            val codecs =
                Regex("""codecs="([^"]+)"""")
                    .find(format.mimeType)
                    ?.groupValues
                    ?.getOrNull(1)
                    .orEmpty()
            val expiresAtMs =
                System.currentTimeMillis() +
                    playbackData.streamExpiresInSeconds.coerceAtLeast(60) * 1000L
            return ResolvedAudioStream(
                url = playbackData.streamUrl,
                requestHeaders = headers,
                formatId = format.itag,
                mimeType = baseMime,
                codecs = codecs,
                bitrate = format.bitrate,
                sampleRate = format.audioSampleRate,
                contentLength = format.contentLength ?: 0L,
                expiresAtMs = expiresAtMs,
                authFingerprint = playbackData.authFingerprint,
                source = StreamSource.YOUTUBEI,
                runtimeVersion = "ytplayer-fallback-${profile.resolvedClientFamily}",
                title = playbackData.videoDetails?.title,
                durationSeconds = playbackData.videoDetails?.lengthSeconds?.toIntOrNull(),
                thumbnailUrl = playbackData.videoDetails?.thumbnail?.thumbnails?.lastOrNull()?.url,
                loudnessDb = playbackData.audioConfig?.loudnessDb,
                perceptualLoudnessDb = playbackData.audioConfig?.perceptualLoudnessDb,
                playbackTrackingUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl,
            )
        }

        private fun AudioStreamRequest.resolutionPriority(
            consumer: ResolutionConsumer,
        ): StreamResolutionPriority =
            if (consumer == ResolutionConsumer.PLAYBACK && purpose == StreamPurpose.PLAYBACK) {
                StreamResolutionPriority.FOREGROUND
            } else {
                StreamResolutionPriority.BACKGROUND
            }

        private fun AudioStreamRequest.cacheKey(): CacheKey =
            CacheKey(
                mediaId = mediaId,
                quality = quality.name,
                networkMetered = networkMetered,
                purpose = purpose,
                authFingerprint = authState.streamCacheFingerprint,
                pinnedFormatId = pinnedFormatId,
                requiresSongMetadata = requiresSongMetadata,
            )

        private fun storeResolvedStream(
            key: CacheKey,
            resolved: ResolvedAudioStream,
        ) {
            putResolvedStream(key, resolved)
            if (resolved.source == StreamSource.YOUTUBEI) {
                val alternatePurpose =
                    when (key.purpose) {
                        StreamPurpose.PLAYBACK -> StreamPurpose.DOWNLOAD
                        StreamPurpose.DOWNLOAD -> StreamPurpose.PLAYBACK
                    }
                putResolvedStream(
                    key.copy(
                        purpose = alternatePurpose,
                        requiresSongMetadata = false,
                    ),
                    resolved,
                )
            }
            Timber.tag(TAG).d(
                "Resolved %s via %s (%s)",
                key.mediaId,
                resolved.source,
                resolved.runtimeVersion ?: "native",
            )
            if (cache.size <= MAX_CACHE_ENTRIES) return
            cache.entries.removeIf { !isFresh(it.value) }
            val excess = cache.size - MAX_CACHE_ENTRIES
            if (excess <= 0) return
            cache.entries
                .sortedBy { it.value.expiresAtMs }
                .take(excess)
                .forEach { entry -> cache.remove(entry.key, entry.value) }
        }

        private fun putResolvedStream(
            key: CacheKey,
            resolved: ResolvedAudioStream,
        ) {
            cache[key] = resolved
            cache[
                key.copy(
                    authFingerprint = resolved.authFingerprint,
                ),
            ] = resolved
        }

        private fun isFresh(stream: ResolvedAudioStream): Boolean =
            stream.expiresAtMs > System.currentTimeMillis() + STREAM_EXPIRY_SAFETY_MS

        private companion object {
            const val TAG = "AudioStreamResolver"
            const val STREAM_EXPIRY_SAFETY_MS = 60_000L
            const val MAX_CACHE_ENTRIES = 256
            const val BLOCKING_RESOLUTION_TIMEOUT_SECONDS = 30L
        }
    }
