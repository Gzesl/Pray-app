package com.example

import com.example.model.AlertSound
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerType
import com.example.model.QuickProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesAndSoundTest {

    private val isha = PrayerAlarmConfig(
        prayerType = PrayerType.ISHA,
        offsetMinutes = -10,
        customLabel = "رسالتي",
        iqamahEnabled = true,
        iqamahDelayMinutes = 20,
        iqamahReminderMinutes = 5,
        iqamahLabel = "اقتربت الإقامة",
    )

    @Test
    fun applyingTimingKeepsLabelsAndSounds() {
        val travel = isha.toTiming().copy(offsetMinutes = -30, iqamahEnabled = false)
        val applied = isha.copy(reminderSound = AlertSound.ADHAN).withTiming(travel)
        assertEquals(-30, applied.offsetMinutes)
        assertFalse(applied.iqamahEnabled)
        assertEquals("رسالتي", applied.customLabel)
        assertEquals(AlertSound.ADHAN, applied.reminderSound)
    }

    @Test
    fun travelSeedTurnsIqamahOffButKeepsReminder() {
        val seeded = QuickProfiles.seed(QuickProfiles.TRAVEL, mapOf(PrayerType.ISHA to isha))
        val t = seeded.timings.getValue(PrayerType.ISHA)
        assertFalse(t.iqamahEnabled)
        assertEquals(-10, t.offsetMinutes)
        assertEquals(PrayerType.entries.size, seeded.timings.size)
        assertTrue(QuickProfiles.seed(QuickProfiles.NORMAL, mapOf(PrayerType.ISHA to isha))
            .timings.getValue(PrayerType.ISHA).iqamahEnabled)
    }

    @Test
    fun withTimingClampsReminderToDelay() {
        val t = isha.toTiming().copy(iqamahDelayMinutes = 5, iqamahReminderMinutes = 15)
        assertEquals(5, isha.withTiming(t).iqamahReminderMinutes)
    }

    @Test
    fun adhanAtPrayerTimeNeverDoubleRings() {
        // Reminder already at Adhan time -> the main alarm plays the Adhan, no separate call
        val atAdhan = isha.copy(offsetMinutes = 0, adhanCallEnabled = true)
        assertTrue(atAdhan.mainAlarmPlaysAdhan)
        assertFalse(atAdhan.needsSeparateAdhanCall)

        // Pre-Adhan reminder keeps its tone; the Adhan plays separately at prayer time
        val preAdhan = isha.copy(offsetMinutes = -10, adhanCallEnabled = true)
        assertFalse(preAdhan.mainAlarmPlaysAdhan)
        assertTrue(preAdhan.needsSeparateAdhanCall)
    }

    @Test
    fun adhanCallHasItsOwnRequestCode() {
        val used = PrayerType.entries.flatMap { listOf(it.alarmRequestCode, it.iqamahAlarmRequestCode) }
        PrayerType.entries.forEach { assertFalse(it.adhanCallRequestCode in used) }
    }
}
