package com.smshive.app.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.widget.Toast
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smshive.app.SmsHiveApp
import com.smshive.app.data.db.MessageTemplateEntity
import com.smshive.app.data.db.ScheduledMessageEntity
import com.smshive.app.data.db.SpamRuleEntity
import com.smshive.app.data.db.ThreadMetaEntity
import com.smshive.app.data.model.ChatMessage
import com.smshive.app.data.model.SimInfo
import com.smshive.app.data.model.ThreadSummary
import com.smshive.app.data.prefs.AppSettings
import com.smshive.app.data.prefs.BubbleAccent
import com.smshive.app.data.prefs.ChatWallpaper
import com.smshive.app.data.prefs.ThemeMode
import com.smshive.app.hive.HiveSyncService
import com.smshive.app.hive.HiveUiState
import com.smshive.app.security.HiveCrypto
import com.smshive.app.smart.ScheduledSmsWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class InboxFilter {
    ALL, GROUPS, UNREAD, OTP, ARCHIVED, SPAM, TRASH
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SmsHiveApp
    private val db = app.db
    private val prefs = app.prefs
    private val smsRepo = app.smsRepository
    private val simRepo = app.simRepository
    private val hiveManager = app.hiveSyncManager

    val settings: StateFlow<AppSettings> = prefs.settings.withReadRecovery().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AppSettings()
    )

    val hiveState: StateFlow<HiveUiState> = hiveManager.state

    val queuedSyncCount: StateFlow<Int> = db.syncQueueDao().observePendingCount()
        .withReadRecovery()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val templates: StateFlow<List<MessageTemplateEntity>> = db.messageTemplateDao().observeAll()
        .withReadRecovery()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scheduledMessages: StateFlow<List<ScheduledMessageEntity>> = db.scheduledMessageDao().observeAll()
        .withReadRecovery()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val spamRules: StateFlow<List<SpamRuleEntity>> = db.spamRuleDao().observeAll()
        .withReadRecovery()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _threads = MutableStateFlow<List<ThreadSummary>>(emptyList())
    val threads: StateFlow<List<ThreadSummary>> = _threads.asStateFlow()

    private val _isLoadingThreads = MutableStateFlow(true)
    val isLoadingThreads: StateFlow<Boolean> = _isLoadingThreads.asStateFlow()

    private val _sims = MutableStateFlow<List<SimInfo>>(emptyList())
    val sims: StateFlow<List<SimInfo>> = _sims.asStateFlow()

    private val _contacts = MutableStateFlow<List<com.smshive.app.data.model.DeviceContact>>(emptyList())
    val contacts: StateFlow<List<com.smshive.app.data.model.DeviceContact>> = _contacts.asStateFlow()

    private val _currentMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val currentMessages: StateFlow<List<ChatMessage>> = _currentMessages.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeFilter = MutableStateFlow(InboxFilter.ALL)
    val activeFilter: StateFlow<InboxFilter> = _activeFilter.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _isDefaultSms = MutableStateFlow(smsRepo.isDefaultSmsApp())
    val isDefaultSms: StateFlow<Boolean> = _isDefaultSms.asStateFlow()

    private val _hasPermissions = MutableStateFlow(smsRepo.hasSmsPermissions())
    val hasPermissions: StateFlow<Boolean> = _hasPermissions.asStateFlow()

    private val _hiveTestStatus = MutableStateFlow<String?>(null)
    val hiveTestStatus: StateFlow<String?> = _hiveTestStatus.asStateFlow()

    private val _selectedThreadIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedThreadIds: StateFlow<Set<Long>> = _selectedThreadIds.asStateFlow()

    private var activeObservedThreadId: Long = -1L
    private var activeAddressHint = ""
    private var inboxRefresh: Job? = null
    private var chatRefresh: Job? = null

    private val smsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refreshAll()
            if (activeObservedThreadId > 0L) {
                loadThread(activeObservedThreadId, activeAddressHint, markRead = false)
            }
        }
    }

    init {
        runCatching {
            app.contentResolver.registerContentObserver(
                Telephony.Sms.CONTENT_URI,
                true,
                smsObserver
            )
        }
        runCatching {
            app.contentResolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, smsObserver)
        }
        refreshAll()
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { app.contentResolver.unregisterContentObserver(smsObserver) }
    }

    fun refreshPermissionsAndDefault() {
        _hasPermissions.value = smsRepo.hasSmsPermissions()
        _isDefaultSms.value = smsRepo.isDefaultSmsApp()
        if (_hasPermissions.value) {
            refreshAll()
        }
    }

    private fun <T> kotlinx.coroutines.flow.Flow<T>.withReadRecovery() = catch { error ->
        Log.w("Misron", "Could not read local app data", error)
    }

    fun refreshAll() {
        inboxRefresh?.cancel()
        inboxRefresh = viewModelScope.launch {
            try {
                _sims.value = simRepo.getActiveSims()
                val cfg = prefs.settings.withReadRecovery().firstOrNull() ?: settings.value
                if (_threads.value.isEmpty()) {
                    _isLoadingThreads.value = true
                    _threads.value = smsRepo.loadThreads(cfg.otpAutoDetect, cfg.spamShieldEnabled, 250)
                    _isLoadingThreads.value = false
                }
                _threads.value = smsRepo.loadThreads(cfg.otpAutoDetect, cfg.spamShieldEnabled)
                if (_contacts.value.isEmpty()) _contacts.value = smsRepo.loadContacts()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("Misron", "Could not refresh the inbox", error)
            } finally {
                _isLoadingThreads.value = false
            }
        }
    }

    fun markAllRead() {
        viewModelScope.launch {
            val ids = _threads.value.filter { it.unreadCount > 0 }.map { it.threadId }
            smsRepo.markAllRead(ids)
            refreshAll()
            Toast.makeText(app, "כל ההודעות סומנו כנקראו", Toast.LENGTH_SHORT).show()
        }
    }

    fun markThreadRead(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            smsRepo.markThreadRead(thread.threadId)
            refreshAll()
        }
    }

    fun dismissDefaultSmsBanner() {
        viewModelScope.launch {
            prefs.setDismissDefaultSmsBanner(true)
        }
    }

    fun copyText(text: String) {
        val cb = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("Message", text))
        Toast.makeText(app, "הטקסט הועתק", Toast.LENGTH_SHORT).show()
    }

    fun deleteMessage(messageId: Long, threadId: Long) {
        viewModelScope.launch {
            val mmsProviderId = _currentMessages.value.firstOrNull { it.id == messageId }?.mmsProviderId
            smsRepo.deleteMessage(messageId, mmsProviderId)
            openThread(threadId)
            refreshAll()
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: InboxFilter) {
        _activeFilter.value = filter
    }

    fun openThread(threadId: Long, addressHint: String = "") {
        if (activeObservedThreadId != threadId) {
            _currentMessages.value = emptyList()
            activeAddressHint = addressHint
        } else if (addressHint.isNotBlank()) {
            activeAddressHint = addressHint
        }
        activeObservedThreadId = threadId
        loadThread(threadId, activeAddressHint, markRead = true)
    }

    private fun loadThread(threadId: Long, addressHint: String, markRead: Boolean) {
        chatRefresh?.cancel()
        chatRefresh = viewModelScope.launch {
            try {
                val cfg = prefs.settings.withReadRecovery().firstOrNull() ?: settings.value
                val messages = smsRepo.loadMessages(threadId, addressHint, cfg.otpAutoDetect, cfg.spamShieldEnabled)
                if (activeObservedThreadId == threadId) _currentMessages.value = messages
                if (markRead) smsRepo.markThreadRead(threadId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("Misron", "Could not refresh the conversation", error)
            }
        }
    }

    fun closeActiveThread() {
        activeObservedThreadId = -1L
        activeAddressHint = ""
        chatRefresh?.cancel()
    }

    fun toggleSelectThread(threadId: Long) {
        val current = _selectedThreadIds.value
        _selectedThreadIds.value = if (threadId in current) current - threadId else current + threadId
    }

    fun selectAllThreads(ids: List<Long>) {
        _selectedThreadIds.value = ids.toSet()
    }

    fun clearSelection() {
        _selectedThreadIds.value = emptySet()
    }

    fun batchMarkRead() {
        val ids = _selectedThreadIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            smsRepo.markAllRead(ids)
            _selectedThreadIds.value = emptySet()
            refreshAll()
        }
    }

    fun batchArchive() {
        val ids = _selectedThreadIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { tid ->
                val t = _threads.value.firstOrNull { it.threadId == tid } ?: return@forEach
                ensureMeta(tid, t.address)
                db.threadMetaDao().setArchived(tid, !t.isArchived)
            }
            _selectedThreadIds.value = emptySet()
            refreshAll()
        }
    }

    fun batchTrash() {
        val ids = _selectedThreadIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { tid ->
                val t = _threads.value.firstOrNull { it.threadId == tid } ?: return@forEach
                ensureMeta(tid, t.address)
                db.threadMetaDao().setTrashed(tid, true)
            }
            _selectedThreadIds.value = emptySet()
            refreshAll()
        }
    }

    fun sendGroupSms(
        addresses: List<String>,
        groupTitle: String,
        body: String,
        subscriptionId: Int,
        useMms: Boolean = false,
        onSent: (Long, String) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val res = if (useMms) smsRepo.sendGroupMms(addresses, groupTitle, body, subscriptionId)
                else smsRepo.sendGroupSms(addresses, groupTitle, body, subscriptionId)
            res.onSuccess { gid ->
                openThread(gid, addresses.joinToString(","))
                refreshAll()
                onSent(gid, groupTitle.ifBlank { "קבוצה (${addresses.size})" })
            }.onFailure { err ->
                Toast.makeText(app, "שגיאה ביצירת קבוצה: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun sendRichAttachment(
        address: String,
        body: String,
        mediaUri: String?,
        subscriptionId: Int,
        onSent: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = smsRepo.sendRichAttachment(address, body, mediaUri, subscriptionId)
            res.onSuccess { threadId ->
                if (threadId > 0) openThread(threadId)
                refreshAll()
                onSent(threadId)
            }.onFailure { err ->
                Toast.makeText(app, "שגיאה בשליחה: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun starredInbox(threads: List<ThreadSummary>) =
        prefs.starredIndex().combine(prefs.settings) { index, cfg -> index to cfg }.map { (index, cfg) ->
            threads.filter { it.threadId in index && !it.isVaulted && !it.isTrashed }
                .flatMap { thread ->
                    val selected = index[thread.threadId].orEmpty()
                    smsRepo.loadMessages(thread.threadId, thread.address, cfg.otpAutoDetect, cfg.spamShieldEnabled)
                        .filter { it.id in selected }.map { thread to it }
                }.sortedByDescending { it.second.timestamp }.toList()
        }.catch { error ->
            Log.w("Misron", "Could not load starred messages", error)
            emit(emptyList())
        }

    fun starredMessages(threadId: Long) = prefs.starredMessages(threadId).withReadRecovery()

    fun toggleStarredMessage(threadId: Long, messageId: Long) {
        viewModelScope.launch { prefs.toggleStarredMessage(threadId, messageId) }
    }

    fun chatAppearance(threadId: Long) = prefs.chatAppearance(threadId).withReadRecovery()

    fun setChatAppearance(threadId: Long, wallpaper: ChatWallpaper, accent: BubbleAccent) {
        viewModelScope.launch { prefs.setChatAppearance(threadId, wallpaper, accent) }
    }

    fun setUserProfile(name: String, avatarEmoji: String, photoUri: String) {
        viewModelScope.launch { prefs.setUserProfile(name, avatarEmoji, photoUri) }
    }

    fun sendSms(address: String, body: String, subscriptionId: Int, onSent: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val optimisticId = -System.currentTimeMillis()
            val optimisticTid = smsRepo.getOrCreateThreadId(address)
            val optimisticMsg = ChatMessage(
                id = optimisticId,
                threadId = optimisticTid,
                address = address,
                body = body,
                timestamp = System.currentTimeMillis(),
                isIncoming = false,
                status = com.smshive.app.data.model.MessageStatus.SENDING,
                subscriptionId = subscriptionId
            )
            _currentMessages.value = _currentMessages.value + optimisticMsg

            val res = smsRepo.sendSms(address, body, subscriptionId)
            res.onSuccess { threadId ->
                hiveManager.publishSmsEvent(
                    eventType = "sms.outgoing",
                    address = address,
                    body = body,
                    timestamp = System.currentTimeMillis(),
                    subscriptionId = subscriptionId
                )
                if (threadId != 0L) {
                    openThread(threadId, address)
                }
                refreshAll()
                onSent(threadId)
            }.onFailure { err ->
                _currentMessages.value = _currentMessages.value.filterNot { it.id == optimisticId }
                Toast.makeText(app, "שגיאה בשליחה: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun scheduleSms(address: String, body: String, delayMinutes: Long, subscriptionId: Int) {
        viewModelScope.launch {
            val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
            val id = db.scheduledMessageDao().insert(
                ScheduledMessageEntity(
                    address = address,
                    body = body,
                    scheduledAt = triggerAt,
                    subscriptionId = subscriptionId
                )
            )
            ScheduledSmsWorker.scheduleAt(app, id, triggerAt)
            Toast.makeText(app, "ההודעה תוזמנה ל-$delayMinutes דקות מהיום", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteScheduled(item: ScheduledMessageEntity) {
        viewModelScope.launch {
            db.scheduledMessageDao().delete(item)
        }
    }

    fun copyOtp(otp: String) {
        val cb = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("OTP", otp))
        Toast.makeText(app, "קוד $otp הועתק", Toast.LENGTH_SHORT).show()
    }

    private suspend fun ensureMeta(threadId: Long, address: String): ThreadMetaEntity {
        return db.threadMetaDao().getById(threadId) ?: ThreadMetaEntity(
            threadId = threadId,
            address = address
        ).also { db.threadMetaDao().upsert(it) }
    }

    fun togglePin(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setPinned(thread.threadId, !thread.isPinned)
            refreshAll()
        }
    }

    fun setThreadMuted(thread: ThreadSummary, muted: Boolean) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setMuted(thread.threadId, muted)
            refreshAll()
        }
    }

    fun toggleArchive(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setArchived(thread.threadId, !thread.isArchived)
            refreshAll()
        }
    }

    fun toggleVault(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setVaulted(thread.threadId, !thread.isVaulted)
            refreshAll()
        }
    }

    fun toggleBlock(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setBlocked(thread.threadId, !thread.isBlocked)
            refreshAll()
        }
    }

    fun toggleSpam(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            val newSpam = !thread.isSpam
            db.threadMetaDao().setSpamStatus(
                threadId = thread.threadId,
                spam = newSpam,
                notSpam = !newSpam
            )
            refreshAll()
        }
    }

    fun setPreferredSim(thread: ThreadSummary, subId: Int?) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setPreferredSubId(thread.threadId, subId)
            refreshAll()
        }
    }

    fun moveToTrash(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setTrashed(thread.threadId, true)
            refreshAll()
            Toast.makeText(app, "השיחה הועברה לסל המחזור", Toast.LENGTH_SHORT).show()
        }
    }

    fun restoreFromTrash(thread: ThreadSummary) {
        viewModelScope.launch {
            ensureMeta(thread.threadId, thread.address)
            db.threadMetaDao().setTrashed(thread.threadId, false)
            refreshAll()
            Toast.makeText(app, "השיחה שוחזרה", Toast.LENGTH_SHORT).show()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val trashedIds = db.threadMetaDao().getTrashedThreadIds()
            trashedIds.forEach { tid -> smsRepo.deleteThread(tid) }
            db.threadMetaDao().deleteAllTrashedMeta()
            refreshAll()
            Toast.makeText(app, "סל המחזור רוקן", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteThread(threadId: Long) {
        viewModelScope.launch {
            smsRepo.deleteThread(threadId)
            db.threadMetaDao().setTrashed(threadId, false)
            refreshAll()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setOtpSettings(autoDetect: Boolean, autoCopy: Boolean) {
        viewModelScope.launch { prefs.setOtpSettings(autoDetect, autoCopy) }
    }

    fun setSpamShield(enabled: Boolean) {
        viewModelScope.launch { prefs.setSpamShield(enabled) }
    }

    fun addSpamRule(pattern: String, isSenderRule: Boolean, isRegex: Boolean, reason: String) {
        viewModelScope.launch {
            db.spamRuleDao().insert(
                SpamRuleEntity(
                    pattern = pattern.trim(),
                    isSenderRule = isSenderRule,
                    isRegex = isRegex,
                    reason = reason.ifBlank { "חסימה מותאמת אישית" }
                )
            )
            refreshAll()
        }
    }

    fun deleteSpamRule(rule: SpamRuleEntity) {
        viewModelScope.launch {
            db.spamRuleDao().delete(rule)
            refreshAll()
        }
    }

    fun addTemplate(title: String, body: String) {
        viewModelScope.launch {
            db.messageTemplateDao().insert(
                MessageTemplateEntity(title = title.trim(), body = body.trim())
            )
        }
    }

    fun deleteTemplate(template: MessageTemplateEntity) {
        viewModelScope.launch {
            db.messageTemplateDao().delete(template)
        }
    }

    fun useTemplate(template: MessageTemplateEntity) {
        viewModelScope.launch {
            db.messageTemplateDao().incrementUsage(template.id)
        }
    }

    fun setVaultPin(pin: String) {
        viewModelScope.launch {
            prefs.setVaultPinHash(HiveCrypto.hashPin(pin))
            _vaultUnlocked.value = true
        }
    }

    fun tryUnlockVault(pin: String): Boolean {
        val hash = settings.value.vaultPinHash
        val ok = HiveCrypto.verifyPin(pin, hash)
        if (ok) _vaultUnlocked.value = true
        return ok
    }

    fun unlockVaultBiometric() {
        _vaultUnlocked.value = true
    }

    fun lockVault() {
        _vaultUnlocked.value = false
    }

    fun saveHiveConfig(
        enabled: Boolean,
        serverUrl: String,
        deviceName: String,
        apiKey: String,
        e2eEnabled: Boolean,
        e2ePassphrase: String,
        autoForwardIncoming: Boolean,
        allowRemoteSend: Boolean
    ) {
        viewModelScope.launch {
            prefs.ensureDeviceId()
            prefs.updateHiveConfig(
                enabled = enabled,
                serverUrl = serverUrl,
                deviceName = deviceName,
                apiKey = apiKey,
                e2eEnabled = e2eEnabled,
                e2ePassphrase = e2ePassphrase,
                autoForwardIncoming = autoForwardIncoming,
                allowRemoteSend = allowRemoteSend
            )
            if (enabled && serverUrl.isNotBlank()) {
                HiveSyncService.start(app)
                hiveManager.connectIfEnabled()
            } else {
                HiveSyncService.stop(app)
                hiveManager.disconnect()
            }
            Toast.makeText(app, "הגדרות השרת נשמרו", Toast.LENGTH_SHORT).show()
        }
    }

    fun testHiveConnection(serverUrl: String, apiKey: String) {
        viewModelScope.launch {
            _hiveTestStatus.value = "בודק חיבור..."
            val res = hiveManager.testConnection(serverUrl, apiKey)
            _hiveTestStatus.value = res.fold(
                onSuccess = { "מחובר בהצלחה ($it)" },
                onFailure = { "שגיאה: ${it.message}" }
            )
        }
    }

    fun syncHistoryNow() {
        viewModelScope.launch {
            val res = hiveManager.syncRecentHistory(50)
            res.onSuccess { count ->
                Toast.makeText(app, "סונכרנו $count שיחות לשרת", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(app, "סנכרון נכשל: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
