package com.utube.mobile.engine

import android.content.Context
import android.content.SharedPreferences
import android.util.LruCache
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

data class ResolvedChannelMeta(
    val avatarUrl: String,
    val channelId: String? = null,
    val author: String? = null
)

/**
 * Resolves and caches channel avatars (and missing channelId/author on Home grid items)
 * asynchronously using a bounded concurrent worker queue.
 */
class ChannelAvatarRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("utube_avatars_v2", Context.MODE_PRIVATE)
    private val memoryCache = LruCache<String, String>(800)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val queuedKeys = ConcurrentHashMap.newKeySet<String>()
    private val pendingQueue = ConcurrentLinkedQueue<Pair<String, String>>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    private val pendingAliases = ConcurrentHashMap<String, String>()

    private val _avatars = MutableStateFlow<Map<String, String>>(emptyMap())
    val avatars: StateFlow<Map<String, String>> = _avatars.asStateFlow()

    private val _channelInfo = MutableStateFlow<Map<String, ResolvedChannelMeta>>(emptyMap())
    val channelInfo: StateFlow<Map<String, ResolvedChannelMeta>> = _channelInfo.asStateFlow()

    companion object {
        private const val MAX_CONCURRENT = 4
    }

    fun keyFor(item: VideoCardItem): String? {
        if (!item.channelId.isNullOrBlank()) return item.channelId
        if (!item.videoId.isNullOrBlank()) return "v:${item.videoId}"
        if (!item.author.isNullOrBlank()) return "a:${item.author.trim().lowercase()}"
        return null
    }

    fun getCachedByChannelId(channelId: String?): String? {
        val key = channelId?.takeIf { it.isNotBlank() } ?: return null
        return memoryCache.get(key) ?: prefs.getString(key, null)?.also {
            memoryCache.put(key, it)
        }
    }

    fun getCached(item: VideoCardItem): String? {
        // Prefer exact channelId or per-video resolved metadata so unrelated artists/videos never collide
        val candidates = listOfNotNull(
            item.channelId?.takeIf { it.isNotBlank() },
            item.videoId?.takeIf { it.isNotBlank() }?.let { "v:$it" }
        )
        for (key in candidates) {
            val url = memoryCache.get(key) ?: prefs.getString(key, null)?.also { memoryCache.put(key, it) }
            if (!url.isNullOrBlank()) return url
        }
        return null
    }

    fun getResolvedChannelId(item: VideoCardItem): String? {
        if (!item.channelId.isNullOrBlank()) return item.channelId
        val vid = item.videoId ?: return null
        return _channelInfo.value["v:$vid"]?.channelId
    }

    fun requestAvatar(item: VideoCardItem) {
        val key = keyFor(item) ?: return
        val videoId = item.videoId?.takeIf { it.isNotBlank() } ?: return
        enqueueFetch(key, videoId, item.author)
    }

    fun requestChannelAvatar(channelId: String?, sampleVideoId: String?) {
        val key = channelId?.takeIf { it.isNotBlank() } ?: return
        val vid = sampleVideoId?.takeIf { it.isNotBlank() } ?: return
        enqueueFetch(key, vid, null)
    }

    private fun enqueueFetch(key: String, videoId: String, author: String?) {
        if (!getCachedByChannelId(key).isNullOrBlank()) return
        if (failed.contains(key) || inFlight.contains(key) || !queuedKeys.add(key)) return
        pendingQueue.offer(key to videoId)
        if (!author.isNullOrBlank()) {
            pendingAliases[key] = "a:${author.trim().lowercase()}"
        }
        drainQueue()
    }

    private fun drainQueue() {
        while (inFlight.size < MAX_CONCURRENT) {
            val next = pendingQueue.poll() ?: break
            val (key, videoId) = next
            queuedKeys.remove(key)
            if (!getCachedByChannelId(key).isNullOrBlank()) continue
            if (!inFlight.add(key)) continue

            val service = YouTubeServiceManager.instance().mediaItemService
            service.getMetadataObserve(videoId)
                .subscribeOn(Schedulers.io())
                .subscribe(
                    { meta ->
                        inFlight.remove(key)
                        val rawUrl = meta?.authorImageUrl?.trim()
                        val normalized = rawUrl?.let { if (it.startsWith("//")) "https:$it" else it }
                        if (!normalized.isNullOrBlank()) {
                            val resolvedCid = meta.channelId?.takeIf { it.isNotBlank() }
                            val resolvedAuthor = meta.author?.takeIf { it.isNotBlank() }
                            val info = ResolvedChannelMeta(normalized, resolvedCid, resolvedAuthor)

                            storeUrl(key, normalized, info)
                            storeUrl("v:$videoId", normalized, info)
                            resolvedCid?.let { cid -> storeUrl(cid, normalized, info) }
                            resolvedAuthor?.let { a -> storeUrl("a:${a.trim().lowercase()}", normalized, info) }
                            pendingAliases.remove(key)?.let { alias -> storeUrl(alias, normalized, info) }
                        } else {
                            failed.add(key)
                        }
                        drainQueue()
                    },
                    {
                        inFlight.remove(key)
                        failed.add(key)
                        drainQueue()
                    }
                )
        }
    }

    private fun storeUrl(key: String, url: String, info: ResolvedChannelMeta) {
        memoryCache.put(key, url)
        prefs.edit().putString(key, url).apply()
        _avatars.value = _avatars.value + (key to url)
        _channelInfo.value = _channelInfo.value + (key to info)
    }
}
