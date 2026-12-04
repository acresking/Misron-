package com.smshive.app.telephony

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.telephony.SubscriptionManager
import com.smshive.app.data.db.ThreadMetaEntity
import androidx.core.content.FileProvider
import com.google.android.mms.pdu_alt.BoundedPduParser
import com.google.android.mms.pdu_alt.NotificationInd
import com.google.android.mms.pdu_alt.PduHeaders
import com.google.android.mms.pdu_alt.RetrieveConf
import com.google.android.mms.pdu_alt.CharacterSets
import com.smshive.app.SmsHiveApp
import com.smshive.app.notifications.NotificationHelper
import com.google.android.mms.pdu_alt.EncodedStringValue
import com.google.android.mms.pdu_alt.PduBody
import com.google.android.mms.pdu_alt.PduComposer
import com.google.android.mms.pdu_alt.PduPart
import com.google.android.mms.pdu_alt.PduPersister
import com.google.android.mms.pdu_alt.SendReq
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

internal class MmsTransport(private val context: Context) {
    private val resolver get() = context.contentResolver

    fun send(
        manager: SmsManager,
        subscriptionId: Int,
        addresses: List<String>,
        caption: String,
        attachment: Uri?
    ): Long {
        val recipients = addresses.map {
            requireNotNull(mmsPhoneNumber(it)) { "יש לבחור מספרי טלפון תקינים ל-MMS" }
        }.distinct()
        require(recipients.isNotEmpty() && (attachment != null || caption.isNotBlank()))
        val config = manager.carrierConfigValues
        require(config.getBoolean(SmsManager.MMS_CONFIG_MMS_ENABLED, true)) { "המפעיל הסלולרי לא מאפשר MMS ב-SIM הזה" }
        if (recipients.size > 1) {
            require(config.getBoolean(SmsManager.MMS_CONFIG_GROUP_MMS_ENABLED, true)) { "המפעיל לא מאפשר MMS קבוצתי ב-SIM הזה" }
            require(recipients.size <= config.getInt(SmsManager.MMS_CONFIG_RECIPIENT_LIMIT, 20).coerceAtLeast(2)) {
                "מספר המשתתפים חורג ממגבלת המפעיל"
            }
        }
        val limit = config.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, 300_000).coerceIn(1, 10_000_000)
        val body = PduBody()
        if (attachment != null) {
            val (mime, data) = loadMedia(attachment, limit)
            val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            val filename = "media.${extension ?: "bin"}"
            body.addPart(makePart("application/smil", "presentation.smil", smil(mime, filename, caption.isNotBlank())))
            body.addPart(makePart(mime, filename, data))
        }
        if (caption.isNotBlank()) body.addPart(makePart("text/plain", "caption.txt", caption.toByteArray(Charsets.UTF_8)))
        val request = SendReq().apply {
            setTo(recipients.map { EncodedStringValue(it) }.toTypedArray())
            setBody(body)
            setDate(System.currentTimeMillis() / 1000)
        }
        val payload = requireNotNull(PduComposer(context, request).make()) { "לא ניתן להכין הודעת MMS" }
        require(payload.size <= limit) { "ההודעה גדולה ממגבלת ה-MMS של המפעיל" }

