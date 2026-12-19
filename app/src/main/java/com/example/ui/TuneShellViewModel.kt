package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.browser.AdBlockerEngine
import com.example.browser.WebViewController
import com.example.data.TuneShellPreferences
import com.example.model.BlockedEntry
import com.example.model.BrowserSettings
import com.example.model.MusicShortcut
import com.example.model.TrackInfo
import com.example.model.UiEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TuneShellUiState(
    val currentUrl: String = AdBlockerEngine.HOME_URL,
    val pageTitle: String = "",
    val isLoading: Boolean = true,
    val loadProgress: Int = 15,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isOffline: Boolean = false,
    val isInPip: Boolean = false,
    val isShieldSheetOpen: Boolean = false,
    val isSettingsSheetOpen: Boolean = false,
    val isPlayerExpanded: Boolean = false,
    val sessionBlockedCount: Long = 0L,
    val recentBlocked: List<BlockedEntry> = emptyList(),
    val adSkippedFlash: Boolean = false,
    val sleepTimerRemainingSec: Int = 0,
    val showNotificationBanner: Boolean = false,
    val track: TrackInfo = TrackInfo(),
    val settings: BrowserSettings = BrowserSettings(),
)

class TuneShellViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = TuneShellPreferences(application)

    private val _uiState = MutableStateFlow(TuneShellUiState())
    val uiState: StateFlow<TuneShellUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var sleepTimerJob: Job? = null
    private var adSkippedFlashJob: Job? = null
    private var pendingBlockedDelta = 0L
    private var blockedFlushJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.settingsFlow.collectLatest { settings ->
                _uiState.update { it.copy(settings = settings) }
                WebViewController.applySettings(settings)
            }
        }
    }

    fun onTrackUpdated(track: TrackInfo) {
        _uiState.update { it.copy(track = track) }
    }

    fun onPageStateChanged(
        url: String,
        title: String,
        isLoading: Boolean,
        progress: Int,
        canBack: Boolean,
        canForward: Boolean,
        isOfflineError: Boolean,
    ) {
        _uiState.update {
            it.copy(
                currentUrl = url,
                pageTitle = title,
                isLoading = isLoading,
                loadProgress = progress,
                canGoBack = canBack,
                canGoForward = canForward,
                isOffline = isOfflineError,
            )
        }
    }

    fun onAdOrTrackerBlocked(entry: BlockedEntry) {
        _uiState.update { state ->
            val updatedRecent = (listOf(entry) + state.recentBlocked).take(MAX_RECENT_BLOCKED)
            state.copy(
                sessionBlockedCount = state.sessionBlockedCount + 1L,
                recentBlocked = updatedRecent,
            )
        }
        batchPersistBlockedCount()
    }

    fun onAdSkipped() {
        val syntheticEntry = BlockedEntry(
            id = System.nanoTime(),
            hostOrPattern = "youtube.music/ad-break",
            reason = "Auto-skipped ad stream",
            timestampMs = System.currentTimeMillis(),
        )
        onAdOrTrackerBlocked(syntheticEntry)
        adSkippedFlashJob?.cancel()
        adSkippedFlashJob = viewModelScope.launch {
            _uiState.update { it.copy(adSkippedFlash = true) }
            delay(2800L)
            _uiState.update { it.copy(adSkippedFlash = false) }
        }
    }

    private fun batchPersistBlockedCount() {
        pendingBlockedDelta += 1L
        if (blockedFlushJob?.isActive == true) return
        blockedFlushJob = viewModelScope.launch {
            delay(1500L)
            val toPersist = pendingBlockedDelta
            pendingBlockedDelta = 0L
            if (toPersist > 0L) {
                preferences.incrementTotalBlocked(toPersist)
            }
        }
    }

    fun onExternalLinkBlocked() {
        _events.tryEmit(UiEvent.ShowMessage(R.string.msg_external_blocked))
    }

    fun setPipMode(inPip: Boolean) {
        _uiState.update {
            it.copy(
                isInPip = inPip,
                isShieldSheetOpen = if (inPip) false else it.isShieldSheetOpen,
                isSettingsSheetOpen = if (inPip) false else it.isSettingsSheetOpen,
                isPlayerExpanded = if (inPip) false else it.isPlayerExpanded,
            )
        }
    }

    fun setShowNotificationBanner(show: Boolean) {
        _uiState.update { it.copy(showNotificationBanner = show) }
    }

    fun openShieldSheet() = _uiState.update { it.copy(isShieldSheetOpen = true) }
    fun closeShieldSheet() = _uiState.update { it.copy(isShieldSheetOpen = false) }

    fun openSettingsSheet() = _uiState.update { it.copy(isSettingsSheetOpen = true) }
    fun closeSettingsSheet() = _uiState.update { it.copy(isSettingsSheetOpen = false) }

    fun openExpandedPlayer() = _uiState.update { it.copy(isPlayerExpanded = true) }
    fun closeExpandedPlayer() = _uiState.update { it.copy(isPlayerExpanded = false) }

    fun requestPip() {
        _events.tryEmit(UiEvent.EnterPip)
    }

    // --- Ad Blocker Controls ---
    fun toggleAdBlock(enabled: Boolean) {
        viewModelScope.launch { preferences.setAdBlockEnabled(enabled) }
    }

    fun toggleCosmeticFilter(enabled: Boolean) {
        viewModelScope.launch { preferences.setCosmeticFilterEnabled(enabled) }
    }

    fun toggleAutoSkipAds(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoSkipAdsEnabled(enabled) }
    }

    fun resetBlockedStats() {
        _uiState.update { it.copy(sessionBlockedCount = 0L, recentBlocked = emptyList()) }
        viewModelScope.launch { preferences.resetTotalBlocked() }
    }

    fun addCustomRule(rawRule: String) {
        val normalized = AdBlockerEngine.normalizeRule(rawRule)
        if (normalized == null) {
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_rule_invalid))
            return
        }
        viewModelScope.launch {
            preferences.addCustomRule(normalized)
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_rule_added))
        }
    }

    fun removeCustomRule(rule: String) {
        viewModelScope.launch { preferences.removeCustomRule(rule) }
    }

    // --- Browser Controls ---
    fun toggleBackgroundAudio(enabled: Boolean) {
        viewModelScope.launch { preferences.setBackgroundAudioEnabled(enabled) }
    }

    fun toggleAutoPip(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoPipOnExitEnabled(enabled) }
    }

    fun toggleFloatingPlayerMode(enabled: Boolean) {
        viewModelScope.launch { preferences.setFloatingPlayerMode(enabled) }
    }

    fun toggleDesktopMode(enabled: Boolean) {
        viewModelScope.launch { preferences.setDesktopModeEnabled(enabled) }
    }

    fun toggleKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { preferences.setKeepScreenOn(enabled) }
    }

    fun navigateToShortcut(shortcut: MusicShortcut) {
        _uiState.update { it.copy(isSettingsSheetOpen = false, isOffline = false) }
        WebViewController.loadAllowedUrl(shortcut.url)
    }

    fun clearCache() {
        _events.tryEmit(UiEvent.ClearWebCache)
        _events.tryEmit(UiEvent.ShowMessage(R.string.msg_cache_cleared))
    }

    fun retryLoad() {
        _uiState.update { it.copy(isOffline = false, isLoading = true) }
        WebViewController.reload()
    }

    // --- Playback Controls ---
    fun togglePlayPause() = WebViewController.togglePlayPause()
    fun nextTrack() = WebViewController.nextTrack()
    fun previousTrack() = WebViewController.previousTrack()
    fun seekToMs(positionMs: Long) = WebViewController.seekToMs(positionMs)
    fun seekBySeconds(delta: Double) = WebViewController.seekBySeconds(delta)
    fun toggleMute() = WebViewController.setMuted(!_uiState.value.track.isMuted)
    fun setPlaybackRate(rate: Float) = WebViewController.setPlaybackRate(rate)

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingSec = 0) }
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_sleep_timer_off))
            return
        }
        val totalSeconds = minutes * 60
        _uiState.update { it.copy(sleepTimerRemainingSec = totalSeconds) }
        _events.tryEmit(UiEvent.ShowMessage(R.string.msg_sleep_timer_set, minutes))
        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
                _uiState.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            WebViewController.pause()
        }
    }

    companion object {
        private const val MAX_RECENT_BLOCKED = 24
    }
}
