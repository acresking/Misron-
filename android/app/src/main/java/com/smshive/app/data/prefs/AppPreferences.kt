package com.smshive.app.data.prefs

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "sms_hive_prefs")

enum class ThemeMode {
    AMOLED, DARK, LIGHT, SYSTEM
}

enum class ChatWallpaper {
    DEFAULT, MIDNIGHT, OCEAN, EMERALD, SUNSET, AMOLED_PURE
}

enum class BubbleAccent {
    GOOGLE_BLUE, VIOLET, EMERALD, CORAL, AMBER
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val chatWallpaper: ChatWallpaper = ChatWallpaper.DEFAULT,
    val bubbleAccent: BubbleAccent = BubbleAccent.GOOGLE_BLUE,
    val userName: String = "",
    val userAvatarEmoji: String = "😎",
    val userPhotoUri: String = "",
    val otpAutoDetect: Boolean = true,
    val otpAutoCopy: Boolean = false,
    val spamShieldEnabled: Boolean = true,
    val vaultPinHash: String = "",
    val vaultBiometricEnabled: Boolean = true,
    val dismissDefaultSmsBanner: Boolean = false,
    val hiveEnabled: Boolean = false,
    val serverUrl: String = "",
    val deviceId: String = "",
    val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val apiKey: String = "",
    val e2eEnabled: Boolean = true,
    val e2ePassphrase: String = "",
    val autoForwardIncoming: Boolean = true,
    val allowRemoteSend: Boolean = true
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CHAT_WALLPAPER = stringPreferencesKey("chat_wallpaper")
        val BUBBLE_ACCENT = stringPreferencesKey("bubble_accent")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_AVATAR_EMOJI = stringPreferencesKey("user_avatar_emoji")
        val USER_PHOTO_URI = stringPreferencesKey("user_photo_uri")
        val OTP_AUTO_DETECT = booleanPreferencesKey("otp_auto_detect")
        val OTP_AUTO_COPY = booleanPreferencesKey("otp_auto_copy")
        val SPAM_SHIELD = booleanPreferencesKey("spam_shield")
        val VAULT_PIN_HASH = stringPreferencesKey("vault_pin_hash")
        val VAULT_BIOMETRIC = booleanPreferencesKey("vault_biometric")
        val DISMISS_DEFAULT_BANNER = booleanPreferencesKey("dismiss_default_banner")

        val HIVE_ENABLED = booleanPreferencesKey("hive_enabled")
        val SERVER_URL = stringPreferencesKey("server_url")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val API_KEY = stringPreferencesKey("api_key")
        val E2E_ENABLED = booleanPreferencesKey("e2e_enabled")
        val E2E_PASSPHRASE = stringPreferencesKey("e2e_passphrase")
        val AUTO_FORWARD_INCOMING = booleanPreferencesKey("auto_forward_incoming")
        val ALLOW_REMOTE_SEND = booleanPreferencesKey("allow_remote_send")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.SYSTEM
        val wallpaper = prefs[Keys.CHAT_WALLPAPER]?.let {
            runCatching { ChatWallpaper.valueOf(it) }.getOrNull()
        } ?: ChatWallpaper.DEFAULT
        val accent = prefs[Keys.BUBBLE_ACCENT]?.let {
            runCatching { BubbleAccent.valueOf(it) }.getOrNull()
        } ?: BubbleAccent.GOOGLE_BLUE

