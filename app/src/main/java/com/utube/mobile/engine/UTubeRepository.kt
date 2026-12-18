package com.utube.mobile.engine

import android.util.Log
import android.util.LruCache
import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import com.liskovsoft.mediaserviceinterfaces.data.ChapterItem
import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup
import com.liskovsoft.mediaserviceinterfaces.data.DeArrowData
import com.liskovsoft.mediaserviceinterfaces.data.DislikeData
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard
import com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment
import com.liskovsoft.sharedutils.okhttp.OkHttpManager
import com.liskovsoft.youtubeapi.auth.V2.AuthService
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import io.reactivex.Observable
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class UTubeRepository(private val prefs: UTubePreferences) {

    private val service get() = YouTubeServiceManager.instance()
    private val content get() = service.contentService
    private val mediaItem get() = service.mediaItemService
    private val comments get() = service.commentsService
    private val signIn get() = service.signInService
    private val formatCache = LruCache<String, MediaItemFormatInfo>(4)
    private val prefetchInFlight = Collections.synchronizedSet(mutableSetOf<String>())
    private var cachedAccessTokenHeader: String? = null
    private var cachedAccessTokenExpiryMs: Long = 0L
    private var cachedOwnChannelId: String? = null
    private var cachedOwnHandle: String? = null

    private suspend fun <T : Any> Observable<T>.awaitSingleOrNull(): T? =
        suspendCancellableCoroutine { cont ->
            val d = this.subscribeOn(Schedulers.io())
                .subscribe(
                    { value -> if (cont.isActive) cont.resume(value) },
                    { err -> if (cont.isActive) cont.resumeWithException(err) },
                    { if (cont.isActive) cont.resume(null) }
                )
            cont.invokeOnCancellation { d.dispose() }
        }

    private suspend fun <T : Any> Observable<T>.awaitAllEmissions(): List<T> =
        suspendCancellableCoroutine { cont ->
            val collected = mutableListOf<T>()
            val d = this.subscribeOn(Schedulers.io())
                .subscribe(
                    { value -> collected.add(value) },
                    { err ->
                        if (cont.isActive) {
                            if (collected.isNotEmpty()) cont.resume(collected)
                            else cont.resumeWithException(err)
                        }
                    },
                    { if (cont.isActive) cont.resume(collected) }
                )
            cont.invokeOnCancellation { d.dispose() }
        }

    private suspend fun Observable<Void>.awaitComplete() {
        suspendCancellableCoroutine<Unit> { cont ->
            val d = this.subscribeOn(Schedulers.io())
                .subscribe(
                    {},
                    { err -> if (cont.isActive) cont.resumeWithException(err) },
                    { if (cont.isActive) cont.resume(Unit) }
                )
            cont.invokeOnCancellation { d.dispose() }
        }
    }

    suspend fun ensureAuthReady(timeoutMs: Long = 2_500L): Boolean {
        val hasStored = runCatching { !GlobalPreferences.sInstance?.mediaServiceAccountData.isNullOrBlank() }
            .getOrDefault(false)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (hasStored && !signIn.isSigned && System.currentTimeMillis() < deadline) {
            delay(25L)
        }
        val signInImpl = signIn as? YouTubeSignInService
        if (signIn.isSigned) {
            withContext(Dispatchers.IO) {
                runCatching { signInImpl?.checkAuth() }
            }
        }
        val debugInfo = runCatching { signIn.printDebugInfo() }.getOrDefault("unknown")
        Log.d(
            "UTubeAuth",
            "ensureAuthReady signed=${signIn.isSigned} hasStored=$hasStored accounts=${signIn.accounts?.size ?: 0} signInDebug=[$debugInfo]"
        )
        return signIn.isSigned
    }

    fun addOnAccountChangeListener(listener: () -> Unit) {
        signIn.addOnAccountChange { listener() }
    }

    private fun postInnertubeRaw(
        url: String,
        clientName: String,
        clientVer: String,
        referer: String,
        extraJson: String,
        useAuthIfSigned: Boolean
    ): Pair<Int, JSONObject?> {
        val auth = if (useAuthIfSigned) getAuthHeaderAndPageId() else null
        val cfg = RemoteConfigManager.current
        val effectiveVer = when (clientName) {
            "TVHTML5" -> cfg.tvClientVersion
            "WEB" -> cfg.webClientVersion
            "WEB_REMIX" -> cfg.ytMusicClientVersion
            else -> clientVer
        }
        val gp = GlobalPreferences.sInstance
        val hl = gp?.preferredLanguage?.takeIf { it.isNotBlank() } ?: "en"
        val gl = gp?.preferredCountry?.takeIf { it.isNotBlank() } ?: "IN"
        val bodyJson =
            """{"context":{"client":{"clientName":"$clientName","clientVersion":"$effectiveVer","hl":${JSONObject.quote(hl)},"gl":${JSONObject.quote(gl)}}},$extraJson}"""
                .replace(",}", "}")
        val mediaType = MediaType.parse("application/json; charset=utf-8")
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("Referer", referer)
            .header("Origin", "https://www.youtube.com")
            .post(RequestBody.create(mediaType, bodyJson))
        if (auth != null) {
            reqBuilder.header("Authorization", auth.first)
            auth.second?.let { pageId -> reqBuilder.header("X-Goog-PageId", pageId) }
        }
        return runCatching {
            OkHttpManager.instance().client.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code()
                if (!resp.isSuccessful) {
                    return@use code to null
                }
                val str = resp.body()?.string()
                val obj = if (!str.isNullOrBlank()) runCatching { JSONObject(str) }.getOrNull() else null
                code to obj
            }
        }.getOrElse { 0 to null }
    }

    private fun extractText(node: Any?): String? {
        return when (node) {
            is String -> node.takeIf { it.isNotBlank() }
            is JSONObject -> {
                node.optString("simpleText").takeIf { it.isNotBlank() }
                    ?: node.optJSONArray("runs")?.let { runs ->
                        buildString {
                            for (i in 0 until runs.length()) {
                                val t = runs.optJSONObject(i)?.optString("text")
                                if (!t.isNullOrEmpty()) append(t)
                            }
                        }.takeIf { it.isNotBlank() }
                    }
                    ?: node.optString("content").takeIf { it.isNotBlank() }
            }
            else -> null
        }
    }

    private fun parseDurationMs(badge: String?): Long {
        if (badge.isNullOrBlank()) return 0L
        val parts = badge.trim().split(':').mapNotNull { it.toLongOrNull() }
        val secs = when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0L
        }
        return secs * 1000L
    }

    private fun parseRendererVideo(obj: JSONObject): VideoCardItem? {
        val videoId = obj.optString("videoId").takeIf { it.isNotBlank() }
            ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: obj.optJSONObject("onSelectCommand")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null
        val title = extractText(obj.opt("title"))
            ?: obj.optJSONObject("header")?.let { extractText(it.opt("primaryText")) }
            ?: return null
        val subtitle = listOfNotNull(
            extractText(obj.opt("shortViewCountText")) ?: extractText(obj.opt("viewCountText")),
            extractText(obj.opt("publishedTimeText"))
        ).joinToString(" • ").ifBlank {
            extractText(obj.opt("longBylineText")) ?: extractText(obj.opt("shortBylineText")).orEmpty()
        }
        val author = extractText(obj.opt("longBylineText"))
            ?: extractText(obj.opt("shortBylineText"))
            ?: extractText(obj.opt("ownerText"))
        val channelId = obj.optJSONObject("longBylineText")?.optJSONArray("runs")?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
            ?.takeIf { it.startsWith("UC") }
            ?: obj.optJSONObject("shortBylineText")?.optJSONArray("runs")?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                ?.takeIf { it.startsWith("UC") }
        val thumbs = obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: obj.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
                ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val rawThumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val lengthText = extractText(obj.opt("lengthText"))
            ?: obj.optJSONArray("thumbnailOverlays")?.let { overlays ->
                var found: String? = null
                for (i in 0 until overlays.length()) {
                    val t = extractText(overlays.optJSONObject(i)?.optJSONObject("thumbnailOverlayTimeStatusRenderer")?.opt("text"))
                    if (!t.isNullOrBlank()) {
                        found = t
                        break
                    }
                }
                found
            }
        val isShorts = obj.optJSONObject("navigationEndpoint")?.has("reelWatchEndpoint") == true ||
            lengthText?.equals("SHORTS", ignoreCase = true) == true
        return VideoCardItem(
            id = "$videoId|||$title",
            videoId = videoId,
            title = title,
            subtitle = subtitle,
            author = author,
            channelId = channelId,
            channelUrl = null,
            thumbnailUrl = rawThumb,
            durationText = lengthText,
            durationMs = parseDurationMs(lengthText),
            percentWatched = 0,
            isLive = lengthText?.equals("LIVE", ignoreCase = true) == true,
            isUpcoming = false,
            isShorts = isShorts,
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

    private fun parseShortsLockupOrReel(obj: JSONObject, isLockup: Boolean): VideoCardItem? {
        val vid = if (isLockup) {
            obj.optJSONObject("onTap")?.optJSONObject("innertubeCommand")
                ?.optJSONObject("reelWatchEndpoint")?.optString("videoId")
                ?: obj.optString("entityId").removePrefix("shorts-shelf-item-").takeIf { it.length == 11 }
        } else {
            obj.optString("videoId").takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("reelWatchEndpoint")?.optString("videoId")
        } ?: return null
        val meta = obj.optJSONObject("overlayMetadata")
        val title = if (isLockup) {
            extractText(meta?.opt("primaryText")) ?: obj.optString("accessibilityText").substringBefore(",").takeIf { it.isNotBlank() }
        } else {
            extractText(obj.opt("headline")) ?: extractText(obj.opt("title"))
        } ?: "Short"
        val sub = if (isLockup) {
            extractText(meta?.opt("secondaryText")).orEmpty()
        } else {
            extractText(obj.opt("viewCountText")).orEmpty()
        }
        val sources = obj.optJSONObject("thumbnail")?.optJSONArray("sources")
            ?: obj.optJSONObject("thumbnailViewModel")?.optJSONObject("thumbnailViewModel")
                ?.optJSONObject("image")?.optJSONArray("sources")
            ?: obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = sources?.optJSONObject((sources.length() - 1).coerceAtLeast(0))?.optString("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }
            ?: "https://i.ytimg.com/vi/$vid/oardefault.jpg"
        return VideoCardItem(
            id = "ch_short_$vid",
            videoId = vid,
            title = title,
            subtitle = sub,
            author = null,
            channelId = null,
            channelUrl = null,
            thumbnailUrl = thumb,
            durationText = "SHORTS",
            durationMs = 0L,
            percentWatched = 0,
            isLive = false,
            isUpcoming = false,
            isShorts = true,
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

    private fun parsePlaylistRendererCard(obj: JSONObject): VideoCardItem? {
        val pid = obj.optString("playlistId").takeIf { it.isNotBlank() }
            ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.removePrefix("VL")
            ?: return null
        val title = extractText(obj.opt("title")) ?: return null
        val countText = extractText(obj.opt("videoCountShortText")) ?: extractText(obj.opt("videoCountText"))
        val thumbs = obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: obj.optJSONArray("thumbnails")?.optJSONObject(0)?.optJSONArray("thumbnails")
        val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }
        return VideoCardItem(
            id = "pl_$pid",
            videoId = null,
            title = title,
            subtitle = listOfNotNull(countText?.let { "$it videos" }, "Playlist").joinToString(" • "),
            author = null,
            channelId = null,
            channelUrl = null,
            thumbnailUrl = thumb,
            durationText = countText,
            durationMs = 0L,
            percentWatched = 0,
            isLive = false,
            isUpcoming = false,
            isShorts = false,
            isChannel = false,
            isPlaylist = true,
            playlistId = pid,
            playlistIndex = 0,
            clickTrackingParams = null,
            reloadPageKey = null,
            params = null,
            raw = null
        )
    }

    private fun walkBrowseVideosInOrder(node: Any?, out: MutableList<VideoCardItem>, seenIds: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                for (key in listOf("videoRenderer", "tileRenderer", "compactVideoRenderer", "gridVideoRenderer", "playlistVideoRenderer", "playlistPanelVideoRenderer", "tvMusicVideoRenderer")) {
                    val itemObj = node.optJSONObject(key)
                    if (itemObj != null) {
                        val mapped = if (key == "tileRenderer") parseTileRenderer(itemObj) else parseRendererVideo(itemObj)
                        if (mapped?.videoId != null && !isBlockedAdOrSponsored(mapped.author, mapped.title, null, mapped.channelId) && seenIds.add(mapped.videoId)) {
                            out.add(mapped)
                        }
                    }
                }
                node.optJSONObject("reelItemRenderer")?.let { rObj ->
                    val mapped = parseShortsLockupOrReel(rObj, isLockup = false)
                    if (mapped?.videoId != null && seenIds.add(mapped.videoId)) {
                        out.add(mapped)
                    }
                }
                node.optJSONObject("shortsLockupViewModel")?.let { sObj ->
                    val mapped = parseShortsLockupOrReel(sObj, isLockup = true)
                    if (mapped?.videoId != null && seenIds.add(mapped.videoId)) {
                        out.add(mapped)
                    }
                }
                node.optJSONObject("lockupViewModel")?.let { lObj ->
                    val mapped = parseLockupViewModel(lObj)
                    val dedupeKey = mapped?.playlistId?.let { "pl_$it" } ?: mapped?.videoId
                    if (mapped != null && dedupeKey != null && seenIds.add(dedupeKey)) {
                        out.add(mapped)
                    }
                }
                for (pKey in listOf("playlistRenderer", "gridPlaylistRenderer")) {
                    node.optJSONObject(pKey)?.let { pObj ->
                        val mapped = parsePlaylistRendererCard(pObj)
                        val pid = mapped?.playlistId
                        if (mapped != null && pid != null && seenIds.add("pl_$pid")) {
                            out.add(mapped)
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    walkBrowseVideosInOrder(node.opt(keys.next()), out, seenIds)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walkBrowseVideosInOrder(node.opt(i), out, seenIds)
                }
            }
        }
    }

    private fun parseTileRenderer(tile: JSONObject): VideoCardItem? {
        val onSel = tile.optJSONObject("onSelectCommand")
        val watchEp = onSel?.optJSONObject("watchEndpoint")
        val browseEp = onSel?.optJSONObject("browseEndpoint")
        val rawBrowseId = browseEp?.optString("browseId")?.takeIf { it.isNotBlank() }
        val watchPlaylistId = watchEp?.optString("playlistId")?.takeIf { it.isNotBlank() }
        val browsePlaylistId = rawBrowseId?.let { bid ->
            when {
                bid.startsWith("VL") -> bid.removePrefix("VL")
                bid.startsWith("PL") || bid.startsWith("RD") || bid.startsWith("OLAK") || bid.startsWith("MPRE") -> bid
                else -> null
            }
        }
        val playlistId = watchPlaylistId ?: browsePlaylistId
        val videoId = watchEp?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: tile.optString("contentId").takeIf { it.isNotBlank() && it.length == 11 }
        if (videoId == null && playlistId == null) return null
        val meta = tile.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
        val title = extractText(meta?.opt("title")) ?: return null
        val lines = meta?.optJSONArray("lines")
        val lineTexts = mutableListOf<String>()
        if (lines != null) {
            for (i in 0 until lines.length()) {
                val items = lines.optJSONObject(i)?.optJSONObject("lineRenderer")?.optJSONArray("items") ?: continue
                val lineText = buildString {
                    for (j in 0 until items.length()) {
                        val t = extractText(items.optJSONObject(j)?.optJSONObject("lineItemRenderer")?.opt("text"))
                        if (!t.isNullOrBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(t)
                        }
                    }
                }
                if (lineText.isNotBlank()) lineTexts.add(lineText)
            }
        }
        val rawLine0 = lineTexts.firstOrNull()
        val looksLikeStats = rawLine0 != null && (
            rawLine0.contains("view", ignoreCase = true) ||
                rawLine0.contains("ago", ignoreCase = true) ||
                rawLine0.contains("lakh", ignoreCase = true) ||
                rawLine0.contains("crore", ignoreCase = true) ||
                rawLine0.contains("watching", ignoreCase = true)
            )
        val author = if (looksLikeStats) null else rawLine0
        val subtitle = if (looksLikeStats) {
            lineTexts.joinToString(" • ")
        } else {
            lineTexts.drop(1).joinToString(" • ").ifBlank { author.orEmpty() }
        }
        val channelId = findFirstChannelBrowseId(tile.optJSONObject("menu"))
            ?: findFirstChannelBrowseId(meta)
        val thumbs = tile.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
            ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val rawThumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val badges = tile.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")?.optJSONArray("thumbnailOverlays")
        var duration: String? = null
        var isLive = false
        var isShorts = false
        if (badges != null) {
            for (i in 0 until badges.length()) {
                val ts = badges.optJSONObject(i)?.optJSONObject("thumbnailOverlayTimeStatusRenderer")
                val style = ts?.optString("style").orEmpty()
                val text = extractText(ts?.opt("text"))
                if (style.contains("LIVE", ignoreCase = true) || text.equals("LIVE", ignoreCase = true)) isLive = true
                if (style.contains("SHORTS", ignoreCase = true)) isShorts = true
                if (!text.isNullOrBlank() && duration == null) duration = text
            }
        }
        if (tile.optString("style").contains("SHORTS", ignoreCase = true)) isShorts = true
        val targetId = playlistId?.let { "pl_${it}_${videoId.orEmpty()}" } ?: "$videoId|||$title"
        val isMixOrPlaylist = playlistId != null && (
            videoId == null ||
                title.startsWith("Mix ", ignoreCase = true) ||
                title.startsWith("Mix–", ignoreCase = true) ||
                title.startsWith("Mix-", ignoreCase = true) ||
                playlistId.startsWith("PL") ||
                playlistId.startsWith("OLAK") ||
                playlistId.startsWith("MPRE") ||
                browsePlaylistId != null
            )
        return VideoCardItem(
            id = targetId,
            videoId = videoId,
            title = title,
            subtitle = subtitle,
            author = author,
            channelId = channelId,
            channelUrl = null,
            thumbnailUrl = rawThumb,
            durationText = duration,
            durationMs = parseDurationMs(duration),
            percentWatched = 0,
            isLive = isLive,
            isUpcoming = false,
            isShorts = isShorts,
            isChannel = false,
            isPlaylist = isMixOrPlaylist,
            playlistId = playlistId,
            playlistIndex = 0,
            clickTrackingParams = null,
            reloadPageKey = null,
            params = null,
            raw = null
        )
    }

    private fun fetchTvBrowseShelves(
        browseId: String = "FEtopics_music",
        logTag: String = "UTubeMusic"
    ): Pair<List<FeedShelf>, String?> {
        val signed = signIn.isSigned
        val (httpCode, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = """"browseId":"$browseId"""",
            useAuthIfSigned = true
        )
        if (json == null) return emptyList<FeedShelf>() to null

        val extractedShelves = mutableListOf<FeedShelf>()
        val seenKeys = mutableSetOf<String>()

        fun extractShelfNodes(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val shelfObj = node.optJSONObject("shelfRenderer")
                    if (shelfObj != null) {
                        val sTitle = extractText(shelfObj.opt("title")).orEmpty()
                        val sItems = mutableListOf<VideoCardItem>()
                        walkBrowseVideosInOrder(shelfObj, sItems, mutableSetOf())
                        val filtered = sItems.filterNot {
                            it.isShorts ||
                                isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                                isKidsCartoonNoise(it.title, it.author)
                        }
                        if (filtered.isNotEmpty()) {
                            filtered.forEach { v ->
                                (v.playlistId?.let { "pl_$it" } ?: v.videoId ?: v.id).let { seenKeys.add(it) }
                            }
                            extractedShelves.add(FeedShelf(sTitle.ifBlank { "Recommended Music" }, filtered, null))
                        }
                        return
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) extractShelfNodes(node.opt(keys.next()))
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) extractShelfNodes(node.opt(i))
                }
            }
        }
        extractShelfNodes(json)

        val fallbackFlat = mutableListOf<VideoCardItem>()
        walkBrowseVideosInOrder(json, fallbackFlat, mutableSetOf())
        val leftover = fallbackFlat.filterNot {
            val k = it.playlistId?.let { p -> "pl_$p" } ?: it.videoId ?: it.id
            seenKeys.contains(k) ||
                it.isShorts ||
                isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                isKidsCartoonNoise(it.title, it.author)
        }
        if (leftover.isNotEmpty()) {
            extractedShelves.add(FeedShelf(if (extractedShelves.isEmpty()) "Recommended Music" else "More Music", leftover, null))
        }
        val nextToken = findNextContinuationToken(json)
        Log.d(logTag, "fetchTvBrowseShelves browse=$browseId signed=$signed http=$httpCode shelves=${extractedShelves.size} hasNext=${!nextToken.isNullOrBlank()}")
        return extractedShelves to nextToken
    }

    private fun fetchTvBrowsePage(
        browseId: String = "default",
        continuationToken: String? = null,
        logTag: String = "UTubeHome"
    ): Pair<List<VideoCardItem>, String?> {
        val extra = if (!continuationToken.isNullOrBlank()) {
            """"continuation":"$continuationToken""""
        } else {
            """"browseId":"$browseId""""
        }
        val signed = signIn.isSigned
        val (httpCode, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = extra,
            useAuthIfSigned = true
        )
        if (json == null) {
            Log.d(logTag, "fetchTvBrowse cont=${continuationToken != null} browse=$browseId signed=$signed -> http=$httpCode null")
            return emptyList<VideoCardItem>() to null
        }
        val videos = mutableListOf<VideoCardItem>()
        walkBrowseVideosInOrder(json, videos, mutableSetOf())
        val nextToken = findNextContinuationToken(json)
        Log.d(
            logTag,
            "client=TVHTML5 endpoint=browse/${if (continuationToken == null) browseId else "continuation"} signedIn=$signed http=$httpCode videos=${videos.size} hasNext=${!nextToken.isNullOrBlank()}"
        )
        return videos to nextToken
    }

    suspend fun loadCategoryFeed(category: HomeCategory): HomeFeedPage {
        ensureAuthReady()
        val signed = signIn.isSigned

        if (category == HomeCategory.ALL) {
            // Collect ALL batches emitted by YouTubeContentService.getHomeObserve() (do not truncate after emission #1).
            val batches = runCatching { content.homeObserve.awaitAllEmissions() }.getOrDefault(emptyList())
            val groups = batches.flatten()
            val shelves = mutableListOf<FeedShelf>()
            val seenShelfTitles = mutableSetOf<String>()
            for (g in groups) {
                if (g.title.equals("Subscriptions", ignoreCase = true) ||
                    g.title.equals("Channels", ignoreCase = true)
                ) {
                    continue
                }
                val mapped = mapGroupItems(g).filterNot {
                    it.isChannel ||
                        (it.videoId.isNullOrBlank() && it.playlistId.isNullOrBlank()) ||
                        isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                        isKidsCartoonNoise(it.title, it.author)
                }
                if (mapped.isEmpty()) continue
                val key = "${g.title.orEmpty()}_${mapped.firstOrNull()?.id.orEmpty()}"
                if (seenShelfTitles.add(key)) {
                    shelves.add(FeedShelf(g.title.orEmpty(), mapped, g))
                }
            }
            var flat = shelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }

            // Fetch TV Home continuation token and merge personalized TV Home recommendations if initial batches are light.
            val (tvVideosRaw, tvCont) = fetchTvBrowsePage(browseId = "default", logTag = "UTubeHome")
            val tvVideos = tvVideosRaw.filterNot {
                it.isChannel ||
                    (it.videoId.isNullOrBlank() && it.playlistId.isNullOrBlank()) ||
                    isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                    isKidsCartoonNoise(it.title, it.author)
            }
            val isNativePersonalized = signed && (flat.isNotEmpty() || tvVideos.isNotEmpty())
            if (tvVideos.isNotEmpty() && flat.size < 18) {
                val existingVids = flat.mapNotNull { it.videoId }.toSet()
                val extraTv = tvVideos.filter { it.videoId != null && !existingVids.contains(it.videoId) }
                if (extraTv.isNotEmpty()) {
                    shelves.add(FeedShelf(if (shelves.isEmpty()) "Recommended" else "More for you", extraTv, null))
                    flat = (flat + extraTv).distinctBy { it.videoId ?: it.id }
                }
            }
            Log.d(
                "UTubeHome",
                "ALL summary: client=TV signedIn=$signed homeBatches=${batches.size} shelves=${shelves.size} items=${flat.size} hasRowCont=${shelves.any { it.rawGroup?.nextPageKey != null }} hasTvCont=${!tvCont.isNullOrBlank()} personalized=$isNativePersonalized"
            )

            // Keep custom/Trending fallback strictly separated: only trigger when native Home is empty AND anonymous (or emergency empty).
            if (flat.isEmpty()) {
                val trending = runCatching { content.trendingObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
                val music = runCatching { content.musicObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
                val fallbackGroups = (trending + music).ifEmpty {
                    runCatching { content.newsObserve.awaitSingleOrNull() }.getOrNull().orEmpty()
                }
                val fbShelves = fallbackGroups.mapNotNull { g ->
                    val mapped = mapGroupItems(g)
                    if (mapped.isEmpty()) null else FeedShelf(g.title.orEmpty(), mapped, g)
                }
                val fbFlat = fbShelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }
                Log.w(
                    "UTubeHome",
                    "Fallback feed used (signedIn=$signed, items=${fbFlat.size}, nativeEmpty=true)"
                )
                return HomeFeedPage(fbFlat, fbShelves, tvContinuationToken = null, isNativePersonalized = false)
            }
            return HomeFeedPage(flat, shelves, tvContinuationToken = tvCont, isNativePersonalized = isNativePersonalized)
        }

        if (category == HomeCategory.MUSIC) {
            fun dedupeKey(v: VideoCardItem): String =
                if (v.isPlaylist && !v.playlistId.isNullOrBlank()) "pl_${v.playlistId}" else (v.videoId ?: v.id)

            val shelves = mutableListOf<FeedShelf>()
            val existingKeys = mutableSetOf<String>()

            // 1. Prioritize YouTube personalized Music shelves & mixes (FEtopics_music)
            val (tvMusicShelves, musicCont) = fetchTvBrowseShelves(browseId = "FEtopics_music", logTag = "UTubeMusic")
            tvMusicShelves.forEach { s ->
                val clean = s.items.filter { v -> existingKeys.add(dedupeKey(v)) }
                if (clean.isNotEmpty()) shelves.add(s.copy(items = clean))
            }

            // 2. Append SmartTube music shelves (preserving rawGroup for multi-shelf pagination)
            val groups = runCatching { content.musicObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
            for (g in groups) {
                val mapped = mapGroupItems(g).filter {
                    !it.isShorts &&
                        !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                        !isKidsCartoonNoise(it.title, it.author) &&
                        existingKeys.add(dedupeKey(it))
                }
                if (mapped.isNotEmpty()) {
                    shelves.add(FeedShelf(g.title.orEmpty(), mapped, g))
                }
            }

            // 4. Liked Music playlist shelf
            var finalCont = musicCont
            if (signed) {
                val (likedMusicRaw, likedCont) = fetchTvBrowsePage(browseId = "VLLM", logTag = "UTubeMusic")
                val likedMusic = likedMusicRaw.filter {
                    !it.isShorts &&
                        !isKidsCartoonNoise(it.title, it.author) &&
                        existingKeys.add(dedupeKey(it))
                }
                if (likedMusic.isNotEmpty()) {
                    shelves.add(FeedShelf("Your Music Likes", likedMusic, null))
                }
                if (finalCont.isNullOrBlank()) finalCont = likedCont
            }

            var flat = shelves.flatMap { it.items }.distinctBy { dedupeKey(it) }

            // 5. Seed initial YouTube Music Radio (/next RD...) tracks if non-playlist song count is still compact
            val seedSong = flat.firstOrNull { !it.isPlaylist && !it.videoId.isNullOrBlank() }
            if (flat.count { !it.isPlaylist } < 20 && seedSong != null) {
                val radioTracks = fetchMusicRadioBatch(seedSong, existingKeys)
                if (radioTracks.isNotEmpty()) {
                    shelves.add(FeedShelf("Mixed for your taste", radioTracks, null))
                    flat = (flat + radioTracks).distinctBy { dedupeKey(it) }
                }
            }

            Log.d(
                "UTubeMusic",
                "MUSIC summary: client=TVHTML5 signedIn=$signed shelves=${shelves.size} items=${flat.size} songs=${flat.count { !it.isPlaylist }} playlists=${flat.count { it.isPlaylist }} hasNext=${!finalCont.isNullOrBlank()}"
            )
            return HomeFeedPage(flat, shelves, tvContinuationToken = finalCont, isNativePersonalized = signed)
        }

        if (category == HomeCategory.KIDS) {
            val (items, shelves) = loadKidsHomePage(pageOffset = 0)
            return HomeFeedPage(items, shelves, tvContinuationToken = "kids_page_1", isNativePersonalized = false)
        }

        val groups: List<MediaGroup> = runCatching {
            when (category) {
                HomeCategory.ALL, HomeCategory.MUSIC, HomeCategory.KIDS -> emptyList()
                HomeCategory.GAMING -> content.gamingObserve.awaitAllEmissions().flatten()
                HomeCategory.SPORTS -> content.sportsObserve.awaitAllEmissions().flatten()
                HomeCategory.LIVE -> content.liveObserve.awaitAllEmissions().flatten()
                HomeCategory.PODCASTS -> content.getSearchObserve("podcast full episode").awaitSingleOrNull().orEmpty()
                HomeCategory.NEWS -> content.newsObserve.awaitAllEmissions().flatten()
            }
        }.getOrDefault(emptyList())

        val shelves = groups.mapNotNull { g ->
            val mapped = mapGroupItems(g)
            if (mapped.isEmpty()) null else FeedShelf(g.title.orEmpty(), mapped, g)
        }
        val flat = shelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }
        Log.d("UTubeHome", "Category=$category signedIn=$signed shelves=${shelves.size} items=${flat.size}")
        return HomeFeedPage(flat, shelves, tvContinuationToken = null, isNativePersonalized = signed)
    }

    private fun isKidsSafeVideo(item: VideoCardItem): Boolean {
        if (item.isChannel || item.isPlaylist) return false
        val text = "${item.title} ${item.author.orEmpty()} ${item.subtitle}".lowercase()
        val adultOrUnsafeTokens = listOf(
            "news", "breaking", "election", "modi", "rahul gandhi", "trump", "bjp", "congress",
            "pakistan", "china", "ukraine", "russia", "war ", "missile", "arrest", "murder", "crime",
            "roast", "stand up", "standup", "latent", "podcast", "interview", "exposed", "scam",
            "trading", "stock market", "crypto", "forex", "betting", "rummy", "bgmi", "pubg",
            "free fire", "horror", "ghost", "scary", "18+", "adult", "romance", "kiss", "hot ",
            "sexy", "dating", "alcohol", "whisky", "beer", "weed", "cigarette", "bhojpuri",
            "item song", "trailer", "web series", "bollywood gossip", "controversy", "debate"
        )
        if (adultOrUnsafeTokens.any { text.contains(it) }) return false
        val positiveKidsTokens = listOf(
            "kids", "kid ", "children", "cartoon", "nursery", "rhyme", "rhymes", "poem",
            "phonics", "abc", "123", "alphabet", "counting", "moral story", "panchatantra",
            "fairy tale", "bedtime story", "animation", "animated", "cocomelon", "chuchu",
            "pinkfong", "peppa", "masha", "doraemon", "chhota bheem", "motu patlu", "oggy",
            "tom and jerry", "ben 10", "shinchan", "shin chan", "mr bean", "paw patrol",
            "baby shark", "infobells", "jingle toons", "nat geo kids", "science for kids",
            "drawing for kids", "origami", "craft for kids", "lullaby", "toddler", "preschool",
            "toys", "playdoh", "lego"
        )
        return positiveKidsTokens.any { text.contains(it) } || item.isShorts.not() && text.contains("for kids")
    }

    private suspend fun loadKidsHomePage(pageOffset: Int = 0): Pair<List<VideoCardItem>, List<FeedShelf>> {
        ensureAuthReady()
        val shelves = mutableListOf<FeedShelf>()
        val collected = mutableListOf<VideoCardItem>()
        val seen = mutableSetOf<String>()

        fun addSafe(items: List<VideoCardItem>): List<VideoCardItem> {
            return items.mapNotNull { item ->
                val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (!isKidsSafeVideo(item)) return@mapNotNull null
                if (isBlockedAdOrSponsored(item.author, item.title, null, item.channelId)) return@mapNotNull null
                if (!seen.add(vid)) return@mapNotNull null
                item.copy(raw = null)
            }
        }

        if (pageOffset == 0) {
            val nativeKids = runCatching { content.kidsHomeObserve.awaitAllEmissions().flatten() }
                .getOrDefault(emptyList())
            nativeKids.forEach { g ->
                val safe = addSafe(mapGroupItems(g))
                if (safe.isNotEmpty()) {
                    shelves.add(FeedShelf(g.title?.takeIf { it.isNotBlank() } ?: "Recommended for Kids", safe, null))
                    collected.addAll(safe)
                }
            }
        }

        val queryBatches = listOf(
            listOf(
                "Nursery Rhymes & Kids Songs" to "nursery rhymes kids songs cocomelon chuchu tv",
                "Cartoons for Kids" to "kids cartoon episodes hindi english animation",
                "Learning & Fun Science" to "abc phonics counting science experiments for kids"
            ),
            listOf(
                "Animated Moral Stories" to "panchatantra animated moral stories for kids",
                "Easy Drawing & Crafts" to "easy drawing painting origami craft for kids",
                "Animals & Nature for Kids" to "animals documentary wildlife facts for kids"
            ),
            listOf(
                "Popular Kids Cartoons" to "peppa pig masha and the bear cartoon for kids",
                "Bedtime Stories & Poems" to "kids bedtime stories hindi poems rhymes",
                "Math & Puzzles for Kids" to "fun math puzzles brain games for kids"
            )
        )
        val batch = queryBatches[pageOffset.mod(queryBatches.size)]
        coroutineScope {
            val deferred = batch.map { (shelfTitle, q) ->
                async(Dispatchers.IO) {
                    val groups = runCatching { content.getSearchObserve(q).awaitSingleOrNull() }
                        .getOrNull().orEmpty()
                    val raw = groups.flatMap { mapGroupItems(it) }
                    shelfTitle to raw
                }
            }
            deferred.forEach { d ->
                val (shelfTitle, raw) = d.await()
                val safe = addSafe(raw)
                if (safe.isNotEmpty()) {
                    shelves.add(FeedShelf(shelfTitle, safe, null))
                    collected.addAll(safe)
                }
            }
        }
        Log.d("UTubeHome", "KIDS pageOffset=$pageOffset shelves=${shelves.size} items=${collected.size}")
        return collected to shelves
    }

    private fun fetchMusicRadioBatch(
        seed: VideoCardItem,
        seenKeys: MutableSet<String>
    ): List<VideoCardItem> {
        val vid = seed.videoId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val pid = seed.playlistId?.takeIf { it.startsWith("RD") } ?: "RD$vid"
        val extra = """"videoId":${JSONObject.quote(vid)},"playlistId":${JSONObject.quote(pid)}"""
        val (_, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = extra,
            useAuthIfSigned = signIn.isSigned
        )
        if (json == null) return emptyList()
        val rawFound = mutableListOf<VideoCardItem>()
        walkBrowseVideosInOrder(json, rawFound, mutableSetOf())
        return rawFound.filter { item ->
            val k = item.videoId ?: item.id
            !item.isShorts &&
                !isBlockedAdOrSponsored(item.author, item.title, null, item.channelId) &&
                !isKidsCartoonNoise(item.title, item.author) &&
                seenKeys.add(k)
        }
    }

    suspend fun loadMoreHome(
        shelves: List<FeedShelf>,
        tvContinuationToken: String?,
        category: HomeCategory = HomeCategory.ALL,
        currentItems: List<VideoCardItem> = emptyList(),
        radioBatchOffset: Int = 0
    ): Triple<List<VideoCardItem>, List<FeedShelf>, String?> {
        ensureAuthReady()
        val seenKeys = currentItems.map {
            if (it.isPlaylist && !it.playlistId.isNullOrBlank()) "pl_${it.playlistId}" else (it.videoId ?: it.id)
        }.toMutableSet()
        val accumulated = mutableListOf<VideoCardItem>()
        var updatedShelves = shelves
        var nextTvCont: String? = tvContinuationToken

        // 0. Kids-only endless pagination using curated child-safe topics
        if (category == HomeCategory.KIDS) {
            val kidsPageIdx = tvContinuationToken?.removePrefix("kids_page_")?.toIntOrNull() ?: (radioBatchOffset + 1)
            val (moreKids, newShelves) = loadKidsHomePage(pageOffset = kidsPageIdx)
            val fresh = moreKids.filter { seenKeys.add(it.videoId ?: it.id) }
            val nextTok = "kids_page_${kidsPageIdx + 1}"
            return Triple(fresh, updatedShelves + newShelves, nextTok)
        }

        // 1. Prefer TV section continuation token for Home / Music feed pages
        if (!tvContinuationToken.isNullOrBlank()) {
            val (moreVideos, nextToken) = fetchTvBrowsePage(continuationToken = tvContinuationToken, logTag = "UTubeHome")
            nextTvCont = nextToken
            moreVideos.filterTo(accumulated) { item ->
                val k = if (item.isPlaylist && !item.playlistId.isNullOrBlank()) "pl_${item.playlistId}" else (item.videoId ?: item.id)
                !(category == HomeCategory.ALL && item.isChannel) &&
                    !isBlockedAdOrSponsored(item.author, item.title, null, item.channelId) &&
                    !isKidsCartoonNoise(item.title, item.author) &&
                    seenKeys.add(k)
            }
            if (category != HomeCategory.MUSIC && accumulated.isNotEmpty()) {
                return Triple(accumulated, updatedShelves, nextTvCont)
            }
        }

        // 2. Continue any shelf with row continuation token
        if (accumulated.size < 12) {
            val continuable = updatedShelves.firstOrNull { it.rawGroup?.nextPageKey != null }
            val group = continuable?.rawGroup
            if (group != null) {
                val (more, nextGroup) = continueGroup(group)
                more.filterTo(accumulated) { item ->
                    val k = if (item.isPlaylist && !item.playlistId.isNullOrBlank()) "pl_${item.playlistId}" else (item.videoId ?: item.id)
                    !isBlockedAdOrSponsored(item.author, item.title, null, item.channelId) &&
                        !isKidsCartoonNoise(item.title, item.author) &&
                        seenKeys.add(k)
                }
                updatedShelves = updatedShelves.map {
                    if (it === continuable) {
                        it.copy(items = (it.items + more).distinctBy { v -> v.videoId ?: v.id }, rawGroup = nextGroup)
                    } else it
                }
            }
        }

        // 3. Endless Personalized Music Radio: when Music feed needs more items, pull YouTube /next radio recommendations
        if (category == HomeCategory.MUSIC && accumulated.size < 12) {
            val songSeeds = currentItems.filter { !it.isPlaylist && !it.videoId.isNullOrBlank() }
            if (songSeeds.isNotEmpty()) {
                val seed = songSeeds[(radioBatchOffset * 3).mod(songSeeds.size)]
                val radioMore = fetchMusicRadioBatch(seed, seenKeys)
                accumulated.addAll(radioMore)
            }
        }

        Log.d(
            "UTubeMusic",
            "loadMoreHome cat=$category added=${accumulated.size} totalNow=${currentItems.size + accumulated.size} nextCont=${!nextTvCont.isNullOrBlank()}"
        )
        return Triple(accumulated, updatedShelves, nextTvCont)
    }

    suspend fun loadPlaylistVideos(playlistItem: VideoCardItem): List<VideoCardItem> {
        ensureAuthReady()
        val tracks = mutableListOf<VideoCardItem>()
        val seen = mutableSetOf<String>()
        val pid = playlistItem.playlistId?.takeIf { it.isNotBlank() }

        fun addTrack(item: VideoCardItem) {
            val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return
            if (seen.add(vid)) {
                tracks.add(item.copy(isPlaylist = false, playlistId = item.playlistId ?: pid))
            }
        }

        if (!playlistItem.videoId.isNullOrBlank()) {
            addTrack(playlistItem)
        }

        // 1. Try SmartTube group observation if raw MediaItem is attached (+ follow 1 continuation page)
        playlistItem.raw?.let { raw ->
            var grp = runCatching { content.getGroupObserve(raw).awaitSingleOrNull() }.getOrNull()
            mapGroupItems(grp).forEach { addTrack(it.withoutRaw()) }
            if (grp?.nextPageKey != null && tracks.size < 40) {
                val (more, _) = continueGroup(grp)
                more.forEach { addTrack(it.withoutRaw()) }
            }
        }

        if (pid != null) {
            val isMixPlaylist = pid.startsWith("RD") || pid.startsWith("OLAK")

            // 2. For regular playlists (PL... / LL / WL / FL / VL... / MPRE...), prefer VL<pid> browse first for exact playlist order
            if (!isMixPlaylist && tracks.size < 3) {
                val browseId = when {
                    pid.startsWith("VL") || pid.startsWith("MPRE") -> pid
                    else -> "VL$pid"
                }
                val (tvTracks, tvCont) = fetchTvBrowsePage(browseId = browseId, logTag = "UTubePlaylist")
                tvTracks.forEach { addTrack(it) }
                if (!tvCont.isNullOrBlank() && tracks.size < 60) {
                    val (moreTv, _) = fetchTvBrowsePage(continuationToken = tvCont, logTag = "UTubePlaylist")
                    moreTv.forEach { addTrack(it) }
                }
            }

            // 3. YouTube Mixes (RD...) & Playlists via TVHTML5 /next (with both playlistId + seed videoId when present)
            if (tracks.size < 3 || isMixPlaylist) {
                val nextExtra = buildString {
                    playlistItem.videoId?.takeIf { it.isNotBlank() }?.let {
                        append(""""videoId":${JSONObject.quote(it)},""")
                    }
                    append(""""playlistId":${JSONObject.quote(pid)}""")
                }
                val (_, nextJson) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false",
                    clientName = "TVHTML5",
                    clientVer = "7.20250101.00.00",
                    referer = "https://www.youtube.com/tv",
                    extraJson = nextExtra,
                    useAuthIfSigned = signIn.isSigned
                )
                if (nextJson != null) {
                    val found = mutableListOf<VideoCardItem>()
                    walkBrowseVideosInOrder(nextJson, found, mutableSetOf())
                    found.forEach { addTrack(it) }
                }
            }

            // 4. Public WEB /next fallback for Mixes (RD...) & dynamic radio playlists
            if (tracks.size < 3) {
                val nextExtra = buildString {
                    playlistItem.videoId?.takeIf { it.isNotBlank() }?.let {
                        append(""""videoId":${JSONObject.quote(it)},""")
                    }
                    append(""""playlistId":${JSONObject.quote(pid)}""")
                }
                val (_, webNextJson) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false",
                    clientName = "WEB",
                    clientVer = "2.20250101.00.00",
                    referer = "https://www.youtube.com/watch?list=$pid",
                    extraJson = nextExtra,
                    useAuthIfSigned = false
                )
                if (webNextJson != null) {
                    val found = mutableListOf<VideoCardItem>()
                    walkBrowseVideosInOrder(webNextJson, found, mutableSetOf())
                    found.forEach { addTrack(it) }
                }
            }

            // 5. Public WEB browse fallback for playlists/albums
            if (tracks.size < 3) {
                val browseId = when {
                    pid.startsWith("VL") || pid.startsWith("MPRE") -> pid
                    else -> "VL$pid"
                }
                val (_, webJson) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                    clientName = "WEB",
                    clientVer = "2.20250101.00.00",
                    referer = "https://www.youtube.com/playlist?list=$pid",
                    extraJson = """"browseId":${JSONObject.quote(browseId)}""",
                    useAuthIfSigned = false
                )
                if (webJson != null) {
                    val found = mutableListOf<VideoCardItem>()
                    walkBrowseVideosInOrder(webJson, found, mutableSetOf())
                    found.forEach { addTrack(it) }
                }
            }
        }
        Log.d("UTubeMusic", "loadPlaylistVideos pid=$pid seedVid=${playlistItem.videoId} resolvedTracks=${tracks.size}")
        return tracks
    }

    suspend fun continueGroup(group: MediaGroup): Pair<List<VideoCardItem>, MediaGroup?> {
        val next = runCatching { content.continueGroupObserve(group).awaitSingleOrNull() }.getOrNull()
            ?: return emptyList<VideoCardItem>() to null
        return mapGroupItems(next) to next
    }

    private fun findFirstChannelBrowseId(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val bid = node.optJSONObject("browseEndpoint")?.optString("browseId")
                if (!bid.isNullOrBlank() && bid.startsWith("UC")) return bid
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findFirstChannelBrowseId(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findFirstChannelBrowseId(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    fun isLikelyMusicItem(item: VideoCardItem): Boolean {
        if (item.isShorts || item.isChannel || item.isPlaylist) return false
        val t = item.title.lowercase()
        val a = item.author.orEmpty().lowercase()
        val s = item.subtitle.lowercase()
        val combined = "$t $a $s"
        val rejectCues = listOf(
            "#shorts", "podcast", "stand-up", "standup comedy", "roast", "vlog", "unboxing",
            "tech review", "news bulletin", "breaking news", "gameplay", "walkthrough"
        )
        if (rejectCues.any { combined.contains(it) }) return false
        val musicCues = listOf(
            " - topic", "vevo", "records", "music", "t-series", "saregama", "tips official",
            "zee music", "sony music", "speed records", "desimusic", "yrf", "coke studio",
            "song", "official video", "official audio", "lyrical", "lyrics", "lofi", "lo-fi",
            "remix", "unplugged", "mashup", "jukebox", "album", "track", "ost", "qawwali",
            "ghazal", "bhajan", "rap", "hip hop", "dj ", " slowed", "reverb", "feat.", "ft."
        )
        return musicCues.any { combined.contains(it) } || item.author.orEmpty().contains("Topic", ignoreCase = true)
    }

    suspend fun loadMusicRecommendations(excludeIds: Set<String>): List<VideoCardItem> {
        ensureAuthReady()
        val (tvMusic, _) = fetchTvBrowsePage(browseId = "FEtopics_music", logTag = "UTubeMusic")
        val filtered = tvMusic
            .filterNot { it.isShorts || it.videoId in excludeIds || isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
        if (filtered.isNotEmpty()) return filtered
        val groups = runCatching { content.musicObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
        return groups.flatMap { mapGroupItems(it) }
            .filterNot { it.isShorts || it.videoId in excludeIds || isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
            .distinctBy { it.videoId ?: it.id }
    }

    private fun isKidsCartoonNoise(title: String?, author: String?): Boolean {
        val text = "${title.orEmpty()} ${author.orEmpty()}".lowercase()
        if (text.isBlank()) return false
        val kidsNoiseTokens = listOf(
            "peppa pig",
            "pepa - d",
            "pepa-d",
            "peppa ",
            "masha and the bear",
            "masha & the bear",
            "cocomelon",
            "chuchu tv",
            "pinkfong",
            "baby shark",
            "vlad and niki",
            "kids diana",
            "like nastya",
            "diana and roma",
            "bebefinn",
            "super simple songs",
            "little baby bum",
            "wolfoo",
            "booba"
        )
        return kidsNoiseTokens.any { text.contains(it) }
    }

    private fun isBlockedAdOrSponsored(
        author: String?,
        title: String?,
        rawJsonStr: String?,
        channelId: String?
    ): Boolean {
        val normAuthor = author.orEmpty().trim().lowercase()
        val normTitle = title.orEmpty().trim().lowercase()
        // Explicitly exclude ad/promo channels and user-blocked channels
        val blockedPromoTokens = listOf("webforestdigital", "webforest", "sponsored ad", "promoted ad")
        if (blockedPromoTokens.any { normAuthor.contains(it) || normTitle.contains(it) }) return true
        val blocked = prefs.state.value.blockedChannelKeys
        val cidBlocked = !channelId.isNullOrBlank() && blocked.contains(channelId.trim().lowercase())
        val authBlocked = normAuthor.isNotBlank() && blocked.contains(normAuthor)
        if (cidBlocked || authBlocked) return true
        if (normTitle.contains("#ad ") || normTitle.endsWith("#ad") || normTitle.contains("sponsored by")) return true
        if (!rawJsonStr.isNullOrBlank()) {
            val adJsonSignals = listOf(
                "\"reelAdOverlayRenderer\"",
                "\"adSlotRenderer\"",
                "\"adPlaybackContext\"",
                "\"playerAds\"",
                "\"adPlacements\"",
                "\"actionCompanionAdRenderer\"",
                "\"multiItemCompanionAdRenderer\"",
                "\"sponsoredBadgeRenderer\"",
                "\"isAd\":true",
                "\"text\":\"Sponsored\"",
                "\"label\":\"Sponsored\"",
                "\"Visit advertiser\""
            )
            if (adJsonSignals.any { rawJsonStr.contains(it) }) return true
        }
        return false
    }

    private suspend fun enrichReelWatchItems(
        endpoints: List<Triple<String, String?, String?>>,
        useAuth: Boolean
    ): List<VideoCardItem> = coroutineScope {
        val clientName = if (useAuth) "TVHTML5" else "WEB"
        val clientVer = if (useAuth) "7.20250101.00.00" else "2.20250101.00.00"
        val deferred = endpoints.mapIndexed { idx, (videoId, params, seedThumb) ->
            async(Dispatchers.IO) {
                val cleanParams = params?.takeIf { it.isNotBlank() } ?: "CA8%3D"
                val (_, detailJson) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/reel/reel_item_watch?prettyPrint=false",
                    clientName = clientName,
                    clientVer = clientVer,
                    referer = "https://www.youtube.com/shorts/$videoId",
                    extraJson = """"disablePlayerResponse":true,"params":"$cleanParams","playerRequest":{"videoId":"$videoId"}""",
                    useAuthIfSigned = useAuth
                )
                val header = detailJson?.optJSONObject("overlay")
                    ?.optJSONObject("reelPlayerOverlayRenderer")
                    ?.optJSONObject("reelPlayerHeaderSupportedRenderers")
                    ?.optJSONObject("reelPlayerHeaderRenderer")
                val clickTitle = header?.optJSONObject("reelTitleOnClickCommand")
                var title: String? = null
                val panels = detailJson?.optJSONArray("engagementPanels")
                if (panels != null && title.isNullOrBlank()) {
                    for (p in 0 until panels.length()) {
                        val pObj = panels.optJSONObject(p)?.optJSONObject("engagementPanelSectionListRenderer")
                        val pTitle = pObj?.optJSONObject("header")
                            ?.optJSONObject("engagementPanelTitleHeaderRenderer")
                            ?.let { extractText(it.opt("title")) }
                        val descTitle = pObj?.optJSONObject("content")
                            ?.optJSONObject("structuredDescriptionContentRenderer")
                            ?.optJSONArray("items")?.optJSONObject(0)
                            ?.optJSONObject("videoDescriptionHeaderRenderer")
                            ?.let { extractText(it.opt("title")) }
                        if (!descTitle.isNullOrBlank()) {
                            title = descTitle
                            break
                        } else if (!pTitle.isNullOrBlank() && !pTitle.equals("Description", ignoreCase = true)) {
                            title = pTitle
                        }
                    }
                }
                if (title.isNullOrBlank()) {
                    title = extractText(header?.opt("reelTitleText"))
                        ?: extractText(clickTitle?.opt("title"))
                        ?: "Short #${idx + 1}"
                }
                val author = extractText(header?.opt("channelTitleText"))
                val channelId = header?.optJSONObject("channelNavigationEndpoint")
                    ?.optJSONObject("browseEndpoint")?.optString("browseId")
                    ?.takeIf { it.startsWith("UC") }
                if (isBlockedAdOrSponsored(author, title, detailJson?.toString(), channelId) || isKidsCartoonNoise(title, author)) {
                    Log.d("UTubeShorts", "Filtered ad/promo/noise Short vid=$videoId author=$author")
                    return@async null
                }
                val views = extractText(header?.opt("timestampText"))
                val thumbArr = detailJson?.optJSONObject("replacementEndpoint")
                    ?.optJSONObject("reelWatchEndpoint")
                    ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                val thumb = thumbArr?.optJSONObject((thumbArr.length() - 1).coerceAtLeast(0))?.optString("url")
                    ?: seedThumb
                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                VideoCardItem(
                    id = "short_$videoId",
                    videoId = videoId,
                    title = title.orEmpty(),
                    subtitle = listOfNotNull(author, views).joinToString(" • "),
                    author = author,
                    channelId = channelId,
                    channelUrl = null,
                    thumbnailUrl = if (thumb.startsWith("//")) "https:$thumb" else thumb,
                    durationText = "SHORTS",
                    durationMs = 0L,
                    percentWatched = 0,
                    isLive = false,
                    isUpcoming = false,
                    isShorts = true,
                    isChannel = false,
                    isPlaylist = false,
                    playlistId = null,
                    playlistIndex = 0,
                    clickTrackingParams = null,
                    reloadPageKey = null,
                    params = cleanParams,
                    raw = null
                )
            }
        }
        deferred.awaitAll().filterNotNull()
    }

    private fun collectReelSeedsFromBrowseJson(
        node: Any?,
        outSpecs: MutableList<Triple<String, String?, String?>>,
        seenVids: MutableSet<String>
    ): String? {
        var firstSeqToken: String? = null
        fun walk(cur: Any?) {
            when (cur) {
                is JSONObject -> {
                    cur.optJSONObject("reelWatchEndpoint")?.let { rw ->
                        val vid = rw.optString("videoId").takeIf { it.isNotBlank() }
                        val seq = rw.optString("sequenceParams").takeIf { it.isNotBlank() }
                            ?: rw.optString("params").takeIf { it.isNotBlank() }
                        val thumb = rw.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                            ?.optJSONObject(0)?.optString("url")
                        if (vid != null && seenVids.add(vid)) {
                            outSpecs.add(Triple(vid, rw.optString("params"), thumb))
                        }
                        if (firstSeqToken == null && !seq.isNullOrBlank()) {
                            firstSeqToken = seq
                        }
                    }
                    cur.optJSONObject("shortsLockupViewModel")?.let { lockup ->
                        val rw = lockup.optJSONObject("onTap")?.optJSONObject("innertubeCommand")
                            ?.optJSONObject("reelWatchEndpoint")
                        val vid = rw?.optString("videoId")?.takeIf { it.isNotBlank() }
                            ?: lockup.optString("entityId").removePrefix("shorts-shelf-item-").takeIf { it.length == 11 }
                        val titleHint = extractText(lockup.optJSONObject("overlayMetadata")?.opt("primaryText"))
                        if (vid != null && !isKidsCartoonNoise(titleHint, null) && seenVids.add(vid)) {
                            val thumbs = lockup.optJSONObject("thumbnail")?.optJSONArray("sources")
                                ?: lockup.optJSONObject("thumbnailViewModel")?.optJSONObject("thumbnailViewModel")
                                    ?.optJSONObject("image")?.optJSONArray("sources")
                            val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
                            outSpecs.add(Triple(vid, rw?.optString("params"), thumb))
                            val seq = rw?.optString("sequenceParams")?.takeIf { it.isNotBlank() }
                            if (firstSeqToken == null && seq != null) firstSeqToken = seq
                        }
                    }
                    val keys = cur.keys()
                    while (keys.hasNext()) walk(cur.opt(keys.next()))
                }
                is JSONArray -> {
                    for (i in 0 until cur.length()) walk(cur.opt(i))
                }
            }
        }
        walk(node)
        return firstSeqToken
    }

    private suspend fun fetchAuthenticatedReelSequence(sequenceToken: String?): ShortsFeedPage? {
        val signed = signIn.isSigned
        val cfg = RemoteConfigManager.current
        val clientName = if (signed) "TVHTML5" else "WEB"
        val clientVer = if (signed) cfg.tvClientVersion else cfg.webClientVersion
        val referer = if (signed) "https://www.youtube.com/tv" else "https://www.youtube.com/shorts"
        var tokenToUse = sequenceToken
        val endpointSpecs = mutableListOf<Triple<String, String?, String?>>()
        val seenSeeds = mutableSetOf<String>()

        if (tokenToUse.isNullOrBlank()) {
            // 1. When signed in, seed FIRST from user's personalized Home, Subscriptions & Watch History Shorts!
            if (signed) {
                for (browseId in listOf("default", "FEsubscriptions", "FEhistory")) {
                    val (bCode, bJson) = postInnertubeRaw(
                        url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                        clientName = "TVHTML5",
                        clientVer = cfg.tvClientVersion,
                        referer = "https://www.youtube.com/tv",
                        extraJson = """"browseId":"$browseId"""",
                        useAuthIfSigned = true
                    )
                    if (bJson != null) {
                        val seq = collectReelSeedsFromBrowseJson(bJson, endpointSpecs, seenSeeds)
                        if (tokenToUse.isNullOrBlank() && !seq.isNullOrBlank()) tokenToUse = seq
                    }
                    Log.d(
                        "UTubeShorts",
                        "seed browse/$browseId http=$bCode seeds=${endpointSpecs.size} hasSeq=${!tokenToUse.isNullOrBlank()}"
                    )
                }
            }

            // 2. If Home & Subs didn't provide a sequence token, request reel_item_watch
            if (tokenToUse.isNullOrBlank()) {
                val (seedCode, seedJson) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/reel/reel_item_watch?prettyPrint=false",
                    clientName = clientName,
                    clientVer = clientVer,
                    referer = referer,
                    extraJson = """"disablePlayerResponse":true,"inputType":"REEL_WATCH_INPUT_TYPE_SEEDLESS","params":"CA8%3D"""",
                    useAuthIfSigned = signed
                )
                val seedEp = seedJson?.optJSONObject("replacementEndpoint")?.optJSONObject("reelWatchEndpoint")
                val seedVid = seedEp?.optString("videoId")?.takeIf { it.isNotBlank() }
                if (seedVid != null && seenSeeds.add(seedVid)) {
                    val seedThumb = seedEp.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.optJSONObject(0)?.optString("url")
                    endpointSpecs.add(Triple(seedVid, seedEp.optString("params"), seedThumb))
                }
                tokenToUse = seedJson?.optString("sequenceContinuation")?.takeIf { it.isNotBlank() }
                    ?: seedJson?.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")
                        ?.optString("token")?.takeIf { it.isNotBlank() }
                Log.d(
                    "UTubeShorts",
                    "seed reel_item_watch client=$clientName signedIn=$signed http=$seedCode seedVid=${seedVid ?: "none"} hasSeq=${!tokenToUse.isNullOrBlank()}"
                )
            }
        }

        var nextCont: String? = null
        if (!tokenToUse.isNullOrBlank()) {
            val extra = if (sequenceToken.isNullOrBlank()) {
                """"sequenceParams":"$tokenToUse""""
            } else {
                """"continuation":"$tokenToUse""""
            }
            var (seqCode, seqJson) = postInnertubeRaw(
                url = "https://www.youtube.com/youtubei/v1/reel/reel_watch_sequence?prettyPrint=false",
                clientName = clientName,
                clientVer = clientVer,
                referer = referer,
                extraJson = extra,
                useAuthIfSigned = signed
            )
            // Some tokens require "sequenceParams" vs "continuation" interchangeably
            if (seqJson?.optJSONArray("entries") == null) {
                val altExtra = if (extra.contains("sequenceParams")) {
                    """"continuation":"$tokenToUse""""
                } else {
                    """"sequenceParams":"$tokenToUse""""
                }
                val retry = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/reel/reel_watch_sequence?prettyPrint=false",
                    clientName = clientName,
                    clientVer = clientVer,
                    referer = referer,
                    extraJson = altExtra,
                    useAuthIfSigned = signed
                )
                if (retry.second != null) {
                    seqCode = retry.first
                    seqJson = retry.second
                }
            }
            val entries = seqJson?.optJSONArray("entries")
            if (entries != null) {
                for (i in 0 until entries.length()) {
                    val entryObj = entries.optJSONObject(i) ?: continue
                    val entryRaw = entryObj.toString()
                    if (entryRaw.contains("adSlotRenderer") || entryRaw.contains("reelAdOverlayRenderer") || entryRaw.contains("adPlaybackContext")) {
                        continue
                    }
                    val rw = entryObj.optJSONObject("command")?.optJSONObject("reelWatchEndpoint") ?: continue
                    val vid = rw.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                    val thumb = rw.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.optJSONObject(0)?.optString("url")
                    endpointSpecs.add(Triple(vid, rw.optString("params"), thumb))
                }
            }
            nextCont = seqJson?.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")
                ?.optString("token")?.takeIf { it.isNotBlank() }
                ?: seqJson?.optString("continuation")?.takeIf { it.isNotBlank() }
            Log.d(
                "UTubeShorts",
                "sequence reel_watch_sequence client=$clientName signedIn=$signed http=$seqCode rawEntries=${entries?.length() ?: 0} hasNext=${!nextCont.isNullOrBlank()}"
            )
        }

        if (endpointSpecs.isEmpty()) return null
        val enriched = enrichReelWatchItems(endpointSpecs.distinctBy { it.first }.take(14), useAuth = signed)
        return ShortsFeedPage(
            items = enriched,
            reelContinuation = nextCont,
            legacyGroup = null,
            isNativePersonalized = signed
        )
    }

    suspend fun loadShorts(): ShortsFeedPage {
        ensureAuthReady()
        val nativeReels = runCatching { fetchAuthenticatedReelSequence(null) }.getOrNull()
        if (nativeReels != null && nativeReels.items.isNotEmpty()) {
            return nativeReels
        }
        // Fallback to SmartTube's multi-emission getShortsObserve() filtering ads & kids cartoon spam
        val emitted = runCatching { content.shortsObserve.awaitAllEmissions() }.getOrDefault(emptyList())
        val items = emitted.flatMap { mapGroupItems(it) }
            .filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) || isKidsCartoonNoise(it.title, it.author) }
            .distinctBy { it.videoId ?: it.id }
            .map { it.copy(isShorts = true, raw = null) }
        val continuable = emitted.lastOrNull { it.nextPageKey != null } ?: emitted.lastOrNull()
        Log.d(
            "UTubeShorts",
            "fallback smarttube getShortsObserve signedIn=${signIn.isSigned} emissions=${emitted.size} items=${items.size} hasNext=${continuable?.nextPageKey != null}"
        )
        return ShortsFeedPage(
            items = items,
            reelContinuation = null,
            legacyGroup = continuable,
            isNativePersonalized = false
        )
    }

    suspend fun loadMoreShortsNative(reelContinuation: String?, legacyGroup: MediaGroup?): ShortsFeedPage {
        ensureAuthReady()
        if (!reelContinuation.isNullOrBlank()) {
            val nextNative = runCatching { fetchAuthenticatedReelSequence(reelContinuation) }.getOrNull()
            if (nextNative != null && nextNative.items.isNotEmpty()) {
                return nextNative
            }
        }
        if (legacyGroup?.nextPageKey != null) {
            val (more, nextGroup) = continueGroup(legacyGroup)
            val filtered = more.filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) || isKidsCartoonNoise(it.title, it.author) }
            if (filtered.isNotEmpty()) {
                return ShortsFeedPage(
                    items = filtered.map { it.copy(isShorts = true, raw = null) },
                    reelContinuation = null,
                    legacyGroup = nextGroup,
                    isNativePersonalized = false
                )
            }
        }
        return ShortsFeedPage(emptyList(), null, null, isNativePersonalized = false)
    }

    suspend fun loadShortsTrendsSections(
        pageOffset: Int = 0,
        existingTitles: Set<String> = emptySet(),
        existingVideoIds: Set<String> = emptySet()
    ): List<ShortsTrendsSection> {
        ensureAuthReady()
        val sections = mutableListOf<ShortsTrendsSection>()
        val usedVids = existingVideoIds.toMutableSet()
        val usedSectionTitles = existingTitles.toMutableSet()

        fun cleanShorts(list: List<VideoCardItem>, requireShortHint: Boolean = true): List<VideoCardItem> {
            return list.mapNotNull { item ->
                val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (item.isChannel || item.isPlaylist) return@mapNotNull null
                if (isBlockedAdOrSponsored(item.author, item.title, null, item.channelId)) return@mapNotNull null
                if (isKidsCartoonNoise(item.title, item.author)) return@mapNotNull null
                val looksShort = item.isShorts ||
                    item.durationMs in 1L..185_000L ||
                    item.title.contains("#shorts", ignoreCase = true)
                if (requireShortHint && !looksShort) return@mapNotNull null
                if (!usedVids.add(vid)) return@mapNotNull null
                item.copy(isShorts = true, raw = null)
            }
        }

        if (pageOffset == 0) {
            // 1. Hero "Inspiration for you" shelf from trending shorts searches + native shorts
            val inspItems = coroutineScope {
                val j1 = async(Dispatchers.IO) {
                    runCatching { content.getSearchObserve("trending viral shorts india today").awaitSingleOrNull() }
                        .getOrNull().orEmpty().flatMap { mapGroupItems(it) }
                }
                val j2 = async(Dispatchers.IO) {
                    runCatching { content.getSearchObserve("most viral shorts this week").awaitSingleOrNull() }
                        .getOrNull().orEmpty().flatMap { mapGroupItems(it) }
                }
                cleanShorts(j1.await() + j2.await(), requireShortHint = true).take(16)
            }
            if (inspItems.isNotEmpty() && usedSectionTitles.add("Inspiration for you")) {
                sections.add(
                    ShortsTrendsSection(
                        title = "Inspiration for you",
                        subtitle = null,
                        coverUrl = null,
                        isHero = true,
                        shorts = inspItems
                    )
                )
            }

            // 2. Live Chart Audio / Viral Topic clusters (rich initial page matching Official Trends)
            val (musicTrendsRaw, _) = fetchTvBrowsePage(browseId = "FEtopics_music", logTag = "UTubeShorts")
            val musicQueries = musicTrendsRaw
                .filter { !it.isPlaylist && !it.videoId.isNullOrBlank() && !isKidsCartoonNoise(it.title, it.author) }
                .distinctBy { it.videoId }
                .take(6)
                .map { song ->
                    val shortTitle = song.title.substringBefore("|").substringBefore("(").trim().take(36)
                    Triple(shortTitle, "$shortTitle shorts", (song.author ?: "Trending Audio") to song.thumbnailUrl)
                }

            val extraStarterClusters = listOf(
                Triple("Trending Hindi Music Reels", "hindi trending song reel shorts", "Trending • India" to null),
                Triple("Stand Up Comedy Clips", "stand up comedy viral shorts india", "Trending • Comedy" to null),
                Triple("Cricket & Sports Viral", "cricket viral highlights shorts", "Trending • Sports" to null),
                Triple("Dance Choreography Trends", "viral dance choreography shorts india", "Trending • Dance" to null)
            )
            val allClusters = (musicQueries + extraStarterClusters)
                .filter { usedSectionTitles.add(it.first) }
                .take(10)

            coroutineScope {
                val jobs = allClusters.map { (title, q, meta) ->
                    async(Dispatchers.IO) {
                        val groups = runCatching { content.getSearchObserve(q).awaitSingleOrNull() }
                            .getOrNull().orEmpty()
                        val items = cleanShorts(groups.flatMap { mapGroupItems(it) }, requireShortHint = true).take(12)
                        if (items.size >= 2) {
                            ShortsTrendsSection(
                                title = title,
                                subtitle = "Trending • ${meta.first} • ${items.size} Shorts",
                                coverUrl = meta.second ?: items.firstOrNull()?.thumbnailUrl,
                                isHero = false,
                                shorts = items
                            )
                        } else null
                    }
                }
                jobs.forEach { j -> j.await()?.let { sections.add(it) } }
            }
        } else {
            val endlessTopicBatches = listOf(
                listOf(
                    Triple("Punjabi Beats & Bhangra", "punjabi trending song shorts", "Music Charts"),
                    Triple("Tech & Gadget Reviews", "tech gadgets unboxing shorts india", "Tech Trends"),
                    Triple("Street Food & Recipes", "indian street food viral shorts", "Food & Culture"),
                    Triple("Bollywood Dialogue & Edits", "bollywood trending reel shorts", "Entertainment")
                ),
                listOf(
                    Triple("Cars & Superbikes", "supercars superbikes india shorts", "Auto"),
                    Triple("Fitness & Workout Motivation", "gym workout fitness motivation shorts", "Fitness"),
                    Triple("Travel Destinations India", "travel destinations india aesthetic shorts", "Travel"),
                    Triple("Science & Space Facts", "space science amazing facts shorts", "Knowledge")
                ),
                listOf(
                    Triple("Art, Sketching & VFX", "drawing painting art transformation shorts", "Creators"),
                    Triple("Photography & Editing", "mobile photography editing trick shorts", "Tips & Tricks"),
                    Triple("Lo-Fi & Aesthetic Mixes", "lofi hindi song aesthetic shorts", "Chill Vibes"),
                    Triple("Cute Pets & Wildlife", "funny dogs cats cute pets shorts", "Animals")
                )
            )
            val batch = endlessTopicBatches[(pageOffset - 1).mod(endlessTopicBatches.size)]
                .filter { usedSectionTitles.add(it.first) }
            coroutineScope {
                val jobs = batch.map { (title, q, tag) ->
                    async(Dispatchers.IO) {
                        val groups = runCatching { content.getSearchObserve(q).awaitSingleOrNull() }
                            .getOrNull().orEmpty()
                        val items = cleanShorts(groups.flatMap { mapGroupItems(it) }, requireShortHint = true).take(12)
                        if (items.size >= 2) {
                            ShortsTrendsSection(
                                title = title,
                                subtitle = "Trending • $tag • ${items.size} Shorts",
                                coverUrl = items.firstOrNull()?.thumbnailUrl,
                                isHero = false,
                                shorts = items
                            )
                        } else null
                    }
                }
                jobs.forEach { j -> j.await()?.let { sections.add(it) } }
            }
        }
        Log.d("UTubeShorts", "loadShortsTrendsSections page=$pageOffset sections=${sections.size}")
        return sections
    }

    suspend fun loadFilteredShorts(filter: ShortsFeedFilter): List<VideoCardItem> {
        ensureAuthReady()
        val collected = mutableListOf<VideoCardItem>()
        val seen = mutableSetOf<String>()
        fun addShortsItems(items: List<VideoCardItem>, requireShortHint: Boolean = true) {
            items.forEach { item ->
                val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return@forEach
                if (item.isChannel || item.isPlaylist) return@forEach
                if (isBlockedAdOrSponsored(item.author, item.title, null, item.channelId)) return@forEach
                if (isKidsCartoonNoise(item.title, item.author)) return@forEach
                val looksShort = item.isShorts ||
                    item.durationMs in 1L..185_000L ||
                    item.title.contains("#shorts", ignoreCase = true)
                if (!requireShortHint || looksShort) {
                    if (seen.add(vid)) {
                        collected.add(item.copy(isShorts = true, raw = null))
                    }
                }
            }
        }

        when (filter) {
            ShortsFeedFilter.ALL -> return loadShorts().items
            ShortsFeedFilter.SUBSCRIPTIONS -> {
                coroutineScope {
                    val subsFeedDef = async(Dispatchers.IO) { runCatching { loadSubscriptions().first }.getOrDefault(emptyList()) }
                    val channelsDef = async(Dispatchers.IO) { runCatching { loadSubscribedChannels() }.getOrDefault(emptyList()).take(10) }
                    addShortsItems(subsFeedDef.await(), requireShortHint = true)
                    val channelJobs = channelsDef.await().map { ch ->
                        async(Dispatchers.IO) {
                            val cid = ch.channelId ?: return@async emptyList<VideoCardItem>()
                            val shelfItems = runCatching {
                                val groups = content.getChannelObserve(cid).awaitSingleOrNull().orEmpty()
                                groups.flatMap { mapGroupItems(it) }
                            }.getOrDefault(emptyList())
                            if (shelfItems.any { it.isShorts || it.durationMs in 1L..185_000L }) {
                                shelfItems
                            } else {
                                val q = "${ch.title} shorts"
                                runCatching { content.getSearchObserve(q).awaitSingleOrNull() }
                                    .getOrNull().orEmpty()
                                    .flatMap { mapGroupItems(it) }
                            }
                        }
                    }
                    channelJobs.forEach { job ->
                        addShortsItems(job.await(), requireShortHint = true)
                    }
                }
            }
            ShortsFeedFilter.LIVE -> {
                coroutineScope {
                    val liveObsDef = async(Dispatchers.IO) {
                        runCatching { content.liveObserve.awaitAllEmissions().flatten() }
                            .getOrDefault(emptyList())
                            .flatMap { mapGroupItems(it) }
                    }
                    val searchLiveDef = async(Dispatchers.IO) {
                        runCatching { content.getSearchObserve("live stream shorts india").awaitSingleOrNull() }
                            .getOrNull().orEmpty().flatMap { mapGroupItems(it) }
                    }
                    addShortsItems(liveObsDef.await(), requireShortHint = false)
                    addShortsItems(searchLiveDef.await(), requireShortHint = false)
                }
                return collected.map { it.copy(isLive = true, isShorts = true) }
            }
            ShortsFeedFilter.TRENDING -> {
                val hero = loadShortsTrendsSections(pageOffset = 0).flatMap { it.shorts }
                addShortsItems(hero, requireShortHint = true)
            }
        }
        Log.d("UTubeShorts", "loadFilteredShorts filter=$filter items=${collected.size}")
        return collected
    }

    suspend fun loadMoreShortsFallback(batchIndex: Int): List<VideoCardItem> {
        // Prioritize user-specific signals: watched history creators, subscribed channels, and search history.
        val s = prefs.state.value
        val personalSignals = LinkedHashSet<String>()

        s.watchHistoryVideos
            .asSequence()
            .filter { !isKidsCartoonNoise(it.title, it.author) && !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
            .take(12)
            .forEach { v ->
                v.author?.trim()?.takeIf { it.length >= 2 }?.let { personalSignals.add("$it shorts") }
            }

        val subChannelNames = runCatching { loadSubscribedChannels() }.getOrDefault(emptyList())
            .mapNotNull { it.title.takeIf { t -> t.isNotBlank() } }
            .take(14)
        subChannelNames.forEach { personalSignals.add("$it shorts") }

        s.searchHistory.take(6).forEach { q ->
            if (q.isNotBlank()) personalSignals.add("$q shorts")
        }

        val queries = if (personalSignals.isNotEmpty()) {
            personalSignals.toList()
        } else {
            listOf(
                "trending viral shorts",
                "popular music shorts",
                "latest tech review shorts",
                "funny comedy shorts",
                "gaming highlights shorts",
                "sports highlights shorts"
            )
        }
        val q = queries[batchIndex.mod(queries.size)]
        val groups = runCatching { content.getSearchObserve(q).awaitSingleOrNull() }.getOrNull().orEmpty()
        return groups.flatMap { mapGroupItems(it) }
            .filter {
                val vid = it.videoId
                !vid.isNullOrBlank() &&
                    !s.hiddenVideoIds.contains(vid) &&
                    !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                    !isKidsCartoonNoise(it.title, it.author) &&
                    (it.isShorts || it.durationMs in 1L..185_000L || it.title.contains("#shorts", ignoreCase = true))
            }
            .map { it.copy(isShorts = true, raw = null) }
            .distinctBy { it.videoId }
    }

    suspend fun loadSubscriptions(): Pair<List<VideoCardItem>, MediaGroup?> {
        val first = runCatching { content.subscriptionsObserve.awaitSingleOrNull() }.getOrNull()
            ?: return emptyList<VideoCardItem>() to null
        val collected = mutableListOf<VideoCardItem>()
        collected.addAll(mapGroupItems(first).map { it.withoutRaw() })
        var cursor: MediaGroup? = first
        var extraPages = 0
        while (cursor?.nextPageKey != null && extraPages < 2) {
            val next = runCatching { content.continueGroupObserve(cursor!!).awaitSingleOrNull() }.getOrNull() ?: break
            val nextItems = mapGroupItems(next).map { it.withoutRaw() }
            if (nextItems.isEmpty()) break
            collected.addAll(nextItems)
            cursor = next
            extraPages++
        }
        return collected.distinctBy { it.videoId ?: it.id } to cursor
    }

    suspend fun loadSubscribedChannels(): List<VideoCardItem> {
        ensureAuthReady()
        val byNew = collectAllPages(runCatching { content.subscribedChannelsByNewContentObserve.awaitSingleOrNull() }.getOrNull(), maxPages = 15)
        val byName = collectAllPages(runCatching { content.subscribedChannelsByNameObserve.awaitSingleOrNull() }.getOrNull(), maxPages = 15)
        val defaultList = collectAllPages(runCatching { content.subscribedChannelsObserve.awaitSingleOrNull() }.getOrNull(), maxPages = 15)
        val webGuide = runCatching { fetchAllGuideSubscriptions() }.getOrDefault(emptyList())
        val merged = (byNew + webGuide + byName + defaultList)
            .map { it.withoutRaw() }
            .distinctBy { it.channelId?.takeIf { cid -> cid.isNotBlank() } ?: it.title.lowercase() }
        Log.d(
            "UTubeSubs",
            "byNew=${byNew.size} byName=${byName.size} def=${defaultList.size} guide=${webGuide.size} merged=${merged.size} signed=${signIn.isSigned}"
        )
        return merged
    }

    private suspend fun collectAllPages(initial: MediaGroup?, maxPages: Int = 8): List<VideoCardItem> {
        if (initial == null) return emptyList()
        val list = mutableListOf<VideoCardItem>()
        list.addAll(mapGroupItems(initial))
        var cursor: MediaGroup? = initial
        var page = 0
        while (cursor?.nextPageKey != null && page < maxPages) {
            val next = runCatching { content.continueGroupObserve(cursor!!).awaitSingleOrNull() }.getOrNull() ?: break
            val nextItems = mapGroupItems(next)
            if (nextItems.isEmpty()) break
            list.addAll(nextItems)
            cursor = next
            page++
        }
        return list
    }

    private fun getAuthHeaderAndPageId(): Pair<String, String?>? {
        val acc = (signIn.selectedAccount ?: signIn.accounts?.firstOrNull { it.isSelected }) as? YouTubeAccount
        if (acc == null) {
            Log.d("UTubeSubs", "No selected YouTubeAccount (isSigned=${signIn.isSigned})")
            return null
        }
        val refresh = acc.refreshToken?.takeIf { it.isNotBlank() }
        if (refresh == null) {
            Log.d("UTubeSubs", "Missing refreshToken for ${acc.name}")
            return null
        }
        val now = System.currentTimeMillis()
        val cached = cachedAccessTokenHeader
        if (cached != null && now < cachedAccessTokenExpiryMs) {
            return cached to acc.pageIdToken?.takeIf { it.isNotBlank() }
        }
        val token = runCatching { AuthService.instance().updateAccessToken(refresh) }.getOrNull()
        val access = token?.accessToken?.takeIf { it.isNotBlank() }
        if (access == null) {
            Log.d("UTubeSubs", "updateAccessToken returned null for ${acc.name}")
            return null
        }
        val type = token.tokenType?.takeIf { it.isNotBlank() } ?: "Bearer"
        val header = "$type $access"
        cachedAccessTokenHeader = header
        cachedAccessTokenExpiryMs = now + 40 * 60 * 1000L
        return header to acc.pageIdToken?.takeIf { it.isNotBlank() }
    }

    private fun fetchAllGuideSubscriptions(): List<VideoCardItem> {
        val auth = getAuthHeaderAndPageId() ?: return emptyList()
        val collected = mutableListOf<VideoCardItem>()
        val seenIds = mutableSetOf<String>()

        fun addChannelItem(browseId: String, title: String, thumbRaw: String?) {
            if (!browseId.startsWith("UC") || title.isBlank()) return
            if (!seenIds.add(browseId)) return
            val thumb = thumbRaw?.let { if (it.startsWith("//")) "https:$it" else it }
            collected.add(
                VideoCardItem(
                    id = "guide_$browseId",
                    videoId = null,
                    title = title,
                    subtitle = "",
                    author = title,
                    channelId = browseId,
                    channelUrl = null,
                    thumbnailUrl = thumb,
                    durationText = null,
                    durationMs = 0L,
                    percentWatched = 0,
                    isLive = false,
                    isUpcoming = false,
                    isShorts = false,
                    isChannel = true,
                    isPlaylist = false,
                    playlistId = null,
                    playlistIndex = 0,
                    clickTrackingParams = null,
                    reloadPageKey = null,
                    params = null,
                    raw = null
                )
            )
        }

        fun walkJsonForChannels(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val guideEntry = node.optJSONObject("guideEntryRenderer")
                    if (guideEntry != null) {
                        val browseId = guideEntry.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                        val titleObj = guideEntry.optJSONObject("formattedTitle")
                        val title = titleObj?.optString("simpleText")?.takeIf { it.isNotBlank() }
                            ?: titleObj?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                        val thumbs = guideEntry.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                        val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
                        addChannelItem(browseId, title, thumb)
                    }
                    val channelRenderer = node.optJSONObject("gridChannelRenderer")
                        ?: node.optJSONObject("channelRenderer")
                        ?: node.optJSONObject("compactChannelRenderer")
                        ?: node.optJSONObject("pivotChannelRenderer")
                    if (channelRenderer != null) {
                        val browseId = channelRenderer.optString("channelId").takeIf { it.isNotBlank() }
                            ?: channelRenderer.optJSONObject("navigationEndpoint")
                                ?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                        val titleObj = channelRenderer.optJSONObject("title")
                            ?: channelRenderer.optJSONObject("displayName")
                        val title = titleObj?.optString("simpleText")?.takeIf { it.isNotBlank() }
                            ?: titleObj?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                        val thumbs = channelRenderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                        val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
                        addChannelItem(browseId, title, thumb)
                    }
                    val tileRenderer = node.optJSONObject("tileRenderer")
                    if (tileRenderer != null) {
                        val browseId = tileRenderer.optJSONObject("onSelectCommand")
                            ?.optJSONObject("browseEndpoint")?.optString("browseId")
                            ?: tileRenderer.optJSONObject("navigationEndpoint")
                                ?.optJSONObject("browseEndpoint")?.optString("browseId")
                            ?: ""
                        if (browseId.startsWith("UC")) {
                            val title = extractText(
                                tileRenderer.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")?.opt("title")
                            ).orEmpty()
                            val thumbs = tileRenderer.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
                                ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                            val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
                            addChannelItem(browseId, title, thumb)
                        }
                    }
                    // Catch generic renderer entries pointing to browseId UC... when inside guide/FEchannels
                    val genericEp = node.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                        ?: node.optJSONObject("onSelectCommand")?.optJSONObject("browseEndpoint")
                    val genericCid = genericEp?.optString("browseId").orEmpty()
                    if (genericCid.startsWith("UC")) {
                        val candidateTitle = extractText(node.opt("formattedTitle"))
                            ?: extractText(node.opt("title"))
                            ?: extractText(node.opt("displayName"))
                            ?: extractText(node.opt("accessibility")?.let { (it as? JSONObject)?.optJSONObject("accessibilityData")?.opt("label") })
                            ?: ""
                        if (candidateTitle.isNotBlank() && node.has("thumbnail")) {
                            val thumbs = node.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                            val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
                            addChannelItem(genericCid, candidateTitle, thumb)
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        walkJsonForChannels(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walkJsonForChannels(node.opt(i))
                    }
                }
            }
        }

        val mediaType = MediaType.parse("application/json; charset=utf-8")
        fun postInnertube(url: String, clientName: String, clientVer: String, referer: String, extraJson: String): JSONObject? {
            val bodyJson = """{"context":{"client":{"clientName":"$clientName","clientVersion":"$clientVer"}},$extraJson}"""
                .replace(",}", "}")
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Authorization", auth.first)
                .header("Content-Type", "application/json")
                .header("Referer", referer)
                .header("Origin", "https://www.youtube.com")
                .post(RequestBody.create(mediaType, bodyJson))
            auth.second?.let { pageId -> reqBuilder.header("X-Goog-PageId", pageId) }
            return runCatching {
                OkHttpManager.instance().client.newCall(reqBuilder.build()).execute().use { resp ->
                    Log.d("UTubeSubs", "$url ($clientName) -> HTTP ${resp.code()}")
                    if (!resp.isSuccessful) return@use null
                    val str = resp.body()?.string() ?: return@use null
                    JSONObject(str)
                }
            }.getOrNull()
        }

        // 1. TVHTML5 guide endpoint (WEB rejects TV OAuth with HTTP 400)
        val guideJson = postInnertube(
            "https://www.youtube.com/youtubei/v1/guide?prettyPrint=false",
            "TVHTML5", "7.20250101.00.00", "https://www.youtube.com/tv", ""
        )
        guideJson?.let { walkJsonForChannels(it) }

        // 2. Paginated TVHTML5 FEchannels browse endpoint (all subscribed channels list, up to 30 pages)
        var nextCont: String? = null
        var firstFe = true
        var pageCount = 0
        while ((firstFe || nextCont != null) && pageCount < 30) {
            firstFe = false
            val extra = if (nextCont != null) {
                """"continuation":"$nextCont""""
            } else {
                """"browseId":"FEchannels""""
            }
            val json = postInnertube(
                "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                "TVHTML5", "7.20250101.00.00", "https://www.youtube.com/tv", extra
            ) ?: break
            walkJsonForChannels(json)
            nextCont = findNextContinuationToken(json)
            pageCount++
        }
        Log.d(
            "UTubeSubs",
            "Total parsed channels from TVHTML5 Guide + FEchannels: ${collected.size} pages=$pageCount guideKeys=${guideJson?.keys()?.asSequence()?.toList()}"
        )
        return collected
    }

    private fun findNextContinuationToken(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val nextCont = node.optJSONObject("nextContinuationData")?.optString("continuation")
                if (!nextCont.isNullOrBlank()) return nextCont
                val contCmd = node.optJSONObject("continuationCommand")?.optString("token")
                if (!contCmd.isNullOrBlank()) return contCmd
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findNextContinuationToken(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findNextContinuationToken(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun markShortsFlagIfInferred(item: VideoCardItem): VideoCardItem {
        if (item.isShorts) return item
        val inferred = item.durationText.equals("SHORTS", ignoreCase = true) ||
            item.thumbnailUrl?.contains("oardefault", ignoreCase = true) == true ||
            item.thumbnailUrl?.contains("/frame0.jpg", ignoreCase = true) == true ||
            item.title.contains("#shorts", ignoreCase = true)
        return if (inferred) item.copy(isShorts = true) else item
    }

    private fun parseTvHistorySections(json: JSONObject): List<FeedShelf> {
        val sections = mutableListOf<FeedShelf>()
        val seenIds = mutableSetOf<String>()
        fun walkShelves(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val shelf = node.optJSONObject("shelfRenderer")
                    if (shelf != null) {
                        val headerTitle = extractText(shelf.opt("title"))?.trim().orEmpty().ifBlank { "Recent" }
                        val items = mutableListOf<VideoCardItem>()
                        walkBrowseVideosInOrder(shelf, items, seenIds)
                        val normalized = items.map { markShortsFlagIfInferred(it) }
                        if (normalized.isNotEmpty()) {
                            sections.add(FeedShelf(headerTitle, normalized, null))
                        }
                        return
                    }
                    val itemSec = node.optJSONObject("itemSectionRenderer")
                    if (itemSec != null) {
                        val headerTitle = extractText(
                            itemSec.optJSONObject("header")?.optJSONObject("itemSectionHeaderRenderer")?.opt("title")
                        )?.trim().orEmpty()
                        val items = mutableListOf<VideoCardItem>()
                        walkBrowseVideosInOrder(itemSec, items, seenIds)
                        val normalized = items.map { markShortsFlagIfInferred(it) }
                        if (normalized.isNotEmpty() && headerTitle.isNotBlank()) {
                            sections.add(FeedShelf(headerTitle, normalized, null))
                            return
                        }
                    }
                    val gridRen = node.optJSONObject("gridRenderer")
                    if (gridRen != null) {
                        val headerTitle = extractText(
                            gridRen.optJSONObject("header")?.optJSONObject("gridHeaderRenderer")?.opt("title")
                        )?.trim().orEmpty()
                        if (headerTitle.isNotBlank()) {
                            val items = mutableListOf<VideoCardItem>()
                            walkBrowseVideosInOrder(gridRen, items, seenIds)
                            val normalized = items.map { markShortsFlagIfInferred(it) }
                            if (normalized.isNotEmpty()) {
                                sections.add(FeedShelf(headerTitle, normalized, null))
                                return
                            }
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) walkShelves(node.opt(keys.next()))
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walkShelves(node.opt(i))
                }
            }
        }
        walkShelves(json)
        if (sections.isEmpty()) {
            val flat = mutableListOf<VideoCardItem>()
            walkBrowseVideosInOrder(json, flat, seenIds)
            val norm = flat.map { markShortsFlagIfInferred(it) }
            if (norm.isNotEmpty()) sections.add(FeedShelf("History", norm, null))
        }
        return sections
    }

    private fun mergeHistorySections(base: MutableList<FeedShelf>, incoming: List<FeedShelf>) {
        val globalSeen = base.flatMap { s -> s.items.mapNotNull { it.videoId ?: it.id } }.toMutableSet()
        for (sec in incoming) {
            val uniqueItems = sec.items.filter { v -> globalSeen.add(v.videoId ?: v.id) }
            if (uniqueItems.isEmpty()) continue
            val existingIdx = base.indexOfFirst { it.title.equals(sec.title, ignoreCase = true) }
            if (existingIdx >= 0) {
                base[existingIdx] = base[existingIdx].copy(items = base[existingIdx].items + uniqueItems)
            } else {
                base.add(sec.copy(items = uniqueItems))
            }
        }
    }

    suspend fun loadHistory(): HistoryFeedPage {
        ensureAuthReady()
        val group = runCatching { content.historyObserve.awaitSingleOrNull() }.getOrNull()
        val remoteItems = mapGroupItems(group).map { markShortsFlagIfInferred(it.withoutRaw()) }

        val sections = mutableListOf<FeedShelf>()
        var tvCont: String? = null
        if (signIn.isSigned) {
            var currentExtra = """"browseId":"FEhistory""""
            var pageIdx = 0
            while (pageIdx < 6) {
                val (httpCode, json) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                    clientName = "TVHTML5",
                    clientVer = "7.20250101.00.00",
                    referer = "https://www.youtube.com/tv",
                    extraJson = currentExtra,
                    useAuthIfSigned = true
                )
                if (json == null) {
                    Log.d("UTubeHistory", "FEhistory page=$pageIdx http=$httpCode null")
                    break
                }
                val pageSections = parseTvHistorySections(json)
                Log.d("UTubeHistory", "FEhistory page=$pageIdx http=$httpCode rawSecs=${pageSections.map { "${it.title}:${it.items.size}" }}")
                mergeHistorySections(sections, pageSections)
                tvCont = findNextContinuationToken(json)
                pageIdx++
                val totalSoFar = sections.sumOf { it.items.size }
                if (tvCont.isNullOrBlank() || (sections.size >= 3 && totalSoFar >= 80)) break
                currentExtra = """"continuation":"$tvCont""""
            }
        }

        val serverFlat = (sections.flatMap { it.items } + remoteItems)
            .filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
            .distinctBy { it.videoId ?: it.id }
        val serverById = serverFlat.associateBy { it.videoId }
        val localItems = prefs.state.value.watchHistoryVideos
            .map { markShortsFlagIfInferred(it) }
            .filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
        // Only prepend items watched in the current session (<10 min) not yet synced to FEhistory; never push days-old local items above Official Today!
        val brandNewLocal = if (serverFlat.isNotEmpty() && signIn.isSigned) {
            localItems.filter { local ->
                val vid = local.videoId
                vid != null && prefs.isRecentlyWatchedLocally(vid) && !serverById.containsKey(vid)
            }
        } else emptyList()
        if (brandNewLocal.isNotEmpty()) {
            val todayIdx = sections.indexOfFirst { it.title.equals("Today", ignoreCase = true) }
            if (todayIdx >= 0) {
                sections[todayIdx] = sections[todayIdx].copy(
                    items = (brandNewLocal + sections[todayIdx].items).distinctBy { it.videoId ?: it.id }
                )
            } else {
                sections.add(0, FeedShelf("Today", brandNewLocal, null))
            }
        }
        if (sections.isEmpty() && serverFlat.isNotEmpty()) {
            sections.add(FeedShelf("Today", serverFlat, null))
        } else if (sections.isEmpty() && localItems.isNotEmpty()) {
            sections.add(FeedShelf("Today", localItems, null))
        }
        val mergedFlat = if (serverFlat.isNotEmpty()) {
            (brandNewLocal + serverFlat).distinctBy { it.videoId ?: it.id }
        } else {
            localItems
        }
        Log.d(
            "UTubeHistory",
            "loadHistory sections=${sections.map { "${it.title}:${it.items.size}" }} total=${mergedFlat.size} shorts=${mergedFlat.count { it.isShorts }} hasCont=${!tvCont.isNullOrBlank() || group?.nextPageKey != null}"
        )
        return HistoryFeedPage(
            items = mergedFlat,
            legacyGroup = group,
            tvContinuationToken = tvCont,
            sections = sections
        )
    }

    suspend fun loadMoreHistory(legacyGroup: MediaGroup?, tvCont: String?): HistoryFeedPage {
        ensureAuthReady()
        if (!tvCont.isNullOrBlank()) {
            val (httpCode, json) = postInnertubeRaw(
                url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                clientName = "TVHTML5",
                clientVer = "7.20250101.00.00",
                referer = "https://www.youtube.com/tv",
                extraJson = """"continuation":"$tvCont"""",
                useAuthIfSigned = signIn.isSigned
            )
            if (json != null) {
                val secs = parseTvHistorySections(json)
                val nextCont = findNextContinuationToken(json)
                val flat = secs.flatMap { it.items }
                Log.d("UTubeHistory", "loadMoreHistory TVHTML5 http=$httpCode secs=${secs.size} items=${flat.size} hasNext=${!nextCont.isNullOrBlank()}")
                if (flat.isNotEmpty()) {
                    return HistoryFeedPage(flat, legacyGroup, nextCont, secs)
                }
            }
        }
        if (legacyGroup?.nextPageKey != null) {
            val (more, next) = continueGroup(legacyGroup)
            val norm = more.map { markShortsFlagIfInferred(it.withoutRaw()) }
            if (norm.isNotEmpty()) {
                return HistoryFeedPage(norm, next, null, listOf(FeedShelf("Earlier", norm, null)))
            }
        }
        return HistoryFeedPage(emptyList(), null, null, emptyList())
    }

    suspend fun resolveOwnChannelInfo(): Pair<String?, String?> {
        if (cachedOwnChannelId != null) return cachedOwnChannelId to cachedOwnHandle
        ensureAuthReady()
        if (!signIn.isSigned) return null to null

        fun findChannelAndHandle(node: Any?): Pair<String?, String?> {
            var foundId: String? = null
            var foundHandle: String? = null
            fun walk(n: Any?) {
                when (n) {
                    is JSONObject -> {
                        val ep = n.optJSONObject("browseEndpoint")
                        val bid = ep?.optString("browseId").orEmpty()
                        if (foundId == null && bid.startsWith("UC")) {
                            foundId = bid
                        }
                        val canUrl = ep?.optString("canonicalBaseUrl").orEmpty()
                        if (foundHandle == null && canUrl.startsWith("/@")) {
                            foundHandle = canUrl.removePrefix("/")
                        }
                        val handleText = extractText(n.opt("channelHandle"))
                            ?: extractText(n.opt("handle"))
                        if (foundHandle == null && !handleText.isNullOrBlank() && handleText.startsWith("@")) {
                            foundHandle = handleText
                        }
                        val keys = n.keys()
                        while (keys.hasNext()) walk(n.opt(keys.next()))
                    }
                    is JSONArray -> {
                        for (i in 0 until n.length()) walk(n.opt(i))
                    }
                }
            }
            walk(node)
            return foundId to foundHandle
        }

        // 1. Try TVHTML5 account_menu (contains user's own @handle and UC channel link)
        val (_, menuJson) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/account/account_menu?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = "",
            useAuthIfSigned = true
        )
        val (mId, mHandle) = findChannelAndHandle(menuJson)
        if (mId != null) cachedOwnChannelId = mId
        if (mHandle != null) cachedOwnHandle = mHandle

        // 2. Try TVHTML5 FEmy_videos (strictly contains authenticated user's own uploaded videos)
        for (browseId in listOf("FEmy_videos")) {
            if (cachedOwnChannelId != null) break
            val (_, myJson) = postInnertubeRaw(
                url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                clientName = "TVHTML5",
                clientVer = "7.20250101.00.00",
                referer = "https://www.youtube.com/tv",
                extraJson = """"browseId":"$browseId"""",
                useAuthIfSigned = true
            )
            if (myJson != null) {
                val (bId, bHandle) = findChannelAndHandle(myJson)
                if (bId != null) cachedOwnChannelId = bId
                if (cachedOwnHandle == null && bHandle != null) cachedOwnHandle = bHandle
                if (cachedOwnChannelId == null) {
                    val vids = mutableListOf<VideoCardItem>()
                    walkBrowseVideosInOrder(myJson, vids, mutableSetOf())
                    val firstVid = vids.firstOrNull()?.videoId
                    if (firstVid != null) {
                        val meta = runCatching { mediaItem.getMetadataObserve(firstVid).awaitSingleOrNull() }.getOrNull()
                        if (meta?.channelId?.startsWith("UC") == true) {
                            cachedOwnChannelId = meta.channelId
                        }
                    }
                }
            }
        }
        val ownId = cachedOwnChannelId
        if (ownId != null && cachedOwnHandle == null) {
            val (_, chMetaJson) = postInnertubeRaw(
                url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                clientName = "WEB",
                clientVer = "2.20250101.00.00",
                referer = "https://www.youtube.com/channel/$ownId",
                extraJson = """"browseId":"$ownId"""",
                useAuthIfSigned = false
            )
            if (chMetaJson != null) {
                val vanity = chMetaJson.optJSONObject("metadata")
                    ?.optJSONObject("channelMetadataRenderer")
                    ?.optString("vanityChannelUrl").orEmpty()
                val idx = vanity.indexOf("/@")
                if (idx >= 0) {
                    cachedOwnHandle = vanity.substring(idx + 1)
                } else {
                    val (_, foundH) = findChannelAndHandle(chMetaJson)
                    if (foundH != null) cachedOwnHandle = foundH
                }
            }
        }
        Log.d("UTubeAuth", "resolveOwnChannelInfo id=$cachedOwnChannelId handle=$cachedOwnHandle")
        return cachedOwnChannelId to cachedOwnHandle
    }

    suspend fun loadPlaylists(): List<FeedShelf> {
        val rows = runCatching { content.playlistRowsObserve.awaitSingleOrNull() }.getOrNull().orEmpty()
        if (rows.isNotEmpty()) {
            return rows.mapNotNull { g ->
                val items = mapGroupItems(g)
                if (items.isEmpty()) null else FeedShelf(g.title ?: "Playlist", items, g)
            }
        }
        val single = runCatching { content.playlistsObserve.awaitSingleOrNull() }.getOrNull() ?: return emptyList()
        val items = mapGroupItems(single)
        return if (items.isEmpty()) emptyList() else listOf(FeedShelf(single.title ?: "Playlists", items, single))
    }

    suspend fun loadGroupByItem(item: MediaItem): Pair<List<VideoCardItem>, MediaGroup?> {
        val group = content.getGroupObserve(item).awaitSingleOrNull() ?: return emptyList<VideoCardItem>() to null
        return mapGroupItems(group) to group
    }

    private fun walkSearchResultsInOrder(node: Any?, out: MutableList<VideoCardItem>, seenIds: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("channelRenderer")?.let { ch ->
                    val cid = ch.optString("channelId").takeIf { it.startsWith("UC") }
                    val title = extractText(ch.opt("title"))
                    if (cid != null && !title.isNullOrBlank() && seenIds.add("ch_$cid")) {
                        val subText = listOfNotNull(
                            extractText(ch.opt("subscriberCountText")),
                            extractText(ch.opt("videoCountText"))
                        ).joinToString(" • ")
                        val thumbs = ch.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                        val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")
                            ?.let { if (it.startsWith("//")) "https:$it" else it }
                        out.add(
                            VideoCardItem(
                                id = "ch_$cid",
                                videoId = null,
                                title = title,
                                subtitle = subText,
                                author = title,
                                channelId = cid,
                                channelUrl = null,
                                thumbnailUrl = thumb,
                                durationText = null,
                                durationMs = 0L,
                                percentWatched = 0,
                                isLive = false,
                                isUpcoming = false,
                                isShorts = false,
                                isChannel = true,
                                isPlaylist = false,
                                playlistId = null,
                                playlistIndex = 0,
                                clickTrackingParams = null,
                                reloadPageKey = null,
                                params = null,
                                raw = null
                            )
                        )
                    }
                }
                for (key in listOf("videoRenderer", "compactVideoRenderer", "gridVideoRenderer")) {
                    val vObj = node.optJSONObject(key)
                    if (vObj != null) {
                        val mapped = parseRendererVideo(vObj)?.let { markShortsFlagIfInferred(it) }
                        if (mapped?.videoId != null && seenIds.add(mapped.videoId) && !isBlockedAdOrSponsored(mapped.author, mapped.title, null, mapped.channelId)) {
                            out.add(mapped)
                        }
                    }
                }
                node.optJSONObject("reelItemRenderer")?.let { rObj ->
                    val mapped = parseShortsLockupOrReel(rObj, isLockup = false)
                    if (mapped?.videoId != null && seenIds.add(mapped.videoId)) out.add(mapped.copy(isShorts = true))
                }
                node.optJSONObject("shortsLockupViewModel")?.let { sObj ->
                    val mapped = parseShortsLockupOrReel(sObj, isLockup = true)
                    if (mapped?.videoId != null && seenIds.add(mapped.videoId)) out.add(mapped.copy(isShorts = true))
                }
                val keys = node.keys()
                while (keys.hasNext()) walkSearchResultsInOrder(node.opt(keys.next()), out, seenIds)
            }
            is JSONArray -> {
                for (i in 0 until node.length()) walkSearchResultsInOrder(node.opt(i), out, seenIds)
            }
        }
    }

    suspend fun search(query: String, options: Int = 0): Triple<List<VideoCardItem>, MediaGroup?, String?> {
        // 1. Prefer native WEB search when default options are active (accurately flags Shorts reels, Channels, Videos)
        var nativeCont: String? = null
        val nativeItems = mutableListOf<VideoCardItem>()
        if (options == 0) {
            val (code, json) = postInnertubeRaw(
                url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
                clientName = "WEB",
                clientVer = "2.20250101.00.00",
                referer = "https://www.youtube.com/",
                extraJson = """"query":${JSONObject.quote(query)}""",
                useAuthIfSigned = false
            )
            if (json != null) {
                walkSearchResultsInOrder(json, nativeItems, mutableSetOf())
                nativeCont = findNextContinuationToken(json)
                Log.d("UTubeSearch", "WEB search q='$query' http=$code total=${nativeItems.size} shorts=${nativeItems.count { it.isShorts }} hasCont=${!nativeCont.isNullOrBlank()}")
            }
        }
        if (nativeItems.isNotEmpty()) {
            return Triple(nativeItems, null, nativeCont)
        }
        val groups = if (options == 0) {
            content.getSearchObserve(query).awaitSingleOrNull().orEmpty()
        } else {
            content.getSearchObserve(query, options).awaitSingleOrNull().orEmpty()
        }
        val first = groups.firstOrNull()
        val items = groups.flatMap { mapGroupItems(it) }.map { markShortsFlagIfInferred(it) }
        return Triple(items, first, null)
    }

    suspend fun continueWebSearch(continuationToken: String): Pair<List<VideoCardItem>, String?> {
        val (code, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            clientName = "WEB",
            clientVer = "2.20250101.00.00",
            referer = "https://www.youtube.com/",
            extraJson = """"continuation":${JSONObject.quote(continuationToken)}""",
            useAuthIfSigned = false
        )
        if (json == null) return emptyList<VideoCardItem>() to null
        val items = mutableListOf<VideoCardItem>()
        walkSearchResultsInOrder(json, items, mutableSetOf())
        val next = findNextContinuationToken(json)
        Log.d("UTubeSearch", "WEB search cont http=$code items=${items.size} hasNext=${!next.isNullOrBlank()}")
        return items to next
    }

    suspend fun getSearchSuggestions(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        return content.getSearchTagsObserve(query).awaitSingleOrNull().orEmpty()
    }

    private fun extractSortChips(json: JSONObject?): List<ChannelSortChip> {
        if (json == null) return emptyList()
        val chips = mutableListOf<ChannelSortChip>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val chip = node.optJSONObject("chipCloudChipRenderer")
                    if (chip != null) {
                        val label = extractText(chip.opt("text"))
                        val token = chip.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("continuationCommand")?.optString("token")
                            ?.takeIf { it.isNotBlank() }
                        if (!label.isNullOrBlank()) {
                            chips.add(ChannelSortChip(label, token))
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) walk(node.opt(keys.next()))
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }
        walk(json)
        return chips.distinctBy { it.label }
    }

    private fun parseChannelTabContent(
        tabTitle: String,
        tabNode: JSONObject,
        fullJson: JSONObject? = null
    ): ChannelTabData {
        val isShortsTab = tabTitle.equals("Shorts", ignoreCase = true)
        val shelves = mutableListOf<FeedShelf>()
        val items = mutableListOf<VideoCardItem>()
        val seenIds = mutableSetOf<String>()

        fun extractShelves(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val shelfObj = node.optJSONObject("shelfRenderer")
                    if (shelfObj != null) {
                        val sTitle = extractText(shelfObj.opt("title")).orEmpty()
                        val sItems = mutableListOf<VideoCardItem>()
                        walkBrowseVideosInOrder(shelfObj, sItems, mutableSetOf())
                        if (sItems.isNotEmpty()) {
                            val norm = if (sTitle.contains("Short", ignoreCase = true) || isShortsTab) {
                                sItems.map { it.copy(isShorts = true) }
                            } else sItems
                            shelves.add(FeedShelf(sTitle, norm, null))
                        }
                    }
                    val reelShelf = node.optJSONObject("reelShelfRenderer")
                    if (reelShelf != null) {
                        val sTitle = extractText(reelShelf.opt("title")).orEmpty().ifBlank { "Shorts" }
                        val sItems = mutableListOf<VideoCardItem>()
                        walkBrowseVideosInOrder(reelShelf, sItems, mutableSetOf())
                        if (sItems.isNotEmpty()) {
                            shelves.add(FeedShelf(sTitle, sItems.map { it.copy(isShorts = true) }, null))
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) extractShelves(node.opt(keys.next()))
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) extractShelves(node.opt(i))
                }
            }
        }
        if (tabTitle.equals("Home", ignoreCase = true)) {
            extractShelves(tabNode)
        }
        walkBrowseVideosInOrder(tabNode, items, seenIds)
        val normalizedItems = if (isShortsTab) items.map { it.copy(isShorts = true) } else items
        val chips = extractSortChips(tabNode).ifEmpty { extractSortChips(fullJson) }
        val cont = findNextContinuationToken(tabNode)
        return ChannelTabData(
            title = tabTitle,
            params = tabNode.optJSONObject("endpoint")?.optJSONObject("browseEndpoint")?.optString("params")?.takeIf { it.isNotBlank() },
            items = normalizedItems,
            shelves = shelves,
            sortChips = chips,
            selectedSortLabel = chips.firstOrNull()?.label,
            continuationToken = cont,
            isLoaded = normalizedItems.isNotEmpty() || shelves.isNotEmpty()
        )
    }

    suspend fun loadOfficialChannelPage(channelId: String): ChannelProfilePage? {
        val (code, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "WEB",
            clientVer = "2.20250101.00.00",
            referer = "https://www.youtube.com/channel/$channelId",
            extraJson = """"browseId":"$channelId"""",
            useAuthIfSigned = false
        )
        if (json == null) {
            Log.d("UTubeChannel", "WEB channel browse $channelId -> http=$code null")
            return null
        }

        val chMeta = json.optJSONObject("metadata")?.optJSONObject("channelMetadataRenderer")
        val headerObj = json.optJSONObject("header")
        val phVm = headerObj?.optJSONObject("pageHeaderRenderer")?.optJSONObject("content")?.optJSONObject("pageHeaderViewModel")
        val c4 = headerObj?.optJSONObject("c4TabbedHeaderRenderer")

        val title = chMeta?.optString("title")?.takeIf { it.isNotBlank() }
            ?: extractText(phVm?.optJSONObject("title")?.optJSONObject("dynamicTextViewModel")?.opt("text"))
            ?: extractText(c4?.opt("title"))
            ?: "Channel"

        var handle: String? = null
        var subCount: String? = null
        var vidCount: String? = null
        val vanityUrl = chMeta?.optString("vanityChannelUrl").orEmpty()
        if (vanityUrl.contains("/@")) {
            handle = "@" + vanityUrl.substringAfter("/@").substringBefore("/")
        }
        val metaRows = phVm?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")?.optJSONArray("metadataRows")
        if (metaRows != null) {
            for (r in 0 until metaRows.length()) {
                val parts = metaRows.optJSONObject(r)?.optJSONArray("metadataParts") ?: continue
                for (p in 0 until parts.length()) {
                    val txt = extractText(parts.optJSONObject(p)?.opt("text")) ?: continue
                    when {
                        txt.startsWith("@") && handle == null -> handle = txt
                        txt.contains("subscriber", ignoreCase = true) && subCount == null -> subCount = txt
                        txt.contains("video", ignoreCase = true) && vidCount == null -> vidCount = txt
                    }
                }
            }
        }
        if (handle == null) handle = extractText(c4?.opt("channelHandleText"))
        if (subCount == null) subCount = extractText(c4?.opt("subscriberCountText"))
        if (vidCount == null) vidCount = extractText(c4?.opt("videosCountText"))

        val description = chMeta?.optString("description")?.takeIf { it.isNotBlank() }
            ?: extractText(phVm?.optJSONObject("description")?.optJSONObject("descriptionPreviewViewModel")?.opt("description"))

        val avatarSources = phVm?.optJSONObject("image")?.optJSONObject("decoratedAvatarViewModel")
            ?.optJSONObject("avatar")?.optJSONObject("avatarViewModel")?.optJSONObject("image")?.optJSONArray("sources")
            ?: chMeta?.optJSONObject("avatar")?.optJSONArray("thumbnails")
            ?: c4?.optJSONObject("avatar")?.optJSONArray("thumbnails")
        val avatarUrl = avatarSources?.optJSONObject((avatarSources.length() - 1).coerceAtLeast(0))?.optString("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }

        val bannerSources = phVm?.optJSONObject("banner")?.optJSONObject("imageBannerViewModel")
            ?.optJSONObject("image")?.optJSONArray("sources")
            ?: c4?.optJSONObject("banner")?.optJSONArray("thumbnails")
        val bannerUrl = bannerSources?.optJSONObject((bannerSources.length() - 1).coerceAtLeast(0))?.optString("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }

        val isVerified = json.toString().contains("CHECK_CIRCLE", ignoreCase = true) ||
            json.toString().contains("BADGE_STYLE_TYPE_VERIFIED", ignoreCase = true)

        val tabsArr = json.optJSONObject("contents")?.optJSONObject("twoColumnBrowseResultsRenderer")?.optJSONArray("tabs")
        val tabs = mutableListOf<ChannelTabData>()
        if (tabsArr != null) {
            for (i in 0 until tabsArr.length()) {
                val tr = tabsArr.optJSONObject(i)?.optJSONObject("tabRenderer") ?: continue
                val tTitle = tr.optString("title").trim()
                if (tTitle.isBlank()) continue // Skip search/empty icon tabs
                val isSelected = tr.optBoolean("selected", false)
                val tabData = if (isSelected && tr.has("content")) {
                    parseChannelTabContent(tTitle, tr, json)
                } else {
                    val p = tr.optJSONObject("endpoint")?.optJSONObject("browseEndpoint")?.optString("params")
                        ?.takeIf { it.isNotBlank() }
                    ChannelTabData(title = tTitle, params = p, isLoaded = false)
                }
                tabs.add(tabData)
            }
        }
        val isOwn = channelId == cachedOwnChannelId
        val hasShortsTab = tabs.any { it.title.equals("Shorts", ignoreCase = true) }
        val resolvedTabs = tabs.map { t ->
            if ((t.title.equals("Videos", ignoreCase = true) || t.title.equals("Home", ignoreCase = true)) && t.items.isEmpty()) {
                val tvItems = loadFallbackChannelVideos(channelId, isOwn, includeShorts = !hasShortsTab)
                if (tvItems.isNotEmpty() && (t.title.equals("Videos", ignoreCase = true) || isOwn)) {
                    val chips = t.sortChips.ifEmpty {
                        if (t.title.equals("Videos", ignoreCase = true)) defaultSortChips() else emptyList()
                    }
                    t.copy(
                        items = tvItems,
                        sortChips = chips,
                        selectedSortLabel = chips.firstOrNull()?.label,
                        isLoaded = true
                    )
                } else t
            } else t
        }
        Log.d(
            "UTubeChannel",
            "Loaded WEB channel $channelId title=$title handle=$handle tabs=${resolvedTabs.map { it.title }} items0=${resolvedTabs.firstOrNull { it.isLoaded }?.items?.size ?: 0}"
        )
        return ChannelProfilePage(
            channelId = channelId,
            title = title,
            handle = handle,
            subscriberCount = subCount,
            videoCount = vidCount,
            description = description,
            avatarUrl = avatarUrl,
            bannerUrl = bannerUrl,
            isVerified = isVerified,
            tabs = resolvedTabs
        )
    }

    private fun defaultSortChips(): List<ChannelSortChip> = listOf(
        ChannelSortChip("Latest", null),
        ChannelSortChip("Popular", null),
        ChannelSortChip("Oldest", null)
    )

    private suspend fun loadFallbackChannelVideos(
        channelId: String,
        isOwn: Boolean,
        includeShorts: Boolean
    ): List<VideoCardItem> {
        val merged = mutableListOf<VideoCardItem>()
        val seen = mutableSetOf<String>()
        if (isOwn) {
            val (myVids, _) = fetchTvBrowsePage("FEmy_videos", logTag = "UTubeChannel")
            for (v in myVids) {
                val id = v.videoId ?: continue
                if (seen.add(id)) merged.add(v)
            }
        }
        val legacy = loadChannel(channelId)
        for (shelf in legacy) {
            for (v in shelf.items) {
                val id = v.videoId ?: continue
                if (!includeShorts && v.isShorts) continue
                if (seen.add(id)) merged.add(v)
            }
        }
        return merged
    }

    private fun parseLockupViewModel(lockup: JSONObject): VideoCardItem? {
        val contentId = lockup.optString("contentId").takeIf { it.isNotBlank() } ?: return null
        val contentType = lockup.optString("contentType")
        val metaVm = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = extractText(metaVm?.opt("title")) ?: return null
        val rows = metaVm?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows")
        val partsList = mutableListOf<String>()
        if (rows != null) {
            for (i in 0 until rows.length()) {
                val parts = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
                for (j in 0 until parts.length()) {
                    val t = extractText(parts.optJSONObject(j)?.opt("text"))
                    if (!t.isNullOrBlank()) partsList.add(t)
                }
            }
        }
        val subtitle = partsList.joinToString(" • ")
        val cmd = lockup.optJSONObject("rendererContext")
            ?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
        val watchEp = cmd?.optJSONObject("watchEndpoint")
        val videoId = watchEp?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: if (!contentType.contains("PLAYLIST", ignoreCase = true) && contentId.length == 11) contentId else null
        val playlistId = watchEp?.optString("playlistId")?.takeIf { it.isNotBlank() }
            ?: if (contentType.contains("PLAYLIST", ignoreCase = true)) contentId else null
        if (videoId == null && playlistId == null) return null

        val contentImg = lockup.optJSONObject("contentImage")
        val thumbSources = contentImg?.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("image")?.optJSONArray("sources")
            ?: contentImg?.optJSONObject("collectionThumbnailViewModel")
                ?.optJSONObject("primaryThumbnail")
                ?.optJSONObject("thumbnailViewModel")
                ?.optJSONObject("image")?.optJSONArray("sources")
        val thumbUrl = thumbSources?.optJSONObject((thumbSources.length() - 1).coerceAtLeast(0))?.optString("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }
            ?: videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }

        val isLockupPlaylist = playlistId != null && (
            videoId == null ||
                contentType.contains("MIX", ignoreCase = true) ||
                contentType.contains("PLAYLIST", ignoreCase = true) ||
                playlistId.startsWith("PL") ||
                playlistId.startsWith("OLAK") ||
                title.startsWith("Mix ", ignoreCase = true) ||
                title.startsWith("Mix–", ignoreCase = true) ||
                title.startsWith("Mix-", ignoreCase = true)
            )
        return VideoCardItem(
            id = playlistId?.let { "pl_$it" } ?: "$videoId|||$title",
            videoId = videoId,
            title = title,
            subtitle = subtitle,
            author = partsList.firstOrNull(),
            channelId = null,
            channelUrl = null,
            thumbnailUrl = thumbUrl,
            durationText = null,
            durationMs = 0L,
            percentWatched = 0,
            isLive = false,
            isUpcoming = false,
            isShorts = false,
            isChannel = false,
            isPlaylist = isLockupPlaylist,
            playlistId = playlistId,
            playlistIndex = 0,
            clickTrackingParams = null,
            reloadPageKey = null,
            params = null,
            raw = null
        )
    }

    suspend fun loadOfficialChannelTab(channelId: String, tab: ChannelTabData): ChannelTabData {
        val params = tab.params
        val extra = if (!params.isNullOrBlank()) {
            """"browseId":"$channelId","params":"$params""""
        } else {
            """"browseId":"$channelId""""
        }
        val (code, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "WEB",
            clientVer = "2.20250101.00.00",
            referer = "https://www.youtube.com/channel/$channelId",
            extraJson = extra,
            useAuthIfSigned = false
        )
        if (json == null) {
            Log.d("UTubeChannel", "loadOfficialChannelTab ${tab.title} -> http=$code null")
            return tab.copy(isLoaded = true)
        }
        val tabsArr = json.optJSONObject("contents")?.optJSONObject("twoColumnBrowseResultsRenderer")?.optJSONArray("tabs")
        var selectedNode: JSONObject? = null
        if (tabsArr != null) {
            for (i in 0 until tabsArr.length()) {
                val tr = tabsArr.optJSONObject(i)?.optJSONObject("tabRenderer") ?: continue
                if (tr.optBoolean("selected", false) || tr.optString("title").equals(tab.title, ignoreCase = true)) {
                    if (tr.has("content")) {
                        selectedNode = tr
                        break
                    }
                }
            }
        }
        val parsed = parseChannelTabContent(tab.title, selectedNode ?: json, json)
        val isOwn = channelId == cachedOwnChannelId
        val fallbackItems = if (parsed.items.isEmpty() && (tab.title.equals("Videos", ignoreCase = true) || (isOwn && tab.title.equals("Home", ignoreCase = true)))) {
            loadFallbackChannelVideos(channelId, isOwn, includeShorts = true)
        } else emptyList()
        val finalItems = parsed.items.ifEmpty { fallbackItems }
        val finalChips = parsed.sortChips.ifEmpty {
            if (tab.title.equals("Videos", ignoreCase = true) && finalItems.isNotEmpty()) defaultSortChips() else emptyList()
        }
        Log.d("UTubeChannel", "loadOfficialChannelTab ${tab.title} items=${finalItems.size} chips=${finalChips.map { it.label }}")
        return parsed.copy(
            params = params ?: parsed.params,
            items = finalItems,
            sortChips = finalChips,
            selectedSortLabel = parsed.selectedSortLabel ?: finalChips.firstOrNull()?.label,
            isLoaded = true
        )
    }

    suspend fun loadOfficialChannelContinuation(
        continuationToken: String,
        isShortsTab: Boolean,
        replaceItems: Boolean = false,
        selectedSortLabel: String? = null
    ): Triple<List<VideoCardItem>, String?, Boolean> {
        val (code, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "WEB",
            clientVer = "2.20250101.00.00",
            referer = "https://www.youtube.com/",
            extraJson = """"continuation":"$continuationToken"""",
            useAuthIfSigned = false
        )
        if (json == null) {
            Log.d("UTubeChannel", "channel continuation -> http=$code null")
            return Triple(emptyList(), null, replaceItems)
        }
        val items = mutableListOf<VideoCardItem>()
        walkBrowseVideosInOrder(json, items, mutableSetOf())
        val finalItems = if (isShortsTab) items.map { it.copy(isShorts = true) } else items
        val next = findNextContinuationToken(json)
        return Triple(finalItems, next, replaceItems)
    }

    suspend fun loadChannel(channelId: String): List<FeedShelf> {
        val groups = runCatching { content.getChannelObserve(channelId).awaitAllEmissions().flatten() }
            .getOrDefault(emptyList())
        val shelves = groups.mapNotNull { g ->
            val items = mapGroupItems(g)
            if (items.isEmpty()) null else FeedShelf(g.title ?: "Videos", items, g)
        }
        if (shelves.isNotEmpty()) return shelves
        // Fallback when SmartTube TV channel tab returns null (e.g. Shorts-only channels)
        val (_, chJson) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = """"browseId":"$channelId"""",
            useAuthIfSigned = signIn.isSigned
        )
        val fallbackVideos = mutableListOf<VideoCardItem>()
        if (chJson != null) walkBrowseVideosInOrder(chJson, fallbackVideos, mutableSetOf())
        return if (fallbackVideos.isNotEmpty()) listOf(FeedShelf("Videos", fallbackVideos, null)) else emptyList()
    }

    suspend fun loadChannelSorting(channelId: String): List<FeedShelf> {
        val groups = runCatching { content.getChannelSortingOptionsObserve(channelId).awaitSingleOrNull() }.getOrNull().orEmpty()
        return groups.mapNotNull { g ->
            FeedShelf(g.title.orEmpty(), mapGroupItems(g), g)
        }
    }

    suspend fun searchChannel(channelId: String, query: String): FeedShelf? {
        val group = runCatching { content.getChannelSearchObserve(channelId, query).awaitSingleOrNull() }.getOrNull() ?: return null
        return FeedShelf("Search: $query", mapGroupItems(group), group)
    }

    suspend fun loadFormatInfo(item: VideoCardItem): MediaItemFormatInfo? {
        val vid = item.videoId
        if (!vid.isNullOrBlank()) {
            synchronized(formatCache) {
                formatCache.get(vid)
            }?.let { cached ->
                if (!cached.isUnplayable) return cached
            }
        }
        val fetched = runCatching {
            if (!item.clickTrackingParams.isNullOrBlank() && item.videoId != null) {
                mediaItem.getFormatInfoObserve(item.videoId, item.clickTrackingParams).awaitSingleOrNull()
            } else if (item.videoId != null) {
                mediaItem.getFormatInfoObserve(item.videoId).awaitSingleOrNull()
            } else {
                item.raw?.let { mediaItem.getFormatInfoObserve(it).awaitSingleOrNull() }
            }
        }.getOrNull() ?: item.videoId?.let { runCatching { mediaItem.getFormatInfoObserve(it).awaitSingleOrNull() }.getOrNull() }

        if (fetched != null && !fetched.isUnplayable && !vid.isNullOrBlank()) {
            synchronized(formatCache) {
                formatCache.put(vid, fetched)
            }
        }
        return fetched
    }

    suspend fun prefetchFormatInfo(item: VideoCardItem) {
        val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return
        synchronized(formatCache) {
            if (formatCache.get(vid) != null) return
        }
        if (!prefetchInFlight.add(vid)) return
        try {
            loadFormatInfo(item)
        } finally {
            prefetchInFlight.remove(vid)
        }
    }

    fun clearFormatCache() {
        synchronized(formatCache) {
            formatCache.evictAll()
        }
    }

    suspend fun loadVideoEnrichment(
        videoId: String,
        rawItem: MediaItem?,
        includeHeavyDetails: Boolean = true,
        musicOnlySuggestions: Boolean = false
    ): Triple<VideoDetailsUi?, List<SponsorSegmentUi>, DislikeData?> {
        val meta: MediaItemMetadata? = runCatching {
            if (rawItem != null) mediaItem.getMetadataObserve(rawItem).awaitSingleOrNull()
            else mediaItem.getMetadataObserve(videoId).awaitSingleOrNull()
        }.getOrNull()

        val sb: List<SponsorSegmentUi> = if (includeHeavyDetails && prefs.state.value.sponsorBlockEnabled) {
            runCatching {
                val cats = prefs.activeSponsorCategories()
                val segs: List<SponsorSegment> = if (cats.isEmpty()) {
                    mediaItem.getSponsorSegmentsObserve(videoId).awaitSingleOrNull().orEmpty()
                } else {
                    mediaItem.getSponsorSegmentsObserve(videoId, cats).awaitSingleOrNull().orEmpty()
                }
                segs.map { SponsorSegmentUi.from(it) }
            }.getOrDefault(emptyList())
        } else emptyList()

        val dislike: DislikeData? = if (prefs.state.value.returnYouTubeDislikeEnabled) {
            runCatching { mediaItem.getDislikeDataObserve(videoId).awaitSingleOrNull() }.getOrNull()
        } else null

        val deArrow: DeArrowData? = if (includeHeavyDetails && prefs.state.value.deArrowEnabled) {
            runCatching { mediaItem.getDeArrowDataObserve(videoId).awaitSingleOrNull() }.getOrNull()
        } else null

        val details = meta?.let { m ->
            val rawSuggestions = if (includeHeavyDetails) {
                m.suggestions.orEmpty()
                    .flatMap { g -> mapGroupItems(g) }
                    .distinctBy { it.videoId ?: it.id }
                    .map { it.withoutRaw() }
            } else {
                emptyList()
            }
            val suggestions = if (musicOnlySuggestions) {
                rawSuggestions.filter { isLikelyMusicItem(it) }
            } else {
                rawSuggestions
            }
            val cleanedDesc = m.description?.takeIf {
                it.isNotBlank() && !it.contains("description isn't available", ignoreCase = true)
            }
            val resolvedDescription = cleanedDesc ?: runCatching {
                val (_, pJson) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                    clientName = "TVHTML5",
                    clientVer = "7.20250101.00.00",
                    referer = "https://www.youtube.com/tv",
                    extraJson = """"videoId":${JSONObject.quote(videoId)}""",
                    useAuthIfSigned = signIn.isSigned
                )
                pJson?.optJSONObject("videoDetails")?.optString("shortDescription")?.takeIf { it.isNotBlank() }
            }.getOrNull() ?: m.description?.takeIf { it.isNotBlank() }
            VideoDetailsUi(
                videoId = videoId,
                title = deArrow?.title?.takeIf { it.isNotBlank() } ?: m.title.orEmpty(),
                author = m.author,
                authorAvatarUrl = m.authorImageUrl,
                channelId = m.channelId,
                subscriberCount = m.subscriberCount,
                viewCount = m.viewCount ?: dislike?.viewCount?.toString(),
                publishedDate = m.publishedDate,
                description = resolvedDescription,
                likeCount = m.likeCount ?: dislike?.likeCount,
                dislikeCount = dislike?.dislikeCount ?: m.dislikeCount,
                likeStatus = m.likeStatus,
                isSubscribed = m.isSubscribed,
                isLive = m.isLive,
                commentsKey = m.commentsKey,
                liveChatKey = m.liveChatKey,
                suggestions = suggestions,
                chapters = m.chapters.orEmpty()
            )
        }
        return Triple(details, sb, dislike)
    }

    suspend fun resolveChannelForVideo(videoId: String): Pair<String?, String?> {
        val meta = runCatching { mediaItem.getMetadataObserve(videoId).awaitSingleOrNull() }.getOrNull()
        return meta?.channelId?.takeIf { it.isNotBlank() } to meta?.author?.takeIf { it.isNotBlank() }
    }

    suspend fun loadStoryboard(videoId: String): MediaItemStoryboard? {
        return runCatching { mediaItem.getStoryboardObserve(videoId).awaitSingleOrNull() }.getOrNull()
    }

    suspend fun loadComments(key: String): Pair<List<CommentUi>, String?> {
        val group: CommentGroup = runCatching { comments.getCommentsObserve(key).awaitSingleOrNull() }.getOrNull()
            ?: return emptyList<CommentUi>() to null
        val list = group.comments.orEmpty().mapIndexedNotNull { idx, c ->
            if (c.isEmpty) null else CommentUi.from(c, idx)
        }
        return list to group.nextCommentsKey
    }

    suspend fun toggleCommentLike(nestedKey: String): Boolean {
        if (!signIn.isSigned) return false
        return runCatching { comments.toggleLikeObserve(nestedKey).awaitComplete(); true }.getOrDefault(false)
    }

    suspend fun toggleCommentDislike(nestedKey: String): Boolean {
        if (!signIn.isSigned) return false
        return runCatching { comments.toggleDislikeObserve(nestedKey).awaitComplete(); true }.getOrDefault(false)
    }

    suspend fun fetchNewestCommentsKeyAndCreateParams(videoId: String): Pair<String?, String?> {
        return runCatching {
            val cfg = RemoteConfigManager.current
            val payload = """{"context":{"client":{"clientName":"TVHTML5","clientVersion":"${cfg.tvClientVersion}"}},"videoId":"$videoId"}"""
            val mediaType = MediaType.parse("application/json; charset=utf-8")
            val auth = getAuthHeaderAndPageId()
            val url = if (auth != null) {
                "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
            } else {
                "https://www.youtube.com/youtubei/v1/next?prettyPrint=false&key=${cfg.webApiKey}"
            }
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("Referer", "https://www.youtube.com/tv")
                .post(RequestBody.create(mediaType, payload))
            auth?.let { (authHeader, pageId) ->
                reqBuilder.header("Authorization", authHeader)
                pageId?.let { reqBuilder.header("X-Goog-PageId", it) }
            }
            val respStr = OkHttpManager.instance().client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null to null
                resp.body()?.string()
            } ?: return@runCatching null to null

            val root = JSONObject(respStr)
            var newestToken: String? = null
            var createParams: String? = null

            val panels = root.optJSONArray("engagementPanels")
            if (panels != null) {
                for (i in 0 until panels.length()) {
                    val renderer = panels.optJSONObject(i)?.optJSONObject("engagementPanelSectionListRenderer") ?: continue
                    if (renderer.optString("panelIdentifier") == "comment-item-section") {
                        val subItems = renderer.optJSONObject("header")
                            ?.optJSONObject("engagementPanelTitleHeaderRenderer")
                            ?.optJSONObject("menu")
                            ?.optJSONObject("sortFilterSubMenuRenderer")
                            ?.optJSONArray("subMenuItems")
                        if (subItems != null && subItems.length() > 1) {
                            newestToken = subItems.optJSONObject(1)
                                ?.optJSONObject("continuation")
                                ?.optJSONObject("reloadContinuationData")
                                ?.optString("continuation")
                                ?.takeIf { it.isNotBlank() }
                        }
                    }
                }
            }

            fun findCreateParams(obj: Any?): String? {
                when (obj) {
                    is JSONObject -> {
                        if (obj.has("createCommentParams")) {
                            val p = obj.optString("createCommentParams")
                            if (p.isNotBlank()) return p
                        }
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val found = findCreateParams(obj.opt(keys.next()))
                            if (found != null) return found
                        }
                    }
                    is JSONArray -> {
                        for (i in 0 until obj.length()) {
                            val found = findCreateParams(obj.opt(i))
                            if (found != null) return found
                        }
                    }
                }
                return null
            }
            createParams = findCreateParams(root)
            newestToken to createParams
        }.getOrDefault(null to null)
    }

    suspend fun postComment(videoId: String, text: String): CommentPostResult {
        if (!signIn.isSigned) {
            return CommentPostResult(
                success = false,
                requiresSignIn = true,
                message = "Sign in with Google in Settings to comment"
            )
        }
        val auth = getAuthHeaderAndPageId() ?: return CommentPostResult(
            success = false,
            requiresSignIn = true,
            message = "Google OAuth session expired. Re-sign in under Settings."
        )
        val (_, createParams) = fetchNewestCommentsKeyAndCreateParams(videoId)
        val mediaType = MediaType.parse("application/json; charset=utf-8")
        val bodyObj = JSONObject().apply {
            put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", "2.20250101.00.00")
                )
            )
            put("commentText", text)
            if (!createParams.isNullOrBlank()) {
                put("createCommentParams", createParams)
            } else {
                put("videoId", videoId)
            }
        }
        val reqBuilder = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/comment/create_comment?prettyPrint=false")
            .header("Authorization", auth.first)
            .header("Content-Type", "application/json")
            .header("Referer", "https://www.youtube.com/watch?v=$videoId")
            .post(RequestBody.create(mediaType, bodyObj.toString()))
        auth.second?.let { reqBuilder.header("X-Goog-PageId", it) }

        return runCatching {
            OkHttpManager.instance().client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    CommentPostResult(success = true, message = "Comment posted")
                } else {
                    CommentPostResult(
                        success = false,
                        message = "YouTube requires browser session cookies (SAPISID) to publish new comments (TV OAuth returned HTTP ${resp.code()})."
                    )
                }
            }
        }.getOrElse { err ->
            CommentPostResult(
                success = false,
                message = err.localizedMessage ?: "Failed to post comment"
            )
        }
    }

    suspend fun setLike(item: MediaItem, liked: Boolean) {
        runCatching {
            if (liked) mediaItem.setLikeObserve(item).awaitComplete()
            else mediaItem.removeLikeObserve(item).awaitComplete()
        }
    }

    suspend fun setDislike(item: MediaItem, disliked: Boolean) {
        runCatching {
            if (disliked) mediaItem.setDislikeObserve(item).awaitComplete()
            else mediaItem.removeDislikeObserve(item).awaitComplete()
        }
    }

    suspend fun setSubscribe(channelId: String, subscribe: Boolean) {
        runCatching {
            if (subscribe) mediaItem.subscribeObserve(channelId).awaitComplete()
            else mediaItem.unsubscribeObserve(channelId).awaitComplete()
        }
    }

    suspend fun getPlaylistsForVideo(videoId: String): List<PlaylistUi> {
        return runCatching {
            mediaItem.getPlaylistsInfoObserve(videoId).awaitSingleOrNull().orEmpty().map {
                PlaylistUi(it.playlistId, it.title, it.isSelected, it.size)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveToWatchLater(videoId: String): Boolean {
        if (!signIn.isSigned) return false
        return runCatching {
            val playlists = mediaItem.getPlaylistsInfoObserve(videoId).awaitSingleOrNull().orEmpty()
            val wl = playlists.firstOrNull {
                it.playlistId == "WL" || it.title.equals("Watch later", ignoreCase = true)
            }
            val targetId = wl?.playlistId ?: "WL"
            if (wl?.isSelected == true) return@runCatching true
            mediaItem.addToPlaylistObserve(targetId, videoId).awaitComplete()
            true
        }.getOrDefault(false)
    }

    suspend fun togglePlaylistMembership(playlistId: String, videoId: String, add: Boolean) {
        runCatching {
            if (add) mediaItem.addToPlaylistObserve(playlistId, videoId).awaitComplete()
            else mediaItem.removeFromPlaylistObserve(playlistId, videoId).awaitComplete()
        }
    }

    suspend fun createPlaylist(name: String, videoId: String) {
        runCatching { mediaItem.createPlaylistObserve(name, videoId).awaitComplete() }
    }

    suspend fun reportHistoryPosition(videoId: String, positionSec: Float) {
        if (!signIn.isSigned) return
        val ok = runCatching { mediaItem.updateHistoryPositionObserve(videoId, positionSec).awaitComplete(); true }
            .getOrDefault(false)
        Log.d("UTubeHistory", "reportHistoryPosition vid=$videoId pos=$positionSec ok=$ok")
    }

    fun isSignedIn(): Boolean = signIn.isSigned

    fun getAccounts(): List<AccountUi> = signIn.accounts.orEmpty().filter { !it.isEmpty }.map {
        AccountUi(it.id, it.name.orEmpty(), it.email.orEmpty(), it.avatarImageUrl, it.isSelected)
    }

    fun getSelectedAccount(): AccountUi? = signIn.selectedAccount?.takeIf { !it.isEmpty }?.let {
        AccountUi(it.id, it.name.orEmpty(), it.email.orEmpty(), it.avatarImageUrl, it.isSelected)
    }

    fun selectAccount(accountId: Int) {
        val acc = signIn.accounts?.firstOrNull { it.id == accountId } ?: return
        signIn.selectAccount(acc)
    }

    fun removeAccount(accountId: Int) {
        val acc = signIn.accounts?.firstOrNull { it.id == accountId } ?: return
        signIn.removeAccount(acc)
    }

    fun startSignInDeviceCodeObserve(): Observable<String> = signIn.signInObserve()

    suspend fun clearHistory(clearRemoteAccount: Boolean = false) = withContext(Dispatchers.IO) {
        prefs.clearLocalWatchHistory()
        if (clearRemoteAccount) {
            runCatching { content.clearHistory() }
        }
    }

    private fun mapGroupItems(group: MediaGroup?): List<VideoCardItem> {
        val raw = group?.mediaItems ?: return emptyList()
        return raw.mapNotNull { item ->
            if (item == null) return@mapNotNull null
            val hasTarget = !item.videoId.isNullOrBlank() || !item.channelId.isNullOrBlank() || !item.playlistId.isNullOrBlank()
            if (!hasTarget || item.title.isNullOrBlank()) return@mapNotNull null
            VideoCardItem.from(item)
        }
    }
}
