package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.model.BlockedEntry
import com.example.model.BrowserSettings
import com.example.model.MusicPlatform
import com.example.model.TrackInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * Coordinates the single music WebView instance across YouTube Music and Spotify,
 * Compose UI, Activity lifecycle, Picture-in-Picture transitions, and MusicPlaybackService.
 */
object WebViewController {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val MOBILE_USER_AGENT_CLEAN_SUFFIX =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val AUTH_HOSTS = setOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "accounts.spotify.com",
        "login.app.spotify.com",
        "challenge.spotify.com",
        "appleid.apple.com",
        "facebook.com",
        "www.facebook.com",
        "m.facebook.com",
        "consent.google.com",
        "consent.youtube.com",
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var webViewRef: WeakReference<BackgroundMusicWebView>? = null
    private var adBlocker: AdBlockerEngine? = null
    private var lastSettings: BrowserSettings = BrowserSettings()
    private var activePlatform: MusicPlatform = MusicPlatform.YOUTUBE_MUSIC
    private var hasReportedDrmError: Boolean = false
    private var onExternalBlockedCallback: ((MusicPlatform) -> Unit)? = null
    private var onDrmErrorCallback: (() -> Unit)? = null
    private var onAdSkippedCallback: (() -> Unit)? = null
    private var onTrackUpdatedCallback: ((TrackInfo) -> Unit)? = null
    private var onBlockedCallback: ((BlockedEntry) -> Unit)? = null
    private var onPageStateCallback: ((url: String, title: String, isLoading: Boolean, progress: Int, canBack: Boolean, canForward: Boolean, isOfflineError: Boolean) -> Unit)? = null

    private val _trackState = MutableStateFlow(TrackInfo())
    val trackState: StateFlow<TrackInfo> = _trackState.asStateFlow()

    fun getActivePlatform(): MusicPlatform = activePlatform

    fun attachCallbacks(
        onTrackUpdated: (TrackInfo) -> Unit,
        onAdSkipped: () -> Unit,
        onBlocked: (BlockedEntry) -> Unit,
        onExternalBlocked: (MusicPlatform) -> Unit,
        onDrmError: () -> Unit = {},
        onPageState: (url: String, title: String, isLoading: Boolean, progress: Int, canBack: Boolean, canForward: Boolean, isOfflineError: Boolean) -> Unit,
    ) {
        onTrackUpdatedCallback = onTrackUpdated
        onAdSkippedCallback = onAdSkipped
        onBlockedCallback = onBlocked
        onExternalBlockedCallback = onExternalBlocked
        onDrmErrorCallback = onDrmError
        onPageStateCallback = onPageState
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(
        context: Context,
        initialSettings: BrowserSettings,
        initialPlatform: MusicPlatform = activePlatform,
    ): BackgroundMusicWebView {
        val existing = webViewRef?.get()
        if (existing != null) {
            (existing.parent as? ViewGroup)?.removeView(existing)
            applySettings(existing, initialSettings, reloadIfUaChanged = false)
            if (activePlatform != initialPlatform) {
                switchPlatform(initialPlatform)
            }
            return existing
        }

        lastSettings = initialSettings
        activePlatform = initialPlatform
        val engine = AdBlockerEngine(
            onBlocked = { entry ->
                mainHandler.post { onBlockedCallback?.invoke(entry) }
            },
        ).also {
            it.setEnabled(initialSettings.adBlockEnabled)
            it.setActivePlatform(initialPlatform)
            it.setCustomRules(initialSettings.customRules)
        }
        adBlocker = engine

        val webView = BackgroundMusicWebView(context.applicationContext).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.parseColor("#0B0B0F"))
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isHorizontalScrollBarEnabled = false
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            allowBackgroundPlayback = initialSettings.backgroundAudioEnabled
            keepScreenOn = initialSettings.keepScreenOn

            setInitialScale(0)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                loadWithOverviewMode = false
                // Force exact real device dp width for Spotify so Desktop UA never lays out at 980px
                useWideViewPort = (initialPlatform != MusicPlatform.SPOTIFY)
                builtInZoomControls = false
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                userAgentString = resolveUserAgent(context.applicationContext, initialPlatform, initialSettings)
            }

