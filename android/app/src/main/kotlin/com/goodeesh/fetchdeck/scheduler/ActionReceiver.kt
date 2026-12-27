package com.goodeesh.fetchdeck.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.goodeesh.fetchdeck.engine.DownloadCoordinator

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val coordinator = DownloadCoordinator.get(context)
        when (intent.action) {
            NotificationHelper.ACTION_PAUSE_ALL -> coordinator.pauseAll()
            NotificationHelper.ACTION_RESUME_ALL -> coordinator.resumeAll()
        }
    }
}
