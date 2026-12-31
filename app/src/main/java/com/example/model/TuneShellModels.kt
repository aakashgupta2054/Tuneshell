package com.example.model

import androidx.compose.runtime.Immutable

@Immutable
data class TrackInfo(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackRate: Float = 1.0f,
    val isAdPlaying: Boolean = false,
    val hasMedia: Boolean = false,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

@Immutable
data class BlockedEntry(
    val id: Long,
    val hostOrPattern: String,
    val reason: String,
    val timestampMs: Long,
)

@Immutable
data class BrowserSettings(
    val adBlockEnabled: Boolean = true,
    val cosmeticFilterEnabled: Boolean = true,
    val autoSkipAdsEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = true,
    val autoPipOnExitEnabled: Boolean = true,
    val floatingPlayerMode: Boolean = true,
    val desktopModeEnabled: Boolean = false,
    val keepScreenOn: Boolean = false,
    val totalBlockedCount: Long = 0L,
    val customRules: Set<String> = emptySet(),
)

enum class MusicPlatform(
    val homeUrl: String,
    val domainLabel: String,
    val displayName: String,
    val requiresDesktopUserAgent: Boolean,
) {
    YOUTUBE_MUSIC(
        homeUrl = "https://music.youtube.com/",
        domainLabel = "music.youtube.com",
        displayName = "YouTube Music",
        requiresDesktopUserAgent = false,
    ),
    SPOTIFY(
        homeUrl = "https://open.spotify.com/",
        domainLabel = "open.spotify.com",
        displayName = "Spotify",
        requiresDesktopUserAgent = false,
    ),
}

enum class MusicShortcut(val url: String) {
    HOME("https://music.youtube.com/"),
    EXPLORE("https://music.youtube.com/explore"),
    LIBRARY("https://music.youtube.com/library"),
    SEARCH("https://music.youtube.com/search"),
}

sealed interface UiEvent {
    data class ShowMessage(
        val messageResId: Int,
        val formatArg: Int? = null,
        val stringArg: String? = null,
    ) : UiEvent
    data object EnterPip : UiEvent
    data object ClearWebCache : UiEvent
}
