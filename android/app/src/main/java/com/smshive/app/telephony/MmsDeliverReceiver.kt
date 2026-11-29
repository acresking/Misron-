package com.smshive.app.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.smshive.app.SmsHiveApp
import com.smshive.app.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return

        val pending = goAsync()
        val app = context.applicationContext as SmsHiveApp
        val pduData = intent.getByteArrayExtra("data")
        val subId = intent.getIntExtra("subscription", -1)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Notify user of incoming MMS & forward metadata event to Hive server
                NotificationHelper.showIncomingMessage(
                    context = context,
                    threadId = -1L,
                    senderTitle = "הודעת MMS חדשה",
                    body = "התקבלה הודעת מולטימדיה (${pduData?.size ?: 0} bytes)",
                    otpCode = null,
                    isVaulted = false
                )
                app.hiveSyncManager.publishSmsEvent(
                    eventType = "mms.incoming",
                    address = "MMS",
                    body = "[MMS WAP Push: ${pduData?.size ?: 0} bytes]",
                    timestamp = System.currentTimeMillis(),
                    subscriptionId = subId
                )
            } finally {
                pending.finish()
            }
        }
    }
}
