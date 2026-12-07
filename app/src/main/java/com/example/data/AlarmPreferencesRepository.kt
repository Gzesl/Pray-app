package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AlertSound
import com.example.model.AppSettingsSnapshot
import com.example.model.CityOption
import com.example.model.DailyPrayerTimings
import com.example.model.LocationSettings
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerTimeSource
import com.example.model.PrayerType
import com.example.model.PresetCities
import com.example.model.QuickProfile
import com.example.model.QuickProfiles
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val Context.prayerAlarmDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "prayer_alarm_preferences",
)

class AlarmPreferencesRepository(private val context: Context) {

    private object Keys {
        val IS_GPS_MODE = booleanPreferencesKey("is_gps_mode")
        val CITY_ID = stringPreferencesKey("city_id")
        val CITY_NAME_AR = stringPreferencesKey("city_name_ar")
        val LATITUDE = doublePreferencesKey("latitude")
        val LONGITUDE = doublePreferencesKey("longitude")
        val TIMEZONE_ID = stringPreferencesKey("timezone_id")
        val LAST_SYNCED_DATE = stringPreferencesKey("last_synced_date")
        val LAST_SCHEDULED_AT = longPreferencesKey("last_scheduled_at")
        val TIMINGS_CACHE_JSON = stringPreferencesKey("timings_cache_json")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val PROFILES_JSON = stringPreferencesKey("profiles_json")

        fun enabled(prayer: PrayerType) = booleanPreferencesKey("prayer_${prayer.id}_enabled")
        fun offset(prayer: PrayerType) = intPreferencesKey("prayer_${prayer.id}_offset")
        fun label(prayer: PrayerType) = stringPreferencesKey("prayer_${prayer.id}_label")
        fun vibration(prayer: PrayerType) = booleanPreferencesKey("prayer_${prayer.id}_vibration")
        fun soundUri(prayer: PrayerType) = stringPreferencesKey("prayer_${prayer.id}_sound_uri")
        fun soundTitle(prayer: PrayerType) = stringPreferencesKey("prayer_${prayer.id}_sound_title")
        fun snoozeDuration(prayer: PrayerType) = intPreferencesKey("prayer_${prayer.id}_snooze_dur")
        fun snoozeMaxCount(prayer: PrayerType) = intPreferencesKey("prayer_${prayer.id}_snooze_max")
        fun iqamahEnabled(prayer: PrayerType) = booleanPreferencesKey("prayer_${prayer.id}_iqamah_enabled")
        fun iqamahDelay(prayer: PrayerType) = intPreferencesKey("prayer_${prayer.id}_iqamah_delay")
        fun iqamahReminder(prayer: PrayerType) = intPreferencesKey("prayer_${prayer.id}_iqamah_reminder")
        fun iqamahLabel(prayer: PrayerType) = stringPreferencesKey("prayer_${prayer.id}_iqamah_label")
        fun reminderSound(prayer: PrayerType) = stringPreferencesKey("prayer_${prayer.id}_reminder_sound")
        fun adhanCall(prayer: PrayerType) = booleanPreferencesKey("prayer_${prayer.id}_adhan_call")
    }

    val settingsFlow: Flow<AppSettingsSnapshot> = context.prayerAlarmDataStore.data.map { prefs ->
        mapSnapshot(prefs)
    }

    suspend fun getSnapshot(): AppSettingsSnapshot =
        mapSnapshot(context.prayerAlarmDataStore.data.first())

    suspend fun updatePrayerConfig(config: PrayerAlarmConfig) {
        context.prayerAlarmDataStore.edit { prefs -> writeConfig(prefs, config) }
    }

    /** Applies [transform] to all five prayers in one write (used by the global sound options). */
    suspend fun updateAllConfigs(transform: (PrayerAlarmConfig) -> PrayerAlarmConfig) {
        val current = getSnapshot().configs
        context.prayerAlarmDataStore.edit { prefs ->
            PrayerType.entries.forEach { type ->
                writeConfig(prefs, transform(current[type] ?: PrayerAlarmConfig(type)))
            }
        }
    }

