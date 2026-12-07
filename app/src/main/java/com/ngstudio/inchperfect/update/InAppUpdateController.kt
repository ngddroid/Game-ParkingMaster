package com.ngstudio.carparkingmaster.update

import android.app.Activity
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallErrorCode
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.ngstudio.carparkingmaster.telemetry.Analytics
import com.ngstudio.carparkingmaster.telemetry.CrashReporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Downloading(val progressPercent: Int) : UpdateUiState
    data object Downloaded : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Info(val message: String) : UpdateUiState
}

/**
 * Manages Google Play In-App Updates (both Flexible and Immediate flows).
 * Must be created before [ComponentActivity.onStart] so [registerForActivityResult] succeeds.
 */
class InAppUpdateController(private val activity: ComponentActivity) {
    private val manager: AppUpdateManager = AppUpdateManagerFactory.create(activity)
    private var activeType: Int = AppUpdateType.FLEXIBLE
    private var listenerRegistered = false

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state

    private val launcher: ActivityResultLauncher<IntentSenderRequest> =
        activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                Analytics.logInAppUpdate("prompt_accepted", updateTypeName(activeType))
            } else {
                Analytics.logInAppUpdate("prompt_dismissed", "code_${result.resultCode}")
                if (activeType == AppUpdateType.FLEXIBLE && _state.value is UpdateUiState.Checking) {
                    _state.value = UpdateUiState.Idle
                }
            }
        }

    private val installListener = InstallStateUpdatedListener { state ->
        when (state.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                val total = state.totalBytesToDownload()
                val pct = if (total > 0) ((state.bytesDownloaded() * 100L) / total).toInt().coerceIn(0, 100) else 0
                _state.value = UpdateUiState.Downloading(pct)
            }
            InstallStatus.DOWNLOADED -> {
                _state.value = UpdateUiState.Downloaded
                Analytics.logInAppUpdate("downloaded", "flexible")
            }
            InstallStatus.INSTALLED -> {
                _state.value = UpdateUiState.Idle
                unregisterListener()
            }
            InstallStatus.FAILED -> {
                _state.value = UpdateUiState.Info("Update download failed (error ${state.installErrorCode()})")
                Analytics.logInAppUpdate("download_failed", "err_${state.installErrorCode()}")
            }
            InstallStatus.CANCELED -> {
                _state.value = UpdateUiState.Idle
            }
            else -> {}
        }
    }

    fun checkForUpdates(manual: Boolean = false) {
        if (manual) _state.value = UpdateUiState.Checking
        manager.appUpdateInfo
            .addOnSuccessListener { info -> handleAppUpdateInfo(info, manual) }
            .addOnFailureListener { err ->
                Log.d(TAG, "In-app update check failed: ${err.message}")
                if (manual) {
                    val code = (err as? InstallException)?.errorCode
                    val msg = when (code) {
                        InstallErrorCode.ERROR_APP_NOT_OWNED,
                        InstallErrorCode.ERROR_PLAY_STORE_NOT_FOUND,
                        InstallErrorCode.ERROR_API_NOT_AVAILABLE ->
                            "Available on Google Play builds"
                        else -> "Unable to check right now"
                    }
                    _state.value = UpdateUiState.Info(msg)
                } else {
                    _state.value = UpdateUiState.Idle
                }
            }
    }

    fun onResume() {
        manager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) {
                _state.value = UpdateUiState.Downloaded
                return@addOnSuccessListener
            }
            if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                startFlow(info, AppUpdateType.IMMEDIATE)
            }
        }
    }

    fun completeFlexibleUpdate() {
        Analytics.logInAppUpdate("complete_clicked", "flexible")
        manager.completeUpdate()
    }

    fun dismissBanner() {
        if (_state.value !is UpdateUiState.Downloading) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun clearStatusMessage() {
        if (_state.value is UpdateUiState.UpToDate || _state.value is UpdateUiState.Info) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun destroy() {
        unregisterListener()
    }

    private fun handleAppUpdateInfo(info: AppUpdateInfo, manual: Boolean) {
        if (info.installStatus() == InstallStatus.DOWNLOADED) {
            _state.value = UpdateUiState.Downloaded
            return
        }
        if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) {
            _state.value = if (manual) UpdateUiState.UpToDate else UpdateUiState.Idle
            if (manual) Analytics.logInAppUpdate("manual_check", "up_to_date")
            return
        }

        val staleness = info.clientVersionStalenessDays() ?: 0
        val priority = info.updatePriority()
        val preferImmediate = priority >= 4 || staleness >= 7

        val chosenType = when {
            preferImmediate && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
            else -> null
        }

        if (chosenType == null) {
            _state.value = if (manual) UpdateUiState.Info("Update pending on Google Play") else UpdateUiState.Idle
            return
        }

        Analytics.logInAppUpdate("update_available", updateTypeName(chosenType))
        startFlow(info, chosenType)
    }

    private fun startFlow(info: AppUpdateInfo, type: Int) {
        activeType = type
        if (type == AppUpdateType.FLEXIBLE) registerListener()
        runCatching {
            val options = AppUpdateOptions.newBuilder(type)
                .setAllowAssetPackDeletion(true)
                .build()
            manager.startUpdateFlowForResult(info, launcher, options)
        }.onFailure { err ->
            CrashReporter.recordNonFatal("InAppUpdate.startFlow", err)
            _state.value = UpdateUiState.Idle
        }
    }

    private fun registerListener() {
        if (listenerRegistered) return
        manager.registerListener(installListener)
        listenerRegistered = true
    }

    private fun unregisterListener() {
        if (!listenerRegistered) return
        runCatching { manager.unregisterListener(installListener) }
        listenerRegistered = false
    }

    private fun updateTypeName(type: Int) =
        if (type == AppUpdateType.IMMEDIATE) "immediate" else "flexible"

    companion object {
        private const val TAG = "IPUpdate"
    }
}
