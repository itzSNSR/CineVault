package com.example.data.castle

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * DNS-over-HTTPS resolver for the CASTLE API hosts. Some mobile networks block
 * or poison the API domains, so lookups go through Cloudflare DoH and fall
 * back to the system resolver on any error or local hostname.
 */
object CastleDohDns : Dns {
    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val doh: DnsOverHttps by lazy {
        DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://1.1.1.1/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1")
            )
            .build()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        if (isLocalOrIp(hostname)) return Dns.SYSTEM.lookup(hostname)
        return try {
            doh.lookup(hostname)
        } catch (_: Exception) {
            Dns.SYSTEM.lookup(hostname)
        }
    }

    private fun isLocalOrIp(host: String): Boolean {
        val clean = host.trim().lowercase()
        if (clean == "localhost" || clean.endsWith(".local")) return true
        return clean.matches(Regex("^[0-9.]+$")) || clean.contains(':')
    }
}
