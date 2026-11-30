package com.smshive.app.telephony

import com.smshive.app.data.model.SmsReactions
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
import com.smshive.app.data.db.LocalMessageEntity
import com.smshive.app.data.db.ThreadMetaEntity
import com.smshive.app.data.model.ChatMessage
import com.smshive.app.data.model.DeviceContact
import com.smshive.app.data.model.MessageStatus
import com.smshive.app.data.model.ThreadSummary
import com.smshive.app.smart.OtpDetector
import com.smshive.app.smart.SpamDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

class SmsRepository(
    private val context: Context,
    private val db: AppDatabase
) {
    private val contactNameCache = mutableMapOf<String, String?>()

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

    private fun normalizePhoneKey(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length >= 9) digits.takeLast(9) else raw.trim().lowercase()
    }

    private fun buildContactLookupMap(): Map<String, Pair<String, String?>> {
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return emptyMap()

        val map = HashMap<String, Pair<String, String?>>(256)
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
                ),
                null,
                null,
                null
            )?.use { c ->
                val idxName = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val idxNum = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val idxPhoto = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
                if (idxName < 0 || idxNum < 0) return@use
                while (c.moveToNext()) {
                    val name = c.getString(idxName).orEmpty().trim()
                    val num = c.getString(idxNum).orEmpty().trim()
                    val photo = if (idxPhoto >= 0) c.getString(idxPhoto) else null
                    if (name.isNotBlank() && num.isNotBlank()) {
                        val key = normalizePhoneKey(num)
                        if (!map.containsKey(key)) {
                            map[key] = name to photo
                        }
                    }
                }
            }
        }
        return map
    }

    /**
     * Fast thread loader: preloads metadata & contacts in 2 single queries,
     * and optionally caps the SMS scan count for instant (<150ms) first paint.
     */
    suspend fun loadThreads(
        detectOtp: Boolean = true,
        spamShieldEnabled: Boolean = true,
        maxRowsToScan: Int = Int.MAX_VALUE
    ): List<ThreadSummary> = withContext(Dispatchers.IO) {
        if (!hasSmsPermissions()) return@withContext emptyList()

        val metaMap = runCatching {
            db.threadMetaDao().getAll().associateBy { it.threadId }
        }.getOrDefault(emptyMap())
        val spamRules = runCatching { db.spamRuleDao().getAll() }.getOrDefault(emptyList())
        val contactsMap = buildContactLookupMap()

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

            var scanned = 0
            while (c.moveToNext()) {
                if (scanned >= maxRowsToScan) break
                scanned++
                val rawThreadId = runCatching { c.getLong(idxThread) }.getOrDefault(0L)
                val address = if (idxAddr >= 0) c.getString(idxAddr).orEmpty() else ""
                val threadId = if (rawThreadId != 0L) rawThreadId else fallbackThreadId(address)
                if (threadId == 0L) continue

                val body = if (idxBody >= 0) c.getString(idxBody).orEmpty() else ""
                val date = runCatching { c.getLong(idxDate) }.getOrDefault(0L)
                val type = if (idxType >= 0) c.getInt(idxType) else Telephony.Sms.MESSAGE_TYPE_INBOX
                val read = if (idxRead >= 0) c.getInt(idxRead) == 1 else true
                val subId = if (idxSub >= 0) c.getInt(idxSub) else -1

                val meta = metaMap[threadId]
                if (!read && type == Telephony.Sms.MESSAGE_TYPE_INBOX && date > (meta?.lastReadAt ?: 0L)) {
                    unreadCounts[threadId] = (unreadCounts[threadId] ?: 0) + 1
                }

                if (!threads.containsKey(threadId)) {
                    val contactPair = contactsMap[normalizePhoneKey(address)]
                    val contactName = contactPair?.first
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
                        snippet = SmsReactions.preview(body),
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
                        isTrashed = meta?.isTrashed ?: false,
                        preferredSubId = meta?.preferredSubId,
                        detectedOtp = otp
                    )
                }
            }
        }

        // Merge MMS threads so MMS-only or latest-MMS incoming threads appear
        val mmsCursor = runCatching {
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                arrayOf(
                    Telephony.Mms._ID,
                    Telephony.Mms.THREAD_ID,
                    Telephony.Mms.DATE,
                    Telephony.Mms.MESSAGE_BOX,
                    Telephony.Mms.READ,
                    Telephony.Mms.SUBSCRIPTION_ID
                ),
                null,
                null,
                "${Telephony.Mms.DATE} DESC"
            )
        }.getOrNull()

        mmsCursor?.use { mc ->
            val idxId = mc.getColumnIndex(Telephony.Mms._ID)
            val idxThread = mc.getColumnIndex(Telephony.Mms.THREAD_ID)
            val idxDate = mc.getColumnIndex(Telephony.Mms.DATE)
            val idxBox = mc.getColumnIndex(Telephony.Mms.MESSAGE_BOX)
            val idxRead = mc.getColumnIndex(Telephony.Mms.READ)
            val idxSub = mc.getColumnIndex(Telephony.Mms.SUBSCRIPTION_ID)
            var mmsScanned = 0
            if (idxId >= 0 && idxThread >= 0 && idxDate >= 0) {
                while (mc.moveToNext()) {
                    if (mmsScanned >= maxRowsToScan) break
                    mmsScanned++
                    val mmsId = mc.getLong(idxId)
                    val tid = mc.getLong(idxThread)
                    if (tid <= 0L) continue
                    val rawDate = mc.getLong(idxDate)
                    val dateMs = if (rawDate < 1_000_000_000_000L) rawDate * 1000L else rawDate
                    val box = if (idxBox >= 0) mc.getInt(idxBox) else Telephony.Mms.MESSAGE_BOX_INBOX
                    val read = if (idxRead >= 0) mc.getInt(idxRead) == 1 else true
                    val subId = if (idxSub >= 0) mc.getInt(idxSub) else -1
                    val meta = metaMap[tid]

                    if (!read && box == Telephony.Mms.MESSAGE_BOX_INBOX && dateMs > (meta?.lastReadAt ?: 0L)) {
                        unreadCounts[tid] = (unreadCounts[tid] ?: 0) + 1
                    }

                    val existing = threads[tid]
                    if (existing == null || dateMs > existing.timestamp) {
                        val addr = meta?.groupMembers?.takeIf { meta.isGroup && it.isNotBlank() }
                            ?: readMmsAddress(mmsId).ifBlank { existing?.address ?: "MMS" }
                        val (mmsText, mediaUri, _) = readMmsParts(mmsId)
                        val snippet = mmsText.ifBlank { if (mediaUri != null) "📎 הודעת מולטימדיה" else "הודעת MMS" }
                        val contactName = contactsMap[normalizePhoneKey(addr)]?.first ?: existing?.contactName
                        threads[tid] = ThreadSummary(
                            threadId = tid,
                            address = addr,
                            contactName = if (meta?.isGroup == true && meta.groupTitle.isNotBlank()) meta.groupTitle else contactName,
                            snippet = snippet,
                            timestamp = dateMs,
                            unreadCount = existing?.unreadCount ?: 0,
                            subscriptionId = subId,
                            isPinned = meta?.isPinned ?: false,
                            isArchived = meta?.isArchived ?: false,
                            isMuted = meta?.isMuted ?: false,
                            isVaulted = meta?.isVaulted ?: false,
                            isBlocked = meta?.isBlocked ?: false,
                            isSpam = meta?.isSpam ?: false,
                            isTrashed = meta?.isTrashed ?: false,
                            preferredSubId = meta?.preferredSubId,
                            detectedOtp = existing?.detectedOtp,
                            isMms = true
                        )
                    }
                }
            }
        }

        // Merge locally-saved sent/attachment/group messages
        val localMsgs = runCatching { db.localMessageDao().getAll() }.getOrDefault(emptyList())
        for (lm in localMsgs) {
            val tid = if (lm.threadId != 0L) lm.threadId else getOrCreateThreadId(lm.address)
            if (tid == 0L) continue
            val existing = threads[tid]
            if (existing == null || lm.timestamp > existing.timestamp) {
                val meta = metaMap[tid]
                val contactName = if (meta?.isGroup == true && meta.groupTitle.isNotBlank()) {
                    meta.groupTitle
                } else {
                    contactsMap[normalizePhoneKey(lm.address)]?.first
                }
                threads[tid] = ThreadSummary(
                    threadId = tid,
                    address = lm.address,
                    contactName = contactName,
                    snippet = lm.body.ifBlank { "[קובץ מצורף]" },
                    timestamp = lm.timestamp,
                    unreadCount = existing?.unreadCount ?: 0,
                    subscriptionId = lm.subscriptionId,
                    isPinned = meta?.isPinned ?: false,
                    isArchived = meta?.isArchived ?: false,
                    isMuted = meta?.isMuted ?: false,
                    isVaulted = meta?.isVaulted ?: false,
                    isBlocked = meta?.isBlocked ?: false,
                    isSpam = meta?.isSpam ?: false,
                    isTrashed = meta?.isTrashed ?: false,
                    preferredSubId = meta?.preferredSubId,
                    detectedOtp = existing?.detectedOtp
                )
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
        addressHint: String = "",
        detectOtp: Boolean = true,
        spamShieldEnabled: Boolean = true
    ): List<ChatMessage> = withContext(Dispatchers.IO) {
        if (!hasSmsPermissions() || threadId == 0L) return@withContext emptyList()

        val spamRules = runCatching { db.spamRuleDao().getAll() }.getOrDefault(emptyList())
        val meta = runCatching { db.threadMetaDao().getById(threadId) }.getOrNull()
        val messages = mutableListOf<ChatMessage>()
        val targetNorm = if (addressHint.isNotBlank() && !addressHint.contains(",")) normalizePhoneKey(addressHint) else ""

        if (threadId > 0L || targetNorm.isNotBlank()) {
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

            val selection = if (threadId > 0L) "${Telephony.Sms.THREAD_ID} = ?" else null
            val selectionArgs = if (threadId > 0L) arrayOf(threadId.toString()) else null

            val cursor = runCatching {
                context.contentResolver.query(
                    Telephony.Sms.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    "${Telephony.Sms.DATE} ASC"
                )
            }.getOrNull()

            cursor?.use { c ->
                val idxId = c.getColumnIndex(Telephony.Sms._ID)
                val idxAddr = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val idxBody = c.getColumnIndex(Telephony.Sms.BODY)
                val idxDate = c.getColumnIndex(Telephony.Sms.DATE)
                val idxType = c.getColumnIndex(Telephony.Sms.TYPE)
                val idxStatus = c.getColumnIndex(Telephony.Sms.STATUS)
                val idxSub = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)

                if (idxId >= 0 && idxDate >= 0) {
                    while (c.moveToNext()) {
                        val address = if (idxAddr >= 0) c.getString(idxAddr).orEmpty() else ""
                        if (threadId < 0L && targetNorm.isNotBlank() && normalizePhoneKey(address) != targetNorm) {
                            continue
                        }
                        val id = c.getLong(idxId)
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
            }

            // Merge MMS messages for this thread
            if (threadId > 0L) {
                val mmsCursor = runCatching {
                context.contentResolver.query(
                    Telephony.Mms.CONTENT_URI,
                    arrayOf(
                        Telephony.Mms._ID,
                        Telephony.Mms.DATE,
                        Telephony.Mms.MESSAGE_BOX,
                        Telephony.Mms.SUBSCRIPTION_ID
                    ),
                    "${Telephony.Mms.THREAD_ID} = ?",
                    arrayOf(threadId.toString()),
                    "${Telephony.Mms.DATE} ASC"
                )
            }.getOrNull()

            mmsCursor?.use { mc ->
                val idxId = mc.getColumnIndex(Telephony.Mms._ID)
                val idxDate = mc.getColumnIndex(Telephony.Mms.DATE)
                val idxBox = mc.getColumnIndex(Telephony.Mms.MESSAGE_BOX)
                val idxSub = mc.getColumnIndex(Telephony.Mms.SUBSCRIPTION_ID)
                if (idxId >= 0 && idxDate >= 0) {
                    while (mc.moveToNext()) {
                        val mmsId = mc.getLong(idxId)
                        val dateSec = mc.getLong(idxDate)
                        val timestampMs = if (dateSec < 1_000_000_000_000L) dateSec * 1000L else dateSec
                        val box = if (idxBox >= 0) mc.getInt(idxBox) else Telephony.Mms.MESSAGE_BOX_INBOX
                        val subId = if (idxSub >= 0) mc.getInt(idxSub) else -1
                        val isIncoming = box == Telephony.Mms.MESSAGE_BOX_INBOX
                        val (mmsText, mediaUri, mimeType) = readMmsParts(mmsId)

                        messages += ChatMessage(
                            id = -mmsId - 1_000_000L,
                            threadId = threadId,
                            address = addressHint,
                            body = mmsText.ifBlank { if (mediaUri != null) "[הודעת מולטימדיה MMS]" else "[MMS]" },
                            timestamp = timestampMs,
                            isIncoming = isIncoming,
                            status = when (box) {
                                Telephony.Mms.MESSAGE_BOX_INBOX -> MessageStatus.RECEIVED
                                Telephony.Mms.MESSAGE_BOX_FAILED -> MessageStatus.FAILED
                                Telephony.Mms.MESSAGE_BOX_OUTBOX -> MessageStatus.SENDING
                                else -> MessageStatus.SENT
                            },
                            subscriptionId = subId,
                            isMms = true,
                            mediaUri = mediaUri,
                            mediaMimeType = mimeType,
                            mmsProviderId = mmsId
                        )
                    }
                }
            }
            }
        }

        // Merge locally-stored messages (sent when not default app or rich attachments)
        val threadAddr = addressHint.ifBlank { messages.firstOrNull { it.address.isNotBlank() }?.address.orEmpty() }
        val localMsgs = runCatching { db.localMessageDao().getForThread(threadId, threadAddr) }.getOrDefault(emptyList())
        for (lm in localMsgs) {
            val alreadyInSystem = messages.any {
                !it.isIncoming && it.body == lm.body && abs(it.timestamp - lm.timestamp) < 5000L
            }
            if (!alreadyInSystem) {
                messages += ChatMessage(
                    id = -lm.id - 2_000_000L,
                    threadId = threadId,
                    address = lm.address,
                    body = lm.body,
                    timestamp = lm.timestamp,
                    isIncoming = false,
                    status = MessageStatus.SENT,
                    subscriptionId = lm.subscriptionId,
                    isMms = lm.mediaUri != null,
                    mediaUri = lm.mediaUri,
                    mediaMimeType = lm.mediaMimeType
                )
            }
        }

        messages.sortedBy { it.timestamp }
    }

    private fun readMmsAddress(mmsId: Long): String {
        return runCatching {
            val uri = Uri.parse("content://mms/$mmsId/addr")
            context.contentResolver.query(uri, arrayOf("address", "type"), null, null, null)?.use { c ->
                val idxAddr = c.getColumnIndex("address")
                val idxType = c.getColumnIndex("type")
                var recipient = ""
                while (c.moveToNext()) {
                    val addr = if (idxAddr >= 0) c.getString(idxAddr).orEmpty() else ""
                    val type = if (idxType >= 0) c.getInt(idxType) else 0
                    if (addr.isNotBlank() && addr != "insert-address-token") {
                        if (type == 137) return@runCatching addr
                        if (type == 151 && recipient.isEmpty()) recipient = addr
                    }
                }
                recipient
            } ?: ""
        }.getOrDefault("")
    }

    private fun readMmsParts(mmsId: Long): Triple<String, String?, String?> {
        var textBody = ""
        var mediaUri: String? = null
        var mediaMime: String? = null

        runCatching {
            val partUri = Uri.parse("content://mms/part")
            context.contentResolver.query(
                partUri,
                arrayOf("_id", "ct", "text"),
                "mid = ?",
                arrayOf(mmsId.toString()),
                null
            )?.use { pc ->
                val idxId = pc.getColumnIndex("_id")
                val idxCt = pc.getColumnIndex("ct")
                val idxText = pc.getColumnIndex("text")
                while (pc.moveToNext()) {
                    val partId = if (idxId >= 0) pc.getString(idxId) else null
                    val ct = if (idxCt >= 0) pc.getString(idxCt).orEmpty() else ""
                    if (ct == "text/plain" && idxText >= 0) {
                        val t = pc.getString(idxText).orEmpty()
                        if (t.isNotBlank()) textBody = if (textBody.isBlank()) t else "$textBody\n$t"
                    } else if (ct.startsWith("image/") || ct.startsWith("video/") || ct.startsWith("audio/")) {
                        if (partId != null) {
                            mediaUri = "content://mms/part/$partId"
                            mediaMime = ct
                        }
                    }
                }
            }
        }
        return Triple(textBody, mediaUri, mediaMime)
    }

    suspend fun markAllRead(threadIds: List<Long> = emptyList()) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        threadIds.forEach { tid ->
            if (tid != 0L) {
                val existing = runCatching { db.threadMetaDao().getById(tid) }.getOrNull()
                if (existing == null) {
                    runCatching { db.threadMetaDao().upsert(ThreadMetaEntity(threadId = tid, address = "", lastReadAt = now)) }
                } else {
                    runCatching { db.threadMetaDao().setLastReadAt(tid, now) }
                }
            }
        }
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            context.contentResolver.update(Telephony.Sms.CONTENT_URI, values, "${Telephony.Sms.READ} != 1", null)
        }
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Mms.READ, 1)
                put(Telephony.Mms.SEEN, 1)
            }
            context.contentResolver.update(Telephony.Mms.CONTENT_URI, values, "${Telephony.Mms.READ} != 1", null)
        }
    }

    suspend fun loadContacts(): List<DeviceContact> = withContext(Dispatchers.IO) {
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return@withContext emptyList()

        val result = linkedMapOf<String, DeviceContact>()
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
                        result[num] = DeviceContact(name = name.ifBlank { num }, phoneNumber = num)
                    }
                }
            }
        }
        result.values.toList()
    }

    suspend fun markThreadRead(threadId: Long) = withContext(Dispatchers.IO) {
        if (threadId == 0L) return@withContext
        val now = System.currentTimeMillis()
        val existing = runCatching { db.threadMetaDao().getById(threadId) }.getOrNull()
        if (existing == null) {
            runCatching { db.threadMetaDao().upsert(ThreadMetaEntity(threadId = threadId, address = "", lastReadAt = now)) }
        } else {
            runCatching { db.threadMetaDao().setLastReadAt(threadId, now) }
        }
        if (threadId > 0L) {
            runCatching {
                val values = ContentValues().apply {
                    put(Telephony.Sms.READ, 1)
                    put(Telephony.Sms.SEEN, 1)
                }
                context.contentResolver.update(
                    Telephony.Sms.CONTENT_URI,
                    values,
                    "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} != 1",
                    arrayOf(threadId.toString())
                )
            }
            runCatching {
                context.contentResolver.update(
                    Telephony.Mms.CONTENT_URI,
                    ContentValues().apply {
                        put(Telephony.Mms.READ, 1)
                        put(Telephony.Mms.SEEN, 1)
                    },
                    "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} != 1",
                    arrayOf(threadId.toString())
                )
            }
        }
    }

    suspend fun deleteThread(threadId: Long) = withContext(Dispatchers.IO) {
        if (threadId > 0L) {
            runCatching {
                context.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms.THREAD_ID} = ?",
                    arrayOf(threadId.toString())
                )
            }
            runCatching {
                context.contentResolver.delete(
                    Telephony.Mms.CONTENT_URI,
                    "${Telephony.Mms.THREAD_ID} = ?",
                    arrayOf(threadId.toString())
                )
            }
        }
    }

    suspend fun deleteMessage(messageId: Long, mmsProviderId: Long? = null) = withContext(Dispatchers.IO) {
        if (mmsProviderId != null) {
            runCatching {
                context.contentResolver.delete(
                    android.content.ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, mmsProviderId),
                    null,
                    null
                )
            }
        } else if (messageId > 0L) {
            runCatching {
                context.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms._ID} = ?",
                    arrayOf(messageId.toString())
                )
            }
        }
    }

    private fun fallbackThreadId(address: String): Long {
        if (address.isBlank()) return 0L
        return -abs(normalizePhoneKey(address).hashCode()).toLong() - 1000L
    }

    fun getOrCreateThreadId(address: String): Long {
        if (address.isBlank()) return 0L
        val sysId = runCatching {
            Telephony.Threads.getOrCreateThreadId(context, address)
        }.getOrDefault(0L)
        return if (sysId > 0L) sysId else fallbackThreadId(address)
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

            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, now)
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                if (threadId > 0L) put(Telephony.Sms.THREAD_ID, threadId)
                if (effectiveSubId > 0) put(Telephony.Sms.SUBSCRIPTION_ID, effectiveSubId)
            }
            val insertedUri = runCatching {
                context.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, values)
            }.getOrNull()

            // Always persist locally if the system SMS provider didn't accept the insert
            if (insertedUri == null) {
                db.localMessageDao().insert(
                    LocalMessageEntity(
                        threadId = threadId,
                        address = address,
                        body = body,
                        timestamp = now,
                        subscriptionId = effectiveSubId
                    )
                )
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

    suspend fun sendGroupSms(
        addresses: List<String>,
        groupTitle: String,
        body: String,
        subscriptionId: Int = SubscriptionManager.getDefaultSmsSubscriptionId()
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            require(addresses.isNotEmpty()) { "יש לבחור לפחות נמען אחד" }
            val membersStr = addresses.joinToString(",")
            val groupThreadId = -abs(membersStr.hashCode()).toLong() - 50000L
            val now = System.currentTimeMillis()
            val title = groupTitle.ifBlank { "קבוצה (${addresses.size})" }

            if (db.threadMetaDao().getById(groupThreadId) == null) {
                db.threadMetaDao().upsert(
                    ThreadMetaEntity(
                        threadId = groupThreadId,
                        address = membersStr,
                        isGroup = true,
                        groupTitle = title,
                        groupMembers = membersStr,
                        lastReadAt = now
                    )
                )
            }
            val accepted = addresses.count { addr -> sendSms(addr, body, subscriptionId).isSuccess }
            require(accepted > 0) { "לא ניתן לשלוח לאף אחד מחברי הקבוצה" }
            db.localMessageDao().insert(
                LocalMessageEntity(
                    threadId = groupThreadId,
                    address = membersStr,
                    body = body,
                    timestamp = now,
                    subscriptionId = subscriptionId
                )
            )

            groupThreadId
        }
    }

    suspend fun sendRichAttachment(
        address: String,
        body: String,
        mediaUri: String?,
        subscriptionId: Int = SubscriptionManager.getDefaultSmsSubscriptionId()
    ): Result<Long> {
        if (mediaUri == null) return sendSms(address, body, subscriptionId)
        return withContext(Dispatchers.IO) {
            runCatching {
                require(isDefaultSmsApp()) { "יש להגדיר את Misron כברירת המחדל להודעות כדי לשלוח MMS" }
                val effectiveSubId = if (SubscriptionManager.isValidSubscriptionId(subscriptionId)) {
                    subscriptionId
                } else {
                    SubscriptionManager.getDefaultSmsSubscriptionId()
                }
                enqueueMms(address.split(','), "", body, Uri.parse(mediaUri), effectiveSubId)
            }
        }
    }

    suspend fun sendGroupMms(addresses: List<String>, title: String, body: String, subId: Int): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val effectiveSubId = if (SubscriptionManager.isValidSubscriptionId(subId)) subId
                    else SubscriptionManager.getDefaultSmsSubscriptionId()
                enqueueMms(addresses, title, body, null, effectiveSubId)
            }
        }

    private suspend fun enqueueMms(addresses: List<String>, title: String, body: String, media: Uri?, subId: Int): Long {
        require(isDefaultSmsApp()) { "יש להגדיר את Misron כברירת המחדל להודעות כדי לשלוח MMS" }
        val recipients = addresses.map { requireNotNull(MmsTransport.mmsPhoneNumber(it)) { "מספר טלפון לא תקין" } }.distinct()
        if (addresses.size > 1) {
            require(recipients.size > 1) { "יש לבחור לפחות שני מספרי טלפון שונים" }
            val groupId = Telephony.Threads.getOrCreateThreadId(context, recipients.toSet())
            MmsTransport.storeGroup(context.applicationContext as com.smshive.app.SmsHiveApp, groupId, recipients, title)
        }
        return MmsTransport(context).send(getSmsManager(subId), subId, recipients, body, media)
    }

    private fun getSmsManager(subscriptionId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (SubscriptionManager.isValidSubscriptionId(subscriptionId)) base.createForSubscriptionId(subscriptionId) else base
        } else {
            @Suppress("DEPRECATION")
            if (SubscriptionManager.isValidSubscriptionId(subscriptionId)) SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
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
        if (contactNameCache.containsKey(address)) return contactNameCache[address]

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

        contactNameCache[address] = name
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
