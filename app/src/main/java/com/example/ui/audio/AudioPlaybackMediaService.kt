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
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Foreground Media3 MediaSessionService keeping tracks from chats, channels, groups,
 * the profile playlist, and voice notes playing in the background and with the screen off.
 * Exposes native Android lock-screen controls (cover art, seek bar, prev/pause/next)
 * and opens MainActivity on tap while allowing clean swipe-dismiss when paused.
 */
@OptIn(UnstableApi::class)
class AudioPlaybackMediaService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var forwardingPlayer: SessionForwardingPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isForegroundPromoted = false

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

        val contentPendingIntent = createContentPendingIntent()

        mediaSession = MediaSession.Builder(this, wrappedPlayer)
            .setId(SESSION_ID)
            .setSessionActivity(contentPendingIntent)
            .build()

        // Push updated MediaMetadata (loaded album art bytes, voice sender avatars, probed durations)
        // straight into MediaSession listeners without interrupting playback.
        serviceScope.launch {
            engine.currentMetadata.collectLatest { metadata ->
                wrappedPlayer.notifyMetadataUpdated(metadata)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Satisfy Android's strict 5-second startForegroundService() contract synchronously
        // before Media3 asynchronously builds/updates its full MediaStyle notification.
        val action = intent?.action
        val shouldPromote = action == ACTION_START_FOREGROUND || action == null || !isForegroundPromoted
        if (shouldPromote) {
            val promoted = promoteToForegroundImmediately(startId)
            if (!promoted) {
                return START_NOT_STICKY
            }
        }

        val engine = BackgroundAudioEngine.getInstance(this)
        val result = super.onStartCommand(intent, flags, startId)

        val activeItem = engine.state.value.activeItem
        val hasPlaybackIntent = engine.state.value.isPlaying || engine.state.value.isBuffering || activeItem != null
        if (!hasPlaybackIntent && action == ACTION_START_FOREGROUND) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForegroundPromoted = false
            stopSelf(startId)
            return START_NOT_STICKY
        }

        mediaSession?.let { session ->
            val requireFg = engine.state.value.isPlaying || engine.state.value.isBuffering
            serviceScope.launch {
                onUpdateNotification(session, requireFg)
            }
        }
        return result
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
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        BackgroundAudioEngine.getInstance(this).pauseAndPreserveState()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        isForegroundPromoted = false
        stopSelf()
        super.onTimeout(startId, fgsType)
    }

    override fun onDestroy() {
        isForegroundPromoted = false
        serviceScope.cancel()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        forwardingPlayer = null
        super.onDestroy()
    }

    private fun promoteToForegroundImmediately(startId: Int): Boolean {
        return try {
            val notification = buildInitialNotification()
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

    private fun buildInitialNotification(): Notification {
        val engine = BackgroundAudioEngine.getInstance(this)
        val active = engine.state.value.activeItem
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

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_audio_notification)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(createContentPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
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
            // Pause and hide the notification card without wiping the queue or position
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
        private const val SESSION_ACTIVITY_REQUEST_CODE = 4105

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