            val musicWebView = this
            runCatching {
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(musicWebView, true)
                }
            }

            addJavascriptInterface(
                MediaBridge(
                    onTrackUpdated = { info ->
                        _trackState.value = info
                        mainHandler.post { onTrackUpdatedCallback?.invoke(info) }
                    },
                    onAdSkippedCallback = {
                        mainHandler.post { onAdSkippedCallback?.invoke() }
                    },
                ),
                MediaBridge.INTERFACE_NAME,
            )

            webViewClient = object : WebViewClient() {
                private var currentProgress = 0
                private var loading = true

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val targetUri = request?.url ?: return true
                    val scheme = targetUri.scheme?.lowercase(Locale.ROOT).orEmpty()
                    // Silently suppress native app-launch redirects (e.g. Spotify mobile web "Open App")
                    if (scheme == "spotify" || scheme == "intent" || scheme == "market") {
                        return true
                    }
                    val targetUrl = targetUri.toString()
                    val isAllowed = engine.isAllowedNavigationUrl(targetUrl, activePlatform)
                    if (!isAllowed) {
                        val platformSnapshot = activePlatform
                        mainHandler.post { onExternalBlockedCallback?.invoke(platformSnapshot) }
                        return true
                    }
                    return false
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val url = request?.url?.toString() ?: return null
                    if (engine.checkRequest(url) != null) {
                        return AdBlockerEngine.blockedResponseFor(url)
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    loading = true
                    currentProgress = 12
                    emitPageState(view, url, loading, currentProgress, false)
                    injectScripts(view, url)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    loading = false
                    currentProgress = 100
                    injectScripts(view, url)
                    runCatching { CookieManager.getInstance().flush() }
                    emitPageState(view, url, loading, currentProgress, false)
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    emitPageState(view, url, loading, currentProgress, false)
                    injectScripts(view, url)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        loading = false
                        emitPageState(view, request.url?.toString(), false, 100, true)
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    // Prevent app crash if the Chromium renderer/GPU process terminates
                    val currentUrl = view?.url ?: activePlatform.homeUrl
                    val platformToRestore = activePlatform
                    webViewRef = null
                    mainHandler.post {
                        runCatching {
                            (view?.parent as? ViewGroup)?.removeView(view)
                            view?.destroy()
                        }
                        if (view != null) {
                            getOrCreateWebView(view.context, lastSettings, platformToRestore).loadUrl(currentUrl)
                        }
                    }
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    val isLoading = newProgress in 1..99
                    emitPageState(view, view?.url, isLoading, newProgress, false)
                    if (newProgress >= 15) {
                        injectScripts(view, view?.url)
                    }
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request ?: return
                    // Grant protected media ID (Widevine DRM) synchronously to YouTube Music and Spotify origins
                    val host = request.origin?.host?.lowercase(Locale.ROOT).orEmpty()
                    val isAllowedMusicOrigin =
                        host == "music.youtube.com" ||
                            host == "open.spotify.com" ||
                            host.endsWith(".spotify.com")
                    val allowed = request.resources?.filter {
                        it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                    }.orEmpty().toTypedArray()
                    runCatching {
                        if (isAllowedMusicOrigin && allowed.isNotEmpty()) {
                            request.grant(allowed)
                        } else {
                            request.deny()
                        }
                    }
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    val msg = consoleMessage?.message().orEmpty()
                    if (activePlatform == MusicPlatform.SPOTIFY && consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        val lower = msg.lowercase(Locale.ROOT)
                        if (
                            lower.contains("eme") ||
                            lower.contains("widevine") ||
                            lower.contains("mediadrm") ||
                            lower.contains("keysystem") ||
                            lower.contains("playback disabled") ||
                            lower.contains("drm")
                        ) {
                            Log.w("TuneShellSpotify", "DRM/EME error: ${msg.take(240)}")
                            if (!hasReportedDrmError) {
                                hasReportedDrmError = true
                                mainHandler.post { onDrmErrorCallback?.invoke() }
                            }
                        }
                    }
                    return super.onConsoleMessage(consoleMessage)
                }
            }

            loadUrl(initialPlatform.homeUrl)
        }

        webViewRef = WeakReference(webView)
        return webView
    }

    fun switchPlatform(platform: MusicPlatform) {
        activePlatform = platform
        adBlocker?.setActivePlatform(platform)
        mainHandler.post {
            val view = webViewRef?.get() ?: return@post
            val currentHost = view.url?.let { runCatching { Uri.parse(it).host?.lowercase(Locale.ROOT) }.getOrNull() }.orEmpty()
            val expectedHost = when (platform) {
                MusicPlatform.YOUTUBE_MUSIC -> "music.youtube.com"
                MusicPlatform.SPOTIFY -> "open.spotify.com"
            }
            val alreadyOnPlatform = currentHost == expectedHost || currentHost.endsWith(".$expectedHost")
            val targetUa = resolveUserAgent(view.context, platform, lastSettings)
            val targetWideViewport = (platform != MusicPlatform.SPOTIFY)
            if (view.settings.userAgentString != targetUa) {
                view.settings.userAgentString = targetUa
            }
            if (view.settings.useWideViewPort != targetWideViewport) {
                view.settings.useWideViewPort = targetWideViewport
                view.settings.loadWithOverviewMode = false
                view.setInitialScale(0)
            }
            if (!alreadyOnPlatform) {
                hasReportedDrmError = false
                pause()
                _trackState.value = TrackInfo()
                view.stopLoading()
                view.clearHistory()
                view.loadUrl(platform.homeUrl)
            }
        }
    }

    private fun resolveUserAgent(
        context: Context,
        platform: MusicPlatform,
        settings: BrowserSettings,
    ): String {
        val defaultUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull().orEmpty()
        if (platform.requiresDesktopUserAgent || settings.desktopModeEnabled) {
            // Keep real device WebView Chromium version so Spotify unlocks full tracks & matches Widevine EME
            val chromeVersion = Regex("Chrome/([\\d.]+)").find(defaultUa)?.groupValues?.getOrNull(1)
            return if (!chromeVersion.isNullOrBlank()) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Safari/537.36"
            } else {
                DESKTOP_USER_AGENT
            }
        }
        // Derive clean mobile Chrome UA from the real device WebView engine so Chromium version matches DRM/EME
        if (defaultUa.isNotBlank()) {
            val cleaned = defaultUa
                .replace("; wv", "")
                .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
            if (cleaned.contains("Mobile") && cleaned.contains("Chrome/")) {
                return cleaned
            }
        }
        return MOBILE_USER_AGENT_CLEAN_SUFFIX
    }

    private fun emitPageState(
        view: WebView?,
        url: String?,
        isLoading: Boolean,
        progress: Int,
        isOfflineError: Boolean,
    ) {
        val safeUrl = url ?: activePlatform.homeUrl
        val title = view?.title.orEmpty()
        val canBack = view?.canGoBack() ?: false
        val canForward = view?.canGoForward() ?: false
        mainHandler.post {
            onPageStateCallback?.invoke(safeUrl, title, isLoading, progress, canBack, canForward, isOfflineError)
        }
    }

    fun applySettings(
        settings: BrowserSettings,
        reloadIfUaChanged: Boolean = true,
    ) {
        val view = webViewRef?.get() ?: run {
            lastSettings = settings
            return
        }
        applySettings(view, settings, reloadIfUaChanged)
    }

    private fun applySettings(
        view: BackgroundMusicWebView,
        settings: BrowserSettings,
        reloadIfUaChanged: Boolean,
    ) {
        val newUa = resolveUserAgent(view.context, activePlatform, settings)
        val uaChanged = view.settings.userAgentString != newUa
        val scriptConfigChanged =
            lastSettings.cosmeticFilterEnabled != settings.cosmeticFilterEnabled ||
                lastSettings.autoSkipAdsEnabled != settings.autoSkipAdsEnabled ||
                lastSettings.backgroundAudioEnabled != settings.backgroundAudioEnabled ||
                lastSettings.adBlockEnabled != settings.adBlockEnabled

        lastSettings = settings
        adBlocker?.setEnabled(settings.adBlockEnabled)
        adBlocker?.setCustomRules(settings.customRules)
        view.allowBackgroundPlayback = settings.backgroundAudioEnabled
        view.keepScreenOn = settings.keepScreenOn

        if (uaChanged) {
            view.settings.userAgentString = newUa
            if (reloadIfUaChanged) {
                view.reload()
            }
        } else if (scriptConfigChanged) {
            injectScripts(view, view.url)
        }
    }

    private fun injectScripts(view: WebView?, url: String?) {
        view ?: return
        val host = url?.let { runCatching { Uri.parse(it).host?.lowercase(Locale.ROOT) }.getOrNull() }.orEmpty()
        if (host.isNotEmpty() && AUTH_HOSTS.any { host == it || host.endsWith(".$it") }) {
            return
        }
        val useSpotify = host.endsWith("open.spotify.com") || activePlatform == MusicPlatform.SPOTIFY
        val script = if (useSpotify) {
            SpotifyScripts.buildBootstrapScript(
                adBlockEnabled = lastSettings.adBlockEnabled,
                cosmeticFilterEnabled = lastSettings.adBlockEnabled && lastSettings.cosmeticFilterEnabled,
                autoSkipEnabled = lastSettings.adBlockEnabled && lastSettings.autoSkipAdsEnabled,
                backgroundAudioEnabled = lastSettings.backgroundAudioEnabled,
            )
        } else {
            YouTubeMusicScripts.buildBootstrapScript(
                adBlockEnabled = lastSettings.adBlockEnabled,
                cosmeticFilterEnabled = lastSettings.adBlockEnabled && lastSettings.cosmeticFilterEnabled,
                autoSkipEnabled = lastSettings.adBlockEnabled && lastSettings.autoSkipAdsEnabled,
                backgroundAudioEnabled = lastSettings.backgroundAudioEnabled,
            )
        }
        view.evaluateJavascript(script, null)
    }

    fun evalJs(js: String) {
        mainHandler.post {
            webViewRef?.get()?.evaluateJavascript(js, null)
        }
    }

    fun togglePlayPause() = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.TOGGLE_PLAY_PAUSE_JS
        else YouTubeMusicScripts.TOGGLE_PLAY_PAUSE_JS,
    )

    fun play() = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.PLAY_JS
        else YouTubeMusicScripts.PLAY_JS,
    )

    fun pause() = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.PAUSE_JS
        else YouTubeMusicScripts.PAUSE_JS,
    )

    fun nextTrack() = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.NEXT_TRACK_JS
        else YouTubeMusicScripts.NEXT_TRACK_JS,
    )

    fun previousTrack() = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.PREVIOUS_TRACK_JS
        else YouTubeMusicScripts.PREVIOUS_TRACK_JS,
    )

    fun seekToMs(positionMs: Long) = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.seekToSeconds(positionMs / 1000.0)
        else YouTubeMusicScripts.seekToSeconds(positionMs / 1000.0),
    )

    fun seekBySeconds(delta: Double) = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.seekBySeconds(delta)
        else YouTubeMusicScripts.seekBySeconds(delta),
    )

    fun setMuted(muted: Boolean) = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.setMuted(muted)
        else YouTubeMusicScripts.setMuted(muted),
    )

    fun setPlaybackRate(rate: Float) = evalJs(
        if (activePlatform == MusicPlatform.SPOTIFY) SpotifyScripts.setPlaybackRate(rate)
        else YouTubeMusicScripts.setPlaybackRate(rate),
    )

    fun loadAllowedUrl(url: String) {
        mainHandler.post {
            val view = webViewRef?.get() ?: return@post
            if (adBlocker?.isAllowedNavigationUrl(url, activePlatform) == true) {
                view.loadUrl(url)
            }
        }
    }

    fun goBack(): Boolean {
        val view = webViewRef?.get() ?: return false
        return if (view.canGoBack()) {
            view.goBack()
            true
        } else {
            false
        }
    }

    fun goForward() {
        mainHandler.post {
            val view = webViewRef?.get() ?: return@post
            if (view.canGoForward()) view.goForward()
        }
    }

    fun reload() {
        mainHandler.post {
            webViewRef?.get()?.reload()
        }
    }

    fun clearCache() {
        mainHandler.post {
            webViewRef?.get()?.clearCache(true)
        }
    }

    fun destroyIfAllowed() {
        val view = webViewRef?.get() ?: return
        view.allowBackgroundPlayback = false
        (view.parent as? ViewGroup)?.removeView(view)
        view.stopLoading()
        view.loadUrl("about:blank")
        view.destroy()
        webViewRef = null
    }
}
