package com.utube.mobile.engine

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class AppThemeMode {
    SYSTEM, LIGHT, DARK, AMOLED
}

enum class BackgroundPlayMode {
    ALWAYS, PIP, OFF
}

enum class PreferredCodec(val label: String) {
    AUTO("Auto"),
    AV1("AV1"),
    VP9("VP9"),
    AVC("H.264 / AVC")
}

data class WatchProgressEntry(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long
)

data class UTubeSettingsState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val sponsorBlockEnabled: Boolean = true,
    val skipSponsors: Boolean = true,
    val skipIntros: Boolean = true,
    val skipOutros: Boolean = true,
    val skipSelfPromo: Boolean = true,
    val skipInteraction: Boolean = false,
    val deArrowEnabled: Boolean = true,
    val returnYouTubeDislikeEnabled: Boolean = true,
    val backgroundPlayMode: BackgroundPlayMode = BackgroundPlayMode.PIP,
    val swipeGesturesEnabled: Boolean = true,
    val preferredCodec: PreferredCodec = PreferredCodec.AUTO,
    val maxResolutionHeight: Int = 0, // 0 = Auto (highest available)
    val defaultPlaybackSpeed: Float = 1.0f,
    val searchHistory: List<String> = emptyList(),
    val hiddenVideoIds: Set<String> = emptySet(),
    val blockedChannelKeys: Set<String> = emptySet(),
    val watchLaterVideos: List<VideoCardItem> = emptyList(),
    val watchHistoryVideos: List<VideoCardItem> = emptyList()
)

class UTubePreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("utube_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<UTubeSettingsState> = _state.asStateFlow()

    private val watchProgressMap = mutableMapOf<String, WatchProgressEntry>().apply {
        putAll(loadWatchProgress())
    }
    private val _watchProgressFractions = MutableStateFlow<Map<String, Float>>(computeFractionMap())
    val watchProgressFractions: StateFlow<Map<String, Float>> = _watchProgressFractions.asStateFlow()

    private fun computeFractionMap(): Map<String, Float> {
        return synchronized(watchProgressMap) {
            watchProgressMap.mapValues { (_, e) ->
                if (e.durationMs > 0L) (e.positionMs.toFloat() / e.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            }
        }
    }

    private fun load(): UTubeSettingsState {
        val theme = runCatching {
            AppThemeMode.valueOf(prefs.getString("theme_mode", AppThemeMode.SYSTEM.name)!!)
        }.getOrDefault(AppThemeMode.SYSTEM)
        val bgMode = runCatching {
            BackgroundPlayMode.valueOf(prefs.getString("bg_mode", BackgroundPlayMode.PIP.name)!!)
        }.getOrDefault(BackgroundPlayMode.PIP)
        val codec = runCatching {
            PreferredCodec.valueOf(prefs.getString("preferred_codec", PreferredCodec.AUTO.name)!!)
        }.getOrDefault(PreferredCodec.AUTO)

        return UTubeSettingsState(
            themeMode = theme,
            dynamicColor = prefs.getBoolean("dynamic_color", false),
            sponsorBlockEnabled = prefs.getBoolean("sb_enabled", true),
            skipSponsors = prefs.getBoolean("sb_sponsor", true),
            skipIntros = prefs.getBoolean("sb_intro", true),
            skipOutros = prefs.getBoolean("sb_outro", true),
            skipSelfPromo = prefs.getBoolean("sb_selfpromo", true),
            skipInteraction = prefs.getBoolean("sb_interaction", false),
            deArrowEnabled = prefs.getBoolean("dearrow_enabled", true),
            returnYouTubeDislikeEnabled = prefs.getBoolean("ryd_enabled", true),
            backgroundPlayMode = bgMode,
            swipeGesturesEnabled = prefs.getBoolean("swipe_gestures", true),
            preferredCodec = codec,
            maxResolutionHeight = prefs.getInt("max_res_height", 0),
            defaultPlaybackSpeed = prefs.getFloat("default_speed", 1.0f),
            searchHistory = loadStringList("search_history"),
            hiddenVideoIds = loadStringList("hidden_video_ids").toSet(),
            blockedChannelKeys = loadStringList("blocked_channel_keys").toSet(),
            watchLaterVideos = loadVideoCardList("watch_later_json", "wl_"),
            watchHistoryVideos = loadVideoCardList("watch_history_json", "wh_")
        )
    }

    private fun update(block: UTubeSettingsState.() -> UTubeSettingsState) {
        val next = _state.value.block()
        _state.value = next
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        update { copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean("dynamic_color", enabled).apply()
        update { copy(dynamicColor = enabled) }
    }

    fun setSponsorBlockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("sb_enabled", enabled).apply()
        update { copy(sponsorBlockEnabled = enabled) }
    }

    fun setSponsorCategory(category: String, enabled: Boolean) {
        when (category) {
            "sponsor" -> {
                prefs.edit().putBoolean("sb_sponsor", enabled).apply()
                update { copy(skipSponsors = enabled) }
            }
            "intro" -> {
                prefs.edit().putBoolean("sb_intro", enabled).apply()
                update { copy(skipIntros = enabled) }
            }
            "outro" -> {
                prefs.edit().putBoolean("sb_outro", enabled).apply()
                update { copy(skipOutros = enabled) }
            }
            "selfpromo" -> {
                prefs.edit().putBoolean("sb_selfpromo", enabled).apply()
                update { copy(skipSelfPromo = enabled) }
            }
            "interaction" -> {
                prefs.edit().putBoolean("sb_interaction", enabled).apply()
                update { copy(skipInteraction = enabled) }
            }
        }
    }

    fun activeSponsorCategories(): Set<String> {
        val s = _state.value
        val set = mutableSetOf<String>()
        if (s.skipSponsors) set.add("sponsor")
        if (s.skipIntros) set.add("intro")
        if (s.skipOutros) set.add("outro")
        if (s.skipSelfPromo) set.add("selfpromo")
        if (s.skipInteraction) set.add("interaction")
        return set
    }

    fun setDeArrowEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("dearrow_enabled", enabled).apply()
        update { copy(deArrowEnabled = enabled) }
    }

    fun setRydEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("ryd_enabled", enabled).apply()
        update { copy(returnYouTubeDislikeEnabled = enabled) }
    }

    fun setBackgroundPlayMode(mode: BackgroundPlayMode) {
        prefs.edit().putString("bg_mode", mode.name).apply()
        update { copy(backgroundPlayMode = mode) }
    }

    fun setSwipeGesturesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("swipe_gestures", enabled).apply()
        update { copy(swipeGesturesEnabled = enabled) }
    }

    fun setPreferredCodec(codec: PreferredCodec) {
        prefs.edit().putString("preferred_codec", codec.name).apply()
        update { copy(preferredCodec = codec) }
    }

    fun setMaxResolutionHeight(height: Int) {
        prefs.edit().putInt("max_res_height", height).apply()
        update { copy(maxResolutionHeight = height) }
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        prefs.edit().putFloat("default_speed", speed).apply()
        update { copy(defaultPlaybackSpeed = speed) }
    }

    fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val updated = listOf(trimmed) + _state.value.searchHistory.filterNot { it.equals(trimmed, ignoreCase = true) }
        val capped = updated.take(25)
        saveStringList("search_history", capped)
        update { copy(searchHistory = capped) }
    }

    fun removeSearchQuery(query: String) {
        val updated = _state.value.searchHistory.filterNot { it == query }
        saveStringList("search_history", updated)
        update { copy(searchHistory = updated) }
    }

    fun clearSearchHistory() {
        saveStringList("search_history", emptyList())
        update { copy(searchHistory = emptyList()) }
    }

    fun saveWatchProgress(videoId: String, positionMs: Long, durationMs: Long, persistToDisk: Boolean = true) {
        if (videoId.isBlank() || durationMs <= 15_000L || positionMs < 3_000L) return
        val clampedPos = if (positionMs >= durationMs - 8_000L) durationMs else positionMs
        val entry = WatchProgressEntry(clampedPos, durationMs, System.currentTimeMillis())
        val snapshot: Map<String, WatchProgressEntry> = synchronized(watchProgressMap) {
            watchProgressMap[videoId] = entry
            if (watchProgressMap.size > 250) {
                val oldestKey = watchProgressMap.entries.minByOrNull { it.value.updatedAtMs }?.key
                if (oldestKey != null) watchProgressMap.remove(oldestKey)
            }
            watchProgressMap.toMap()
        }
        _watchProgressFractions.value = snapshot.mapValues { (_, e) ->
            if (e.durationMs > 0L) (e.positionMs.toFloat() / e.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        }
        if (persistToDisk) {
            persistWatchProgress(snapshot)
        }
    }

    fun getResumePositionMs(videoId: String, knownDurationMs: Long = 0L, itemPercentWatched: Int = 0): Long {
        if (videoId.isBlank()) return 0L
        val local = synchronized(watchProgressMap) { watchProgressMap[videoId] }
        if (local != null) {
            val dur = if (knownDurationMs > 0L) knownDurationMs else local.durationMs
            val maxResume = (dur - 8_000L).coerceAtLeast(5_000L)
            if (local.positionMs in 5_000L..maxResume) {
                return local.positionMs
            }
            if (dur > 0L && local.positionMs >= dur - 8_000L) {
                return 0L
            }
        }
        if (itemPercentWatched in 2..95 && knownDurationMs > 15_000L) {
            return (knownDurationMs * itemPercentWatched) / 100L
        }
        return 0L
    }

    private fun loadWatchProgress(): Map<String, WatchProgressEntry> {
        val raw = prefs.getString("watch_progress_json", null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = mutableMapOf<String, WatchProgressEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val vid = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                val pos = o.optLong("p", 0L)
                val dur = o.optLong("d", 0L)
                val ts = o.optLong("t", 0L)
                if (dur > 0L && pos > 0L) {
                    map[vid] = WatchProgressEntry(pos, dur, ts)
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun persistWatchProgress(snapshot: Map<String, WatchProgressEntry>) {
        val arr = JSONArray()
        snapshot.entries
            .sortedByDescending { it.value.updatedAtMs }
            .take(250)
            .forEach { (vid, entry) ->
                arr.put(
                    JSONObject()
                        .put("id", vid)
                        .put("p", entry.positionMs)
                        .put("d", entry.durationMs)
                        .put("t", entry.updatedAtMs)
                )
            }
        prefs.edit().putString("watch_progress_json", arr.toString()).apply()
    }

    fun hideVideo(videoId: String) {
        if (videoId.isBlank()) return
        val next = (_state.value.hiddenVideoIds + videoId).toList().takeLast(300)
        saveStringList("hidden_video_ids", next)
        update { copy(hiddenVideoIds = next.toSet()) }
    }

    fun blockChannel(channelKey: String) {
        val norm = channelKey.trim().lowercase()
        if (norm.isBlank()) return
        val next = (_state.value.blockedChannelKeys + norm).toList().takeLast(200)
        saveStringList("blocked_channel_keys", next)
        update { copy(blockedChannelKeys = next.toSet()) }
    }

    fun toggleWatchLater(item: VideoCardItem): Boolean {
        val vid = item.videoId ?: return false
        val current = _state.value.watchLaterVideos
        val exists = current.any { it.videoId == vid }
        val next = if (exists) {
            current.filterNot { it.videoId == vid }
        } else {
            listOf(item) + current
        }
        saveVideoCardList("watch_later_json", next)
        update { copy(watchLaterVideos = next) }
        return !exists
    }

    fun addWatchLater(item: VideoCardItem) {
        val vid = item.videoId ?: return
        val current = _state.value.watchLaterVideos.filterNot { it.videoId == vid }
        val next = listOf(item) + current
        saveVideoCardList("watch_later_json", next)
        update { copy(watchLaterVideos = next) }
    }

    private val sessionWatchTimesMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun addWatchHistory(item: VideoCardItem) {
        val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return
        sessionWatchTimesMs[vid] = System.currentTimeMillis()
        val clean = item.withoutRaw()
        val current = _state.value.watchHistoryVideos.filterNot { it.videoId == vid }
        val next = (listOf(clean) + current).take(200)
        saveVideoCardList("watch_history_json", next)
        update { copy(watchHistoryVideos = next) }
    }

    fun isRecentlyWatchedLocally(videoId: String, windowMs: Long = 10 * 60_000L): Boolean {
        val ts = sessionWatchTimesMs[videoId] ?: return false
        return (System.currentTimeMillis() - ts) <= windowMs
    }

    fun clearLocalWatchHistory() {
        sessionWatchTimesMs.clear()
        prefs.edit().remove("watch_history_json").apply()
        update { copy(watchHistoryVideos = emptyList()) }
    }

    private fun loadVideoCardList(key: String, idPrefix: String): List<VideoCardItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val vid = obj.optString("videoId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                VideoCardItem(
                    id = "$idPrefix$vid",
                    videoId = vid,
                    title = obj.optString("title", "Video"),
                    subtitle = obj.optString("subtitle"),
                    author = obj.optString("author").takeIf { it.isNotBlank() },
                    channelId = obj.optString("channelId").takeIf { it.isNotBlank() },
                    channelUrl = null,
                    thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                    durationText = obj.optString("durationText").takeIf { it.isNotBlank() },
                    durationMs = obj.optLong("durationMs", 0L),
                    percentWatched = obj.optInt("percentWatched", 0),
                    isLive = obj.optBoolean("isLive", false),
                    isUpcoming = false,
                    isShorts = obj.optBoolean("isShorts", false),
                    isChannel = false,
                    isPlaylist = false,
                    playlistId = null,
                    playlistIndex = 0,
                    clickTrackingParams = null,
                    reloadPageKey = null,
                    params = null,
                    raw = null
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveVideoCardList(key: String, list: List<VideoCardItem>) {
        val arr = JSONArray()
        list.take(200).forEach { item ->
            val vid = item.videoId ?: return@forEach
            val obj = JSONObject()
                .put("videoId", vid)
                .put("title", item.title)
                .put("subtitle", item.subtitle)
                .put("author", item.author.orEmpty())
                .put("channelId", item.channelId.orEmpty())
                .put("thumbnailUrl", item.thumbnailUrl.orEmpty())
                .put("durationText", item.durationText.orEmpty())
                .put("durationMs", item.durationMs)
                .put("percentWatched", item.percentWatched)
                .put("isLive", item.isLive)
                .put("isShorts", item.isShorts)
            arr.put(obj)
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun loadStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
    }

    private fun saveStringList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
