package com.smshive.app

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CancellationException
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
        runCatching { HiveSyncWorker.schedule(this) }.onFailure {
            Log.w("Misron", "Could not schedule background sync", it)
        }

        appScope.launch {
            try {
                seedDefaultTemplates()
                val settings = prefs.settings.first()
                if (settings.hiveEnabled && settings.serverUrl.isNotBlank()) {
                    HiveSyncService.start(this@SmsHiveApp)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("Misron", "Could not initialize templates or resume sync", error)
            }
        }
    }

    private suspend fun seedDefaultTemplates() {
        val dao = db.messageTemplateDao()
        if (dao.count() <= 4) {
            val defaults = listOf(
                MessageTemplateEntity(title = "בדרך אליך", body = "היי, אני בדרך אליך, אגיע בעוד כ-10 דקות.", category = "אישי"),
                MessageTemplateEntity(title = "אחזור אליך", body = "לא יכול לדבר כרגע, אחזור אליך בהקדם.", category = "מהיר"),
                MessageTemplateEntity(title = "אישור קבלה", body = "תודה, ההודעה התקבלה ואטפל בזה.", category = "עבודה"),
                MessageTemplateEntity(title = "נוהג עכשיו", body = "אני בנהיגה כרגע, אכתוב לך שאעצור.", category = "נהיגה"),
                MessageTemplateEntity(title = "בפגישה", body = "נמצא בפגישה כרגע, אתפנה בעוד כחצי שעה.", category = "עבודה"),
                MessageTemplateEntity(title = "כבר יורד", body = "הגעתי, אני למטה!", category = "אישי"),
                MessageTemplateEntity(title = "שלח מיקום", body = "אפשר לשלוח לי מיקום בבקשה?", category = "מהיר"),
                MessageTemplateEntity(title = "הכל בסדר", body = "הכל בסדר, תודה ששאלת!", category = "אישי"),
                MessageTemplateEntity(title = "איחור קל", body = "מאחר ב-10 דקות, סליחה על העיכוב.", category = "מהיר"),
                MessageTemplateEntity(title = "כתובת למשלוח", body = "אפשר להשאיר את החבילה ליד הדלת, תודה!", category = "קניות"),
                MessageTemplateEntity(title = "תודה רבה", body = "תודה רבה, מעריך את זה מאוד!", category = "אישי"),
                MessageTemplateEntity(title = "נדבר בערב", body = "נדבר הערב כשאתפנה.", category = "אישי"),
                MessageTemplateEntity(title = "On my way", body = "Hey, I'm on my way and will be there shortly.", category = "English"),
                MessageTemplateEntity(title = "Call you back", body = "Can't talk right now, I'll call you back soon.", category = "English")
            )
            defaults.forEach { dao.insert(it) }
        }
    }
}
