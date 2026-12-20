package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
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
import com.example.model.TrackInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Coordinates the single YouTube Music WebView instance across Compose UI, Activity lifecycle,
 * Picture-in-Picture transitions, and MusicPlaybackService.
 */
object WebViewController {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val MOBILE_USER_AGENT_CLEAN_SUFFIX =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var webViewRef: WeakReference<BackgroundMusicWebView>? = null
    private var adBlocker: AdBlockerEngine? = null
    private var lastSettings: BrowserSettings = BrowserSettings()
    private var onExternalBlockedCallback: (() -> Unit)? = null
    private var onAdSkippedCallback: (() -> Unit)? = null
    private var onTrackUpdatedCallback: ((TrackInfo) -> Unit)? = null
    private var onBlockedCallback: ((BlockedEntry) -> Unit)? = null
    private var onPageStateCallback: ((url: String, title: String, isLoading: Boolean, progress: Int, canBack: Boolean, canForward: Boolean, isOfflineError: Boolean) -> Unit)? = null

    private val _trackState = MutableStateFlow(TrackInfo())
    val trackState: StateFlow<TrackInfo> = _trackState.asStateFlow()

    fun attachCallbacks(
        onTrackUpdated: (TrackInfo) -> Unit,
        onAdSkipped: () -> Unit,
        onBlocked: (BlockedEntry) -> Unit,
        onExternalBlocked: () -> Unit,
        onPageState: (url: String, title: String, isLoading: Boolean, progress: Int, canBack: Boolean, canForward: Boolean, isOfflineError: Boolean) -> Unit,
    ) {
        onTrackUpdatedCallback = onTrackUpdated
        onAdSkippedCallback = onAdSkipped
        onBlockedCallback = onBlocked
        onExternalBlockedCallback = onExternalBlocked
        onPageStateCallback = onPageState
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(context: Context, initialSettings: BrowserSettings): BackgroundMusicWebView {
        val existing = webViewRef?.get()
        if (existing != null) {
            (existing.parent as? ViewGroup)?.removeView(existing)
            applySettings(existing, initialSettings, reloadIfUaChanged = false)
            return existing
        }

        lastSettings = initialSettings
        val engine = AdBlockerEngine(
            onBlocked = { entry ->
                mainHandler.post { onBlockedCallback?.invoke(entry) }
            },
        ).also {
            it.setEnabled(initialSettings.adBlockEnabled)
            it.setCustomRules(initialSettings.customRules)
        }
        adBlocker = engine

        val webView = BackgroundMusicWebView(context.applicationContext).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.parseColor("#0B0B0F"))
            allowBackgroundPlayback = initialSettings.backgroundAudioEnabled
            keepScreenOn = initialSettings.keepScreenOn

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = false
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                userAgentString = if (initialSettings.desktopModeEnabled) {
                    DESKTOP_USER_AGENT
                } else {
                    MOBILE_USER_AGENT_CLEAN_SUFFIX
                }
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
                    val targetUrl = request?.url?.toString() ?: return true
                    val isAllowed = engine.isAllowedNavigationUrl(targetUrl)
                    if (!isAllowed) {
                        mainHandler.post { onExternalBlockedCallback?.invoke() }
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
                    injectScripts(view)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    loading = false
                    currentProgress = 100
                    injectScripts(view)
                    CookieManager.getInstance().flush()
                    emitPageState(view, url, loading, currentProgress, false)
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    emitPageState(view, url, loading, currentProgress, false)
                    injectScripts(view)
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
                    val currentUrl = view?.url ?: AdBlockerEngine.HOME_URL
                    webViewRef = null
                    mainHandler.post {
                        runCatching {
                            (view?.parent as? ViewGroup)?.removeView(view)
                            view?.destroy()
                        }
                        if (view != null) {
                            getOrCreateWebView(view.context, lastSettings).loadUrl(currentUrl)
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
                        injectScripts(view)
                    }
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    // Only grant protected media ID if requested by music.youtube.com for DRM audio
                    val origin = request?.origin?.toString().orEmpty()
                    val isYtMusic = origin.startsWith("https://music.youtube.com")
                    val allowed = request?.resources?.filter {
                        it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                    }.orEmpty().toTypedArray()
                    if (isYtMusic && allowed.isNotEmpty()) {
                        request?.grant(allowed)
                    } else {
                        request?.deny()
                    }
                }
            }

            loadUrl(AdBlockerEngine.HOME_URL)
        }

        webViewRef = WeakReference(webView)
        return webView
    }

    private fun emitPageState(
        view: WebView?,
        url: String?,
        isLoading: Boolean,
        progress: Int,
        isOfflineError: Boolean,
    ) {
        val safeUrl = url ?: AdBlockerEngine.HOME_URL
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
        val uaChanged = lastSettings.desktopModeEnabled != settings.desktopModeEnabled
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
            view.settings.userAgentString = if (settings.desktopModeEnabled) {
                DESKTOP_USER_AGENT
            } else {
                MOBILE_USER_AGENT_CLEAN_SUFFIX
            }
            if (reloadIfUaChanged) {
                view.reload()
            }
        } else if (scriptConfigChanged) {
            injectScripts(view)
        }
    }

    private fun injectScripts(view: WebView?) {
        view ?: return
        val script = YouTubeMusicScripts.buildBootstrapScript(
            adBlockEnabled = lastSettings.adBlockEnabled,
            cosmeticFilterEnabled = lastSettings.adBlockEnabled && lastSettings.cosmeticFilterEnabled,
            autoSkipEnabled = lastSettings.adBlockEnabled && lastSettings.autoSkipAdsEnabled,
            backgroundAudioEnabled = lastSettings.backgroundAudioEnabled,
        )
        view.evaluateJavascript(script, null)
    }

    fun evalJs(js: String) {
        mainHandler.post {
            webViewRef?.get()?.evaluateJavascript(js, null)
        }
    }

    fun togglePlayPause() = evalJs(YouTubeMusicScripts.TOGGLE_PLAY_PAUSE_JS)
    fun play() = evalJs(YouTubeMusicScripts.PLAY_JS)
    fun pause() = evalJs(YouTubeMusicScripts.PAUSE_JS)
    fun nextTrack() = evalJs(YouTubeMusicScripts.NEXT_TRACK_JS)
    fun previousTrack() = evalJs(YouTubeMusicScripts.PREVIOUS_TRACK_JS)
    fun seekToMs(positionMs: Long) = evalJs(YouTubeMusicScripts.seekToSeconds(positionMs / 1000.0))
    fun seekBySeconds(delta: Double) = evalJs(YouTubeMusicScripts.seekBySeconds(delta))
    fun setMuted(muted: Boolean) = evalJs(YouTubeMusicScripts.setMuted(muted))
    fun setPlaybackRate(rate: Float) = evalJs(YouTubeMusicScripts.setPlaybackRate(rate))

    fun loadAllowedUrl(url: String) {
        mainHandler.post {
            val view = webViewRef?.get() ?: return@post
            if (adBlocker?.isAllowedNavigationUrl(url) == true) {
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
