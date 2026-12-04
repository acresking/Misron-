package com.smshive.app.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val bytes = intent.getByteArrayExtra("data") ?: return
        val subscription = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            intent.getIntExtra("subscription", SubscriptionManager.getDefaultSmsSubscriptionId())
        )
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                MmsTransport(context).downloadNotification(bytes, subscription)
            } catch (error: Exception) {
                Log.w("MisronMms", "Could not request carrier MMS download", error)
            } finally {
                pending.finish()
            }
        }
    }
}
