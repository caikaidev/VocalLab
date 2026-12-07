package com.example.data.audio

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
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val SERVICE_TAG = "EarTrainingService"
private const val NOTIFICATION_CHANNEL_ID = "vocalab_ear_training_playback"
private const val NOTIFICATION_ID = 3601
private const val WAKE_LOCK_TIMEOUT_MS = 60 * 60 * 1000L

const val EXTRA_OPEN_EAR_TRAINING = "com.example.extra.OPEN_EAR_TRAINING"

class EarTrainingPlaybackService : Service() {

    companion object {
        const val ACTION_PLAY = "com.example.ear_training.ACTION_PLAY"
        const val ACTION_PAUSE = "com.example.ear_training.ACTION_PAUSE"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.ear_training.ACTION_TOGGLE_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.ear_training.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.example.ear_training.ACTION_PREVIOUS"
        const val ACTION_STOP = "com.example.ear_training.ACTION_STOP"

        fun startPlayback(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, EarTrainingPlaybackService::class.java).apply {
                action = ACTION_PLAY
            }
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (e: Exception) {
                Log.e(SERVICE_TAG, "Failed to start foreground playback service", e)
            }
        }

        fun togglePlayPause(context: Context) {
            val coordinator = EarTrainingRuntime.coordinator(context)
            if (coordinator.state.value.isPlaying) {
                coordinator.pause()
            } else {
                startPlayback(context)
            }
        }

