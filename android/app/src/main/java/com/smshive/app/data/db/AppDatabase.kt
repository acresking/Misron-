package com.smshive.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ThreadMetaEntity::class,
        ScheduledMessageEntity::class,
        MessageTemplateEntity::class,
        SpamRuleEntity::class,
        SyncQueueEntity::class,
        LocalMessageEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun threadMetaDao(): ThreadMetaDao
    abstract fun scheduledMessageDao(): ScheduledMessageDao
    abstract fun messageTemplateDao(): MessageTemplateDao
    abstract fun spamRuleDao(): SpamRuleDao
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun localMessageDao(): LocalMessageDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "sms_hive.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
