package com.example.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import com.example.model.BlockedEntry
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Enforces YouTube Music-only navigation and blocks ad, tracking, and custom-filtered requests.
 */
class AdBlockerEngine(
    private val onBlocked: (BlockedEntry) -> Unit,
) {
    private val enabled = AtomicBoolean(true)
    private val customRules = AtomicReference<List<String>>(emptyList())
    private val entryIdSeq = AtomicLong(1L)

    fun setEnabled(isEnabled: Boolean) {
        enabled.set(isEnabled)
    }

    fun isEnabled(): Boolean = enabled.get()

    fun setCustomRules(rules: Set<String>) {
        val normalized = rules.mapNotNull { normalizeRule(it) }
        customRules.set(normalized)
    }

    /**
     * Checks whether a top-level navigation URL is allowed in this YouTube Music-only browser.
     * Permits music.youtube.com plus Google sign-in endpoints required for account playback.
     */
    fun isAllowedNavigationUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (url == "about:blank") return true

        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false

        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return ALLOWED_NAVIGATION_HOSTS.any { allowed ->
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
            for (pattern in BLOCKED_PATH_PATTERNS) {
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
                lower.contains("/youtubei/") || lower.contains(".json") || lower.contains("get_midroll_info") -> {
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

        private val ALLOWED_NAVIGATION_HOSTS = setOf(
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

        private val SAFE_AUTH_HOSTS = setOf(
            "accounts.google.com",
            "accounts.youtube.com",
            "myaccount.google.com",
            "oauth2.googleapis.com",
            "gds.google.com",
        )

        private val BLOCKED_HOSTS = setOf(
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
        )

        private val BLOCKED_PATH_PATTERNS = listOf(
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
    }
}
