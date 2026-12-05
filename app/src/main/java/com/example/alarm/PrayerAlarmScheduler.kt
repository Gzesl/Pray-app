package com.example.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.MainActivity
import com.example.data.AlarmPreferencesRepository
import com.example.model.AlarmKind
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerTimelineItem
import com.example.model.PrayerType
import com.example.prayer.PrayerTimesRepository
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

data class PermissionStatus(
    val exactAlarmsGranted: Boolean,
    val notificationsGranted: Boolean,
    val batteryUnrestricted: Boolean,
)

class PrayerAlarmScheduler(
    private val context: Context,
    private val prefsRepo: AlarmPreferencesRepository = AlarmPreferencesRepository(context),
    private val prayerRepo: PrayerTimesRepository = PrayerTimesRepository(prefsRepo),
) {
    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    suspend fun scheduleAllAlarms(forceRefreshOnline: Boolean = false): List<PrayerTimelineItem> {
        val snapshot = prefsRepo.getSnapshot()
        val zoneId = runCatching { ZoneId.of(snapshot.location.timeZoneId) }
            .getOrElse { ZoneId.systemDefault() }
        val now = LocalDateTime.now(zoneId)
        val today = now.toLocalDate()
        val tomorrow = today.plusDays(1)

        val todayTimings = prayerRepo.getDailyTimings(
            date = today,
            location = snapshot.location,
            forceRefreshOnline = forceRefreshOnline,
        )
        val tomorrowTimings = prayerRepo.getDailyTimings(
            date = tomorrow,
            location = snapshot.location,
            forceRefreshOnline = forceRefreshOnline,
        )

        val timeline = prayerRepo.buildTimeline(
            todayTimings = todayTimings,
            tomorrowTimings = tomorrowTimings,
            configs = snapshot.configs,
            now = now,
        )

        timeline.forEach { item ->
            val prayer = item.prayerType
            val config = item.config

            // 1) Main alarm: Adhan time + "التنبيه قبل الأذان" offset
            if (config.enabled) {
                scheduleExactPrayerAlarm(
                    requestCode = prayer.alarmRequestCode,
                    triggerAtMillis = item.nextAlarmDateTime.atZone(zoneId).toInstant().toEpochMilli(),
                    prayerType = prayer,
                    config = config,
                    kind = AlarmKind.ADHAN,
                    snoozeCount = 0,
                    isTest = false,
                )
            } else {
                cancelAlarm(prayer.alarmRequestCode)
            }

            // 2) Independent second alarm: "التنبيه قبل الإقامة" (own request code)
            val iqamahAt = item.nextIqamahAlarmDateTime
            if (config.enabled && config.iqamahEnabled && iqamahAt != null) {
                scheduleExactPrayerAlarm(
                    requestCode = prayer.iqamahAlarmRequestCode,
                    triggerAtMillis = iqamahAt.atZone(zoneId).toInstant().toEpochMilli(),
                    prayerType = prayer,
                    config = config,
                    kind = AlarmKind.IQAMAH,
                    snoozeCount = 0,
                    isTest = false,
                )
            } else {
                cancelAlarm(prayer.iqamahAlarmRequestCode)
            }
        }

        scheduleMidnightRollover(today.plusDays(1), zoneId)
        ensurePeriodicWorkScheduled()
        prefsRepo.markAlarmsScheduledNow()
        return timeline
    }

    fun scheduleSnoozeAlarm(
        prayerType: PrayerType,
        config: PrayerAlarmConfig,
        nextSnoozeCount: Int,
        kind: AlarmKind = AlarmKind.ADHAN,
    ) {
        val triggerAtMillis = System.currentTimeMillis() +
            TimeUnit.MINUTES.toMillis(config.snoozeDurationMinutes.coerceAtLeast(1).toLong())
        val base = if (kind == AlarmKind.IQAMAH) IQAMAH_SNOOZE_REQUEST_CODE_BASE else SNOOZE_REQUEST_CODE_BASE
        scheduleExactPrayerAlarm(
            requestCode = base + prayerType.ordinal,
            triggerAtMillis = triggerAtMillis,
            prayerType = prayerType,
            config = config,
            kind = kind,
            snoozeCount = nextSnoozeCount,
            isTest = false,
        )
    }

    fun triggerTestAlarm(config: PrayerAlarmConfig) {
        val intent = Intent(context, AlarmRingingService::class.java).apply {
            action = AlarmRingingService.ACTION_START_ALARM
            putAlarmExtras(config, AlarmKind.ADHAN, snoozeCount = 0, isTest = true)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    private fun scheduleExactPrayerAlarm(
        requestCode: Int,
        triggerAtMillis: Long,
        prayerType: PrayerType,
        config: PrayerAlarmConfig,
        kind: AlarmKind,
        snoozeCount: Int,
        isTest: Boolean,
    ) {
        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_FIRE_PRAYER_ALARM
            putAlarmExtras(config.copy(prayerType = prayerType), kind, snoozeCount, isTest)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val showAppIntent = PendingIntent.getActivity(
            context,
            requestCode + 500,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        if (canScheduleExactAlarms(context)) {
            // setAlarmClock ensures maximum One UI / Doze reliability and shows status bar clock
            val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showAppIntent)
            alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent,
            )
        }
    }

    /**
     * For [AlarmKind.ADHAN] the label/minutes are the main reminder and "before Adhan" offset;
     * for [AlarmKind.IQAMAH] they are the Iqamah label and "minutes before Iqamah".
     */
    private fun Intent.putAlarmExtras(
        config: PrayerAlarmConfig,
        kind: AlarmKind,
        snoozeCount: Int,
        isTest: Boolean,
    ) {
        val isIqamah = kind == AlarmKind.IQAMAH
        putExtra(EXTRA_PRAYER_ID, config.prayerType.id)
        putExtra(EXTRA_ALARM_KIND, kind.id)
        putExtra(EXTRA_CUSTOM_LABEL, if (isIqamah) config.iqamahLabel else config.customLabel)
        putExtra(EXTRA_OFFSET_MINUTES, if (isIqamah) config.iqamahReminderMinutes else config.offsetMinutes)
        putExtra(EXTRA_VIBRATION_ENABLED, config.vibrationEnabled)
        putExtra(EXTRA_SOUND_URI, config.soundUriString)
        putExtra(EXTRA_SNOOZE_DURATION, config.snoozeDurationMinutes)
        putExtra(EXTRA_SNOOZE_MAX_COUNT, config.snoozeMaxCount)
        putExtra(EXTRA_SNOOZE_CURRENT_COUNT, snoozeCount)
        putExtra(EXTRA_IS_TEST, isTest)
    }

    private fun scheduleMidnightRollover(nextDate: LocalDate, zoneId: ZoneId) {
        val rolloverTime = LocalDateTime.of(nextDate, LocalTime.of(0, 2))
        val triggerMillis = rolloverTime.atZone(zoneId).toInstant().toEpochMilli()
        val intent = Intent(context, DailyRescheduleReceiver::class.java).apply {
            action = ACTION_DAILY_ROLLOVER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ROLLOVER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (canScheduleExactAlarms(context)) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerMillis,
                pendingIntent,
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerMillis,
                pendingIntent,
            )
        }
    }

    private fun cancelAlarm(requestCode: Int) {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_FIRE_PRAYER_ALARM
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun ensurePeriodicWorkScheduled() {
        runCatching {
            if (!androidx.work.WorkManager.isInitialized()) {
                androidx.work.WorkManager.initialize(
                    context.applicationContext,
                    androidx.work.Configuration.Builder().build(),
                )
            }
            val request = PeriodicWorkRequestBuilder<DailyRescheduleWorker>(12, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                DAILY_WORKER_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    companion object {
        const val ACTION_FIRE_PRAYER_ALARM = "com.example.action.FIRE_PRAYER_ALARM"
        const val ACTION_DAILY_ROLLOVER = "com.example.action.DAILY_ROLLOVER"
        const val EXTRA_PRAYER_ID = "extra_prayer_id"
        const val EXTRA_CUSTOM_LABEL = "extra_custom_label"
        const val EXTRA_OFFSET_MINUTES = "extra_offset_minutes"
        const val EXTRA_VIBRATION_ENABLED = "extra_vibration_enabled"
        const val EXTRA_SOUND_URI = "extra_sound_uri"
        const val EXTRA_SNOOZE_DURATION = "extra_snooze_duration"
        const val EXTRA_SNOOZE_MAX_COUNT = "extra_snooze_max_count"
        const val EXTRA_SNOOZE_CURRENT_COUNT = "extra_snooze_current_count"
        const val EXTRA_IS_TEST = "extra_is_test"
        const val EXTRA_ALARM_KIND = "extra_alarm_kind"

        private const val SNOOZE_REQUEST_CODE_BASE = 2000
        private const val IQAMAH_SNOOZE_REQUEST_CODE_BASE = 2010
        private const val ROLLOVER_REQUEST_CODE = 2099
        private const val DAILY_WORKER_NAME = "daily_prayer_alarm_reschedule_work"

        fun canScheduleExactAlarms(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                am.canScheduleExactAlarms()
            } else {
                true
            }
        }

        fun areNotificationsGranted(context: Context): Boolean {
            val channelEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            return channelEnabled && runtimeGranted
        }

        fun isBatteryUnrestricted(context: Context): Boolean {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            return pm.isIgnoringBatteryOptimizations(context.packageName)
        }

        fun readPermissionStatus(context: Context): PermissionStatus = PermissionStatus(
            exactAlarmsGranted = canScheduleExactAlarms(context),
            notificationsGranted = areNotificationsGranted(context),
            batteryUnrestricted = isBatteryUnrestricted(context),
        )
    }
}
