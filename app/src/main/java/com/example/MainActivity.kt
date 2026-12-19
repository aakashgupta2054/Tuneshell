package com.example

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.WebViewController
import com.example.model.UiEvent
import com.example.service.MusicPlaybackService
import com.example.ui.TuneShellScreen
import com.example.ui.TuneShellViewModel
import com.example.ui.theme.TuneShellTheme
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {

    private val viewModel: TuneShellViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        // Start foreground media playback service for background audio & lock-screen controls
        MusicPlaybackService.startOrEnsure(this)

        WebViewController.attachCallbacks(
            onTrackUpdated = { track ->
                viewModel.onTrackUpdated(track)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode) {
                    runCatching { setPictureInPictureParams(buildPipParams()) }
                }
            },
            onAdSkipped = { viewModel.onAdSkipped() },
            onBlocked = { entry -> viewModel.onAdOrTrackerBlocked(entry) },
            onExternalBlocked = { viewModel.onExternalLinkBlocked() },
            onPageState = { url, title, isLoading, progress, canBack, canForward, isOffline ->
                viewModel.onPageStateChanged(url, title, isLoading, progress, canBack, canForward, isOffline)
            },
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            viewModel.setShowNotificationBanner(!granted)
        }

        setContent {
            TuneShellTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    viewModel.setShowNotificationBanner(false)
                    if (granted) {
                        MusicPlaybackService.startOrEnsure(this@MainActivity)
                    }
                }

                // Handle WebView back navigation before exiting activity
                BackHandler(enabled = !uiState.isInPip) {
                    when {
                        uiState.isPlayerExpanded -> viewModel.closeExpandedPlayer()
                        uiState.isShieldSheetOpen -> viewModel.closeShieldSheet()
                        uiState.isSettingsSheetOpen -> viewModel.closeSettingsSheet()
                        WebViewController.goBack() -> Unit
                        else -> finish()
                    }
                }

                LaunchedEffect(uiState.track.isPlaying, uiState.settings.autoPipOnExitEnabled) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        runCatching { setPictureInPictureParams(buildPipParams()) }
                    }
                }

                LaunchedEffect(Unit) {
                    viewModel.events.collectLatest { event ->
                        when (event) {
                            is UiEvent.ShowMessage -> {
                                val text = if (event.formatArg != null) {
                                    getString(event.messageResId, event.formatArg)
                                } else {
                                    getString(event.messageResId)
                                }
                                snackbarHostState.showSnackbar(text)
                            }
                            UiEvent.EnterPip -> {
                                val entered = enterPipModeSafely()
                                if (!entered) {
                                    snackbarHostState.showSnackbar(getString(R.string.msg_pip_unavailable))
                                }
                            }
                            UiEvent.ClearWebCache -> WebViewController.clearCache()
                        }
                    }
                }

                TuneShellScreen(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.setShowNotificationBanner(false)
                        }
                    },
                    onDismissNotificationBanner = { viewModel.setShowNotificationBanner(false) },
                    onBack = { WebViewController.goBack() },
                    onReload = { WebViewController.reload() },
                    onOpenShield = viewModel::openShieldSheet,
                    onCloseShield = viewModel::closeShieldSheet,
                    onEnterPip = viewModel::requestPip,
                    onOpenSettings = viewModel::openSettingsSheet,
                    onCloseSettings = viewModel::closeSettingsSheet,
                    onExpandPlayer = viewModel::openExpandedPlayer,
                    onCloseExpandedPlayer = viewModel::closeExpandedPlayer,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onPrevious = viewModel::previousTrack,
                    onNext = viewModel::nextTrack,
                    onSeekToMs = viewModel::seekToMs,
                    onSeekBySeconds = viewModel::seekBySeconds,
                    onToggleMute = viewModel::toggleMute,
                    onSetPlaybackRate = viewModel::setPlaybackRate,
                    onSetSleepTimerMinutes = viewModel::setSleepTimerMinutes,
                    onToggleAdBlock = viewModel::toggleAdBlock,
                    onToggleCosmeticFilter = viewModel::toggleCosmeticFilter,
                    onToggleAutoSkipAds = viewModel::toggleAutoSkipAds,
                    onAddCustomRule = viewModel::addCustomRule,
                    onRemoveCustomRule = viewModel::removeCustomRule,
                    onResetBlockedStats = viewModel::resetBlockedStats,
                    onToggleBackgroundAudio = viewModel::toggleBackgroundAudio,
                    onToggleAutoPip = viewModel::toggleAutoPip,
                    onToggleFloatingPlayerMode = viewModel::toggleFloatingPlayerMode,
                    onToggleDesktopMode = viewModel::toggleDesktopMode,
                    onToggleKeepScreenOn = viewModel::toggleKeepScreenOn,
                    onShortcut = viewModel::navigateToShortcut,
                    onClearCache = viewModel::clearCache,
                    onRetryLoad = viewModel::retryLoad,
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = viewModel.uiState.value
        if (state.settings.autoPipOnExitEnabled && state.track.isPlaying) {
            enterPipModeSafely()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        viewModel.setPipMode(isInPictureInPictureMode)
    }

    override fun onDestroy() {
        if (isFinishing && !viewModel.uiState.value.settings.backgroundAudioEnabled) {
            WebViewController.destroyIfAllowed()
            MusicPlaybackService.stop(this)
        }
        super.onDestroy()
    }

    private fun enterPipModeSafely(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val supportsPip = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if (!supportsPip) return false
        return runCatching {
            enterPictureInPictureMode(buildPipParams())
        }.getOrDefault(false)
    }

    private fun buildPipParams(): PictureInPictureParams {
        val track = viewModel.uiState.value.track
        val prevAction = RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            getString(R.string.notification_action_prev),
            getString(R.string.cd_previous),
            serviceActionPendingIntent(MusicPlaybackService.ACTION_PREV, 101),
        )
        val playPauseAction = RemoteAction(
            Icon.createWithResource(
                this,
                if (track.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            ),
            getString(
                if (track.isPlaying) R.string.notification_action_pause else R.string.notification_action_play,
            ),
            getString(if (track.isPlaying) R.string.cd_pause else R.string.cd_play),
            serviceActionPendingIntent(MusicPlaybackService.ACTION_PLAY_PAUSE, 102),
        )
        val nextAction = RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            getString(R.string.notification_action_next),
            getString(R.string.cd_next),
            serviceActionPendingIntent(MusicPlaybackService.ACTION_NEXT, 103),
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 7))
            .setActions(listOf(prevAction, playPauseAction, nextAction))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(
                viewModel.uiState.value.settings.autoPipOnExitEnabled && track.isPlaying,
            )
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MusicPlaybackService::class.java).apply { this.action = action }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getService(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
