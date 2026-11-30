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

/**
 * Fires notifications when Misron is NOT the system default SMS app.
 * When Misron IS the default SMS app, SmsDeliverReceiver handles everything.
 */
class SmsReceivedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = context.applicationContext as SmsHiveApp
        if (app.smsRepository.isDefaultSmsApp()) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val pendingResult = goAsync()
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
                    val threadId = app.smsRepository.getOrCreateThreadId(address)
                    val meta = app.db.threadMetaDao().getById(threadId)
                    val contactName = app.smsRepository.resolveContactName(address)

                    val otp = if (settings.otpAutoDetect) OtpDetector.extractOtp(body) else null
                    if (otp != null) com.smshive.app.smart.OtpCache.update(otp, address)
                    val spamVerdict = if (settings.spamShieldEnabled && meta?.isNotSpam != true) {
                        SpamDetector.evaluate(address, body, spamRules, isKnownContact = !contactName.isNullOrBlank())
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
                        NotificationHelper.showIncomingMessage(
                            context = context,
                            threadId = threadId,
                            senderTitle = contactName ?: address,
                            body = SmsReactions.preview(body),
                            otpCode = otp,
                            isVaulted = isVaulted
                        )
                    }

                    app.hiveSyncManager.publishSmsEvent(
                        eventType = "sms.incoming",
                        address = address,
                        body = body,
                        timestamp = System.currentTimeMillis(),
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
