package com.goodeesh.fetchdeck.scheduler

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import com.goodeesh.fetchdeck.engine.DownloadCoordinator

/**
 * Android 14+ User-Initiated Data Transfer (UIDT) JobService.
 * Attaches the mandatory transfer notification via setNotification() and
 * persists offsets / torrent resume data cleanly on onStopJob().
 */
class TransferJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val coordinator = DownloadCoordinator.get(applicationContext)
        val (title, progress) = coordinator.buildCurrentNotificationSummary()
        val notif = NotificationHelper.buildActiveNotification(applicationContext, title, progress)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            setNotification(
                params,
                NotificationHelper.NOTIF_ID_ACTIVE,
                notif,
                JobService.JOB_END_NOTIFICATION_POLICY_REMOVE,
            )
        }

        if (!coordinator.hasActiveWork()) {
            jobFinished(params, false)
            return false
        }

        coordinator.addOnIdleListener {
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val coordinator = DownloadCoordinator.get(applicationContext)
        coordinator.pauseAllForSystemStop()
        return false
    }
}
