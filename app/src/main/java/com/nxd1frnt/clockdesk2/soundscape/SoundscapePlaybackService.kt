package com.nxd1frnt.clockdesk2.soundscape

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.ui.MainActivity
import java.util.Locale

/**
 * Keeps ambient soundscape playback alive when the screen locks or the app is backgrounded,
 * and provides a quiet notification with a Pause control.
 */
class SoundscapePlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "soundscape_playback"
        private const val NOTIFICATION_ID = 2402
        private const val ACTION_STOP = "com.nxd1frnt.clockdesk2.soundscape.STOP"
    }

    private var lastTitle: String? = null
    private var lastContent: String? = null

    private val engineListener = SoundscapeEngine.Listener { state ->
        if (!state.isPlaying) {
            stopForegroundAndSelf()
        } else {
            publishNotification(state)
        }
    }

    override fun onCreate() {
        super.onCreate()
        SoundscapeEngine.init(this)
        SoundscapeEngine.addListener(engineListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            SoundscapeEngine.stop()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        val state = SoundscapeEngine.getState()
        if (!state.isPlaying) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        publishNotification(state)
        return START_NOT_STICKY
    }

    private fun publishNotification(state: SoundscapeState) {
        val title = formatActiveMixTitle(state)
        val content = if (state.sleepTimerRemainingMs > 0L) {
            val totalSec = ((state.sleepTimerRemainingMs + 999L) / 1000L).coerceAtLeast(0L)
            val min = totalSec / 60L
            val sec = totalSec % 60L
            "${getString(R.string.soundscape_playing)} · ${String.format(Locale.US, "%d:%02d", min, sec)}"
        } else {
            getString(R.string.soundscape_playing)
        }
        if (title == lastTitle && content == lastContent) return
        lastTitle = title
        lastContent = content

        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.desk_type_soundscape),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
            )
        }

        val openIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            NOTIFICATION_ID + 1,
            Intent(this, SoundscapePlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(state.preset.iconResId)
            .setContentTitle(title)
            .setContentText(content)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_pause, getString(R.string.soundscape_pause), stopIntent)
            .build()

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
        )
    }

    private fun formatActiveMixTitle(state: SoundscapeState): String {
        val active = state.activePresets.ifEmpty { setOf(state.preset) }
        return if (active.size == 1) {
            getString(active.first().titleResId)
        } else {
            val ordered = SoundscapePreset.entries.filter { it in active }
            if (ordered.size == 2) {
                "${getString(ordered[0].titleResId)} + ${getString(ordered[1].titleResId)}"
            } else {
                "${getString(ordered[0].titleResId)} + ${ordered.size - 1}"
            }
        }
    }

    private fun stopForegroundAndSelf() {
        ServiceCompat.stopForeground(this, STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        SoundscapeEngine.removeListener(engineListener)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
