package com.example.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class PrayerType(
    val id: String,
    val arabicName: String,
    val defaultReminderLabel: String,
    val alarmRequestCode: Int,
    /** Typical gap between Adhan and Iqamah (Umm Al-Qura mosques). */
    val defaultIqamahDelayMinutes: Int,
) {
    FAJR("fajr", "الفجر", "صلاة الفجر لاتنام", 1001, 25),
    DHUHR("dhuhr", "الظهر", "صلاة الظهر لاتأخرها", 1002, 20),
    ASR("asr", "العصر", "صلاة العصر لا تسيبها", 1003, 20),
    MAGHRIB("maghrib", "المغرب", "صلاة المغرب خفيفة", 1004, 10),
    ISHA("isha", "العشاء", "صلاة العشاء لا تنام", 1005, 20);

    /** Distinct alarm id so the pre-Iqamah alarm never replaces the Adhan alarm. */
    val iqamahAlarmRequestCode: Int get() = alarmRequestCode + 100

    /** Distinct alarm id for playing the Adhan exactly at prayer time. */
    val adhanCallRequestCode: Int get() = alarmRequestCode + 200

    companion object {
        fun fromId(id: String?): PrayerType =
            entries.firstOrNull { it.id == id } ?: FAJR
    }
}

data class PrayerAlarmConfig(
    val prayerType: PrayerType,
    val enabled: Boolean = true,
    val offsetMinutes: Int = DEFAULT_OFFSET_MINUTES,
    val customLabel: String = prayerType.defaultReminderLabel,
    val vibrationEnabled: Boolean = true,
    val soundUriString: String? = null,
    val soundTitle: String = "نغمة النظام الافتراضية",
    val snoozeDurationMinutes: Int = 5,
    val snoozeMaxCount: Int = 3,
    // Second ring before Iqamah ("التنبيه قبل الإقامة")
    val iqamahEnabled: Boolean = false,
    /** Minutes from Adhan to Iqamah. */
    val iqamahDelayMinutes: Int = prayerType.defaultIqamahDelayMinutes,
    /** How many minutes BEFORE Iqamah the second ring fires (0 = at Iqamah). */
    val iqamahReminderMinutes: Int = DEFAULT_IQAMAH_REMINDER_MINUTES,
    val iqamahLabel: String = DEFAULT_IQAMAH_LABEL,
    /** Sound of the main (pre-Adhan / at-Adhan) reminder: alarm tone or the Adhan audio. */
    val reminderSound: AlertSound = AlertSound.TONE,
    /** Separately play the Adhan exactly when the prayer time enters. */
    val adhanCallEnabled: Boolean = false,
) {
    /** The timing fields that quick profiles switch in one tap. */
    fun toTiming(): ProfilePrayerTiming = ProfilePrayerTiming(
        offsetMinutes = offsetMinutes,
        iqamahEnabled = iqamahEnabled,
        iqamahDelayMinutes = iqamahDelayMinutes,
        iqamahReminderMinutes = iqamahReminderMinutes,
    )

    fun withTiming(timing: ProfilePrayerTiming): PrayerAlarmConfig = copy(
        offsetMinutes = timing.offsetMinutes,
        iqamahEnabled = timing.iqamahEnabled,
        iqamahDelayMinutes = timing.iqamahDelayMinutes,
        iqamahReminderMinutes = timing.iqamahReminderMinutes.coerceIn(0, timing.iqamahDelayMinutes),
    )

    /**
     * The main alarm plays the Adhan when chosen as its sound, or when it rings exactly at Adhan
     * time while "play Adhan at prayer time" is on (merged so the two never overlap).
     */
    val mainAlarmPlaysAdhan: Boolean
        get() = reminderSound == AlertSound.ADHAN || (offsetMinutes == 0 && adhanCallEnabled)

    /** A separate at-prayer-time Adhan alarm is only needed when the main alarm is not at Adhan. */
    val needsSeparateAdhanCall: Boolean
        get() = adhanCallEnabled && offsetMinutes != 0

    /** Offset of the pre-Iqamah ring relative to Adhan, always >= 0. */
    val iqamahAlarmOffsetFromAdhan: Int
        get() = (iqamahDelayMinutes - iqamahReminderMinutes).coerceAtLeast(0)

    companion object {
        const val DEFAULT_OFFSET_MINUTES = -20
        const val DEFAULT_IQAMAH_REMINDER_MINUTES = 10
        const val DEFAULT_IQAMAH_LABEL = "اقتربت الإقامة"
        const val MAX_IQAMAH_DELAY_MINUTES = 60
    }
}

