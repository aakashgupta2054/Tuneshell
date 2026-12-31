package com.example.browser

/**
 * JavaScript payload injected into open.spotify.com to provide full feature parity with YouTube Music:
 * 1) Hide Spotify banner ads, sponsored slots, and upgrade prompts
 * 2) Short-circuit ad/telemetry fetch calls cleanly & strip ad fields from JSON responses
 * 3) Detect audio ad breaks, auto-mute (with mute-button fallback), fast-forward/skip, and restore audio
 * 4) Keep background audio alive (visibility + focus patches) & capture native MediaSession handlers
 * 5) Sync live track metadata, artwork, playback state, and progress back to native Kotlin MediaSession
 */
object SpotifyScripts {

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

            // --- 0. Enforce crisp 1:1 responsive viewport across all screen sizes & orientations ---
            function enforceViewport() {
                try {
                    let vp = document.querySelector('meta[name="viewport"]');
                    const desiredVp = 'width=device-width, initial-scale=1.0, viewport-fit=cover';
                    if (!vp) {
                        vp = document.createElement('meta');
                        vp.name = 'viewport';
                        vp.content = desiredVp;
                        (document.head || document.documentElement).appendChild(vp);
                    } else if (!vp.content || vp.content.indexOf('width=device-width') === -1) {
                        vp.content = desiredVp;
                    }
                } catch (_) {}
            }
            enforceViewport();

            // --- 1. Cosmetic Ad & Upgrade Prompt CSS + Full Multi-Breakpoint Responsive Engine ---
            const STYLE_ID = 'tuneshell-spotify-shield-css';
            let existingStyle = document.getElementById(STYLE_ID);
            const adCss = CONFIG.cosmeticFilter ? `
                [data-testid="leaderboard-ad"],
                [data-testid="ad-slot"],
                [data-testid="npv-ad-container"],
                [data-testid="upgrade-button"],
                [data-testid="hpto-parent-container"],
                [data-testid="billboard-minimized"],
                [data-testid="in-stream-ad"],
                button[title*="Upgrade to Premium" i],
                [aria-label*="Upgrade to Premium" i],
                [class*="BannerAd"],
                [class*="AdSlot"],
                [id*="ad-slot"],
                .leaderboard-ad,
                .sponsored-playlist {
                    display: none !important;
                    visibility: hidden !important;
                    height: 0 !important;
                    max-height: 0 !important;
                    overflow: hidden !important;
                    pointer-events: none !important;
                }
            ` : '';

