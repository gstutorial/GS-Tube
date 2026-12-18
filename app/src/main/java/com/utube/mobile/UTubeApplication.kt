package com.utube.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.multidex.MultiDexApplication
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.DataSource
import coil.disk.DiskCache
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.memory.MemoryCache
import coil.request.Options
import com.liskovsoft.googlecommon.common.locale.LocaleManager
import com.liskovsoft.sharedutils.locale.LocaleUpdater
import com.liskovsoft.sharedutils.locale.LocaleUtility
import com.liskovsoft.sharedutils.okhttp.OkHttpManager
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.utube.mobile.BuildConfig
import com.utube.mobile.engine.RemoteConfigManager
import com.utube.mobile.notifications.UploadNotificationManager
import com.utube.mobile.notifications.UploadNotificationWorker
import com.utube.mobile.player.SabrLiveHeadFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.conscrypt.Conscrypt
import java.io.File
import java.security.MessageDigest
import java.security.Security

class UTubeApplication : MultiDexApplication(), ImageLoaderFactory {

    companion object {
        const val PLAYBACK_CHANNEL_ID = "utube_playback"
    }

    override fun onCreate() {
        super.onCreate()

        try {
            val conscrypt = Conscrypt.newProvider()
            Security.insertProviderAt(conscrypt, 1)
        } catch (_: Throwable) {
            // Optional TLS provider fallback
        }

        val globalPrefs = GlobalPreferences.instance(this)
        sanitizeLocaleForInnerTube(globalPrefs)
        // Must initialize OkHttpManager with enableProfiler = false BEFORE YouTubeServiceManager
        // to prevent OkHttpProfilerInterceptor from buffering 8KB video chunks on a Handler queue (OOM fix).
        OkHttpManager.instance(false)
        RemoteConfigManager.init(this)
        SabrLiveHeadFetcher.install()
        // Touch signInService immediately so GlobalPreferences.setOnInit starts restoring saved accounts ASAP.
        YouTubeServiceManager.instance().signInService
        YouTubeServiceManager.instance().warmUpCacheIfNeeded()
        createNotificationChannels()
        UploadNotificationManager.ensureChannel(this)
        UploadNotificationWorker.schedule(this)
    }

    private fun sanitizeLocaleForInnerTube(globalPrefs: GlobalPreferences) {
        val current = LocaleUtility.getCurrentLocale(this)
        val lang = current.language.takeIf { it.isNotBlank() } ?: "en"
        val country = current.country.takeIf { it.isNotBlank() } ?: "US"
        if (globalPrefs.preferredLanguage.isNullOrBlank()) {
            globalPrefs.preferredLanguage = lang
        }
        if (globalPrefs.preferredCountry.isNullOrBlank()) {
            globalPrefs.preferredCountry = country
        }
        LocaleUpdater.clearCache()
        val lm = LocaleManager.instance()
        val rawLang = lm.language
        if (rawLang != null && rawLang.contains("-u-")) {
            lm.language = rawLang.substringBefore("-u-")
        }
    }

    override fun newImageLoader(): ImageLoader {
        val imgCacheDir = File(cacheDir, "utube_img_cache").apply { mkdirs() }
        return ImageLoader.Builder(this)
            .components {
                add(OkHttp3UriFetcherFactory(imgCacheDir))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.14)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    /**
     * Custom fetcher using SmartTube's OkHttp 3.12.13 client so Coil 2.x doesn't hit OkHttp 4.x API mismatches.
     */
    private class OkHttp3UriFetcherFactory(
        private val diskDir: File
    ) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val scheme = data.scheme ?: return null
            if (scheme != "http" && scheme != "https") return null
            return OkHttp3Fetcher(data.toString(), options, diskDir)
        }
    }

    private class OkHttp3Fetcher(
        private val url: String,
        private val options: Options,
        private val diskDir: File
    ) : Fetcher {
        override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
            val key = sha256(url)
            val cachedFile = File(diskDir, key)
            if (cachedFile.exists() && cachedFile.length() > 0) {
                val bmp = decodeSampledBitmapFromFile(cachedFile.absolutePath, 720)
                if (bmp != null) {
                    return@withContext DrawableResult(
                        drawable = BitmapDrawable(options.context.resources, bmp),
                        isSampled = true,
                        dataSource = DataSource.DISK
                    )
                }
                cachedFile.delete()
            }

            val req = Request.Builder().url(url).build()
            val bytes = try {
                OkHttpManager.instance().client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w("UTubeImage", "HTTP ${resp.code()} for $url")
                        return@withContext null
                    }
                    resp.body()?.bytes()
                }
            } catch (t: Throwable) {
                Log.w("UTubeImage", "Fetch failed for $url: ${t.message}")
                null
            } ?: return@withContext null

            val bmp = decodeSampledBitmapFromBytes(bytes, 720) ?: return@withContext null
            runCatching { cachedFile.writeBytes(bytes) }
            DrawableResult(
                drawable = BitmapDrawable(options.context.resources, bmp),
                isSampled = true,
                dataSource = DataSource.NETWORK
            )
        }

        private fun decodeSampledBitmapFromFile(path: String, maxDim: Int): android.graphics.Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
            opts.inJustDecodeBounds = false
            return BitmapFactory.decodeFile(path, opts)
        }

        private fun decodeSampledBitmapFromBytes(bytes: ByteArray, maxDim: Int): android.graphics.Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
            opts.inJustDecodeBounds = false
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }

        private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
            var sampleSize = 1
            if (width > maxDim || height > maxDim) {
                var halfW = width / 2
                var halfH = height / 2
                while ((halfW / sampleSize) >= maxDim && (halfH / sampleSize) >= maxDim) {
                    sampleSize *= 2
                }
            }
            return sampleSize
        }

        private fun sha256(s: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background video and audio playback controls"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }
}
