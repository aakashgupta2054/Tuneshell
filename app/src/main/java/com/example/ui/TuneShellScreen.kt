package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.WebViewController
import com.example.model.MusicPlatform
import com.example.ui.components.AboutDeveloperSheet
import com.example.ui.components.OfflineOverlay
import com.example.ui.components.PipPlayerOverlay
import com.example.ui.components.PlatformChooserScreen
import com.example.ui.components.TopBrowserBar

@Composable
fun TuneShellScreen(
    uiState: TuneShellUiState,
    snackbarHostState: SnackbarHostState,
    onSelectPlatform: (MusicPlatform) -> Unit,
    onSwitchPlatform: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDismissNotificationBanner: () -> Unit,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onShieldInfoTap: () -> Unit,
    onCloseAbout: () -> Unit,
    onEnterPip: () -> Unit,
    onRetryLoad: () -> Unit,
) {
    val activePlatform = uiState.selectedPlatform

    Box(modifier = Modifier.fillMaxSize()) {
        if (activePlatform == null && !uiState.isInPip) {
            PlatformChooserScreen(
                onSelectPlatform = onSelectPlatform,
                onOpenAbout = onShieldInfoTap,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val resolvedPlatform = activePlatform ?: WebViewController.getActivePlatform()
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(bottom = 16.dp),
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
                        .background(MaterialTheme.colorScheme.background)
                        .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets(0, 0, 0, 0))),
                ) {
                    TopBrowserBar(
                        activePlatform = resolvedPlatform,
                        canGoBack = true,
                        isLoading = uiState.isLoading,
                        loadProgress = uiState.loadProgress,
                        sessionBlockedCount = uiState.sessionBlockedCount,
                        onBack = onBack,
                        onReload = onReload,
                        onShieldInfoTap = onShieldInfoTap,
                        onSwitchPlatform = onSwitchPlatform,
                        onEnterPip = onEnterPip,
                        modifier = Modifier.statusBarsPadding(),
                    )

                    // Optional notification permission hint banner (Android 13+) for lock-screen media controls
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

                    // Full-screen unobstructed responsive YouTube Music / Spotify viewport
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding(),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                WebViewController.getOrCreateWebView(
                                    context = ctx,
                                    initialSettings = uiState.settings,
                                    initialPlatform = resolvedPlatform,
                                )
                            },
                            modifier = Modifier.fillMaxSize(),
                        )

                        if (uiState.isOffline) {
                            OfflineOverlay(onRetry = onRetryLoad)
                        }
                    }
                }
            }

            if (uiState.isInPip) {
                PipPlayerOverlay(
                    track = uiState.track,
                    activePlatform = resolvedPlatform,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    if (uiState.isAboutSheetOpen && !uiState.isInPip) {
        AboutDeveloperSheet(
            sessionBlockedCount = uiState.sessionBlockedCount,
            totalBlockedCount = uiState.settings.totalBlockedCount,
            onDismiss = onCloseAbout,
            onSwitchPlatform = if (activePlatform != null) onSwitchPlatform else null,
        )
    }
}