            const responsiveLayoutCss = `
                /* Global fluid guards for every screen size */
                html, body, #main, .Root {
                    width: 100% !important;
                    max-width: 100vw !important;
                    min-width: 0 !important;
                    overflow-x: hidden !important;
                    overscroll-behavior-y: contain !important;
                    -webkit-text-size-adjust: 100% !important;
                }

                #main *, .Root * {
                    box-sizing: border-box !important;
                }

                /* Keep modals, dialogs & menus inside any viewport */
                [role="dialog"],
                .GenericModal,
                .GenericModal__overlay > div,
                [data-tippy-root] {
                    max-width: 94vw !important;
                    max-height: 86dvh !important;
                    overflow-y: auto !important;
                }

                /* Floating Library toggle defaults hidden on large tablets/desktops (>960px) */
                #tuneshell-lib-btn,
                #tuneshell-lib-backdrop {
                    display: none;
                }

                /* =================================================================
                   BREAKPOINT 1: Phones, Foldables & Compact Tablets (<= 960px)
                   Converts 3-column desktop grid into crisp single-column layout
                   ================================================================= */
                @media screen and (max-width: 960px) {
                    body {
                        --left-sidebar-width: 0px !important;
                        --right-sidebar-width: 0px !important;
                        --panel-gap: 0px !important;
                    }

                    .Root__top-container,
                    #main .Root__top-container {
                        display: flex !important;
                        flex-direction: column !important;
                        grid-template-columns: 1fr !important;
                        grid-template-rows: auto minmax(0, 1fr) auto !important;
                        gap: 0 !important;
                        padding: 0 !important;
                        margin: 0 !important;
                        width: 100vw !important;
                        max-width: 100vw !important;
                        min-width: 0 !important;
                        height: 100vh !important;
                        height: 100dvh !important;
                        overflow: hidden !important;
                    }

                    /* Explicit vertical order regardless of Spotify DOM order */
                    #global-nav-bar,
                    [data-testid="global-nav-bar"] {
                        order: 1 !important;
                        display: flex !important;
                        align-items: center !important;
                        width: 100% !important;
                        max-width: 100vw !important;
                        min-width: 0 !important;
                        padding: 6px 10px !important;
                        gap: 6px !important;
                        height: auto !important;
                        min-height: 50px !important;
                        margin: 0 !important;
                        flex: 0 0 auto !important;
                    }

                    .Root__main-view,
                    [data-testid="main-view-container"],
                    .main-view-container {
                        order: 2 !important;
                        flex: 1 1 auto !important;
                        width: 100% !important;
                        max-width: 100vw !important;
                        min-width: 0 !important;
                        min-height: 0 !important;
                        margin: 0 !important;
                        border-radius: 0 !important;
                        overflow-x: hidden !important;
                    }

                    .Root__now-playing-bar,
                    [data-testid="now-playing-bar"] {
                        order: 3 !important;
                        flex: 0 0 auto !important;
                        width: 100vw !important;
                        max-width: 100vw !important;
                        min-width: 0 !important;
                        margin: 0 !important;
                        padding: 0 !important;
                        border-top: 1px solid #262634 !important;
                        background: #0F0F14 !important;
                    }

                    /* Hide desktop-only clutter & right sidebar */
                    [data-testid="top-bar-back-button"],
                    [data-testid="top-bar-forward-button"],
                    [data-testid="global-nav-bar"] a[href*="/download"],
                    [data-testid="whats-new-feed-button"],
                    [data-testid="friend-activity-button"],
                    .Root__top-container .LayoutResizer__resize-bar,
                    .Root__right-sidebar,
                    [data-testid="right-sidebar"],
                    aside[aria-label*="Now playing" i] {
                        display: none !important;
                    }

                    /* Flexible top bar & search input */
                    [data-testid="global-nav-bar"] > div,
                    [data-testid="global-nav-bar"] form {
                        min-width: 0 !important;
                        max-width: 100% !important;
                    }
                    [data-testid="global-nav-bar"] form {
                        flex: 1 1 auto !important;
                    }
                    [data-testid="search-input"] {
                        width: 100% !important;
                        min-width: 0 !important;
                    }

                    /* Slide-over drawer for Left Sidebar (Your Library / Playlists) */
                    #Desktop_LeftSidebar_Id,
                    .Root__nav-bar {
                        position: fixed !important;
                        top: 0 !important;
                        left: 0 !important;
                        bottom: 0 !important;
                        width: min(86vw, 340px) !important;
                        max-width: 340px !important;
                        min-width: 0 !important;
                        height: 100vh !important;
                        height: 100dvh !important;
                        z-index: 9998 !important;
                        background: #0B0B0F !important;
                        border-right: 1px solid #262634 !important;
                        transform: translateX(-110%) !important;
                        transition: transform 0.22s ease !important;
                        box-shadow: 8px 0 28px rgba(0, 0, 0, 0.65) !important;
                        overflow-y: auto !important;
                    }

                    body.tuneshell-lib-open #Desktop_LeftSidebar_Id,
                    body.tuneshell-lib-open .Root__nav-bar {
                        transform: translateX(0) !important;
                    }

                    body.tuneshell-lib-open #tuneshell-lib-backdrop {
                        display: block !important;
                        position: fixed !important;
                        inset: 0 !important;
                        background: rgba(0, 0, 0, 0.58) !important;
                        z-index: 9997 !important;
                    }

                    /* Keep scrolled content clear of floating Library pill */
                    .main-view-container__scroll-node-child,
                    [data-testid="main-view-container__scroll-node-child"] {
                        padding-bottom: 84px !important;
                    }

                    /* Fluid bottom player bar */
                    footer[data-testid="now-playing-bar"] {
                        display: flex !important;
                        flex-direction: row !important;
                        align-items: center !important;
                        justify-content: space-between !important;
                        gap: 8px !important;
                        height: 68px !important;
                        min-height: 68px !important;
                        padding: 6px 10px !important;
                        width: 100% !important;
                        min-width: 0 !important;
                    }

                    footer[data-testid="now-playing-bar"] > div:first-child {
                        flex: 1 1 auto !important;
                        min-width: 0 !important;
                        width: auto !important;
                        overflow: hidden !important;
                    }

                    footer[data-testid="now-playing-bar"] > div:nth-child(2) {
                        flex: 0 0 auto !important;
                        width: auto !important;
                        min-width: 0 !important;
                        max-width: 48% !important;
                    }

                    /* Hide desktop-only secondary controls that cause overflow */
                    footer[data-testid="now-playing-bar"] > div:last-child,
                    [data-testid="control-button-shuffle"],
                    [data-testid="control-button-repeat"],
                    [data-testid="playback-position"],
                    [data-testid="playback-duration"],
                    [data-testid="playback-progressbar"],
                    [data-testid="volume-bar"],
                    [data-testid="control-button-npv"],
                    [data-testid="lyrics-button"],
                    [data-testid="control-button-queue"],
                    [data-testid="fullscreen-mode-button"],
                    [data-testid="pip-toggle-button"] {
                        display: none !important;
                    }

                    /* Fluid inner cards & content spacing */
                    .contentSpacing {
                        padding-left: clamp(10px, 3vw, 20px) !important;
                        padding-right: clamp(10px, 3vw, 20px) !important;
                    }

                    /* Responsive card shelves */
                    [data-testid="grid-container"],
                    .shelfGrid {
                        grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)) !important;
                        gap: 12px !important;
                    }

                    /* Compact floating Library drawer button */
                    #tuneshell-lib-btn {
                        display: flex !important;
                        align-items: center !important;
                        justify-content: center !important;
                        gap: 5px !important;
                        position: fixed !important;
                        right: 12px !important;
                        bottom: 78px !important;
                        z-index: 9996 !important;
                        min-height: 38px !important;
                        padding: 0 14px !important;
                        border-radius: 19px !important;
                        border: 1px solid rgba(29, 185, 84, 0.55) !important;
                        background: rgba(11, 41, 23, 0.94) !important;
                        color: #2EE06D !important;
                        font-size: 12px !important;
                        font-weight: 600 !important;
                        font-family: sans-serif !important;
                        box-shadow: 0 4px 16px rgba(0, 0, 0, 0.5) !important;
                    }

                    body.tuneshell-lib-open #tuneshell-lib-btn {
                        background: #1DB954 !important;
                        color: #07070A !important;
                    }
                }

                /* =================================================================
                   BREAKPOINT 2: Standard Phones (<= 680px)
                   Adapts playlist/album headers, tracklists & card grids
                   ================================================================= */
                @media screen and (max-width: 680px) {
                    /* Stack album/playlist hero art and title fluidly */
                    [data-testid="entity-header"],
                    .contentSpacing > div:has(h1) {
                        flex-direction: column !important;
                        align-items: flex-start !important;
                        gap: 12px !important;
                        height: auto !important;
                        min-height: 0 !important;
                        padding-top: 12px !important;
                        padding-bottom: 12px !important;
                    }

                    [data-testid="entity-image"],
                    [data-testid="entity-header"] img {
                        width: clamp(112px, 36vw, 172px) !important;
                        height: clamp(112px, 36vw, 172px) !important;
                        min-width: 0 !important;
                        align-self: center !important;
                    }

                    h1, [data-testid="entityTitle"] h1 {
                        font-size: clamp(22px, 6.5vw, 34px) !important;
                        line-height: 1.15 !important;
                        word-break: break-word !important;
                    }

                    /* Clean 3-column mobile tracklist: # | Title+Artist | Duration/Action */
                    [data-testid="tracklist-row"],
                    [data-testid="top-sentinel"] + div[role="row"],
                    div[role="row"][aria-rowindex] {
                        grid-template-columns: 28px minmax(0, 1fr) auto !important;
                        gap: 8px !important;
                        padding: 6px 8px !important;
                    }

                    /* Hide album & date-added columns on phones */
                    [data-testid="tracklist-row"] > div[aria-colindex="3"],
                    [data-testid="tracklist-row"] > div[aria-colindex="4"],
                    [data-testid="tracklist-header"] > div[aria-colindex="3"],
                    [data-testid="tracklist-header"] > div[aria-colindex="4"],
                    [data-testid="tracklist-header"] {
                        display: none !important;
                    }

                    /* 2-column fluid shelves for home/search cards */
                    [data-testid="grid-container"],
                    .shelfGrid {
                        grid-template-columns: repeat(auto-fill, minmax(136px, 1fr)) !important;
                        gap: 10px !important;
                    }

                    footer[data-testid="now-playing-bar"] {
                        height: 64px !important;
                        min-height: 64px !important;
                        padding: 4px 8px !important;
                    }

                    footer[data-testid="now-playing-bar"] [data-testid="cover-art-image"] {
                        width: 44px !important;
                        height: 44px !important;
                    }

                    #tuneshell-lib-btn {
                        bottom: 74px !important;
                    }
                }

                /* =================================================================
                   BREAKPOINT 3: Extra-Small / Compact Phones (<= 380px)
                   Ensures zero horizontal clipping on 320px-380px screens
                   ================================================================= */
                @media screen and (max-width: 380px) {
                    #global-nav-bar,
                    [data-testid="global-nav-bar"] {
                        padding: 4px 6px !important;
                        gap: 4px !important;
                        min-height: 44px !important;
                    }

                    [data-testid="grid-container"],
                    .shelfGrid {
                        grid-template-columns: repeat(2, minmax(0, 1fr)) !important;
                        gap: 8px !important;
                    }

                    footer[data-testid="now-playing-bar"] {
                        height: 60px !important;
                        min-height: 60px !important;
                        gap: 4px !important;
                    }

                    footer[data-testid="now-playing-bar"] [data-testid="cover-art-image"] {
                        width: 38px !important;
                        height: 38px !important;
                    }

                    /* On ultra-narrow phones keep Play/Pause + Next cleanly visible */
                    [data-testid="control-button-skip-back"] {
                        display: none !important;
                    }

                    #tuneshell-lib-btn {
                        right: 8px !important;
                        bottom: 68px !important;
                        min-height: 34px !important;
                        padding: 0 11px !important;
                        font-size: 11px !important;
                    }
                }

                /* =================================================================
                   BREAKPOINT 4: Short Landscape Screens (max-height: 500px)
                   Maximizes vertical browsing area in landscape mode
                   ================================================================= */
                @media screen and (max-height: 500px) {
                    #global-nav-bar,
                    [data-testid="global-nav-bar"] {
                        min-height: 42px !important;
                        padding: 3px 8px !important;
                    }

                    footer[data-testid="now-playing-bar"] {
                        height: 52px !important;
                        min-height: 52px !important;
                        padding: 2px 10px !important;
                    }

                    #tuneshell-lib-btn {
                        bottom: 60px !important;
                        min-height: 32px !important;
                    }
                }
            `;

