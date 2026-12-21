package com.actionsummary.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.actionsummary.app.ActionSummaryApp
import com.actionsummary.app.worker.DigestScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as? ActionSummaryApp
        if (app == null) {
            pendingResult.finish()
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.container.settingsStore.current()
                DigestScheduler.scheduleNextAlarm(context, settings.digestHour, settings.digestMinute)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
