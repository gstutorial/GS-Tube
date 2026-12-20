package com.gstube.tv.engine

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

enum class BackgroundPlayMode {
    ALWAYS, PIP, OFF
}

enum class PreferredCodec(val label: String) {
    AUTO("Auto (Hardware First)"),
    VP9("VP9 (4K/HDR)"),
    AVC("H.264 / AVC"),
    AV1("AV1")
}

data class WatchProgressEntry(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long
)

data class TvSettingsState(
    val sponsorBlockEnabled: Boolean = true,
    val skipSponsors: Boolean = true,
    val skipIntros: Boolean = true,
    val skipOutros: Boolean = true,
    val skipSelfPromo: Boolean = true,
    val skipInteraction: Boolean = false,
    val deArrowEnabled: Boolean = true,
    val returnYouTubeDislikeEnabled: Boolean = true,
    val backgroundPlayMode: BackgroundPlayMode = BackgroundPlayMode.PIP,
    val preferredCodec: PreferredCodec = PreferredCodec.AUTO,
    val maxResolutionHeight: Int = 0, // 0 = Auto (Highest 4K/1080p60)
    val defaultPlaybackSpeed: Float = 1.0f,
    val showProfilePickerOnStartup: Boolean = true,
    val autoplayEnabled: Boolean = true,
    val videoPreviewsEnabled: Boolean = true,
    val searchHistory: List<String> = emptyList(),
    val hiddenVideoIds: Set<String> = emptySet(),
    val blockedChannelKeys: Set<String> = emptySet(),
    val watchLaterVideos: List<VideoCardItem> = emptyList(),
    val watchHistoryVideos: List<VideoCardItem> = emptyList(),
    val kidsProfiles: List<KidsProfileUi> = emptyList(),
    val activeKidsProfileId: String? = null,
    val defaultKidsParentAccountId: Int? = null,
    val accountLandingSections: Map<Int, TvSidebarSection> = emptyMap(),
    val newsCountry: String = "",
    val newsState: String = "",
    val dialRemoteEnabled: Boolean = true,
    val categoryAutoResume: Map<HomeCategory, Boolean> = defaultCategoryAutoResume()
)

fun defaultCategoryAutoResume(): Map<HomeCategory, Boolean> = mapOf(
    HomeCategory.ALL to true,
    HomeCategory.MUSIC to false,
    HomeCategory.KIDS to false,
    HomeCategory.NEWS to true,
    HomeCategory.LIVE to true,
    HomeCategory.GAMING to true,
    HomeCategory.PODCASTS to true,
    HomeCategory.SPORTS to true
)

class TvPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("gstube_tv_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<TvSettingsState> = _state.asStateFlow()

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

    private fun load(): TvSettingsState {
        val bgMode = runCatching {
            BackgroundPlayMode.valueOf(prefs.getString("bg_mode", BackgroundPlayMode.PIP.name)!!)
        }.getOrDefault(BackgroundPlayMode.PIP)
        val codec = runCatching {
            PreferredCodec.valueOf(prefs.getString("preferred_codec", PreferredCodec.AUTO.name)!!)
        }.getOrDefault(PreferredCodec.AUTO)

        return TvSettingsState(
            sponsorBlockEnabled = prefs.getBoolean("sb_enabled", true),
            skipSponsors = prefs.getBoolean("sb_sponsor", true),
            skipIntros = prefs.getBoolean("sb_intro", true),
            skipOutros = prefs.getBoolean("sb_outro", true),
            skipSelfPromo = prefs.getBoolean("sb_selfpromo", true),
            skipInteraction = prefs.getBoolean("sb_interaction", false),
            deArrowEnabled = prefs.getBoolean("dearrow_enabled", true),
            returnYouTubeDislikeEnabled = prefs.getBoolean("ryd_enabled", true),
            backgroundPlayMode = bgMode,
            preferredCodec = codec,
            maxResolutionHeight = prefs.getInt("max_res_height", 0),
            defaultPlaybackSpeed = prefs.getFloat("default_speed", 1.0f),
            showProfilePickerOnStartup = prefs.getBoolean("profile_picker_startup", true),
            autoplayEnabled = prefs.getBoolean("autoplay_enabled", true),
            videoPreviewsEnabled = prefs.getBoolean("previews_enabled", true),
            searchHistory = loadStringList("search_history"),
            hiddenVideoIds = loadStringList("hidden_video_ids").toSet(),
            blockedChannelKeys = loadStringList("blocked_channel_keys").toSet(),
            watchLaterVideos = loadVideoCardList("watch_later_json", "wl_"),
            watchHistoryVideos = loadVideoCardList("watch_history_json", "wh_"),
            kidsProfiles = loadKidsProfiles(),
            activeKidsProfileId = prefs.getString("active_kids_profile_id", null),
            defaultKidsParentAccountId = if (prefs.contains("default_kids_parent_id")) prefs.getInt("default_kids_parent_id", 0) else null,
            accountLandingSections = loadAccountLandingSections(),
            newsCountry = prefs.getString("news_country", "") ?: "",
            newsState = prefs.getString("news_state", "") ?: "",
            dialRemoteEnabled = prefs.getBoolean("dial_remote_enabled", true),
            categoryAutoResume = loadCategoryAutoResume()
        )
    }

    private fun update(block: TvSettingsState.() -> TvSettingsState) {
        _state.value = _state.value.block()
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

    fun setShowProfilePickerOnStartup(enabled: Boolean) {
        prefs.edit().putBoolean("profile_picker_startup", enabled).apply()
        update { copy(showProfilePickerOnStartup = enabled) }
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("autoplay_enabled", enabled).apply()
        update { copy(autoplayEnabled = enabled) }
    }

    fun setNewsLocation(country: String, state: String) {
        val cleanC = country.trim()
        val cleanS = state.trim()
        prefs.edit()
            .putString("news_country", cleanC)
            .putString("news_state", cleanS)
            .apply()
        update { copy(newsCountry = cleanC, newsState = cleanS) }
    }

    fun setDialRemoteEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("dial_remote_enabled", enabled).apply()
        update { copy(dialRemoteEnabled = enabled) }
    }

    fun getOrCreateDialUdn(): String {
        val existing = prefs.getString("dial_udn", null)
        if (!existing.isNullOrBlank()) return existing
        val created = java.util.UUID.randomUUID().toString()
        prefs.edit().putString("dial_udn", created).apply()
        return created
    }

    fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val updated = listOf(trimmed) + _state.value.searchHistory.filterNot { it.equals(trimmed, ignoreCase = true) }
        val capped = updated.take(25)
        saveStringList("search_history", capped)
        update { copy(searchHistory = capped) }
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
            if (local.positionMs in 5_000L..maxResume) return local.positionMs
            if (dur > 0L && local.positionMs >= dur - 8_000L) return 0L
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
                if (dur > 0L && pos > 0L) map[vid] = WatchProgressEntry(pos, dur, ts)
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun persistWatchProgress(snapshot: Map<String, WatchProgressEntry>) {
        val arr = JSONArray()
        snapshot.entries.sortedByDescending { it.value.updatedAtMs }.take(250).forEach { (vid, entry) ->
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

    fun toggleWatchLater(item: VideoCardItem): Boolean {
        val vid = item.videoId ?: return false
        val current = _state.value.watchLaterVideos
        val exists = current.any { it.videoId == vid }
        val next = if (exists) current.filterNot { it.videoId == vid } else listOf(item) + current
        saveVideoCardList("watch_later_json", next)
        update { copy(watchLaterVideos = next) }
        return !exists
    }

    private val sessionWatchTimesMs = ConcurrentHashMap<String, Long>()

    fun addWatchHistory(item: VideoCardItem) {
        val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return
        sessionWatchTimesMs[vid] = System.currentTimeMillis()
        val clean = item.withoutRaw()
        val current = _state.value.watchHistoryVideos.filterNot { it.videoId == vid }
        val next = (listOf(clean) + current).take(200)
        saveVideoCardList("watch_history_json", next)
        update { copy(watchHistoryVideos = next) }
    }

    fun clearLocalWatchHistory() {
        sessionWatchTimesMs.clear()
        prefs.edit()
            .remove("watch_history_json")
            .remove("music_frequent_json")
            .apply()
        update { copy(watchHistoryVideos = emptyList()) }
    }

    fun recordMusicPlay(item: VideoCardItem) {
        val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return
        if (item.isShorts || item.isPlaylist || item.isChannel) return
        val clean = item.withoutRaw()
        val now = System.currentTimeMillis()
        val list = loadFrequentMusicEntries().toMutableList()
        val existingIdx = list.indexOfFirst { it.first.videoId == vid }
        if (existingIdx >= 0) {
            val prevCount = list[existingIdx].second
            list[existingIdx] = Triple(clean, prevCount + 1, now)
        } else {
            list.add(Triple(clean, 1, now))
        }
        val trimmed = list.sortedWith(compareByDescending<Triple<VideoCardItem, Int, Long>> { it.second }.thenByDescending { it.third }).take(60)
        val arr = JSONArray()
        trimmed.forEach { (card, cnt, ts) ->
            arr.put(
                JSONObject()
                    .put("cnt", cnt)
                    .put("ts", ts)
                    .put("id", card.id)
                    .put("videoId", card.videoId.orEmpty())
                    .put("title", card.title)
                    .put("subtitle", card.subtitle)
                    .put("author", card.author.orEmpty())
                    .put("channelId", card.channelId.orEmpty())
                    .put("thumbnailUrl", card.thumbnailUrl.orEmpty())
                    .put("durationText", card.durationText.orEmpty())
                    .put("durationMs", card.durationMs)
            )
        }
        prefs.edit().putString("music_frequent_json", arr.toString()).apply()
    }

    fun getFrequentMusicSongs(limit: Int = 25): List<VideoCardItem> =
        loadFrequentMusicEntries()
            .sortedWith(compareByDescending<Triple<VideoCardItem, Int, Long>> { it.second }.thenByDescending { it.third })
            .take(limit)
            .map { it.first }

    private fun loadFrequentMusicEntries(): List<Triple<VideoCardItem, Int, Long>> {
        val raw = prefs.getString("music_frequent_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val vid = o.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                    val card = VideoCardItem(
                        id = o.optString("id").ifBlank { vid },
                        videoId = vid,
                        title = o.optString("title"),
                        subtitle = o.optString("subtitle"),
                        author = o.optString("author").takeIf { it.isNotBlank() },
                        channelId = o.optString("channelId").takeIf { it.isNotBlank() },
                        channelUrl = null,
                        thumbnailUrl = o.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                        durationText = o.optString("durationText").takeIf { it.isNotBlank() },
                        durationMs = o.optLong("durationMs", 0L),
                        percentWatched = 0,
                        isLive = false,
                        isUpcoming = false,
                        isShorts = false,
                        isChannel = false,
                        isPlaylist = false,
                        playlistId = null,
                        playlistIndex = 0,
                        clickTrackingParams = null,
                        reloadPageKey = null,
                        params = null
                    )
                    add(Triple(card, o.optInt("cnt", 1), o.optLong("ts", 0L)))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addKidsProfile(
        parentAccountId: Int,
        name: String,
        avatarIndex: Int,
        ageTier: String
    ): KidsProfileUi {
        val cleanName = name.trim().ifBlank { "Kids" }
        val existing = _state.value.kidsProfiles.firstOrNull()
        val effectiveParent = _state.value.defaultKidsParentAccountId ?: parentAccountId
        val item = if (existing != null) {
            existing.copy(
                parentAccountId = effectiveParent,
                name = cleanName,
                avatarIndex = avatarIndex.coerceIn(0, 4),
                ageTier = ageTier
            )
        } else {
            KidsProfileUi(
                id = "kid_${effectiveParent}_${System.currentTimeMillis()}",
                parentAccountId = effectiveParent,
                name = cleanName,
                avatarIndex = avatarIndex.coerceIn(0, 4),
                ageTier = ageTier
            )
        }
        val next = listOf(item)
        saveKidsProfiles(next)
        prefs.edit().putInt("default_kids_parent_id", effectiveParent).apply()
        update { copy(kidsProfiles = next, defaultKidsParentAccountId = effectiveParent) }
        return item
    }

    fun updateKidsProfile(
        profileId: String,
        name: String,
        avatarIndex: Int,
        ageTier: String,
        parentAccountId: Int? = null
    ): KidsProfileUi? {
        val cleanName = name.trim().ifBlank { "Kids" }
        val current = _state.value.kidsProfiles
        val target = current.firstOrNull { it.id == profileId } ?: return null
        val newParent = parentAccountId ?: _state.value.defaultKidsParentAccountId ?: target.parentAccountId
        val updatedItem = target.copy(
            parentAccountId = newParent,
            name = cleanName,
            avatarIndex = avatarIndex.coerceIn(0, 4),
            ageTier = ageTier
        )
        val next = listOf(updatedItem)
        saveKidsProfiles(next)
        prefs.edit().putInt("default_kids_parent_id", newParent).apply()
        update { copy(kidsProfiles = next, defaultKidsParentAccountId = newParent) }
        return updatedItem
    }

    fun setDefaultKidsParentAccountId(accountId: Int?) {
        if (accountId == null) {
            prefs.edit().remove("default_kids_parent_id").apply()
            update { copy(defaultKidsParentAccountId = null) }
            return
        }
        prefs.edit().putInt("default_kids_parent_id", accountId).apply()
        val updatedKids = _state.value.kidsProfiles.map { it.copy(parentAccountId = accountId) }
        if (updatedKids.isNotEmpty()) saveKidsProfiles(updatedKids)
        update { copy(defaultKidsParentAccountId = accountId, kidsProfiles = updatedKids) }
    }

    fun getEffectiveKidsParentId(kid: KidsProfileUi, accounts: List<AccountUi>): Int {
        val defId = _state.value.defaultKidsParentAccountId
        if (defId != null && accounts.any { it.id == defId }) return defId
        if (accounts.any { it.id == kid.parentAccountId }) return kid.parentAccountId
        return accounts.firstOrNull()?.id ?: kid.parentAccountId
    }

    fun isAutoResumeEnabled(category: HomeCategory): Boolean =
        _state.value.categoryAutoResume[category] ?: (category != HomeCategory.MUSIC && category != HomeCategory.KIDS)

    fun setAutoResumeEnabled(category: HomeCategory, enabled: Boolean) {
        val next = _state.value.categoryAutoResume.toMutableMap().apply {
            put(category, enabled)
        }.toMap()
        saveCategoryAutoResume(next)
        update { copy(categoryAutoResume = next) }
    }

    private fun loadCategoryAutoResume(): Map<HomeCategory, Boolean> {
        val defaults = defaultCategoryAutoResume().toMutableMap()
        val raw = prefs.getString("category_auto_resume_json", null) ?: return defaults
        return runCatching {
            val obj = JSONObject(raw)
            HomeCategory.values().forEach { cat ->
                if (obj.has(cat.name)) defaults[cat] = obj.optBoolean(cat.name, defaults[cat] ?: true)
            }
            defaults.toMap()
        }.getOrDefault(defaults)
    }

    private fun saveCategoryAutoResume(map: Map<HomeCategory, Boolean>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k.name, v) }
        prefs.edit().putString("category_auto_resume_json", obj.toString()).apply()
    }

    fun getLandingSectionForAccount(accountId: Int?): TvSidebarSection {
        val key = accountId ?: -9999
        return _state.value.accountLandingSections[key] ?: TvSidebarSection.HOME
    }

    fun setLandingSectionForAccount(accountId: Int?, section: TvSidebarSection) {
        val key = accountId ?: -9999
        val next = _state.value.accountLandingSections.toMutableMap().apply {
            put(key, section)
        }.toMap()
        saveAccountLandingSections(next)
        update { copy(accountLandingSections = next) }
    }

    private fun loadAccountLandingSections(): Map<Int, TvSidebarSection> {
        val raw = prefs.getString("account_landing_sections_json", null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { k ->
                    val accId = k.toIntOrNull() ?: return@forEach
                    val sec = runCatching { TvSidebarSection.valueOf(obj.optString(k)) }.getOrNull() ?: return@forEach
                    put(accId, sec)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveAccountLandingSections(map: Map<Int, TvSidebarSection>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k.toString(), v.name) }
        prefs.edit().putString("account_landing_sections_json", obj.toString()).apply()
    }

    fun removeKidsProfile(profileId: String) {
        val next = _state.value.kidsProfiles.filterNot { it.id == profileId }
        saveKidsProfiles(next)
        val clearActive = _state.value.activeKidsProfileId == profileId
        if (clearActive) {
            prefs.edit().remove("active_kids_profile_id").apply()
        }
        update {
            copy(
                kidsProfiles = next,
                activeKidsProfileId = if (clearActive) null else activeKidsProfileId
            )
        }
    }

    fun removeKidsProfilesForParent(parentAccountId: Int) {
        val next = _state.value.kidsProfiles.filterNot { it.parentAccountId == parentAccountId }
        saveKidsProfiles(next)
        val curActive = _state.value.kidsProfiles.firstOrNull { it.id == _state.value.activeKidsProfileId }
        val clearActive = curActive?.parentAccountId == parentAccountId
        if (clearActive) prefs.edit().remove("active_kids_profile_id").apply()
        update {
            copy(
                kidsProfiles = next,
                activeKidsProfileId = if (clearActive) null else activeKidsProfileId
            )
        }
    }

    fun setActiveKidsProfileId(profileId: String?) {
        if (profileId.isNullOrBlank()) {
            prefs.edit().remove("active_kids_profile_id").apply()
            update { copy(activeKidsProfileId = null) }
        } else {
            prefs.edit().putString("active_kids_profile_id", profileId).apply()
            update { copy(activeKidsProfileId = profileId) }
        }
    }

    private fun loadKidsProfiles(): List<KidsProfileUi> {
        val raw = prefs.getString("kids_profiles_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                KidsProfileUi(
                    id = id,
                    parentAccountId = obj.optInt("parentAccountId", 0),
                    name = obj.optString("name", "Kids"),
                    avatarIndex = obj.optInt("avatarIndex", 0),
                    ageTier = obj.optString("ageTier", "Younger (5-8)")
                )
            }.take(1)
        }.getOrDefault(emptyList())
    }

    private fun saveKidsProfiles(list: List<KidsProfileUi>) {
        val arr = JSONArray()
        list.forEach { k ->
            arr.put(
                JSONObject()
                    .put("id", k.id)
                    .put("parentAccountId", k.parentAccountId)
                    .put("name", k.name)
                    .put("avatarIndex", k.avatarIndex)
                    .put("ageTier", k.ageTier)
            )
        }
        prefs.edit().putString("kids_profiles_json", arr.toString()).apply()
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
