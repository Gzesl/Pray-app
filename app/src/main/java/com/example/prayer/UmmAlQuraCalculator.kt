package com.example.prayer

import com.example.model.DailyPrayerTimings
import com.example.model.PrayerTimeSource
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure Kotlin astronomical calculator following the Umm Al-Qura University method:
 * - Fajr angle: 18.5 degrees below horizon
 * - Dhuhr: Solar noon + 1 minute safety margin
 * - Asr: Shafi'i (shadow length = 1 + tan(|lat - dec|))
 * - Maghrib: Sunset (0.833 degrees solar depression)
 * - Isha: Maghrib + 90 minutes (standard Umm Al-Qura convention)
 */
object UmmAlQuraCalculator {

    private const val FAJR_ANGLE_DEG = 18.5
    private const val SUNSET_ANGLE_DEG = 0.833
    private const val ISHA_FIXED_OFFSET_MINUTES = 90L

    fun calculate(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        zoneId: ZoneId,
    ): DailyPrayerTimings {
        val julianDay = toJulianDay(date)
        val timeZoneHours = zoneId.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0

        // Iterative refinement for accurate solar coordinates at each prayer's approximate hour
        val fajrHours = computePrayerHour(
            julianDay = julianDay,
            approxDayFraction = 5.0 / 24.0,
            latitude = latitude,
            longitude = longitude,
            timeZoneHours = timeZoneHours,
            angleDeg = FAJR_ANGLE_DEG,
            isMorning = true,
        )

        val dhuhrHours = computeDhuhrHour(
            julianDay = julianDay,
            longitude = longitude,
            timeZoneHours = timeZoneHours,
        ) + (1.0 / 60.0)

        val asrHours = computeAsrHour(
            julianDay = julianDay,
            approxDayFraction = 15.0 / 24.0,
            latitude = latitude,
            longitude = longitude,
            timeZoneHours = timeZoneHours,
        )

        val maghribHours = computePrayerHour(
            julianDay = julianDay,
            approxDayFraction = 18.0 / 24.0,
            latitude = latitude,
            longitude = longitude,
            timeZoneHours = timeZoneHours,
            angleDeg = SUNSET_ANGLE_DEG,
            isMorning = false,
        )

        val fajrTime = hoursToLocalTime(fajrHours)
        val dhuhrTime = hoursToLocalTime(dhuhrHours)
        val asrTime = hoursToLocalTime(asrHours)
        val maghribTime = hoursToLocalTime(maghribHours)
        val ishaTime = maghribTime.plusMinutes(ISHA_FIXED_OFFSET_MINUTES)

        return DailyPrayerTimings(
            date = date,
            fajr = fajrTime,
            dhuhr = dhuhrTime,
            asr = asrTime,
            maghrib = maghribTime,
            isha = ishaTime,
            hijriDateDisplay = formatHijriDateArabic(date),
            source = PrayerTimeSource.OFFLINE_ASTRONOMICAL,
        )
    }

    fun formatHijriDateArabic(date: LocalDate): String {
        return try {
            val hijrahDate = HijrahDate.from(date)
            val formatter = DateTimeFormatter.ofPattern("d MMMM yyyy هـ", Locale("ar"))
            hijrahDate.format(formatter)
        } catch (_: Exception) {
            ""
        }
    }

    private fun computeDhuhrHour(
        julianDay: Double,
        longitude: Double,
        timeZoneHours: Double,
    ): Double {
        val (_, eqTimeHours) = sunPosition(julianDay + 0.5)
        val transit = 12.0 + timeZoneHours - (longitude / 15.0) - eqTimeHours
        return fixHour(transit)
    }

    private fun computePrayerHour(
        julianDay: Double,
        approxDayFraction: Double,
        latitude: Double,
        longitude: Double,
        timeZoneHours: Double,
        angleDeg: Double,
        isMorning: Boolean,
    ): Double {
        var dayFraction = approxDayFraction
        repeat(2) {
            val (declinationDeg, eqTimeHours) = sunPosition(julianDay + dayFraction)
            val noon = 12.0 + timeZoneHours - (longitude / 15.0) - eqTimeHours
            val hourAngle = sunHourAngle(latitude, declinationDeg, angleDeg)
            val result = if (isMorning) noon - hourAngle else noon + hourAngle
            dayFraction = fixHour(result) / 24.0
        }
        return fixHour(dayFraction * 24.0)
    }

    private fun computeAsrHour(
        julianDay: Double,
        approxDayFraction: Double,
        latitude: Double,
        longitude: Double,
        timeZoneHours: Double,
    ): Double {
        var dayFraction = approxDayFraction
        repeat(2) {
            val (declinationDeg, eqTimeHours) = sunPosition(julianDay + dayFraction)
            val noon = 12.0 + timeZoneHours - (longitude / 15.0) - eqTimeHours
            val targetAngle = -radToDeg(
                atan(1.0 / (1.0 + tan(degToRad(kotlin.math.abs(latitude - declinationDeg)))))
            )
            val hourAngle = sunHourAngle(latitude, declinationDeg, targetAngle)
            dayFraction = fixHour(noon + hourAngle) / 24.0
        }
        return fixHour(dayFraction * 24.0)
    }

    private fun sunHourAngle(
        latitudeDeg: Double,
        declinationDeg: Double,
        angleDeg: Double,
    ): Double {
        val latRad = degToRad(latitudeDeg)
        val decRad = degToRad(declinationDeg)
        val targetSin = -sin(degToRad(angleDeg))
        val cosH = ((targetSin - sin(latRad) * sin(decRad)) / (cos(latRad) * cos(decRad)))
            .coerceIn(-1.0, 1.0)
        return radToDeg(acos(cosH)) / 15.0
    }

    /**
     * Returns Pair(declination in degrees, equation of time in hours).
     */
    private fun sunPosition(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(degToRad(g)) + 0.020 * sin(degToRad(2 * g)))

        val e = 23.439 - 0.00000036 * d
        val ra = radToDeg(atan2(cos(degToRad(e)) * sin(degToRad(l)), cos(degToRad(l)))) / 15.0
        val eqt = (q / 15.0) - fixHour(ra)
        val decl = radToDeg(asin(sin(degToRad(e)) * sin(degToRad(l))))
        return decl to eqt
    }

    private fun toJulianDay(date: LocalDate): Double {
        var year = date.year
        var month = date.monthValue
        val day = date.dayOfMonth
        if (month <= 2) {
            year -= 1
            month += 12
        }
        val a = floor(year / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (year + 4716)) + floor(30.6001 * (month + 1)) + day + b - 1524.5
    }

    private fun hoursToLocalTime(hours: Double): LocalTime {
        val normalized = fixHour(hours)
        val totalMinutes = (normalized * 60.0).roundToLong().coerceIn(0L, 1439L)
        return LocalTime.of((totalMinutes / 60).toInt(), (totalMinutes % 60).toInt())
    }

    private fun degToRad(deg: Double): Double = deg * PI / 180.0
    private fun radToDeg(rad: Double): Double = rad * 180.0 / PI

    private fun fixAngle(angle: Double): Double {
        val mod = angle % 360.0
        return if (mod < 0) mod + 360.0 else mod
    }

    private fun fixHour(hour: Double): Double {
        val mod = hour % 24.0
        return if (mod < 0) mod + 24.0 else mod
    }
}