    private fun writeConfig(prefs: MutablePreferences, config: PrayerAlarmConfig) {
        val p = config.prayerType
        prefs[Keys.enabled(p)] = config.enabled
        prefs[Keys.offset(p)] = config.offsetMinutes
        prefs[Keys.label(p)] = config.customLabel
        prefs[Keys.vibration(p)] = config.vibrationEnabled
        if (config.soundUriString != null) {
            prefs[Keys.soundUri(p)] = config.soundUriString
        } else {
            prefs.remove(Keys.soundUri(p))
        }
        prefs[Keys.soundTitle(p)] = config.soundTitle
        prefs[Keys.snoozeDuration(p)] = config.snoozeDurationMinutes
        prefs[Keys.snoozeMaxCount(p)] = config.snoozeMaxCount
        prefs[Keys.iqamahEnabled(p)] = config.iqamahEnabled
        prefs[Keys.iqamahDelay(p)] = config.iqamahDelayMinutes
        prefs[Keys.iqamahReminder(p)] = config.iqamahReminderMinutes
        prefs[Keys.iqamahLabel(p)] = config.iqamahLabel
        prefs[Keys.reminderSound(p)] = config.reminderSound.id
        prefs[Keys.adhanCall(p)] = config.adhanCallEnabled
    }

    // ---- Quick profiles ("الأوضاع السريعة") ----

    /** All profiles; missing ones are seeded, and the active one mirrors the live settings. */
    suspend fun getProfiles(): Map<String, QuickProfile> =
        profilesFrom(context.prayerAlarmDataStore.data.first())

    private fun profilesFrom(prefs: Preferences): Map<String, QuickProfile> {
        val snapshot = mapSnapshot(prefs)
        val stored = prefs[Keys.PROFILES_JSON]
            ?.let { runCatching { SettingsBackupCodec.decodeProfiles(JSONObject(it)) }.getOrNull() }
            .orEmpty()
        return QuickProfiles.ORDER.associateWith { id ->
            val profile = stored[id] ?: QuickProfiles.seed(id, snapshot.configs)
            if (id == snapshot.activeProfileId) {
                profile.copy(timings = snapshot.configs.mapValues { it.value.toTiming() })
            } else {
                // Fill prayers missing from older stored profiles
                profile.copy(
                    timings = PrayerType.entries.associateWith { prayer ->
                        profile.timings[prayer]
                            ?: (snapshot.configs[prayer] ?: PrayerAlarmConfig(prayer)).toTiming()
                    },
                )
            }
        }
    }

    /**
     * Switches every prayer's timing to [profileId] in one step. The current timings are first
     * saved into the profile being left, so per-profile tweaks are kept.
     */
    suspend fun applyProfile(profileId: String) {
        if (profileId !in QuickProfiles.ORDER) return
        context.prayerAlarmDataStore.edit { prefs ->
            val profiles = profilesFrom(prefs) // includes the active profile's live timings
            val target = profiles.getValue(profileId)
            val snapshot = mapSnapshot(prefs)
            snapshot.configs.values.forEach { config ->
                target.timings[config.prayerType]?.let { writeConfig(prefs, config.withTiming(it)) }
            }
            prefs[Keys.PROFILES_JSON] = SettingsBackupCodec.encodeProfiles(profiles).toString()
            prefs[Keys.ACTIVE_PROFILE] = profileId
        }
    }

    // ---- Backup / restore ----

    suspend fun exportBackup(): SettingsBackup {
        val prefs = context.prayerAlarmDataStore.data.first()
        val snapshot = mapSnapshot(prefs)
        return SettingsBackup(
            location = snapshot.location,
            configs = snapshot.configs,
            profiles = profilesFrom(prefs),
            activeProfileId = snapshot.activeProfileId,
        )
    }

