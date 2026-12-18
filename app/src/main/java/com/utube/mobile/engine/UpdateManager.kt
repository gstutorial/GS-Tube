package com.utube.mobile.engine

import android.content.Context
import android.util.Log
import com.liskovsoft.appupdatechecker2.AppUpdateChecker
import com.liskovsoft.appupdatechecker2.AppUpdateCheckerListener
import com.utube.mobile.BuildConfig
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

/**
 * Wraps SmartTube's AppUpdateChecker to pull signed release APKs from UTube-Mobile GitHub Releases
 * whenever upstream SmartTube engine changes trigger a new CI build.
 */
class UpdateManager(context: Context) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var manualTrigger = false

    private val checker = AppUpdateChecker(appContext, object : AppUpdateCheckerListener {
        override fun onUpdateFound(versionName: String?, changelog: MutableList<String>?, apkPath: String?) {
            Log.d("UTubeUpdater", "Update ready version=$versionName apk=$apkPath")
            manualTrigger = false
            _state.value = AppUpdateUiState(
                isChecking = false,
                updateReady = !apkPath.isNullOrBlank(),
                showDialog = !apkPath.isNullOrBlank(),
                latestVersionName = versionName,
                changelog = changelog?.toList().orEmpty(),
                apkPath = apkPath,
                statusText = versionName?.let { "Version $it ready to install" } ?: "Update ready to install"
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
                wasManual ->
                    "Unable to check updates right now"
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
        runCatching {
            checker.installUpdate()
            _state.value = _state.value.copy(showDialog = false)
        }.onFailure { err ->
            Log.e("UTubeUpdater", "installUpdate failed", err)
            _state.value = _state.value.copy(
                statusText = "Allow installing apps from GS Tube in Android settings and retry"
            )
        }
    }

    fun dismissDialog() {
        _state.value = _state.value.copy(showDialog = false)
    }
}
