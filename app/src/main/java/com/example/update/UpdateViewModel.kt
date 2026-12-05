package com.example.update

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latestVersion: String) : UpdateState
    data object NoReleasePublished : UpdateState
    data object NetworkError : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    /** progress in 0f..1f, or -1f when the size is unknown. */
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    data class NeedsInstallPermission(val release: ReleaseInfo, val apk: File) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apk: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

class UpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppUpdateRepository(application)

    val currentVersion: String = repo.currentVersionName

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var job: Job? = null

    /**
     * Checks GitHub Releases now. With [autoUpdate], a newer version is downloaded and handed to
     * the package installer straight away; otherwise the newer release is shown as a prompt.
     */
    fun checkForUpdate(autoUpdate: Boolean) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            _state.value = UpdateState.Checking
            val release = try {
                when (val result = repo.checkForUpdate()) {
                    is UpdateCheckResult.NewerAvailable -> result.release
                    is UpdateCheckResult.UpToDate -> {
                        _state.value = UpdateState.UpToDate(result.latestVersion)
                        return@launch
                    }
                    UpdateCheckResult.NoReleasePublished -> {
                        _state.value = UpdateState.NoReleasePublished
                        return@launch
                    }
                }
            } catch (e: Exception) {
                _state.value = e.toUpdateState()
                return@launch
            }
            _state.value = UpdateState.Available(release)
            if (autoUpdate) download(release)
        }
    }

    fun startUpdate() {
        val release = (state.value as? UpdateState.Available)?.release ?: return
        if (job?.isActive == true) return
        job = viewModelScope.launch { download(release) }
    }

    private suspend fun download(release: ReleaseInfo) {
        _state.value = UpdateState.Downloading(release, 0f)
        val apk = try {
            repo.downloadApk(release) { p -> _state.value = UpdateState.Downloading(release, p) }
        } catch (e: Exception) {
            _state.value = e.toUpdateState()
            return
        }
        launchInstaller(release, apk)
    }

    /** Call when returning from the "install unknown apps" settings screen. */
    fun onResume() {
        val pending = state.value as? UpdateState.NeedsInstallPermission ?: return
        if (repo.canInstallPackages()) launchInstaller(pending.release, pending.apk)
    }

    fun installAgain() {
        when (val s = state.value) {
            is UpdateState.ReadyToInstall -> launchInstaller(s.release, s.apk)
            is UpdateState.NeedsInstallPermission -> launchInstaller(s.release, s.apk)
            else -> Unit
        }
    }

    fun dismiss() {
        if (job?.isActive != true) _state.value = UpdateState.Idle
    }

    private fun launchInstaller(release: ReleaseInfo, apk: File) {
        val context = getApplication<Application>()
        if (!apk.exists()) {
            _state.value = UpdateState.Available(release)
            return
        }
        if (!repo.canInstallPackages()) {
            _state.value = UpdateState.NeedsInstallPermission(release, apk)
            startSafely(repo.unknownSourcesSettingsIntent())
            return
        }
        _state.value = UpdateState.ReadyToInstall(release, apk)
        if (!startSafely(repo.installIntent(apk))) {
            _state.value = UpdateState.Failed(context.getString(com.example.R.string.update_install_failed))
        }
    }

    private fun Exception.toUpdateState(): UpdateState =
        if (this is IOException) UpdateState.NetworkError
        else UpdateState.Failed(message ?: javaClass.simpleName)

    private fun startSafely(intent: Intent): Boolean =
        runCatching { getApplication<Application>().startActivity(intent) }.isSuccess
}
