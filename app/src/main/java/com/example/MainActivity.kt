package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.model.PrayerAlarmConfig
import com.example.ui.MainViewModel
import com.example.ui.PrayerConfigSheet
import com.example.ui.SettingsScreen
import com.example.ui.TimelineScreen
import com.example.ui.UpdatePromptDialog
import com.example.update.UpdateState
import com.example.update.UpdateViewModel
import com.example.ui.theme.DailyPrayerAlarmTheme

class MainActivity : ComponentActivity() {

    /** Incremented whenever the activity is opened from the "update available" notification. */
    private var openUpdateRequest by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) consumeUpdateIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )

        setContent {
            DailyPrayerAlarmTheme {
                val mainViewModel: MainViewModel = viewModel()
                val updateViewModel: UpdateViewModel = viewModel()
                val updateState by updateViewModel.state.collectAsStateWithLifecycle()
                var showUpdatePrompt by remember { mutableStateOf(false) }
                val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
                val navController = rememberNavController()
                var editingConfig by remember { mutableStateOf<PrayerAlarmConfig?>(null) }

                // Request POST_NOTIFICATIONS on Android 13+ at first launch
                val notificationPermLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) {
                    mainViewModel.refreshPermissions()
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                // Refresh permissions & schedule whenever user returns from system settings
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            mainViewModel.refreshPermissions()
                            mainViewModel.refreshAndReschedule(forceRefreshOnline = false)
                            updateViewModel.onResume()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                // Opened from the update notification: go to settings and check right away
                LaunchedEffect(openUpdateRequest) {
                    if (openUpdateRequest > 0) {
                        if (navController.currentDestination?.route != ROUTE_SETTINGS) {
                            navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                        }
                        showUpdatePrompt = true
                        updateViewModel.checkForUpdate(autoUpdate = false)
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_TIMELINE,
                ) {
                    composable(ROUTE_TIMELINE) {
                        TimelineScreen(
                            uiState = uiState,
                            onTogglePrayer = { prayerType, enabled ->
                                mainViewModel.togglePrayerEnabled(prayerType, enabled)
                            },
                            onEditPrayer = { config -> editingConfig = config },
                            onRefreshClick = {
                                mainViewModel.refreshAndReschedule(forceRefreshOnline = true)
                            },
                            onOpenSettings = {
                                navController.navigate(ROUTE_SETTINGS) {
                                    launchSingleTop = true
                                }
                            },
                            onTestAlarmClick = { mainViewModel.triggerTestAlarm() },
                            onApplyProfile = { id -> mainViewModel.applyProfile(id) },
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            onSelectCity = { city -> mainViewModel.selectCity(city) },
                            onRequestGps = { mainViewModel.fetchCurrentGpsLocation() },
                            onTestAlarm = { mainViewModel.triggerTestAlarm() },
                            onRefreshPermissions = { mainViewModel.refreshPermissions() },
                            onShowMessage = { msg -> mainViewModel.setStatusBanner(msg) },
                            updateState = updateState,
                            currentVersion = updateViewModel.currentVersion,
                            onCheckForUpdate = { updateViewModel.checkForUpdate(autoUpdate = true) },
                            onStartUpdate = { updateViewModel.startUpdate() },
                            onInstallUpdate = { updateViewModel.installAgain() },
                            onPickAdhanAudio = { uri -> mainViewModel.setAdhanAudio(uri) },
                            onClearAdhanAudio = { mainViewModel.clearAdhanAudio() },
                            onExportSettings = { uri -> mainViewModel.exportSettings(uri) },
                            onImportSettings = { uri -> mainViewModel.importSettings(uri) },
                        )
                    }
                }

                val availableUpdate = updateState as? UpdateState.Available
                if (showUpdatePrompt && availableUpdate != null) {
                    UpdatePromptDialog(
                        state = availableUpdate,
                        onUpdateNow = {
                            showUpdatePrompt = false
                            updateViewModel.startUpdate()
                        },
                        onLater = { showUpdatePrompt = false },
                    )
                }

                editingConfig?.let { config ->
                    PrayerConfigSheet(
                        initialConfig = config,
                        hasAdhanAudio = uiState.adhanAudioName != null,
                        onDismiss = { editingConfig = null },
                        onSave = { updated ->
                            mainViewModel.savePrayerConfig(updated)
                            editingConfig = null
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeUpdateIntent(intent)
    }

    private fun consumeUpdateIntent(intent: Intent?) {
        if (intent != null && intent.action == ACTION_OPEN_UPDATE) {
            openUpdateRequest++
            intent.action = Intent.ACTION_MAIN // don't re-trigger on recreation
        }
    }

    companion object {
        const val ACTION_OPEN_UPDATE = "com.example.action.OPEN_UPDATE"
        const val ROUTE_TIMELINE = "timeline"
        const val ROUTE_SETTINGS = "settings"
    }
}
