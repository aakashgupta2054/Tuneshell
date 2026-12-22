package com.example.browser

/**
 * JavaScript payload injected into music.youtube.com to:
 * 1) Strip adPlacements, playerAds, and adSlots from player JSON payloads (JSON.parse, fetch, ytInitialPlayerResponse)
 * 2) Hide desktop & mobile ad banners, promoted cards, and upsell dialogs
 * 3) Auto-mute & fast-forward/skip audio/video ad breaks and resume playback cleanly
 * 4) Keep background audio alive (visibility + focus patches + auto-confirm prompts)
 * 5) Sync live track metadata, playback state, and progress back to native Kotlin MediaSession
 */
object YouTubeMusicScripts {

    fun buildBootstrapScript(
        adBlockEnabled: Boolean,
        cosmeticFilterEnabled: Boolean,
        autoSkipEnabled: Boolean,
        backgroundAudioEnabled: Boolean,
    ): String = """
        (function() {
            const CONFIG = {
                adBlock: $adBlockEnabled,
                cosmeticFilter: $cosmeticFilterEnabled,
                autoSkip: $autoSkipEnabled,
                backgroundKeepAlive: $backgroundAudioEnabled
            };
            window.__tuneShellConfig = CONFIG;

            // --- 1. Cosmetic Ad & Upsell CSS (Desktop + Mobile YT Music) ---
            const STYLE_ID = 'tuneshell-shield-css';
            let existingStyle = document.getElementById(STYLE_ID);
            if (CONFIG.cosmeticFilter) {
                const css = `
                    ytmusic-mealbar-promo-renderer,
                    ytmusic-statement-banner-renderer,
                    ytmusic-fullbleed-ad-renderer,
                    ytmusic-ad-slot-renderer,
                    ytmusic-promoted-sparkles-text-search-renderer,
                    ytmusic-upsell-dialog-renderer,
                    ytmusic-popup-container tp-yt-paper-dialog:has(ytmusic-mealbar-promo-renderer),
                    ytmusic-popup-container tp-yt-paper-dialog:has(ytmusic-upsell-dialog-renderer),
                    ytd-ad-slot-renderer,
                    ytd-banner-promo-renderer,
                    ytd-in-feed-ad-layout-renderer,
                    ytm-promoted-sparkles-web-renderer,
                    ytm-promoted-video-renderer,
                    ytm-companion-ad-renderer,
                    ytm-mealbar-promo-renderer,
                    ytm-statement-banner-renderer,
                    .ytp-ad-overlay-container,
                    .ytp-ad-message-container,
                    .ytp-ad-module,
                    .ytp-ad-preview-container,
                    .ytp-ad-player-overlay,
                    .ytp-ad-player-overlay-layout,
                    .ytp-ad-text-overlay,
                    #masthead-ad,
                    #player-ads,
                    .ad-container,
                    .video-ads {
                        display: none !important;
                        visibility: hidden !important;
                        height: 0 !important;
                        max-height: 0 !important;
                        overflow: hidden !important;
                        pointer-events: none !important;
                    }
                    html, body {
                        overscroll-behavior-y: contain !important;
                    }
                `;
                if (!existingStyle) {
                    existingStyle = document.createElement('style');
                    existingStyle.id = STYLE_ID;
                    (document.head || document.documentElement).appendChild(existingStyle);
                }
                existingStyle.textContent = css;
            } else if (existingStyle) {
                existingStyle.remove();
            }

            // --- 2. Prevent Page Visibility / Blur Pausing for Background Audio ---
            if (CONFIG.backgroundKeepAlive && !window.__tuneShellVisibilityPatched) {
                window.__tuneShellVisibilityPatched = true;
                try {
                    Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
                    Object.defineProperty(document, 'webkitHidden', { get: () => false, configurable: true });
                    Object.defineProperty(document, 'hasFocus', { value: () => true, configurable: true });
                    ['visibilitychange', 'webkitvisibilitychange'].forEach(function(evtName) {
                        document.addEventListener(evtName, function(e) {
                            if (window.__tuneShellConfig && window.__tuneShellConfig.backgroundKeepAlive) {
                                e.stopImmediatePropagation();
                            }
                        }, true);
                    });
                } catch (_) {}
            }

            // --- 2b. Capture YouTube Music's native MediaSession action handlers ---
            if (!window.__tuneShellMediaHandlersInstalled) {
                window.__tuneShellMediaHandlersInstalled = true;
                window.__tuneShellMediaHandlers = window.__tuneShellMediaHandlers || {};
                try {
                    if (navigator.mediaSession && typeof navigator.mediaSession.setActionHandler === 'function') {
                        const origSetHandler = navigator.mediaSession.setActionHandler.bind(navigator.mediaSession);
                        navigator.mediaSession.setActionHandler = function(action, handler) {
                            if (handler) {
                                window.__tuneShellMediaHandlers[action] = handler;
                            } else {
                                delete window.__tuneShellMediaHandlers[action];
                            }
                            return origSetHandler(action, handler);
                        };
                    }
                } catch (_) {}
            }

            // --- 3. Deep Player JSON Ad-Payload Stripper (install once) ---
            if (!window.__tuneShellAdInterceptorInstalled) {
                window.__tuneShellAdInterceptorInstalled = true;

                let lastStripReport = 0;
                function reportAdBlocked() {
                    const now = Date.now();
                    if (now - lastStripReport > 1200) {
                        lastStripReport = now;
                        try {
                            if (window.TuneShellBridge && window.TuneShellBridge.onAdSkipped) {
                                window.TuneShellBridge.onAdSkipped();
                            }
                        } catch (_) {}
                    }
                }

                const AD_KEYS = ['adPlacements', 'playerAds', 'adSlots', 'adBreakHeartbeatParams', 'adBreakParams'];
                function stripAdsFromObject(obj, depth) {
                    if (!obj || typeof obj !== 'object' || depth > 4) return false;
                    let stripped = false;
                    for (let i = 0; i < AD_KEYS.length; i++) {
                        const key = AD_KEYS[i];
                        if (Object.prototype.hasOwnProperty.call(obj, key)) {
                            const val = obj[key];
                            if (Array.isArray(val) && val.length > 0) {
                                obj[key] = [];
                                stripped = true;
                            } else if (val && typeof val === 'object') {
                                delete obj[key];
                                stripped = true;
                            } else if (typeof val === 'string' && val.length > 0) {
                                delete obj[key];
                                stripped = true;
                            }
                        }
                    }
                    if (obj.playerResponse && typeof obj.playerResponse === 'object') {
                        if (stripAdsFromObject(obj.playerResponse, depth + 1)) stripped = true;
                    }
                    if (obj.playbackTracking && typeof obj.playbackTracking === 'object') {
                        if (obj.playbackTracking.ptrackingUrl) delete obj.playbackTracking.ptrackingUrl;
                        if (obj.playbackTracking.atrUrl) delete obj.playbackTracking.atrUrl;
                    }
                    if (Array.isArray(obj.contents)) {
                        for (let i = obj.contents.length - 1; i >= 0; i--) {
                            const item = obj.contents[i];
                            if (item && (
                                item.adSlotRenderer ||
                                item.promotedSparklesWebRenderer ||
                                item.promotedVideoRenderer ||
                                item.bannerPromoRenderer ||
                                item.statementBannerRenderer
                            )) {
                                obj.contents.splice(i, 1);
                                stripped = true;
                            }
                        }
                    }
                    return stripped;
                }

                // Clean any already-parsed initial player response
                try {
                    if (window.ytInitialPlayerResponse && window.__tuneShellConfig.adBlock) {
                        if (stripAdsFromObject(window.ytInitialPlayerResponse, 0)) reportAdBlocked();
                    }
                    let _initialPlayerResp = window.ytInitialPlayerResponse;
                    Object.defineProperty(window, 'ytInitialPlayerResponse', {
                        configurable: true,
                        get: function() { return _initialPlayerResp; },
                        set: function(val) {
                            if (window.__tuneShellConfig && window.__tuneShellConfig.adBlock && val && typeof val === 'object') {
                                if (stripAdsFromObject(val, 0)) reportAdBlocked();
                            }
                            _initialPlayerResp = val;
                        }
                    });
                } catch (_) {}

                // Patch JSON.parse to scrub ad metadata from inline player configs
                try {
                    const origParse = JSON.parse;
                    JSON.parse = function(text, reviver) {
                        const result = origParse.call(this, text, reviver);
                        if (window.__tuneShellConfig && window.__tuneShellConfig.adBlock && result && typeof result === 'object') {
                            if (
                                result.adPlacements || result.playerAds || result.adSlots ||
                                (result.playerResponse && (result.playerResponse.adPlacements || result.playerResponse.playerAds))
                            ) {
                                if (stripAdsFromObject(result, 0)) reportAdBlocked();
                            }
                        }
                        return result;
                    };
                } catch (_) {}

                // Patch Response.prototype.json for /youtubei/v1/player and /next responses
                try {
                    const origJson = Response.prototype.json;
                    Response.prototype.json = function() {
                        const resp = this;
                        return origJson.call(resp).then(function(data) {
                            if (window.__tuneShellConfig && window.__tuneShellConfig.adBlock && data && typeof data === 'object') {
                                if (stripAdsFromObject(data, 0)) reportAdBlocked();
                            }
                            return data;
                        });
                    };
                } catch (_) {}

                // Patch window.fetch to short-circuit ad_break & ads stats cleanly
                try {
                    const origFetch = window.fetch;
                    window.fetch = function(input, init) {
                        const url = typeof input === 'string' ? input : (input && input.url ? input.url : '');
                        if (window.__tuneShellConfig && window.__tuneShellConfig.adBlock && url) {
                            const lower = url.toLowerCase();
                            if (
                                lower.indexOf('/youtubei/v1/player/ad_break') !== -1 ||
                                lower.indexOf('/api/stats/ads') !== -1 ||
                                lower.indexOf('/pagead/') !== -1 ||
                                lower.indexOf('doubleclick.net') !== -1
                            ) {
                                reportAdBlocked();
                                return Promise.resolve(new Response('{}', {
                                    status: 200,
                                    headers: { 'Content-Type': 'application/json' }
                                }));
                            }
                        }
                        return origFetch.apply(this, arguments);
                    };
                } catch (_) {}
            }

            // --- 4. Install continuous observer loop once ---
            if (window.__tuneShellLoopInstalled) {
                if (window.__tuneShellPushState) window.__tuneShellPushState();
                return;
            }
            window.__tuneShellLoopInstalled = true;

            let wasMutedForAd = false;
            let savedPlaybackRate = 1.0;
            let lastAdReportTime = 0;

            function getMediaElement() {
                return document.querySelector('video') || document.querySelector('audio');
            }

            function dismissPrompts() {
                try {
                    const confirmButtons = document.querySelectorAll(
                        'yt-confirm-dialog-renderer yt-button-renderer#confirm-button button, ' +
                        'ytmusic-you-there-renderer yt-button-renderer button, ' +
                        'ytmusic-mealbar-promo-renderer #dismiss-button button, ' +
                        'ytmusic-mealbar-promo-renderer .dismiss-button, ' +
                        'ytm-mealbar-promo-renderer button'
                    );
                    confirmButtons.forEach((btn) => {
                        const text = (btn.innerText || btn.getAttribute('aria-label') || '').toLowerCase();
                        if (
                            text.includes('yes') || text.includes('continue') ||
                            text.includes('dismiss') || text.includes('no thanks') ||
                            text.includes('not now') || text.includes('skip trial')
                        ) {
                            btn.click();
                        }
                    });
                } catch (_) {}
            }

            function handleAds(media) {
                const cfg = window.__tuneShellConfig || {};
                if (!cfg.adBlock || !cfg.autoSkip) return false;

                const playerEl = document.querySelector('.html5-video-player') ||
                                 document.querySelector('#movie_player') ||
                                 document.querySelector('#player');
                const adShowing = Boolean(
                    playerEl && (
                        playerEl.classList.contains('ad-showing') ||
                        playerEl.classList.contains('ad-interrupting')
                    )
                );

                // Click any visible skip button immediately (desktop + mobile)
                const skipSelectors = [
                    '.ytp-ad-skip-button',
                    '.ytp-ad-skip-button-modern',
                    '.ytp-skip-ad-button',
                    'button.ytp-ad-skip-button-slot',
                    '.ytp-ad-skip-button-container button',
                    '.ytp-ad-overlay-close-button',
                    '[id^="skip-button"] button',
                    'button[aria-label*="Skip ad" i]',
                    'button[aria-label*="Skip Ad" i]'
                ];
                let clickedSkip = false;
                for (let i = 0; i < skipSelectors.length; i++) {
                    const btn = document.querySelector(skipSelectors[i]);
                    if (btn && btn.offsetParent !== null) {
                        btn.click();
                        clickedSkip = true;
                    }
                }

                if (adShowing && media) {
                    if (!wasMutedForAd) {
                        savedPlaybackRate = (Number.isFinite(media.playbackRate) && media.playbackRate <= 3) ? media.playbackRate : 1.0;
                        if (!media.muted) {
                            wasMutedForAd = true;
                            media.muted = true;
                        }
                    }
                    if (Number.isFinite(media.duration) && media.duration > 0 && media.duration < 180) {
                        try { media.currentTime = Math.max(0, media.duration - 0.05); } catch (_) {}
                    } else if (media.playbackRate < 8) {
                        try { media.playbackRate = 16; } catch (_) {}
                    }
                    const now = Date.now();
                    if (now - lastAdReportTime > 2500) {
                        lastAdReportTime = now;
                        if (window.TuneShellBridge && window.TuneShellBridge.onAdSkipped) {
                            window.TuneShellBridge.onAdSkipped();
                        }
                    }
                    return true;
                } else {
                    if (wasMutedForAd && media) {
                        media.muted = false;
                        wasMutedForAd = false;
                        // Ensure music actually continues if ad skip paused the element
                        if (media.paused) {
                            media.play().catch(function(){});
                        }
                    }
                    if (media && media.playbackRate > 4) {
                        media.playbackRate = savedPlaybackRate || 1.0;
                    }
                    if (clickedSkip) {
                        const now = Date.now();
                        if (now - lastAdReportTime > 2500) {
                            lastAdReportTime = now;
                            if (window.TuneShellBridge && window.TuneShellBridge.onAdSkipped) {
                                window.TuneShellBridge.onAdSkipped();
                            }
                        }
                    }
                    return false;
                }
            }

            function readTrackMetadata(media, isAdPlaying) {
                const msMeta = (navigator.mediaSession && navigator.mediaSession.metadata) || null;
                let title = (msMeta && msMeta.title) ? msMeta.title : '';
                let artist = (msMeta && msMeta.artist) ? msMeta.artist : '';
                let album = (msMeta && msMeta.album) ? msMeta.album : '';
                let artwork = '';

                if (msMeta && msMeta.artwork && msMeta.artwork.length > 0) {
                    let best = msMeta.artwork[msMeta.artwork.length - 1];
                    for (const item of msMeta.artwork) {
                        if (item && item.src) best = item;
                    }
                    artwork = best && best.src ? best.src : '';
                }

                if (!title) {
                    const domTitle = document.querySelector(
                        'ytmusic-player-bar .title, .middle-controls .title, .music-player-title, .song-title'
                    );
                    if (domTitle) title = (domTitle.textContent || '').trim();
                }
                if (!artist) {
                    const domArtist = document.querySelector(
                        'ytmusic-player-bar .byline, .middle-controls .byline, .subtitle.ytmusic-player-bar, .artist-name'
                    );
                    if (domArtist) artist = (domArtist.textContent || '').replace(/\s+/g, ' ').trim();
                }
                if (!artwork) {
                    const img = document.querySelector(
                        'ytmusic-player-bar img.image, #song-image img, .thumbnail-image-wrapper img'
                    );
                    if (img && img.src && img.src.startsWith('http')) {
                        artwork = img.src;
                    }
                }

                const hasMedia = Boolean(title) || Boolean(media && Number.isFinite(media.duration) && media.duration > 0);
                const isPlaying = Boolean(media && !media.paused && !media.ended);
                const isMuted = Boolean(media && media.muted);
                const positionMs = (media && Number.isFinite(media.currentTime)) ? Math.round(media.currentTime * 1000) : 0;
                const durationMs = (media && Number.isFinite(media.duration)) ? Math.round(media.duration * 1000) : 0;
                const rate = (media && Number.isFinite(media.playbackRate) && media.playbackRate <= 3) ? media.playbackRate : 1.0;

                return JSON.stringify({
                    title: title,
                    artist: artist,
                    album: album,
                    artworkUrl: artwork,
                    isPlaying: isPlaying,
                    isMuted: isMuted,
                    positionMs: positionMs,
                    durationMs: durationMs,
                    playbackRate: rate,
                    isAdPlaying: isAdPlaying,
                    hasMedia: hasMedia
                });
            }

            let lastPayload = '';
            function pushState() {
                try {
                    const media = getMediaElement();
                    const isAd = handleAds(media);
                    if (window.__tuneShellConfig && window.__tuneShellConfig.cosmeticFilter) {
                        dismissPrompts();
                    }
                    const payload = readTrackMetadata(media, isAd);
                    if (payload !== lastPayload && window.TuneShellBridge && window.TuneShellBridge.onPlaybackState) {
                        lastPayload = payload;
                        window.TuneShellBridge.onPlaybackState(payload);
                    }
                } catch (_) {}
            }

            window.__tuneShellPushState = pushState;
            setInterval(pushState, 350);

            // Fast MutationObserver for instant ad-skip reaction
            try {
                const observer = new MutationObserver(function() {
                    const media = getMediaElement();
                    if (media) handleAds(media);
                });
                const root = document.body || document.documentElement;
                if (root) {
                    observer.observe(root, { childList: true, subtree: true, attributes: true, attributeFilter: ['class'] });
                }
            } catch (_) {}

            pushState();
        })();
    """.trimIndent()

