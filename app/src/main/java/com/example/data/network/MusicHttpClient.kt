package com.example.data.network

import com.example.data.castle.CastleDohDns
import kotlinx.coroutines.delay
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Shared HTTP client pool for CineMusic, Artwork, Lyrics, and Radio Browser calls.
 *
 * Uses a high-concurrency dispatcher (matching MainActivity), an identifying
 * User-Agent when the caller hasn't set one explicitly (fixing Radio/CDN 403/PNG downgrades),
 * System DNS with Cloudflare DoH fallback, HTML-poison rejection for image responses,
 * and a reusable 3-retry helper for flaky providers.
 */
object MusicHttpClient {
    const val USER_AGENT = "CineVault/6.0 (Android)"
    private const val IMAGE_ACCEPT =
        "image/avif,image/webp,image/png,image/jpeg,image/svg+xml,image/x-icon,image/*;q=0.8,*/*;q=0.5"

    private val sharedPool = ConnectionPool(32, 5, TimeUnit.MINUTES)

    private val resilientDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val clean = hostname.trim()
            if (isLocalOrIp(clean)) return Dns.SYSTEM.lookup(hostname)
            return try {
                Dns.SYSTEM.lookup(hostname).ifEmpty { CastleDohDns.lookup(hostname) }
            } catch (_: UnknownHostException) {
                CastleDohDns.lookup(hostname)
            }
        }
    }

    private fun isLocalOrIp(host: String): Boolean {
        if (host.isEmpty()) return true
        val lower = host.lowercase()
        if (lower == "localhost" || lower.endsWith(".local") || !lower.contains('.')) return true
        return lower.contains(':') || lower.all { it.isDigit() || it == '.' }
    }

    private fun defaultUserAgentBuilder(base: OkHttpClient.Builder): OkHttpClient.Builder =
        base.addInterceptor { chain ->
            val orig = chain.request()
            if (orig.header("User-Agent") != null) {
                chain.proceed(orig)
            } else {
                chain.proceed(orig.newBuilder().header("User-Agent", USER_AGENT).build())
            }
        }

    val client: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 96
            maxRequestsPerHost = 24
        }
        defaultUserAgentBuilder(
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(sharedPool)
                .dns(resilientDns)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true)
        ).build()
    }

    /** Alternate client using Cloudflare DoH first for retries when ISP/system DNS misroutes a provider. */
    val dohClient: OkHttpClient by lazy {
        client.newBuilder()
            .dns(CastleDohDns)
            .build()
    }

    /**
     * Dedicated artwork OkHttpClient for Coil and offline/notification caching:
     * sends an identifying User-Agent + Accept header and rejects non-image HTML/JSON
     * payloads (even HTTP 200 error pages) before they can poison caches.
     */
    val imageClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 96
            maxRequestsPerHost = 24
        }
        client.newBuilder()
            .dispatcher(dispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val orig = chain.request()
                val reqBuilder = orig.newBuilder()
                if (orig.header("User-Agent") == null) reqBuilder.header("User-Agent", USER_AGENT)
                if (orig.header("Accept") == null) reqBuilder.header("Accept", IMAGE_ACCEPT)
                val resp = chain.proceed(reqBuilder.build())
                if (resp.isSuccessful) {
                    validateImageResponse(resp)
                }
                resp
            }
            .build()
    }

    private fun validateImageResponse(resp: Response) {
        val ct = resp.header("Content-Type").orEmpty().lowercase()
        val body = resp.body ?: return
        val len = body.contentLength()
        if (len == 0L) {
            resp.close()
            throw IOException("Empty image response")
        }
        if (ct.startsWith("text/html") ||
            ct.startsWith("application/xhtml") ||
            ct.startsWith("application/json") ||
            ct.startsWith("text/plain")
        ) {
            resp.close()
            throw IOException("Non-image Content-Type: $ct")
        }
        val peek = runCatching { resp.peekBody(256).string() }.getOrDefault("")
        val trimmed = peek.trimStart().lowercase()
        if (trimmed.isNotEmpty() && !ct.contains("svg")) {
            val looksHtmlOrJson = trimmed.startsWith("<!doctype") ||
                trimmed.startsWith("<html") ||
                trimmed.startsWith("{") ||
                trimmed.startsWith("[") ||
                (trimmed.startsWith("<?xml") && !trimmed.contains("<svg"))
            if (looksHtmlOrJson) {
                resp.close()
                throw IOException("Non-image payload returned")
            }
        }
    }

    val downloadClient: OkHttpClient by lazy {
        defaultUserAgentBuilder(
            OkHttpClient.Builder()
                .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
                .dns(resilientDns)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(35, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true)
        ).build()
    }

    /**
     * Executes a provider request with [maxRetries] automatic retries after initial failure
     * (4 total attempts by default). Rotates to [dohClient] on later retries so transient
     * network/TLS/DNS issues recover without failing the provider screen.
     */
    suspend fun executeWithRetry(
        maxRetries: Int = 3,
        isAcceptableBody: (String) -> Boolean = { it.isNotBlank() },
        buildRequest: (attempt: Int) -> Request
    ): String? {
        val totalAttempts = 1 + maxRetries.coerceAtLeast(0)
        for (attempt in 0 until totalAttempts) {
            val httpClient = if (attempt >= 2) dohClient else client
            val retryableFailure = try {
                val req = buildRequest(attempt)
                httpClient.newCall(req).execute().use { resp ->
                    val code = resp.code
                    val body = if (resp.isSuccessful) resp.body?.string() else null
                    if (resp.isSuccessful && body != null && isAcceptableBody(body)) {
                        return body
                    }
                    code == 408 || code == 429 || code in 500..599 || resp.isSuccessful
                }
            } catch (_: Exception) {
                true
            }
            if (!retryableFailure || attempt >= totalAttempts - 1) break
            delay(220L * (attempt + 1))
        }
        return null
    }
}
