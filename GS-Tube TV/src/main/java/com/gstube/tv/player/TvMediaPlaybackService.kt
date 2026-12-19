package com.gstube.tv.player

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.support.v4.media.session.MediaSessionCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import com.gstube.tv.GSTubeTvApplication
import com.gstube.tv.MainActivity
import com.gstube.tv.R

class TvMediaPlaybackService : Service() {

    companion object {
        const val ACTION_START = "com.gstube.tv.action.START_PLAYBACK"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_AUTHOR = "extra_author"
        private const val NOTIFICATION_ID = 4301
        @Volatile
        var activeSessionToken: MediaSessionCompat.Token? = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Call startForeground immediately in onCreate so rapid stopService/song transitions
        // can never trigger Android 8+ RemoteServiceException.
        runCatching {
            startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.app_name), ""))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
            runCatching { MediaButtonReceiver.handleIntent(null, intent) }
        }
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
        val author = intent?.getStringExtra(EXTRA_AUTHOR) ?: ""
        runCatching {
            startForeground(NOTIFICATION_ID, buildNotification(title, author))
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(title: String, author: String) = run {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, GSTubeTvApplication.PLAYBACK_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_gs_tube)
            .setColor(0xFFFF0033.toInt())
            .setContentTitle(title.ifBlank { getString(R.string.app_name) })
            .setContentText(author)
            .setContentIntent(contentIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(true)

        val style = MediaStyle()
        activeSessionToken?.let { style.setMediaSession(it) }
        builder.setStyle(style)
        builder.build()
    }

    override fun onDestroy() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }
}
