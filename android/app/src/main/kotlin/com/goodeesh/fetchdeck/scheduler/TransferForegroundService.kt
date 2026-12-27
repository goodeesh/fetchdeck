package com.goodeesh.fetchdeck.scheduler

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.goodeesh.fetchdeck.engine.DownloadCoordinator

/**
 * Legacy dataSync ForegroundService for API 29–33 (and fallback path).
 * Implements onTimeout() for Android 15+ safety so it never crashes.
 */
class TransferForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val coordinator = DownloadCoordinator.get(applicationContext)
        val (title, progress) = coordinator.buildCurrentNotificationSummary()
        val notif = NotificationHelper.buildActiveNotification(applicationContext, title, progress)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.NOTIF_ID_ACTIVE,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NotificationHelper.NOTIF_ID_ACTIVE, notif)
        }

        coordinator.addOnIdleListener {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        if (!coordinator.hasActiveWork()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        DownloadCoordinator.get(applicationContext).pauseAllForSystemStop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }
}
