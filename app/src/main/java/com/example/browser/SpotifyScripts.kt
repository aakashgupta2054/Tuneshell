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
                /* Global fluid guards for every screen size (no side scrollbars/sliders) */
                html, body, #main, .Root {
                    width: 100% !important;
                    max-width: 100vw !important;
                    min-width: 0 !important;
                    overflow-x: hidden !important;
                    overscroll-behavior-x: none !important;
                    overscroll-behavior-y: contain !important;
                    -webkit-text-size-adjust: 100% !important;
                    scrollbar-width: none !important;
                }

                #main *, .Root * {
                    box-sizing: border-box !important;
                    scrollbar-width: none !important;
                }

                ::-webkit-scrollbar,
                *::-webkit-scrollbar {
                    display: none !important;
                    width: 0 !important;
                    height: 0 !important;
                }

                .os-scrollbar,
                .os-scrollbar-horizontal,
                .os-scrollbar-vertical,
                [data-overlayscrollbars-scrollbar],
                [class*="LayoutResizer"],
                [class*="resize-bar"] {
                    display: none !important;
                    visibility: hidden !important;
                    width: 0 !important;
                    height: 0 !important;
                    pointer-events: none !important;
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
                   Driven by JS body.tuneshell-compact so it ALWAYS triggers
                   ================================================================= */
                html body.tuneshell-compact {
                    --left-sidebar-width: 0px !important;
                    --right-sidebar-width: 0px !important;
                    --panel-gap: 0px !important;
                }

                html body.tuneshell-compact .Root__top-container,
                html body.tuneshell-compact #main .Root__top-container,
                html body.tuneshell-compact #main > div:first-child {
                    display: flex !important;
                    flex-direction: column !important;
                    grid-template-columns: 1fr !important;
                    grid-template-rows: auto minmax(0, 1fr) auto !important;
                    gap: 0 !important;
                    padding: 0 !important;
                    margin: 0 !important;
                    width: 100% !important;
                    max-width: 100vw !important;
                    min-width: 0 !important;
                    height: 100vh !important;
                    height: 100dvh !important;
                    overflow: hidden !important;
                }

                /* Explicit vertical order regardless of Spotify DOM order */
                html body.tuneshell-compact #global-nav-bar,
                html body.tuneshell-compact [data-testid="global-nav-bar"],
                html body.tuneshell-compact [data-tuneshell-area="global-nav"] {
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
                    overflow-x: hidden !important;
                }

                html body.tuneshell-compact .Root__main-view,
                html body.tuneshell-compact [data-testid="main-view-container"],
                html body.tuneshell-compact .main-view-container,
                html body.tuneshell-compact [data-tuneshell-area="main-view"] {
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

                html body.tuneshell-compact .os-viewport,
                html body.tuneshell-compact [data-overlayscrollbars-viewport],
                html body.tuneshell-compact .main-view-container__scroll-node {
                    overflow-x: hidden !important;
                    max-width: 100% !important;
                }

                html body.tuneshell-compact .Root__now-playing-bar,
                html body.tuneshell-compact [data-testid="now-playing-bar"],
                html body.tuneshell-compact [data-tuneshell-area="now-playing-bar"] {
                    order: 3 !important;
                    flex: 0 0 auto !important;
                    width: 100% !important;
                    max-width: 100vw !important;
                    min-width: 0 !important;
                    margin: 0 !important;
                    padding: 0 !important;
                    border-top: 1px solid #262634 !important;
                    background: #0F0F14 !important;
                    overflow-x: hidden !important;
                }

                /* Hide desktop-only clutter, resizer bars & right sidebar completely */
                html body.tuneshell-compact [data-testid="top-bar-back-button"],
                html body.tuneshell-compact [data-testid="top-bar-forward-button"],
                html body.tuneshell-compact [data-testid="global-nav-bar"] a[href*="/download"],
                html body.tuneshell-compact [data-testid="whats-new-feed-button"],
                html body.tuneshell-compact [data-testid="friend-activity-button"],
                html body.tuneshell-compact .Root__top-container .LayoutResizer__resize-bar,
                html body.tuneshell-compact .Root__right-sidebar,
                html body.tuneshell-compact #Desktop_PanelContainer_Id,
                html body.tuneshell-compact [data-testid="right-sidebar"],
                html body.tuneshell-compact [data-tuneshell-area="right-sidebar"],
                html body.tuneshell-compact aside[aria-label*="Now playing" i] {
                    display: none !important;
                    visibility: hidden !important;
                    width: 0 !important;
                    max-width: 0 !important;
                    pointer-events: none !important;
                }

                /* Flexible top bar & search input */
                html body.tuneshell-compact [data-testid="global-nav-bar"] > div,
                html body.tuneshell-compact [data-testid="global-nav-bar"] form {
                    min-width: 0 !important;
                    max-width: 100% !important;
                }
                html body.tuneshell-compact [data-testid="global-nav-bar"] form {
                    flex: 1 1 auto !important;
                }
                html body.tuneshell-compact [data-testid="search-input"] {
                    width: 100% !important;
                    min-width: 0 !important;
                }

                /* Completely hide Left Sidebar when closed (ZERO shadow leak or side slider!) */
                html body.tuneshell-compact:not(.tuneshell-lib-open) #Desktop_LeftSidebar_Id,
                html body.tuneshell-compact:not(.tuneshell-lib-open) [data-testid="left-sidebar"],
                html body.tuneshell-compact:not(.tuneshell-lib-open) .Root__nav-bar,
                html body.tuneshell-compact:not(.tuneshell-lib-open) [data-tuneshell-area="left-sidebar"],
                html body.tuneshell-compact:not(.tuneshell-lib-open) nav[aria-label="Main"] {
                    display: none !important;
                    visibility: hidden !important;
                    width: 0 !important;
                    max-width: 0 !important;
                    min-width: 0 !important;
                    padding: 0 !important;
                    margin: 0 !important;
                    border: 0 !important;
                    box-shadow: none !important;
                    pointer-events: none !important;
                }

                /* Show Library only when user explicitly taps the Library button */
                html body.tuneshell-compact.tuneshell-lib-open #Desktop_LeftSidebar_Id,
                html body.tuneshell-compact.tuneshell-lib-open [data-testid="left-sidebar"],
                html body.tuneshell-compact.tuneshell-lib-open .Root__nav-bar,
                html body.tuneshell-compact.tuneshell-lib-open [data-tuneshell-area="left-sidebar"] {
                    display: flex !important;
                    visibility: visible !important;
                    flex-direction: column !important;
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
                    box-shadow: 8px 0 28px rgba(0, 0, 0, 0.72) !important;
                    overflow-y: auto !important;
                    overflow-x: hidden !important;
                    pointer-events: auto !important;
                }

                html body.tuneshell-compact.tuneshell-lib-open #tuneshell-lib-backdrop {
                    display: block !important;
                    position: fixed !important;
                    inset: 0 !important;
                    background: rgba(0, 0, 0, 0.6) !important;
                    z-index: 9997 !important;
                }

                html body.tuneshell-compact .main-view-container__scroll-node-child,
                html body.tuneshell-compact [data-testid="main-view-container__scroll-node-child"] {
                    padding-bottom: 84px !important;
                }

                html body.tuneshell-compact footer[data-testid="now-playing-bar"] {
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

                html body.tuneshell-compact footer[data-testid="now-playing-bar"] > div:first-child {
                    flex: 1 1 auto !important;
                    min-width: 0 !important;
                    width: auto !important;
                    overflow: hidden !important;
                }

                html body.tuneshell-compact footer[data-testid="now-playing-bar"] > div:nth-child(2) {
                    flex: 0 0 auto !important;
                    width: auto !important;
                    min-width: 0 !important;
                    max-width: 48% !important;
                }

                html body.tuneshell-compact footer[data-testid="now-playing-bar"] > div:last-child,
                html body.tuneshell-compact [data-testid="control-button-shuffle"],
                html body.tuneshell-compact [data-testid="control-button-repeat"],
                html body.tuneshell-compact [data-testid="playback-position"],
                html body.tuneshell-compact [data-testid="playback-duration"],
                html body.tuneshell-compact [data-testid="playback-progressbar"],
                html body.tuneshell-compact [data-testid="volume-bar"],
                html body.tuneshell-compact [data-testid="control-button-npv"],
                html body.tuneshell-compact [data-testid="lyrics-button"],
                html body.tuneshell-compact [data-testid="control-button-queue"],
                html body.tuneshell-compact [data-testid="fullscreen-mode-button"],
                html body.tuneshell-compact [data-testid="pip-toggle-button"] {
                    display: none !important;
                }

                html body.tuneshell-compact .contentSpacing {
                    padding-left: clamp(10px, 3vw, 20px) !important;
                    padding-right: clamp(10px, 3vw, 20px) !important;
                }

                html body.tuneshell-compact [data-testid="grid-container"],
                html body.tuneshell-compact .shelfGrid {
                    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)) !important;
                    gap: 12px !important;
                }

                html body.tuneshell-compact #tuneshell-lib-btn {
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

                html body.tuneshell-compact.tuneshell-lib-open #tuneshell-lib-btn {
                    background: #1DB954 !important;
                    color: #07070A !important;
                }

                /* BREAKPOINT 2: Standard Phones (<= 680px) */
                html body.tuneshell-phone [data-testid="entity-header"],
                html body.tuneshell-phone .contentSpacing > div:has(h1) {
                    flex-direction: column !important;
                    align-items: flex-start !important;
                    gap: 12px !important;
                    height: auto !important;
                    min-height: 0 !important;
                    padding-top: 12px !important;
                    padding-bottom: 12px !important;
                }

                html body.tuneshell-phone [data-testid="entity-image"],
                html body.tuneshell-phone [data-testid="entity-header"] img {
                    width: clamp(112px, 36vw, 172px) !important;
                    height: clamp(112px, 36vw, 172px) !important;
                    min-width: 0 !important;
                    align-self: center !important;
                }

                html body.tuneshell-phone h1,
                html body.tuneshell-phone [data-testid="entityTitle"] h1 {
                    font-size: clamp(22px, 6.5vw, 34px) !important;
                    line-height: 1.15 !important;
                    word-break: break-word !important;
                }

                html body.tuneshell-phone [data-testid="tracklist-row"],
                html body.tuneshell-phone [data-testid="top-sentinel"] + div[role="row"],
                html body.tuneshell-phone div[role="row"][aria-rowindex] {
                    grid-template-columns: 28px minmax(0, 1fr) auto !important;
                    gap: 8px !important;
                    padding: 6px 8px !important;
                }

                html body.tuneshell-phone [data-testid="tracklist-row"] > div[aria-colindex="3"],
                html body.tuneshell-phone [data-testid="tracklist-row"] > div[aria-colindex="4"],
                html body.tuneshell-phone [data-testid="tracklist-header"] > div[aria-colindex="3"],
                html body.tuneshell-phone [data-testid="tracklist-header"] > div[aria-colindex="4"],
                html body.tuneshell-phone [data-testid="tracklist-header"] {
                    display: none !important;
                }

                html body.tuneshell-phone [data-testid="grid-container"],
                html body.tuneshell-phone .shelfGrid {
                    grid-template-columns: repeat(auto-fill, minmax(136px, 1fr)) !important;
                    gap: 10px !important;
                }

                html body.tuneshell-phone footer[data-testid="now-playing-bar"] {
                    height: 64px !important;
                    min-height: 64px !important;
                    padding: 4px 8px !important;
                }

                html body.tuneshell-phone footer[data-testid="now-playing-bar"] [data-testid="cover-art-image"] {
                    width: 44px !important;
                    height: 44px !important;
                }

                html body.tuneshell-phone #tuneshell-lib-btn {
                    bottom: 74px !important;
                }

                /* BREAKPOINT 3: Extra-Small Phones (<= 380px) */
                html body.tuneshell-xs #global-nav-bar,
                html body.tuneshell-xs [data-testid="global-nav-bar"] {
                    padding: 4px 6px !important;
                    gap: 4px !important;
                    min-height: 44px !important;
                }

                html body.tuneshell-xs [data-testid="grid-container"],
                html body.tuneshell-xs .shelfGrid {
                    grid-template-columns: repeat(2, minmax(0, 1fr)) !important;
                    gap: 8px !important;
                }

                html body.tuneshell-xs footer[data-testid="now-playing-bar"] {
                    height: 60px !important;
                    min-height: 60px !important;
                    gap: 4px !important;
                }

                html body.tuneshell-xs footer[data-testid="now-playing-bar"] [data-testid="cover-art-image"] {
                    width: 38px !important;
                    height: 38px !important;
                }

                html body.tuneshell-xs [data-testid="control-button-skip-back"] {
                    display: none !important;
                }

                html body.tuneshell-xs #tuneshell-lib-btn {
                    right: 8px !important;
                    bottom: 68px !important;
                    min-height: 34px !important;
                    padding: 0 11px !important;
                    font-size: 11px !important;
                }

                /* BREAKPOINT 4: Short Landscape Screens (max-height <= 500px) */
                html body.tuneshell-short #global-nav-bar,
                html body.tuneshell-short [data-testid="global-nav-bar"] {
                    min-height: 42px !important;
                    padding: 3px 8px !important;
                }

                html body.tuneshell-short footer[data-testid="now-playing-bar"] {
                    height: 52px !important;
                    min-height: 52px !important;
                    padding: 2px 10px !important;
                }

                html body.tuneshell-short #tuneshell-lib-btn {
                    bottom: 60px !important;
                    min-height: 32px !important;
                }
            `;

            if (!existingStyle) {
                existingStyle = document.createElement('style');
                existingStyle.id = STYLE_ID;
            }
            existingStyle.textContent = adCss + responsiveLayoutCss;
            // Always move style to the END of <head> so it overrides Spotify's dynamic styles
            (document.head || document.documentElement).appendChild(existingStyle);

            // JS-driven responsive viewport classes & oversized inline min-width cleanup
            function applyResponsiveClasses() {
                try {
                    const body = document.body;
                    if (!body) return;
                    const w = Math.min(window.innerWidth || 9999, document.documentElement.clientWidth || 9999);
                    const h = window.innerHeight || document.documentElement.clientHeight || 9999;
                    body.classList.toggle('tuneshell-compact', w <= 960);
                    body.classList.toggle('tuneshell-phone', w <= 680);
                    body.classList.toggle('tuneshell-xs', w <= 380);
                    body.classList.toggle('tuneshell-short', h <= 500);
                    if (w > 960) body.classList.remove('tuneshell-lib-open');

                    // Keep stylesheet last in <head>
                    const s = document.getElementById(STYLE_ID);
                    const head = document.head || document.documentElement;
                    if (s && head && head.lastElementChild !== s) {
                        head.appendChild(s);
                    }

                    // Dynamically tag Spotify layout areas by CSS gridArea (survives class-name obfuscation)
                    if (w <= 960) {
                        const mainRoot = document.getElementById('main') || document.body;
                        const candidates = mainRoot.querySelectorAll('div, nav, aside, header, footer, section');
                        for (let i = 0; i < candidates.length && i < 200; i++) {
                            const el = candidates[i];
                            if (el.getAttribute('data-tuneshell-area')) continue;
                            const ga = (window.getComputedStyle(el).gridArea || '').split('/')[0].trim();
                            if (
                                ga === 'left-sidebar' ||
                                ga === 'right-sidebar' ||
                                ga === 'global-nav' ||
                                ga === 'main-view' ||
                                ga === 'now-playing-bar'
                            ) {
                                el.setAttribute('data-tuneshell-area', ga);
                            }
                        }
                    }

                    // Neutralize any Spotify inline min-width wider than viewport
                    const roots = [document.documentElement, body, document.getElementById('main')];
                    roots.forEach(function(el) {
                        if (!el) return;
                        if (el.style.minWidth && el.style.minWidth !== '0px') el.style.minWidth = '0px';
                        el.style.overflowX = 'hidden';
                    });
                    if (w <= 960) {
                        const top = document.querySelector('.Root__top-container');
                        if (top) {
                            top.style.minWidth = '0px';
                            top.style.gridTemplateColumns = 'minmax(0, 1fr)';
                        }
                    }
                } catch (_) {}
            }
            applyResponsiveClasses();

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
                        applyResponsiveClasses();
                        if (window.innerWidth > 960) {
                            closeLibDrawer();
                        }
                    };
                    window.addEventListener('resize', onViewportChange);
                    window.addEventListener('orientationchange', function() {
                        setTimeout(onViewportChange, 120);
                    });
                    setInterval(applyResponsiveClasses, 1500);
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

            // NOTE: Intentionally do NOT monkey-patch window.fetch, Response.prototype.json,
            // or HTMLMediaElement.prototype.play on Spotify so Widevine EME/DRM license handshakes
            // run against unmodified native browser APIs. Network ad blocking runs cleanly inside
            // Android's native AdBlockerEngine.shouldInterceptRequest.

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
