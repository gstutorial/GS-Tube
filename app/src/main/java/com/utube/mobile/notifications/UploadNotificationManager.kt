package com.utube.mobile.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.sharedutils.okhttp.OkHttpManager
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.utube.mobile.MainActivity
import com.utube.mobile.R
import com.utube.mobile.engine.VideoCardItem
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class UploadNotificationItem(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val channelId: String?,
    val thumbnailUrl: String?,
    val timestampMs: Long,
    val isRead: Boolean = false,
    val isShorts: Boolean = false
)

object UploadNotificationManager {
    const val UPLOAD_CHANNEL_ID = "utube_uploads"
    const val EXTRA_VIDEO_ID = "extra_open_video_id"
    const val EXTRA_VIDEO_TITLE = "extra_open_video_title"
    const val EXTRA_VIDEO_AUTHOR = "extra_open_video_author"
    const val EXTRA_VIDEO_THUMB = "extra_open_video_thumb"
    const val EXTRA_IS_SHORTS = "extra_open_is_shorts"

    private const val PREFS_NAME = "utube_upload_notifications"
    private const val KEY_SEEN_IDS = "seen_ids"
    private const val KEY_HISTORY = "history"
    private const val KEY_MUTED_CHANNELS = "muted_channels"
    private const val KEY_MUTED_AUTHORS = "muted_authors"
    private const val KEY_CHANNEL_AUTHORS = "channel_authors_json"
    private const val KEY_LOCAL_SUBS = "local_sub_channels_json"
    private const val KEY_SEEDED_CHANNELS = "seeded_channels"
    private const val KEY_SUBS_SEEDED = "subs_baseline_seeded"
    private const val KEY_BASELINE_VERSION = "baseline_version"
    private const val CURRENT_BASELINE_VERSION = 2
    private const val KEY_ENABLED = "uploads_enabled"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                UPLOAD_CHANNEL_ID,
                "Subscribed Channel Uploads",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when subscribed channels upload new videos"
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun isEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) {
            UploadNotificationWorker.schedule(context)
        } else {
            UploadNotificationWorker.cancel(context)
        }
    }

    private fun ensureCleanBaseline(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ver = prefs.getInt(KEY_BASELINE_VERSION, 0)
        if (ver < CURRENT_BASELINE_VERSION) {
            prefs.edit()
                .remove(KEY_HISTORY)
                .remove(KEY_SEEN_IDS)
                .putBoolean(KEY_SUBS_SEEDED, false)
                .remove(KEY_SEEDED_CHANNELS)
                .putInt(KEY_BASELINE_VERSION, CURRENT_BASELINE_VERSION)
                .apply()
        }
    }

    fun isChannelMuted(context: Context, channelId: String?, authorTitle: String? = null): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!channelId.isNullOrBlank()) {
            val mutedIds = prefs.getStringSet(KEY_MUTED_CHANNELS, emptySet()) ?: emptySet()
            if (mutedIds.contains(channelId)) return true
        }
        val normAuthor = normalizeAuthor(authorTitle)
        if (normAuthor.isNotBlank()) {
            val mutedAuthors = prefs.getStringSet(KEY_MUTED_AUTHORS, emptySet()) ?: emptySet()
            if (mutedAuthors.contains(normAuthor)) return true
        }
        return false
    }

    fun setChannelNotifications(
        context: Context,
        channelId: String,
        enabled: Boolean,
        authorTitle: String? = null
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mutedIds = (prefs.getStringSet(KEY_MUTED_CHANNELS, emptySet()) ?: emptySet()).toMutableSet()
        if (enabled) mutedIds.remove(channelId) else mutedIds.add(channelId)

        val resolvedAuthor = authorTitle?.takeIf { it.isNotBlank() }
            ?: lookupChannelAuthor(prefs, channelId)
        val mutedAuthors = (prefs.getStringSet(KEY_MUTED_AUTHORS, emptySet()) ?: emptySet()).toMutableSet()
        val normAuthor = normalizeAuthor(resolvedAuthor)
        if (normAuthor.isNotBlank()) {
            if (enabled) mutedAuthors.remove(normAuthor) else mutedAuthors.add(normAuthor)
        }

        prefs.edit()
            .putStringSet(KEY_MUTED_CHANNELS, mutedIds)
            .putStringSet(KEY_MUTED_AUTHORS, mutedAuthors)
            .apply()
        if (!resolvedAuthor.isNullOrBlank()) {
            rememberChannelAuthor(context, channelId, resolvedAuthor)
        }
    }

    fun rememberChannelAuthor(context: Context, channelId: String?, authorTitle: String?) {
        if (channelId.isNullOrBlank() || authorTitle.isNullOrBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString(KEY_CHANNEL_AUTHORS, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val norm = normalizeAuthor(authorTitle)
        if (norm.isNotBlank() && obj.optString(channelId) != norm) {
            obj.put(channelId, norm)
            prefs.edit().putString(KEY_CHANNEL_AUTHORS, obj.toString()).apply()
        }
    }

    private fun lookupChannelAuthor(prefs: android.content.SharedPreferences, channelId: String): String? {
        val obj = runCatching { JSONObject(prefs.getString(KEY_CHANNEL_AUTHORS, "{}") ?: "{}") }
            .getOrNull() ?: return null
        return obj.optString(channelId).takeIf { it.isNotBlank() }
    }

    private fun normalizeAuthor(raw: String?): String {
        return raw?.trim()?.trimStart('@')?.lowercase().orEmpty()
    }

    fun setChannelSubscribed(
        context: Context,
        channelId: String,
        title: String?,
        subscribed: Boolean,
        avatarUrl: String? = null
    ) {
        if (channelId.isBlank()) return
        rememberChannelAuthor(context, channelId, title)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString(KEY_LOCAL_SUBS, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        if (subscribed) {
            val entry = JSONObject()
                .put("title", title?.takeIf { it.isNotBlank() } ?: "Channel")
                .put("avatarUrl", normalizeThumb(avatarUrl).orEmpty())
            obj.put(channelId, entry)
        } else {
            obj.remove(channelId)
        }
        prefs.edit().putString(KEY_LOCAL_SUBS, obj.toString()).apply()
    }

    fun getLocalSubscribedChannels(context: Context): List<VideoCardItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString(KEY_LOCAL_SUBS, "{}") ?: "{}") }
            .getOrNull() ?: return emptyList()
        val list = mutableListOf<VideoCardItem>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val cid = keys.next()
            val entry = obj.optJSONObject(cid) ?: continue
            val title = entry.optString("title", "Channel")
            val thumb = entry.optString("avatarUrl").takeIf { it.isNotBlank() }
            list.add(
                VideoCardItem(
                    id = "local_sub_$cid",
                    videoId = null,
                    title = title,
                    subtitle = "",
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
        return list
    }

    fun isLocallySubscribed(context: Context, channelId: String?): Boolean {
        if (channelId.isNullOrBlank()) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString(KEY_LOCAL_SUBS, "{}") ?: "{}") }
            .getOrNull() ?: return false
        return obj.has(channelId)
    }

    fun syncSignedInChannels(context: Context, channels: List<VideoCardItem>) {
        channels.forEach { ch ->
            rememberChannelAuthor(context, ch.channelId, ch.title.ifBlank { ch.author })
        }
    }

    fun seedChannelExistingVideos(context: Context, channelId: String) {
        if (channelId.isBlank()) return
        ensureCleanBaseline(context)
        runCatching {
            val service = YouTubeServiceManager.instance()
            val groups = service.contentService.getChannelObserve(channelId).blockingFirst().orEmpty()
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val seen = (prefs.getStringSet(KEY_SEEN_IDS, emptySet()) ?: emptySet()).toMutableSet()
            groups.forEach { g ->
                g?.mediaItems?.forEach { item ->
                    item?.videoId?.takeIf { it.isNotBlank() }?.let { seen.add(it) }
                }
            }
            val seededChannels = (prefs.getStringSet(KEY_SEEDED_CHANNELS, emptySet()) ?: emptySet()).toMutableSet()
            seededChannels.add(channelId)
            prefs.edit()
                .putStringSet(KEY_SEEN_IDS, seen.toList().takeLast(1200).toSet())
                .putStringSet(KEY_SEEDED_CHANNELS, seededChannels)
                .apply()
        }
    }

    fun getHistory(context: Context): List<UploadNotificationItem> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val vid = obj.optString("videoId")
                if (vid.isBlank()) return@mapNotNull null
                UploadNotificationItem(
                    videoId = vid,
                    title = obj.optString("title"),
                    channelTitle = obj.optString("channelTitle"),
                    channelId = obj.optString("channelId").takeIf { it.isNotBlank() },
                    thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                    timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                    isRead = obj.optBoolean("isRead", false),
                    isShorts = obj.optBoolean("isShorts", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun markAllRead(context: Context) {
        val updated = getHistory(context).map { it.copy(isRead = true) }
        saveHistory(context, updated)
    }

    fun markRead(context: Context, videoId: String) {
        val updated = getHistory(context).map {
            if (it.videoId == videoId) it.copy(isRead = true) else it
        }
        saveHistory(context, updated)
    }

    fun dismissNotification(context: Context, videoId: String) {
        val updated = getHistory(context).filterNot { it.videoId == videoId }
        saveHistory(context, updated)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_SEEN_IDS, (context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getStringSet(KEY_SEEN_IDS, emptySet()) ?: emptySet()) + videoId)
            .apply()
    }

    fun unreadCount(context: Context): Int = getHistory(context).count { !it.isRead }

    private fun isRecentOrUpcomingUpload(item: MediaItem): Boolean {
        if (item.isLive || item.isUpcoming) return true
        val rawPub = item.publishedDate
        if (rawPub > 0L) {
            val pubMs = if (rawPub < 10_000_000_000L) rawPub * 1000L else rawPub
            if (pubMs > 1_000_000_000_000L && (System.currentTimeMillis() - pubMs) > 48L * 3600L * 1000L) {
                return false
            }
        }
        val prod = item.productionDate?.trim()?.lowercase().orEmpty()
        val sub = item.secondTitle?.toString()?.trim()?.lowercase().orEmpty()
        val text = "$prod $sub".trim()
        if (text.isBlank()) return true
        val isOld = Regex("""\b\d+\s*(day|days|d|week|weeks|wk|wks|month|months|mo|mos|year|years|yr|yrs)\b""")
            .containsMatchIn(text) ||
            text.contains("days ago") ||
            text.contains("week ago") ||
            text.contains("weeks ago") ||
            text.contains("wk ago") ||
            text.contains("month ago") ||
            text.contains("months ago") ||
            text.contains("mo ago") ||
            text.contains("year ago") ||
            text.contains("years ago") ||
            text.contains("yr ago")
        return !isOld
    }

    fun pollAndNotify(context: Context, forceLatestForTest: Boolean = false): Int {
        ensureChannel(context)
        ensureCleanBaseline(context)
        if (!isEnabled(context) && !forceLatestForTest) return 0

        val service = YouTubeServiceManager.instance()
        val content = service.contentService
        val localChannels = getLocalSubscribedChannels(context)

        // Subscribed channels ONLY — include both Videos & Shorts via Subscriptions, RSS, and Channel shelves
        val subscribedItems = mutableListOf<MediaItem>()
        val signedChannelIds = mutableListOf<String>()
        if (service.signInService.isSigned) {
            runCatching {
                content.subscriptions?.mediaItems?.filterNotNull().orEmpty()
            }.getOrNull()?.let { subscribedItems.addAll(it) }

            // Poll top channels with recent activity (covers newly uploaded Shorts that TV subscriptions grid may omit)
            runCatching {
                content.subscribedChannelsByNewContent?.mediaItems?.filterNotNull().orEmpty()
            }.getOrNull()?.forEach { ch ->
                val cid = ch.channelId?.takeIf { it.isNotBlank() } ?: return@forEach
                val chTitle = ch.title ?: ch.author
                rememberChannelAuthor(context, cid, chTitle)
                if (!isChannelMuted(context, cid, chTitle) && signedChannelIds.size < 18) {
                    signedChannelIds.add(cid)
                }
            }
        }
        val localToPoll = localChannels
            .filter { ch ->
                val cid = ch.channelId
                !cid.isNullOrBlank() && !isChannelMuted(context, cid, ch.title)
            }
            .take(12)

        val allChannelIds = (localToPoll.mapNotNull { it.channelId } + signedChannelIds).distinct().take(24)
        if (allChannelIds.isNotEmpty()) {
            // YouTube channel Atom RSS includes all latest uploads (both regular videos and Shorts) immediately
            runCatching {
                content.getRssFeed(*allChannelIds.toTypedArray())?.mediaItems?.filterNotNull().orEmpty()
            }.getOrNull()?.let { rssItems ->
                subscribedItems.addAll(rssItems)
            }
        }

        val shelvesToPoll = (localToPoll.mapNotNull { it.channelId } + signedChannelIds.take(8)).distinct().take(12)
        shelvesToPoll.forEach { cid ->
            runCatching {
                val groups = content.getChannelObserve(cid).blockingFirst().orEmpty()
                // Scan ALL shelves/groups (not just firstOrNull) so channel Shorts shelves are included
                val vids = groups.flatMap { g ->
                    g?.mediaItems?.filterNotNull().orEmpty()
                        .filter { !it.videoId.isNullOrBlank() }
                        .take(6)
                }
                vids.forEach { m ->
                    rememberChannelAuthor(context, cid, m.author)
                    subscribedItems.add(m)
                }
            }
        }

        val validVideos = subscribedItems
            .filter { !it.videoId.isNullOrBlank() && !it.title.isNullOrBlank() }
            .distinctBy { it.videoId }
        if (validVideos.isEmpty()) return 0

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seen = (prefs.getStringSet(KEY_SEEN_IDS, emptySet()) ?: emptySet()).toMutableSet()
        val subsSeeded = prefs.getBoolean(KEY_SUBS_SEEDED, false)

        if (!subsSeeded && !forceLatestForTest) {
            // Silently establish subscription baseline without firing/populating past video notifications
            validVideos.forEach { m -> m.videoId?.let { seen.add(it) } }
            prefs.edit()
                .putStringSet(KEY_SEEN_IDS, seen.toList().takeLast(1200).toSet())
                .putBoolean(KEY_SUBS_SEEDED, true)
                .apply()
            return 0
        }

        val history = getHistory(context).toMutableList()
        var posted = 0
        val candidates = if (forceLatestForTest) {
            validVideos.take(1)
        } else {
            validVideos.filter { m ->
                val vid = m.videoId ?: return@filter false
                val cid = m.channelId
                val author = m.author ?: m.secondTitle?.toString()?.substringBefore("•")?.trim()
                if (cid != null) rememberChannelAuthor(context, cid, author)
                val isNew = !seen.contains(vid)
                seen.add(vid)
                isNew && !isChannelMuted(context, cid, author) && isRecentOrUpcomingUpload(m)
            }.take(3)
        }

        candidates.forEach { m ->
            val vid = m.videoId ?: return@forEach
            seen.add(vid)
            val thumb = normalizeThumb(m.cardImageUrl)
            val isShortItem = VideoCardItem.from(m).isShorts ||
                m.durationMs in 1L..185_000L ||
                m.title.orEmpty().contains("#shorts", ignoreCase = true)
            val item = UploadNotificationItem(
                videoId = vid,
                title = m.title.orEmpty(),
                channelTitle = m.author ?: "Subscribed channel",
                channelId = m.channelId,
                thumbnailUrl = thumb,
                timestampMs = System.currentTimeMillis(),
                isRead = false,
                isShorts = isShortItem
            )
            history.removeAll { it.videoId == vid }
            history.add(0, item)
            postVideoNotification(context, item)
            posted++
        }

        prefs.edit()
            .putStringSet(KEY_SEEN_IDS, seen.toList().takeLast(1200).toSet())
            .putBoolean(KEY_SUBS_SEEDED, true)
            .apply()
        saveHistory(context, history.take(40))
        return posted
    }

    fun postVideoNotification(context: Context, item: UploadNotificationItem) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            action = "com.gstube.mobile.OPEN_VIDEO_${item.videoId}"
            putExtra(EXTRA_VIDEO_ID, item.videoId)
            putExtra(EXTRA_VIDEO_TITLE, item.title)
            putExtra(EXTRA_VIDEO_AUTHOR, item.channelTitle)
            putExtra(EXTRA_VIDEO_THUMB, item.thumbnailUrl)
            putExtra(EXTRA_IS_SHORTS, item.isShorts)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            item.videoId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeBitmap = item.thumbnailUrl?.let { fetchBitmap(it) }

        val builder = NotificationCompat.Builder(context, UPLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_gs_tube)
            .setColor(0xFFFF0033.toInt())
            .setContentTitle(item.channelTitle)
            .setContentText(item.title)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (largeBitmap != null) {
            builder.setLargeIcon(largeBitmap)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(largeBitmap)
                        .bigLargeIcon(null as Bitmap?)
                        .setSummaryText(item.title)
                )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(item.title))
        }

        NotificationManagerCompat.from(context).notify(item.videoId.hashCode(), builder.build())
    }

    private fun fetchBitmap(url: String): Bitmap? {
        return runCatching {
            val client = OkHttpManager.instance().client.newBuilder()
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body()?.bytes() ?: return null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    private fun normalizeThumb(url: String?): String? {
        val u = url?.takeIf { it.isNotBlank() } ?: return null
        return if (u.startsWith("//")) "https:$u" else u
    }

    private fun saveHistory(context: Context, list: List<UploadNotificationItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("videoId", item.videoId)
                    put("title", item.title)
                    put("channelTitle", item.channelTitle)
                    put("channelId", item.channelId ?: "")
                    put("thumbnailUrl", item.thumbnailUrl ?: "")
                    put("timestampMs", item.timestampMs)
                    put("isRead", item.isRead)
                    put("isShorts", item.isShorts)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_HISTORY, arr.toString()).apply()
    }
}