        AppSettings(
            themeMode = theme,
            chatWallpaper = wallpaper,
            bubbleAccent = accent,
            userName = prefs[Keys.USER_NAME] ?: "",
            userAvatarEmoji = prefs[Keys.USER_AVATAR_EMOJI] ?: "😎",
            userPhotoUri = prefs[Keys.USER_PHOTO_URI] ?: "",
            otpAutoDetect = prefs[Keys.OTP_AUTO_DETECT] ?: true,
            otpAutoCopy = prefs[Keys.OTP_AUTO_COPY] ?: false,
            spamShieldEnabled = prefs[Keys.SPAM_SHIELD] ?: true,
            vaultPinHash = prefs[Keys.VAULT_PIN_HASH] ?: "",
            vaultBiometricEnabled = prefs[Keys.VAULT_BIOMETRIC] ?: true,
            dismissDefaultSmsBanner = prefs[Keys.DISMISS_DEFAULT_BANNER] ?: false,
            hiveEnabled = prefs[Keys.HIVE_ENABLED] ?: false,
            serverUrl = prefs[Keys.SERVER_URL] ?: "",
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            deviceName = prefs[Keys.DEVICE_NAME] ?: "${Build.MANUFACTURER} ${Build.MODEL}",
            apiKey = prefs[Keys.API_KEY] ?: "",
            e2eEnabled = prefs[Keys.E2E_ENABLED] ?: true,
            e2ePassphrase = prefs[Keys.E2E_PASSPHRASE] ?: "",
            autoForwardIncoming = prefs[Keys.AUTO_FORWARD_INCOMING] ?: true,
            allowRemoteSend = prefs[Keys.ALLOW_REMOTE_SEND] ?: true
        )
    }

    suspend fun ensureDeviceId(): String {
        var existing = ""
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.DEVICE_ID]
            if (current.isNullOrBlank()) {
                val generated = "hive-${UUID.randomUUID().toString().take(8)}"
                prefs[Keys.DEVICE_ID] = generated
                existing = generated
            } else {
                existing = current
            }
        }
        return existing
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    fun chatAppearance(threadId: Long): Flow<Pair<ChatWallpaper, BubbleAccent>?> = context.dataStore.data.map { prefs ->
        val wallpaper = prefs[stringPreferencesKey("chat_wallpaper_$threadId")] ?: return@map null
        val accent = prefs[stringPreferencesKey("bubble_accent_$threadId")] ?: return@map null
        runCatching { ChatWallpaper.valueOf(wallpaper) to BubbleAccent.valueOf(accent) }.getOrNull()
    }

    suspend fun setChatAppearance(threadId: Long, wallpaper: ChatWallpaper, accent: BubbleAccent) {
        context.dataStore.edit {
            it[stringPreferencesKey("chat_wallpaper_$threadId")] = wallpaper.name
            it[stringPreferencesKey("bubble_accent_$threadId")] = accent.name
        }
    }

    fun starredMessages(threadId: Long): Flow<Set<Long>> = context.dataStore.data.map { prefs ->
        prefs[stringSetPreferencesKey("starred_messages_$threadId")].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun starredIndex(): Flow<Map<Long, Set<Long>>> = context.dataStore.data.map { prefs ->
        prefs.asMap().entries.mapNotNull { (key, value) ->
            val threadId = key.name.takeIf { it.startsWith("starred_messages_") }
                ?.removePrefix("starred_messages_")?.toLongOrNull() ?: return@mapNotNull null
            val ids = (value as? Set<*>)?.mapNotNull { (it as? String)?.toLongOrNull() }.orEmpty().toSet()
            if (ids.isEmpty()) null else threadId to ids
        }.toMap()
    }

    suspend fun toggleStarredMessage(threadId: Long, messageId: Long) {
        val key = stringSetPreferencesKey("starred_messages_$threadId")
        val value = messageId.toString()
        context.dataStore.edit { prefs ->
            val previous = prefs[key].orEmpty()
            val updated = if (value in previous) previous - value else previous + value
            if (updated.isEmpty()) prefs.remove(key) else prefs[key] = updated
        }
    }

    suspend fun setUserProfile(name: String, avatarEmoji: String, photoUri: String) {
        context.dataStore.edit {
            it[Keys.USER_NAME] = name.trim()
            it[Keys.USER_AVATAR_EMOJI] = avatarEmoji
            it[Keys.USER_PHOTO_URI] = photoUri
        }
    }

    suspend fun setOtpSettings(autoDetect: Boolean, autoCopy: Boolean) {
        context.dataStore.edit {
            it[Keys.OTP_AUTO_DETECT] = autoDetect
            it[Keys.OTP_AUTO_COPY] = autoCopy
        }
    }

    suspend fun setSpamShield(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPAM_SHIELD] = enabled }
    }

    suspend fun setVaultPinHash(hash: String) {
        context.dataStore.edit { it[Keys.VAULT_PIN_HASH] = hash }
    }

    suspend fun setVaultBiometric(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VAULT_BIOMETRIC] = enabled }
    }

    suspend fun setDismissDefaultSmsBanner(dismiss: Boolean) {
        context.dataStore.edit { it[Keys.DISMISS_DEFAULT_BANNER] = dismiss }
    }

    suspend fun updateHiveConfig(
        enabled: Boolean,
        serverUrl: String,
        deviceName: String,
        apiKey: String,
        e2eEnabled: Boolean,
        e2ePassphrase: String,
        autoForwardIncoming: Boolean,
        allowRemoteSend: Boolean
    ) {
        context.dataStore.edit {
            it[Keys.HIVE_ENABLED] = enabled
            it[Keys.SERVER_URL] = serverUrl.trim().trimEnd('/')
            it[Keys.DEVICE_NAME] = deviceName.trim()
            it[Keys.API_KEY] = apiKey.trim()
            it[Keys.E2E_ENABLED] = e2eEnabled
            it[Keys.E2E_PASSPHRASE] = e2ePassphrase
            it[Keys.AUTO_FORWARD_INCOMING] = autoForwardIncoming
            it[Keys.ALLOW_REMOTE_SEND] = allowRemoteSend
        }
    }
}