    suspend fun importBackup(backup: SettingsBackup) {
        context.prayerAlarmDataStore.edit { prefs ->
            backup.configs.values.forEach { writeConfig(prefs, it) }
            val loc = backup.location
            prefs[Keys.IS_GPS_MODE] = loc.isGpsMode
            prefs[Keys.CITY_ID] = loc.selectedCityId
            prefs[Keys.CITY_NAME_AR] = loc.cityNameArabic
            prefs[Keys.LATITUDE] = loc.latitude
            prefs[Keys.LONGITUDE] = loc.longitude
            prefs[Keys.TIMEZONE_ID] = loc.timeZoneId
            prefs.remove(Keys.TIMINGS_CACHE_JSON)
            if (backup.profiles.isNotEmpty()) {
                prefs[Keys.PROFILES_JSON] = SettingsBackupCodec.encodeProfiles(backup.profiles).toString()
            }
            prefs[Keys.ACTIVE_PROFILE] = backup.activeProfileId
        }
    }

    suspend fun selectPresetCity(city: CityOption) {
        context.prayerAlarmDataStore.edit { prefs ->
            prefs[Keys.IS_GPS_MODE] = false
            prefs[Keys.CITY_ID] = city.id
            prefs[Keys.CITY_NAME_AR] = city.arabicName
            prefs[Keys.LATITUDE] = city.latitude
            prefs[Keys.LONGITUDE] = city.longitude
            prefs[Keys.TIMEZONE_ID] = city.timeZoneId
            prefs.remove(Keys.TIMINGS_CACHE_JSON)
        }
    }

    suspend fun setGpsLocation(
        latitude: Double,
        longitude: Double,
        cityNameArabic: String,
        timeZoneId: String,
    ) {
        context.prayerAlarmDataStore.edit { prefs ->
            prefs[Keys.IS_GPS_MODE] = true
            prefs[Keys.CITY_ID] = "gps"
            prefs[Keys.CITY_NAME_AR] = cityNameArabic
            prefs[Keys.LATITUDE] = latitude
            prefs[Keys.LONGITUDE] = longitude
            prefs[Keys.TIMEZONE_ID] = timeZoneId
            prefs.remove(Keys.TIMINGS_CACHE_JSON)
        }
    }

    suspend fun cacheDailyTimings(
        locationKey: String,
        timings: DailyPrayerTimings,
    ) {
        context.prayerAlarmDataStore.edit { prefs ->
            val root = try {
                JSONObject(prefs[Keys.TIMINGS_CACHE_JSON] ?: "{}")
            } catch (_: Exception) {
                JSONObject()
            }
            val entryKey = "${locationKey}_${timings.date}"
            val item = JSONObject().apply {
                put("fajr", timings.fajr.format(TIME_FORMATTER))
                put("dhuhr", timings.dhuhr.format(TIME_FORMATTER))
                put("asr", timings.asr.format(TIME_FORMATTER))
                put("maghrib", timings.maghrib.format(TIME_FORMATTER))
                put("isha", timings.isha.format(TIME_FORMATTER))
                put("hijri", timings.hijriDateDisplay)
                put("source", timings.source.name)
            }
            // Keep cache compact (only retain today and tomorrow)
            val cleaned = JSONObject()
            val today = LocalDate.now()
            val validPrefixes = setOf(
                "${locationKey}_$today",
                "${locationKey}_${today.plusDays(1)}",
            )
            root.keys().forEach { key ->
                if (key in validPrefixes && key != entryKey) {
                    cleaned.put(key, root.get(key))
                }
            }
            cleaned.put(entryKey, item)
            prefs[Keys.TIMINGS_CACHE_JSON] = cleaned.toString()
            prefs[Keys.LAST_SYNCED_DATE] = today.toString()
        }
    }