enum class AlertSound(val id: String) {
    TONE("tone"),
    ADHAN("adhan");

    companion object {
        fun fromId(id: String?): AlertSound = entries.firstOrNull { it.id == id } ?: TONE
    }
}

/** Which of a prayer's alarms is firing. */
enum class AlarmKind(val id: String) {
    /** Main reminder: Adhan time + "التنبيه قبل الأذان" offset. */
    ADHAN("adhan"),
    /** Second ring before Iqamah. */
    IQAMAH("iqamah"),
    /** Adhan audio played exactly at prayer time. */
    ADHAN_CALL("adhan_call");

    companion object {
        fun fromId(id: String?): AlarmKind = entries.firstOrNull { it.id == id } ?: ADHAN
    }
}

object AlarmTimeCalculator {
    /**
     * Next occurrence of an alarm defined as "Adhan + [offsetMinutes]":
     * today's if it is still ahead of [now], otherwise tomorrow's.
     */
    fun nextOccurrence(
        todayDate: LocalDate,
        todayAdhan: LocalTime,
        tomorrowDate: LocalDate,
        tomorrowAdhan: LocalTime,
        offsetMinutes: Int,
        now: LocalDateTime,
    ): LocalDateTime {
        val today = LocalDateTime.of(todayDate, todayAdhan).plusMinutes(offsetMinutes.toLong())
        return if (today.isAfter(now)) {
            today
        } else {
            LocalDateTime.of(tomorrowDate, tomorrowAdhan).plusMinutes(offsetMinutes.toLong())
        }
    }
}

enum class PrayerTimeSource(val arabicLabel: String) {
    ONLINE_UMM_AL_QURA("مزامنة أم القرى"),
    OFFLINE_ASTRONOMICAL("حساب فلكي محلي"),
}

data class DailyPrayerTimings(
    val date: LocalDate,
    val fajr: LocalTime,
    val dhuhr: LocalTime,
    val asr: LocalTime,
    val maghrib: LocalTime,
    val isha: LocalTime,
    val hijriDateDisplay: String,
    val source: PrayerTimeSource,
) {
    fun timeFor(prayerType: PrayerType): LocalTime = when (prayerType) {
        PrayerType.FAJR -> fajr
        PrayerType.DHUHR -> dhuhr
        PrayerType.ASR -> asr
        PrayerType.MAGHRIB -> maghrib
        PrayerType.ISHA -> isha
    }
}

data class CityOption(
    val id: String,
    val arabicName: String,
    val countryArabic: String,
    val latitude: Double,
    val longitude: Double,
    val timeZoneId: String = "Asia/Riyadh",
)

