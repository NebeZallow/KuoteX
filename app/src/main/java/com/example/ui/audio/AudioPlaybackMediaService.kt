package com.example.ui.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Foreground Media3 MediaSessionService keeping tracks from chats, channels, groups,
 * the profile playlist, and voice notes playing in the background and with the screen off.
 * Explicitly registers its MediaSession via [addSession] so Android System UI immediately
 * displays the native MediaStyle card (artwork, seek bar, prev/pause/next) in both the
 * notification shade and lock screen.
 */
@OptIn(UnstableApi::class)
class AudioPlaybackMediaService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var forwardingPlayer: SessionForwardingPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isForegroundPromoted = false

    private data class NotificationKey(
        val messageId: String?,
        val isPlaying: Boolean,
        val isBuffering: Boolean,
        val durationMs: Long
    )

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setNotificationId(NOTIFICATION_ID)
            .build().apply {
                setSmallIcon(R.drawable.ic_audio_notification)
            }
        setMediaNotificationProvider(notificationProvider)

        val engine = BackgroundAudioEngine.getInstance(this)
        val wrappedPlayer = SessionForwardingPlayer(engine, engine.getOrCreatePlayer())
        forwardingPlayer = wrappedPlayer

        val session = MediaSession.Builder(this, wrappedPlayer)
            .setId(SESSION_ID)
            .setSessionActivity(createContentPendingIntent())
            .build()
        mediaSession = session
        // Crucial: register the session explicitly so System UI & MediaNotificationManager
        // discover it even when started directly from BackgroundAudioEngine without a MediaController bind.
        addSession(session)

        serviceScope.launch {
            engine.currentMetadata.collectLatest { metadata ->
                wrappedPlayer.notifyMetadataUpdated(metadata)
                if (engine.state.value.activeItem != null) {
                    postOrPromoteNotification(
                        session = session,
                        ongoing = engine.state.value.isPlaying || engine.state.value.isBuffering
                    )
                }
            }
        }

        serviceScope.launch {
            engine.state
                .map {
                    NotificationKey(
                        messageId = it.activeMessageId,
                        isPlaying = it.isPlaying,
                        isBuffering = it.isBuffering,
                        durationMs = it.durationMs
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    if (key.messageId == null) {
                        dismissShadeNotification()
                    } else {
                        postOrPromoteNotification(
                            session = session,
                            ongoing = key.isPlaying || key.isBuffering
                        )
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = BackgroundAudioEngine.getInstance(this)
        val action = intent?.action

        when (action) {
            ACTION_PREVIOUS -> {
                engine.skipPrevious()
                mediaSession?.let { postOrPromoteNotification(it, ongoing = true) }
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> {
                engine.togglePlayPause()
                val playing = engine.state.value.isPlaying || engine.state.value.isBuffering
                mediaSession?.let { postOrPromoteNotification(it, ongoing = playing) }
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                engine.skipNext()
                mediaSession?.let { postOrPromoteNotification(it, ongoing = true) }
                return START_NOT_STICKY
            }
            ACTION_DISMISS -> {
                engine.pauseAndPreserveState()
                dismissShadeNotification()
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }

        // Satisfy Android's strict 5-second startForegroundService() contract synchronously
        // with a full MediaStyle notification card carrying the registered MediaSession token.
        val shouldPromote = action == ACTION_START_FOREGROUND || action == null || !isForegroundPromoted
        if (shouldPromote) {
            val promoted = promoteToForegroundImmediately(startId)
            if (!promoted) {
                return START_NOT_STICKY
            }
        }

        super.onStartCommand(intent, flags, startId)

        val activeItem = engine.state.value.activeItem
        val hasPlaybackIntent = engine.state.value.isPlaying || engine.state.value.isBuffering || activeItem != null
        if (!hasPlaybackIntent && action == ACTION_START_FOREGROUND) {
            dismissShadeNotification()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        mediaSession?.let { session ->
            val ongoing = engine.state.value.isPlaying || engine.state.value.isBuffering
            serviceScope.launch {
                onUpdateNotification(session, ongoing)
                postOrPromoteNotification(session, ongoing)
            }
        }
        return START_NOT_STICKY
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        try {
            super.onUpdateNotification(session, startInForegroundRequired)
            if (startInForegroundRequired) {
                isForegroundPromoted = true
            }
        } catch (e: Exception) {
            Log.w("AudioMediaService", "Notification update skipped: ${e.message}")
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val engine = BackgroundAudioEngine.getInstance(this)
        if (!engine.state.value.isPlaying) {
            dismissShadeNotification()
            stopSelf()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        BackgroundAudioEngine.getInstance(this).pauseAndPreserveState()
        dismissShadeNotification()
        stopSelf()
        super.onTimeout(startId, fgsType)
    }

    override fun onDestroy() {
        isForegroundPromoted = false
        serviceScope.cancel()
        mediaSession?.let { session ->
            runCatching { removeSession(session) }
            runCatching { session.release() }
        }
        mediaSession = null
        forwardingPlayer = null
        super.onDestroy()
    }

    private fun promoteToForegroundImmediately(startId: Int): Boolean {
        return try {
            val session = mediaSession
            val notification = buildMediaStyleNotification(session, ongoing = true)
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            isForegroundPromoted = true
            true
        } catch (e: Exception) {
            Log.w("AudioMediaService", "Immediate startForeground failed: ${e.message}")
            isForegroundPromoted = false
            stopSelf(startId)
            false
        }
    }

    private fun postOrPromoteNotification(session: MediaSession, ongoing: Boolean) {
        try {
            val notification = buildMediaStyleNotification(session, ongoing = ongoing)
            if (ongoing) {
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                isForegroundPromoted = true
            } else {
                // Keep the media card visible in the shade/lock screen while paused,
                // detached from foreground so the user can swipe it away cleanly.
                if (isForegroundPromoted) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                    isForegroundPromoted = false
                }
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w("AudioMediaService", "Unable to post media notification: ${e.message}")
        }
    }

    private fun dismissShadeNotification() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        isForegroundPromoted = false
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIFICATION_ID)
        }
    }

    private fun createContentPendingIntent(): PendingIntent {
        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            this,
            SESSION_ACTIVITY_REQUEST_CODE,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, AudioPlaybackMediaService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildMediaStyleNotification(session: MediaSession?, ongoing: Boolean): Notification {
        val engine = BackgroundAudioEngine.getInstance(this)
        val state = engine.state.value
        val active = state.activeItem
        val metadata = engine.currentMetadata.value
        val title = active?.displayTitle
            ?: metadata.title?.toString()?.takeIf { it.isNotBlank() }
            ?: getString(R.string.audio_notification_channel_name)
        val artist = active?.displayArtist
            ?: metadata.artist?.toString()?.takeIf { it.isNotBlank() }
            ?: getString(R.string.app_name)
        val largeIcon = metadata.artworkData?.takeIf { it.isNotEmpty() }?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        }
        val showPause = state.isPlaying || state.isBuffering

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_audio_notification)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(createContentPendingIntent())
            .setDeleteIntent(createActionPendingIntent(ACTION_DISMISS, REQUEST_CODE_DISMISS))
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(
                R.drawable.ic_audio_prev,
                getString(R.string.audio_action_previous),
                createActionPendingIntent(ACTION_PREVIOUS, REQUEST_CODE_PREV)
            )
            .addAction(
                if (showPause) R.drawable.ic_audio_pause else R.drawable.ic_audio_play,
                getString(if (showPause) R.string.audio_action_pause else R.string.audio_action_play),
                createActionPendingIntent(ACTION_PLAY_PAUSE, REQUEST_CODE_PLAY_PAUSE)
            )
            .addAction(
                R.drawable.ic_audio_next,
                getString(R.string.audio_action_next),
                createActionPendingIntent(ACTION_NEXT, REQUEST_CODE_NEXT)
            )

        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
        }
        if (session != null) {
            val mediaStyle = MediaStyleNotificationHelper.MediaStyle(session)
                .setShowActionsInCompactView(0, 1, 2)
            builder.setStyle(mediaStyle)
        }
        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.audio_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.audio_notification_channel_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    /**
     * Bridges MediaSession transport buttons (lock screen, notification shade, headsets)
     * into [BackgroundAudioEngine] queue semantics while preserving active playback state
     * on swipe-dismiss / stop commands.
     */
    private class SessionForwardingPlayer(
        private val engine: BackgroundAudioEngine,
        delegate: Player
    ) : ForwardingPlayer(delegate) {

        private val listeners = CopyOnWriteArraySet<Player.Listener>()
        @Volatile
        private var cachedMetadata: MediaMetadata = engine.currentMetadata.value

        fun notifyMetadataUpdated(metadata: MediaMetadata) {
            cachedMetadata = metadata
            listeners.forEach { listener ->
                runCatching { listener.onMediaMetadataChanged(metadata) }
            }
        }

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
            super.removeListener(listener)
        }

        override fun getMediaMetadata(): MediaMetadata {
            return if (cachedMetadata != MediaMetadata.EMPTY) cachedMetadata else super.getMediaMetadata()
        }

        override fun getCurrentMediaItem(): MediaItem? {
            val current = super.getCurrentMediaItem() ?: return null
            return if (cachedMetadata != MediaMetadata.EMPTY) {
                current.buildUpon().setMediaMetadata(cachedMetadata).build()
            } else {
                current
            }
        }

        override fun getDuration(): Long {
            val engineDur = engine.currentDurationForSession()
            return if (engineDur > 0L) engineDur else super.getDuration()
        }

        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_BACK)
                .add(Player.COMMAND_SEEK_FORWARD)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_METADATA)
                .add(Player.COMMAND_STOP)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_STOP -> true
                else -> super.isCommandAvailable(command)
            }
        }

        override fun play() {
            engine.play()
        }

        override fun pause() {
            engine.pause()
        }

        override fun stop() {
            engine.pauseAndPreserveState()
        }

        override fun seekToNext() {
            engine.skipNext()
        }

        override fun seekToNextMediaItem() {
            engine.skipNext()
        }

        override fun seekToPrevious() {
            engine.skipPrevious()
        }

        override fun seekToPreviousMediaItem() {
            engine.skipPrevious()
        }

        override fun hasNextMediaItem(): Boolean = engine.state.value.playlist.isNotEmpty()

        override fun hasPreviousMediaItem(): Boolean = engine.state.value.playlist.isNotEmpty()
    }

    companion object {
        const val CHANNEL_ID = "kuotex_audio_playback"
        const val NOTIFICATION_ID = 4105
        const val SESSION_ID = "kuotex_audio_media_session"
        const val ACTION_START_FOREGROUND = "com.example.ui.audio.ACTION_START_FOREGROUND"
        const val ACTION_PREVIOUS = "com.example.ui.audio.ACTION_PREVIOUS"
        const val ACTION_PLAY_PAUSE = "com.example.ui.audio.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.ui.audio.ACTION_NEXT"
        const val ACTION_DISMISS = "com.example.ui.audio.ACTION_DISMISS"
        private const val SESSION_ACTIVITY_REQUEST_CODE = 4105
        private const val REQUEST_CODE_PREV = 4106
        private const val REQUEST_CODE_PLAY_PAUSE = 4107
        private const val REQUEST_CODE_NEXT = 4108
        private const val REQUEST_CODE_DISMISS = 4109

        fun ensureStarted(context: Context) {
            val intent = Intent(context, AudioPlaybackMediaService::class.java).apply {
                action = ACTION_START_FOREGROUND
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w("AudioMediaService", "Unable to start foreground media service: ${e.message}")
            }
        }

        fun stopService(context: Context) {
            runCatching {
                context.stopService(Intent(context, AudioPlaybackMediaService::class.java))
            }
        }
    }
}
