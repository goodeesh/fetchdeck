package com.goodeesh.fetchdeck.scheduler

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Version-split transfer scheduler:
 * - Android 14+ (API 34+): User-Initiated Data Transfer (UIDT) JobScheduler job
 *   to avoid Android 15/16's 6-hour dataSync foreground service limit.
 * - Android 10–13 (API 29–33): dataSync ForegroundService.
 */
object TransferScheduler {
    const val JOB_ID = 4201

    fun ensureRunning(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            val info = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, TransferJobService::class.java),
            )
                .setUserInitiated(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build()
            val result = runCatching { js.schedule(info) }.getOrElse { e ->
                Log.w("FetchDeck", "UIDT schedule failed, falling back to FGS", e)
                JobScheduler.RESULT_FAILURE
            }
            if (result != JobScheduler.RESULT_SUCCESS) {
                startLegacyFgs(context)
            }
        } else {
            startLegacyFgs(context)
        }
    }

    private fun startLegacyFgs(context: Context) {
        runCatching {
            val intent = Intent(context, TransferForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }.onFailure {
            Log.w("FetchDeck", "Could not start TransferForegroundService", it)
        }
    }

    fun stop(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
            }
        }
        runCatching {
            context.stopService(Intent(context, TransferForegroundService::class.java))
        }
        NotificationHelper.cancelActive(context)
    }
}
