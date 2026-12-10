/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.playback.stream

import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.utils.StreamClientUtils
import okhttp3.Credentials
import okhttp3.Dns
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackStreamHttp @Inject constructor() {
    internal val client: OkHttpClient = OkHttpClient.Builder()
        .proxySelector(object : ProxySelector() {
            override fun select(uri: URI): List<Proxy> = listOf(YouTube.streamOkHttpProxy)

            override fun connectFailed(uri: URI, address: SocketAddress, failure: IOException) = Unit
        })
        .dns(Dns { hostname -> YouTube.dns.lookup(hostname) })
        .proxyAuthenticator { route, response ->
            val proxy = YouTube.streamProxy
            val username = YouTube.proxyUsername
            val password = YouTube.proxyPassword
            if (proxy?.type() != Proxy.Type.HTTP || route?.proxy != proxy ||
                username.isNullOrBlank() || password.isNullOrBlank() ||
                response.request.header("Proxy-Authorization") != null
            ) {
                null
            } else {
                response.request.newBuilder()
                    .header("Proxy-Authorization", Credentials.basic(username, password))
                    .build()
            }
        }
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            val host = request.url.host
            if (MEDIA_DOMAINS.none { host == it || host.endsWith(".$it") }) {
                return@addInterceptor chain.proceed(request)
            }
            val profile = StreamClientUtils.resolveRequestProfile(request.url)
            val builder = request.newBuilder()
            if (request.header("User-Agent") == null) builder.header("User-Agent", profile.userAgent)
            if (request.header("Origin") == null) profile.origin?.let { builder.header("Origin", it) }
            if (request.header("Referer") == null) profile.referer?.let { builder.header("Referer", it) }
            chain.proceed(builder.build())
        }
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            if (response.code == 403 &&
                (request.url.host == "googlevideo.com" || request.url.host.endsWith(".googlevideo.com"))
            ) {
                Timber.tag("YoutubeiResolver").w(
                    "Media HTTP 403 tokenPresent=%s nPresent=%s nError=%s userAgentPresent=%s " +
                        "rangePresent=%s redirected=%s routeProxy=%s",
                    !request.url.queryParameter("pot").isNullOrBlank(),
                    !request.url.queryParameter("n").isNullOrBlank(),
                    request.url.queryParameter("n")?.startsWith("enhanced_except_") == true,
                    !request.header("User-Agent").isNullOrBlank(),
                    request.header("Range") != null,
                    request.url.host != chain.call().request().url.host,
                    chain.connection()?.route()?.proxy?.type()?.name ?: "UNKNOWN",
                )
            }
            response
        }.build()

    internal val probe = StreamMediaProbe(client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build())

    private companion object {
        val MEDIA_DOMAINS = listOf("googlevideo.com", "googleusercontent.com", "youtube.com", "youtube-nocookie.com", "ytimg.com")
    }
}
