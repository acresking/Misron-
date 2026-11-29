package com.smshive.app.notifications

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.smshive.app.SmsHiveApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        when (intent.action) {
            ACTION_COPY_OTP -> {
                val otp = intent.getStringExtra(EXTRA_OTP).orEmpty()
                if (otp.isNotBlank()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                    Toast.makeText(context, "קוד $otp הועתק", Toast.LENGTH_SHORT).show()
                }
                if (notifId >= 0) {
                    NotificationManagerCompat.from(context).cancel(notifId)
                }
            }

            ACTION_MARK_READ -> {
                val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
                if (threadId != 0L) {
                    val pendingResult = goAsync()
                    val app = context.applicationContext as SmsHiveApp
                    CoroutineScope(Dispatchers.IO).launch {
                        app.smsRepository.markThreadRead(threadId)
                        if (notifId >= 0) {
                            NotificationManagerCompat.from(context).cancel(notifId)
                        }
                        pendingResult.finish()
                    }
                }
            }

            ACTION_INLINE_REPLY -> {
                val replyText = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(KEY_TEXT_REPLY)?.toString().orEmpty().trim()
                val address = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
                val threadId = intent.getLongExtra(EXTRA_THREAD_ID, 0L)
                if (replyText.isNotBlank() && address.isNotBlank()) {
                    val pendingResult = goAsync()
                    val app = context.applicationContext as SmsHiveApp
                    CoroutineScope(Dispatchers.IO).launch {
                        app.smsRepository.sendSms(address, replyText)
                        if (threadId != 0L) app.smsRepository.markThreadRead(threadId)
                        if (notifId >= 0) NotificationManagerCompat.from(context).cancel(notifId)
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_COPY_OTP = "com.smshive.app.ACTION_COPY_OTP"
        const val ACTION_MARK_READ = "com.smshive.app.ACTION_MARK_READ"
        const val ACTION_INLINE_REPLY = "com.smshive.app.ACTION_INLINE_REPLY"
        const val KEY_TEXT_REPLY = "key_text_reply"
        const val EXTRA_OTP = "extra_otp"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
