package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Recalculates and reschedules all 5 daily prayer alarms upon device boot,
 * time/timezone adjustments, date rollover, app update, or when the exact-alarm
 * permission is granted.
 */
class DailyRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationChannels.ensureCreated(context.applicationContext)
                PrayerAlarmScheduler(context.applicationContext).scheduleAllAlarms(
                    forceRefreshOnline = false,
                )
            } catch (_: Exception) {
                // The periodic worker retries later; a receiver must never crash the app.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
