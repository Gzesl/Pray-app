package com.example.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class PrayerType(
    val id: String,
    val arabicName: String,
    val defaultReminderLabel: String,
    val alarmRequestCode: Int,
) {
    FAJR("fajr", "الفجر", "صلاة الفجر لاتنام", 1001),
    DHUHR("dhuhr", "الظهر", "صلاة الظهر لاتأخرها", 1002),
    ASR("asr", "العصر", "صلاة العصر لا تسيبها", 1003),
    MAGHRIB("maghrib", "المغرب", "صلاة المغرب خفيفة", 1004),
    ISHA("isha", "العشاء", "صلاة العشاء لا تنام", 1005);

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
) {
    companion object {
        const val DEFAULT_OFFSET_MINUTES = -20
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
)

data class AppSettingsSnapshot(
    val location: LocationSettings,
    val configs: Map<PrayerType, PrayerAlarmConfig>,
    val lastSyncedDate: LocalDate?,
    val lastScheduledAtMillis: Long,
)
