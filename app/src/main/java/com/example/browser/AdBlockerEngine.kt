package com.example.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import com.example.model.BlockedEntry
import com.example.model.MusicPlatform
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Enforces active-platform navigation lock (YouTube Music or Spotify) and blocks ad, tracking,
 * and custom-filtered requests cleanly without breaking playback or account sign-in.
 */
class AdBlockerEngine(
    private val onBlocked: (BlockedEntry) -> Unit,
) {
    private val enabled = AtomicBoolean(true)
    private val activePlatform = AtomicReference(MusicPlatform.YOUTUBE_MUSIC)
    private val customRules = AtomicReference<List<String>>(emptyList())
    private val entryIdSeq = AtomicLong(1L)

    fun setEnabled(isEnabled: Boolean) {
        enabled.set(isEnabled)
    }

    fun isEnabled(): Boolean = enabled.get()

    fun setActivePlatform(platform: MusicPlatform) {
        activePlatform.set(platform)
    }

    fun getActivePlatform(): MusicPlatform = activePlatform.get()

    fun setCustomRules(rules: Set<String>) {
        val normalized = rules.mapNotNull { normalizeRule(it) }
        customRules.set(normalized)
    }

    /**
     * Checks whether a top-level navigation URL is allowed for the active music platform.
     * Permits the active platform host plus OAuth/account sign-in endpoints required for playback.
     */
    fun isAllowedNavigationUrl(url: String?, platform: MusicPlatform = activePlatform.get()): Boolean {
        if (url.isNullOrBlank()) return false
        if (url == "about:blank") return true

        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false

        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        val allowlist = when (platform) {
            MusicPlatform.YOUTUBE_MUSIC -> YT_MUSIC_ALLOWED_HOSTS
            MusicPlatform.SPOTIFY -> SPOTIFY_ALLOWED_HOSTS
        }
        return allowlist.any { allowed ->
            host == allowed || host.endsWith(".$allowed")
        }
    }

    /**
     * Evaluates a subresource request URL and returns a blocked reason if it should be dropped.
     */
    fun checkRequest(url: String): String? {
        if (!enabled.get()) return null
        val lowerUrl = url.lowercase(Locale.ROOT)

        val uri = runCatching { Uri.parse(lowerUrl) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        if (scheme != "http" && scheme != "https") return null

        val host = uri.host?.trimEnd('.') ?: return null
        val path = uri.path ?: ""

        // Never break core authentication endpoints
        if (SAFE_AUTH_HOSTS.any { host == it || host.endsWith(".$it") }) {
            return null
        }

        // Never block Spotify audio CDN streams or essential web-player assets
        if (host.endsWith("scdn.co") || host.endsWith("spotifycdn.com")) {
            if (!path.contains("/ads/") && !path.contains("/ad-logic/")) {
                return null
            }
        }

        // Never block Spotify DRM Widevine licenses, playback APIs, auth tokens, sockets, or init scopes
        if (host.contains("spotify.com") && (
                host.contains("dealer") ||
                    host.contains("login5") ||
                    host.contains("apresolve") ||
                    path.contains("widevine") ||
                    path.contains("license") ||
                    path.contains("playback") ||
                    path.contains("connect-state") ||
                    path.contains("token") ||
                    path.contains("melody") ||
                    path.contains("gabo-receiver")
                )
        ) {
            return null
        }

        // 1. Check user-defined custom filter rules
        val userRules = customRules.get()
        for (rule in userRules) {
            if (host == rule || host.endsWith(".$rule") || lowerUrl.contains(rule)) {
                return recordBlocked(host, "Custom rule: $rule")
            }
        }

        // 2. Check known ad/tracking/telemetry hosts
        for (blockedHost in BLOCKED_HOSTS) {
            if (host == blockedHost || host.endsWith(".$blockedHost")) {
                return recordBlocked(host, "Ad / Tracker host")
            }
        }

        // 3. Check YouTube Music ad/tracking path patterns
        if (host.contains("youtube.com") || host.contains("googlevideo.com") || host.contains("google.com")) {
            for (pattern in YT_BLOCKED_PATH_PATTERNS) {
                if (path.contains(pattern) || lowerUrl.contains(pattern)) {
                    val label = if (path.isNotBlank()) "$host${path.take(28)}" else host
                    return recordBlocked(label, "Ad / Telemetry endpoint")
                }
            }
        }

        // 4. Check Spotify ad/telemetry path patterns (keeps spclient playback APIs intact)
        if (host.contains("spotify.com")) {
            for (pattern in SPOTIFY_BLOCKED_PATH_PATTERNS) {
                if (path.contains(pattern) || lowerUrl.contains(pattern)) {
                    val label = if (path.isNotBlank()) "$host${path.take(28)}" else host
                    return recordBlocked(label, "Ad / Telemetry endpoint")
                }
            }
        }

        return null
    }

    private fun recordBlocked(displayTarget: String, reason: String): String {
        val entry = BlockedEntry(
            id = entryIdSeq.getAndIncrement(),
            hostOrPattern = displayTarget.take(64),
            reason = reason,
            timestampMs = System.currentTimeMillis(),
        )
        onBlocked(entry)
        return reason
    }

    companion object {
        const val HOME_URL = "https://music.youtube.com/"

        fun blockedResponseFor(url: String): WebResourceResponse {
            val lower = url.lowercase(Locale.ROOT)
            return when {
                lower.contains("/youtubei/") ||
                    lower.contains(".json") ||
                    lower.contains("get_midroll_info") ||
                    lower.contains("/ads/") ||
                    lower.contains("/ad-logic/") ||
                    lower.contains("/api/v1/ads/") -> {
                    WebResourceResponse(
                        "application/json",
                        "utf-8",
                        200,
                        "OK",
                        mapOf("Cache-Control" to "no-store"),
                        ByteArrayInputStream("{}".toByteArray(Charsets.UTF_8)),
                    )
                }
                lower.contains(".js") -> {
                    WebResourceResponse(
                        "application/javascript",
                        "utf-8",
                        200,
                        "OK",
                        mapOf("Cache-Control" to "no-store"),
                        ByteArrayInputStream("/* blocked */".toByteArray(Charsets.UTF_8)),
                    )
                }
                lower.contains(".css") -> {
                    WebResourceResponse(
                        "text/css",
                        "utf-8",
                        200,
                        "OK",
                        mapOf("Cache-Control" to "no-store"),
                        ByteArrayInputStream(ByteArray(0)),
                    )
                }
                else -> WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    200,
                    "OK",
                    mapOf("Cache-Control" to "no-store"),
                    ByteArrayInputStream(ByteArray(0)),
                )
            }
        }

        fun normalizeRule(raw: String): String? {
            val trimmed = raw.trim().lowercase(Locale.ROOT)
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
            if (trimmed.length < 3 || trimmed.contains(' ')) return null
            if (!trimmed.contains('.') && !trimmed.contains('/')) return null
            return trimmed
        }

        private val YT_MUSIC_ALLOWED_HOSTS = setOf(
            "music.youtube.com",
            "accounts.google.com",
            "accounts.youtube.com",
            "myaccount.google.com",
            "consent.youtube.com",
            "consent.google.com",
            "gds.google.com",
            "ogs.google.com",
            "apis.google.com",
            "oauth2.googleapis.com",
        )

        private val SPOTIFY_ALLOWED_HOSTS = setOf(
            "open.spotify.com",
            "accounts.spotify.com",
            "login.app.spotify.com",
            "challenge.spotify.com",
            "accounts.google.com",
            "appleid.apple.com",
            "facebook.com",
            "www.facebook.com",
            "m.facebook.com",
            "consent.google.com",
            "gds.google.com",
            "oauth2.googleapis.com",
        )

        private val SAFE_AUTH_HOSTS = setOf(
            "accounts.google.com",
            "accounts.youtube.com",
            "myaccount.google.com",
            "oauth2.googleapis.com",
            "gds.google.com",
            "accounts.spotify.com",
            "login.app.spotify.com",
            "challenge.spotify.com",
            "appleid.apple.com",
        )

        private val BLOCKED_HOSTS = setOf(
            // Google / YouTube / General ad networks
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "google-analytics.com",
            "googletagmanager.com",
            "googletagservices.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "tpc.googlesyndication.com",
            "ade.googlesyndication.com",
            "s0.2mdn.net",
            "static.doubleclick.net",
            "googleads.g.doubleclick.net",
            "stats.g.doubleclick.net",
            "ad.doubleclick.net",
            "pubads.g.doubleclick.net",
            "securepubads.g.doubleclick.net",
            "ads.youtube.com",
            "analytics.google.com",
            "app-measurement.com",
            "crashlytics.com",
            "scorecardresearch.com",
            "quantserve.com",
            "moatads.com",
            "advertising.com",
            "adnxs.com",
            "fundingchoicesmessages.google.com",
            "imasdk.googleapis.com",
            "2mdn.net",
            "innovid.com",
            // Spotify ad hosts (internal logging/telemetry & audio CDNs are untouched to prevent playback stalls)
            "adeventtracker.spotify.com",
            "pixel.spotify.com",
            "amazon-adsystem.com",
            "rubiconproject.com",
            "pubmatic.com",
            "adsrvr.org",
            "criteo.com",
            "taboola.com",
            "outbrain.com",
            "casalemedia.com",
            "openx.net",
            "indexww.com",
        )

        private val YT_BLOCKED_PATH_PATTERNS = listOf(
            "/api/stats/ads",
            "/api/stats/atr",
            "/pagead/",
            "/ptracking",
            "/get_midroll_info",
            "/youtubei/v1/log_event",
            "/youtubei/v1/player/ad_break",
            "ad_type=",
            "adformat=",
            "&adurl=",
            "?adurl=",
            "&oad=",
            "?oad=",
            "ctier=l",
            "/pcs/activeview",
            "doubleclick",
        )

        private val SPOTIFY_BLOCKED_PATH_PATTERNS = listOf(
            "/ads/",
            "/ad-logic/",
            "/api/v1/ads/",
            "/ad_break",
            "/sponsored",
            "/ad-metadata",
        )
    }
}
