package com.gstube.tv.engine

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

class ChannelAvatarRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("gstv_avatars_v1", Context.MODE_PRIVATE)
    private val memoryCache = LruCache<String, String>(600)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val queuedKeys = ConcurrentHashMap.newKeySet<String>()
    private val pendingQueue = ConcurrentLinkedQueue<Pair<String, String>>()
    private val failed = ConcurrentHashMap.newKeySet<String>()

    private val _avatars = MutableStateFlow<Map<String, String>>(emptyMap())
    val avatars: StateFlow<Map<String, String>> = _avatars.asStateFlow()

    companion object {
        private const val MAX_CONCURRENT = 4
    }

    fun getCached(item: VideoCardItem): String? {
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

    fun requestAvatar(item: VideoCardItem) {
        val key = item.channelId?.takeIf { it.isNotBlank() }
            ?: item.videoId?.takeIf { it.isNotBlank() }?.let { "v:$it" }
            ?: return
        val videoId = item.videoId?.takeIf { it.isNotBlank() } ?: return
        if (memoryCache.get(key) != null || prefs.getString(key, null) != null) return
        if (failed.contains(key) || inFlight.contains(key) || !queuedKeys.add(key)) return
        pendingQueue.offer(key to videoId)
        drainQueue()
    }

    private fun drainQueue() {
        while (inFlight.size < MAX_CONCURRENT) {
            val next = pendingQueue.poll() ?: break
            val (key, videoId) = next
            queuedKeys.remove(key)
            if (!inFlight.add(key)) continue
            YouTubeServiceManager.instance().mediaItemService.getMetadataObserve(videoId)
                .subscribeOn(Schedulers.io())
                .subscribe(
                    { meta ->
                        inFlight.remove(key)
                        val url = meta?.authorImageUrl?.let { if (it.startsWith("//")) "https:$it" else it }
                        val cid = meta?.channelId?.takeIf { it.startsWith("UC") }
                        if (!url.isNullOrBlank()) {
                            memoryCache.put(key, url)
                            cid?.let { memoryCache.put(it, url) }
                            prefs.edit().apply {
                                putString(key, url)
                                cid?.let { putString(it, url) }
                            }.apply()
                            val updates = buildMap {
                                put(key, url)
                                cid?.let { put(it, url) }
                            }
                            _avatars.value = _avatars.value + updates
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
}