            if (!existingStyle) {
                existingStyle = document.createElement('style');
                existingStyle.id = STYLE_ID;
                (document.head || document.documentElement).appendChild(existingStyle);
            }
            existingStyle.textContent = adCss + responsiveLayoutCss;

            // Install Library drawer toggle pill & resize/orientation listeners once
            try {
                function closeLibDrawer() {
                    if (document.body) {
                        document.body.classList.remove('tuneshell-lib-open');
                    }
                    const b = document.getElementById('tuneshell-lib-btn');
                    if (b) b.textContent = 'Library';
                }

                if (!document.getElementById('tuneshell-lib-backdrop') && document.body) {
                    const backdrop = document.createElement('div');
                    backdrop.id = 'tuneshell-lib-backdrop';
                    backdrop.addEventListener('click', closeLibDrawer);
                    document.body.appendChild(backdrop);
                }
                if (!document.getElementById('tuneshell-lib-btn') && document.body) {
                    const btn = document.createElement('button');
                    btn.id = 'tuneshell-lib-btn';
                    btn.type = 'button';
                    btn.textContent = 'Library';
                    btn.setAttribute('aria-label', 'Toggle Spotify Library');
                    btn.addEventListener('click', function(e) {
                        e.stopPropagation();
                        const opened = document.body.classList.toggle('tuneshell-lib-open');
                        btn.textContent = opened ? 'Close' : 'Library';
                    });
                    document.body.appendChild(btn);
                }
                if (!window.__tuneShellLibAutoCloseInstalled) {
                    window.__tuneShellLibAutoCloseInstalled = true;
                    document.addEventListener('click', function(e) {
                        if (!document.body || !document.body.classList.contains('tuneshell-lib-open')) return;
                        const target = e.target;
                        if (target && target.closest && target.closest('#Desktop_LeftSidebar_Id a, .Root__nav-bar a')) {
                            closeLibDrawer();
                        }
                    }, true);
                }
                if (!window.__tuneShellResizeInstalled) {
                    window.__tuneShellResizeInstalled = true;
                    const onViewportChange = function() {
                        enforceViewport();
                        if (window.innerWidth > 960) {
                            closeLibDrawer();
                        }
                    };
                    window.addEventListener('resize', onViewportChange);
                    window.addEventListener('orientationchange', function() {
                        setTimeout(onViewportChange, 120);
                    });
                }
            } catch (_) {}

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

