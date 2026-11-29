package com.smshive.app.telephony

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val uriStr = intent.getStringExtra(EXTRA_MESSAGE_URI).orEmpty()
        if (uriStr.isBlank()) return
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_SENT -> {
                        val values = ContentValues()
                        if (resultCode == Activity.RESULT_OK) {
                            values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                        } else {
                            values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
                        }
                        runCatching { context.contentResolver.update(uri, values, null, null) }
                    }

                    ACTION_DELIVERED -> {
                        if (resultCode == Activity.RESULT_OK) {
                            val values = ContentValues().apply {
                                put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_COMPLETE)
                            }
                            runCatching { context.contentResolver.update(uri, values, null, null) }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SENT = "com.smshive.app.SMS_SENT"
        const val ACTION_DELIVERED = "com.smshive.app.SMS_DELIVERED"
        const val EXTRA_MESSAGE_URI = "extra_message_uri"
    }
}
