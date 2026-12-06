package com.example.ui

import android.annotation.SuppressLint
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
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

    private var activeZoneId: ZoneId = ZoneId.systemDefault()
    private var lastObservedDate: LocalDate = LocalDate.now()

    init {
        _uiState.update { it.copy(adhanAudioName = AdhanAudioStore.displayName(application)) }
        refreshPermissions()
        observeSettingsAndStartClock()
        refreshAndReschedule(forceRefreshOnline = false)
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

    fun refreshAndReschedule(forceRefreshOnline: Boolean) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncingOnline = forceRefreshOnline,
                    statusBannerMessage = null,
                )
            }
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
                    isSyncingOnline = false,
                    hijriDateDisplay = hijriDisplay,
                    gregorianDateDisplay = gregorianDisplay,
                    location = snapshot.location,
                    source = todayTimings.source,
                    timeline = timeline,
                    nextAlarmItem = nextAlarm,
                    countdownText = formatCountdown(now, nextAlarm),
                )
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
        viewModelScope.launch {
            prefsRepo.selectPresetCity(city)
            refreshAndReschedule(forceRefreshOnline = true)
        }
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentGpsLocation() {
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingGps = true, statusBannerMessage = null) }
            val app = getApplication<Application>()
            val client = LocationServices.getFusedLocationProviderClient(app)

            val location = suspendCancellableCoroutine<android.location.Location?> { cont ->
                val tokenSource = CancellationTokenSource()
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, tokenSource.token)
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
                cont.invokeOnCancellation { tokenSource.cancel() }
            }

            if (location == null) {
                _uiState.update {
                    it.copy(
                        isFetchingGps = false,
                        statusBannerMessage = "تعذر تحديد الموقع الحالي، يرجى المحاولة أو اختيار مدينة",
                    )
                }
                return@launch
            }

            val cityName = resolveArabicCityName(app, location.latitude, location.longitude)
            val tzId = ZoneId.systemDefault().id
            prefsRepo.setGpsLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                cityNameArabic = cityName,
                timeZoneId = tzId,
            )
            _uiState.update { it.copy(isFetchingGps = false) }
            refreshAndReschedule(forceRefreshOnline = true)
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

    private suspend fun resolveArabicCityName(
        app: Application,
        lat: Double,
        lng: Double,
    ): String = withContext(Dispatchers.IO) {
        runCatching {
            val geocoder = Geocoder(app, Locale("ar"))
            @Suppress("DEPRECATION")
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lng, 1) { list ->
                        if (cont.isActive) cont.resume(list)
                    }
                }
            } else {
                geocoder.getFromLocation(lat, lng, 1)
            }
            val first = addresses?.firstOrNull()
            first?.locality ?: first?.subAdminArea ?: first?.adminArea
        }.getOrNull() ?: String.format(Locale.US, "GPS (%.2f, %.2f)", lat, lng)
    }

    private fun updateCountdownDisplay(now: LocalDateTime) {
        val next = _uiState.value.nextAlarmItem
        _uiState.update { it.copy(countdownText = formatCountdown(now, next)) }
    }

    private fun formatCountdown(now: LocalDateTime, nextItem: PrayerTimelineItem?): String {
        if (nextItem == null) return "--:--:--"
        val duration = Duration.between(now, nextItem.nextAlarmDateTime)
        val totalSeconds = duration.seconds.coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