object PresetCities {
    val ALL: List<CityOption> = listOf(
        CityOption("makkah", "مكة المكرمة", "السعودية", 21.4225, 39.8262, "Asia/Riyadh"),
        CityOption("riyadh", "الرياض", "السعودية", 24.7136, 46.6753, "Asia/Riyadh"),
        CityOption("madinah", "المدينة المنورة", "السعودية", 24.4672, 39.6111, "Asia/Riyadh"),
        CityOption("jeddah", "جدة", "السعودية", 21.5433, 39.1728, "Asia/Riyadh"),
        CityOption("dammam", "الدمام", "السعودية", 26.4207, 50.0888, "Asia/Riyadh"),
        CityOption("khobar", "الخبر", "السعودية", 26.2172, 50.1971, "Asia/Riyadh"),
        CityOption("taif", "الطائف", "السعودية", 21.2703, 40.4158, "Asia/Riyadh"),
        CityOption("abha", "أبها", "السعودية", 18.2164, 42.5053, "Asia/Riyadh"),
        CityOption("tabuk", "تبوك", "السعودية", 28.3835, 36.5662, "Asia/Riyadh"),
        CityOption("qassim", "بريدة - القصيم", "السعودية", 26.3260, 43.9750, "Asia/Riyadh"),
        CityOption("hail", "حائل", "السعودية", 27.5114, 41.7208, "Asia/Riyadh"),
        CityOption("dubai", "دبي", "الإمارات", 25.2048, 55.2708, "Asia/Dubai"),
        CityOption("kuwait", "مدينة الكويت", "الكويت", 29.3759, 47.9774, "Asia/Kuwait"),
        CityOption("doha", "الدوحة", "قطر", 25.2854, 51.5310, "Asia/Qatar"),
        CityOption("amman", "عمّان", "الأردن", 31.9454, 35.9284, "Asia/Amman"),
        CityOption("cairo", "القاهرة", "مصر", 30.0444, 31.2357, "Africa/Cairo"),
    )

    val DEFAULT: CityOption = ALL.first() // Makkah Al-Mukarramah
}

data class LocationSettings(
    val isGpsMode: Boolean = false,
    val selectedCityId: String = PresetCities.DEFAULT.id,
    val cityNameArabic: String = PresetCities.DEFAULT.arabicName,
    val latitude: Double = PresetCities.DEFAULT.latitude,
    val longitude: Double = PresetCities.DEFAULT.longitude,
    val timeZoneId: String = PresetCities.DEFAULT.timeZoneId,
)

data class PrayerTimelineItem(
    val prayerType: PrayerType,
    val adhanTime: LocalTime,
    val nextAlarmDateTime: LocalDateTime,
    val displayAlarmTime: LocalTime,
    val isScheduledForTomorrow: Boolean,
    val isTodayAdhanPassed: Boolean,
    val isNextAlarm: Boolean,
    val config: PrayerAlarmConfig,
    /** Today's pre-Iqamah ring time (for display), null when the Iqamah alert is off. */
    val displayIqamahAlarmTime: LocalTime? = null,
    /** Next scheduled pre-Iqamah ring, null when the Iqamah alert is off. */
    val nextIqamahAlarmDateTime: LocalDateTime? = null,
)

data class AppSettingsSnapshot(
    val location: LocationSettings,
    val configs: Map<PrayerType, PrayerAlarmConfig>,
    val lastSyncedDate: LocalDate?,
    val lastScheduledAtMillis: Long,
    val activeProfileId: String = QuickProfiles.NORMAL,
)

/** Per-prayer timing switched by a quick profile ("الأوضاع السريعة"). */
data class ProfilePrayerTiming(
    val offsetMinutes: Int,
    val iqamahEnabled: Boolean,
    val iqamahDelayMinutes: Int,
    val iqamahReminderMinutes: Int,
)

data class QuickProfile(
    val id: String,
    val name: String,
    val timings: Map<PrayerType, ProfilePrayerTiming>,
)

object QuickProfiles {
    const val NORMAL = "normal"
    const val TRAVEL = "travel"
    const val CUSTOM = "custom"
    val ORDER = listOf(NORMAL, TRAVEL, CUSTOM)

    fun defaultName(id: String): String = when (id) {
        NORMAL -> "الوضع المعتاد"
        TRAVEL -> "سفر / طريق"
        else -> "وضع مخصص"
    }

    /**
     * First-use content of a profile: "normal" and "custom" start from the current settings;
     * "travel" keeps the current pre-Adhan reminder but turns the mosque Iqamah alert off.
     */
    fun seed(id: String, current: Map<PrayerType, PrayerAlarmConfig>): QuickProfile {
        val timings = PrayerType.entries.associateWith { prayer ->
            val base = (current[prayer] ?: PrayerAlarmConfig(prayer)).toTiming()
            if (id == TRAVEL) base.copy(iqamahEnabled = false) else base
        }
        return QuickProfile(id, defaultName(id), timings)
    }
}
