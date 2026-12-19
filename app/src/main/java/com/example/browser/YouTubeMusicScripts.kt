package com.example.browser

/**
 * JavaScript payload injected into music.youtube.com to:
 * 1) Hide ad banners, promo overlays, and upsell dialogs
 * 2) Auto-mute & fast-forward/skip audio/video ad breaks
 * 3) Prevent background visibility pauses & "Are you still listening?" timeouts
 * 4) Sync live track metadata, playback state, and progress back to native Kotlin MediaSession
 */
object YouTubeMusicScripts {

    fun buildBootstrapScript(
        cosmeticFilterEnabled: Boolean,
        autoSkipEnabled: Boolean,
        backgroundAudioEnabled: Boolean,
    ): String = """
        (function() {
            const CONFIG = {
                cosmeticFilter: $cosmeticFilterEnabled,
                autoSkip: $autoSkipEnabled,
                backgroundKeepAlive: $backgroundAudioEnabled
            };
            window.__tuneShellConfig = CONFIG;

            // --- 1. Cosmetic Ad & Upsell CSS ---
            const STYLE_ID = 'tuneshell-shield-css';
            let existingStyle = document.getElementById(STYLE_ID);
            if (CONFIG.cosmeticFilter) {
                const css = `
                    ytmusic-mealbar-promo-renderer,
                    ytmusic-statement-banner-renderer,
                    ytmusic-popup-container tp-yt-paper-dialog.ytmusic-popup-container:has(ytmusic-mealbar-promo-renderer),
                    ytmusic-fullbleed-ad-renderer,
                    ytmusic-ad-slot-renderer,
                    ytd-ad-slot-renderer,
                    ytd-banner-promo-renderer,
                    ytd-in-feed-ad-layout-renderer,
                    .ytp-ad-overlay-container,
                    .ytp-ad-message-container,
                    .ytp-ad-module,
                    #masthead-ad,
                    #player-ads,
                    .ad-container,
                    .video-ads,
                    ytmusic-upsell-dialog-renderer {
                        display: none !important;
                        visibility: hidden !important;
                        height: 0 !important;
                        pointer-events: none !important;
                    }
                    /* Subtle visual polish for embedded viewport */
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

            // --- 2. Prevent Page Visibility Pausing for Background Audio ---
            if (CONFIG.backgroundKeepAlive && !window.__tuneShellVisibilityPatched) {
                window.__tuneShellVisibilityPatched = true;
                try {
                    Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
                    Object.defineProperty(document, 'webkitHidden', { get: () => false, configurable: true });
                    document.addEventListener('visibilitychange', function(e) {
                        if (window.__tuneShellConfig && window.__tuneShellConfig.backgroundKeepAlive) {
                            e.stopImmediatePropagation();
                        }
                    }, true);
                } catch (_) {}
            }

            // --- 3. Install continuous observer loop once ---
            if (window.__tuneShellLoopInstalled) {
                if (window.__tuneShellPushState) window.__tuneShellPushState();
                return;
            }
            window.__tuneShellLoopInstalled = true;

            let wasMutedForAd = false;
            let lastAdReportTime = 0;

            function getMediaElement() {
                return document.querySelector('video') || document.querySelector('audio');
            }

            function dismissPrompts() {
                // Auto-dismiss "Are you still listening?" / promo dialogs
                try {
                    const confirmButtons = document.querySelectorAll(
                        'yt-confirm-dialog-renderer yt-button-renderer#confirm-button button, ' +
                        'ytmusic-you-there-renderer yt-button-renderer button, ' +
                        'ytmusic-mealbar-promo-renderer #dismiss-button button, ' +
                        'ytmusic-mealbar-promo-renderer .dismiss-button'
                    );
                    confirmButtons.forEach((btn) => {
                        const text = (btn.innerText || btn.getAttribute('aria-label') || '').toLowerCase();
                        if (text.includes('yes') || text.includes('continue') || text.includes('dismiss') ||
                            text.includes('no thanks') || text.includes('not now') || text.includes('skip trial')) {
                            btn.click();
                        }
                    });
                } catch (_) {}
            }

            function handleAds(media) {
                const cfg = window.__tuneShellConfig || {};
                if (!cfg.autoSkip) return false;

                const playerEl = document.querySelector('.html5-video-player') ||
                                 document.querySelector('#movie_player');
                const adShowing = playerEl && (
                    playerEl.classList.contains('ad-showing') ||
                    playerEl.classList.contains('ad-interrupting')
                );

                // Click any visible skip button immediately
                const skipSelectors = [
                    '.ytp-ad-skip-button',
                    '.ytp-ad-skip-button-modern',
                    '.ytp-skip-ad-button',
                    'button.ytp-ad-skip-button-slot',
                    '.ytp-ad-overlay-close-button'
                ];
                let clickedSkip = false;
                for (const sel of skipSelectors) {
                    const btn = document.querySelector(sel);
                    if (btn) {
                        btn.click();
                        clickedSkip = true;
                    }
                }

                if (adShowing && media) {
                    if (!media.muted) {
                        wasMutedForAd = true;
                        media.muted = true;
                    }
                    if (Number.isFinite(media.duration) && media.duration > 0 && media.duration < 180) {
                        media.currentTime = Math.max(0, media.duration - 0.1);
                    } else if (media.playbackRate < 8) {
                        media.playbackRate = 16;
                    }
                    const now = Date.now();
                    if (now - lastAdReportTime > 3000) {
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
                    }
                    if (media && media.playbackRate > 4) {
                        media.playbackRate = 1;
                    }
                    if (clickedSkip) {
                        const now = Date.now();
                        if (now - lastAdReportTime > 3000) {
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
                    // Pick highest-res artwork available
                    let best = msMeta.artwork[msMeta.artwork.length - 1];
                    for (const item of msMeta.artwork) {
                        if (item && item.src) best = item;
                    }
                    artwork = best && best.src ? best.src : '';
                }

                // Fallback DOM extraction for YouTube Music mobile/desktop player bar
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
            setInterval(pushState, 650);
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
            const btn = document.querySelector('.next-button, button[aria-label="Next song"], button[aria-label="Next"], tp-yt-paper-icon-button.next-button');
            if (btn) btn.click();
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 300);
        })();
    """.trimIndent()

    val PREVIOUS_TRACK_JS: String = """
        (function() {
            const media = document.querySelector('video') || document.querySelector('audio');
            if (media && media.currentTime > 4) {
                media.currentTime = 0;
            } else {
                const btn = document.querySelector('.previous-button, button[aria-label="Previous song"], button[aria-label="Previous"], tp-yt-paper-icon-button.previous-button');
                if (btn) btn.click();
                else if (media) media.currentTime = 0;
            }
            if (window.__tuneShellPushState) setTimeout(window.__tuneShellPushState, 300);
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
