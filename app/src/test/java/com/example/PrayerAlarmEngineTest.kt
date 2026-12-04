package com.example

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.alarm.PrayerAlarmScheduler
import com.example.data.AlarmPreferencesRepository
import com.example.model.DailyPrayerTimings
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerTimeSource
import com.example.model.PrayerType
import com.example.model.PresetCities
import com.example.prayer.PrayerTimesRepository
import com.example.prayer.UmmAlQuraCalculator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrayerAlarmEngineTest {

    @Test
    fun `umm al qura calculator produces ordered daily times and shifts across days`() {
        val makkah = PresetCities.DEFAULT
        val zone = ZoneId.of(makkah.timeZoneId)
        val winter = UmmAlQuraCalculator.calculate(
            date = LocalDate.of(2026, 12, 4),
            latitude = makkah.latitude,
            longitude = makkah.longitude,
            zoneId = zone,
        )
        val summer = UmmAlQuraCalculator.calculate(
            date = LocalDate.of(2026, 6, 21),
            latitude = makkah.latitude,
            longitude = makkah.longitude,
            zoneId = zone,
        )

        assertTrue(winter.fajr < winter.dhuhr)
        assertTrue(winter.dhuhr < winter.asr)
        assertTrue(winter.asr < winter.maghrib)
        assertTrue(winter.maghrib < winter.isha)
        // Standard Umm Al-Qura Isha = Maghrib + 90 minutes
        assertEquals(winter.maghrib.plusMinutes(90), winter.isha)
        // Seasonal prayer time shift
        assertTrue(summer.fajr < winter.fajr)
        assertTrue(summer.maghrib > winter.maghrib)
    }

    @Test
    fun `timeline computes 20-minute pre-adhan offset and rolls over passed prayers to tomorrow`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PrayerTimesRepository(AlarmPreferencesRepository(context))

        val today = LocalDate.of(2026, 12, 4)
        val tomorrow = today.plusDays(1)

        val todayTimings = DailyPrayerTimings(
            date = today,
            fajr = LocalTime.of(5, 15),
            dhuhr = LocalTime.of(12, 15),
            asr = LocalTime.of(15, 25),
            maghrib = LocalTime.of(17, 45),
            isha = LocalTime.of(19, 15),
            hijriDateDisplay = "",
            source = PrayerTimeSource.OFFLINE_ASTRONOMICAL,
        )
        val tomorrowTimings = DailyPrayerTimings(
            date = tomorrow,
            fajr = LocalTime.of(5, 16), // Shifted +1 min next day
            dhuhr = LocalTime.of(12, 16),
            asr = LocalTime.of(15, 26),
            maghrib = LocalTime.of(17, 46),
            isha = LocalTime.of(19, 16),
            hijriDateDisplay = "",
            source = PrayerTimeSource.OFFLINE_ASTRONOMICAL,
        )

        val configs = PrayerType.entries.associateWith { PrayerAlarmConfig(it) }
        // Current time is 06:00 (Fajr 04:55 alarm already passed, Dhuhr 11:55 alarm is next)
        val now = LocalDateTime.of(today, LocalTime.of(6, 0))
        val timeline = repo.buildTimeline(todayTimings, tomorrowTimings, configs, now)

        val fajrItem = timeline.first { it.prayerType == PrayerType.FAJR }
        val dhuhrItem = timeline.first { it.prayerType == PrayerType.DHUHR }

        assertEquals(LocalTime.of(4, 55), fajrItem.displayAlarmTime)
        assertTrue(fajrItem.isScheduledForTomorrow)
        assertEquals(LocalDateTime.of(tomorrow, LocalTime.of(4, 56)), fajrItem.nextAlarmDateTime)
        assertFalse(fajrItem.isNextAlarm)

        assertEquals(LocalTime.of(11, 55), dhuhrItem.displayAlarmTime)
        assertFalse(dhuhrItem.isScheduledForTomorrow)
        assertTrue(dhuhrItem.isNextAlarm)
    }

    @Test
    fun `scheduler arms exact alarms in AlarmManager`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = AlarmPreferencesRepository(context)
        val prayerRepo = PrayerTimesRepository(prefs)
        val scheduler = PrayerAlarmScheduler(context, prefs, prayerRepo)

        val timeline = scheduler.scheduleAllAlarms(forceRefreshOnline = false)
        assertEquals(5, timeline.size)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = shadowOf(alarmManager)
        assertNotNull(shadowAlarmManager.peekNextScheduledAlarm())
        assertTrue(shadowAlarmManager.scheduledAlarms.isNotEmpty())
    }
}
