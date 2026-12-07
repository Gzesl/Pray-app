package com.example

import com.example.model.AlarmKind
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerTimelineItem
import com.example.model.PrayerType
import com.example.model.UpcomingEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class UpcomingEventsTest {

    private val today = LocalDate.of(2026, 12, 7)

    private fun item(
        adhan: LocalTime,
        config: PrayerAlarmConfig,
        nextAlarm: LocalDateTime,
        nextIqamah: LocalDateTime? = null,
    ) = PrayerTimelineItem(
        prayerType = config.prayerType,
        adhanTime = adhan,
        nextAlarmDateTime = nextAlarm,
        displayAlarmTime = nextAlarm.toLocalTime(),
        isScheduledForTomorrow = nextAlarm.toLocalDate() != today,
        isTodayAdhanPassed = false,
        isNextAlarm = false,
        config = config,
        nextIqamahAlarmDateTime = nextIqamah,
    )

    @Test
    fun iqamahAlertComesBeforeNextPrayerAlarm() {
        val now = LocalDateTime.of(today, LocalTime.of(12, 10))
        val dhuhr = item(
            adhan = LocalTime.of(12, 0),
            config = PrayerAlarmConfig(PrayerType.DHUHR, iqamahEnabled = true),
            nextAlarm = LocalDateTime.of(today.plusDays(1), LocalTime.of(11, 50)),
            nextIqamah = LocalDateTime.of(today, LocalTime.of(12, 15)),
        )
        val asr = item(
            adhan = LocalTime.of(15, 20),
            config = PrayerAlarmConfig(PrayerType.ASR),
            nextAlarm = LocalDateTime.of(today, LocalTime.of(15, 10)),
        )
        val next = UpcomingEvents.next(listOf(dhuhr, asr), now)!!
        assertEquals(AlarmKind.IQAMAH, next.kind)
        assertEquals(PrayerType.DHUHR, next.prayerType)
    }

    @Test
    fun separateAdhanCallIsCounted() {
        val now = LocalDateTime.of(today, LocalTime.of(15, 12))
        val asr = item(
            adhan = LocalTime.of(15, 20),
            config = PrayerAlarmConfig(PrayerType.ASR, offsetMinutes = -10, adhanCallEnabled = true),
            nextAlarm = LocalDateTime.of(today.plusDays(1), LocalTime.of(15, 10)),
        )
        val next = UpcomingEvents.next(listOf(asr), now)!!
        assertEquals(AlarmKind.ADHAN_CALL, next.kind)
        assertEquals(LocalDateTime.of(today, LocalTime.of(15, 20)), next.at)
    }

    @Test
    fun disabledPrayersAreIgnored() {
        val now = LocalDateTime.of(today, LocalTime.of(10, 0))
        val fajr = item(
            adhan = LocalTime.of(5, 0),
            config = PrayerAlarmConfig(PrayerType.FAJR, enabled = false),
            nextAlarm = LocalDateTime.of(today.plusDays(1), LocalTime.of(4, 50)),
        )
        assertNull(UpcomingEvents.next(listOf(fajr), now))
    }
}
