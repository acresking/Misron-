package com.smshive.app.hive

import android.content.Context
import com.smshive.app.data.db.AppDatabase
import com.smshive.app.data.db.SyncQueueEntity
import com.smshive.app.data.prefs.AppPreferences
import com.smshive.app.data.prefs.AppSettings
import com.smshive.app.security.HiveCrypto
import com.smshive.app.telephony.SimRepository
import com.smshive.app.telephony.SmsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class HiveConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class HiveUiState(
    val status: HiveConnectionStatus = HiveConnectionStatus.DISCONNECTED,
    val lastSyncAt: Long = 0L,
    val lastError: String? = null,
    val sentToServerCount: Int = 0,
    val remoteCommandsHandled: Int = 0
)

class HiveSyncManager(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: AppPreferences,
    private val smsRepository: SmsRepository,
    private val simRepository: SimRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _state = MutableStateFlow(HiveUiState())
    val state: StateFlow<HiveUiState> = _state.asStateFlow()

    private var webSocket: WebSocket? = null
    private var reconnectJob: Job? = null

    fun connectIfEnabled() {
        scope.launch {
            try {
                val settings = prefs.settings.first()
                if (!settings.hiveEnabled || settings.serverUrl.isBlank()) {
                    disconnect()
                    return@launch
                }
                val deviceId = prefs.ensureDeviceId()
                connectInternal(settings.copy(deviceId = deviceId))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    status = HiveConnectionStatus.ERROR,
                    lastError = "לא ניתן להתחבר לשרת Hive. בדוק את כתובת השרת והגדרות החיבור."
                )
            }
        }
    }

    fun disconnect() {
        reconnectJob?.cancel()
        webSocket?.close(1000, "Client disconnected")
        webSocket = null
        _state.value = _state.value.copy(
            status = HiveConnectionStatus.DISCONNECTED,
            lastError = null
        )
    }

    private fun connectInternal(settings: AppSettings) {
        reconnectJob?.cancel()
        webSocket?.close(1000, "Reconnecting")

        val wsUrl = toWebSocketUrl(settings.serverUrl) + "/ws/device"
        _state.value = _state.value.copy(
            status = HiveConnectionStatus.CONNECTING,
            lastError = null
        )

        val request = Request.Builder()
            .url(wsUrl)
            .addHeader("X-Device-Id", settings.deviceId)
            .addHeader("X-Device-Name", settings.deviceName)
            .apply {
                if (settings.apiKey.isNotBlank()) {
                    addHeader("Authorization", "Bearer ${settings.apiKey}")
                }
            }
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _state.value = _state.value.copy(
                    status = HiveConnectionStatus.CONNECTED,
                    lastError = null,
                    lastSyncAt = System.currentTimeMillis()
                )
                scope.launch {
                    sendHelloAndSimInventory(settings)
                    flushQueue(settings)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch {
                    handleServerMessage(text, settings)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.value = _state.value.copy(
                    status = HiveConnectionStatus.ERROR,
                    lastError = t.message ?: "Connection failed"
                )
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (_state.value.status != HiveConnectionStatus.DISCONNECTED) {
                    _state.value = _state.value.copy(status = HiveConnectionStatus.DISCONNECTED)
                    scheduleReconnect()
                }
            }
        })
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(8_000)
            val settings = prefs.settings.first()
            if (settings.hiveEnabled && settings.serverUrl.isNotBlank()) {
                val deviceId = prefs.ensureDeviceId()
                connectInternal(settings.copy(deviceId = deviceId))
            }
        }
    }

    private fun sendHelloAndSimInventory(settings: AppSettings) {
        val sims = simRepository.getActiveSims()
        val simsArray = JSONArray()
        sims.forEach { sim ->
            simsArray.put(
                JSONObject().apply {
                    put("subscriptionId", sim.subscriptionId)
                    put("slotIndex", sim.slotIndex)
                    put("displayName", sim.displayName)
                    put("carrierName", sim.carrierName)
                    put("phoneNumber", sim.phoneNumber)
                    put("iccId", sim.iccId)
                    put("isEmbedded", sim.isEmbedded)
                }
            )
        }

        val payload = JSONObject().apply {
            put("type", "device.hello")
            put("deviceId", settings.deviceId)
            put("deviceName", settings.deviceName)
            put("e2eEnabled", settings.e2eEnabled && settings.e2ePassphrase.isNotBlank())
            put("allowRemoteSend", settings.allowRemoteSend)
            put("sims", simsArray)
            put("timestamp", System.currentTimeMillis())
        }
        webSocket?.send(payload.toString())
    }

    suspend fun publishSmsEvent(
        eventType: String, // "sms.incoming" or "sms.outgoing"
        address: String,
        body: String,
        timestamp: Long,
        subscriptionId: Int,
        otpCode: String? = null,
        isSpam: Boolean = false
    ) {
        val settings = prefs.settings.first()
        if (!settings.hiveEnabled || settings.serverUrl.isBlank()) return
        if (eventType == "sms.incoming" && !settings.autoForwardIncoming) return

        val deviceId = prefs.ensureDeviceId()
        val sim = simRepository.getActiveSims().firstOrNull { it.subscriptionId == subscriptionId }

        val rawData = JSONObject().apply {
            put("address", address)
            put("body", body)
            put("timestamp", timestamp)
            put("subscriptionId", subscriptionId)
            put("simSlot", sim?.slotIndex ?: -1)
            put("simCarrier", sim?.carrierName.orEmpty())
            put("simNumber", sim?.phoneNumber.orEmpty())
            if (otpCode != null) put("otpCode", otpCode)
            put("isSpam", isSpam)
        }.toString()

        val envelope = JSONObject().apply {
            put("type", eventType)
            put("deviceId", deviceId)
            put("deviceName", settings.deviceName)
            put("timestamp", timestamp)
            if (settings.e2eEnabled && settings.e2ePassphrase.isNotBlank()) {
                put("encrypted", true)
                put("ciphertext", HiveCrypto.encryptText(rawData, settings.e2ePassphrase))
            } else {
                put("encrypted", false)
                put("data", JSONObject(rawData))
            }
        }.toString()

        val sent = webSocket?.send(envelope) == true
        if (sent) {
            _state.value = _state.value.copy(
                lastSyncAt = System.currentTimeMillis(),
                sentToServerCount = _state.value.sentToServerCount + 1
            )
        } else {
            db.syncQueueDao().enqueue(
                SyncQueueEntity(
                    eventType = eventType,
                    payloadJson = envelope
                )
            )
        }
    }

    suspend fun flushQueue(settings: AppSettings? = null) {
        val cfg = settings ?: prefs.settings.first()
        if (!cfg.hiveEnabled || cfg.serverUrl.isBlank()) return

        val pending = db.syncQueueDao().getPending(50)
        for (item in pending) {
            val wsSent = webSocket?.send(item.payloadJson) == true
            if (wsSent) {
                db.syncQueueDao().remove(item.id)
                _state.value = _state.value.copy(
                    lastSyncAt = System.currentTimeMillis(),
                    sentToServerCount = _state.value.sentToServerCount + 1
                )
            } else {
                val httpOk = postEventHttp(cfg, item.payloadJson)
                if (httpOk) {
                    db.syncQueueDao().remove(item.id)
                    _state.value = _state.value.copy(
                        lastSyncAt = System.currentTimeMillis(),
                        sentToServerCount = _state.value.sentToServerCount + 1
                    )
                } else {
                    db.syncQueueDao().markFailed(item.id, "Network unavailable")
                    break
                }
            }
        }
    }

    private fun postEventHttp(settings: AppSettings, payloadJson: String): Boolean {
        return runCatching {
            val url = settings.serverUrl.trimEnd('/') + "/api/v1/events"
            val req = Request.Builder()
                .url(url)
                .post(payloadJson.toRequestBody("application/json".toMediaType()))
                .addHeader("X-Device-Id", settings.deviceId)
                .apply {
                    if (settings.apiKey.isNotBlank()) {
                        addHeader("Authorization", "Bearer ${settings.apiKey}")
                    }
                }
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private suspend fun handleServerMessage(rawText: String, settings: AppSettings) {
        val json = runCatching { JSONObject(rawText) }.getOrNull() ?: return
        when (json.optString("type")) {
            "command.send_sms" -> {
                if (!settings.allowRemoteSend) return
                val commandId = json.optString("commandId")
                val payloadObj = if (json.optBoolean("encrypted", false)) {
                    val cipher = json.optString("ciphertext")
                    val decrypted = runCatching {
                        HiveCrypto.decryptText(cipher, settings.e2ePassphrase)
                    }.getOrNull() ?: return
                    JSONObject(decrypted)
                } else {
                    json.optJSONObject("data") ?: json
                }

                val to = payloadObj.optString("to")
                val body = payloadObj.optString("body")
                var subId = payloadObj.optInt("subscriptionId", -1)
                val slotIndex = payloadObj.optInt("slotIndex", -1)
                if (subId <= 0 && slotIndex >= 0) {
                    subId = simRepository.getActiveSims()
                        .firstOrNull { it.slotIndex == slotIndex }
                        ?.subscriptionId ?: -1
                }

                if (to.isNotBlank() && body.isNotBlank()) {
                    val result = smsRepository.sendSms(to, body, subId)
                    _state.value = _state.value.copy(
                        remoteCommandsHandled = _state.value.remoteCommandsHandled + 1,
                        lastSyncAt = System.currentTimeMillis()
                    )
                    val ack = JSONObject().apply {
                        put("type", "command.ack")
                        put("commandId", commandId)
                        put("success", result.isSuccess)
                        put("error", result.exceptionOrNull()?.message.orEmpty())
                    }
                    webSocket?.send(ack.toString())
                }
            }

            "command.sync_history" -> {
                val limit = json.optInt("limit", 40).coerceIn(1, 200)
                syncRecentHistory(limit)
            }
        }
    }

    suspend fun syncRecentHistory(limit: Int = 40): Result<Int> = runCatching {
        val settings = prefs.settings.first()
        require(settings.serverUrl.isNotBlank()) { "Server URL is empty" }
        val deviceId = prefs.ensureDeviceId()

        val threads = smsRepository.loadThreads(
            detectOtp = settings.otpAutoDetect,
            spamShieldEnabled = settings.spamShieldEnabled
        ).take(limit)

        val items = JSONArray()
        for (t in threads) {
            items.put(
                JSONObject().apply {
                    put("threadId", t.threadId)
                    put("address", t.address)
                    put("contactName", t.contactName.orEmpty())
                    put("snippet", t.snippet)
                    put("timestamp", t.timestamp)
                    put("unreadCount", t.unreadCount)
                    put("subscriptionId", t.subscriptionId)
                    put("detectedOtp", t.detectedOtp.orEmpty())
                    put("isSpam", t.isSpam)
                }
            )
        }

        val rawData = items.toString()
        val envelope = JSONObject().apply {
            put("type", "sms.history_batch")
            put("deviceId", deviceId)
            put("deviceName", settings.deviceName)
            put("timestamp", System.currentTimeMillis())
            if (settings.e2eEnabled && settings.e2ePassphrase.isNotBlank()) {
                put("encrypted", true)
                put("ciphertext", HiveCrypto.encryptText(rawData, settings.e2ePassphrase))
            } else {
                put("encrypted", false)
                put("threads", items)
            }
        }.toString()

        val sent = webSocket?.send(envelope) == true || postEventHttp(settings, envelope)
        require(sent) { "Failed to reach Hive server" }
        _state.value = _state.value.copy(lastSyncAt = System.currentTimeMillis())
        threads.size
    }

    suspend fun testConnection(serverUrl: String, apiKey: String): Result<String> = runCatching {
        val cleanUrl = serverUrl.trim().trimEnd('/')
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "כתובת שרת חייבת להתחיל ב-http:// או https://"
        }
        val req = Request.Builder()
            .url("$cleanUrl/api/v1/health")
            .apply {
                if (apiKey.isNotBlank()) addHeader("Authorization", "Bearer $apiKey")
            }
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string()?.take(120) ?: "OK"
        }
    }

    private fun toWebSocketUrl(httpUrl: String): String {
        val clean = httpUrl.trim().trimEnd('/')
        return when {
            clean.startsWith("https://") -> "wss://" + clean.removePrefix("https://")
            clean.startsWith("http://") -> "ws://" + clean.removePrefix("http://")
            else -> "ws://$clean"
        }
    }
}