        val dir = File(context.cacheDir, "mms-transfer").apply { mkdirs() }
        val file = File.createTempFile("outgoing-", ".pdu", dir)
        var row: Uri? = null
        var transferUri: Uri? = null
        try {
            file.writeBytes(payload)
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.mms", file)
            transferUri = contentUri
            val stored = synchronized(persistLock) {
                PduPersister.getPduPersister(context).persist(
                    request, Telephony.Mms.Outbox.CONTENT_URI, true, false, null, subscriptionId
                )
            }
            val messageUri = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, ContentUris.parseId(stored))
            row = messageUri
            val callback = Intent(context, MmsTransferReceiver::class.java).apply {
                action = MmsTransferReceiver.SENT
                this.data = messageUri
                putExtra("file", file.name)
                putExtra("transfer_uri", contentUri.toString())
            }
            // The framework supplies the carrier's M-Send.conf bytes in the result intent.
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pending = PendingIntent.getBroadcast(context, 0, callback, flags)
            val threadId = Telephony.Threads.getOrCreateThreadId(context, recipients.toSet())
            manager.sendMultimediaMessage(context, contentUri, null, null, pending)
            return threadId
        } catch (error: Exception) {
            row?.let { runCatching { updateSendStatus(context, it, false) } }
            transferUri?.let { context.revokeUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            file.delete()
            throw error
        }
    }

    fun downloadNotification(bytes: ByteArray, subscriptionId: Int) {
        require(bytes.size <= 65_536) { "Invalid MMS notification length" }
        val notification = BoundedPduParser(bytes, false).parse() as? NotificationInd ?: return
        val location = notification.contentLocation?.toString(Charsets.US_ASCII) ?: return
        val transaction = notification.transactionId?.toString(Charsets.US_ASCII).orEmpty()
        val manager = subscriptionManager(subscriptionId)
        val config = manager.carrierConfigValues
        val url = if (location.endsWith("=") && config.getBoolean(SmsManager.MMS_CONFIG_APPEND_TRANSACTION_ID)) {
            location + transaction
        } else location
        val parsedUrl = java.net.URI(url)
        require(url.length <= 2048 && parsedUrl.scheme in setOf("http", "https") &&
            parsedUrl.host != null && parsedUrl.userInfo == null) { "Invalid MMS content location" }

        val dir = File(context.cacheDir, "mms-transfer").apply { mkdirs() }
        val file = File.createTempFile("incoming-", ".pdu", dir)
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.mms", file)
        try {
            val callback = Intent(context, MmsTransferReceiver::class.java).apply {
                action = MmsTransferReceiver.DOWNLOADED
                data = contentUri
                putExtra("file", file.name)
                putExtra("transfer_uri", contentUri.toString())
                putExtra("sub_id", subscriptionId)
                putExtra("location", url)
                putExtra("disposition", config.getBoolean(SmsManager.MMS_CONFIG_SUPPORT_MMS_CONTENT_DISPOSITION, true))
            }
            val pending = PendingIntent.getBroadcast(context, 0, callback, PendingIntent.FLAG_IMMUTABLE)
            manager.downloadMultimediaMessage(context, url, contentUri, null, pending)
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    suspend fun persistDownload(file: File, subscriptionId: Int, location: String?, disposition: Boolean) {
        val bytes = file.inputStream().use { it.readAtMost(MAX_DOWNLOAD_BYTES + 1) }
        require(bytes.isNotEmpty() && bytes.size <= MAX_DOWNLOAD_BYTES) { "Invalid MMS download size" }
        val message = BoundedPduParser(bytes, disposition).parse() as? RetrieveConf ?: return
        val status = message.retrieveStatus
        if (status != 0 && status != PduHeaders.RETRIEVE_STATUS_OK) return
        val sender = message.from?.string?.takeIf { it.isNotBlank() } ?: return
        if (message.date <= 0) message.date = System.currentTimeMillis() / 1000

        val members = incomingGroupMembers(message, sender, subscriptionId)
        val groupId = members.takeIf { it.size > 1 }?.let {
            Telephony.Threads.getOrCreateThreadId(context, it.toSet())
        }
        val app = context.applicationContext as SmsHiveApp
        if (groupId != null) {
            storeGroup(app, groupId, members, "")
        }

        val stored = synchronized(persistLock) {
            if (alreadyDownloaded(message, location, subscriptionId)) return
            PduPersister.getPduPersister(context).persist(
                message, Telephony.Mms.Inbox.CONTENT_URI, true, false, null, subscriptionId
            ).also { uri ->
                resolver.update(uri, ContentValues().apply {
                    put(Telephony.Mms.READ, 0)
                    put(Telephony.Mms.SEEN, 0)
                    if (groupId != null) put(Telephony.Mms.THREAD_ID, groupId)
                    if (!location.isNullOrBlank()) put(Telephony.Mms.CONTENT_LOCATION, location)
                }, null, null)
            }
        }
        val canonical = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, ContentUris.parseId(stored))
        val threadId = resolver.query(canonical, arrayOf(Telephony.Mms.THREAD_ID), null, null, null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else -1L } ?: -1L
        val meta = app.db.threadMetaDao().getById(threadId)
        if (meta?.isBlocked != true && meta?.isMuted != true && meta?.isSpam != true) {
            NotificationHelper.showIncomingMessage(
                context, threadId, app.smsRepository.resolveContactName(sender) ?: sender,
                "התקבלה הודעת מולטימדיה", null, meta?.isVaulted == true
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun incomingGroupMembers(message: RetrieveConf, sender: String, subId: Int): List<String> {
        val localNumber = runCatching {
            val id = if (SubscriptionManager.isValidSubscriptionId(subId)) subId else SubscriptionManager.getDefaultSmsSubscriptionId()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.getSystemService(SubscriptionManager::class.java).getPhoneNumber(id)
            } else {
                context.getSystemService(TelephonyManager::class.java).createForSubscriptionId(id).line1Number.orEmpty()
            }
        }.getOrDefault("").takeIf { mmsPhoneNumber(it) != null } ?: return emptyList()
        val destination = (message.to.orEmpty().asList() + message.cc.orEmpty().asList())
            .mapNotNull { mmsPhoneNumber(it.string) }
        if (destination.none { PhoneNumberUtils.compare(it, localNumber) }) return emptyList()
        val members = mutableListOf<String>()
        for (member in (listOfNotNull(mmsPhoneNumber(sender)) + destination)) {
            if (!PhoneNumberUtils.compare(member, localNumber) && members.none { PhoneNumberUtils.compare(it, member) }) {
                members.add(member)
            }
        }
        return members.sorted()
    }

    private fun alreadyDownloaded(message: RetrieveConf, location: String?, subscriptionId: Int): Boolean {
        val id = message.messageId?.toString(Charsets.ISO_8859_1)?.takeIf { it.isNotBlank() }
        val field = if (id != null) Telephony.Mms.MESSAGE_ID else Telephony.Mms.CONTENT_LOCATION
        val key = id ?: location ?: return false
        val clauses = mutableListOf("$field = ?", "${Telephony.Mms.MESSAGE_TYPE} = ?")
        val args = mutableListOf(key, PduHeaders.MESSAGE_TYPE_RETRIEVE_CONF.toString())
        if (SubscriptionManager.isValidSubscriptionId(subscriptionId)) {
            clauses.add("(${Telephony.Mms.SUBSCRIPTION_ID} = ? OR ${Telephony.Mms.SUBSCRIPTION_ID} = -1)")
            args.add(subscriptionId.toString())
        }
        return resolver.query(
            Telephony.Mms.Inbox.CONTENT_URI, arrayOf(Telephony.Mms._ID),
            clauses.joinToString(" AND "), args.toTypedArray(), null
        )?.use { it.moveToFirst() } == true
    }

    @Suppress("DEPRECATION")
    private fun subscriptionManager(subscriptionId: Int): SmsManager {
        val id = if (SubscriptionManager.isValidSubscriptionId(subscriptionId)) subscriptionId
            else SubscriptionManager.getDefaultSmsSubscriptionId()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java).createForSubscriptionId(id)
        } else SmsManager.getSmsManagerForSubscriptionId(id)
    }

    private fun loadMedia(uri: Uri, limit: Int): Pair<String, ByteArray> {
        val mime = resolver.getType(uri) ?: android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase())
        require(mime != null && mime.startsWithAnyMediaType()) { "ניתן לשלוח ב-MMS תמונות, סרטונים והקלטות" }
        val bytes = resolver.openInputStream(uri)?.use { it.readAtMost(limit) }
        if (bytes != null && bytes.isNotEmpty() && bytes.size < limit - 1024) return mime to bytes
        require(mime.startsWith("image/")) { "הקובץ גדול ממגבלת ה-MMS של המפעיל" }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "לא ניתן לפתוח את התמונה" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
        val bitmap = requireNotNull(resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }) { "לא ניתן לפתוח את התמונה" }
        try {
            for (quality in 85 downTo 25 step 15) {
                val output = ByteArrayOutputStream()
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output) && output.size() < limit - 1024) {
                    return "image/jpeg" to output.toByteArray()
                }
            }
        } finally {
            bitmap.recycle()
        }
        error("התמונה גדולה מדי ל-MMS")
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (output.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun String.startsWithAnyMediaType(): Boolean =
        startsWith("image/") || startsWith("video/") || startsWith("audio/")

    private fun smil(mime: String, filename: String, hasCaption: Boolean): ByteArray {
        val mediaTag = when (mime.substringBefore('/')) {
            "image" -> "img"
            "video" -> "video"
            else -> "audio"
        }
        val region = if (mediaTag == "audio") "" else " region=\"media\""
        val text = if (hasCaption) """<text src="caption.txt" region="caption"/>""" else ""
        return """
            <smil><head><layout><root-layout width="320" height="360"/>
            <region id="media" left="0" top="0" width="320" height="280" fit="meet"/>
            <region id="caption" left="0" top="280" width="320" height="80"/>
            </layout></head><body><par dur="12s"><$mediaTag src="$filename"$region/>$text</par></body></smil>
        """.trimIndent().toByteArray(Charsets.UTF_8)
    }

    private fun makePart(mime: String, filename: String, bytes: ByteArray): PduPart =
        PduPart().apply {
            setContentType(mime.toByteArray(Charsets.US_ASCII))
            setName(filename.toByteArray(Charsets.US_ASCII))
            setContentLocation(filename.toByteArray(Charsets.US_ASCII))
            setContentId(filename.toByteArray(Charsets.US_ASCII))
            if (mime == "text/plain") setCharset(CharacterSets.UTF_8)
            setData(bytes)
        }

    companion object {
        fun mmsPhoneNumber(address: String): String? =
            address.substringBefore("/TYPE=").filterNot { it.isWhitespace() || it in "()-" }
                .takeIf { it.matches(Regex("\\+?[0-9]+")) }

        suspend fun storeGroup(app: SmsHiveApp, threadId: Long, members: List<String>, title: String) {
            val dao = app.db.threadMetaDao()
            val previous = dao.getById(threadId)
            if (previous?.isGroup == true) return
            val groupAddress = members.joinToString(",")
            dao.upsert((previous ?: ThreadMetaEntity(threadId, groupAddress)).copy(
                address = groupAddress,
                isGroup = true,
                groupTitle = title.ifBlank { "קבוצה (${members.size})" },
                groupMembers = groupAddress
            ))
        }

        private const val MAX_DOWNLOAD_BYTES = 10_000_000
        private val persistLock = Any()

        fun updateSendStatus(context: Context, uri: Uri, success: Boolean) {
            context.contentResolver.update(uri, ContentValues().apply {
                put(Telephony.Mms.MESSAGE_BOX, if (success) Telephony.Mms.MESSAGE_BOX_SENT else Telephony.Mms.MESSAGE_BOX_FAILED)
                put(Telephony.Mms.READ, 1)
                put(Telephony.Mms.SEEN, 1)
            }, null, null)
        }
    }
}
