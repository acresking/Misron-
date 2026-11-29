package com.smshive.app

import android.app.Application
import com.smshive.app.data.db.AppDatabase
import com.smshive.app.data.db.MessageTemplateEntity
import com.smshive.app.data.prefs.AppPreferences
import com.smshive.app.hive.HiveSyncManager
import com.smshive.app.hive.HiveSyncService
import com.smshive.app.hive.HiveSyncWorker
import com.smshive.app.notifications.NotificationHelper
import com.smshive.app.telephony.SimRepository
import com.smshive.app.telephony.SmsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SmsHiveApp : Application() {

    lateinit var db: AppDatabase
        private set
    lateinit var prefs: AppPreferences
        private set
    lateinit var simRepository: SimRepository
        private set
    lateinit var smsRepository: SmsRepository
        private set
    lateinit var hiveSyncManager: HiveSyncManager
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        db = AppDatabase.getInstance(this)
        prefs = AppPreferences(this)
        simRepository = SimRepository(this)
        smsRepository = SmsRepository(this, db)
        hiveSyncManager = HiveSyncManager(this, db, prefs, smsRepository, simRepository)

        NotificationHelper.ensureChannels(this)
        HiveSyncWorker.schedule(this)

        appScope.launch {
            seedDefaultTemplates()
            val settings = prefs.settings.first()
            if (settings.hiveEnabled && settings.serverUrl.isNotBlank()) {
                HiveSyncService.start(this@SmsHiveApp)
            }
        }
    }

    private suspend fun seedDefaultTemplates() {
        val dao = db.messageTemplateDao()
        if (dao.count() == 0) {
            dao.insert(MessageTemplateEntity(title = "בדרך אליך", body = "היי, אני בדרך אליך, אגיע בעוד כ-10 דקות.", category = "אישי"))
            dao.insert(MessageTemplateEntity(title = "אחזור אליך", body = "לא יכול לדבר כרגע, אחזור אליך בהקדם.", category = "מהיר"))
            dao.insert(MessageTemplateEntity(title = "אישור קבלה", body = "תודה, ההודעה התקבלה ואטפל בזה.", category = "עבודה"))
            dao.insert(MessageTemplateEntity(title = "On my way", body = "Hey, I'm on my way and will be there shortly.", category = "English"))
        }
    }
}
