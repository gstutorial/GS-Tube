package com.utube.mobile.player

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.Format
import com.google.android.exoplayer2.ext.okhttp.OkHttpDataSourceFactory
import com.google.android.exoplayer2.extractor.DefaultExtractorsFactory
import com.google.android.exoplayer2.source.ExtractorMediaSource
import com.google.android.exoplayer2.source.MediaSource
import com.google.android.exoplayer2.source.MergingMediaSource
import com.google.android.exoplayer2.source.SingleSampleMediaSource
import com.google.android.exoplayer2.source.dash.DashMediaSource
import com.google.android.exoplayer2.source.dash.DefaultDashChunkSource
import com.google.android.exoplayer2.source.dash.manifest.DashManifestParser2
import com.google.android.exoplayer2.source.hls.HlsMediaSource
import com.google.android.exoplayer2.source.sabr.DefaultSabrChunkSource
import com.google.android.exoplayer2.source.sabr.SabrMediaSource
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifestParser
import com.google.android.exoplayer2.source.sabr.parser.exceptions.PoTokenError
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrBackoffError
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrReloadPlayerError
import com.google.android.exoplayer2.upstream.DataSource
import com.google.android.exoplayer2.upstream.DefaultDataSourceFactory
import com.google.android.exoplayer2.upstream.DefaultLoadErrorHandlingPolicy
import com.google.android.exoplayer2.upstream.TransferListener
import com.google.android.exoplayer2.database.ExoDatabaseProvider
import com.google.android.exoplayer2.upstream.cache.CacheDataSource
import com.google.android.exoplayer2.upstream.cache.CacheDataSourceFactory
import com.google.android.exoplayer2.upstream.cache.LeastRecentlyUsedCacheEvictor
import com.google.android.exoplayer2.upstream.cache.SimpleCache
import com.google.android.exoplayer2.util.MimeTypes
import java.io.File
import com.liskovsoft.googlecommon.common.helpers.DefaultHeaders
import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.sharedutils.okhttp.OkHttpManager
import com.utube.mobile.engine.AudioTrackOption
import com.utube.mobile.engine.PreferredCodec
import java.io.IOException
import java.util.concurrent.TimeUnit

data class MediaBuildResult(
    val source: MediaSource,
    val audioTracks: List<AudioTrackOption>,
    val defaultAudioLabel: String?
)

class ExoMediaFactory(context: Context) {
    private val appContext = context.applicationContext

    companion object {
        @Volatile
        private var sharedMediaCache: SimpleCache? = null

        @Synchronized
        private fun getOrCreateMediaCache(context: Context): SimpleCache? {
            sharedMediaCache?.let { return it }
            return runCatching {
                val cacheDir = File(context.cacheDir, "utube_exo_cache").apply { mkdirs() }
                SimpleCache(
                    cacheDir,
                    LeastRecentlyUsedCacheEvictor(100L * 1024L * 1024L),
                    ExoDatabaseProvider(context)
                ).also { sharedMediaCache = it }
            }.getOrNull()
        }
    }

    private val mediaDataSourceFactory: DataSource.Factory by lazy {
        val upstream = buildDataSourceFactory(OkHttpManager.getReadTimeoutMs().toInt())
        val cache = getOrCreateMediaCache(appContext)
        if (cache != null) {
            CacheDataSourceFactory(
                cache,
                upstream,
                CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
            )
        } else {
            upstream
        }
    }

    private val sabrDataSourceFactory: DataSource.Factory by lazy {
        buildDataSourceFactory(4_000)
    }

