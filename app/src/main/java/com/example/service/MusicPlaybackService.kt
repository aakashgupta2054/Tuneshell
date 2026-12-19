package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.example.MainActivity
import com.example.R
import com.example.browser.WebViewController
import com.example.model.TrackInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Foreground mediaPlayback service powering lock-screen controls, headset/Bluetooth buttons,
 * audio focus management, and uninterrupted background YouTube Music streaming.
 */
class MusicPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSession
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var artworkJob: Job? = null
    private var currentArtworkUrl: String = ""
    private var currentArtworkBitmap: Bitmap? = null
    private var currentTrack: TrackInfo = TrackInfo()
    private var isForegroundStarted = false
    private var resumeOnFocusGain = false

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                WebViewController.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocusGain = currentTrack.isPlaying
                WebViewController.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Keep playing quietly; browser audio stays uninterrupted
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    WebViewController.play()
                }
            }
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                WebViewController.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        createNotificationChannel()
        initWakeLock()
        initMediaSession()
        registerNoisyReceiver()

        serviceScope.launch {
            WebViewController.trackState.collectLatest { track ->
                val wasPlaying = currentTrack.isPlaying
                currentTrack = track
                updateAudioFocusAndWakeLock(track.isPlaying, wasPlaying)
                fetchArtworkIfNeeded(track.artworkUrl)
                updateMediaSession(track)
                if (track.hasMedia || track.isPlaying) {
                    postOrUpdateNotification(track)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> WebViewController.togglePlayPause()
            ACTION_PLAY -> WebViewController.play()
            ACTION_PAUSE -> WebViewController.pause()
            ACTION_NEXT -> WebViewController.nextTrack()
            ACTION_PREV -> WebViewController.previousTrack()
            ACTION_STOP -> {
                WebViewController.pause()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!isForegroundStarted) {
                    postOrUpdateNotification(currentTrack)
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        artworkJob?.cancel()
        releaseAudioFocus()
        releaseWakeLock()
        runCatching { unregisterReceiver(noisyReceiver) }
        mediaSession.isActive = false
        mediaSession.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun initWakeLock() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "TuneShell::BackgroundAudioLock",
        ).apply {
            setReferenceCounted(false)
        }
    }

    private fun initMediaSession() {
        mediaSession = MediaSession(this, "TuneShellMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = WebViewController.play()
                override fun onPause() = WebViewController.pause()
                override fun onSkipToNext() = WebViewController.nextTrack()
                override fun onSkipToPrevious() = WebViewController.previousTrack()
                override fun onSeekTo(pos: Long) = WebViewController.seekToMs(pos)
                override fun onStop() {
                    WebViewController.pause()
                    stopForegroundCompat()
                    stopSelf()
                }
            })
            isActive = true
        }
    }

    private fun registerNoisyReceiver() {
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(noisyReceiver, filter)
        }
    }

    private fun updateAudioFocusAndWakeLock(isPlaying: Boolean, wasPlaying: Boolean) {
        if (isPlaying && !wasPlaying) {
            requestAudioFocus()
            acquireWakeLock()
        } else if (!isPlaying && wasPlaying) {
            releaseWakeLock()
        }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
    }

    private fun releaseAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
    }

    private fun acquireWakeLock() {
        wakeLock?.let { lock ->
            if (!lock.isHeld) {
                lock.acquire(4 * 60 * 60 * 1000L) // Safe 4-hour max timeout
            }
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { lock ->
            if (lock.isHeld) lock.release()
        }
    }

    private fun fetchArtworkIfNeeded(url: String) {
        if (url.isBlank() || url == currentArtworkUrl) return
        currentArtworkUrl = url
        artworkJob?.cancel()
        artworkJob = serviceScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        doInput = true
                    }
                    conn.connect()
                    conn.inputStream.use { stream -> BitmapFactory.decodeStream(stream) }
                }.getOrNull()
            }
            if (bitmap != null && currentArtworkUrl == url) {
                currentArtworkBitmap = bitmap
                updateMediaSession(currentTrack)
                postOrUpdateNotification(currentTrack)
            }
        }
    }

    private fun updateMediaSession(track: TrackInfo) {
        val state = if (track.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, track.positionMs, if (track.isPlaying) track.playbackRate else 0f)
                .build(),
        )

        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title.ifBlank { getString(R.string.app_name) })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist.ifBlank { getString(R.string.background_audio_active) })
            .putLong(MediaMetadata.METADATA_KEY_DURATION, track.durationMs)
        if (track.album.isNotBlank()) {
            metaBuilder.putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
        }
        val artwork = currentArtworkBitmap ?: defaultArtwork()
        if (artwork != null) {
            metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
        }
        mediaSession.setMetadata(metaBuilder.build())
    }

    private fun defaultArtwork(): Bitmap? =
        runCatching { BitmapFactory.decodeResource(resources, R.drawable.art_default_album_1797673573131) }.getOrNull()

    private fun postOrUpdateNotification(track: TrackInfo) {
        val notification = buildNotification(track)
        if (!isForegroundStarted) {
            isForegroundStarted = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(track: TrackInfo): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            getString(R.string.notification_action_prev),
            servicePendingIntent(ACTION_PREV, 1),
        ).build()

        val playPauseAction = if (track.isPlaying) {
            Notification.Action.Builder(
                android.R.drawable.ic_media_pause,
                getString(R.string.notification_action_pause),
                servicePendingIntent(ACTION_PLAY_PAUSE, 2),
            ).build()
        } else {
            Notification.Action.Builder(
                android.R.drawable.ic_media_play,
                getString(R.string.notification_action_play),
                servicePendingIntent(ACTION_PLAY_PAUSE, 2),
            ).build()
        }

        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            getString(R.string.notification_action_next),
            servicePendingIntent(ACTION_NEXT, 3),
        ).build()

        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.notification_action_stop),
            servicePendingIntent(ACTION_STOP, 4),
        ).build()

        val title = track.title.ifBlank { getString(R.string.player_idle_title) }
        val subtitle = track.artist.ifBlank { getString(R.string.background_audio_active) }
        val artwork = currentArtworkBitmap ?: defaultArtwork()

        val style = Notification.MediaStyle()
            .setMediaSession(mediaSession.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_music)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setLargeIcon(artwork)
            .setContentIntent(contentPending)
            .setOngoing(track.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFFFF2E54.toInt())
            .setStyle(style)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MusicPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_description)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        isForegroundStarted = false
    }

    companion object {
        const val CHANNEL_ID = "tuneshell_playback_channel"
        const val NOTIFICATION_ID = 4102

        const val ACTION_START = "com.example.action.START"
        const val ACTION_PLAY_PAUSE = "com.example.action.PLAY_PAUSE"
        const val ACTION_PLAY = "com.example.action.PLAY"
        const val ACTION_PAUSE = "com.example.action.PAUSE"
        const val ACTION_NEXT = "com.example.action.NEXT"
        const val ACTION_PREV = "com.example.action.PREV"
        const val ACTION_STOP = "com.example.action.STOP"

        fun startOrEnsure(context: Context) {
            val intent = Intent(context, MusicPlaybackService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MusicPlaybackService::class.java))
        }
    }
}