            // --- 2b. Capture Spotify's native MediaSession action handlers ---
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

            // --- 3. Capture audio/video elements created dynamically by Spotify Web Player ---
            if (!window.__tuneShellMediaCaptureInstalled) {
                window.__tuneShellMediaCaptureInstalled = true;
                window.__tuneShellMediaElements = window.__tuneShellMediaElements || [];
                try {
                    const origPlay = HTMLMediaElement.prototype.play;
                    HTMLMediaElement.prototype.play = function() {
                        try {
                            if (window.__tuneShellMediaElements.indexOf(this) === -1) {
                                window.__tuneShellMediaElements.push(this);
                                if (window.__tuneShellMediaElements.length > 8) {
                                    window.__tuneShellMediaElements.shift();
                                }
                            }
                            window.__tuneShellActiveMedia = this;
                        } catch (_) {}
                        return origPlay.apply(this, arguments);
                    };
                } catch (_) {}
            }

            // --- 4. Intercept Spotify ad/telemetry fetch & JSON responses ---
            if (!window.__tuneShellSpotifyAdInterceptorInstalled) {
                window.__tuneShellSpotifyAdInterceptorInstalled = true;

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

                function isBlockedSpotifyUrl(url) {
                    const lower = (url || '').toLowerCase();
                    if (
                        lower.indexOf('widevine') !== -1 ||
                        lower.indexOf('license') !== -1 ||
                        lower.indexOf('playback') !== -1 ||
                        lower.indexOf('connect-state') !== -1 ||
                        lower.indexOf('melody') !== -1 ||
                        lower.indexOf('gabo-receiver') !== -1
                    ) {
                        return false;
                    }
                    return (
                        lower.indexOf('/ads/') !== -1 ||
                        lower.indexOf('/ad-logic/') !== -1 ||
                        lower.indexOf('/api/v1/ads/') !== -1 ||
                        lower.indexOf('/ad_break') !== -1 ||
                        lower.indexOf('/sponsored') !== -1 ||
                        lower.indexOf('/ad-metadata') !== -1 ||
                        lower.indexOf('adeventtracker.spotify.com') !== -1 ||
                        lower.indexOf('doubleclick.net') !== -1
                    );
                }

                const AD_KEYS = ['ad_slots', 'adSlots', 'adBreak'];
                function stripSpotifyAds(obj, depth) {
                    if (!obj || typeof obj !== 'object' || depth > 3) return false;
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
                            }
                        }
                    }
                    return stripped;
                }

                try {
                    const origJson = Response.prototype.json;
                    Response.prototype.json = function() {
                        const resp = this;
                        const url = (resp && resp.url) ? resp.url.toLowerCase() : '';
                        const shouldInspect =
                            url.indexOf('/ads/') !== -1 ||
                            url.indexOf('/ad-logic/') !== -1 ||
                            url.indexOf('/ad_break') !== -1 ||
                            url.indexOf('/ad-metadata') !== -1;
                        return origJson.call(resp).then(function(data) {
                            if (shouldInspect && window.__tuneShellConfig && window.__tuneShellConfig.adBlock && data && typeof data === 'object') {
                                if (stripSpotifyAds(data, 0)) reportAdBlocked();
                            }
                            return data;
                        });
                    };
                } catch (_) {}

                try {
                    const origFetch = window.fetch;
                    window.fetch = function(input, init) {
                        const url = typeof input === 'string' ? input : (input && input.url ? input.url : '');
                        if (window.__tuneShellConfig && window.__tuneShellConfig.adBlock && isBlockedSpotifyUrl(url)) {
                            reportAdBlocked();
                            return Promise.resolve(new Response('{}', {
                                status: 200,
                                headers: { 'Content-Type': 'application/json' }
                            }));
                        }
                        return origFetch.apply(this, arguments);
                    };
                } catch (_) {}
            }

            // --- 5. Install continuous observer loop once ---
            if (window.__tuneShellSpotifyLoopInstalled) {
                if (window.__tuneShellPushState) window.__tuneShellPushState();
                return;
            }
            window.__tuneShellSpotifyLoopInstalled = true;

            let wasMutedForAd = false;
            let mutedViaButtonForAd = false;
            let savedPlaybackRate = 1.0;
            let lastAdReportTime = 0;

            function getMediaElement() {
                if (window.__tuneShellActiveMedia && !window.__tuneShellActiveMedia.ended) {
                    return window.__tuneShellActiveMedia;
                }
                const list = window.__tuneShellMediaElements || [];
                for (let i = list.length - 1; i >= 0; i--) {
                    if (list[i] && !list[i].paused && !list[i].ended) return list[i];
                }
                if (list.length > 0) return list[list.length - 1];
                return document.querySelector('audio') || document.querySelector('video');
            }

            function getMuteButton() {
                return document.querySelector('[data-testid="volume-bar-toggle-mute-button"]');
            }

            function isMuteButtonCurrentlyMuted(btn) {
                if (!btn) return false;
                const label = (btn.getAttribute('aria-label') || '').toLowerCase();
                return label.includes('unmute');
            }

            function parseTimeToMs(str) {
                if (!str) return 0;
                const parts = str.trim().split(':').map(function(p) { return parseInt(p, 10); });
                if (parts.some(isNaN)) return 0;
                if (parts.length === 2) return (parts[0] * 60 + parts[1]) * 1000;
                if (parts.length === 3) return (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000;
                return 0;
            }

            function detectSpotifyAd() {
                const adSubtitle = document.querySelector('[data-testid="context-item-info-ad-subtitle"]');
                if (adSubtitle && adSubtitle.offsetParent !== null) return true;

                const msMeta = (navigator.mediaSession && navigator.mediaSession.metadata) || null;
                const msTitle = ((msMeta && msMeta.title) ? msMeta.title : '').trim().toLowerCase();
                if (msTitle === 'advertisement' || msTitle === 'spotify advertisement') {
                    return true;
                }

                const nowPlayingTitle = document.querySelector('[data-testid="context-item-info-title"], [data-testid="context-item-link"]');
                const domTitle = (nowPlayingTitle ? (nowPlayingTitle.textContent || '') : '').trim().toLowerCase();
                if (domTitle === 'advertisement' || domTitle === 'spotify advertisement') return true;

                const adLabel = document.querySelector('[data-testid="now-playing-bar"] [data-testid="ad-slot"], [data-testid="now-playing-widget"] [aria-label*="Advertisement" i]');
                if (adLabel && adLabel.offsetParent !== null) return true;

                return false;
            }

            function dismissPrompts() {
                try {
                    const dismissSelectors = [
                        '[data-testid="dismiss-button"]',
                        'button[aria-label="Close" i]',
                        'button[aria-label="Not now" i]'
                    ];
                    for (let i = 0; i < dismissSelectors.length; i++) {
                        const btn = document.querySelector(dismissSelectors[i]);
                        if (btn && btn.offsetParent !== null) {
                            const txt = (btn.innerText || btn.getAttribute('aria-label') || '').toLowerCase();
                            if (txt.includes('not now') || txt.includes('no thanks') || txt.includes('dismiss')) {
                                btn.click();
                            }
                        }
                    }
                } catch (_) {}
            }

            function handleAds(media) {
                const cfg = window.__tuneShellConfig || {};
                if (!cfg.adBlock || !cfg.autoSkip) return false;

                const adShowing = detectSpotifyAd();
                if (adShowing) {
                    if (!wasMutedForAd) {
                        if (media) {
                            savedPlaybackRate = (Number.isFinite(media.playbackRate) && media.playbackRate <= 3) ? media.playbackRate : 1.0;
                            if (!media.muted) {
                                media.muted = true;
                                wasMutedForAd = true;
                            }
                        }
                        const muteBtn = getMuteButton();
                        if (muteBtn && !isMuteButtonCurrentlyMuted(muteBtn)) {
                            muteBtn.click();
                            mutedViaButtonForAd = true;
                            wasMutedForAd = true;
                        }
                    }
                    if (media) {
                        const isSeekable = Boolean(media.seekable && media.seekable.length > 0);
                        if (isSeekable && Number.isFinite(media.duration) && media.duration > 0 && media.duration < 45) {
                            try { media.currentTime = Math.max(0, media.duration - 0.15); } catch (_) {}
                        }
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
                    if (wasMutedForAd) {
                        if (media) {
                            media.muted = false;
                            if (media.playbackRate > 4) {
                                media.playbackRate = savedPlaybackRate || 1.0;
                            }
                            if (media.paused) {
                                media.play().catch(function(){});
                            }
                        }
                        if (mutedViaButtonForAd) {
                            const muteBtn = getMuteButton();
                            if (muteBtn && isMuteButtonCurrentlyMuted(muteBtn)) {
                                muteBtn.click();
                            }
                            mutedViaButtonForAd = false;
                        }
                        wasMutedForAd = false;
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
                        '[data-testid="context-item-info-title"], [data-testid="context-item-link"]'
                    );
                    if (domTitle) title = (domTitle.textContent || '').trim();
                }
                if (!artist) {
                    const domArtist = document.querySelector('[data-testid="context-item-info-subtitles"]');
                    if (domArtist) artist = (domArtist.textContent || '').replace(/\s+/g, ' ').trim();
                }
                if (!artwork) {
                    const img = document.querySelector('[data-testid="cover-art-image"]');
                    if (img && img.src && img.src.startsWith('http')) {
                        artwork = img.src;
                    }
                }

                const playPauseBtn = document.querySelector('[data-testid="control-button-playpause"]');
                let isPlaying = Boolean(media && !media.paused && !media.ended);
                if (!media && playPauseBtn) {
                    const label = (playPauseBtn.getAttribute('aria-label') || '').toLowerCase();
                    isPlaying = label.includes('pause');
                } else if (playPauseBtn) {
                    const label = (playPauseBtn.getAttribute('aria-label') || '').toLowerCase();
                    if (label.includes('pause')) isPlaying = true;
                }

                const muteBtn = getMuteButton();
                const isMuted = Boolean((media && media.muted) || isMuteButtonCurrentlyMuted(muteBtn));

                let positionMs = (media && Number.isFinite(media.currentTime)) ? Math.round(media.currentTime * 1000) : 0;
                let durationMs = (media && Number.isFinite(media.duration)) ? Math.round(media.duration * 1000) : 0;
                if (durationMs <= 0) {
                    const posEl = document.querySelector('[data-testid="playback-position"]');
                    const durEl = document.querySelector('[data-testid="playback-duration"]');
                    if (posEl) positionMs = parseTimeToMs(posEl.textContent);
                    if (durEl) durationMs = parseTimeToMs(durEl.textContent);
                }

                const hasMedia = Boolean(title) || durationMs > 0;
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

            // Fast MutationObserver for instant Spotify ad reaction
            try {
                const observer = new MutationObserver(function() {
                    const media = getMediaElement();
                    handleAds(media);
                });
                const root = document.body || document.documentElement;
                if (root) {
                    observer.observe(root, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'aria-label'] });
                }
            } catch (_) {}

            pushState();
        })();
    """.trimIndent()

    val TOGGLE_PLAY_PAUSE_JS: String = """
        (function() {
            const btn = document.querySelector('[data-testid="control-button-playpause"]');
            if (btn) {
                btn.click();
            } else {
                const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
                if (media) {
                    if (media.paused) media.play().catch(function(){});
                    else media.pause();
                }
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    val PLAY_JS: String = """
        (function() {
            let triggered = false;
            try {
                const h = window.__tuneShellMediaHandlers && window.__tuneShellMediaHandlers['play'];
                if (typeof h === 'function') { h({ action: 'play' }); triggered = true; }
            } catch (_) {}
            if (!triggered) {
                const btn = document.querySelector('[data-testid="control-button-playpause"]');
                if (btn && (btn.getAttribute('aria-label') || '').toLowerCase().includes('play')) {
                    btn.click();
                    triggered = true;
                }
            }
            if (!triggered) {
                const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
                if (media && media.paused) media.play().catch(function(){});
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    val PAUSE_JS: String = """
        (function() {
            let triggered = false;
            try {
                const h = window.__tuneShellMediaHandlers && window.__tuneShellMediaHandlers['pause'];
                if (typeof h === 'function') { h({ action: 'pause' }); triggered = true; }
            } catch (_) {}
            if (!triggered) {
                const btn = document.querySelector('[data-testid="control-button-playpause"]');
                if (btn && (btn.getAttribute('aria-label') || '').toLowerCase().includes('pause')) {
                    btn.click();
                    triggered = true;
                }
            }
            if (!triggered) {
                const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
                if (media && !media.paused) media.pause();
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    val NEXT_TRACK_JS: String = """
        (function() {
            let triggered = false;
            // 1. Captured native Spotify MediaSession handler
            try {
                const h = window.__tuneShellMediaHandlers && window.__tuneShellMediaHandlers['nexttrack'];
                if (typeof h === 'function') {
                    h({ action: 'nexttrack' });
                    triggered = true;
                }
            } catch (_) {}

            // 2. Spotify Web Player DOM button
            if (!triggered) {
                const selectors = [
                    '[data-testid="control-button-skip-forward"]',
                    'button[aria-label="Next" i]',
                    'button[aria-label*="Skip forward" i]'
                ];
                for (let i = 0; i < selectors.length; i++) {
                    const el = document.querySelector(selectors[i]);
                    if (el && !el.disabled && el.getAttribute('aria-disabled') !== 'true') {
                        el.click();
                        triggered = true;
                        break;
                    }
                }
            }

            // 3. Spotify keyboard shortcut fallback (Ctrl + ArrowRight)
            if (!triggered) {
                try {
                    (document.body || document.documentElement).dispatchEvent(
                        new KeyboardEvent('keydown', { key: 'ArrowRight', ctrlKey: true, bubbles: true, cancelable: true })
                    );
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
            // 1. Captured native Spotify MediaSession handler
            try {
                const h = window.__tuneShellMediaHandlers && window.__tuneShellMediaHandlers['previoustrack'];
                if (typeof h === 'function') {
                    h({ action: 'previoustrack' });
                    triggered = true;
                }
            } catch (_) {}

            // 2. Spotify Web Player DOM button
            if (!triggered) {
                const selectors = [
                    '[data-testid="control-button-skip-back"]',
                    'button[aria-label="Previous" i]',
                    'button[aria-label*="Skip back" i]'
                ];
                for (let i = 0; i < selectors.length; i++) {
                    const el = document.querySelector(selectors[i]);
                    if (el && !el.disabled && el.getAttribute('aria-disabled') !== 'true') {
                        el.click();
                        triggered = true;
                        break;
                    }
                }
            }

            // 3. Spotify keyboard shortcut fallback (Ctrl + ArrowLeft)
            if (!triggered) {
                try {
                    (document.body || document.documentElement).dispatchEvent(
                        new KeyboardEvent('keydown', { key: 'ArrowLeft', ctrlKey: true, bubbles: true, cancelable: true })
                    );
                    triggered = true;
                } catch (_) {}
            }

            if (!triggered) {
                const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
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
            const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
            if (media && Number.isFinite(media.duration) && media.duration > 0) {
                media.currentTime = Math.max(0, Math.min(media.duration, $seconds));
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    fun seekBySeconds(deltaSeconds: Double): String = """
        (function() {
            const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
            if (media && Number.isFinite(media.duration)) {
                media.currentTime = Math.max(0, Math.min(media.duration, media.currentTime + ($deltaSeconds)));
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    fun setMuted(muted: Boolean): String = """
        (function() {
            const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
            if (media) media.muted = $muted;
            const muteBtn = document.querySelector('[data-testid="volume-bar-toggle-mute-button"]');
            if (muteBtn) {
                const isCurrentlyMuted = (muteBtn.getAttribute('aria-label') || '').toLowerCase().includes('unmute');
                if (isCurrentlyMuted !== $muted) muteBtn.click();
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()

    fun setPlaybackRate(rate: Float): String = """
        (function() {
            const media = window.__tuneShellActiveMedia || document.querySelector('audio') || document.querySelector('video');
            if (media) media.playbackRate = $rate;
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 120);
        })();
    """.trimIndent()
}
