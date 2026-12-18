package com.utube.mobile.engine

import android.content.Context
import android.util.Log
import com.liskovsoft.sharedutils.okhttp.OkHttpManager
import com.utube.mobile.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONObject

data class RemoteEngineConfig(
    val tvClientVersion: String = DEFAULT_TV_CLIENT_VERSION,
    val webClientVersion: String = DEFAULT_WEB_CLIENT_VERSION,
    val ytMusicClientVersion: String = DEFAULT_YTMUSIC_CLIENT_VERSION,
    val webApiKey: String = DEFAULT_WEB_API_KEY,
    val updateManifestUrlOverride: String? = null
) {
    companion object {
        const val DEFAULT_TV_CLIENT_VERSION = "7.20260901.15.00"
        const val DEFAULT_WEB_CLIENT_VERSION = "2.20260907.06.00"
        const val DEFAULT_YTMUSIC_CLIENT_VERSION = "1.20260707.12.00"
        const val DEFAULT_WEB_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    }
}

/**
 * Fetches lightweight OTA engine parameters (client versions, InnerTube keys, update URL)
 * so routine YouTube key/version rotations can be fixed immediately without waiting for an APK rebuild.
 */
object RemoteConfigManager {
    private const val PREFS_NAME = "utube_remote_config"
    private const val KEY_JSON = "config_json"
    private const val KEY_FETCHED_AT = "fetched_at_ms"
    private const val CACHE_TTL_MS = 3 * 60 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var current: RemoteEngineConfig = RemoteEngineConfig()
        private set

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(KEY_JSON, null)?.let { cached ->
            parseJson(cached)?.let { current = it }
        }
        val lastAt = prefs.getLong(KEY_FETCHED_AT, 0L)
        if (System.currentTimeMillis() - lastAt >= CACHE_TTL_MS) {
            refreshAsync(context.applicationContext, force = false)
        }
    }

    fun refreshAsync(context: Context, force: Boolean = false) {
        val url = BuildConfig.REMOTE_CONFIG_URL.trim()
        if (url.isBlank() || url.contains("YOUR_GITHUB_USER")) return

        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastAt = prefs.getLong(KEY_FETCHED_AT, 0L)
        if (!force && System.currentTimeMillis() - lastAt < CACHE_TTL_MS) return

        scope.launch {
            runCatching {
                val req = Request.Builder().url(url).get().build()
                OkHttpManager.instance().client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.d("UTubeRemoteCfg", "Remote config fetch skipped http=${resp.code()}")
                        return@use
                    }
                    val body = resp.body()?.string()?.trim().orEmpty()
                    val parsed = parseJson(body) ?: return@use
                    current = parsed
                    prefs.edit()
                        .putString(KEY_JSON, body)
                        .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
                        .apply()
                    Log.d(
                        "UTubeRemoteCfg",
                        "Loaded OTA config tvVer=${parsed.tvClientVersion} webVer=${parsed.webClientVersion}"
                    )
                }
            }
        }
    }

    private fun parseJson(raw: String): RemoteEngineConfig? {
        return runCatching {
            val obj = JSONObject(raw)
            RemoteEngineConfig(
                tvClientVersion = obj.optString("tvClientVersion")
                    .takeIf { it.isNotBlank() } ?: RemoteEngineConfig.DEFAULT_TV_CLIENT_VERSION,
                webClientVersion = obj.optString("webClientVersion")
                    .takeIf { it.isNotBlank() } ?: RemoteEngineConfig.DEFAULT_WEB_CLIENT_VERSION,
                ytMusicClientVersion = obj.optString("ytMusicClientVersion")
                    .takeIf { it.isNotBlank() } ?: RemoteEngineConfig.DEFAULT_YTMUSIC_CLIENT_VERSION,
                webApiKey = obj.optString("webApiKey")
                    .takeIf { it.isNotBlank() } ?: RemoteEngineConfig.DEFAULT_WEB_API_KEY,
                updateManifestUrlOverride = obj.optString("updateManifestUrl").takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }
}
