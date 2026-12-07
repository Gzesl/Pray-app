package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "DailyPrayerAlarm:AlarmReceiverWakeLock",
        ).apply {
            acquire(15_000L)
        }

        val serviceIntent = Intent(context, AlarmRingingService::class.java).apply {
            action = AlarmRingingService.ACTION_START_ALARM
            putExtras(intent)
        }
        // Never let a refused service start crash the receiver; rescheduling below still runs.
        runCatching { ContextCompat.startForegroundService(context, serviceIntent) }

        // Immediately schedule tomorrow's occurrence for this prayer
        val isTest = intent.getBooleanExtra(PrayerAlarmScheduler.EXTRA_IS_TEST, false)
        val snoozeCount = intent.getIntExtra(PrayerAlarmScheduler.EXTRA_SNOOZE_CURRENT_COUNT, 0)
        if (!isTest && snoozeCount == 0) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    runCatching {
                        PrayerAlarmScheduler(context.applicationContext).scheduleAllAlarms(
                            forceRefreshOnline = false,
                        )
                    }
                } finally {
                    if (wakeLock.isHeld) wakeLock.release()
                    pendingResult.finish()
                }
            }
        } else if (wakeLock.isHeld) {
            wakeLock.release()
        }
    }
}
