package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CityOption
import com.example.model.PresetCities
import com.example.update.UpdateState
import com.example.ui.theme.AlabasterPrimary
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AlertCrimsonDim
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.ChronometerGold
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.EmeraldPulseDim
import com.example.ui.theme.HairlineActive
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SageSecondary

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onSelectCity: (CityOption) -> Unit,
    onRequestGps: () -> Unit,
    onTestAlarm: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onShowMessage: (String) -> Unit,
    updateState: UpdateState,
    currentVersion: String,
    onCheckForUpdate: () -> Unit,
    onStartUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onPickAdhanAudio: (Uri) -> Unit = {},
    onClearAdhanAudio: () -> Unit = {},
    onExportSettings: (Uri) -> Unit = {},
    onSetGlobalSound: (com.example.model.AlertSound) -> Unit = {},
    onSetGlobalAdhanCall: (Boolean) -> Unit = {},
    onImportSettings: (Uri) -> Unit = {},
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    var cityQuery by rememberSaveable { mutableStateOf("") }
    val filteredCities = PresetCities.search(cityQuery)

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onRequestGps()
        } else {
            onShowMessage(context.getString(R.string.gps_permission_denied))
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        onRefreshPermissions()
    }

    val adhanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onPickAdhanAudio)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(onExportSettings) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onImportSettings)
    }

    Scaffold(
        containerColor = AmoledBlack,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AmoledBlack)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_content_desc),
                            tint = AlabasterPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = AlabasterPrimary,
                    )
                }

                HorizontalDivider(color = HairlineDivider)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                ) {
                    // Section 0: In-app self-update from public GitHub Releases
                    item(key = "update_section") {
                        SectionTitle(stringResource(R.string.update_section))
                        UpdateSectionContent(
                            state = updateState,
                            currentVersion = currentVersion,
                            onCheckForUpdate = onCheckForUpdate,
                            onStartUpdate = onStartUpdate,
                            onInstallUpdate = onInstallUpdate,
                        )
                        HorizontalDivider(color = HairlineDivider)
                    }

                    // Adhan audio used by "الأذان" sound options
                    item(key = "adhan_audio_section") {
                        SectionTitle(stringResource(R.string.adhan_audio_section))
                        AdhanAudioSectionContent(
                            adhanAudioName = uiState.adhanAudioName,
                            onPick = { adhanPicker.launch(arrayOf("audio/*")) },
                            onClear = onClearAdhanAudio,
                        )
                        GlobalAlertSoundContent(
                            timeline = uiState.timeline,
                            hasAdhanAudio = uiState.adhanAudioName != null,
                            onSetSound = onSetGlobalSound,
                            onSetAdhanCall = onSetGlobalAdhanCall,
                        )
                        HorizontalDivider(color = HairlineDivider)
                    }

                    // Settings backup & restore (JSON)
                    item(key = "backup_section") {
                        SectionTitle(stringResource(R.string.backup_section))
                        BackupSectionContent(
                            onExport = {
                                exportLauncher.launch("prayer-alarm-settings-${java.time.LocalDate.now()}.json")
                            },
                            onImport = {
                                importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                            },
                        )
                        HorizontalDivider(color = HairlineDivider)
                    }

                    // Section 1: One UI Permissions & Reliability
                    item(key = "permissions_header") {
                        SectionTitle(stringResource(R.string.permissions_section))
                    }

                    item(key = "perm_exact_alarm") {
                        PermissionStatusRow(
                            icon = Icons.Outlined.Alarm,
                            title = stringResource(R.string.perm_exact_alarm),
                            granted = uiState.permissionStatus.exactAlarmsGranted,
                            onActionClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    runCatching { context.startActivity(intent) }
                                }
                            },
                        )
                        HorizontalDivider(color = HairlineDivider)
                    }

                    item(key = "perm_notifications") {
                        PermissionStatusRow(
                            icon = Icons.Outlined.Notifications,
                            title = stringResource(R.string.perm_notifications),
                            granted = uiState.permissionStatus.notificationsGranted,
                            onActionClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    runCatching { context.startActivity(intent) }
                                }
                            },
                        )
                        HorizontalDivider(color = HairlineDivider)
                    }

                    item(key = "perm_battery") {
                        PermissionStatusRow(
                            icon = Icons.Filled.BatteryChargingFull,
                            title = stringResource(R.string.perm_battery),
                            granted = uiState.permissionStatus.batteryUnrestricted,
                            onActionClick = {
                                val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                runCatching { context.startActivity(directIntent) }
                                    .onFailure { runCatching { context.startActivity(fallbackIntent) } }
                            },
                        )
                        HorizontalDivider(color = HairlineDivider)
                    }

                    // Section 2: Test Alarm
                    item(key = "test_alarm_section") {
                        SectionTitle(stringResource(R.string.test_alarm_section))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.test_alarm_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SageSecondary,
                            )
                            Button(
                                onClick = onTestAlarm,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("settings_test_alarm_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ChronometerGold,
                                    contentColor = AmoledBlack,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.test_alarm_button),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        HorizontalDivider(color = HairlineDivider)
                    }

                    // Section 3: Location & Cities
                    item(key = "location_header") {
                        SectionTitle(stringResource(R.string.city_location_section))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Current location summary
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianSurface)
                                    .padding(12.dp)
                                    .testTag("current_location_card"),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = uiState.location.cityNameArabic,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ChronometerGold,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(
                                        if (uiState.location.isGpsMode) R.string.gps_mode_active else R.string.city_mode_active,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AlabasterPrimary,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.gps_coords_format,
                                        uiState.location.latitude,
                                        uiState.location.longitude,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SageSecondary,
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                },
                                enabled = !uiState.isFetchingGps,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("gps_location_button"),
                            ) {
                                if (uiState.isFetchingGps) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = ChronometerGold,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.GpsFixed,
                                        contentDescription = null,
                                        tint = EmeraldPulse,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.use_gps_button),
                                    color = AlabasterPrimary,
                                )
                            }

                            uiState.statusBannerMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ChronometerGold,
                                    modifier = Modifier.testTag("location_status_text"),
                                )
                            }

                            OutlinedTextField(
                                value = cityQuery,
                                onValueChange = { cityQuery = it },
                                label = { Text(stringResource(R.string.city_search_hint)) },
                                singleLine = true,
                                leadingIcon = {
                                    Icon(Icons.Filled.Search, contentDescription = null, tint = SageSecondary)
                                },
                                trailingIcon = {
                                    if (cityQuery.isNotEmpty()) {
                                        IconButton(onClick = { cityQuery = "" }) {
                                            Icon(Icons.Filled.Clear, contentDescription = null, tint = SageSecondary)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("city_search_field"),
                            )
                            if (filteredCities.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.city_search_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SageSecondary,
                                )
                            }
                        }
                    }

                    items(
                        items = filteredCities,
                        key = { it.id },
                    ) { city ->
                        val isSelected = !uiState.location.isGpsMode &&
                            uiState.location.selectedCityId == city.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) ObsidianSurface else AmoledBlack)
                                .clickable { onSelectCity(city) }
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .testTag("city_item_${city.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = city.arabicName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isSelected) ChronometerGold else AlabasterPrimary,
                                )
                                Text(
                                    text = city.countryArabic,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SageSecondary,
                                )
                            }
                            RadioButton(
                                selected = isSelected,
                                onClick = { onSelectCity(city) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = ChronometerGold,
                                    unselectedColor = SageSecondary,
                                ),
                            )
                        }
                        HorizontalDivider(color = HairlineDivider)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = ChronometerGold,
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianSurface)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    onActionClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) EmeraldPulse else AlertCrimson,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = AlabasterPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = if (granted) EmeraldPulse else AlertCrimson,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(
                            if (granted) R.string.perm_granted else R.string.perm_missing
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (granted) EmeraldPulse else AlertCrimson,
                    )
                }
            }
        }

        if (!granted) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(AlertCrimsonDim)
                    .border(1.dp, AlertCrimson.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.perm_open_settings),
                    style = MaterialTheme.typography.labelLarge,
                    color = AlabasterPrimary,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(EmeraldPulseDim)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.perm_granted),
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldPulse,
                )
            }
        }
    }
}
