package com.example.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.MainActivity
import com.example.data.AlarmPreferencesRepository
import com.example.model.AlarmKind
import com.example.model.AlarmTimeCalculator
import com.example.model.AlertSound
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

        val millisOf = { t: LocalDateTime -> t.atZone(zoneId).toInstant().toEpochMilli() }
        timeline.forEach { item ->
            val prayer = item.prayerType
            val config = item.config

            // 1) Main alarm: Adhan time + "التنبيه قبل الأذان" offset
            if (config.enabled) {
                val adhanAt = item.nextAlarmDateTime.minusMinutes(config.offsetMinutes.toLong())
                scheduleExactPrayerAlarm(
                    requestCode = prayer.alarmRequestCode,
                    triggerAtMillis = millisOf(item.nextAlarmDateTime),
                    extras = alarmExtras(config, AlarmKind.ADHAN, eventTimeMillis = millisOf(adhanAt)),
                )
            } else {
                cancelAlarm(prayer.alarmRequestCode)
            }

            // 2) Independent second alarm: "التنبيه قبل الإقامة" (own request code)
            val iqamahAt = item.nextIqamahAlarmDateTime
            if (config.enabled && config.iqamahEnabled && iqamahAt != null) {
                val iqamahTime = iqamahAt.plusMinutes(config.iqamahReminderMinutes.toLong())
                scheduleExactPrayerAlarm(
                    requestCode = prayer.iqamahAlarmRequestCode,
                    triggerAtMillis = millisOf(iqamahAt),
                    extras = alarmExtras(config, AlarmKind.IQAMAH, eventTimeMillis = millisOf(iqamahTime)),
                )
            } else {
                cancelAlarm(prayer.iqamahAlarmRequestCode)
            }

            // 3) Adhan audio exactly at prayer time (only when the main alarm is not already there)
            if (config.enabled && config.needsSeparateAdhanCall) {
                val adhanCallAt = AlarmTimeCalculator.nextOccurrence(
                    todayDate = todayTimings.date,
                    todayAdhan = todayTimings.timeFor(prayer),
                    tomorrowDate = tomorrowTimings.date,
                    tomorrowAdhan = tomorrowTimings.timeFor(prayer),
                    offsetMinutes = 0,
                    now = now,
                )
                scheduleExactPrayerAlarm(
                    requestCode = prayer.adhanCallRequestCode,
                    triggerAtMillis = millisOf(adhanCallAt),
                    extras = alarmExtras(config, AlarmKind.ADHAN_CALL, eventTimeMillis = millisOf(adhanCallAt)),
                )
            } else {
                cancelAlarm(prayer.adhanCallRequestCode)
            }
        }

        scheduleMidnightRollover(today.plusDays(1), zoneId)
        ensurePeriodicWorkScheduled()
        prefsRepo.markAlarmsScheduledNow()
        return timeline
    }

    /** Re-schedules the ringing alarm (same label, sound, kind, event time) after the snooze delay. */
    fun scheduleSnoozeAlarm(
        ringingExtras: Bundle,
        prayerType: PrayerType,
        kind: AlarmKind,
        snoozeMinutes: Int,
        nextSnoozeCount: Int,
    ) {
        val triggerAtMillis = System.currentTimeMillis() +
            TimeUnit.MINUTES.toMillis(snoozeMinutes.coerceAtLeast(1).toLong())
        val base = if (kind == AlarmKind.IQAMAH) IQAMAH_SNOOZE_REQUEST_CODE_BASE else SNOOZE_REQUEST_CODE_BASE
        val extras = Bundle(ringingExtras).apply {
            putInt(EXTRA_SNOOZE_CURRENT_COUNT, nextSnoozeCount)
            putBoolean(EXTRA_IS_TEST, false)
        }
        scheduleExactPrayerAlarm(
            requestCode = base + prayerType.ordinal,
            triggerAtMillis = triggerAtMillis,
            extras = extras,
        )
    }

    fun triggerTestAlarm(config: PrayerAlarmConfig) {
        val intent = Intent(context, AlarmRingingService::class.java).apply {
            action = AlarmRingingService.ACTION_START_ALARM
            putExtras(alarmExtras(config, AlarmKind.ADHAN, eventTimeMillis = 0L, isTest = true))
        }
        ContextCompat.startForegroundService(context, intent)
    }

    private fun scheduleExactPrayerAlarm(
        requestCode: Int,
        triggerAtMillis: Long,
        extras: Bundle,
    ) {
        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_FIRE_PRAYER_ALARM
            putExtras(extras)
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

        // setAlarmClock gives the best One UI / Doze reliability and shows the status-bar clock.
        // If the exact-alarm permission is missing or revoked meanwhile, fall back to an inexact
        // alarm instead of throwing (the permission broadcast reschedules exactly once granted).
        val exactScheduled = canScheduleExactAlarms(context) && runCatching {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showAppIntent), pendingIntent)
        }.isSuccess
        if (!exactScheduled) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent,
            )
        }
    }

    /**
     * Extras understood by the ringing service. [eventTimeMillis] is the Adhan / Iqamah moment the
     * alarm counts down to (0 = none). Label/minutes are the main reminder and "before Adhan"
     * offset for [AlarmKind.ADHAN], and the Iqamah label and "minutes before Iqamah" for
     * [AlarmKind.IQAMAH].
     */
    private fun alarmExtras(
        config: PrayerAlarmConfig,
        kind: AlarmKind,
        eventTimeMillis: Long,
        isTest: Boolean = false,
    ): Bundle = Bundle().apply {
        val isIqamah = kind == AlarmKind.IQAMAH
        val soundMode = when (kind) {
            AlarmKind.ADHAN_CALL -> AlertSound.ADHAN
            AlarmKind.IQAMAH -> AlertSound.TONE // never the Adhan before Iqamah
            AlarmKind.ADHAN -> if (config.mainAlarmPlaysAdhan) AlertSound.ADHAN else AlertSound.TONE
        }
        putString(EXTRA_PRAYER_ID, config.prayerType.id)
        putString(EXTRA_ALARM_KIND, kind.id)
        putString(EXTRA_CUSTOM_LABEL, if (isIqamah) config.iqamahLabel else config.customLabel)
        putInt(EXTRA_OFFSET_MINUTES, if (isIqamah) config.iqamahReminderMinutes else config.offsetMinutes)
        putBoolean(EXTRA_VIBRATION_ENABLED, config.vibrationEnabled)
        putString(EXTRA_SOUND_URI, config.soundUriString)
        putString(EXTRA_SOUND_MODE, soundMode.id)
        putLong(EXTRA_EVENT_TIME_MILLIS, eventTimeMillis)
        putInt(EXTRA_SNOOZE_DURATION, config.snoozeDurationMinutes)
        // No snoozing the call to prayer itself
        putInt(EXTRA_SNOOZE_MAX_COUNT, if (kind == AlarmKind.ADHAN_CALL) 0 else config.snoozeMaxCount)
        putInt(EXTRA_SNOOZE_CURRENT_COUNT, 0)
        putBoolean(EXTRA_IS_TEST, isTest)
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
        val exactScheduled = canScheduleExactAlarms(context) && runCatching {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        }.isSuccess
        if (!exactScheduled) {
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
        const val EXTRA_SOUND_MODE = "extra_sound_mode"
        const val EXTRA_EVENT_TIME_MILLIS = "extra_event_time_millis"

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
