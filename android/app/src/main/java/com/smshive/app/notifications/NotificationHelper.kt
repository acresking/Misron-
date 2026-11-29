package com.smshive.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.smshive.app.R
import com.smshive.app.ui.MainActivity

object NotificationHelper {
    private const val CHANNEL_MESSAGES = "sms_messages"
    private const val CHANNEL_OTP = "sms_otp"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val msgChannel = NotificationChannel(
                CHANNEL_MESSAGES,
                context.getString(R.string.messages_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            val otpChannel = NotificationChannel(
                CHANNEL_OTP,
                context.getString(R.string.otp_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(msgChannel)
            nm.createNotificationChannel(otpChannel)
        }
    }

    fun showIncomingMessage(
        context: Context,
        threadId: Long,
        senderTitle: String,
        body: String,
        otpCode: String?,
        isVaulted: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!isVaulted && threadId > 0) {
                putExtra("open_thread_id", threadId)
            }
        }
        val openPi = PendingIntent.getActivity(
            context,
            threadId.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayTitle = if (isVaulted) "הודעה פרטית חדשה" else senderTitle
        val displayBody = if (isVaulted) "הודעה מוסתרת בכספת הנעולה" else body
        val channelId = if (otpCode != null && !isVaulted) CHANNEL_OTP else CHANNEL_MESSAGES

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayBody))
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (otpCode != null && !isVaulted) {
            val copyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_COPY_OTP
                putExtra(NotificationActionReceiver.EXTRA_OTP, otpCode)
                putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, threadId.toInt())
            }
            val copyPi = PendingIntent.getBroadcast(
                context,
                threadId.toInt() + 50000,
                copyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_menu_save,
                "העתק קוד: $otpCode",
                copyPi
            )
        }

        if (!isVaulted && threadId > 0) {
            val markReadIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_MARK_READ
                putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
                putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, threadId.toInt())
            }
            val markReadPi = PendingIntent.getBroadcast(
                context,
                threadId.toInt() + 60000,
                markReadIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_menu_view,
                "סמן כנקרא",
                markReadPi
            )
        }

        NotificationManagerCompat.from(context).notify(threadId.toInt(), builder.build())
    }
}