    private fun buildDataSourceFactory(readTimeoutMs: Int): DataSource.Factory {
        var client = OkHttpManager.instance().client
        if (readTimeoutMs != client.readTimeoutMillis()) {
            client = client.newBuilder()
                .readTimeout(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .build()
        }
        val httpFactory = OkHttpDataSourceFactory(client, DefaultHeaders.APP_USER_AGENT, null as TransferListener?)
        return DefaultDataSourceFactory(appContext, null as TransferListener?, httpFactory)
    }

    fun buildMediaSource(formatInfo: MediaItemFormatInfo): MediaSource? {
        return buildMediaSourceWithAudioInfo(formatInfo, preferredAudioKey = null)?.source
    }

    fun buildMediaSourceWithAudioInfo(
        formatInfo: MediaItemFormatInfo,
        preferredAudioKey: String? = null,
        preferredCodec: PreferredCodec = PreferredCodec.AUTO
    ): MediaBuildResult? {
        val allFormats = formatInfo.adaptiveFormats.orEmpty()
        val (audioFormats, rawNonAudioFormats) = allFormats.partition {
            it.mimeType?.startsWith("audio/", ignoreCase = true) == true
        }
        val nonAudioFormats = selectPreferredVideoFormats(rawNonAudioFormats, preferredCodec)

        val audioOptions = extractAudioOptions(audioFormats)
        val defaultOpt = audioOptions.firstOrNull { it.isOriginal }
            ?: audioOptions.firstOrNull { !it.isDubbed }
            ?: audioOptions.firstOrNull()

        Log.d(
            "UTubeAudio",
            "client=${formatInfo.clientInfo?.clientName} sabr=${formatInfo.containsSabrFormats()} dash=${formatInfo.containsDashFormats()} hls=${formatInfo.containsHlsUrl()} totalAudio=${audioFormats.size} options=${audioOptions.joinToString { "${it.trackKey}:${it.label}" }}"
        )

        val effectiveFormatInfo: MediaItemFormatInfo = if (audioFormats.isNotEmpty() && nonAudioFormats.isNotEmpty()) {
            val targetKey = preferredAudioKey ?: defaultOpt?.trackKey
            val filteredAudio = if (targetKey != null) {
                audioFormats.filter { audioKeyFor(it) == targetKey }
            } else {
                emptyList()
            }
            val chosenAudio = if (filteredAudio.isNotEmpty()) filteredAudio else {
                val originals = audioFormats.filter { isOriginalAudio(it) }
                if (originals.isNotEmpty()) originals else {
                    val nonDubbed = audioFormats.filter { !isDubbedOrDescAudio(it) }
                    nonDubbed.ifEmpty { audioFormats }
                }
            }
            FilteredAudioFormatInfo(formatInfo, nonAudioFormats + chosenAudio)
        } else {
            formatInfo
        }

        val base: MediaSource? = when {
            effectiveFormatInfo.containsSabrFormats() -> buildSabr(effectiveFormatInfo)
            effectiveFormatInfo.containsDashFormats() -> buildDash(effectiveFormatInfo)
            formatInfo.containsHlsUrl() -> buildHls(formatInfo.hlsManifestUrl)
            formatInfo.containsDashUrl() -> buildDashUrl(formatInfo.dashManifestUrl)
            formatInfo.containsUrlFormats() -> {
                val urls = formatInfo.createUrlList()
                val first = urls?.firstOrNull()
                if (first != null) buildProgressive(first) else null
            }
            else -> null
        }

        if (base == null) return null

        // If progressive/HLS doesn't carry embedded subtitles, attach external MediaSubtitles if present
        val subs = formatInfo.subtitles.orEmpty().filter { !it.baseUrl.isNullOrBlank() }
        val finalSource = if ((effectiveFormatInfo.containsSabrFormats() || effectiveFormatInfo.containsDashFormats()) || subs.isEmpty()) {
            base
        } else {
            val sources = mutableListOf(base)
            subs.take(12).forEach { sub ->
                val mime = sub.mimeType ?: MimeTypes.APPLICATION_TTML
                val format = Format.createTextSampleFormat(
                    null,
                    mime,
                    C.SELECTION_FLAG_DEFAULT,
                    sub.languageCode ?: "und"
                )
                sources.add(
                    SingleSampleMediaSource.Factory(mediaDataSourceFactory)
                        .createMediaSource(Uri.parse(sub.baseUrl), format, C.TIME_UNSET)
                )
            }
            MergingMediaSource(*sources.toTypedArray())
        }

        val activeLabel = if (preferredAudioKey != null) {
            audioOptions.firstOrNull { it.trackKey == preferredAudioKey }?.label ?: defaultOpt?.label
        } else {
            defaultOpt?.label
        }

        return MediaBuildResult(
            source = finalSource,
            audioTracks = audioOptions,
            defaultAudioLabel = activeLabel
        )
    }

    private fun selectPreferredVideoFormats(
        formats: List<MediaFormat>,
        preferredCodec: PreferredCodec
    ): List<MediaFormat> {
        val videoFormats = formats.filter { it.mimeType?.startsWith("video/", ignoreCase = true) == true }
        val otherFormats = formats.filterNot { it.mimeType?.startsWith("video/", ignoreCase = true) == true }
        if (videoFormats.isEmpty()) return formats

        val isAv1: (MediaFormat) -> Boolean = {
            val m = it.mimeType.orEmpty().lowercase()
            m.contains("av01") || m.contains("av1")
        }
        val isVp9: (MediaFormat) -> Boolean = {
            val m = it.mimeType.orEmpty().lowercase()
            m.contains("vp9") || m.contains("vp09")
        }
        val isAvc: (MediaFormat) -> Boolean = {
            val m = it.mimeType.orEmpty().lowercase()
            m.contains("avc1") || m.contains("avc3") || m.contains("video/avc")
        }

        val chosenVideo = when (preferredCodec) {
            PreferredCodec.AVC -> videoFormats.filter(isAvc).ifEmpty { videoFormats.filterNot(isAv1) }.ifEmpty { videoFormats }
            PreferredCodec.VP9 -> videoFormats.filter(isVp9).ifEmpty { videoFormats.filterNot(isAv1) }.ifEmpty { videoFormats }
            PreferredCodec.AV1 -> videoFormats.filter(isAv1).ifEmpty { videoFormats }
            PreferredCodec.AUTO -> {
                // Avoid hardware/software AV1 stalls on mobile surface switches whenever AVC or VP9 is available
                videoFormats.filterNot(isAv1).ifEmpty { videoFormats }
            }
        }
        return chosenVideo + otherFormats
    }

    private fun isOriginalAudio(f: MediaFormat): Boolean {
        val lang = f.language.orEmpty()
        val tid = f.audioTrackId.orEmpty()
        val xtags = f.xtags.orEmpty()
        return lang.contains("(original)", ignoreCase = true) ||
            tid.endsWith(".4") ||
            xtags.contains("acont=original", ignoreCase = true)
    }

    private fun isDubbedOrDescAudio(f: MediaFormat): Boolean {
        val lang = f.language.orEmpty()
        val tid = f.audioTrackId.orEmpty()
        val xtags = f.xtags.orEmpty()
        return lang.contains("dubbed", ignoreCase = true) ||
            lang.contains("descriptive", ignoreCase = true) ||
            xtags.contains("acont=dubbed", ignoreCase = true) ||
            xtags.contains("acont=descriptive", ignoreCase = true) ||
            (tid.contains(".") && !tid.endsWith(".4"))
    }

    private fun audioKeyFor(f: MediaFormat): String {
        val tid = f.audioTrackId?.trim()?.takeIf { it.isNotBlank() }
        if (tid != null) return "tid:$tid"
        val normLang = f.language?.replace('\u2010', '-')?.trim()?.takeIf { it.isNotBlank() }
        if (normLang != null) return "lang:${normLang.lowercase()}"
        return "default"
    }

    private fun formatCleanAudioLabel(f: MediaFormat): String {
        val rawLang = f.language?.replace('\u2010', '-')?.trim().orEmpty()
        val bitrate = f.bitrate?.toIntOrNull() ?: 0
        val kbps = (bitrate / 1000).coerceAtLeast(64)
        val tid = f.audioTrackId.orEmpty()
        val orig = isOriginalAudio(f)
        val dubbed = isDubbedOrDescAudio(f)
        val baseLang = when {
            rawLang.isNotBlank() -> {
                val spaceIdx = rawLang.indexOf(' ')
                if (spaceIdx > 0) {
                    rawLang.substring(0, spaceIdx).uppercase() + rawLang.substring(spaceIdx)
                } else {
                    rawLang.uppercase()
                }
            }
            tid.isNotBlank() -> tid.substringBefore('.').uppercase() + if (orig) " (Original)" else ""
            else -> if (orig) "Original" else "Default"
        }
        val normalized = baseLang
            .replace("(dubbed-auto)", "(Auto-dubbed)", ignoreCase = true)
            .replace("(dubbed)", "(Dubbed)", ignoreCase = true)
            .replace("(original)", "(Original)", ignoreCase = true)
            .replace("(descriptive)", "(Descriptive)", ignoreCase = true)
        val suffix = if (orig && !normalized.contains("Original", ignoreCase = true)) " (Original)"
        else if (dubbed && !normalized.contains("Dubbed", ignoreCase = true) && !normalized.contains("Descriptive", ignoreCase = true)) " (Dubbed)"
        else ""
        return "$normalized$suffix • $kbps kbps"
    }

    private fun extractAudioOptions(audioFormats: List<MediaFormat>): List<AudioTrackOption> {
        if (audioFormats.isEmpty()) return emptyList()
        return audioFormats
            .groupBy { audioKeyFor(it) }
            .entries
            .mapNotNull { (key, list) ->
                val best = list.maxByOrNull { it.bitrate?.toIntOrNull() ?: 0 } ?: return@mapNotNull null
                val orig = isOriginalAudio(best)
                val dubbed = isDubbedOrDescAudio(best)
                AudioTrackOption(
                    groupIndex = -1,
                    trackIndex = -1,
                    language = best.language?.replace('\u2010', '-'),
                    label = formatCleanAudioLabel(best),
                    codecs = best.mimeType,
                    bitrate = best.bitrate?.toIntOrNull() ?: 0,
                    trackKey = key,
                    isOriginal = orig,
                    isDubbed = dubbed
                )
            }
            .sortedWith(
                compareByDescending<AudioTrackOption> { it.isOriginal }
                    .thenBy { it.isDubbed }
                    .thenByDescending { it.bitrate }
            )
    }

    private class FilteredAudioFormatInfo(
        private val delegate: MediaItemFormatInfo,
        private val filteredFormats: List<MediaFormat>
    ) : MediaItemFormatInfo by delegate {
        override fun getAdaptiveFormats(): List<MediaFormat> = filteredFormats
    }

    private fun buildSabr(formatInfo: MediaItemFormatInfo): MediaSource {
        val manifest = SabrManifestParser().parse(formatInfo)
        val chunkFactory = DefaultSabrChunkSource.Factory(sabrDataSourceFactory, 1)
        return SabrMediaSource.Factory(chunkFactory, null)
            .setLoadErrorHandlingPolicy(SabrErrorPolicy())
            .createMediaSource(manifest)
    }

    private fun buildDash(formatInfo: MediaItemFormatInfo): MediaSource {
        val manifest = DashManifestParser2().parse(formatInfo)
        val chunkFactory = DefaultDashChunkSource.Factory(mediaDataSourceFactory, 1)
        return DashMediaSource.Factory(chunkFactory, null)
            .setLoadErrorHandlingPolicy(DashErrorPolicy())
            .createMediaSource(manifest)
    }

    private fun buildDashUrl(url: String): MediaSource {
        val chunkFactory = DefaultDashChunkSource.Factory(mediaDataSourceFactory, 1)
        return DashMediaSource.Factory(chunkFactory, mediaDataSourceFactory)
            .setLoadErrorHandlingPolicy(DashErrorPolicy())
            .createMediaSource(Uri.parse(url))
    }

    private fun buildHls(url: String): MediaSource {
        return HlsMediaSource.Factory(mediaDataSourceFactory)
            .createMediaSource(Uri.parse(url))
    }

    private fun buildProgressive(url: String): MediaSource {
        return ExtractorMediaSource.Factory(mediaDataSourceFactory)
            .setExtractorsFactory(DefaultExtractorsFactory())
            .createMediaSource(Uri.parse(url))
    }

    private open class DashErrorPolicy : DefaultLoadErrorHandlingPolicy()

    private class SabrErrorPolicy : DashErrorPolicy() {
        override fun getRetryDelayMsFor(
            dataType: Int,
            loadDurationMs: Long,
            exception: IOException,
            errorCount: Int
        ): Long {
            if (exception.message?.contains("Wait 5 sec") == true) return 5_000L
            val cause = exception.cause
            if (cause is SabrReloadPlayerError || cause is SabrBackoffError || cause is PoTokenError) {
                return C.TIME_UNSET
            }
            return super.getRetryDelayMsFor(dataType, loadDurationMs, exception, errorCount)
        }
    }
}
