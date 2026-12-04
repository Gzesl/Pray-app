package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Recalculates and reschedules all 5 daily prayer alarms upon device boot,
 * time/timezone adjustments, date rollover, or app update.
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
            } finally {
                pendingResult.finish()
            }
        }
    }
}
