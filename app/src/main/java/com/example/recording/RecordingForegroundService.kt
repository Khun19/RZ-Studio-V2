package com.example.recording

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
import com.example.MainActivity
import com.example.R

/**
 * Microphone Foreground Service keeping low-latency vocal recording alive
 * reliably when the screen turns off or the app moves to background.
 */
class RecordingForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_PAUSED -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "RZ AI Singing Studio"
                val notification = buildNotification(title, isPaused = true)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, notification)
                return START_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "RZ AI Singing Studio"
                val notification = buildNotification(title, isPaused = false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                return START_STICKY
            }
        }
    }

    private fun buildNotification(songTitle: String, isPaused: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (isPaused) {
            "Recording paused • Tap Studio to resume manually"
        } else {
            "Recording live vocal • Screen-off capture active"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(songTitle)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .build()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Studio Recording Session",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps studio vocal recording active while screen is off"
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "rz_studio_recording_channel"
        private const val NOTIFICATION_ID = 4109
        const val ACTION_START = "com.example.recording.ACTION_START"
        const val ACTION_UPDATE_PAUSED = "com.example.recording.ACTION_UPDATE_PAUSED"
        const val ACTION_STOP = "com.example.recording.ACTION_STOP"
        const val EXTRA_TITLE = "extra_title"

        fun start(context: Context, songTitle: String) {
            val intent = Intent(context, RecordingForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, songTitle)
            }
            context.startForegroundService(intent)
        }

        fun markPaused(context: Context, songTitle: String) {
            val intent = Intent(context, RecordingForegroundService::class.java).apply {
                action = ACTION_UPDATE_PAUSED
                putExtra(EXTRA_TITLE, songTitle)
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RecordingForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
