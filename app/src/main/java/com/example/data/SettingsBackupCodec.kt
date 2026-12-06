package com.example.data

import com.example.model.AlertSound
import com.example.model.LocationSettings
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerType
import com.example.model.ProfilePrayerTiming
import com.example.model.QuickProfile
import com.example.model.QuickProfiles
import org.json.JSONObject

/** Everything that a settings backup file carries. */
data class SettingsBackup(
    val location: LocationSettings,
    val configs: Map<PrayerType, PrayerAlarmConfig>,
    val profiles: Map<String, QuickProfile>,
    val activeProfileId: String,
)

class InvalidBackupException(message: String) : Exception(message)

/** JSON (de)serialisation for backups and for storing quick profiles. */
object SettingsBackupCodec {
    const val FORMAT = "daily-prayer-alarm-settings"
    const val VERSION = 1

    fun encode(backup: SettingsBackup, appVersion: String): String = JSONObject().apply {
        put("format", FORMAT)
        put("version", VERSION)
        put("app_version", appVersion)
        put("location", JSONObject().apply {
            put("is_gps", backup.location.isGpsMode)
            put("city_id", backup.location.selectedCityId)
            put("city_name", backup.location.cityNameArabic)
            put("latitude", backup.location.latitude)
            put("longitude", backup.location.longitude)
            put("time_zone", backup.location.timeZoneId)
        })
        put("prayers", JSONObject().apply {
            backup.configs.forEach { (prayer, c) -> put(prayer.id, encodeConfig(c)) }
        })
        put("profiles", encodeProfiles(backup.profiles))
        put("active_profile", backup.activeProfileId)
    }.toString(2)

    fun decode(json: String): SettingsBackup {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            throw InvalidBackupException("not JSON")
        }
        if (root.optString("format") != FORMAT) throw InvalidBackupException("unknown format")
        if (root.optInt("version", 0) > VERSION) throw InvalidBackupException("newer backup version")

