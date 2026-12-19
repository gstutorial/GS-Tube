package com.gstube.tv

import android.app.NotificationChannel
import android.app.NotificationManager
import android.graphics.Bitmap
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
import com.gstube.tv.engine.RemoteConfigManager
import com.gstube.tv.player.TvSabrLiveHeadFetcher
import com.liskovsoft.googlecommon.common.locale.LocaleManager
import com.liskovsoft.sharedutils.locale.LocaleUpdater
import com.liskovsoft.sharedutils.locale.LocaleUtility
import com.liskovsoft.sharedutils.okhttp.OkHttpManager
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.conscrypt.Conscrypt
import java.io.File
import java.security.MessageDigest
import java.security.Security

class GSTubeTvApplication : MultiDexApplication(), ImageLoaderFactory {

    companion object {
        const val PLAYBACK_CHANNEL_ID = "gstube_tv_playback"
    }

    override fun onCreate() {
        super.onCreate()

        try {
            val conscrypt = Conscrypt.newProvider()
            Security.insertProviderAt(conscrypt, 1)
        } catch (_: Throwable) {
        }

        val globalPrefs = GlobalPreferences.instance(this)
        sanitizeLocaleForInnerTube(globalPrefs)
        OkHttpManager.instance(false)
        TvSabrLiveHeadFetcher.install()
        createNotificationChannels()

        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
            RemoteConfigManager.init(this@GSTubeTvApplication)
            YouTubeServiceManager.instance().signInService
            YouTubeServiceManager.instance().warmUpCacheIfNeeded()
        }
    }

    private fun sanitizeLocaleForInnerTube(globalPrefs: GlobalPreferences) {
        val current = LocaleUtility.getCurrentLocale(this)
        val lang = current.language.takeIf { it.isNotBlank() } ?: "en"
        val country = current.country.takeIf { it.isNotBlank() } ?: "IN"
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
        val imgCacheDir = File(cacheDir, "gstv_img_cache").apply { mkdirs() }
        return ImageLoader.Builder(this)
            .components {
                add(OkHttp3UriFetcherFactory(imgCacheDir))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("gstv_coil_disk"))
                    .maxSizeBytes(72L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .crossfade(160)
            .build()
    }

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
                val bmp = decodeSampledBitmapFromFile(cachedFile.absolutePath, 960)
                if (bmp != null) {
                    return@withContext DrawableResult(
                        drawable = BitmapDrawable(options.context.resources, bmp),
                        isSampled = false,
                        dataSource = DataSource.DISK
                    )
                }
                cachedFile.delete()
            }

            val req = Request.Builder().url(url).build()
            val bytes = try {
                OkHttpManager.instance().client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    resp.body()?.bytes()
                }
            } catch (t: Throwable) {
                Log.w("GSTvImage", "Fetch failed for $url: ${t.message}")
                null
            } ?: return@withContext null

            val bmp = decodeSampledBitmapFromBytes(bytes, 960) ?: return@withContext null
            runCatching { cachedFile.writeBytes(bytes) }
            DrawableResult(
                drawable = BitmapDrawable(options.context.resources, bmp),
                isSampled = false,
                dataSource = DataSource.NETWORK
            )
        }

        private fun decodeSampledBitmapFromFile(path: String, maxDim: Int): Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
            opts.inJustDecodeBounds = false
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888
            return BitmapFactory.decodeFile(path, opts)
        }

        private fun decodeSampledBitmapFromBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
            opts.inJustDecodeBounds = false
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }

        private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
            var sampleSize = 1
            if (width > maxDim || height > maxDim) {
                val halfW = width / 2
                val halfH = height / 2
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
                "GS Tube TV Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background video and music playback controls"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }
}
