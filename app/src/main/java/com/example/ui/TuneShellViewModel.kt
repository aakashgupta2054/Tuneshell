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
import com.example.model.MusicPlatform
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
    val selectedPlatform: MusicPlatform? = null,
    val currentUrl: String = AdBlockerEngine.HOME_URL,
    val pageTitle: String = "",
    val isLoading: Boolean = true,
    val loadProgress: Int = 15,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isOffline: Boolean = false,
    val isInPip: Boolean = false,
    val isAboutSheetOpen: Boolean = false,
    val sessionBlockedCount: Long = 0L,
    val showNotificationBanner: Boolean = false,
    val track: TrackInfo = TrackInfo(),
    val settings: BrowserSettings = BUILT_IN_SETTINGS,
) {
    companion object {
        val BUILT_IN_SETTINGS = BrowserSettings(
            adBlockEnabled = true,
            cosmeticFilterEnabled = true,
            autoSkipAdsEnabled = true,
            backgroundAudioEnabled = true,
            autoPipOnExitEnabled = true,
            floatingPlayerMode = false,
            desktopModeEnabled = false,
            keepScreenOn = false,
        )
    }
}

class TuneShellViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = TuneShellPreferences(application)

    private val _uiState = MutableStateFlow(TuneShellUiState())
    val uiState: StateFlow<TuneShellUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var pendingBlockedDelta = 0L
    private var blockedFlushJob: Job? = null

    init {
        // Keep all protection, background audio, and auto-PiP features permanently built-in & enabled
        WebViewController.applySettings(TuneShellUiState.BUILT_IN_SETTINGS)
        viewModelScope.launch {
            preferences.settingsFlow.collectLatest { prefs ->
                val enforced = TuneShellUiState.BUILT_IN_SETTINGS.copy(
                    totalBlockedCount = prefs.totalBlockedCount,
                )
                _uiState.update { it.copy(settings = enforced) }
                WebViewController.applySettings(enforced)
            }
        }
    }

    fun selectPlatform(platform: MusicPlatform) {
        val previous = _uiState.value.selectedPlatform
        val changingPlatform = previous != null && previous != platform
        _uiState.update {
            it.copy(
                selectedPlatform = platform,
                currentUrl = platform.homeUrl,
                isAboutSheetOpen = false,
                isOffline = false,
                isLoading = if (changingPlatform || previous == null) true else it.isLoading,
                loadProgress = if (changingPlatform || previous == null) 15 else it.loadProgress,
                canGoBack = if (changingPlatform) false else it.canGoBack,
                track = if (changingPlatform) TrackInfo() else it.track,
            )
        }
        WebViewController.switchPlatform(platform)
    }

    fun returnToPlatformChooser() {
        _uiState.update {
            it.copy(
                selectedPlatform = null,
                isAboutSheetOpen = false,
            )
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

    fun onAdOrTrackerBlocked(@Suppress("UNUSED_PARAMETER") entry: BlockedEntry) {
        _uiState.update { state ->
            state.copy(sessionBlockedCount = state.sessionBlockedCount + 1L)
        }
        batchPersistBlockedCount()
    }

    fun onAdSkipped() {
        _uiState.update { state ->
            state.copy(sessionBlockedCount = state.sessionBlockedCount + 1L)
        }
        batchPersistBlockedCount()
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

    fun onExternalLinkBlocked(platform: MusicPlatform) {
        _events.tryEmit(
            UiEvent.ShowMessage(
                messageResId = R.string.msg_external_blocked_platform,
                stringArg = platform.displayName,
            ),
        )
    }

    fun onSpotifyDrmError() {
        _events.tryEmit(UiEvent.ShowMessage(R.string.msg_spotify_drm_error))
    }

    fun onShieldInfoTap() {
        _uiState.update { it.copy(isAboutSheetOpen = true) }
    }

    fun closeAboutSheet() {
        _uiState.update { it.copy(isAboutSheetOpen = false) }
    }

    fun setPipMode(inPip: Boolean) {
        _uiState.update { it.copy(isInPip = inPip) }
    }

    fun setShowNotificationBanner(show: Boolean) {
        _uiState.update { it.copy(showNotificationBanner = show) }
    }

    fun requestPip() {
        _events.tryEmit(UiEvent.EnterPip)
    }

    fun retryLoad() {
        _uiState.update { it.copy(isOffline = false, isLoading = true) }
        WebViewController.reload()
    }
}
