package com.example.alarm

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class DailyRescheduleWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            NotificationChannels.ensureCreated(applicationContext)
            PrayerAlarmScheduler(applicationContext).scheduleAllAlarms(
                forceRefreshOnline = true,
            )
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