        fun stopPlayback(context: Context) {
            val appContext = context.applicationContext
            val coordinator = EarTrainingRuntime.coordinator(appContext)
            coordinator.stop()
            runCatching {
                appContext.stopService(Intent(appContext, EarTrainingPlaybackService::class.java))
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var coordinator: EarTrainingPlaybackCoordinator
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager

    private var mediaSession: MediaSession? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isInForeground = false
    private var noisyReceiverRegistered = false

    private val sessionEndedHandler: () -> Unit = {
        tearDownForegroundAndStopSelf()
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                handlePause()
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                handlePause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        coordinator = EarTrainingRuntime.coordinator(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        createNotificationChannelIfNeeded()
        setupMediaSession()
        registerNoisyReceiver()

        coordinator.onSessionEnded = sessionEndedHandler

        serviceScope.launch {
            coordinator.state.collect { state ->
                syncMediaSession(state)
                if (state.isPlaying) {
                    acquireWakeLock()
                } else {
                    releaseWakeLock()
                    if (!state.isActive) {
                        abandonAudioFocus()
                    }
                }
                if (isInForeground && state.isActive) {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_PLAY
        if (action == ACTION_STOP) {
            handleStopAndTearDown()
            return START_NOT_STICKY
        }

        if (!isInForeground) {
            enterForeground(coordinator.state.value)
        }

        when (action) {
            ACTION_PLAY -> handlePlay()
            ACTION_PAUSE -> handlePause()
            ACTION_TOGGLE_PLAY_PAUSE -> {
                if (coordinator.state.value.isPlaying) {
                    handlePause()
                } else {
                    handlePlay()
                }
            }
            ACTION_NEXT -> coordinator.next()
            ACTION_PREVIOUS -> coordinator.previous()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing in background if user swipes task while actively listening;
        // if paused/idle, clean up service so nothing lingers.
        if (!coordinator.state.value.isPlaying) {
            handleStopAndTearDown()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (coordinator.onSessionEnded === sessionEndedHandler) {
            coordinator.onSessionEnded = null
        }
        unregisterNoisyReceiver()
        releaseWakeLock()
        abandonAudioFocus()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun handlePlay() {
        requestAudioFocus()
        acquireWakeLock()
        mediaSession?.isActive = true
        coordinator.play()
        val state = coordinator.state.value
        if (state.isActive) {
            if (!isInForeground) {
                enterForeground(state)
            } else {
                notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
            }
        } else {
            tearDownForegroundAndStopSelf()
        }
    }

    private fun handlePause() {
        coordinator.pause()
        releaseWakeLock()
        abandonAudioFocus()
        val state = coordinator.state.value
        if (isInForeground && state.isActive) {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun handleStopAndTearDown() {
        coordinator.stop()
        tearDownForegroundAndStopSelf()
    }

    private fun enterForeground(state: EarTrainingState) {
        val notification = buildNotification(state)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            isInForeground = true
        } catch (e: Exception) {
            Log.e(SERVICE_TAG, "startForeground failed", e)
            isInForeground = false
        }
    }

    private fun tearDownForegroundAndStopSelf() {
        releaseWakeLock()
        abandonAudioFocus()
        mediaSession?.isActive = false
        isInForeground = false
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        runCatching {
            notificationManager.cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "磨耳朵后台播放",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "锁屏及后台持续播放磨耳朵听单与媒体控制"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun setupMediaSession() {
        val session = MediaSession(this, "VocaLabEarTraining").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    handlePlay()
                }

                override fun onPause() {
                    handlePause()
                }

                override fun onSkipToNext() {
                    coordinator.next()
                }

                override fun onSkipToPrevious() {
                    coordinator.previous()
                }

                override fun onStop() {
                    handleStopAndTearDown()
                }
            })
        }
        mediaSession = session
    }

    private fun syncMediaSession(state: EarTrainingState) {
        val session = mediaSession ?: return
        val pbState = when {
            state.isPlaying && state.phase == EarTrainingPhase.LOADING_TTS -> PlaybackState.STATE_BUFFERING
            state.isPlaying -> PlaybackState.STATE_PLAYING
            state.isPaused -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_STOPPED
        }
        val speed = when {
            !state.isPlaying -> 0f
            state.phase == EarTrainingPhase.SLOW_PASS -> 0.8f
            else -> 1.0f
        }
        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP
        if (state.hasPrevious) {
            actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        }
        if (state.hasNext) {
            actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        }

        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(pbState, PlaybackState.PLAYBACK_POSITION_UNKNOWN, speed)
                .build()
        )

        val phrase = state.currentPhrase
        val title = phrase?.englishText ?: "VocaLab 磨耳朵"
        val subtitle = if (phrase != null) {
            "${state.phase.labelZh} · ${phrase.chineseMeaning}"
        } else {
            state.phase.labelZh
        }
        val album = if (state.totalCount > 0) {
            "磨耳朵 · 第 ${state.displayIndex}/${state.totalCount} 句"
        } else {
            "磨耳朵"
        }
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .build()
        )
        session.isActive = state.isActive
    }

    private fun buildNotification(state: EarTrainingState): Notification {
        val phrase = state.currentPhrase
        val contentTitle = if (state.totalCount > 0) {
            "磨耳朵 · 第 ${state.displayIndex}/${state.totalCount} 句"
        } else {
            "VocaLab 磨耳朵"
        }
        val contentText = phrase?.englishText ?: "准备播放教材库听单"
        val subText = state.phase.labelZh

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_EAR_TRAINING, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevAction = buildServiceAction(
            iconRes = R.drawable.ic_media_prev,
            title = "上一句",
            action = ACTION_PREVIOUS,
            requestCode = 101
        )
        val playPauseAction = if (state.isPlaying) {
            buildServiceAction(
                iconRes = R.drawable.ic_media_pause,
                title = "暂停",
                action = ACTION_PAUSE,
                requestCode = 102
            )
        } else {
            buildServiceAction(
                iconRes = R.drawable.ic_media_play,
                title = "播放",
                action = ACTION_PLAY,
                requestCode = 103
            )
        }
        val nextAction = buildServiceAction(
            iconRes = R.drawable.ic_media_next,
            title = "下一句",
            action = ACTION_NEXT,
            requestCode = 104
        )
        val stopAction = buildServiceAction(
            iconRes = R.drawable.ic_media_stop,
            title = "停止",
            action = ACTION_STOP,
            requestCode = 105
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        return builder
            .setSmallIcon(R.drawable.ic_ear_training_notif)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setSubText(subText)
            .setContentIntent(contentPendingIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(mediaStyle)
            .build()
    }

    private fun buildServiceAction(
        iconRes: Int,
        title: String,
        action: String,
        requestCode: Int
    ): Notification.Action {
        val intent = Intent(this, EarTrainingPlaybackService::class.java).apply {
            this.action = action
        }
        val pendingIntent = PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            title,
            pendingIntent
        ).build()
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusChangeListener)
        }
    }

    private fun acquireWakeLock() {
        val existing = wakeLock
        if (existing != null && existing.isHeld) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VocaLab:EarTrainingWakeLock").apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
        wakeLock = lock
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { lock ->
                if (lock.isHeld) lock.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        ContextCompat.registerReceiver(
            this,
            becomingNoisyReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }
}
