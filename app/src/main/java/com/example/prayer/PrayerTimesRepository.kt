package com.example.prayer

import com.example.data.AlarmPreferencesRepository
import com.example.model.AlarmTimeCalculator
import com.example.model.DailyPrayerTimings
import com.example.model.LocationSettings
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerTimeSource
import com.example.model.PrayerTimelineItem
import com.example.model.PrayerType
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches daily Umm Al-Qura prayer timings from AlAdhan API when online and
 * always provides a deterministic offline astronomical calculation fallback.
 */
class PrayerTimesRepository(
    private val prefsRepo: AlarmPreferencesRepository,
) {
    private val apiService: AlAdhanApiService by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
        Retrofit.Builder()
            .baseUrl("https://api.aladhan.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(AlAdhanApiService::class.java)
    }

    suspend fun getDailyTimings(
        date: LocalDate,
        location: LocationSettings,
        forceRefreshOnline: Boolean = false,
    ): DailyPrayerTimings = withContext(Dispatchers.IO) {
        val locationKey = String.format(
            Locale.US,
            "%.3f_%.3f",
            location.latitude,
            location.longitude,
        )
        val zoneId = runCatching { ZoneId.of(location.timeZoneId) }
            .getOrElse { ZoneId.systemDefault() }

        if (!forceRefreshOnline) {
            prefsRepo.getCachedTimings(locationKey, date)?.let { cached ->
                return@withContext cached
            }
        }

        // Try online Umm Al-Qura fetch first
        val fetched = runCatching {
            val formattedDate = date.format(API_DATE_FORMATTER)
            val response = apiService.getTimings(
                ddMmYyyy = formattedDate,
                latitude = location.latitude,
                longitude = location.longitude,
                method = 4, // Umm Al-Qura University, Makkah
            )
            val data = response.data ?: error("Empty AlAdhan payload")
            val hijri = data.date?.hijri?.let { h ->
                val day = h.day.orEmpty()
                val month = h.month?.ar.orEmpty()
                val year = h.year.orEmpty()
                if (day.isNotBlank() && month.isNotBlank()) "$day $month $year هـ" else ""
            }.orEmpty().ifBlank { UmmAlQuraCalculator.formatHijriDateArabic(date) }

            DailyPrayerTimings(
                date = date,
                fajr = parseApiTime(data.timings.fajr),
                dhuhr = parseApiTime(data.timings.dhuhr),
                asr = parseApiTime(data.timings.asr),
                maghrib = parseApiTime(data.timings.maghrib),
                isha = parseApiTime(data.timings.isha),
                hijriDateDisplay = hijri,
                source = PrayerTimeSource.ONLINE_UMM_AL_QURA,
            )
        }.getOrNull()

        val result = fetched ?: UmmAlQuraCalculator.calculate(
            date = date,
            latitude = location.latitude,
            longitude = location.longitude,
            zoneId = zoneId,
        )

        prefsRepo.cacheDailyTimings(locationKey, result)
        result
    }

    fun buildTimeline(
        todayTimings: DailyPrayerTimings,
        tomorrowTimings: DailyPrayerTimings,
        configs: Map<PrayerType, PrayerAlarmConfig>,
        now: LocalDateTime = LocalDateTime.now(),
    ): List<PrayerTimelineItem> {
        val rawItems = PrayerType.entries.map { prayerType ->
            val config = configs[prayerType] ?: PrayerAlarmConfig(prayerType)
            val todayAdhan = todayTimings.timeFor(prayerType)
            val todayAlarmDateTime = LocalDateTime.of(todayTimings.date, todayAdhan)
                .plusMinutes(config.offsetMinutes.toLong())

            val isTodayAlarmPassed = !todayAlarmDateTime.isAfter(now)
            val tomorrowAdhan = tomorrowTimings.timeFor(prayerType)
            val tomorrowAlarmDateTime = LocalDateTime.of(tomorrowTimings.date, tomorrowAdhan)
                .plusMinutes(config.offsetMinutes.toLong())

            val nextAlarmDateTime = if (isTodayAlarmPassed) tomorrowAlarmDateTime else todayAlarmDateTime

            val iqamahOffset = config.iqamahAlarmOffsetFromAdhan
            val nextIqamahAlarm = if (config.iqamahEnabled) {
                AlarmTimeCalculator.nextOccurrence(
                    todayDate = todayTimings.date,
                    todayAdhan = todayAdhan,
                    tomorrowDate = tomorrowTimings.date,
                    tomorrowAdhan = tomorrowAdhan,
                    offsetMinutes = iqamahOffset,
                    now = now,
                )
            } else {
                null
            }

            PrayerTimelineItem(
                prayerType = prayerType,
                adhanTime = todayAdhan,
                nextAlarmDateTime = nextAlarmDateTime,
                displayAlarmTime = todayAlarmDateTime.toLocalTime(),
                isScheduledForTomorrow = isTodayAlarmPassed,
                isTodayAdhanPassed = LocalDateTime.of(todayTimings.date, todayAdhan).isBefore(now),
                isNextAlarm = false,
                config = config,
                displayIqamahAlarmTime = if (config.iqamahEnabled) {
                    todayAdhan.plusMinutes(iqamahOffset.toLong())
                } else {
                    null
                },
                nextIqamahAlarmDateTime = nextIqamahAlarm,
            )
        }

        val nextTarget = rawItems
            .filter { it.config.enabled }
            .minByOrNull { it.nextAlarmDateTime }

        return rawItems.map { item ->
            item.copy(isNextAlarm = nextTarget != null && item.prayerType == nextTarget.prayerType)
        }
    }

    private fun parseApiTime(raw: String): LocalTime {
        // AlAdhan sometimes appends timezone like "05:14 (+03)"
        val clean = raw.trim().substringBefore(" ")
        return LocalTime.parse(clean, TIME_FORMATTER)
    }

    companion object {
        private val API_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")
        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
