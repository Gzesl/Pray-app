package com.example

import com.example.model.AlarmTimeCalculator
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class IqamahAlarmTimeTest {

    private val today = LocalDate.of(2026, 12, 5)
    private val tomorrow = today.plusDays(1)
    private val ishaToday = LocalTime.of(18, 45)
    private val ishaTomorrow = LocalTime.of(18, 46)

    private val config = PrayerAlarmConfig(
        prayerType = PrayerType.ISHA,
        offsetMinutes = -10,
        iqamahEnabled = true,
        iqamahDelayMinutes = 20,
        iqamahReminderMinutes = 5,
    )

    @Test
    fun iqamahRingIsAdhanPlusDelayMinusReminder() {
        assertEquals(15, config.iqamahAlarmOffsetFromAdhan)
        val next = AlarmTimeCalculator.nextOccurrence(
            today, ishaToday, tomorrow, ishaTomorrow,
            config.iqamahAlarmOffsetFromAdhan,
            now = LocalDateTime.of(today, LocalTime.of(18, 0)),
        )
        assertEquals(LocalDateTime.of(today, LocalTime.of(19, 0)), next)
    }

    @Test
    fun iqamahRingStaysTodayAfterAdhanAlarmHasFired() {
        // 18:50: the "before Adhan" alarm (18:35) already fired, Iqamah ring (19:00) is still ahead
        val now = LocalDateTime.of(today, LocalTime.of(18, 50))
        val adhanNext = AlarmTimeCalculator.nextOccurrence(
            today, ishaToday, tomorrow, ishaTomorrow, config.offsetMinutes, now,
        )
        val iqamahNext = AlarmTimeCalculator.nextOccurrence(
            today, ishaToday, tomorrow, ishaTomorrow, config.iqamahAlarmOffsetFromAdhan, now,
        )
        assertEquals(LocalDateTime.of(tomorrow, LocalTime.of(18, 36)), adhanNext)
        assertEquals(LocalDateTime.of(today, LocalTime.of(19, 0)), iqamahNext)
        assertNotEquals(adhanNext, iqamahNext)
    }

    @Test
    fun iqamahRingRollsToTomorrowOncePassed() {
        val next = AlarmTimeCalculator.nextOccurrence(
            today, ishaToday, tomorrow, ishaTomorrow,
            config.iqamahAlarmOffsetFromAdhan,
            now = LocalDateTime.of(today, LocalTime.of(19, 0)),
        )
        assertEquals(LocalDateTime.of(tomorrow, LocalTime.of(19, 1)), next)
    }

    @Test
    fun reminderLargerThanDelayNeverRingsBeforeAdhan() {
        val odd = config.copy(iqamahDelayMinutes = 5, iqamahReminderMinutes = 15)
        assertEquals(0, odd.iqamahAlarmOffsetFromAdhan)
    }

    @Test
    fun iqamahAlarmHasItsOwnRequestCode() {
        PrayerType.entries.forEach { prayer ->
            val all = PrayerType.entries.map { it.alarmRequestCode }
            assertEquals(false, prayer.iqamahAlarmRequestCode in all)
        }
    }
}
