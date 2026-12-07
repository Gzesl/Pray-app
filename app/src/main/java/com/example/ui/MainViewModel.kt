package com.example.ui

import android.app.Application
import android.location.Geocoder
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.alarm.PermissionStatus
import com.example.alarm.PrayerAlarmScheduler
import com.example.data.AlarmPreferencesRepository
import com.example.model.CityOption
import com.example.model.LocationSettings
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerTimeSource
import com.example.model.PrayerTimelineItem
import com.example.model.PrayerType
import com.example.model.QuickProfiles
import com.example.audio.AdhanAudioStore
import com.example.data.InvalidBackupException
import com.example.data.SettingsBackupCodec
import com.example.BuildConfig
import com.example.R
import android.net.Uri
import android.widget.Toast
import com.example.prayer.PrayerTimesRepository
import com.example.prayer.UmmAlQuraCalculator
import com.example.location.DeviceLocationProvider
import com.example.location.LocationFix
import com.example.model.PresetCities
import com.example.model.UpcomingEvent
import com.example.model.UpcomingEvents
import com.example.model.AlertSound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume

data class MainUiState(
    val isLoading: Boolean = true,
    val isSyncingOnline: Boolean = false,
    val isFetchingGps: Boolean = false,
    val hijriDateDisplay: String = "",
    val gregorianDateDisplay: String = "",
    val location: LocationSettings = LocationSettings(),
    val source: PrayerTimeSource = PrayerTimeSource.OFFLINE_ASTRONOMICAL,
    val timeline: List<PrayerTimelineItem> = emptyList(),
    val nextAlarmItem: PrayerTimelineItem? = null,
    val countdownText: String = "00:00:00",
    /** Earliest upcoming ring of any kind; drives the header countdown. */
    val nextEvent: UpcomingEvent? = null,
    val permissionStatus: PermissionStatus = PermissionStatus(
        exactAlarmsGranted = true,
        notificationsGranted = true,
        batteryUnrestricted = true,
    ),
    val statusBannerMessage: String? = null,
    val activeProfileId: String = QuickProfiles.NORMAL,
    val adhanAudioName: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = AlarmPreferencesRepository(application)
    private val prayerRepo = PrayerTimesRepository(prefsRepo)
    private val scheduler = PrayerAlarmScheduler(application, prefsRepo, prayerRepo)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val locationProvider = DeviceLocationProvider(application)

    private var activeZoneId: ZoneId = ZoneId.systemDefault()
    private var lastObservedDate: LocalDate = LocalDate.now()
    private var refreshJob: Job? = null
    private var gpsJob: Job? = null
    private var lastAutoGpsAtMillis: Long = 0L

    init {
        _uiState.update { it.copy(adhanAudioName = AdhanAudioStore.displayName(application)) }
        refreshPermissions()
        observeSettingsAndStartClock()
        refreshAndReschedule(forceRefreshOnline = false)
        autoClearStatusMessages()
    }

    /** Status messages fade out on their own so old results never look current. */
    private fun autoClearStatusMessages() {
        viewModelScope.launch {
            uiState.map { it.statusBannerMessage }.distinctUntilChanged().collectLatest { message ->
                if (message != null) {
                    delay(STATUS_MESSAGE_MS)
                    _uiState.update { if (it.statusBannerMessage == message) it.copy(statusBannerMessage = null) else it }
                }
            }
        }
    }

    /** Called whenever the app comes to the foreground. */
    fun onAppResumed() {
        refreshPermissions()
        refreshAndReschedule(forceRefreshOnline = false)
        viewModelScope.launch {
            val location = prefsRepo.getSnapshot().location
            val stale = System.currentTimeMillis() - lastAutoGpsAtMillis > AUTO_GPS_INTERVAL_MS
            // In GPS mode, follow the user when they travel to another city.
            if (location.isGpsMode && stale && locationProvider.hasPermission() && gpsJob?.isActive != true) {
                lastAutoGpsAtMillis = System.currentTimeMillis()
                updateLocationFromDevice(userInitiated = false)
            }
        }
    }

    /** The sync button in the header: fresh GPS fix in GPS mode, then a fresh Umm al-Qura sync. */
    fun syncNow() {
        viewModelScope.launch {
            val location = prefsRepo.getSnapshot().location
            if (location.isGpsMode && locationProvider.hasPermission()) {
                updateLocationFromDevice(userInitiated = true)
            } else {
                refreshAndReschedule(forceRefreshOnline = true, announce = true)
            }
        }
    }

    private fun observeSettingsAndStartClock() {
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { snapshot ->
                activeZoneId = runCatching { ZoneId.of(snapshot.location.timeZoneId) }
                    .getOrElse { ZoneId.systemDefault() }
                _uiState.update {
                    it.copy(location = snapshot.location, activeProfileId = snapshot.activeProfileId)
                }
            }
        }

        // Live 1-second chronometer ticker & automatic midnight rollover trigger
        viewModelScope.launch {
            while (true) {
                val now = LocalDateTime.now(activeZoneId)
                val currentDate = now.toLocalDate()
                if (currentDate != lastObservedDate) {
                    lastObservedDate = currentDate
                    refreshAndReschedule(forceRefreshOnline = true)
                }
                updateCountdownDisplay(now)
                delay(1000L)
            }
        }
    }

    fun refreshPermissions() {
        val status = PrayerAlarmScheduler.readPermissionStatus(getApplication())
        _uiState.update { it.copy(permissionStatus = status) }
    }

    fun refreshAndReschedule(forceRefreshOnline: Boolean, announce: Boolean = false) {
        // A plain refresh must not interrupt a forced sync that is already running.
        if (!forceRefreshOnline && refreshJob?.isActive == true) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch { runRefresh(forceRefreshOnline, announce) }
    }

    private suspend fun runRefresh(forceRefreshOnline: Boolean, announce: Boolean) {
        val myJob = currentCoroutineContext()[Job]
        _uiState.update { it.copy(isSyncingOnline = forceRefreshOnline) }
        try {
            val snapshot = prefsRepo.getSnapshot()
            val zoneId = runCatching { ZoneId.of(snapshot.location.timeZoneId) }
                .getOrElse { ZoneId.systemDefault() }
            activeZoneId = zoneId
            val now = LocalDateTime.now(zoneId)
            val today = now.toLocalDate()
            lastObservedDate = today

            val todayTimings = prayerRepo.getDailyTimings(
                date = today,
                location = snapshot.location,
                forceRefreshOnline = forceRefreshOnline,
            )
            val timeline = scheduler.scheduleAllAlarms(forceRefreshOnline = forceRefreshOnline)
            val nextAlarm = timeline.firstOrNull { it.isNextAlarm }

            val gregorianDisplay = today.format(
                DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale("ar"))
            )
            val hijriDisplay = todayTimings.hijriDateDisplay
                .ifBlank { UmmAlQuraCalculator.formatHijriDateArabic(today) }

            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    hijriDateDisplay = hijriDisplay,
                    gregorianDateDisplay = gregorianDisplay,
                    location = snapshot.location,
                    source = todayTimings.source,
                    timeline = timeline,
                    nextAlarmItem = nextAlarm,
                    nextEvent = UpcomingEvents.next(timeline, now),
                    countdownText = formatCountdown(now, UpcomingEvents.next(timeline, now)),
                    statusBannerMessage = if (announce) {
                        getApplication<Application>().getString(
                            R.string.sync_done_format,
                            snapshot.location.cityNameArabic,
                            todayTimings.source.arabicLabel,
                        )
                    } else {
                        state.statusBannerMessage
                    },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusBannerMessage = getApplication<Application>().getString(R.string.sync_failed),
                )
            }
        } finally {
            if (refreshJob == null || refreshJob == myJob) {
                _uiState.update { it.copy(isSyncingOnline = false) }
            }
        }
    }

    // ---- Quick profiles ----

    fun applyProfile(profileId: String) {
        viewModelScope.launch {
            prefsRepo.applyProfile(profileId)
            refreshAndReschedule(forceRefreshOnline = false)
            toast(getApplication<Application>().getString(R.string.profile_applied, QuickProfiles.defaultName(profileId)))
        }
    }

    // ---- Settings backup ----

    fun exportSettings(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val ok = runCatching {
                val json = SettingsBackupCodec.encode(prefsRepo.exportBackup(), BuildConfig.VERSION_NAME)
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
                        ?: error("cannot open")
                }
            }.isSuccess
            toast(app.getString(if (ok) R.string.backup_export_done else R.string.backup_export_failed))
        }
    }

    fun importSettings(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = runCatching {
                val json = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        require(bytes.size <= 1_000_000) { "too large" }
                        String(bytes)
                    } ?: error("cannot open")
                }
                prefsRepo.importBackup(SettingsBackupCodec.decode(json))
            }
            if (result.isSuccess) {
                refreshAndReschedule(forceRefreshOnline = false)
                toast(app.getString(R.string.backup_import_done))
            } else {
                val invalid = result.exceptionOrNull() is InvalidBackupException
                toast(app.getString(if (invalid) R.string.backup_import_invalid else R.string.backup_import_failed))
            }
        }
    }

    // ---- Adhan audio ----

    fun setAdhanAudio(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val name = runCatching { withContext(Dispatchers.IO) { AdhanAudioStore.importFrom(app, uri) } }
                .getOrNull()
            _uiState.update { it.copy(adhanAudioName = AdhanAudioStore.displayName(app)) }
            toast(app.getString(if (name != null) R.string.adhan_audio_saved else R.string.adhan_audio_failed))
        }
    }

    fun clearAdhanAudio() {
        val app = getApplication<Application>()
        AdhanAudioStore.clear(app)
        _uiState.update { it.copy(adhanAudioName = null) }
    }

    private fun toast(message: String) {
        Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
    }

    /** Global choice of the main alert sound (Adhan or alarm tone) for all prayers. */
    fun setGlobalAlertSound(sound: AlertSound) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            prefsRepo.updateAllConfigs { it.copy(reminderSound = sound) }
            refreshAndReschedule(forceRefreshOnline = false)
            toast(
                app.getString(
                    if (sound == AlertSound.ADHAN) R.string.global_sound_adhan_done else R.string.global_sound_tone_done,
                ),
            )
            if (sound == AlertSound.ADHAN && !AdhanAudioStore.hasAdhan(app)) {
                setStatusBanner(app.getString(R.string.adhan_audio_missing_hint))
            }
        }
    }

    /** Global switch: play the Adhan exactly at prayer time for every prayer. */
    fun setGlobalAdhanCall(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateAllConfigs { it.copy(adhanCallEnabled = enabled) }
            refreshAndReschedule(forceRefreshOnline = false)
        }
    }

    fun togglePrayerEnabled(prayerType: PrayerType, enabled: Boolean) {
        viewModelScope.launch {
            val currentConfig = prefsRepo.getSnapshot().configs[prayerType]
                ?: PrayerAlarmConfig(prayerType)
            prefsRepo.updatePrayerConfig(currentConfig.copy(enabled = enabled))
            refreshAndReschedule(forceRefreshOnline = false)
        }
    }

    fun savePrayerConfig(config: PrayerAlarmConfig) {
        viewModelScope.launch {
            prefsRepo.updatePrayerConfig(config)
            refreshAndReschedule(forceRefreshOnline = false)
        }
    }

    fun selectCity(city: CityOption) {
        // A manual choice wins over a GPS request that is still running.
        gpsJob?.cancel()
        viewModelScope.launch {
            prefsRepo.selectPresetCity(city)
            _uiState.update {
                it.copy(
                    isFetchingGps = false,
                    statusBannerMessage = getApplication<Application>()
                        .getString(R.string.city_selected_format, city.arabicName),
                )
            }
            refreshAndReschedule(forceRefreshOnline = true)
        }
    }

    /** Settings button: the permission has just been granted by the screen. */
    fun fetchCurrentGpsLocation() = updateLocationFromDevice(userInitiated = true)

    private fun updateLocationFromDevice(userInitiated: Boolean) {
        val app = getApplication<Application>()
        gpsJob?.cancel()
        gpsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isFetchingGps = true,
                    statusBannerMessage = if (userInitiated) app.getString(R.string.gps_fetching) else it.statusBannerMessage,
                )
            }
            try {
                when (val fix = locationProvider.fetch()) {
                    is LocationFix.Found -> {
                        val cityName = resolveCityName(app, fix.latitude, fix.longitude)
                        prefsRepo.setGpsLocation(
                            latitude = fix.latitude,
                            longitude = fix.longitude,
                            cityNameArabic = cityName,
                            timeZoneId = ZoneId.systemDefault().id,
                        )
                        val message = app.getString(
                            if (fix.isFresh) R.string.gps_updated_format else R.string.gps_last_known_format,
                            cityName,
                            fix.latitude,
                            fix.longitude,
                        )
                        _uiState.update { it.copy(statusBannerMessage = message) }
                        refreshJob?.cancel()
                        refreshAndReschedule(forceRefreshOnline = true)
                    }
                    LocationFix.PermissionDenied -> if (userInitiated) {
                        setStatusBanner(app.getString(R.string.gps_permission_denied))
                    }
                    LocationFix.LocationDisabled -> if (userInitiated) {
                        setStatusBanner(app.getString(R.string.gps_disabled))
                        refreshAndReschedule(forceRefreshOnline = true)
                    }
                    LocationFix.Unavailable -> if (userInitiated) {
                        setStatusBanner(
                            app.getString(R.string.gps_timeout_format, _uiState.value.location.cityNameArabic),
                        )
                        refreshAndReschedule(forceRefreshOnline = true)
                    }
                }
            } finally {
                _uiState.update { it.copy(isFetchingGps = false) }
            }
        }
    }

    fun triggerTestAlarm() {
        val fajrConfig = _uiState.value.timeline
            .firstOrNull { it.prayerType == PrayerType.FAJR }
            ?.config ?: PrayerAlarmConfig(PrayerType.FAJR)
        scheduler.triggerTestAlarm(fajrConfig)
    }

    fun setStatusBanner(message: String?) {
        _uiState.update { it.copy(statusBannerMessage = message) }
    }

    /**
     * Name for a GPS point: a preset city right next to it (so Yanbu Industrial City is not
     * reported as Yanbu), else the geocoder's locality, else the nearest preset city.
     */
    private suspend fun resolveCityName(app: Application, lat: Double, lng: Double): String {
        PresetCities.nearest(lat, lng, maxKm = 12.0)?.let { return it.arabicName }
        val geocoded = withTimeoutOrNull(GEOCODER_TIMEOUT_MS) { geocode(app, lat, lng) }
        if (!geocoded.isNullOrBlank()) return geocoded
        return PresetCities.nearest(lat, lng)?.arabicName ?: app.getString(R.string.gps_unnamed_place)
    }

    private suspend fun geocode(app: Application, lat: Double, lng: Double): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!Geocoder.isPresent()) return@runCatching null
                val geocoder = Geocoder(app, Locale("ar"))
                @Suppress("DEPRECATION")
                val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<android.location.Address>) {
                                if (cont.isActive) cont.resume(addresses)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                    }
                } else {
                    geocoder.getFromLocation(lat, lng, 1)
                }
                val first = addresses?.firstOrNull()
                first?.locality ?: first?.subAdminArea ?: first?.adminArea
            }.getOrNull()
        }

    private fun updateCountdownDisplay(now: LocalDateTime) {
        val next = UpcomingEvents.next(_uiState.value.timeline, now)
        _uiState.update { it.copy(nextEvent = next, countdownText = formatCountdown(now, next)) }
    }

    private fun formatCountdown(now: LocalDateTime, next: UpcomingEvent?): String {
        if (next == null) return "--:--:--"
        val totalSeconds = Duration.between(now, next.at).seconds.coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    private companion object {
        const val AUTO_GPS_INTERVAL_MS = 15 * 60 * 1000L
        const val GEOCODER_TIMEOUT_MS = 5_000L
        const val STATUS_MESSAGE_MS = 12_000L
    }
}