        val loc = root.optJSONObject("location") ?: JSONObject()
        val defaults = LocationSettings()
        val location = LocationSettings(
            isGpsMode = loc.optBoolean("is_gps", defaults.isGpsMode),
            selectedCityId = loc.optString("city_id", defaults.selectedCityId),
            cityNameArabic = loc.optString("city_name", defaults.cityNameArabic),
            latitude = loc.optDouble("latitude", defaults.latitude),
            longitude = loc.optDouble("longitude", defaults.longitude),
            timeZoneId = loc.optString("time_zone", defaults.timeZoneId),
        )
        val prayers = root.optJSONObject("prayers") ?: throw InvalidBackupException("no prayers")
        val configs = PrayerType.entries.associateWith { prayer ->
            prayers.optJSONObject(prayer.id)?.let { decodeConfig(prayer, it) } ?: PrayerAlarmConfig(prayer)
        }
        val profiles = root.optJSONObject("profiles")?.let { decodeProfiles(it) } ?: emptyMap()
        val active = root.optString("active_profile", QuickProfiles.NORMAL)
            .takeIf { it in QuickProfiles.ORDER } ?: QuickProfiles.NORMAL
        return SettingsBackup(location, configs, profiles, active)
    }

    private fun encodeConfig(c: PrayerAlarmConfig) = JSONObject().apply {
        put("enabled", c.enabled)
        put("offset_minutes", c.offsetMinutes)
        put("label", c.customLabel)
        put("vibration", c.vibrationEnabled)
        c.soundUriString?.let { put("sound_uri", it) }
        put("sound_title", c.soundTitle)
        put("snooze_minutes", c.snoozeDurationMinutes)
        put("snooze_max", c.snoozeMaxCount)
        put("iqamah_enabled", c.iqamahEnabled)
        put("iqamah_delay", c.iqamahDelayMinutes)
        put("iqamah_reminder", c.iqamahReminderMinutes)
        put("iqamah_label", c.iqamahLabel)
        put("reminder_sound", c.reminderSound.id)
        put("adhan_call", c.adhanCallEnabled)
    }

    private fun decodeConfig(prayer: PrayerType, o: JSONObject): PrayerAlarmConfig {
        val d = PrayerAlarmConfig(prayer)
        val delay = o.optInt("iqamah_delay", d.iqamahDelayMinutes)
            .coerceIn(1, PrayerAlarmConfig.MAX_IQAMAH_DELAY_MINUTES)
        return d.copy(
            enabled = o.optBoolean("enabled", d.enabled),
            offsetMinutes = o.optInt("offset_minutes", d.offsetMinutes).coerceIn(-90, 30),
            customLabel = o.optString("label", d.customLabel).ifBlank { d.customLabel },
            vibrationEnabled = o.optBoolean("vibration", d.vibrationEnabled),
            soundUriString = if (o.has("sound_uri")) o.optString("sound_uri") else null,
            soundTitle = o.optString("sound_title", d.soundTitle),
            snoozeDurationMinutes = o.optInt("snooze_minutes", d.snoozeDurationMinutes).coerceIn(1, 60),
            snoozeMaxCount = o.optInt("snooze_max", d.snoozeMaxCount).coerceIn(0, 10),
            iqamahEnabled = o.optBoolean("iqamah_enabled", d.iqamahEnabled),
            iqamahDelayMinutes = delay,
            iqamahReminderMinutes = o.optInt("iqamah_reminder", d.iqamahReminderMinutes).coerceIn(0, delay),
            iqamahLabel = o.optString("iqamah_label", d.iqamahLabel).ifBlank { d.iqamahLabel },
            reminderSound = AlertSound.fromId(o.optString("reminder_sound", d.reminderSound.id)),
            adhanCallEnabled = o.optBoolean("adhan_call", d.adhanCallEnabled),
        )
    }

    fun encodeProfiles(profiles: Map<String, QuickProfile>): JSONObject = JSONObject().apply {
        profiles.forEach { (id, profile) ->
            put(id, JSONObject().apply {
                put("name", profile.name)
                put("timings", JSONObject().apply {
                    profile.timings.forEach { (prayer, t) ->
                        put(prayer.id, JSONObject().apply {
                            put("offset_minutes", t.offsetMinutes)
                            put("iqamah_enabled", t.iqamahEnabled)
                            put("iqamah_delay", t.iqamahDelayMinutes)
                            put("iqamah_reminder", t.iqamahReminderMinutes)
                        })
                    }
                })
            })
        }
    }

    fun decodeProfiles(o: JSONObject): Map<String, QuickProfile> =
        QuickProfiles.ORDER.mapNotNull { id ->
            val p = o.optJSONObject(id) ?: return@mapNotNull null
            val timingsJson = p.optJSONObject("timings") ?: JSONObject()
            val timings = PrayerType.entries.mapNotNull { prayer ->
                val t = timingsJson.optJSONObject(prayer.id) ?: return@mapNotNull null
                val delay = t.optInt("iqamah_delay", prayer.defaultIqamahDelayMinutes)
                    .coerceIn(1, PrayerAlarmConfig.MAX_IQAMAH_DELAY_MINUTES)
                prayer to ProfilePrayerTiming(
                    offsetMinutes = t.optInt("offset_minutes", PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES)
                        .coerceIn(-90, 30),
                    iqamahEnabled = t.optBoolean("iqamah_enabled", false),
                    iqamahDelayMinutes = delay,
                    iqamahReminderMinutes = t.optInt(
                        "iqamah_reminder",
                        PrayerAlarmConfig.DEFAULT_IQAMAH_REMINDER_MINUTES,
                    ).coerceIn(0, delay),
                )
            }.toMap()
            id to QuickProfile(id, p.optString("name").ifBlank { QuickProfiles.defaultName(id) }, timings)
        }.toMap()
}
