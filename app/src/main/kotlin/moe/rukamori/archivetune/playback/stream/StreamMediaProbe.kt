/*
 * Sonora (2026), GPL-3.0
 * Range-probe strategy adapted from BitChord's StreamResolver (GPL-3.0).
 */

package moe.rukamori.archivetune.playback.stream

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val PLAYBACK_STREAM_CHUNK_BYTES = 8 * 1024 * 1024L
private const val PROBE_OFFSET = 1024 * 1024L
private const val PROBE_READ_BYTES = 16 * 1024L

internal class StreamProbeException(val statusCode: Int, host: String) :
    IOException("Stream probe failed: HTTP $statusCode from $host")

internal class StreamMediaProbe(private val client: Call.Factory) {
    // A slow probe is inconclusive; an actual HTTP rejection still fails the candidate.
    suspend fun verifyWithin(url: String, headers: Map<String, String>, contentLength: Long, budgetMs: Long): Boolean =
        withTimeoutOrNull(budgetMs) {
            verify(url, headers, contentLength)
            true
        } ?: false

    suspend fun verify(url: String, headers: Map<String, String>, contentLength: Long) {
        val mediaUrl = url.toHttpUrlOrNull() ?: throw IOException("Invalid media URL")
        val size = contentLength.takeIf { it > 0L }
            ?: mediaUrl.queryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L }
        // Check beyond the first MiB when possible: some URLs only work for the opening bytes.
        val start = if (size != null && size > PROBE_OFFSET + PROBE_READ_BYTES) PROBE_OFFSET else 0L
        val end = minOf(start + PLAYBACK_STREAM_CHUNK_BYTES, size ?: Long.MAX_VALUE) - 1L
        val request = Request.Builder().url(mediaUrl).apply {
            headers.forEach { (name, value) -> header(name, value) }
            header("Accept-Encoding", "identity")
            header("Range", "bytes=$start-$end")
        }.build()
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            val host = it.request.url.host
                            if (!it.isSuccessful) throw StreamProbeException(it.code, host)
                            if (it.code == 206 && it.header("Content-Range")?.startsWith("bytes $start-") != true ||
                                it.code != 206 && start != 0L
                            ) {
                                throw IOException("Media server ignored the requested range: $host")
                            }
                            val body = it.body
                            val type = body.contentType()
                            if (type?.type != "audio" && type?.toString() != "application/octet-stream") {
                                throw IOException("Non-audio response from $host")
                            }
                            val expected = size?.minus(start) ?: body.contentLength().takeIf { length -> length >= 0L }
                            val bytesToRead = minOf(PROBE_READ_BYTES, expected ?: PROBE_READ_BYTES)
                            if (bytesToRead <= 0L || !body.source().request(bytesToRead)) {
                                throw IOException("Incomplete audio response from $host")
                            }
                        }
                    } catch (failure: IOException) {
                        continuation.resumeWithException(failure)
                        return
                    }
                    continuation.resume(Unit)
                }
            })
        }
    }
}

internal suspend fun <T> firstPlayableStream(
    primary: suspend () -> T,
    fallback: suspend () -> T,
    isTerminal: (Exception) -> Boolean,
): T {
    val primaryFailure = try {
        return primary()
    } catch (failure: Exception) {
        if (failure is CancellationException || isTerminal(failure)) throw failure
        failure
    }
    try {
        return fallback()
    } catch (failure: Exception) {
        if (failure is CancellationException) throw failure
        if (primaryFailure is StreamProbeException && failure !is StreamProbeException && !isTerminal(failure)) {
            primaryFailure.addSuppressed(failure)
            throw primaryFailure
        }
        failure.addSuppressed(primaryFailure)
        throw failure
    }
}
