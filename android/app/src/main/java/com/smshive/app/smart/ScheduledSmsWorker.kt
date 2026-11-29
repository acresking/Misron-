package com.smshive.app.smart

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smshive.app.SmsHiveApp
import java.util.concurrent.TimeUnit

class ScheduledSmsWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as SmsHiveApp
        val now = System.currentTimeMillis()
        val due = app.db.scheduledMessageDao().getDueMessages(now)

        for (item in due) {
            val res = app.smsRepository.sendSms(
                address = item.address,
                body = item.body,
                subscriptionId = item.subscriptionId
            )
            if (res.isSuccess) {
                app.db.scheduledMessageDao().updateStatus(item.id, "SENT")
                app.hiveSyncManager.publishSmsEvent(
                    eventType = "sms.outgoing",
                    address = item.address,
                    body = item.body,
                    timestamp = System.currentTimeMillis(),
                    subscriptionId = item.subscriptionId
                )
            } else {
                app.db.scheduledMessageDao().updateStatus(item.id, "FAILED")
            }
        }
        return Result.success()
    }

    companion object {
        fun scheduleAt(context: Context, scheduledId: Long, triggerAtMillis: Long) {
            val delayMs = (triggerAtMillis - System.currentTimeMillis()).coerceAtLeast(1_000L)
            val req = OneTimeWorkRequestBuilder<ScheduledSmsWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setInputData(Data.Builder().putLong("scheduled_id", scheduledId).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "scheduled_sms_$scheduledId",
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
