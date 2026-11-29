package com.smshive.app.telephony

import android.Manifest
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.smshive.app.data.db.AppDatabase
import com.smshive.app.data.db.ThreadMetaEntity
import com.smshive.app.data.model.ChatMessage
import com.smshive.app.data.model.MessageStatus
import com.smshive.app.data.model.ThreadSummary
import com.smshive.app.smart.OtpDetector
import com.smshive.app.smart.SpamDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SmsRepository(
    private val context: Context,
    private val db: AppDatabase
) {
    private val contactCache = mutableMapOf<String, String?>()

    fun hasSmsPermissions(): Boolean {
        val required = listOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS
        )
        return required.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isDefaultSmsApp(): Boolean {
        return runCatching {
            Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
        }.getOrDefault(false)
    }

    suspend fun loadThreads(
        detectOtp: Boolean = true,
        spamShieldEnabled: Boolean = true
    ): List<ThreadSummary> = withContext(Dispatchers.IO) {
        if (!hasSmsPermissions()) return@withContext emptyList()

        val metaMap = runCatching {
            // Preload all metadata? We query per-thread safely below
            mutableMapOf<Long, ThreadMetaEntity>()
        }.getOrDefault(mutableMapOf())

        val spamRules = runCatching { db.spamRuleDao().getAll() }.getOrDefault(emptyList())
        val threads = linkedMapOf<Long, ThreadSummary>()
        val unreadCounts = mutableMapOf<Long, Int>()

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.READ,
            Telephony.Sms.SUBSCRIPTION_ID
        )

        val cursor = runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )
        }.getOrNull()

        cursor?.use { c ->
            val idxThread = c.getColumnIndex(Telephony.Sms.THREAD_ID)
            val idxAddr = c.getColumnIndex(Telephony.Sms.ADDRESS)
            val idxBody = c.getColumnIndex(Telephony.Sms.BODY)
            val idxDate = c.getColumnIndex(Telephony.Sms.DATE)
            val idxType = c.getColumnIndex(Telephony.Sms.TYPE)
            val idxRead = c.getColumnIndex(Telephony.Sms.READ)
            val idxSub = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)

            if (idxThread < 0 || idxDate < 0) return@use

            while (c.moveToNext()) {
                val threadId = runCatching { c.getLong(idxThread) }.getOrDefault(-1L)
                if (threadId <= 0L) continue

                val address = if (idxAddr >= 0) c.getString(idxAddr).orEmpty() else ""
                val body = if (idxBody >= 0) c.getString(idxBody).orEmpty() else ""
                val date = runCatching { c.getLong(idxDate) }.getOrDefault(0L)
                val type = if (idxType >= 0) c.getInt(idxType) else Telephony.Sms.MESSAGE_TYPE_INBOX
                val read = if (idxRead >= 0) c.getInt(idxRead) == 1 else true
                val subId = if (idxSub >= 0) c.getInt(idxSub) else -1

                if (!read && type == Telephony.Sms.MESSAGE_TYPE_INBOX) {
                    unreadCounts[threadId] = (unreadCounts[threadId] ?: 0) + 1
                }

                if (!threads.containsKey(threadId)) {
                    val meta = metaMap[threadId] ?: runCatching {
                        db.threadMetaDao().getById(threadId)
                    }.getOrNull()?.also { metaMap[threadId] = it }

                    val contactName = resolveContactName(address)
                    val isKnown = !contactName.isNullOrBlank()
                    val isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX
                    val otp = if (detectOtp && isIncoming) OtpDetector.extractOtp(body) else null
                    val autoSpam = if (spamShieldEnabled && isIncoming && meta?.isNotSpam != true) {
                        SpamDetector.evaluate(address, body, spamRules, isKnownContact = isKnown).isSpam
                    } else false

                    threads[threadId] = ThreadSummary(
                        threadId = threadId,
                        address = address.ifBlank { "לא ידוע" },
                        contactName = contactName,
                        snippet = body,
                        timestamp = date,
                        unreadCount = 0,
                        subscriptionId = subId,
                        isPinned = meta?.isPinned ?: false,
                        isArchived = meta?.isArchived ?: false,
                        isMuted = meta?.isMuted ?: false,
                        isVaulted = meta?.isVaulted ?: false,
                        isBlocked = meta?.isBlocked ?: false,
                        isSpam = when {
                            meta?.isNotSpam == true -> false
                            meta?.isSpam == true -> true
                            else -> autoSpam
                        },
                        preferredSubId = meta?.preferredSubId,
                        detectedOtp = otp
                    )
                }
            }
        }

        threads.values.map { t ->
            t.copy(unreadCount = unreadCounts[t.threadId] ?: 0)
        }.sortedWith(
            compareByDescending<ThreadSummary> { it.isPinned }
                .thenByDescending { it.timestamp }
        )
    }

    suspend fun loadMessages(
        threadId: Long,
        detectOtp: Boolean = true,
        spamShieldEnabled: Boolean = true
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        if (!hasSmsPermissions() || threadId <= 0L) return@withContext emptyList()

        val spamRules = runCatching { db.spamRuleDao().getAll() }.getOrDefault(emptyList())
        val messages = mutableListOf<ChatMessage>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.STATUS,
            Telephony.Sms.SUBSCRIPTION_ID
        )

        val cursor = runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString()),
                "${Telephony.Sms.DATE} ASC"
            )
        }.getOrNull() ?: return@withContext emptyList()

        cursor.use { c ->
            val idxId = c.getColumnIndex(Telephony.Sms._ID)
            val idxAddr = c.getColumnIndex(Telephony.Sms.ADDRESS)
            val idxBody = c.getColumnIndex(Telephony.Sms.BODY)
            val idxDate = c.getColumnIndex(Telephony.Sms.DATE)
            val idxType = c.getColumnIndex(Telephony.Sms.TYPE)
            val idxStatus = c.getColumnIndex(Telephony.Sms.STATUS)
            val idxSub = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)

            if (idxId < 0 || idxDate < 0) return@use

            while (c.moveToNext()) {
                val id = c.getLong(idxId)
                val address = if (idxAddr >= 0) c.getString(idxAddr).orEmpty() else ""
                val body = if (idxBody >= 0) c.getString(idxBody).orEmpty() else ""
                val date = c.getLong(idxDate)
                val type = if (idxType >= 0) c.getInt(idxType) else Telephony.Sms.MESSAGE_TYPE_INBOX
                val rawStatus = if (idxStatus >= 0) c.getInt(idxStatus) else 0
                val subId = if (idxSub >= 0) c.getInt(idxSub) else -1
                val isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX

                val status = when {
                    isIncoming -> MessageStatus.RECEIVED
                    type == Telephony.Sms.MESSAGE_TYPE_FAILED -> MessageStatus.FAILED
                    type == Telephony.Sms.MESSAGE_TYPE_QUEUED || type == Telephony.Sms.MESSAGE_TYPE_OUTBOX -> MessageStatus.SENDING
                    rawStatus == Telephony.Sms.STATUS_COMPLETE -> MessageStatus.DELIVERED
                    else -> MessageStatus.SENT
                }

                val otp = if (detectOtp && isIncoming) OtpDetector.extractOtp(body) else null
                val meta = runCatching { db.threadMetaDao().getById(threadId) }.getOrNull()
                val isKnown = !resolveContactName(address).isNullOrBlank()
                val spamVerdict = if (spamShieldEnabled && isIncoming && meta?.isNotSpam != true) {
                    SpamDetector.evaluate(address, body, spamRules, isKnownContact = isKnown)
                } else null

                messages += ChatMessage(
                    id = id,
                    threadId = threadId,
                    address = address,
                    body = body,
                    timestamp = date,
                    isIncoming = isIncoming,
                    status = status,
                    subscriptionId = subId,
                    detectedOtp = otp,
                    isSpam = spamVerdict?.isSpam == true,
                    spamReason = spamVerdict?.reason
                )
            }
        }
        messages
    }

    suspend fun markAllRead() = withContext(Dispatchers.IO) {
        if (!isDefaultSmsApp()) return@withContext
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                values,
                "${Telephony.Sms.READ} = 0",
                null
            )
        }
    }

    suspend fun loadContacts(): List<com.smshive.app.data.model.DeviceContact> = withContext(Dispatchers.IO) {
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return@withContext emptyList()

        val result = linkedMapOf<String, com.smshive.app.data.model.DeviceContact>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { c ->
                val idxName = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val idxNum = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (idxName < 0 || idxNum < 0) return@use
                while (c.moveToNext()) {
                    val name = c.getString(idxName).orEmpty().trim()
                    val num = c.getString(idxNum).orEmpty().trim()
                    if (num.isNotBlank() && !result.containsKey(num)) {
                        result[num] = com.smshive.app.data.model.DeviceContact(
                            name = name.ifBlank { num },
                            phoneNumber = num
                        )
                    }
                }
            }
        }
        result.values.toList()
    }

    suspend fun markThreadRead(threadId: Long) = withContext(Dispatchers.IO) {
        if (!isDefaultSmsApp() || threadId <= 0L) return@withContext
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                values,
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString())
            )
        }
    }

    suspend fun deleteThread(threadId: Long) = withContext(Dispatchers.IO) {
        if (!isDefaultSmsApp() || threadId <= 0L) return@withContext
        runCatching {
            context.contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            )
        }
    }

    suspend fun deleteMessage(messageId: Long) = withContext(Dispatchers.IO) {
        if (!isDefaultSmsApp()) return@withContext
        runCatching {
            context.contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms._ID} = ?",
                arrayOf(messageId.toString())
            )
        }
    }

    fun getOrCreateThreadId(address: String): Long {
        if (address.isBlank()) return -1L
        return runCatching {
            Telephony.Threads.getOrCreateThreadId(context, address)
        }.getOrDefault(-1L)
    }

    suspend fun sendSms(
        address: String,
        body: String,
        subscriptionId: Int = SubscriptionManager.getDefaultSmsSubscriptionId()
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasSmsPermissions()) { "אין הרשאת שליחת SMS" }
            val effectiveSubId = if (subscriptionId > 0) {
                subscriptionId
            } else {
                SubscriptionManager.getDefaultSmsSubscriptionId()
            }

            val smsManager = getSmsManager(effectiveSubId)
            val threadId = getOrCreateThreadId(address)
            val now = System.currentTimeMillis()

            var insertedUri: Uri? = null
            if (isDefaultSmsApp()) {
                val values = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, address)
                    put(Telephony.Sms.BODY, body)
                    put(Telephony.Sms.DATE, now)
                    put(Telephony.Sms.READ, 1)
                    put(Telephony.Sms.SEEN, 1)
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                    if (effectiveSubId > 0) put(Telephony.Sms.SUBSCRIPTION_ID, effectiveSubId)
                }
                insertedUri = runCatching {
                    context.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, values)
                }.getOrNull()
            }

            val messageUriStr = insertedUri?.toString().orEmpty()
            val parts = smsManager.divideMessage(body)

            if (parts.size <= 1) {
                val sentPi = createStatusIntent(SmsStatusReceiver.ACTION_SENT, messageUriStr, 1001)
                val deliveredPi = createStatusIntent(SmsStatusReceiver.ACTION_DELIVERED, messageUriStr, 2001)
                smsManager.sendTextMessage(address, null, body, sentPi, deliveredPi)
            } else {
                val sentIntents = ArrayList<PendingIntent>(parts.size)
                val deliveredIntents = ArrayList<PendingIntent>(parts.size)
                parts.indices.forEach { i ->
                    sentIntents.add(createStatusIntent(SmsStatusReceiver.ACTION_SENT, messageUriStr, 1000 + i))
                    deliveredIntents.add(createStatusIntent(SmsStatusReceiver.ACTION_DELIVERED, messageUriStr, 2000 + i))
                }
                smsManager.sendMultipartTextMessage(address, null, parts, sentIntents, deliveredIntents)
            }

            threadId
        }
    }

    private fun getSmsManager(subscriptionId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (subscriptionId > 0) base.createForSubscriptionId(subscriptionId) else base
        } else {
            @Suppress("DEPRECATION")
            if (subscriptionId > 0) SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
            else SmsManager.getDefault()
        }
    }

    private fun createStatusIntent(action: String, uriStr: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, SmsStatusReceiver::class.java).apply {
            this.action = action
            putExtra(SmsStatusReceiver.EXTRA_MESSAGE_URI, uriStr)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode + (System.currentTimeMillis() % 10000).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun resolveContactName(address: String): String? {
        if (address.isBlank()) return null
        if (contactCache.containsKey(address)) return contactCache[address]

        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return null

        val name = runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(address)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()

        contactCache[address] = name
        return name
    }

    suspend fun insertIncomingSms(
        address: String,
        body: String,
        timestamp: Long,
        subscriptionId: Int
    ): Long = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, timestamp)
            put(Telephony.Sms.DATE_SENT, timestamp)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            if (subscriptionId > 0) put(Telephony.Sms.SUBSCRIPTION_ID, subscriptionId)
        }
        runCatching {
            context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        }.getOrNull()
        getOrCreateThreadId(address)
    }
}
