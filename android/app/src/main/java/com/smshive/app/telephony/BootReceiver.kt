package com.smshive.app.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.smshive.app.SmsHiveApp
import com.smshive.app.hive.HiveSyncService
import com.smshive.app.smart.ScheduledSmsWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val pending = goAsync()
        val app = context.applicationContext as SmsHiveApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.prefs.settings.first()
                if (settings.hiveEnabled && settings.serverUrl.isNotBlank()) {
                    HiveSyncService.start(context)
                }
                val scheduled = app.db.scheduledMessageDao().getAllPending()
                for (item in scheduled) {
                    ScheduledSmsWorker.scheduleAt(context, item.id, item.scheduledAt)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
