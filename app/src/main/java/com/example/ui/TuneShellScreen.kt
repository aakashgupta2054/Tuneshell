package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.WebViewController
import com.example.ui.components.AdShieldSheet
import com.example.ui.components.FloatingMiniPlayer
import com.example.ui.components.NowPlayingSheet
import com.example.ui.components.OfflineOverlay
import com.example.ui.components.PipPlayerOverlay
import com.example.ui.components.SettingsSheet
import com.example.ui.components.TopBrowserBar

@Composable
fun TuneShellScreen(
    uiState: TuneShellUiState,
    snackbarHostState: SnackbarHostState,
    onRequestNotificationPermission: () -> Unit,
    onDismissNotificationBanner: () -> Unit,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onOpenShield: () -> Unit,
    onCloseShield: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onExpandPlayer: () -> Unit,
    onCloseExpandedPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onSeekBySeconds: (Double) -> Unit,
    onToggleMute: () -> Unit,
    onSetPlaybackRate: (Float) -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleCosmeticFilter: (Boolean) -> Unit,
    onToggleAutoSkipAds: (Boolean) -> Unit,
    onAddCustomRule: (String) -> Unit,
    onRemoveCustomRule: (String) -> Unit,
    onResetBlockedStats: () -> Unit,
    onToggleBackgroundAudio: (Boolean) -> Unit,
    onToggleAutoPip: (Boolean) -> Unit,
    onToggleFloatingPlayerMode: (Boolean) -> Unit,
    onToggleDesktopMode: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onShortcut: (com.example.model.MusicShortcut) -> Unit,
    onClearCache: () -> Unit,
    onRetryLoad: () -> Unit,
) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = if (uiState.settings.floatingPlayerMode) 96.dp else 82.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(14.dp),
                )
            }
        },
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            // Top browser control capsule with status bar safe-area padding
            TopBrowserBar(
                canGoBack = uiState.canGoBack,
                isLoading = uiState.isLoading,
                loadProgress = uiState.loadProgress,
                adBlockEnabled = uiState.settings.adBlockEnabled,
                sessionBlockedCount = uiState.sessionBlockedCount,
                onBack = onBack,
                onReload = onReload,
                onOpenShield = onOpenShield,
                onEnterPip = onEnterPip,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.statusBarsPadding(),
            )

            // Optional notification permission hint banner (Android 13+)
            AnimatedVisibility(
                visible = uiState.showNotificationBanner,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.msg_enable_notifications),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onRequestNotificationPermission,
                            modifier = Modifier.testTag("notification_allow_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.action_allow),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        IconButton(
                            onClick = onDismissNotificationBanner,
                            modifier = Modifier.testTag("notification_dismiss_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Main browser viewport + Floating Mini Player overlay
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { containerSize = it },
            ) {
                // Dedicated YouTube Music WebView
                AndroidView(
                    factory = { ctx ->
                        WebViewController.getOrCreateWebView(ctx, uiState.settings)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            bottom = if (uiState.settings.floatingPlayerMode) 0.dp else 74.dp,
                        ),
                )

                // Offline state overlay
                if (uiState.isOffline) {
                    OfflineOverlay(onRetry = onRetryLoad)
                }

                // Floating or Docked Mini Player
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    FloatingMiniPlayer(
                        track = uiState.track,
                        isFloating = uiState.settings.floatingPlayerMode,
                        adSkippedFlash = uiState.adSkippedFlash,
                        containerWidthPx = containerSize.width.toFloat(),
                        containerHeightPx = containerSize.height.toFloat(),
                        onTogglePlayPause = onTogglePlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onExpand = onExpandPlayer,
                        onToggleFloating = {
                            onToggleFloatingPlayerMode(!uiState.settings.floatingPlayerMode)
                        },
                        onEnterPip = onEnterPip,
                    )
                }
            }
        }
        }

        if (uiState.isInPip) {
            PipPlayerOverlay(
                track = uiState.track,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // Expanded Now Playing Sheet
    if (uiState.isPlayerExpanded) {
        NowPlayingSheet(
            track = uiState.track,
            isFloatingMode = uiState.settings.floatingPlayerMode,
            sleepTimerRemainingSec = uiState.sleepTimerRemainingSec,
            onDismiss = onCloseExpandedPlayer,
            onTogglePlayPause = onTogglePlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onSeekToMs = onSeekToMs,
            onSeekBySeconds = onSeekBySeconds,
            onToggleMute = onToggleMute,
            onSetPlaybackRate = onSetPlaybackRate,
            onSetSleepTimerMinutes = onSetSleepTimerMinutes,
            onToggleFloatingMode = {
                onToggleFloatingPlayerMode(!uiState.settings.floatingPlayerMode)
            },
            onEnterPip = onEnterPip,
        )
    }

    // Ad Shield Sheet
    if (uiState.isShieldSheetOpen) {
        AdShieldSheet(
            settings = uiState.settings,
            sessionBlockedCount = uiState.sessionBlockedCount,
            recentBlocked = uiState.recentBlocked,
            onDismiss = onCloseShield,
            onToggleMaster = onToggleAdBlock,
            onToggleCosmetic = onToggleCosmeticFilter,
            onToggleAutoSkip = onToggleAutoSkipAds,
            onAddCustomRule = onAddCustomRule,
            onRemoveCustomRule = onRemoveCustomRule,
            onResetStats = onResetBlockedStats,
        )
    }

    // Browser Settings Sheet
    if (uiState.isSettingsSheetOpen) {
        SettingsSheet(
            settings = uiState.settings,
            onDismiss = onCloseSettings,
            onShortcut = onShortcut,
            onToggleBackgroundAudio = onToggleBackgroundAudio,
            onToggleAutoPip = onToggleAutoPip,
            onToggleFloatingPlayer = onToggleFloatingPlayerMode,
            onToggleDesktopMode = onToggleDesktopMode,
            onToggleKeepScreenOn = onToggleKeepScreenOn,
            onReload = onReload,
            onClearCache = onClearCache,
        )
    }
}
