package com.smshive.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ThreadMetaDao {
    @Query("SELECT * FROM thread_meta")
    fun observeAll(): Flow<List<ThreadMetaEntity>>

    @Query("SELECT * FROM thread_meta")
    suspend fun getAll(): List<ThreadMetaEntity>

    @Query("SELECT * FROM thread_meta WHERE threadId = :threadId LIMIT 1")
    suspend fun getById(threadId: Long): ThreadMetaEntity?

    @Query("SELECT * FROM thread_meta WHERE address = :address LIMIT 1")
    suspend fun getByAddress(address: String): ThreadMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: ThreadMetaEntity)

    @Query("UPDATE thread_meta SET isPinned = :pinned, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setPinned(threadId: Long, pinned: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE thread_meta SET isArchived = :archived, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setArchived(threadId: Long, archived: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE thread_meta SET isVaulted = :vaulted, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setVaulted(threadId: Long, vaulted: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE thread_meta SET isBlocked = :blocked, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setBlocked(threadId: Long, blocked: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE thread_meta SET isSpam = :spam, isNotSpam = :notSpam, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setSpamStatus(threadId: Long, spam: Boolean, notSpam: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE thread_meta SET isTrashed = :trashed, trashedAt = :trashedAt, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setTrashed(threadId: Long, trashed: Boolean, trashedAt: Long = if (trashed) System.currentTimeMillis() else 0L, now: Long = System.currentTimeMillis())

    @Query("UPDATE thread_meta SET lastReadAt = :readAt, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setLastReadAt(threadId: Long, readAt: Long = System.currentTimeMillis(), now: Long = System.currentTimeMillis())

    @Query("SELECT threadId FROM thread_meta WHERE isTrashed = 1")
    suspend fun getTrashedThreadIds(): List<Long>

    @Query("DELETE FROM thread_meta WHERE isTrashed = 1")
    suspend fun deleteAllTrashedMeta()

    @Query("UPDATE thread_meta SET isMuted = :muted, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setMuted(threadId: Long, muted: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE thread_meta SET preferredSubId = :subId, updatedAt = :now WHERE threadId = :threadId")
    suspend fun setPreferredSubId(threadId: Long, subId: Int?, now: Long = System.currentTimeMillis())
}

@Dao
interface ScheduledMessageDao {
    @Query("SELECT * FROM scheduled_messages ORDER BY scheduledAt ASC")
    fun observeAll(): Flow<List<ScheduledMessageEntity>>

    @Query("SELECT * FROM scheduled_messages WHERE status = 'PENDING' AND scheduledAt <= :now")
    suspend fun getDueMessages(now: Long): List<ScheduledMessageEntity>

    @Query("SELECT * FROM scheduled_messages WHERE status = 'PENDING'")
    suspend fun getAllPending(): List<ScheduledMessageEntity>

    @Insert
    suspend fun insert(entity: ScheduledMessageEntity): Long

    @Query("UPDATE scheduled_messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Delete
    suspend fun delete(entity: ScheduledMessageEntity)
}

@Dao
interface MessageTemplateDao {
    @Query("SELECT * FROM message_templates ORDER BY usageCount DESC, id ASC")
    fun observeAll(): Flow<List<MessageTemplateEntity>>

    @Insert
    suspend fun insert(template: MessageTemplateEntity): Long

    @Update
    suspend fun update(template: MessageTemplateEntity)

    @Delete
    suspend fun delete(template: MessageTemplateEntity)

    @Query("UPDATE message_templates SET usageCount = usageCount + 1 WHERE id = :id")
    suspend fun incrementUsage(id: Long)

    @Query("SELECT COUNT(*) FROM message_templates")
    suspend fun count(): Int
}

@Dao
interface SpamRuleDao {
    @Query("SELECT * FROM spam_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SpamRuleEntity>>

    @Query("SELECT * FROM spam_rules")
    suspend fun getAll(): List<SpamRuleEntity>

    @Insert
    suspend fun insert(rule: SpamRuleEntity): Long

    @Delete
    suspend fun delete(rule: SpamRuleEntity)
}

@Dao
interface SyncQueueDao {
    @Query("SELECT * FROM sync_queue ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPending(limit: Int = 50): List<SyncQueueEntity>

    @Query("SELECT COUNT(*) FROM sync_queue")
    fun observePendingCount(): Flow<Int>

    @Insert
    suspend fun enqueue(item: SyncQueueEntity): Long

    @Query("DELETE FROM sync_queue WHERE id = :id")
    suspend fun remove(id: Long)

    @Query("UPDATE sync_queue SET retryCount = retryCount + 1, lastError = :error WHERE id = :id")
    suspend fun markFailed(id: Long, error: String?)

    @Query("DELETE FROM sync_queue")
    suspend fun clearAll()
}

@Dao
interface LocalMessageDao {
    @Query("SELECT * FROM local_messages ORDER BY timestamp DESC")
    suspend fun getAll(): List<LocalMessageEntity>

    @Query("SELECT * FROM local_messages WHERE threadId = :threadId OR address = :address ORDER BY timestamp ASC")
    suspend fun getForThread(threadId: Long, address: String): List<LocalMessageEntity>

    @Insert
    suspend fun insert(msg: LocalMessageEntity): Long
}
