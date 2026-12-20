package com.gstube.tv.engine

import android.util.Log
import android.util.LruCache
import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount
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
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.auth.V2.AuthService
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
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
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TvRepository(private val prefs: TvPreferences) {

    private val service get() = YouTubeServiceManager.instance()
    private val content get() = service.contentService
    private val mediaItem get() = service.mediaItemService
    private val comments get() = service.commentsService
    private val signIn get() = service.signInService

    // Larger TV format cache so D-Pad focus hover prefetch plays with ~0ms metadata delay
    private val formatCache = LruCache<String, MediaItemFormatInfo>(12)
    private val prefetchInFlight = Collections.synchronizedSet(mutableSetOf<String>())

    @Volatile private var cachedAccessTokenHeader: String? = null
    @Volatile private var cachedAccessTokenExpiryMs: Long = 0L
    @Volatile private var cachedOwnChannelId: String? = null
    @Volatile private var cachedOwnHandle: String? = null
    @Volatile private var cachedLocationCountryState: Pair<String, String?>? = null
    @Volatile private var cachedPersonalMusicPool: List<VideoCardItem> = emptyList()

    private suspend fun <T : Any> Observable<T>.awaitSingleOrNull(): T? =
        suspendCancellableCoroutine { cont ->
            val d = this.subscribeOn(Schedulers.io()).subscribe(
                { value -> if (cont.isActive) cont.resume(value) },
                { err -> if (cont.isActive) cont.resumeWithException(err) },
                { if (cont.isActive) cont.resume(null) }
            )
            cont.invokeOnCancellation { d.dispose() }
        }

    private suspend fun <T : Any> Observable<T>.awaitAllEmissions(): List<T> =
        suspendCancellableCoroutine { cont ->
            val collected = mutableListOf<T>()
            val d = this.subscribeOn(Schedulers.io()).subscribe(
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
            val d = this.subscribeOn(Schedulers.io()).subscribe(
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
        while (hasStored && signIn.accounts.isNullOrEmpty() && System.currentTimeMillis() < deadline) {
            delay(25L)
        }
        val signInImpl = signIn as? YouTubeSignInService
        if (signIn.isSigned) {
            withContext(Dispatchers.IO) {
                runCatching { signInImpl?.checkAuth() }
            }
        }
        return signIn.isSigned
    }

    fun invalidateLocationCache() {
        cachedLocationCountryState = null
    }

    fun invalidateAuthDerivedCaches() {
        cachedAccessTokenHeader = null
        cachedAccessTokenExpiryMs = 0L
        cachedOwnChannelId = null
        cachedOwnHandle = null
        clearFormatCache()
    }

    fun addOnAccountChangeListener(listener: () -> Unit) {
        signIn.addOnAccountChange { listener() }
    }

    private fun getAuthHeaderAndPageId(): Pair<String, String?>? {
        val acc = (signIn.selectedAccount ?: signIn.accounts?.firstOrNull { it.isSelected }) as? YouTubeAccount ?: return null
        val refresh = acc.refreshToken?.takeIf { it.isNotBlank() } ?: return null
        val now = System.currentTimeMillis()
        val cached = cachedAccessTokenHeader
        if (cached != null && now < cachedAccessTokenExpiryMs) {
            return cached to acc.pageIdToken?.takeIf { it.isNotBlank() }
        }
        val token = runCatching { AuthService.instance().updateAccessToken(refresh) }.getOrNull()
        val access = token?.accessToken?.takeIf { it.isNotBlank() } ?: return null
        val type = token.tokenType?.takeIf { it.isNotBlank() } ?: "Bearer"
        val header = "$type $access"
        cachedAccessTokenHeader = header
        cachedAccessTokenExpiryMs = now + 40 * 60 * 1000L
        return header to acc.pageIdToken?.takeIf { it.isNotBlank() }
    }

    private fun postInnertubeRaw(
        url: String,
        clientName: String,
        clientVer: String,
        referer: String,
        extraJson: String,
        useAuthIfSigned: Boolean,
        glOverride: String? = null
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
        val gl = glOverride?.takeIf { it.isNotBlank() }
            ?: gp?.preferredCountry?.takeIf { it.isNotBlank() }
            ?: "IN"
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
                if (!resp.isSuccessful) return@use code to null
                val str = resp.body()?.string()
                val obj = if (!str.isNullOrBlank()) runCatching { JSONObject(str) }.getOrNull() else null
                code to obj
            }
        }.getOrElse { 0 to null }
    }

    private fun extractText(node: Any?): String? = when (node) {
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

    private fun pickBestThumbUrl(arr: JSONArray?, videoId: String?, isShorts: Boolean = false): String? {
        var bestUrl: String? = null
        var bestArea = -1L
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val tObj = arr.optJSONObject(i) ?: continue
                val u = tObj.optString("url").takeIf { it.isNotBlank() } ?: continue
                val w = tObj.optInt("width", 0).toLong()
                val h = tObj.optInt("height", 0).toLong()
                val area = if (w > 0 && h > 0) w * h else (i.toLong() + 1L) * 10_000L
                if (area >= bestArea) {
                    bestArea = area
                    bestUrl = u
                }
            }
        }
        val normalizedBest = bestUrl?.let { if (it.startsWith("//")) "https:$it" else it }
        return VideoCardItem.upgradeThumbnailUrl(normalizedBest, videoId, isShorts)
    }

    private fun parseRendererVideo(obj: JSONObject): VideoCardItem? {
        val videoId = obj.optString("videoId").takeIf { it.isNotBlank() }
            ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: obj.optJSONObject("onSelectCommand")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null
        val title = extractText(obj.opt("title"))
            ?: obj.optJSONObject("header")?.let { extractText(it.opt("primaryText")) }
            ?: return null
        val author = extractText(obj.opt("longBylineText"))
            ?: extractText(obj.opt("shortBylineText"))
            ?: extractText(obj.opt("ownerText"))
        val subtitle = listOfNotNull(
            extractText(obj.opt("shortViewCountText")) ?: extractText(obj.opt("viewCountText")),
            extractText(obj.opt("publishedTimeText"))
        ).joinToString("  ").ifBlank { author.orEmpty() }
        val channelId = obj.optJSONObject("longBylineText")?.optJSONArray("runs")?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
            ?.takeIf { it.startsWith("UC") }
            ?: obj.optJSONObject("shortBylineText")?.optJSONArray("runs")?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                ?.takeIf { it.startsWith("UC") }
        val thumbs = obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: obj.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val rawThumb = pickBestThumbUrl(thumbs, videoId)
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
        val subtitle = if (looksLikeStats) lineTexts.joinToString(" • ") else lineTexts.drop(1).joinToString(" • ").ifBlank { author.orEmpty() }
        val channelId = findFirstChannelBrowseId(tile.optJSONObject("menu")) ?: findFirstChannelBrowseId(meta)
        val thumbs = tile.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val rawThumb = pickBestThumbUrl(thumbs, videoId)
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

    private fun parseShortsLockupOrReel(obj: JSONObject, isLockup: Boolean): VideoCardItem? {
        val vid = if (isLockup) {
            obj.optJSONObject("onTap")?.optJSONObject("innertubeCommand")?.optJSONObject("reelWatchEndpoint")?.optString("videoId")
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
        val sub = if (isLockup) extractText(meta?.opt("secondaryText")).orEmpty() else extractText(obj.opt("viewCountText")).orEmpty()
        val sources = obj.optJSONObject("thumbnail")?.optJSONArray("sources")
            ?: obj.optJSONObject("thumbnailViewModel")?.optJSONObject("thumbnailViewModel")?.optJSONObject("image")?.optJSONArray("sources")
            ?: obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = pickBestThumbUrl(sources, vid, isShorts = true)
            ?: "https://i.ytimg.com/vi/$vid/oardefault.jpg"
        return VideoCardItem(
            id = "short_$vid",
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

    private fun parseLockupViewModel(lockup: JSONObject): VideoCardItem? {
        val contentId = lockup.optString("contentId").takeIf { it.isNotBlank() } ?: return null
        val contentType = lockup.optString("contentType")
        val metaVm = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = extractText(metaVm?.opt("title")) ?: return null
        val rows = metaVm?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")?.optJSONArray("metadataRows")
        val partsList = mutableListOf<String>()
        if (rows != null) {
            for (i in 0 until rows.length()) {
                val parts = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
                for (j in 0 until parts.length()) {
                    extractText(parts.optJSONObject(j)?.opt("text"))?.let { if (it.isNotBlank()) partsList.add(it) }
                }
            }
        }
        val cmd = lockup.optJSONObject("rendererContext")?.optJSONObject("commandContext")?.optJSONObject("onTap")?.optJSONObject("innertubeCommand")
        val watchEp = cmd?.optJSONObject("watchEndpoint")
        val videoId = watchEp?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: if (!contentType.contains("PLAYLIST", ignoreCase = true) && contentId.length == 11) contentId else null
        val playlistId = watchEp?.optString("playlistId")?.takeIf { it.isNotBlank() }
            ?: if (contentType.contains("PLAYLIST", ignoreCase = true)) contentId else null
        if (videoId == null && playlistId == null) return null
        val contentImg = lockup.optJSONObject("contentImage")
        val thumbSources = contentImg?.optJSONObject("thumbnailViewModel")?.optJSONObject("image")?.optJSONArray("sources")
            ?: contentImg?.optJSONObject("collectionThumbnailViewModel")?.optJSONObject("primaryThumbnail")?.optJSONObject("thumbnailViewModel")?.optJSONObject("image")?.optJSONArray("sources")
        val thumbUrl = pickBestThumbUrl(thumbSources, videoId)
        val isLockupPlaylist = playlistId != null && (videoId == null || contentType.contains("PLAYLIST", true) || contentType.contains("MIX", true))
        return VideoCardItem(
            id = playlistId?.let { "pl_$it" } ?: "$videoId|||$title",
            videoId = videoId,
            title = title,
            subtitle = partsList.joinToString(" • "),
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

    private fun parsePlaylistRendererCard(obj: JSONObject): VideoCardItem? {
        val pid = obj.optString("playlistId").takeIf { it.isNotBlank() }
            ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.removePrefix("VL")
            ?: return null
        val title = extractText(obj.opt("title")) ?: return null
        val countText = extractText(obj.opt("videoCountShortText")) ?: extractText(obj.opt("videoCountText"))
        val thumbs = obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: obj.optJSONArray("thumbnails")?.optJSONObject(0)?.optJSONArray("thumbnails")
        val thumb = pickBestThumbUrl(thumbs, null)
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

    private fun parseChannelRenderer(obj: JSONObject): VideoCardItem? {
        val cid = obj.optString("channelId").takeIf { it.startsWith("UC") }
            ?: obj.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("UC") }
            ?: return null
        val title = extractText(obj.opt("title")) ?: return null
        val subCount = extractText(obj.opt("subscriberCountText")) ?: extractText(obj.opt("videoCountText")) ?: "News Channel"
        val thumbs = obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = pickBestThumbUrl(thumbs, null)
        return VideoCardItem(
            id = "ch_$cid",
            videoId = null,
            title = title,
            subtitle = subCount,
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
    }

    private fun walkBrowseVideosInOrder(node: Any?, out: MutableList<VideoCardItem>, seenIds: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                for (cKey in listOf("channelRenderer", "gridChannelRenderer", "compactChannelRenderer")) {
                    node.optJSONObject(cKey)?.let { cObj ->
                        val mapped = parseChannelRenderer(cObj)
                        val cid = mapped?.channelId
                        if (mapped != null && cid != null && seenIds.add("ch_$cid")) out.add(mapped)
                    }
                }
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
                    if (mapped?.videoId != null && seenIds.add(mapped.videoId)) out.add(mapped)
                }
                node.optJSONObject("shortsLockupViewModel")?.let { sObj ->
                    val mapped = parseShortsLockupOrReel(sObj, isLockup = true)
                    if (mapped?.videoId != null && seenIds.add(mapped.videoId)) out.add(mapped)
                }
                node.optJSONObject("lockupViewModel")?.let { lObj ->
                    val mapped = parseLockupViewModel(lObj)
                    val dedupeKey = mapped?.playlistId?.let { "pl_$it" } ?: mapped?.videoId
                    if (mapped != null && dedupeKey != null && seenIds.add(dedupeKey)) out.add(mapped)
                }
                for (pKey in listOf("playlistRenderer", "gridPlaylistRenderer")) {
                    node.optJSONObject(pKey)?.let { pObj ->
                        val mapped = parsePlaylistRendererCard(pObj)
                        val pid = mapped?.playlistId
                        if (mapped != null && pid != null && seenIds.add("pl_$pid")) out.add(mapped)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) walkBrowseVideosInOrder(node.opt(keys.next()), out, seenIds)
            }
            is JSONArray -> {
                for (i in 0 until node.length()) walkBrowseVideosInOrder(node.opt(i), out, seenIds)
            }
        }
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

    private fun fetchTvBrowseShelves(
        browseId: String = "FEtopics_music",
        excludeKidsNoise: Boolean = true,
        continuationToken: String? = null,
        glOverride: String? = null
    ): Pair<List<FeedShelf>, String?> {
        val extra = if (!continuationToken.isNullOrBlank()) """"continuation":"$continuationToken""""
        else """"browseId":"$browseId""""
        val (_, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = extra,
            useAuthIfSigned = true,
            glOverride = glOverride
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
                            isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                                (excludeKidsNoise && isKidsCartoonNoise(it.title, it.author))
                        }
                        if (filtered.isNotEmpty()) {
                            filtered.forEach { v -> (v.playlistId?.let { "pl_$it" } ?: v.videoId ?: v.id).let { seenKeys.add(it) } }
                            extractedShelves.add(FeedShelf(sTitle.ifBlank { "Recommended" }, filtered, null))
                        }
                        return
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) extractShelfNodes(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) extractShelfNodes(node.opt(i))
            }
        }
        extractShelfNodes(json)

        val fallbackFlat = mutableListOf<VideoCardItem>()
        walkBrowseVideosInOrder(json, fallbackFlat, mutableSetOf())
        val leftover = fallbackFlat.filterNot {
            val k = it.playlistId?.let { p -> "pl_$p" } ?: it.videoId ?: it.id
            seenKeys.contains(k) || isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                (excludeKidsNoise && isKidsCartoonNoise(it.title, it.author))
        }
        if (leftover.isNotEmpty()) {
            extractedShelves.add(FeedShelf(if (extractedShelves.isEmpty()) "Recommended" else "More for you", leftover, null))
        }
        return extractedShelves to findNextContinuationToken(json)
    }

    private fun fetchTvBrowsePage(
        browseId: String = "default",
        continuationToken: String? = null
    ): Pair<List<VideoCardItem>, String?> {
        val extra = if (!continuationToken.isNullOrBlank()) """"continuation":"$continuationToken"""" else """"browseId":"$browseId""""
        val (_, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = extra,
            useAuthIfSigned = true
        )
        if (json == null) return emptyList<VideoCardItem>() to null
        val videos = mutableListOf<VideoCardItem>()
        walkBrowseVideosInOrder(json, videos, mutableSetOf())
        return videos to findNextContinuationToken(json)
    }

    suspend fun loadCategoryFeed(category: HomeCategory): HomeFeedPage {
        ensureAuthReady()
        val signed = signIn.isSigned

        if (category == HomeCategory.ALL) {
            val (tvHomeShelves, tvCont) = fetchTvBrowseShelves(browseId = "default")
            val batches = runCatching { content.homeObserve.awaitAllEmissions() }.getOrDefault(emptyList())
            val shelves = mutableListOf<FeedShelf>()
            val seenShelfTitles = mutableSetOf<String>()

            // Keep TV native shelf structure first so UI mirrors official TV app closely
            tvHomeShelves.forEach { s ->
                val clean = s.items.filterNot {
                    it.isChannel || (it.videoId.isNullOrBlank() && it.playlistId.isNullOrBlank()) ||
                        isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                        isKidsCartoonNoise(it.title, it.author)
                }
                if (clean.isNotEmpty()) {
                    seenShelfTitles.add(s.title.lowercase())
                    shelves.add(s.copy(items = clean))
                }
            }
            for (g in batches.flatten()) {
                if (g.title.equals("Subscriptions", true) || g.title.equals("Channels", true)) continue
                val mapped = mapGroupItems(g).filterNot {
                    it.isChannel || (it.videoId.isNullOrBlank() && it.playlistId.isNullOrBlank()) ||
                        isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) ||
                        isKidsCartoonNoise(it.title, it.author)
                }
                if (mapped.isNotEmpty() && seenShelfTitles.add(g.title.orEmpty().lowercase())) {
                    shelves.add(FeedShelf(g.title.orEmpty().ifBlank { "Recommended" }, mapped, g))
                }
            }
            val flat = shelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }
            Log.d("GSTvFeed", "ALL signed=$signed shelves=${shelves.size} flat=${flat.size}")
            if (flat.isEmpty()) {
                val fbShelves = mutableListOf<FeedShelf>()
                val musicGrps = runCatching { content.musicObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
                val newsGrps = runCatching { content.newsObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
                val gamingGrps = runCatching { content.gamingObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
                (musicGrps + newsGrps + gamingGrps).forEach { g ->
                    val mapped = mapGroupItems(g).filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
                    if (mapped.isNotEmpty()) fbShelves.add(FeedShelf(g.title.orEmpty().ifBlank { "Recommended" }, mapped, g))
                }
                if (fbShelves.isEmpty()) {
                    val queries = listOf(
                        "Recommended" to "trending videos india today",
                        "Popular Music" to "latest bollywood hindi songs 2026",
                        "Tech & News" to "breaking news tech review india"
                    )
                    queries.forEach { (sTitle, q) ->
                        val (qItems, _, _) = search(q)
                        val clean = qItems.filterNot { it.isChannel || isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
                        if (clean.isNotEmpty()) fbShelves.add(FeedShelf(sTitle, clean, null))
                    }
                }
                val fbFlat = fbShelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }
                Log.d("GSTvFeed", "ALL guest fallback shelves=${fbShelves.size} flat=${fbFlat.size}")
                return HomeFeedPage(fbFlat, fbShelves, tvContinuationToken = null, isNativePersonalized = false)
            }
            return HomeFeedPage(flat, shelves, tvContinuationToken = tvCont, isNativePersonalized = signed)
        }

        if (category == HomeCategory.MUSIC) {
            fun dedupeKey(v: VideoCardItem): String =
                if (v.isPlaylist && !v.playlistId.isNullOrBlank()) "pl_${v.playlistId}" else (v.videoId ?: v.id)

            val shelves = mutableListOf<FeedShelf>()
            val existingKeys = mutableSetOf<String>()

            val personalSongs = getPersonalMusicSongs(limit = 22)
                .filter { !it.isPlaylist && !it.isShorts && !it.videoId.isNullOrBlank() && existingKeys.add(dedupeKey(it)) }
            if (personalSongs.isNotEmpty()) {
                shelves.add(FeedShelf("Your Most Listened & Favorites", personalSongs, null))
            }

            val (tvMusicShelves, musicCont) = fetchTvBrowseShelves(browseId = "FEtopics_music")
            tvMusicShelves.forEach { s ->
                val clean = s.items.filter { !it.isShorts && existingKeys.add(dedupeKey(it)) }
                if (clean.isNotEmpty()) shelves.add(s.copy(items = clean))
            }
            val groups = runCatching { content.musicObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
            for (g in groups) {
                val mapped = mapGroupItems(g).filter {
                    !it.isShorts &&
                        !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                        !isKidsCartoonNoise(it.title, it.author) &&
                        existingKeys.add(dedupeKey(it))
                }
                if (mapped.isNotEmpty()) shelves.add(FeedShelf(g.title.orEmpty().ifBlank { "Music" }, mapped, g))
            }
            if (signed) {
                val (likedMusicRaw, _) = fetchTvBrowsePage(browseId = "VLLM")
                val liked = likedMusicRaw.filter { !it.isShorts && !isKidsCartoonNoise(it.title, it.author) && existingKeys.add(dedupeKey(it)) }
                if (liked.isNotEmpty()) shelves.add(FeedShelf("Your Music Likes", liked, null))
            }
            val flat = shelves.flatMap { it.items }.distinctBy { dedupeKey(it) }
            val seedSong = personalSongs.firstOrNull() ?: flat.firstOrNull { !it.isPlaylist && !it.videoId.isNullOrBlank() }
            if (seedSong != null) {
                val radio = fetchMusicRadioBatch(seedSong, existingKeys)
                    .filter { !it.isPlaylist && !it.isShorts && !it.isChannel }
                if (radio.isNotEmpty()) shelves.add(FeedShelf("Mixed for your taste", radio, null))
            }
            val finalFlat = shelves.flatMap { it.items }.distinctBy { dedupeKey(it) }
            return HomeFeedPage(finalFlat, shelves, tvContinuationToken = musicCont, isNativePersonalized = signed)
        }

        if (category == HomeCategory.KIDS) {
            val (items, shelves) = loadKidsHomePage(pageOffset = 0)
            return HomeFeedPage(items, shelves, tvContinuationToken = "kids_page_1", isNativePersonalized = false)
        }

        if (category == HomeCategory.NEWS) {
            val shelves = mutableListOf<FeedShelf>()
            val seen = mutableSetOf<String>()

            val (country, state) = getUserLocationCountryAndState()
            val countryCode = resolveNewsCountryCode(country)
            val newsSubtitleHint = if (!state.isNullOrBlank()) {
                "News Location: $state, $country"
            } else {
                "News Location: $country"
            }

            fun isCountryStateNewsRelevant(v: VideoCardItem, requireNewsSignal: Boolean = true): Boolean {
                if (v.isChannel || v.isShorts || v.videoId.isNullOrBlank()) return false
                if (isBlockedAdOrSponsored(v.author, v.title, null, v.channelId)) return false
                if (isKidsCartoonNoise(v.title, v.author)) return false
                val text = "${v.title} ${v.author.orEmpty()} ${v.subtitle}".lowercase()
                val nonNewsNoise = listOf(
                    "tutorial", "login", "hrms", "how to install", "gaming", "gameplay", "minecraft",
                    "free fire", "bgmi", "pubg", "full movie", "music video", "lyrical", "song ", "songs",
                    "jukebox", "recipe", "cooking", "vlog", "comedy", "standup", "unboxing", "review"
                ).any { text.contains(it) } && !isLikelyNewsItem(v)
                if (nonNewsNoise) return false

                if (country.equals("India", ignoreCase = true)) {
                    val foreignDomesticOutlets = listOf(
                        "fox news", "msnbc", "nbc news", "cbs news", "abc news", "abc7", "cnn",
                        "cbc news", "sky news australia", "9 news", "7news", "channel 4 news", "gb news"
                    )
                    val isForeignDomestic = foreignDomesticOutlets.any { text.contains(it) } &&
                        !text.contains("india") &&
                        (state.isNullOrBlank() || !text.contains(state.lowercase()))
                    if (isForeignDomestic) return false
                }
                if (requireNewsSignal) {
                    val hasRegionHint = text.contains(country.lowercase()) ||
                        (!state.isNullOrBlank() && text.contains(state.lowercase()))
                    return isLikelyNewsItem(v) || hasRegionHint
                }
                return true
            }

            // Always fetch strict State News + Country National News & local news channels (regardless of subs)
            val (subFeedVideos, stateRes, stateAltRes, countryNationalRes, countryLiveRes, localNewsChannels) = coroutineScope {
                val subVidJob = async(Dispatchers.IO) {
                    if (signed) runCatching { loadSubscriptions().first }.getOrDefault(emptyList()) else emptyList()
                }
                val stNewsJob = async(Dispatchers.IO) {
                    if (!state.isNullOrBlank()) searchPaged("$state news today live").flatItems else emptyList()
                }
                val stAltJob = async(Dispatchers.IO) {
                    if (!state.isNullOrBlank()) searchPaged("$state latest news bulletin").flatItems else emptyList()
                }
                val coNatJob = async(Dispatchers.IO) { searchPaged("$country national news today live") }
                val coLiveJob = async(Dispatchers.IO) { searchPaged("$country breaking news live today") }
                val chJob = async(Dispatchers.IO) {
                    val q = if (!state.isNullOrBlank()) "$state $country news channel live" else "$country national news channel"
                    searchNewsChannels(q)
                }
                NewsFetchBundle(
                    subFeedVideos = subVidJob.await(),
                    stateMain = stNewsJob.await(),
                    stateAlt = stAltJob.await(),
                    countryNational = coNatJob.await().flatItems,
                    countryLive = coLiveJob.await().flatItems,
                    channels = chJob.await()
                )
            }

            if (!state.isNullOrBlank()) {
                val stateVideos = (stateRes + stateAltRes)
                    .filter { isCountryStateNewsRelevant(it, requireNewsSignal = false) && seen.add(it.videoId!!) }
                if (stateVideos.isNotEmpty()) {
                    shelves.add(FeedShelf("$state Top News & Live", stateVideos.take(18), null))
                }
            }

            val countryVideos = (countryNationalRes + countryLiveRes)
                .filter { isCountryStateNewsRelevant(it, requireNewsSignal = true) && seen.add(it.videoId!!) }
            if (countryVideos.isNotEmpty()) {
                shelves.add(FeedShelf("$country National News & Live", countryVideos.take(18), null))
            }

            val subscribedLocalVideos = subFeedVideos.filter { v ->
                isCountryStateNewsRelevant(v, requireNewsSignal = true) && isLikelyNewsItem(v) && seen.add(v.videoId!!)
            }
            if (subscribedLocalVideos.isNotEmpty()) {
                shelves.add(FeedShelf("Latest from Your News Subscriptions", subscribedLocalVideos.take(15), null))
            }

            val filteredLocalChannels = localNewsChannels
                .filter { it.isChannel && seen.add("ch_${it.channelId ?: it.id}") }
            if (filteredLocalChannels.isNotEmpty()) {
                val chTitle = if (!state.isNullOrBlank()) "$state & $country News Channels" else "$country News Channels"
                shelves.add(FeedShelf(chTitle, filteredLocalChannels.take(12), null))
            }

            val (tvNewsShelves, newsCont) = fetchTvBrowseShelves(
                browseId = "FEtopics_news",
                glOverride = countryCode
            )
            tvNewsShelves.forEach { s ->
                val clean = s.items.filter { isCountryStateNewsRelevant(it, requireNewsSignal = false) && seen.add(it.videoId ?: it.id) }
                if (clean.isNotEmpty()) shelves.add(s.copy(items = clean))
            }
            if (shelves.size < 3) {
                val smartNews = runCatching { content.newsObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
                smartNews.forEach { g ->
                    val clean = mapGroupItems(g).filter { isCountryStateNewsRelevant(it, requireNewsSignal = false) && seen.add(it.videoId ?: it.id) }
                    if (clean.isNotEmpty()) shelves.add(FeedShelf(g.title.orEmpty().ifBlank { "$country Top News" }, clean, g))
                }
            }
            val flat = shelves.flatMap { it.items }.distinctBy { it.channelId ?: it.videoId ?: it.id }
            return HomeFeedPage(flat, shelves, tvContinuationToken = newsCont, isNativePersonalized = signed, subtitleHint = newsSubtitleHint)
        }

        val groups: List<MediaGroup> = runCatching {
            when (category) {
                HomeCategory.GAMING -> content.gamingObserve.awaitAllEmissions().flatten()
                HomeCategory.SPORTS -> content.sportsObserve.awaitAllEmissions().flatten()
                HomeCategory.LIVE -> content.liveObserve.awaitAllEmissions().flatten()
                HomeCategory.PODCASTS -> content.getSearchObserve("podcast full episode").awaitSingleOrNull().orEmpty()
                else -> emptyList()
            }
        }.getOrDefault(emptyList())

        val shelves = groups.mapNotNull { g ->
            val mapped = mapGroupItems(g).filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
            if (mapped.isEmpty()) null else FeedShelf(g.title.orEmpty().ifBlank { category.label }, mapped, g)
        }
        val flat = shelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }
        return HomeFeedPage(flat, shelves, tvContinuationToken = null, isNativePersonalized = signed)
    }

    fun isKidsSafeVideo(item: VideoCardItem): Boolean {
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
        return positiveKidsTokens.any { text.contains(it) } || (!item.isShorts && text.contains("for kids"))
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
            val nativeKids = runCatching { content.kidsHomeObserve.awaitAllEmissions().flatten() }.getOrDefault(emptyList())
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
                    val groups = runCatching { content.getSearchObserve(q).awaitSingleOrNull() }.getOrNull().orEmpty()
                    shelfTitle to groups.flatMap { mapGroupItems(it) }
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
        return collected to shelves
    }

    private fun fetchMusicRadioBatch(seed: VideoCardItem, seenKeys: MutableSet<String>): List<VideoCardItem> {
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
        return rawFound.filter {
            val k = it.videoId ?: it.id
            !it.isShorts && !it.isPlaylist && !it.isChannel &&
                !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                !isKidsCartoonNoise(it.title, it.author) &&
                !isNonMusicClipNoise(it) &&
                seenKeys.add(k)
        }
    }

    private fun searchNewsChannels(query: String): List<VideoCardItem> {
        val (_, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            clientName = "WEB",
            clientVer = "2.20250101.00.00",
            referer = "https://www.youtube.com",
            extraJson = """"query":${JSONObject.quote(query)},"params":"EgIQAg=="""",
            useAuthIfSigned = false
        )
        if (json == null) return emptyList()
        val found = mutableListOf<VideoCardItem>()
        walkBrowseVideosInOrder(json, found, mutableSetOf())
        return found.filter {
            it.isChannel && !it.channelId.isNullOrBlank() &&
                !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId)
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

        if (category == HomeCategory.KIDS) {
            val kidsPageIdx = tvContinuationToken?.removePrefix("kids_page_")?.toIntOrNull() ?: (radioBatchOffset + 1)
            val (moreKids, newShelves) = loadKidsHomePage(pageOffset = kidsPageIdx)
            val fresh = moreKids.filter { seenKeys.add(it.videoId ?: it.id) }
            return Triple(fresh, updatedShelves + newShelves, "kids_page_${kidsPageIdx + 1}")
        }

        if (!tvContinuationToken.isNullOrBlank()) {
            val (moreVideos, nextToken) = fetchTvBrowsePage(continuationToken = tvContinuationToken)
            nextTvCont = nextToken
            moreVideos.filterTo(accumulated) { item ->
                val k = if (item.isPlaylist && !item.playlistId.isNullOrBlank()) "pl_${item.playlistId}" else (item.videoId ?: item.id)
                val musicOk = if (category == HomeCategory.MUSIC) (!item.isShorts && !item.isPlaylist && !isNonMusicClipNoise(item)) else true
                !(category == HomeCategory.ALL && item.isChannel) &&
                    musicOk &&
                    !isBlockedAdOrSponsored(item.author, item.title, null, item.channelId) &&
                    !isKidsCartoonNoise(item.title, item.author) &&
                    seenKeys.add(k)
            }
            if (accumulated.isNotEmpty()) {
                updatedShelves = updatedShelves + FeedShelf("More ${category.label}", accumulated.toList(), null)
                if (category != HomeCategory.MUSIC || accumulated.size >= 12) {
                    return Triple(accumulated, updatedShelves, nextTvCont)
                }
            }
        }

        val continuable = updatedShelves.firstOrNull { it.rawGroup?.nextPageKey != null }
        val group = continuable?.rawGroup
        if (group != null) {
            val next = runCatching { content.continueGroupObserve(group).awaitSingleOrNull() }.getOrNull()
            if (next != null) {
                val more = mapGroupItems(next).filter {
                    val k = it.videoId ?: it.id
                    !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                        !isKidsCartoonNoise(it.title, it.author) &&
                        seenKeys.add(k)
                }
                accumulated.addAll(more)
                updatedShelves = updatedShelves.map {
                    if (it === continuable) it.copy(items = (it.items + more).distinctBy { v -> v.videoId ?: v.id }, rawGroup = next)
                    else it
                }
            }
        }

        if (category == HomeCategory.MUSIC && accumulated.size < 12) {
            val songSeeds = currentItems.filter { !it.isPlaylist && !it.videoId.isNullOrBlank() }
            if (songSeeds.isNotEmpty()) {
                val seed = songSeeds[(radioBatchOffset * 3).mod(songSeeds.size)]
                val radioMore = fetchMusicRadioBatch(seed, seenKeys)
                accumulated.addAll(radioMore)
                if (radioMore.isNotEmpty()) updatedShelves = updatedShelves + FeedShelf("More Mixes", radioMore, null)
            }
        }
        return Triple(accumulated, updatedShelves, nextTvCont)
    }

    private fun isNonMusicClipNoise(item: VideoCardItem): Boolean {
        val combined = "${item.title} ${item.author.orEmpty()} ${item.subtitle}".lowercase()
        val reject = listOf(
            "#shorts", "podcast", "stand-up", "standup", "roast", "vlog", "unboxing", "tech review",
            "news bulletin", "breaking news", "cartoon", "peppa", "cocomelon", "gameplay",
            "gaming", "walkthrough", "highlights", "full match", "interview", "debate",
            "parliament", "election", "episode", "web series", "trailer", "comedy", "phir hera pheri",
            "hera pheri", "funny scene", "comedy scene", "full movie", "movie clip", "kapil sharma",
            "tarak mehta", "prank", "reaction", "explained"
        )
        return reject.any { combined.contains(it) }
    }

    fun isLikelyMusicItem(item: VideoCardItem): Boolean {
        if (item.isShorts || item.isChannel || item.isPlaylist) return false
        if (isBlockedAdOrSponsored(item.author, item.title, null, item.channelId)) return false
        if (isNonMusicClipNoise(item)) return false
        val combined = "${item.title} ${item.author.orEmpty()} ${item.subtitle}".lowercase()
        val cues = listOf(
            " - topic", "vevo", "t-series", "saregama", "yrf", "sony music", "music label",
            "zee music", "tips official", "speed records", "music", "song", "official video", "official audio",
            "lyrical", "lyrics", "lofi", "remix", "unplugged", "mashup", "album", "ost",
            "bhajan", "qawwali", "feat.", "ft.", "coke studio", "acoustic", "jukebox", "dj "
        )
        return cues.any { combined.contains(it) } ||
            item.author.orEmpty().contains("Topic", ignoreCase = true) ||
            (!item.playlistId.isNullOrBlank() && item.videoId != null)
    }

    fun isLikelyNewsItem(item: VideoCardItem): Boolean {
        if (item.isShorts || item.isChannel || item.isPlaylist) return false
        if (isKidsCartoonNoise(item.title, item.author)) return false
        val combined = "${item.title} ${item.author.orEmpty()} ${item.subtitle}".lowercase()
        val rejectMusicOrCartoon = listOf(
            "official music video", "lyrical video", "full song", "jukebox", "remix", "lofi",
            "cocomelon", "nursery rhyme", "gameplay"
        )
        if (rejectMusicOrCartoon.any { combined.contains(it) }) return false
        val newsCues = listOf(
            "news", "live", "breaking", "headline", "briefing", "report", "update", "debate",
            "cnn", "bbc", "ndtv", "ani", "wion", "aaj tak", "abp", "republic", "india today",
            "times now", "firstpost", "reuters", "associated press", "bloomberg", "cnbc",
            "msnbc", "ms now", "fox", "abc", "nbc", "cbs", "sky news", "al jazeera", "palki",
            "the national desk", "king 5", "eyewitness", "parliament", "election", "minister",
            "president", "senate", "congress", "police", "court", "storm", "warning", "weather",
            "economy", "summit", "budget", "border", "scandal", "tariff", "inflation"
        )
        return newsCues.any { combined.contains(it) }
    }

    private fun isKidsCartoonNoise(title: String?, author: String?): Boolean {
        val text = "${title.orEmpty()} ${author.orEmpty()}".lowercase()
        if (text.isBlank()) return false
        val tokens = listOf("peppa pig", "pepa - d", "pepa-d", "masha and the bear", "masha & the bear", "cocomelon", "chuchu tv", "pinkfong", "baby shark", "vlad and niki", "kids diana", "like nastya", "diana and roma", "bebefinn", "little baby bum", "wolfoo")
        return tokens.any { text.contains(it) }
    }

    private fun isBlockedAdOrSponsored(author: String?, title: String?, rawJsonStr: String?, channelId: String?): Boolean {
        val normAuthor = author.orEmpty().trim().lowercase()
        val normTitle = title.orEmpty().trim().lowercase()
        if (listOf("webforestdigital", "webforest", "sponsored ad", "promoted ad", "motherfuck", "sister fuck", "porn", "xxx").any { normAuthor.contains(it) || normTitle.contains(it) }) return true
        val blocked = prefs.state.value.blockedChannelKeys
        if ((!channelId.isNullOrBlank() && blocked.contains(channelId.trim().lowercase())) || (normAuthor.isNotBlank() && blocked.contains(normAuthor))) return true
        if (normTitle.contains("#ad ") || normTitle.endsWith("#ad") || normTitle.contains("sponsored by")) return true
        if (!rawJsonStr.isNullOrBlank()) {
            if (listOf("\"reelAdOverlayRenderer\"", "\"adSlotRenderer\"", "\"adPlaybackContext\"", "\"isAd\":true", "\"Visit advertiser\"").any { rawJsonStr.contains(it) }) return true
        }
        return false
    }

    // ---------- Shorts ----------
    private suspend fun enrichReelWatchItems(endpoints: List<Triple<String, String?, String?>>, useAuth: Boolean): List<VideoCardItem> = coroutineScope {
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
                val header = detailJson?.optJSONObject("overlay")?.optJSONObject("reelPlayerOverlayRenderer")
                    ?.optJSONObject("reelPlayerHeaderSupportedRenderers")?.optJSONObject("reelPlayerHeaderRenderer")
                val title = extractText(header?.opt("reelTitleText")) ?: "Short #${idx + 1}"
                val author = extractText(header?.opt("channelTitleText"))
                val channelId = header?.optJSONObject("channelNavigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("UC") }
                if (isBlockedAdOrSponsored(author, title, detailJson?.toString(), channelId) || isKidsCartoonNoise(title, author)) return@async null
                val thumbArr = detailJson?.optJSONObject("replacementEndpoint")?.optJSONObject("reelWatchEndpoint")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                val thumb = pickBestThumbUrl(thumbArr, videoId, isShorts = true)
                    ?: VideoCardItem.upgradeThumbnailUrl(seedThumb, videoId, isShorts = true)
                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                VideoCardItem(
                    id = "short_$videoId",
                    videoId = videoId,
                    title = title,
                    subtitle = author.orEmpty(),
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

    suspend fun loadShorts(): ShortsFeedPage {
        ensureAuthReady()
        val signed = signIn.isSigned
        val emitted = runCatching { content.shortsObserve.awaitAllEmissions() }.getOrDefault(emptyList())
        val items = emitted.flatMap { mapGroupItems(it) }
            .filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) || isKidsCartoonNoise(it.title, it.author) }
            .distinctBy { it.videoId ?: it.id }
            .map { it.copy(isShorts = true, raw = null) }
        if (items.isNotEmpty()) {
            return ShortsFeedPage(items, null, emitted.lastOrNull { it.nextPageKey != null }, signed)
        }
        val (_, seedJson) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/reel/reel_item_watch?prettyPrint=false",
            clientName = if (signed) "TVHTML5" else "WEB",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = """"disablePlayerResponse":true,"inputType":"REEL_WATCH_INPUT_TYPE_SEEDLESS","params":"CA8%3D"""",
            useAuthIfSigned = signed
        )
        val ep = seedJson?.optJSONObject("replacementEndpoint")?.optJSONObject("reelWatchEndpoint")
        val vid = ep?.optString("videoId")?.takeIf { it.isNotBlank() }
        val enriched = if (vid != null) enrichReelWatchItems(listOf(Triple(vid, ep.optString("params"), null)), signed) else emptyList()
        val cont = seedJson?.optString("sequenceContinuation")?.takeIf { it.isNotBlank() }
        return ShortsFeedPage(enriched, cont, null, signed)
    }

    suspend fun loadMoreShorts(reelContinuation: String?, legacyGroup: MediaGroup?): ShortsFeedPage {
        if (legacyGroup?.nextPageKey != null) {
            val next = runCatching { content.continueGroupObserve(legacyGroup).awaitSingleOrNull() }.getOrNull()
            if (next != null) {
                val filtered = mapGroupItems(next)
                    .filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) || isKidsCartoonNoise(it.title, it.author) }
                    .map { it.copy(isShorts = true, raw = null) }
                return ShortsFeedPage(filtered, null, next, signIn.isSigned)
            }
        }
        return ShortsFeedPage(emptyList(), null, null, signIn.isSigned)
    }

    // ---------- Subscriptions, Library, History, Playlists, Channel ----------
    suspend fun loadSubscriptions(): Pair<List<VideoCardItem>, MediaGroup?> {
        ensureAuthReady()
        val first = runCatching { content.subscriptionsObserve.awaitSingleOrNull() }.getOrNull()
        val collected = mutableListOf<VideoCardItem>()
        if (first != null) {
            collected.addAll(mapGroupItems(first).map { it.withoutRaw() })
        }
        var cursor: MediaGroup? = first
        var pages = 0
        while (cursor?.nextPageKey != null && pages < 5) {
            val next = runCatching { content.continueGroupObserve(cursor!!).awaitSingleOrNull() }.getOrNull() ?: break
            val nextItems = mapGroupItems(next).map { it.withoutRaw() }
            if (nextItems.isEmpty()) break
            collected.addAll(nextItems)
            cursor = next
            pages++
        }
        if (collected.size < 12 && signIn.isSigned) {
            val (tvSubs, _) = fetchTvBrowsePage(browseId = "FEsubscriptions")
            collected.addAll(tvSubs)
        }
        return collected.filter { !it.isChannel }.distinctBy { it.videoId ?: it.id } to cursor
    }

    suspend fun loadSubscribedChannels(): List<VideoCardItem> {
        ensureAuthReady()
        suspend fun collectAllPages(seed: MediaGroup?): List<VideoCardItem> {
            if (seed == null) return emptyList()
            val list = mutableListOf<VideoCardItem>()
            fun mapChannelBatch(grp: MediaGroup?): List<VideoCardItem> =
                mapGroupItems(grp).map { card ->
                    val isNew = card.raw?.hasNewContent() == true
                    card.copy(isChannel = true, params = if (isNew) "NEW" else card.params)
                }
            list.addAll(mapChannelBatch(seed))
            var cur = seed
            var pages = 0
            while (cur?.nextPageKey != null && pages < 8) {
                val next = runCatching { content.continueGroupObserve(cur!!).awaitSingleOrNull() }.getOrNull() ?: break
                val batch = mapChannelBatch(next)
                if (batch.isEmpty()) break
                list.addAll(batch)
                cur = next
                pages++
            }
            return list
        }
        val byNew = collectAllPages(runCatching { content.subscribedChannelsByNewContentObserve.awaitSingleOrNull() }.getOrNull())
        val byName = collectAllPages(runCatching { content.subscribedChannelsByNameObserve.awaitSingleOrNull() }.getOrNull())
        val byGuide = if (byNew.isEmpty() && byName.isEmpty()) {
            collectAllPages(runCatching { content.subscribedChannelsObserve.awaitSingleOrNull() }.getOrNull())
        } else emptyList()
        val merged = (byNew + byName + byGuide).toMutableList()
        if (merged.size < 150 && signIn.isSigned) {
            var (tvChans, cont) = fetchTvBrowsePage(browseId = "FEchannels")
            merged.addAll(tvChans.filter { it.isChannel || !it.channelId.isNullOrBlank() || !it.reloadPageKey.isNullOrBlank() })
            var fePages = 0
            while (!cont.isNullOrBlank() && fePages < 4 && merged.size < 300) {
                val (moreChans, nextCont) = fetchTvBrowsePage(continuationToken = cont)
                if (moreChans.isEmpty()) break
                merged.addAll(moreChans.filter { it.isChannel || !it.channelId.isNullOrBlank() || !it.reloadPageKey.isNullOrBlank() })
                cont = nextCont
                fePages++
            }
        }
        return merged
            .filter { !it.channelId.isNullOrBlank() || !it.reloadPageKey.isNullOrBlank() || it.isChannel }
            .distinctBy { it.channelId ?: it.reloadPageKey ?: it.title.lowercase() }
    }

    suspend fun loadHistory(): HistoryFeedPage {
        ensureAuthReady()
        val group = runCatching { content.historyObserve.awaitSingleOrNull() }.getOrNull()
        val remote = mutableListOf<VideoCardItem>()
        remote.addAll(mapGroupItems(group).map { it.withoutRaw() })
        var cursor = group
        var pages = 0
        while (cursor?.nextPageKey != null && pages < 2 && remote.size < 45) {
            val next = runCatching { content.continueGroupObserve(cursor!!).awaitSingleOrNull() }.getOrNull() ?: break
            val nextItems = mapGroupItems(next).map { it.withoutRaw() }
            if (nextItems.isEmpty()) break
            remote.addAll(nextItems)
            cursor = next
            pages++
        }
        if (remote.isEmpty() && signIn.isSigned) {
            val (tvHist, _) = fetchTvBrowsePage(browseId = "FEhistory")
            remote.addAll(tvHist.filter { !it.isChannel && !it.videoId.isNullOrBlank() })
        }
        val local = prefs.state.value.watchHistoryVideos
        val combined = (local + remote).distinctBy { it.videoId ?: it.id }
        val sections = if (combined.isNotEmpty()) listOf(FeedShelf("Watch History", combined, group)) else emptyList()
        return HistoryFeedPage(combined, group, cursor?.nextPageKey, sections)
    }

    suspend fun loadWatchLaterVideosSynced(): List<VideoCardItem> {
        ensureAuthReady()
        val local = prefs.state.value.watchLaterVideos
        val remote = if (signIn.isSigned) {
            val (wl, _) = fetchTvBrowsePage(browseId = "VLWL")
            wl.filter { !it.isChannel && !it.videoId.isNullOrBlank() }.map { it.withoutRaw() }
        } else emptyList()
        return (local + remote).distinctBy { it.videoId ?: it.id }
    }

    suspend fun loadLikedVideosSynced(): List<VideoCardItem> {
        ensureAuthReady()
        if (!signIn.isSigned) return emptyList()
        val (liked, _) = fetchTvBrowsePage(browseId = "VLLL")
        return liked.filter { !it.isChannel && !it.videoId.isNullOrBlank() }.map { it.withoutRaw() }
    }

    suspend fun loadPlaylists(): List<FeedShelf> {
        ensureAuthReady()
        val out = mutableListOf<FeedShelf>()
        val seenTitles = mutableSetOf<String>()
        val rows = runCatching { content.playlistRowsObserve.awaitSingleOrNull() }.getOrNull().orEmpty()
        rows.forEach { g ->
            val items = mapGroupItems(g)
            val title = g.title?.takeIf { it.isNotBlank() } ?: "Playlist"
            if (items.isNotEmpty() && seenTitles.add(title.lowercase())) {
                out.add(FeedShelf(title, items, g))
            }
        }
        if (out.isEmpty()) {
            val single = runCatching { content.playlistsObserve.awaitSingleOrNull() }.getOrNull()
            if (single != null) {
                val items = mapGroupItems(single)
                val title = single.title?.takeIf { it.isNotBlank() } ?: "Your Playlists"
                if (items.isNotEmpty() && seenTitles.add(title.lowercase())) {
                    out.add(FeedShelf(title, items, single))
                }
            }
        }
        if (signIn.isSigned && out.size < 2) {
            val (libShelves, _) = fetchTvBrowseShelves(browseId = "FElibrary")
            libShelves.forEach { s ->
                val clean = s.items.filter { !it.isChannel }
                if (clean.isNotEmpty() && seenTitles.add(s.title.lowercase())) {
                    out.add(s.copy(items = clean))
                }
            }
            val (plAgg, _) = fetchTvBrowseShelves(browseId = "FEplaylist_aggregation")
            plAgg.forEach { s ->
                val clean = s.items.filter { !it.isChannel }
                if (clean.isNotEmpty() && seenTitles.add(s.title.lowercase())) {
                    out.add(s.copy(items = clean))
                }
            }
        }
        return out
    }

    suspend fun loadPlaylistVideos(playlistItem: VideoCardItem): List<VideoCardItem> {
        ensureAuthReady()
        val tracks = mutableListOf<VideoCardItem>()
        val seen = mutableSetOf<String>()
        fun addTrack(item: VideoCardItem) {
            val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return
            if (seen.add(vid)) tracks.add(item.copy(isPlaylist = false, playlistId = item.playlistId ?: playlistItem.playlistId))
        }
        if (!playlistItem.videoId.isNullOrBlank()) addTrack(playlistItem)
        playlistItem.raw?.let { raw ->
            val grp = runCatching { content.getGroupObserve(raw).awaitSingleOrNull() }.getOrNull()
            mapGroupItems(grp).forEach { addTrack(it.withoutRaw()) }
        }
        val pid = playlistItem.playlistId?.takeIf { it.isNotBlank() }
        if (pid != null && tracks.size < 15) {
            val browseId = if (pid.startsWith("VL") || pid.startsWith("MPRE")) pid else "VL$pid"
            val (tvTracks, cont) = fetchTvBrowsePage(browseId = browseId)
            tvTracks.forEach { addTrack(it) }
            if (!cont.isNullOrBlank() && tracks.size < 40) {
                val (moreTracks, _) = fetchTvBrowsePage(continuationToken = cont)
                moreTracks.forEach { addTrack(it) }
            }
        }
        return tracks
    }

    private data class NewsFetchBundle(
        val subFeedVideos: List<VideoCardItem>,
        val stateMain: List<VideoCardItem>,
        val stateAlt: List<VideoCardItem>,
        val countryNational: List<VideoCardItem>,
        val countryLive: List<VideoCardItem>,
        val channels: List<VideoCardItem>
    )

    private fun resolveNewsCountryCode(country: String): String {
        val c = country.trim().lowercase()
        return when {
            c == "india" || c == "in" -> "IN"
            c.contains("united states") || c == "usa" || c == "us" -> "US"
            c.contains("united kingdom") || c == "uk" || c == "gb" -> "GB"
            c == "canada" || c == "ca" -> "CA"
            c == "australia" || c == "au" -> "AU"
            c == "bangladesh" || c == "bd" -> "BD"
            c == "nepal" || c == "np" -> "NP"
            c == "germany" || c == "de" -> "DE"
            c == "france" || c == "fr" -> "FR"
            c == "japan" || c == "jp" -> "JP"
            c == "singapore" || c == "sg" -> "SG"
            c.contains("emirates") || c == "uae" || c == "ae" -> "AE"
            else -> GlobalPreferences.sInstance?.preferredCountry?.takeIf { it.isNotBlank() } ?: "IN"
        }
    }

    data class ChannelDetailsResult(
        val title: String,
        val handle: String?,
        val subscriberCount: String?,
        val description: String?,
        val avatarUrl: String?,
        val bannerUrl: String?,
        val isSubscribed: Boolean,
        val shelves: List<FeedShelf>
    )

    suspend fun loadChannelDetails(channelId: String?, fallbackCard: VideoCardItem? = null): ChannelDetailsResult = coroutineScope {
        val resolvedId = channelId?.takeIf { it.isNotBlank() } ?: fallbackCard?.channelId
        val shelvesJob = async(Dispatchers.IO) {
            when {
                fallbackCard != null -> loadChannelForSubscription(fallbackCard)
                !resolvedId.isNullOrBlank() -> loadChannel(resolvedId)
                else -> emptyList()
            }
        }
        val headerJob = async(Dispatchers.IO) {
            if (resolvedId.isNullOrBlank() || !resolvedId.startsWith("UC")) null
            else {
                val (_, json) = postInnertubeRaw(
                    url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                    clientName = "WEB",
                    clientVer = "2.20250101.00.00",
                    referer = "https://www.youtube.com/channel/$resolvedId",
                    extraJson = """"browseId":"$resolvedId"""",
                    useAuthIfSigned = true
                )
                json
            }
        }

        val rawShelves = shelvesJob.await()
        val json = headerJob.await()

        var title = fallbackCard?.title.orEmpty()
        var handle: String? = null
        var subscriberCount: String? = fallbackCard?.subtitle?.takeIf { it.contains("sub", true) }
        var description: String? = null
        var avatarUrl: String? = fallbackCard?.thumbnailUrl
        var bannerUrl: String? = null
        var isSubscribed = false

        if (json != null) {
            val header = json.optJSONObject("header")
            val c4 = header?.optJSONObject("c4TabbedHeaderRenderer")
            val ph = header?.optJSONObject("pageHeaderRenderer")
            val phVm = ph?.optJSONObject("content")?.optJSONObject("pageHeaderViewModel")
            val chMeta = json.optJSONObject("metadata")?.optJSONObject("channelMetadataRenderer")

            title = ph?.optString("pageTitle")?.takeIf { it.isNotBlank() }
                ?: c4?.optString("title")?.takeIf { it.isNotBlank() }
                ?: chMeta?.optString("title")?.takeIf { it.isNotBlank() }
                ?: title
            description = extractText(phVm?.optJSONObject("description")?.optJSONObject("descriptionPreviewViewModel")?.opt("description"))
                ?: phVm?.optJSONObject("description")?.optJSONObject("descriptionPreviewViewModel")?.optJSONObject("description")?.optString("content")?.takeIf { it.isNotBlank() }
                ?: chMeta?.optString("description")?.takeIf { it.isNotBlank() }

            val bannerArr = c4?.optJSONObject("banner")?.optJSONArray("thumbnails")
                ?: phVm?.optJSONObject("banner")?.optJSONObject("imageBannerViewModel")?.optJSONObject("image")?.optJSONArray("sources")
            bannerUrl = pickBestThumbUrl(bannerArr, null)

            val avatarArr = c4?.optJSONObject("avatar")?.optJSONArray("thumbnails")
                ?: phVm?.optJSONObject("image")?.optJSONObject("decoratedAvatarViewModel")?.optJSONObject("avatar")?.optJSONObject("avatarViewModel")?.optJSONObject("image")?.optJSONArray("sources")
                ?: chMeta?.optJSONObject("avatar")?.optJSONArray("thumbnails")
            avatarUrl = pickBestThumbUrl(avatarArr, null) ?: avatarUrl

            handle = extractText(c4?.opt("channelHandleText"))
            subscriberCount = extractText(c4?.opt("subscriberCountText")) ?: subscriberCount

            val metaRows = phVm?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")?.optJSONArray("metadataRows")
            if (metaRows != null) {
                for (r in 0 until metaRows.length()) {
                    val parts = metaRows.optJSONObject(r)?.optJSONArray("metadataParts") ?: continue
                    for (p in 0 until parts.length()) {
                        val txt = extractText(parts.optJSONObject(p)?.opt("text")) ?: continue
                        if (txt.startsWith("@")) handle = txt
                        else if (txt.contains("subscriber", ignoreCase = true)) subscriberCount = txt
                    }
                }
            }

            fun findSubscribedFlag(node: Any?): Boolean? {
                when (node) {
                    is JSONObject -> {
                        node.optJSONObject("subscribeButtonRenderer")?.let { return it.optBoolean("subscribed", false) }
                        node.optJSONObject("subscribeButtonViewModel")?.let { vm ->
                            if (vm.has("subscribedState")) return vm.optBoolean("subscribedState", false)
                            val subText = vm.optString("subscribedButtonText").ifBlank { "" }
                            if (vm.has("subscribeButtonState") && subText.isNotBlank()) return vm.optBoolean("isSubscribed", false)
                        }
                        val keys = node.keys()
                        while (keys.hasNext()) {
                            findSubscribedFlag(node.opt(keys.next()))?.let { return it }
                        }
                    }
                    is JSONArray -> for (i in 0 until node.length()) {
                        findSubscribedFlag(node.opt(i))?.let { return it }
                    }
                }
                return null
            }
            isSubscribed = findSubscribedFlag(json) ?: run {
                if (resolvedId != null && signIn.isSigned) {
                    loadSubscribedChannels().any { ch -> ch.channelId == resolvedId }
                } else false
            }
        }

        val finalShelves = mutableListOf<FeedShelf>()
        val seenIds = mutableSetOf<String>()
        rawShelves.forEach { shelf ->
            val items = shelf.items.filter { !it.isChannel && seenIds.add(it.playlistId?.let { p -> "pl_$p" } ?: it.videoId ?: it.id) }
            if (items.isNotEmpty()) finalShelves.add(shelf.copy(items = items))
        }
        ChannelDetailsResult(
            title = title.ifBlank { "Channel" },
            handle = handle,
            subscriberCount = subscriberCount,
            description = description,
            avatarUrl = avatarUrl,
            bannerUrl = bannerUrl,
            isSubscribed = isSubscribed,
            shelves = finalShelves
        )
    }

    suspend fun loadChannel(channelId: String): List<FeedShelf> {
        val groups = runCatching { content.getChannelObserve(channelId).awaitSingleOrNull() }.getOrNull().orEmpty()
        val shelves = groups.mapNotNull { g ->
            val items = mapGroupItems(g)
            if (items.isEmpty()) null else FeedShelf(g.title ?: "Videos", items, g)
        }
        if (shelves.isNotEmpty()) return shelves
        val (fallback, _) = fetchTvBrowsePage(browseId = channelId)
        return if (fallback.isNotEmpty()) listOf(FeedShelf("Videos", fallback, null)) else emptyList()
    }

    suspend fun loadChannelForSubscription(channelCard: VideoCardItem): List<FeedShelf> {
        val cid = channelCard.channelId?.takeIf { it.isNotBlank() }
        if (cid != null) {
            val s = loadChannel(cid)
            if (s.isNotEmpty()) return s
        }
        channelCard.raw?.let { raw ->
            val grp = runCatching { content.getGroupObserve(raw).awaitSingleOrNull() }.getOrNull()
            val items = mapGroupItems(grp).map { it.withoutRaw() }
            if (items.isNotEmpty()) return listOf(FeedShelf(grp?.title ?: channelCard.title, items, grp))
        }
        val rk = channelCard.reloadPageKey?.takeIf { it.isNotBlank() }
        if (rk != null) {
            val (shelves, _) = fetchTvBrowseShelves(continuationToken = rk)
            if (shelves.isNotEmpty()) return shelves
            val (items, _) = fetchTvBrowsePage(continuationToken = rk)
            if (items.isNotEmpty()) return listOf(FeedShelf(channelCard.title, items, null))
        }
        return emptyList()
    }

    suspend fun getUserLocationCountryAndState(): Pair<String, String?> {
        val manualCountry = prefs.state.value.newsCountry.trim()
        val manualState = prefs.state.value.newsState.trim()
        if (manualCountry.isNotBlank() || manualState.isNotBlank()) {
            val effectiveCountry = manualCountry.ifBlank { "India" }
            val effectiveState = manualState.takeIf { it.isNotBlank() }
            return effectiveCountry to effectiveState
        }
        cachedLocationCountryState?.let { return it }
        val resolved = withContext(Dispatchers.IO) {
            val gpCode = GlobalPreferences.sInstance?.preferredCountry?.takeIf { it.isNotBlank() }
                ?: Locale.getDefault().country.takeIf { it.isNotBlank() }
                ?: "IN"
            val localeCountry = runCatching { Locale("", gpCode).displayCountry }.getOrNull().orEmpty().ifBlank { "India" }
            val geo = runCatching {
                val req = Request.Builder().url("https://ipwho.is/").build()
                OkHttpManager.instance().client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body()?.string() ?: return@use null
                    val obj = JSONObject(body)
                    if (!obj.optBoolean("success", false)) return@use null
                    val c = obj.optString("country").takeIf { it.isNotBlank() } ?: localeCountry
                    val r = obj.optString("region").takeIf { it.isNotBlank() }
                        ?: obj.optString("city").takeIf { it.isNotBlank() }
                    c to r
                }
            }.getOrNull() ?: runCatching {
                val req = Request.Builder().url("https://ipapi.co/json/").build()
                OkHttpManager.instance().client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body()?.string() ?: return@use null
                    val obj = JSONObject(body)
                    val c = obj.optString("country_name").takeIf { it.isNotBlank() } ?: localeCountry
                    val r = obj.optString("region").takeIf { it.isNotBlank() }
                    c to r
                }
            }.getOrNull()
            geo ?: (localeCountry to null)
        }
        cachedLocationCountryState = resolved
        return resolved
    }

    suspend fun getPersonalMusicSongs(limit: Int = 25): List<VideoCardItem> {
        fun sanitizeTrack(v: VideoCardItem): VideoCardItem {
            val cleanDur = v.durationText?.takeUnless { it.equals("Mix", ignoreCase = true) || it.equals("Playlist", ignoreCase = true) }
            return v.copy(isPlaylist = false, durationText = cleanDur)
        }
        val localFrequent = prefs.getFrequentMusicSongs(limit).filter { !isNonMusicClipNoise(it) }.map(::sanitizeTrack)
        val localHistSongs = prefs.state.value.watchHistoryVideos.filter { isLikelyMusicItem(it) }.map(::sanitizeTrack)
        val combinedLocal = (localFrequent + localHistSongs).distinctBy { it.videoId }
        if (combinedLocal.size >= 15 || !signIn.isSigned) {
            cachedPersonalMusicPool = combinedLocal.take(limit)
            return cachedPersonalMusicPool
        }
        if (cachedPersonalMusicPool.size >= 10) {
            return (localFrequent + cachedPersonalMusicPool).distinctBy { it.videoId }.take(limit)
        }
        return withContext(Dispatchers.IO) {
            val seen = mutableSetOf<String>()
            val out = mutableListOf<VideoCardItem>()
            (localFrequent + localHistSongs).forEach {
                val vid = it.videoId ?: return@forEach
                if (!it.isPlaylist && !it.isShorts && seen.add(vid)) out.add(sanitizeTrack(it))
            }
            val histGrp = runCatching { content.historyObserve.awaitSingleOrNull() }.getOrNull()
            mapGroupItems(histGrp).filter { !it.isPlaylist && !it.isShorts && !it.isChannel && isLikelyMusicItem(it) }.forEach {
                val vid = it.videoId ?: return@forEach
                if (seen.add(vid)) out.add(sanitizeTrack(it.withoutRaw()))
            }
            val (likedMusic, _) = fetchTvBrowsePage(browseId = "VLLM")
            likedMusic.filter { !it.isPlaylist && !it.isShorts && !it.isChannel && !isNonMusicClipNoise(it) }.forEach {
                val vid = it.videoId ?: return@forEach
                if (seen.add(vid)) out.add(sanitizeTrack(it))
            }
            cachedPersonalMusicPool = out.take(limit)
            cachedPersonalMusicPool
        }
    }

    // ---------- Search (Official TVHTML5 Multi-Shelf + Continuation) ----------
    suspend fun searchPaged(query: String, continuationToken: String? = null): SearchResultPage {
        val extra = if (!continuationToken.isNullOrBlank()) """"continuation":${JSONObject.quote(continuationToken)}"""
        else """"query":${JSONObject.quote(query)}"""
        val (_, tvJson) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            clientName = "TVHTML5",
            clientVer = "7.20250101.00.00",
            referer = "https://www.youtube.com/tv",
            extraJson = extra,
            useAuthIfSigned = signIn.isSigned
        )
        if (tvJson != null) {
            val extractedShelves = mutableListOf<FeedShelf>()
            val seen = mutableSetOf<String>()
            fun walkSearchShelves(node: Any?) {
                when (node) {
                    is JSONObject -> {
                        val shelfObj = node.optJSONObject("shelfRenderer")
                        if (shelfObj != null) {
                            val sTitle = extractText(shelfObj.opt("title")).orEmpty()
                            val sItems = mutableListOf<VideoCardItem>()
                            walkBrowseVideosInOrder(shelfObj, sItems, mutableSetOf())
                            val clean = sItems.filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
                            if (clean.isNotEmpty()) {
                                clean.forEach { v -> seen.add(v.channelId?.let { c -> if (v.isChannel) "ch_$c" else null } ?: v.playlistId?.let { p -> if (v.isPlaylist) "pl_$p" else null } ?: v.videoId ?: v.id) }
                                extractedShelves.add(FeedShelf(sTitle.ifBlank { "Results" }, clean, null))
                            }
                            return
                        }
                        val keys = node.keys()
                        while (keys.hasNext()) walkSearchShelves(node.opt(keys.next()))
                    }
                    is JSONArray -> for (i in 0 until node.length()) walkSearchShelves(node.opt(i))
                }
            }
            walkSearchShelves(tvJson)
            val flat = mutableListOf<VideoCardItem>()
            walkBrowseVideosInOrder(tvJson, flat, mutableSetOf())
            val cleanFlat = flat.filterNot { isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) }
            val leftover = cleanFlat.filter { v ->
                val k = v.channelId?.let { c -> if (v.isChannel) "ch_$c" else null } ?: v.playlistId?.let { p -> if (v.isPlaylist) "pl_$p" else null } ?: v.videoId ?: v.id
                seen.add(k)
            }
            if (leftover.isNotEmpty()) {
                val label = if (extractedShelves.isEmpty() && continuationToken == null) "Search results for \"$query\"" else "More results"
                extractedShelves.add(FeedShelf(label, leftover, null))
            }
            val nextCont = findNextContinuationToken(tvJson)
            if (extractedShelves.isNotEmpty()) {
                return SearchResultPage(extractedShelves, cleanFlat.distinctBy { it.channelId?.let { c -> if (it.isChannel) "ch_$c" else null } ?: it.videoId ?: it.id }, nextCont)
            }
        }

        if (continuationToken == null) {
            val (legacyFlat, _, legacyCont) = search(query)
            if (legacyFlat.isNotEmpty()) {
                val shelves = buildList {
                    val channelsAndPl = legacyFlat.filter { it.isChannel || it.isPlaylist }
                    val shorts = legacyFlat.filter { it.isShorts }
                    val videos = legacyFlat.filter { !it.isChannel && !it.isPlaylist && !it.isShorts }
                    if (videos.isNotEmpty()) add(FeedShelf("Search results for \"$query\"", videos.take(12), null))
                    if (channelsAndPl.isNotEmpty()) add(FeedShelf("Channels & Playlists", channelsAndPl, null))
                    if (videos.size > 12) add(FeedShelf("More videos", videos.drop(12), null))
                    if (shorts.isNotEmpty()) add(FeedShelf("Shorts", shorts, null))
                }
                return SearchResultPage(shelves, legacyFlat, legacyCont)
            }
        }
        return SearchResultPage(emptyList(), emptyList(), null)
    }

    suspend fun search(query: String): Triple<List<VideoCardItem>, MediaGroup?, String?> {
        val (_, json) = postInnertubeRaw(
            url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            clientName = "WEB",
            clientVer = "2.20250101.00.00",
            referer = "https://www.youtube.com/",
            extraJson = """"query":${JSONObject.quote(query)}""",
            useAuthIfSigned = false
        )
        val out = mutableListOf<VideoCardItem>()
        if (json != null) walkBrowseVideosInOrder(json, out, mutableSetOf())
        if (out.isNotEmpty()) {
            return Triple(out.distinctBy { it.videoId ?: it.id }, null, findNextContinuationToken(json))
        }
        val groups = runCatching { content.getSearchObserve(query).awaitSingleOrNull() }.getOrNull().orEmpty()
        return Triple(groups.flatMap { mapGroupItems(it) }, groups.firstOrNull(), null)
    }

    // ---------- Playback Formats & Enrichment ----------
    fun getCachedFormatInfo(videoId: String): MediaItemFormatInfo? =
        synchronized(formatCache) { formatCache.get(videoId) }?.takeIf { !it.isUnplayable }

    suspend fun loadFormatInfo(item: VideoCardItem): MediaItemFormatInfo? {
        val vid = item.videoId
        if (!vid.isNullOrBlank()) {
            synchronized(formatCache) { formatCache.get(vid) }?.let { if (!it.isUnplayable) return it }
        }
        val fetched = runCatching {
            when {
                !item.clickTrackingParams.isNullOrBlank() && item.videoId != null ->
                    mediaItem.getFormatInfoObserve(item.videoId, item.clickTrackingParams).awaitSingleOrNull()
                item.videoId != null ->
                    mediaItem.getFormatInfoObserve(item.videoId).awaitSingleOrNull()
                else -> item.raw?.let { mediaItem.getFormatInfoObserve(it).awaitSingleOrNull() }
            }
        }.getOrNull() ?: item.videoId?.let { runCatching { mediaItem.getFormatInfoObserve(it).awaitSingleOrNull() }.getOrNull() }

        if (fetched != null && !fetched.isUnplayable && !vid.isNullOrBlank()) {
            synchronized(formatCache) { formatCache.put(vid, fetched) }
        }
        return fetched
    }

    suspend fun prefetchFormatInfo(item: VideoCardItem) {
        val vid = item.videoId?.takeIf { it.isNotBlank() } ?: return
        synchronized(formatCache) { if (formatCache.get(vid) != null) return }
        if (!prefetchInFlight.add(vid)) return
        try {
            loadFormatInfo(item)
        } finally {
            prefetchInFlight.remove(vid)
        }
    }

    fun clearFormatCache() {
        synchronized(formatCache) { formatCache.evictAll() }
    }

    suspend fun loadVideoEnrichment(
        videoId: String,
        rawItem: MediaItem?,
        includeHeavyDetails: Boolean = true,
        musicOnlySuggestions: Boolean = false,
        contentCategory: HomeCategory = if (musicOnlySuggestions) HomeCategory.MUSIC else HomeCategory.ALL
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
            val rawGroups = if (includeHeavyDetails) m.suggestions.orEmpty() else emptyList()
            val mappedShelves = mutableListOf<FeedShelf>()
            if (includeHeavyDetails && contentCategory == HomeCategory.MUSIC) {
                val radioSeen = mutableSetOf(videoId)
                val seedCard = VideoCardItem(
                    id = videoId, videoId = videoId, title = m.title.orEmpty(), subtitle = "",
                    author = m.author, channelId = m.channelId, channelUrl = null,
                    thumbnailUrl = null, durationText = null, durationMs = 0L, percentWatched = 0,
                    isLive = false, isUpcoming = false, isShorts = false, isChannel = false,
                    isPlaylist = false, playlistId = null, playlistIndex = 0,
                    clickTrackingParams = null, reloadPageKey = null, params = null
                )
                val radioSongs = fetchMusicRadioBatch(seedCard, radioSeen)
                    .filter { !it.isPlaylist && !it.isShorts && !it.isChannel && !it.videoId.isNullOrBlank() }
                val personalSongs = getPersonalMusicSongs(limit = 22)
                    .filter { it.videoId != null && !it.isPlaylist && !it.isShorts && !it.isChannel && radioSeen.add(it.videoId) }
                // Blend personalized RD Mix with the user's most-listened/favorite songs
                val blendedUpNext = buildList {
                    val maxLen = maxOf(radioSongs.size, personalSongs.size)
                    for (i in 0 until maxLen) {
                        radioSongs.getOrNull(i)?.let { add(it) }
                        if (i % 2 == 0) personalSongs.getOrNull(i / 2)?.let { add(it) }
                    }
                    personalSongs.forEach { if (!contains(it)) add(it) }
                }.distinctBy { it.videoId ?: it.id }

                if (blendedUpNext.isNotEmpty()) {
                    mappedShelves.add(FeedShelf("Up Next • Songs", blendedUpNext, null))
                }
                if (personalSongs.isNotEmpty()) {
                    mappedShelves.add(FeedShelf("Your Most Listened & Favorites", personalSongs, null))
                }
            }
            rawGroups.forEachIndexed { idx, grp ->
                val rawMapped = mapGroupItems(grp).distinctBy { it.videoId ?: it.id }.map { it.withoutRaw() }
                val filtered = when (contentCategory) {
                    HomeCategory.MUSIC -> rawMapped.filter { !it.isPlaylist && !it.isShorts && !it.isChannel && isLikelyMusicItem(it) }
                    HomeCategory.KIDS -> rawMapped.filter { isKidsSafeVideo(it) }
                    HomeCategory.NEWS -> rawMapped.filter { isLikelyNewsItem(it) }
                    else -> rawMapped.filter { !it.isPlaylist && !it.isChannel }
                }
                if (filtered.isNotEmpty()) {
                    val shelfTitle = when (contentCategory) {
                        HomeCategory.MUSIC -> if (mappedShelves.isEmpty() && idx == 0) "Up Next • Songs" else "More Songs"
                        HomeCategory.KIDS -> if (idx == 0) "Up Next for Kids" else "More for Kids"
                        HomeCategory.NEWS -> if (idx == 0) "Up Next • News" else "More News"
                        else -> grp.title?.takeIf { it.isNotBlank() } ?: if (idx == 0) "Up Next" else "Recommended"
                    }
                    mappedShelves.add(FeedShelf(shelfTitle, filtered, null))
                }
            }
            val suggestions = mappedShelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }
            VideoDetailsUi(
                videoId = videoId,
                title = deArrow?.title?.takeIf { it.isNotBlank() } ?: m.title.orEmpty(),
                author = m.author,
                authorAvatarUrl = m.authorImageUrl,
                channelId = m.channelId,
                subscriberCount = m.subscriberCount,
                viewCount = m.viewCount ?: dislike?.viewCount?.toString(),
                publishedDate = m.publishedDate,
                description = m.description,
                likeCount = m.likeCount ?: dislike?.likeCount,
                dislikeCount = dislike?.dislikeCount ?: m.dislikeCount,
                likeStatus = m.likeStatus,
                isSubscribed = m.isSubscribed,
                isLive = m.isLive,
                commentsKey = m.commentsKey,
                liveChatKey = m.liveChatKey,
                suggestions = suggestions,
                chapters = m.chapters.orEmpty(),
                suggestionShelves = mappedShelves
            )
        }
        return Triple(details, sb, dislike)
    }

    suspend fun loadMorePlayerRelated(
        currentVideo: VideoCardItem,
        category: HomeCategory,
        pageIndex: Int,
        excludeVideoIds: MutableSet<String>
    ): List<FeedShelf> = withContext(Dispatchers.IO) {
        ensureAuthReady()
        val out = mutableListOf<FeedShelf>()
        val author = currentVideo.author?.trim().orEmpty()
        val topicKeywords = currentVideo.title
            .replace(Regex("[^A-Za-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 2 }
            .take(5)
            .joinToString(" ")

        when (category) {
            HomeCategory.MUSIC -> {
                val seeds = (listOf(currentVideo) + getPersonalMusicSongs(limit = 16)).distinctBy { it.videoId }
                val seed = seeds.getOrNull(pageIndex.mod(seeds.size.coerceAtLeast(1))) ?: currentVideo
                val radio = fetchMusicRadioBatch(seed, excludeVideoIds)
                if (radio.isNotEmpty()) {
                    out.add(FeedShelf("More Mixes & Songs", radio, null))
                }
                val q = when (pageIndex % 3) {
                    0 -> if (author.isNotBlank()) "$author hit songs" else "$topicKeywords song"
                    1 -> "trending bollywood hindi songs 2026"
                    else -> "popular romantic & lofi songs"
                }
                val searched = searchPaged(q).flatItems.filter {
                    !it.isChannel && !it.isPlaylist && !it.isShorts && !it.videoId.isNullOrBlank() &&
                        !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                        !isNonMusicClipNoise(it) &&
                        excludeVideoIds.add(it.videoId)
                }
                if (searched.isNotEmpty()) {
                    out.add(FeedShelf("Recommended Songs", searched.take(15), null))
                }
            }
            HomeCategory.KIDS -> {
                val (_, kidsShelves) = loadKidsHomePage(pageOffset = pageIndex + 2)
                kidsShelves.forEach { sh ->
                    val fresh = sh.items.filter { !it.videoId.isNullOrBlank() && excludeVideoIds.add(it.videoId) }
                    if (fresh.isNotEmpty()) out.add(sh.copy(items = fresh))
                }
            }
            HomeCategory.NEWS -> {
                val (country, state) = getUserLocationCountryAndState()
                val queries = listOfNotNull(
                    state?.let { "$it latest news live" },
                    "$country breaking news live today",
                    if (topicKeywords.isNotBlank()) "$topicKeywords news" else null
                )
                val q = queries[pageIndex.mod(queries.size)]
                val found = searchPaged(q).flatItems.filter {
                    !it.isChannel && !it.isPlaylist && !it.isShorts && !it.videoId.isNullOrBlank() &&
                        !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                        excludeVideoIds.add(it.videoId)
                }
                if (found.isNotEmpty()) {
                    val label = if (!state.isNullOrBlank() && q.contains(state, ignoreCase = true)) "$state & $country News" else "More News"
                    out.add(FeedShelf(label, found.take(15), null))
                }
            }
            else -> {
                val vid = currentVideo.videoId
                if (pageIndex == 0 && !vid.isNullOrBlank()) {
                    val (_, nextJson) = postInnertubeRaw(
                        url = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false",
                        clientName = "TVHTML5",
                        clientVer = "7.20250101.00.00",
                        referer = "https://www.youtube.com/tv",
                        extraJson = """"videoId":${JSONObject.quote(vid)}""",
                        useAuthIfSigned = signIn.isSigned
                    )
                    if (nextJson != null) {
                        val nextList = mutableListOf<VideoCardItem>()
                        walkBrowseVideosInOrder(nextJson, nextList, mutableSetOf())
                        val clean = nextList.filter {
                            !it.isChannel && !it.isPlaylist && !it.isShorts && !it.videoId.isNullOrBlank() &&
                                !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                                excludeVideoIds.add(it.videoId)
                        }
                        if (clean.isNotEmpty()) {
                            out.add(FeedShelf("More Related Videos", clean.take(15), null))
                        }
                    }
                }
                val browseShelves = if (pageIndex % 2 == 0) fetchTvBrowseShelves(browseId = "FEwhat_to_watch").first else emptyList()
                browseShelves.forEach { sh ->
                    val clean = sh.items.filter {
                        !it.isChannel && !it.isPlaylist && !it.isShorts && !it.videoId.isNullOrBlank() &&
                            !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                            excludeVideoIds.add(it.videoId)
                    }
                    if (clean.size >= 4) out.add(sh.copy(items = clean.take(15)))
                }
                if (out.isEmpty()) {
                    val fallbackQueries = listOfNotNull(
                        if (author.isNotBlank()) author else null,
                        if (topicKeywords.isNotBlank()) topicKeywords else null,
                        "trending videos india"
                    )
                    val q = fallbackQueries[pageIndex.mod(fallbackQueries.size)]
                    val searched = searchPaged(q).flatItems.filter {
                        !it.isChannel && !it.isPlaylist && !it.isShorts && !it.videoId.isNullOrBlank() &&
                            !isBlockedAdOrSponsored(it.author, it.title, null, it.channelId) &&
                            excludeVideoIds.add(it.videoId)
                    }
                    if (searched.isNotEmpty()) {
                        val title = if (author.isNotBlank() && q == author) "More from $author" else "Recommended for you"
                        out.add(FeedShelf(title, searched.take(15), null))
                    }
                }
            }
        }
        out
    }

    suspend fun loadStoryboard(videoId: String): MediaItemStoryboard? =
        runCatching { mediaItem.getStoryboardObserve(videoId).awaitSingleOrNull() }.getOrNull()

    suspend fun loadComments(key: String): Pair<List<CommentUi>, String?> {
        val group: CommentGroup = runCatching { comments.getCommentsObserve(key).awaitSingleOrNull() }.getOrNull()
            ?: return emptyList<CommentUi>() to null
        val list = group.comments.orEmpty().mapIndexedNotNull { idx, c -> if (c.isEmpty) null else CommentUi.from(c, idx) }
        return list to group.nextCommentsKey
    }

    suspend fun setLike(videoId: String, rawItem: MediaItem?, liked: Boolean): Boolean {
        if (!signIn.isSigned || videoId.isBlank()) return false
        val target = rawItem ?: YouTubeMediaItem().apply { setVideoId(videoId) }
        return runCatching {
            if (liked) mediaItem.setLikeObserve(target).awaitComplete()
            else mediaItem.removeLikeObserve(target).awaitComplete()
            true
        }.onFailure { Log.e("GSTvRepo", "setLike failed vid=$videoId", it) }.getOrDefault(false)
    }

    suspend fun setDislike(videoId: String, rawItem: MediaItem?, disliked: Boolean): Boolean {
        if (!signIn.isSigned || videoId.isBlank()) return false
        val target = rawItem ?: YouTubeMediaItem().apply { setVideoId(videoId) }
        return runCatching {
            if (disliked) mediaItem.setDislikeObserve(target).awaitComplete()
            else mediaItem.removeDislikeObserve(target).awaitComplete()
            true
        }.onFailure { Log.e("GSTvRepo", "setDislike failed vid=$videoId", it) }.getOrDefault(false)
    }

    suspend fun setSubscribe(channelId: String, subscribe: Boolean) {
        runCatching { if (subscribe) mediaItem.subscribeObserve(channelId).awaitComplete() else mediaItem.unsubscribeObserve(channelId).awaitComplete() }
    }

    suspend fun saveToWatchLater(videoId: String): Boolean {
        if (!signIn.isSigned) return false
        return runCatching {
            val playlists = mediaItem.getPlaylistsInfoObserve(videoId).awaitSingleOrNull().orEmpty()
            val wl = playlists.firstOrNull { it.playlistId == "WL" || it.title.equals("Watch later", true) }
            if (wl?.isSelected == true) return@runCatching true
            mediaItem.addToPlaylistObserve(wl?.playlistId ?: "WL", videoId).awaitComplete()
            true
        }.getOrDefault(false)
    }

    suspend fun reportHistoryPosition(videoId: String, positionSec: Float) {
        if (!signIn.isSigned) return
        runCatching { mediaItem.updateHistoryPositionObserve(videoId, positionSec).awaitComplete() }
    }

    // ---------- Multi-User Accounts & Guest ----------
    fun isSignedIn(): Boolean = signIn.isSigned

    private fun rawAccountsList() = signIn.accounts.orEmpty().filter { !it.isEmpty }

    fun getAccounts(): List<AccountUi> {
        val seenIds = mutableSetOf<Int>()
        return rawAccountsList().mapIndexed { idx, it ->
            val uiId = if (seenIds.add(it.id)) it.id else -(idx + 1)
            AccountUi(uiId, it.name.orEmpty(), it.email.orEmpty(), it.avatarImageUrl, it.isSelected)
        }
    }

    fun getSelectedAccount(): AccountUi? = signIn.selectedAccount?.takeIf { !it.isEmpty }?.let {
        AccountUi(it.id, it.name.orEmpty(), it.email.orEmpty(), it.avatarImageUrl, it.isSelected)
    }

    private fun findRawAccount(accountId: Int) =
        rawAccountsList().let { list ->
            if (accountId < 0) list.getOrNull(-accountId - 1)
            else list.firstOrNull { it.id == accountId }
        }

    fun selectAccount(accountId: Int) {
        val acc = findRawAccount(accountId) ?: return
        invalidateAuthDerivedCaches()
        signIn.selectAccount(acc)
    }

    fun switchToGuest() {
        invalidateAuthDerivedCaches()
        signIn.selectAccount(null)
    }

    fun removeAccount(accountId: Int) {
        val acc = findRawAccount(accountId) ?: return
        invalidateAuthDerivedCaches()
        signIn.removeAccount(acc)
    }

    fun startSignInDeviceCodeObserve(): Observable<String> = signIn.signInObserve()

    suspend fun clearHistory(clearRemoteAccount: Boolean = false) = withContext(Dispatchers.IO) {
        prefs.clearLocalWatchHistory()
        if (clearRemoteAccount) runCatching { content.clearHistory() }
    }

    private fun mapGroupItems(group: MediaGroup?): List<VideoCardItem> {
        val raw = group?.mediaItems ?: return emptyList()
        return raw.mapNotNull { item ->
            if (item == null) return@mapNotNull null
            val hasTarget = !item.videoId.isNullOrBlank() || !item.channelId.isNullOrBlank() ||
                !item.playlistId.isNullOrBlank() || !item.reloadPageKey.isNullOrBlank()
            if (!hasTarget || item.title.isNullOrBlank()) return@mapNotNull null
            VideoCardItem.from(item)
        }
    }
}