    val TOGGLE_PLAY_PAUSE_JS: String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media) {
                if (media.paused) {
                    media.play().catch(function(){});
                } else {
                    media.pause();
                }
            } else {
                const btn = document.querySelector('#play-pause-button, ytmusic-player-bar tp-yt-paper-icon-button.play-pause-button, button[aria-label="Play"], button[aria-label="Pause"]');
                if (btn) btn.click();
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    val PLAY_JS: String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media && media.paused) {
                media.play().catch(function(){});
            } else if (!media) {
                const btn = document.querySelector('#play-pause-button, button[aria-label="Play"]');
                if (btn) btn.click();
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    val PAUSE_JS: String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media && !media.paused) {
                media.pause();
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    val NEXT_TRACK_JS: String = """
        (function() {
            let triggered = false;
            // 1. YouTube Music's own registered MediaSession nexttrack handler (most reliable)
            try {
                const h = window.__tuneShellMediaHandlers && window.__tuneShellMediaHandlers['nexttrack'];
                if (typeof h === 'function') {
                    h({ action: 'nexttrack' });
                    triggered = true;
                }
            } catch (_) {}

            // 2. YouTube internal player API
            if (!triggered) {
                try {
                    const p = document.querySelector('#movie_player') || document.querySelector('.html5-video-player');
                    if (p && typeof p.nextVideo === 'function') {
                        p.nextVideo();
                        triggered = true;
                    }
                } catch (_) {}
            }

            // 3. Desktop + Mobile DOM buttons (including inner button inside custom element)
            if (!triggered) {
                const selectors = [
                    'ytmusic-player-bar .next-button',
                    'tp-yt-paper-icon-button.next-button',
                    'yt-icon-button.next-button',
                    '.next-button',
                    '.ytp-next-button',
                    'button[aria-label*="Next song" i]',
                    'button[aria-label*="Next track" i]',
                    'button[aria-label="Next" i]',
                    'button[title*="Next" i]',
                    'tp-yt-paper-icon-button[aria-label*="Next" i]'
                ];
                for (let i = 0; i < selectors.length; i++) {
                    const el = document.querySelector(selectors[i]);
                    if (el && !el.disabled && el.getAttribute('aria-disabled') !== 'true') {
                        const inner = el.querySelector('button') || (el.shadowRoot && el.shadowRoot.querySelector('button'));
                        if (inner) { inner.click(); } else { el.click(); }
                        triggered = true;
                        break;
                    }
                }
            }

            // 4. Native YouTube Music keyboard shortcut fallback (Shift + N)
            if (!triggered) {
                try {
                    const target = document.body || document.documentElement;
                    target.dispatchEvent(new KeyboardEvent('keydown', {
                        key: 'N', code: 'KeyN', shiftKey: true, keyCode: 78, which: 78,
                        bubbles: true, cancelable: true
                    }));
                } catch (_) {}
            }

            if (window.__tuneShellPushState) {
                setTimeout(window.__tuneShellPushState, 250);
                setTimeout(window.__tuneShellPushState, 750);
                setTimeout(window.__tuneShellPushState, 1500);
            }
        })();
    """.trimIndent()

    val PREVIOUS_TRACK_JS: String = """
        (function() {
            let triggered = false;
            // 1. YouTube Music's own registered MediaSession previoustrack handler
            try {
                const h = window.__tuneShellMediaHandlers && window.__tuneShellMediaHandlers['previoustrack'];
                if (typeof h === 'function') {
                    h({ action: 'previoustrack' });
                    triggered = true;
                }
            } catch (_) {}

            // 2. YouTube internal player API
            if (!triggered) {
                try {
                    const p = document.querySelector('#movie_player') || document.querySelector('.html5-video-player');
                    if (p && typeof p.previousVideo === 'function') {
                        p.previousVideo();
                        triggered = true;
                    }
                } catch (_) {}
            }

            // 3. Desktop + Mobile DOM buttons (including inner button inside custom element)
            if (!triggered) {
                const selectors = [
                    'ytmusic-player-bar .previous-button',
                    'tp-yt-paper-icon-button.previous-button',
                    'yt-icon-button.previous-button',
                    '.previous-button',
                    '.ytp-prev-button',
                    'button[aria-label*="Previous song" i]',
                    'button[aria-label*="Previous track" i]',
                    'button[aria-label="Previous" i]',
                    'button[title*="Previous" i]',
                    'tp-yt-paper-icon-button[aria-label*="Previous" i]'
                ];
                for (let i = 0; i < selectors.length; i++) {
                    const el = document.querySelector(selectors[i]);
                    if (el && !el.disabled && el.getAttribute('aria-disabled') !== 'true') {
                        const inner = el.querySelector('button') || (el.shadowRoot && el.shadowRoot.querySelector('button'));
                        if (inner) { inner.click(); } else { el.click(); }
                        triggered = true;
                        break;
                    }
                }
            }

            // 4. Native YouTube Music keyboard shortcut fallback (Shift + P)
            if (!triggered) {
                try {
                    const target = document.body || document.documentElement;
                    target.dispatchEvent(new KeyboardEvent('keydown', {
                        key: 'P', code: 'KeyP', shiftKey: true, keyCode: 80, which: 80,
                        bubbles: true, cancelable: true
                    }));
                    triggered = true;
                } catch (_) {}
            }

            // 5. Fallback restart only if nothing else could switch
            if (!triggered) {
                const media = document.querySelector('video') || document.querySelector('audio');
                if (media) media.currentTime = 0;
            }

            if (window.__tuneShellPushState) {
                setTimeout(window.__tuneShellPushState, 250);
                setTimeout(window.__tuneShellPushState, 750);
                setTimeout(window.__tuneShellPushState, 1500);
            }
        })();
    """.trimIndent()

    fun seekToSeconds(seconds: Double): String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media && Number.isFinite(media.duration) && media.duration > 0) {
                media.currentTime = Math.max(0, Math.min(media.duration, $seconds));
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    fun seekBySeconds(deltaSeconds: Double): String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media && Number.isFinite(media.duration)) {
                media.currentTime = Math.max(0, Math.min(media.duration, media.currentTime + ($deltaSeconds)));
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    fun setMuted(muted: Boolean): String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media) media.muted = $muted;
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    fun setPlaybackRate(rate: Float): String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media) media.playbackRate = $rate;
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()
}
