package com.example.ui.music

/**
 * Pure artwork URL candidates and shared resolution tiers for Coil, offline downloads,
 * and notification caching.
 *
 * Fixes applied:
 * - Supports both `-` (songs/albums) and `_` (artists/playlists/webradio) JioSaavn resolution tokens.
 * - Preserves query suffixes (e.g. `?bch=...`) across resolution upgrades/fallbacks.
 * - Adds intermediate `150x150` fallback when upgrading a `50x50` image.
 * - Preserves `http://` fallback after `https://` for Radio/JioSaavn CDNs when needed,
 *   while keeping working YouTube (`i.ytimg.com` / `hqdefault.jpg`) untouched.
 * - Defines shared pixel tiers so rows/cards/headers/player share cache entries.
 */
object MusicArtworkUrls {
    const val ROW_ART_PX = 160
    const val CARD_ART_PX = 480
    const val HEADER_ART_PX = 720
    const val NOTIFICATION_ART_PX = 544
    const val PLAYER_ART_PX = 1200

    private val saavnSized = Regex("([-_])(\\d{2,4})x(\\d{2,4})\\.(jpg|jpeg|png|webp)(?=$|[?#])", RegexOption.IGNORE_CASE)
    private val ytThumb = Regex("https?://i\\.ytimg\\.com/vi/([A-Za-z0-9_-]{11})/", RegexOption.IGNORE_CASE)

    fun tierPxForDp(sizeDp: Float, fill: Boolean = false): Int = when {
        fill && sizeDp >= 200f -> HEADER_ART_PX
        fill -> CARD_ART_PX
        sizeDp >= 230f -> PLAYER_ART_PX
        sizeDp >= 145f -> HEADER_ART_PX
        sizeDp >= 64f -> CARD_ART_PX
        else -> ROW_ART_PX
    }

    private fun cleanRaw(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return ""
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    fun isLocalUri(url: String): Boolean =
        url.startsWith("file://") || url.startsWith("content://") || url.startsWith("android.resource://")

    fun normalize(url: String): String {
        val cleaned = cleanRaw(url)
        if (cleaned.isEmpty()) return ""
        if (isLocalUri(cleaned)) return cleaned
        var out = if (cleaned.startsWith("http://", ignoreCase = true)) {
            "https://" + cleaned.substring(7)
        } else {
            cleaned
        }
        // Stable, query-free YouTube thumbnail URL that is always available.
        ytThumb.find(out)?.let { m ->
            out = "https://i.ytimg.com/vi/${m.groupValues[1]}/hqdefault.jpg"
        }
        return out
    }

    fun original(url: String): String = normalize(url)

    fun highRes(url: String): String {
        val norm = normalize(url)
        if (norm.isEmpty() || isLocalUri(norm)) return norm
        if (!norm.contains("saavncdn.com", ignoreCase = true)) return norm
        return saavnSized.replace(norm) { m -> "${m.groupValues[1]}500x500.${m.groupValues[4].lowercase()}" }
    }

    private fun mediumSaavn(norm: String): String? {
        if (!norm.contains("saavncdn.com", ignoreCase = true)) return null
        val match = saavnSized.find(norm) ?: return null
        val w = match.groupValues[2].toIntOrNull() ?: 0
        if (w == 150) return null
        return saavnSized.replace(norm) { m -> "${m.groupValues[1]}150x150.${m.groupValues[4].lowercase()}" }
    }

    /** Ordered candidates: highest genuine resolution first, lower-res & scheme fallbacks next. */
    fun candidates(url: String): List<String> {
        val cleaned = cleanRaw(url)
        if (cleaned.isEmpty()) return emptyList()
        if (isLocalUri(cleaned)) return listOf(cleaned)
        if (!cleaned.startsWith("http://", ignoreCase = true) &&
            !cleaned.startsWith("https://", ignoreCase = true)
        ) {
            return emptyList()
        }
        val norm = normalize(cleaned)
        if (norm.isEmpty()) return emptyList()
        val hi = highRes(norm)
        val med = mediumSaavn(norm)
        val out = mutableListOf(hi)
        if (med != null) out += med
        out += norm
        // Preserve original http:// at the end for non-YouTube hosts (e.g. Radio favicons without valid TLS).
        if (cleaned.startsWith("http://", ignoreCase = true) && ytThumb.find(norm) == null) {
            out += cleaned
        }
        return out.filter { it.isNotBlank() }.distinct()
    }

    /**
     * Full candidate chain including `http://` fallback after all `https://` attempts
     * for JioSaavn CDN or Radio logos (never applied to YouTube Music URLs).
     */
    fun playbackCandidates(url: String, isRadio: Boolean = false): List<String> {
        val base = candidates(url)
        if (base.isEmpty() || isLocalUri(base.first())) return base
        if (base.any { ytThumb.find(it) != null }) return base
        val allowHttp = isRadio || base.any { it.contains("saavncdn.com", ignoreCase = true) }
        if (!allowHttp) return base
        val httpFallbacks = base.mapNotNull { candidate ->
            if (candidate.startsWith("https://", ignoreCase = true)) {
                "http://" + candidate.substring(8)
            } else null
        }
        return (base + httpFallbacks).distinct()
    }
}
