package com.smshive.app.telephony

import com.smshive.app.data.model.SmsReactions
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import com.smshive.app.SmsHiveApp
import com.smshive.app.notifications.NotificationHelper
import com.smshive.app.smart.OtpDetector
import com.smshive.app.smart.SpamDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val pendingResult = goAsync()
        val app = context.applicationContext as SmsHiveApp
        val subId = intent.getIntExtra(
            "subscription",
            SubscriptionManager.getDefaultSmsSubscriptionId()
        )

        val grouped = messages.groupBy { it.displayOriginatingAddress.orEmpty() }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.prefs.settings.first()
                val spamRules = app.db.spamRuleDao().getAll()

                for ((address, parts) in grouped) {
                    val body = parts.joinToString("") { it.displayMessageBody.orEmpty() }
                    val timestamp = parts.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
                    val threadId = app.smsRepository.insertIncomingSms(address, body, timestamp, subId)
                    val meta = app.db.threadMetaDao().getById(threadId)

                    val otp = if (settings.otpAutoDetect) OtpDetector.extractOtp(body) else null
                    if (otp != null) com.smshive.app.smart.OtpCache.update(otp, address)
                    val spamVerdict = if (settings.spamShieldEnabled) {
                        SpamDetector.evaluate(address, body, spamRules)
                    } else null

                    val isBlocked = meta?.isBlocked == true
                    val isSpam = meta?.isSpam == true || spamVerdict?.isSpam == true
                    val isMuted = meta?.isMuted == true
                    val isVaulted = meta?.isVaulted == true

                    if (otp != null && settings.otpAutoCopy && !isBlocked && !isSpam) {
                        runCatching {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                        }
                    }

                    if (!isBlocked && !isSpam && !isMuted) {
                        val title = app.smsRepository.resolveContactName(address) ?: address
                        NotificationHelper.showIncomingMessage(
                            context = context,
                            threadId = threadId,
                            senderTitle = title,
                            body = SmsReactions.preview(body),
                            otpCode = otp,
                            isVaulted = isVaulted
                        )
                    }

                    // Forward to Hive Server if enabled
                    app.hiveSyncManager.publishSmsEvent(
                        eventType = "sms.incoming",
                        address = address,
                        body = body,
                        timestamp = timestamp,
                        subscriptionId = subId,
                        otpCode = otp,
                        isSpam = isSpam
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
