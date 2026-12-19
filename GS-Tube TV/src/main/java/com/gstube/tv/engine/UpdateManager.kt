package com.gstube.tv.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.gstube.tv.BuildConfig
import com.liskovsoft.appupdatechecker2.AppUpdateChecker
import com.liskovsoft.appupdatechecker2.AppUpdateCheckerListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val updateReady: Boolean = false,
    val showDialog: Boolean = false,
    val latestVersionName: String? = null,
    val changelog: List<String> = emptyList(),
    val apkPath: String? = null,
    val statusText: String? = null
)

class UpdateManager(context: Context) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var manualTrigger = false

    private val checker = AppUpdateChecker(appContext, object : AppUpdateCheckerListener {
        override fun onUpdateFound(versionName: String?, changelog: MutableList<String>?, apkPath: String?) {
            manualTrigger = false
            _state.value = AppUpdateUiState(
                isChecking = false,
                updateReady = !apkPath.isNullOrBlank(),
                showDialog = !apkPath.isNullOrBlank(),
                latestVersionName = versionName,
                changelog = changelog?.toList().orEmpty(),
                apkPath = apkPath,
                statusText = versionName?.let { "Version $it ready to install" } ?: "Update ready"
            )
        }

        override fun onUpdateError(error: Exception?) {
            val msg = error?.message.orEmpty()
            val wasManual = manualTrigger
            manualTrigger = false
            val friendly = when {
                msg.contains(AppUpdateCheckerListener.LATEST_VERSION, ignoreCase = true) ->
                    "You're on the latest version (${BuildConfig.VERSION_NAME})"
                msg.contains(AppUpdateCheckerListener.UPDATE_CHECK_DISABLED, ignoreCase = true) ->
                    null
                wasManual -> "No TV update manifest published yet"
                else -> null
            }
            _state.value = _state.value.copy(
                isChecking = false,
                statusText = friendly ?: _state.value.statusText
            )
        }
    })

    private fun manifestUrls(): Array<String>? {
        val overrideUrl = RemoteConfigManager.current.updateManifestUrlOverride
        val url = (overrideUrl ?: BuildConfig.UPDATE_MANIFEST_URL).trim()
        if (url.isBlank() || url.contains("YOUR_GITHUB_USER")) return null
        return arrayOf(url)
    }

    fun checkOnStartup() {
        val urls = manifestUrls() ?: return
        runCatching {
            checker.setUpdateCheckEnabled(true)
            checker.checkForUpdates(urls)
        }
    }

    fun checkNowManual() {
        RemoteConfigManager.refreshAsync(appContext, force = true)
        val urls = manifestUrls()
        if (urls == null) {
            _state.value = _state.value.copy(
                isChecking = false,
                statusText = "GitHub update feed URL not configured yet"
            )
            return
        }
        manualTrigger = true
        _state.value = _state.value.copy(isChecking = true, statusText = "Checking for updates...")
        runCatching {
            checker.forceCheckForUpdates(urls)
        }.onFailure {
            manualTrigger = false
            _state.value = _state.value.copy(isChecking = false, statusText = "Update check failed")
        }
    }

    fun installUpdate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appContext.packageManager.canRequestPackageInstalls()) {
            val opened = runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            }.isSuccess
            _state.value = _state.value.copy(
                showDialog = true,
                statusText = if (opened) {
                    "Enable 'Allow from this source' for GS Tube TV, then select Install Update"
                } else {
                    "Allow installing unknown apps for GS Tube TV in Android TV Settings"
                }
            )
            return
        }
        runCatching {
            checker.installUpdate()
            _state.value = _state.value.copy(showDialog = false)
        }.onFailure { err ->
            Log.e("GSTvUpdater", "installUpdate failed", err)
            _state.value = _state.value.copy(
                showDialog = true,
                statusText = "Allow installing apps from GS Tube TV in Android settings"
            )
        }
    }

    fun reopenDialog() {
        if (_state.value.updateReady) {
            _state.value = _state.value.copy(showDialog = true)
        }
    }

    fun dismissDialog() {
        _state.value = _state.value.copy(showDialog = false)
    }
}
