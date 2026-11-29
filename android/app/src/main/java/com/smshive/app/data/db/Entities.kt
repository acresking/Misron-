package com.smshive.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "thread_meta")
data class ThreadMetaEntity(
    @PrimaryKey val threadId: Long,
    val address: String,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val isVaulted: Boolean = false,
    val isBlocked: Boolean = false,
    val isSpam: Boolean = false,
    val isNotSpam: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long = 0L,
    val lastReadAt: Long = 0L,
    val preferredSubId: Int? = null,
    val isGroup: Boolean = false,
    val groupTitle: String = "",
    val groupMembers: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scheduled_messages")
data class ScheduledMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val address: String,
    val body: String,
    val scheduledAt: Long,
    val subscriptionId: Int = -1,
    val status: String = "PENDING", // PENDING, SENT, FAILED, CANCELLED
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "message_templates")
data class MessageTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val category: String = "General",
    val usageCount: Int = 0
)

@Entity(tableName = "spam_rules")
data class SpamRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val isRegex: Boolean = false,
    val isSenderRule: Boolean = true,
    val reason: String = "Custom rule",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_queue")
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: String, // "sms.incoming", "sms.outgoing", "sms.status", "sim.inventory"
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val retryCount: Int = 0,
    val lastError: String? = null
)

@Entity(tableName = "local_messages")
data class LocalMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val threadId: Long,
    val address: String,
    val body: String,
    val timestamp: Long,
    val subscriptionId: Int = -1,
    val mediaUri: String? = null,
    val mediaMimeType: String? = null,
    val isRcs: Boolean = false
)
