package com.smshive.app.data.model

enum class MessageStatus {
    PENDING,
    SENDING,
    SENT,
    DELIVERED,
    FAILED,
    RECEIVED
}

enum class SyncState {
    LOCAL_ONLY,
    QUEUED,
    SYNCED,
    FAILED
}

data class ThreadSummary(
    val threadId: Long,
    val address: String,
    val contactName: String?,
    val snippet: String,
    val timestamp: Long,
    val unreadCount: Int,
    val subscriptionId: Int,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val isVaulted: Boolean = false,
    val isBlocked: Boolean = false,
    val isSpam: Boolean = false,
    val isTrashed: Boolean = false,
    val preferredSubId: Int? = null,
    val detectedOtp: String? = null,
    val isMms: Boolean = false
) {
    val displayTitle: String
        get() = contactName?.takeIf { it.isNotBlank() } ?: address
}

data class ChatMessage(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val timestamp: Long,
    val isIncoming: Boolean,
    val status: MessageStatus,
    val subscriptionId: Int,
    val isMms: Boolean = false,
    val mediaUri: String? = null,
    val mediaMimeType: String? = null,
    val detectedOtp: String? = null,
    val isSpam: Boolean = false,
    val spamReason: String? = null,
    val mmsProviderId: Long? = null,
    val syncState: SyncState = SyncState.LOCAL_ONLY
)

data class DeviceContact(
    val name: String,
    val phoneNumber: String
)
