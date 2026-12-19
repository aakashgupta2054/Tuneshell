package com.example.browser

import android.webkit.JavascriptInterface
import com.example.model.TrackInfo
import org.json.JSONObject

/**
 * Minimal, sanitized JavaScript-to-Kotlin bridge receiving playback metadata and ad-skip events.
 */
class MediaBridge(
    private val onTrackUpdated: (TrackInfo) -> Unit,
    private val onAdSkippedCallback: () -> Unit,
) {
    @JavascriptInterface
    fun onPlaybackState(rawJson: String?) {
        if (rawJson.isNullOrBlank()) return
        runCatching {
            val json = JSONObject(rawJson)
            val title = json.optString("title", "").trim().take(160)
            val artist = json.optString("artist", "").trim().take(160)
            val album = json.optString("album", "").trim().take(160)
            val rawArtwork = json.optString("artworkUrl", "").trim()
            val safeArtwork = if (rawArtwork.startsWith("https://")) rawArtwork else ""
            val isPlaying = json.optBoolean("isPlaying", false)
            val isMuted = json.optBoolean("isMuted", false)
            val positionMs = json.optLong("positionMs", 0L).coerceAtLeast(0L)
            val durationMs = json.optLong("durationMs", 0L).coerceAtLeast(0L)
            val playbackRate = json.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.25f, 3.0f)
            val isAdPlaying = json.optBoolean("isAdPlaying", false)
            val hasMedia = json.optBoolean("hasMedia", false)

            onTrackUpdated(
                TrackInfo(
                    title = title,
                    artist = artist,
                    album = album,
                    artworkUrl = safeArtwork,
                    isPlaying = isPlaying,
                    isMuted = isMuted,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    playbackRate = playbackRate,
                    isAdPlaying = isAdPlaying,
                    hasMedia = hasMedia,
                ),
            )
        }
    }

    @JavascriptInterface
    fun onAdSkipped() {
        onAdSkippedCallback()
    }

    companion object {
        const val INTERFACE_NAME = "TuneShellBridge"
    }
}
