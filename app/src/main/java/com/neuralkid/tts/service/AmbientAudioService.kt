package com.neuralkid.tts.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.neuralkid.tts.MainActivity
import com.neuralkid.tts.NeuralKidApp
import com.neuralkid.tts.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Lightweight mediaPlayback foreground service so uploaded ambient background sounds
 * continue playing smoothly when the user switches to an e-book reader app.
 */
class AmbientAudioService : Service() {

    companion object {
        private const val CHANNEL_ID = "neuralkid_ambient_channel"
        private const val NOTIFICATION_ID = 4401

        private const val ACTION_START_UPDATE = "com.neuralkid.tts.action.AMBIENT_UPDATE"
        private const val ACTION_TOGGLE = "com.neuralkid.tts.action.AMBIENT_TOGGLE"
        private const val ACTION_STOP = "com.neuralkid.tts.action.AMBIENT_STOP"
        private const val EXTRA_TRACK_NAME = "extra_track_name"
        private const val EXTRA_PLAYING = "extra_playing"

        fun startOrUpdate(context: Context, trackName: String, playing: Boolean) {
            val intent = Intent(context, AmbientAudioService::class.java).apply {
                action = ACTION_START_UPDATE
                putExtra(EXTRA_TRACK_NAME, trackName)
                putExtra(EXTRA_PLAYING, playing)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && playing) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AmbientAudioService::class.java))
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext as NeuralKidApp
        when (intent?.action) {
            ACTION_STOP -> {
                app.ambientAudioManager.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                scope.launch {
                    val tracks = app.ambientRepository.getTracks()
                    val settings = app.ambientRepository.getSettings()
                    val selected = tracks.firstOrNull { it.id == settings.selectedTrackId } ?: tracks.firstOrNull()
                    app.ambientAudioManager.togglePlayPause(selected)
                }
                return START_STICKY
            }
            else -> {
                val trackName = intent?.getStringExtra(EXTRA_TRACK_NAME) ?: "Background Audio"
                val playing = intent?.getBooleanExtra(EXTRA_PLAYING, false) ?: false
                val notification = buildNotification(trackName, playing)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                }
                if (!playing) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                }
            }
        }
        return START_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Background Reading Ambience",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Controls for ambient background audio while reading books."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(trackName: String, playing: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AmbientAudioService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, AmbientAudioService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(trackName)
            .setContentText(if (playing) "Playing background ambience · NeuralKid TTS" else "Paused")
            .setContentIntent(openIntent)
            .setOngoing(playing)
            .setSilent(true)
            .addAction(0, if (playing) "Pause" else "Play", toggleIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }
}
