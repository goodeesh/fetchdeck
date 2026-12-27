package com.goodeesh.fetchdeck.scheduler

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.goodeesh.fetchdeck.MainActivity
import com.goodeesh.fetchdeck.R

object NotificationHelper {
    const val CHANNEL_ACTIVE = "fetchdeck_active"
    const val CHANNEL_DONE = "fetchdeck_done"
    const val NOTIF_ID_ACTIVE = 1001

    const val ACTION_PAUSE_ALL = "com.goodeesh.fetchdeck.ACTION_PAUSE_ALL"
    const val ACTION_RESUME_ALL = "com.goodeesh.fetchdeck.ACTION_RESUME_ALL"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val active = NotificationChannel(
            CHANNEL_ACTIVE,
            "Active downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Live progress and controls for ongoing FetchDeck transfers"
            setShowBadge(false)
        }
        val done = NotificationChannel(
            CHANNEL_DONE,
            "Completed downloads",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Alerts when downloads finish or fail"
        }
        nm.createNotificationChannel(active)
        nm.createNotificationChannel(done)
    }

    fun buildActiveNotification(
        context: Context,
        title: String,
        progressPercent: Int,
    ): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val pausePi = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, ActionReceiver::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_stat_fetchdeck)
            .setContentTitle(title)
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, progressPercent.coerceAtLeast(0), progressPercent < 0)
            .addAction(0, "Pause all", pausePi)
            .build()
    }

    fun updateActive(context: Context, title: String, progressPercent: Int) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIF_ID_ACTIVE, buildActiveNotification(context, title, progressPercent))
    }

    fun cancelActive(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(NOTIF_ID_ACTIVE)
    }

    fun postCompleted(context: Context, fileName: String, downloadId: String) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val openPi = PendingIntent.getActivity(
            context,
            downloadId.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_fetchdeck)
            .setContentTitle("Completed")
            .setContentText(fileName)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        nm.notify(downloadId.hashCode(), notif)
    }

    fun postFailed(context: Context, fileName: String, reason: String, downloadId: String) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_fetchdeck)
            .setContentTitle("Download failed: $fileName")
            .setContentText(reason)
            .setAutoCancel(true)
            .build()
        nm.notify(downloadId.hashCode(), notif)
    }
}