    suspend fun getCachedTimings(
        locationKey: String,
        date: LocalDate,
    ): DailyPrayerTimings? {
        val raw = context.prayerAlarmDataStore.data.first()[Keys.TIMINGS_CACHE_JSON] ?: return null
        return try {
            val root = JSONObject(raw)
            val entryKey = "${locationKey}_$date"
            if (!root.has(entryKey)) return null
            val obj = root.getJSONObject(entryKey)
            DailyPrayerTimings(
                date = date,
                fajr = LocalTime.parse(obj.getString("fajr"), TIME_FORMATTER),
                dhuhr = LocalTime.parse(obj.getString("dhuhr"), TIME_FORMATTER),
                asr = LocalTime.parse(obj.getString("asr"), TIME_FORMATTER),
                maghrib = LocalTime.parse(obj.getString("maghrib"), TIME_FORMATTER),
                isha = LocalTime.parse(obj.getString("isha"), TIME_FORMATTER),
                hijriDateDisplay = obj.optString("hijri", ""),
                source = PrayerTimeSource.valueOf(
                    obj.optString("source", PrayerTimeSource.OFFLINE_ASTRONOMICAL.name)
                ),
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun markAlarmsScheduledNow() {
        context.prayerAlarmDataStore.edit { prefs ->
            prefs[Keys.LAST_SCHEDULED_AT] = System.currentTimeMillis()
        }
    }

    private fun mapSnapshot(prefs: Preferences): AppSettingsSnapshot {
        val defaultCity = PresetCities.DEFAULT
        val location = LocationSettings(
            isGpsMode = prefs[Keys.IS_GPS_MODE] ?: false,
            selectedCityId = prefs[Keys.CITY_ID] ?: defaultCity.id,
            cityNameArabic = prefs[Keys.CITY_NAME_AR] ?: defaultCity.arabicName,
            latitude = prefs[Keys.LATITUDE] ?: defaultCity.latitude,
            longitude = prefs[Keys.LONGITUDE] ?: defaultCity.longitude,
            timeZoneId = prefs[Keys.TIMEZONE_ID] ?: defaultCity.timeZoneId,
        )

        val configs = PrayerType.entries.associateWith { prayer ->
            PrayerAlarmConfig(
                prayerType = prayer,
                enabled = prefs[Keys.enabled(prayer)] ?: true,
                offsetMinutes = prefs[Keys.offset(prayer)] ?: PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES,
                customLabel = prefs[Keys.label(prayer)] ?: prayer.defaultReminderLabel,
                vibrationEnabled = prefs[Keys.vibration(prayer)] ?: true,
                soundUriString = prefs[Keys.soundUri(prayer)],
                soundTitle = prefs[Keys.soundTitle(prayer)] ?: "نغمة النظام الافتراضية",
                snoozeDurationMinutes = prefs[Keys.snoozeDuration(prayer)] ?: 5,
                snoozeMaxCount = prefs[Keys.snoozeMaxCount(prayer)] ?: 3,
                iqamahEnabled = prefs[Keys.iqamahEnabled(prayer)] ?: false,
                iqamahDelayMinutes = prefs[Keys.iqamahDelay(prayer)] ?: prayer.defaultIqamahDelayMinutes,
                iqamahReminderMinutes = prefs[Keys.iqamahReminder(prayer)]
                    ?: PrayerAlarmConfig.DEFAULT_IQAMAH_REMINDER_MINUTES,
                iqamahLabel = prefs[Keys.iqamahLabel(prayer)] ?: PrayerAlarmConfig.DEFAULT_IQAMAH_LABEL,
                reminderSound = AlertSound.fromId(prefs[Keys.reminderSound(prayer)]),
                adhanCallEnabled = prefs[Keys.adhanCall(prayer)] ?: false,
            )
        }

        val lastSynced = prefs[Keys.LAST_SYNCED_DATE]?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }

        return AppSettingsSnapshot(
            location = location,
            configs = configs,
            lastSyncedDate = lastSynced,
            lastScheduledAtMillis = prefs[Keys.LAST_SCHEDULED_AT] ?: 0L,
            activeProfileId = prefs[Keys.ACTIVE_PROFILE]?.takeIf { it in QuickProfiles.ORDER }
                ?: QuickProfiles.NORMAL,
        )
    }

    companion object {
        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
