package moe.rukamori.archivetune.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.playback.stream.StreamMediaProbe
import moe.rukamori.archivetune.playback.stream.StreamProbeException
import moe.rukamori.archivetune.playback.stream.firstPlayableStream
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class StreamMediaProbeTest {
    @Test
    fun forbiddenMediaFallsBackToCandidateThatServesBytesBeyondFirstMegabyte() = runBlocking {
        val probe = StreamMediaProbe(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.header("Range") != "bytes=1048576-9437183" || request.header("User-Agent") != "resolver-agent") {
                return@addInterceptor response(chain, 400, "text/plain", 0).build()
            }
            val refused = request.url.encodedPath == "/rejected"
            response(chain, if (refused) 403 else 206, "audio/webm", if (refused) 0 else 16_384)
                .header("Content-Range", "bytes 1048576-9437183/10485760").build()
        }.build())
        suspend fun candidate(path: String): String {
            assertTrue(probe.verifyWithin("https://media.example/$path", mapOf("User-Agent" to "resolver-agent"), 10_485_760L, 2_000))
            return path
        }

        assertEquals("alternate", firstPlayableStream({ candidate("rejected") }, { candidate("alternate") }) { false })
    }

    @Test
    fun rejectsAnErrorPageOrTruncatedAudioEvenWithSuccessfulHttpStatus() = runBlocking {
        for ((type, bytes) in listOf("text/html" to 512, "audio/webm" to 511)) {
            val probe = StreamMediaProbe(OkHttpClient.Builder().addInterceptor { chain ->
                if (chain.request().header("Range") != "bytes=0-511") {
                    return@addInterceptor response(chain, 400, "text/plain", 0).build()
                }
                response(chain, 200, type, bytes).build()
            }.build())
            val failure = runCatching { probe.verify("https://media.example/stream", emptyMap(), 512) }.exceptionOrNull()
            val expectedMessage = if (type == "text/html") "Non-audio response" else "Incomplete audio response"
            assertTrue(failure?.message.orEmpty(), failure is IOException && failure.message.orEmpty().startsWith(expectedMessage))
        }
    }

    @Test
    fun keepsTheMediaHttpStatusWhenFallbackCannotResolve() = runBlocking {
        val probe = StreamMediaProbe(OkHttpClient.Builder().addInterceptor { chain ->
            response(chain, 403, "text/plain", 0).build()
        }.build())
        val failure = runCatching {
            firstPlayableStream(
                { probe.verify("https://media.example/stream?ticket=private", emptyMap(), 0) },
                { throw IOException("No alternate stream") },
            ) { false }
        }.exceptionOrNull()
        assertEquals(403, (failure as? StreamProbeException)?.statusCode)
        assertFalse(failure?.message.orEmpty().contains("ticket"))
    }

    @Test
    fun cancelsInsteadOfTryingAnotherResolver() = runBlocking {
        var usedFallback = false
        val failure = runCatching {
            firstPlayableStream(
                { throw CancellationException("Playback changed") },
                { usedFallback = true },
            ) { false }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertFalse(usedFallback)
    }

    @Test(timeout = 5_000)
    fun foregroundBudgetLetsPlaybackContinueWhenProbeStalls() = runBlocking {
        val client = OkHttpClient()
        var requested = false
        var cancelled = false
        val probe = StreamMediaProbe { request ->
            val call = client.newCall(request)
            object : Call by call {
                override fun enqueue(responseCallback: Callback) {
                    requested = true
                    // Simulate a response that never arrives without opening a network connection.
                }

                override fun cancel() {
                    cancelled = true
                    call.cancel()
                }
            }
        }
        assertFalse(probe.verifyWithin("https://media.example/stalled", emptyMap(), 0, 150))
        assertTrue(requested && cancelled)
    }

    private fun response(chain: okhttp3.Interceptor.Chain, code: Int, type: String, bytes: Int): Response.Builder =
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test media response")
            .body(ByteArray(bytes).toResponseBody(type.toMediaType()))
}
