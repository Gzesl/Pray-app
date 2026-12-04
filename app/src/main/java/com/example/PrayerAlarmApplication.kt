package com.example

import android.app.Application
import com.example.alarm.NotificationChannels
import com.example.alarm.PrayerAlarmScheduler
import com.example.update.UpdateCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PrayerAlarmApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)
        val scheduler = PrayerAlarmScheduler(this)
        scheduler.ensurePeriodicWorkScheduled()
        UpdateCheckWorker.ensureChannel(this)
        UpdateCheckWorker.schedule(this)
        appScope.launch {
            runCatching { scheduler.scheduleAllAlarms(forceRefreshOnline = false) }
        }
    }
}
