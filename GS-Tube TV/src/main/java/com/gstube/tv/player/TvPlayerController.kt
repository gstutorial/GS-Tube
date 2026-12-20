package com.gstube.tv.player

import android.content.Context
import android.content.Intent
import android.os.Build
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.util.Log
import android.view.SurfaceView
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.DefaultLoadControl
import com.google.android.exoplayer2.DefaultRenderersFactory
import com.google.android.exoplayer2.ExoPlaybackException
import com.google.android.exoplayer2.ExoPlayerFactory
import com.google.android.exoplayer2.Format
import com.google.android.exoplayer2.PlaybackParameters
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.SeekParameters
import com.google.android.exoplayer2.SimpleExoPlayer
import com.google.android.exoplayer2.audio.AudioAttributes
import com.google.android.exoplayer2.ext.mediasession.MediaSessionConnector
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo
import com.google.android.exoplayer2.mediacodec.MediaCodecRenderer
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector
import com.google.android.exoplayer2.mediacodec.MediaCodecUtil
import com.google.android.exoplayer2.source.TrackGroupArray
import com.google.android.exoplayer2.text.Cue
import com.google.android.exoplayer2.text.TextOutput
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.trackselection.MappingTrackSelector
import com.google.android.exoplayer2.trackselection.TrackSelectionArray
import com.google.android.exoplayer2.video.VideoListener
import com.gstube.tv.engine.AudioTrackOption
import com.gstube.tv.engine.BackgroundPlayMode
import com.gstube.tv.engine.HomeCategory
import com.gstube.tv.engine.PlayerUiState
import com.gstube.tv.engine.PreferredCodec
import com.gstube.tv.engine.SubtitleTrackOption
import com.gstube.tv.engine.TvPreferences
import com.gstube.tv.engine.TvRepeatMode
import com.gstube.tv.engine.TvRepository
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.engine.VideoDetailsUi
import com.gstube.tv.engine.VideoTrackOption
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TvPlayerController(
    context: Context,
    private val repository: TvRepository,
    private val prefs: TvPreferences
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mediaFactory = TvExoMediaFactory(appContext)
    private var trackSelector = DefaultTrackSelector(
        AdaptiveTrackSelection.Factory(
            /* minDurationForQualityIncreaseMs = */ 10_000,
            /* maxDurationForQualityDecreaseMs = */ 20_000,
            /* minDurationToRetainAfterDiscardMs = */ 20_000,
            /* bandwidthFraction = */ 0.70f
        )
    )

    private var player: SimpleExoPlayer? = null
    private var attachedSurfaceView: SurfaceView? = null
    private var mediaSession: MediaSessionCompat? = null
    private var mediaSessionConnector: MediaSessionConnector? = null

    private var loadJob: Job? = null
    private var retryJob: Job? = null
    private var tickerJob: Job? = null
    private var commentsJob: Job? = null

    private var activeRawItem: MediaItem? = null
    private var currentQueue: List<VideoCardItem> = emptyList()
    private var currentIndex: Int = -1
    private var recoveryAttempts = 0
    private var useSoftwareDecoderFallback = false
    private var forceAvcFallback = false
    private var lastReportedHistorySec = -1L
    private var lastLocalSaveSec = -1L
    private var pendingResumeVideoId: String? = null
    private var pendingResumeSeekMs: Long = 0L
    private var initialHistoryReportedForVideoId: String? = null
    private var userManuallyPickedAudioForVideoId: String? = null
    private var lastFormatInfo: MediaItemFormatInfo? = null
    private var discoveredAudioTracks: List<AudioTrackOption> = emptyList()
    private val skippedSegments = mutableSetOf<String>()
    private var remoteStartPublishedForVideoId: String? = null
    var onPlaybackRemoteEvent: ((videoId: String?, posMs: Long, durMs: Long, isPlaying: Boolean, isNewStart: Boolean) -> Unit)? = null

    private val _state = MutableStateFlow(
        PlayerUiState(autoplayEnabled = prefs.state.value.autoplayEnabled)
    )
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    val exoPlayer: SimpleExoPlayer? get() = player

    fun warmUp() {
        scope.launch(Dispatchers.IO) {
            mediaFactory.warmUpCache()
            withContext(Dispatchers.Main) {
                ensurePlayer()
            }
        }
    }

    fun attachSurfaceView(surfaceView: SurfaceView?) {
        if (attachedSurfaceView === surfaceView) return
        attachedSurfaceView = surfaceView
        val p = player ?: return
        p.setVideoSurfaceView(surfaceView)
    }

    fun detachSurfaceView(surfaceView: SurfaceView?) {
        if (attachedSurfaceView === surfaceView) {
            attachSurfaceView(null)
        }
    }

    fun ensurePlayer(): SimpleExoPlayer {
        player?.let { return it }

        val newPlayer = buildPlayerInstance(trackSelector)
        applyTrackPreferences()

        val session = MediaSessionCompat(appContext, "GSTubeTvSession").apply { isActive = true }
        val connector = MediaSessionConnector(session).apply {
            setMediaMetadataProvider {
                val v = _state.value.currentVideo
                val meta = _state.value.details
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, meta?.title ?: v?.title ?: "GS Tube TV")
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, meta?.author ?: v?.author ?: "")
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, v?.thumbnailUrl ?: "")
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, (player?.duration ?: 0L).coerceAtLeast(0L))
                    .build()
            }
            setPlayer(newPlayer)
        }

        player = newPlayer
        mediaSession = session
        mediaSessionConnector = connector
        TvMediaPlaybackService.activeSessionToken = session.sessionToken
        attachedSurfaceView?.let { newPlayer.setVideoSurfaceView(it) }
        startTicker()
        return newPlayer
    }

    private fun recreatePlayerForFallback() {
        mediaSessionConnector?.setPlayer(null)
        mediaSession?.release()
        mediaSession = null
        mediaSessionConnector = null
        runCatching { player?.stop(true) }
        runCatching { player?.release() }
        player = null
    }

    private object SoftwareOnlyMediaCodecSelector : MediaCodecSelector {
        private val blockedPrefixes = listOf(
            "omx.ms.", "omx.mtk", "omx.amlogic", "omx.nvidia", "omx.qcom",
            "omx.rk", "omx.allwinner", "c2.qti.", "c2.mtk.", "c2.rk."
        )

        override fun getDecoderInfos(
            mimeType: String,
            requiresSecureDecoder: Boolean,
            requiresTunnelingDecoder: Boolean
        ): MutableList<MediaCodecInfo> {
            val all = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            val filtered = all.filterNot { info ->
                val n = info.name.lowercase()
                blockedPrefixes.any { n.startsWith(it) }
            }.toMutableList()
            return if (filtered.isNotEmpty()) filtered else all.toMutableList()
        }

        override fun getPassthroughDecoderInfo(): MediaCodecInfo? =
            MediaCodecUtil.getPassthroughDecoderInfo()
    }

    private fun buildPlayerInstance(selector: DefaultTrackSelector): SimpleExoPlayer {
        // Tuned to match SmartTube stability while leaving ION/CMA headroom on 32-bit MStar TVs
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 25_000,
                /* maxBufferMs = */ 45_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500
            )
            .setBackBuffer(8_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .setTargetBufferBytes(16 * 1024 * 1024)
            .createDefaultLoadControl()

        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(
                if (useSoftwareDecoderFallback) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            )
            .setEnableDecoderFallback(true)
        if (useSoftwareDecoderFallback) {
            renderersFactory.setMediaCodecSelector(SoftwareOnlyMediaCodecSelector)
        }

        val newPlayer = ExoPlayerFactory.newSimpleInstance(
            appContext,
            renderersFactory,
            selector,
            loadControl,
            null,
            TvExoMediaFactory.sharedBandwidthMeter
        ).apply {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.CONTENT_TYPE_MOVIE)
                .build()
            setAudioAttributes(attrs, true)
            setSeekParameters(SeekParameters.CLOSEST_SYNC)
            playWhenReady = true
            setPlaybackParameters(PlaybackParameters(prefs.state.value.defaultPlaybackSpeed))
        }

        newPlayer.addListener(object : Player.EventListener {
            override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
                if (player !== newPlayer) return
                val playing = playWhenReady && playbackState == Player.STATE_READY
                val buffering = playbackState == Player.STATE_BUFFERING
                _state.value = _state.value.copy(
                    isPlaying = playing,
                    isBuffering = buffering,
                    isLoadingSource = if (playbackState == Player.STATE_READY) false else _state.value.isLoadingSource,
                    durationMs = newPlayer.duration.coerceAtLeast(0L)
                )
                if (playbackState == Player.STATE_READY) {
                    recoveryAttempts = 0
                    val activeVideo = _state.value.currentVideo
                    val activeId = activeVideo?.videoId
                    if (pendingResumeSeekMs > 2_000L && pendingResumeVideoId == activeId) {
                        val targetSeek = pendingResumeSeekMs
                        pendingResumeSeekMs = 0L
                        pendingResumeVideoId = null
                        if (kotlin.math.abs(newPlayer.currentPosition - targetSeek) > 3_000L) {
                            newPlayer.seekTo(targetSeek)
                        }
                    }
                    if (activeVideo != null && activeId != null && playWhenReady && initialHistoryReportedForVideoId != activeId) {
                        initialHistoryReportedForVideoId = activeId
                        prefs.addWatchHistory(activeVideo)
                        val startSec = (newPlayer.currentPosition / 1000f).coerceAtLeast(1f)
                        scope.launch(Dispatchers.IO) { repository.reportHistoryPosition(activeId, startSec) }
                    }
                    refreshAvailableTracks()
                    if (activeId != null && remoteStartPublishedForVideoId != activeId) {
                        remoteStartPublishedForVideoId = activeId
                        onPlaybackRemoteEvent?.invoke(activeId, newPlayer.currentPosition.coerceAtLeast(0L), newPlayer.duration.coerceAtLeast(0L), playWhenReady, true)
                    } else if (activeId != null) {
                        onPlaybackRemoteEvent?.invoke(activeId, newPlayer.currentPosition.coerceAtLeast(0L), newPlayer.duration.coerceAtLeast(0L), playWhenReady, false)
                    }
                }
                if (!playWhenReady && playbackState == Player.STATE_READY) {
                    saveCurrentWatchProgress(persistToDisk = true)
                }
                if (playbackState == Player.STATE_IDLE && _state.value.currentVideo == null) {
                    onPlaybackRemoteEvent?.invoke(null, 0L, 0L, false, false)
                }
                if (playbackState == Player.STATE_ENDED) {
                    val endedGen = _state.value.playerGeneration
                    val rep = _state.value.repeatMode
                    when {
                        _state.value.currentVideo?.isShorts == true || rep == TvRepeatMode.ONE || _state.value.loopVideo -> {
                            newPlayer.seekTo(0L)
                            newPlayer.playWhenReady = true
                        }
                        rep == TvRepeatMode.ALL -> {
                            scope.launch {
                                if (_state.value.playerGeneration != endedGen) return@launch
                                if (!playNextIfAvailable() && currentQueue.isNotEmpty()) {
                                    playVideo(
                                        currentQueue.first(),
                                        currentQueue,
                                        isMusicMode = _state.value.isMusicMode,
                                        contentCategory = _state.value.contentCategory,
                                        playlistTitle = _state.value.activePlaylistTitle,
                                        playlistId = _state.value.activePlaylistId,
                                        startBackgroundAudio = _state.value.isBackgroundAudioOnly,
                                        openPlayerOverlay = _state.value.isPlayerOpen
                                    )
                                }
                            }
                        }
                        _state.value.autoplayEnabled -> {
                            scope.launch {
                                if (_state.value.playerGeneration == endedGen) {
                                    playNextIfAvailable()
                                }
                            }
                        }
                    }
                }
                syncForegroundService(playing)
            }

            override fun onTracksChanged(trackGroups: TrackGroupArray, trackSelections: TrackSelectionArray) {
                if (player !== newPlayer) return
                refreshAvailableTracks()
            }

            override fun onPlayerError(error: ExoPlaybackException) {
                if (player !== newPlayer) return
                handlePlaybackError(error)
            }
        })

        newPlayer.addVideoListener(object : VideoListener {
            override fun onVideoSizeChanged(width: Int, height: Int, unappliedRotationDegrees: Int, pixelWidthHeightRatio: Float) {
                if (player !== newPlayer) return
                _state.value = _state.value.copy(videoWidth = width, videoHeight = height)
            }

            override fun onRenderedFirstFrame() {
                if (player !== newPlayer) return
                _state.value = _state.value.copy(hasFirstFrame = true)
            }
        })

        newPlayer.addTextOutput(TextOutput { cues: List<Cue> ->
            if (player !== newPlayer) return@TextOutput
            val text = cues.mapNotNull { it.text?.toString()?.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
                .takeIf { it.isNotEmpty() }
            _state.value = _state.value.copy(activeCueText = text)
        })

        return newPlayer
    }

    fun playVideo(
        item: VideoCardItem,
        queue: List<VideoCardItem> = emptyList(),
        isMusicMode: Boolean = false,
        contentCategory: HomeCategory = if (isMusicMode) HomeCategory.MUSIC else HomeCategory.ALL,
        playlistTitle: String? = null,
        playlistId: String? = null,
        startBackgroundAudio: Boolean = false,
        openPlayerOverlay: Boolean = true
    ) {
        playVideoInternal(
            item = item,
            queue = queue,
            resetRecovery = true,
            isMusicMode = isMusicMode,
            contentCategory = contentCategory,
            playlistTitle = playlistTitle,
            playlistId = playlistId,
            startBackgroundAudio = startBackgroundAudio,
            openPlayerOverlay = openPlayerOverlay
        )
    }

    private fun playVideoInternal(
        item: VideoCardItem,
        queue: List<VideoCardItem>,
        resetRecovery: Boolean,
        isMusicMode: Boolean = false,
        contentCategory: HomeCategory = if (isMusicMode) HomeCategory.MUSIC else HomeCategory.ALL,
        playlistTitle: String? = null,
        playlistId: String? = null,
        startBackgroundAudio: Boolean = false,
        openPlayerOverlay: Boolean = true
    ) {
        val videoId = item.videoId ?: return
        saveCurrentWatchProgress(persistToDisk = true)
        activeRawItem = item.raw
        val cleanItem = item.withoutRaw()
        val rawList = if (queue.isNotEmpty()) queue else listOf(cleanItem)
        currentQueue = when {
            cleanItem.isShorts -> rawList.filter { it.videoId != null }.take(80).map { it.withoutRaw() }
            isMusicMode || contentCategory == HomeCategory.MUSIC ->
                rawList.filter {
                    it.videoId == videoId || (!it.isPlaylist && !it.isShorts && !it.isChannel && !it.videoId.isNullOrBlank())
                }.ifEmpty { listOf(cleanItem) }.take(60).map { it.withoutRaw() }
            contentCategory == HomeCategory.KIDS ->
                rawList.filter {
                    it.videoId == videoId || (!it.isPlaylist && !it.isShorts && !it.isChannel && repository.isKidsSafeVideo(it))
                }.ifEmpty { listOf(cleanItem) }.take(50).map { it.withoutRaw() }
            contentCategory == HomeCategory.NEWS ->
                rawList.filter {
                    it.videoId == videoId || (!it.isPlaylist && !it.isShorts && !it.isChannel && repository.isLikelyNewsItem(it))
                }.ifEmpty { listOf(cleanItem) }.take(50).map { it.withoutRaw() }
            else ->
                rawList.filter { it.videoId == videoId || (!it.isPlaylist && !it.isChannel && !it.isShorts) }
                    .ifEmpty { listOf(cleanItem) }.take(50).map { it.withoutRaw() }
        }
        currentIndex = currentQueue.indexOfFirst { it.videoId == videoId }.coerceAtLeast(0)
        if (resetRecovery) {
            recoveryAttempts = 0
            retryJob?.cancel()
            if (isMusicMode || contentCategory == HomeCategory.MUSIC || repository.isLikelyMusicItem(cleanItem)) {
                prefs.recordMusicPlay(cleanItem)
            }
        }
        lastReportedHistorySec = -1L
        lastLocalSaveSec = -1L
        pendingResumeVideoId = null
        pendingResumeSeekMs = 0L
        initialHistoryReportedForVideoId = null
        userManuallyPickedAudioForVideoId = null
        remoteStartPublishedForVideoId = null
        lastFormatInfo = null
        discoveredAudioTracks = emptyList()
        skippedSegments.clear()
        loadJob?.cancel()

        val p = ensurePlayer()
        p.playWhenReady = false
        if (p.playbackState != Player.STATE_IDLE) {
            runCatching { p.stop(true) }
        }
        p.repeatMode = if (!cleanItem.isShorts && (_state.value.repeatMode == TvRepeatMode.ONE || _state.value.loopVideo)) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }

        val resetTs = trackSelector.buildUponParameters().setRendererDisabled(0, startBackgroundAudio)
        applyMaxResolutionAndCodec(resetTs)
        trackSelector.setParameters(resetTs)

        _state.value = _state.value.copy(
            currentVideo = cleanItem,
            isPlayerOpen = openPlayerOverlay && !startBackgroundAudio,
            isBackgroundAudioOnly = startBackgroundAudio,
            isLoadingSource = true,
            hasFirstFrame = false,
            errorMessage = null,
            isInPip = false,
            details = null,
            sponsorSegments = emptyList(),
            activeSponsorSkipHint = null,
            storyboard = null,
            comments = emptyList(),
            nextCommentsKey = null,
            activeCueText = null,
            positionMs = 0L,
            durationMs = cleanItem.durationMs.coerceAtLeast(0L),
            queueVideos = currentQueue,
            currentQueueIndex = currentIndex,
            isMusicMode = isMusicMode,
            contentCategory = contentCategory,
            activePlaylistTitle = playlistTitle,
            activePlaylistId = playlistId,
            playerGeneration = _state.value.playerGeneration + 1
        )

        loadJob = scope.launch {
            launch formatLoad@{
                val cachedFmt = repository.getCachedFormatInfo(videoId)
                val formatInfo = cachedFmt ?: withContext(Dispatchers.IO) { repository.loadFormatInfo(item) }
                if (formatInfo == null || formatInfo.isUnplayable) {
                    _state.value = _state.value.copy(
                        isLoadingSource = false,
                        errorMessage = formatInfo?.playabilityReason ?: "Video stream unavailable right now"
                    )
                    return@formatLoad
                }
                val effectiveCodec = if (forceAvcFallback) PreferredCodec.AVC else prefs.state.value.preferredCodec
                val buildResult = withContext(Dispatchers.Default) {
                    mediaFactory.buildMediaSourceWithAudioInfo(
                        formatInfo,
                        preferredAudioKey = null,
                        preferredCodec = effectiveCodec,
                        preferProgressiveFallback = recoveryAttempts >= 2
                    )
                }
                if (buildResult == null) {
                    _state.value = _state.value.copy(isLoadingSource = false, errorMessage = "No playable video/audio streams found")
                    return@formatLoad
                }
                lastFormatInfo = formatInfo
                discoveredAudioTracks = buildResult.audioTracks

                val fmtDurMs = formatInfo.mediaDurationMs.takeIf { it > 0L } ?: cleanItem.durationMs
                val allowResume = !cleanItem.isShorts && prefs.isAutoResumeEnabled(contentCategory)
                val resumeMs = if (!allowResume) 0L
                else prefs.getResumePositionMs(videoId, fmtDurMs, cleanItem.percentWatched)
                pendingResumeVideoId = if (resumeMs > 2_000L) videoId else null
                pendingResumeSeekMs = resumeMs

                _state.value = _state.value.copy(
                    audioTracks = buildResult.audioTracks,
                    selectedAudioLabel = buildResult.defaultAudioLabel ?: "Original",
                    durationMs = fmtDurMs.coerceAtLeast(0L)
                )
                attachedSurfaceView?.let { p.setVideoSurfaceView(it) }
                p.prepare(buildResult.source)
                if (resumeMs > 2_000L) p.seekTo(resumeMs)
                p.playWhenReady = true
            }

            launch {
                val (details, sb, dislike) = withContext(Dispatchers.IO) {
                    repository.loadVideoEnrichment(
                        videoId = videoId,
                        rawItem = item.raw,
                        includeHeavyDetails = !cleanItem.isShorts,
                        musicOnlySuggestions = isMusicMode,
                        contentCategory = contentCategory
                    )
                }
                val mergedDetails = details?.let { d ->
                    if (dislike != null && d.dislikeCount.isNullOrBlank()) d.copy(dislikeCount = dislike.dislikeCount) else d
                }
                _state.value = _state.value.copy(details = mergedDetails, sponsorSegments = sb)
                mediaSessionConnector?.invalidateMediaSessionMetadata()
                details?.commentsKey?.let { key -> loadComments(key, reset = true) }

                // Populate strict-category Up Next queue when clicking a single card (or Music Mixes filtered out)
                val sugg = mergedDetails?.suggestions.orEmpty().filter {
                    !it.isPlaylist && !it.isShorts && !it.isChannel && !it.videoId.isNullOrBlank()
                }
                if (!cleanItem.isShorts && sugg.isNotEmpty() &&
                    (currentQueue.size <= 1 || (isMusicMode && playlistId == null))
                ) {
                    val base = if (playlistId != null) currentQueue else listOf(cleanItem)
                    currentQueue = (base + sugg).distinctBy { it.videoId ?: it.id }.take(60)
                    currentIndex = currentQueue.indexOfFirst { it.videoId == videoId }.coerceAtLeast(0)
                    _state.value = _state.value.copy(queueVideos = currentQueue, currentQueueIndex = currentIndex)
                }
                // Warm-up next video format metadata in background for gapless Up Next
                currentQueue.getOrNull(currentIndex + 1)?.let { nextVid ->
                    launch(Dispatchers.IO) { repository.prefetchFormatInfo(nextVid) }
                }
            }

            if (!cleanItem.isShorts) {
                launch {
                    val storyboard = withContext(Dispatchers.IO) { repository.loadStoryboard(videoId) }
                    _state.value = _state.value.copy(storyboard = storyboard)
                }
            }
        }
    }

    fun closePlayerUi(keepAudioInBackground: Boolean = false) {
        if (keepAudioInBackground && _state.value.currentVideo != null) {
            setBackgroundAudioMode(true)
        } else {
            stopAndClearPlayer()
        }
    }

    fun stopAndClearPlayer() {
        saveCurrentWatchProgress(persistToDisk = true)
        loadJob?.cancel()
        retryJob?.cancel()
        player?.playWhenReady = false
        player?.stop(true)
        _state.value = PlayerUiState(autoplayEnabled = _state.value.autoplayEnabled)
        onPlaybackRemoteEvent?.invoke(null, 0L, 0L, false, false)
        syncForegroundService(false, forceStop = true)
    }

    fun setBackgroundAudioMode(audioOnly: Boolean) {
        val ts = trackSelector.buildUponParameters().setRendererDisabled(0, audioOnly)
        applyMaxResolutionAndCodec(ts)
        trackSelector.setParameters(ts)
        _state.value = _state.value.copy(
            isBackgroundAudioOnly = audioOnly,
            isPlayerOpen = !audioOnly,
            isInPip = false
        )
        syncForegroundService(_state.value.isPlaying)
    }

    fun openActivePlayerUi() {
        if (_state.value.currentVideo == null) return
        val ts = trackSelector.buildUponParameters().setRendererDisabled(0, false)
        applyMaxResolutionAndCodec(ts)
        trackSelector.setParameters(ts)
        _state.value = _state.value.copy(
            isPlayerOpen = true,
            isBackgroundAudioOnly = false,
            isInPip = false
        )
    }

    fun setInPip(inPip: Boolean) {
        _state.value = _state.value.copy(isInPip = inPip)
    }

    fun togglePlayPause() {
        val p = player ?: return
        p.playWhenReady = !p.playWhenReady
        _state.value = _state.value.copy(
            isPlaying = p.playWhenReady,
            remoteActionNonce = _state.value.remoteActionNonce + 1
        )
    }

    fun setPlayWhenReadyRemote(play: Boolean) {
        val p = player ?: return
        p.playWhenReady = play
        _state.value = _state.value.copy(
            isPlaying = play,
            remoteActionNonce = _state.value.remoteActionNonce + 1
        )
    }

    fun pausePlayback() {
        player?.playWhenReady = false
    }

    fun seekTo(posMs: Long) {
        val target = posMs.coerceAtLeast(0L)
        player?.seekTo(target)
        _state.value = _state.value.copy(positionMs = target)
        _state.value.currentVideo?.videoId?.let { vid ->
            onPlaybackRemoteEvent?.invoke(vid, target, _state.value.durationMs, _state.value.isPlaying, false)
        }
    }

    fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val dur = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (p.currentPosition + deltaMs).coerceIn(0L, dur)
        p.seekTo(target)
        _state.value = _state.value.copy(
            positionMs = target,
            remoteActionNonce = _state.value.remoteActionNonce + 1
        )
        _state.value.currentVideo?.videoId?.let { vid ->
            onPlaybackRemoteEvent?.invoke(vid, target, _state.value.durationMs, _state.value.isPlaying, false)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        player?.setPlaybackParameters(PlaybackParameters(speed))
        prefs.setDefaultPlaybackSpeed(speed)
        _state.value = _state.value.copy(playbackSpeed = speed)
    }

    fun toggleAutoplay() {
        val next = !_state.value.autoplayEnabled
        prefs.setAutoplayEnabled(next)
        _state.value = _state.value.copy(autoplayEnabled = next)
    }

    fun cycleRepeatMode(): TvRepeatMode {
        val next = when (_state.value.repeatMode) {
            TvRepeatMode.OFF -> TvRepeatMode.ONE
            TvRepeatMode.ONE -> TvRepeatMode.ALL
            TvRepeatMode.ALL -> TvRepeatMode.OFF
        }
        setRepeatMode(next)
        return next
    }

    fun setRepeatMode(mode: TvRepeatMode) {
        val isOne = mode == TvRepeatMode.ONE
        player?.repeatMode = if (isOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        _state.value = _state.value.copy(repeatMode = mode, loopVideo = isOne)
    }

    fun toggleLoop() {
        val next = if (_state.value.repeatMode == TvRepeatMode.ONE) TvRepeatMode.OFF else TvRepeatMode.ONE
        setRepeatMode(next)
    }

    fun playNextIfAvailable(): Boolean {
        val nextIdx = currentIndex + 1
        val next = currentQueue.getOrNull(nextIdx) ?: return false
        playVideo(
            next,
            currentQueue,
            isMusicMode = _state.value.isMusicMode,
            contentCategory = _state.value.contentCategory,
            playlistTitle = _state.value.activePlaylistTitle,
            playlistId = _state.value.activePlaylistId,
            startBackgroundAudio = _state.value.isBackgroundAudioOnly,
            openPlayerOverlay = _state.value.isPlayerOpen
        )
        return true
    }

    fun playPreviousIfAvailable(): Boolean {
        val p = player
        if (p != null && p.currentPosition > 4_000L && _state.value.currentVideo?.isShorts != true) {
            p.seekTo(0L)
            return true
        }
        val prevIdx = currentIndex - 1
        val prev = currentQueue.getOrNull(prevIdx) ?: return false
        playVideo(
            prev,
            currentQueue,
            isMusicMode = _state.value.isMusicMode,
            contentCategory = _state.value.contentCategory,
            playlistTitle = _state.value.activePlaylistTitle,
            playlistId = _state.value.activePlaylistId,
            startBackgroundAudio = _state.value.isBackgroundAudioOnly,
            openPlayerOverlay = _state.value.isPlayerOpen
        )
        return true
    }

    fun selectVideoQuality(option: VideoTrackOption?) {
        val builder = trackSelector.buildUponParameters()
        if (option == null) {
            applyMaxResolutionAndCodec(builder)
            builder.clearSelectionOverrides(0)
            _state.value = _state.value.copy(selectedVideoLabel = "Auto")
        } else {
            val mapped = trackSelector.currentMappedTrackInfo
            val groups = mapped?.getTrackGroups(0)
            if (groups != null && option.groupIndex in 0 until groups.length) {
                builder.setSelectionOverride(0, groups, DefaultTrackSelector.SelectionOverride(option.groupIndex, option.trackIndex))
                _state.value = _state.value.copy(selectedVideoLabel = option.label)
            }
        }
        trackSelector.setParameters(builder)
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        val fi = lastFormatInfo
        val vid = _state.value.currentVideo?.videoId
        if (option.trackKey != null && fi != null) {
            val p = player ?: return
            val resumePos = p.currentPosition
            val wasPlaying = p.playWhenReady
            if (vid != null) userManuallyPickedAudioForVideoId = vid
            scope.launch {
                val built = withContext(Dispatchers.Default) {
                    mediaFactory.buildMediaSourceWithAudioInfo(
                        fi,
                        preferredAudioKey = option.trackKey,
                        preferredCodec = prefs.state.value.preferredCodec
                    )
                } ?: return@launch
                p.prepare(built.source)
                if (resumePos > 1_000L) p.seekTo(resumePos)
                p.playWhenReady = wasPlaying
                _state.value = _state.value.copy(selectedAudioLabel = option.label)
            }
            return
        }
        val mapped = trackSelector.currentMappedTrackInfo ?: return
        val groups = mapped.getTrackGroups(1)
        if (option.groupIndex in 0 until groups.length) {
            trackSelector.setParameters(
                trackSelector.buildUponParameters().setSelectionOverride(
                    1, groups, DefaultTrackSelector.SelectionOverride(option.groupIndex, option.trackIndex)
                )
            )
            _state.value = _state.value.copy(selectedAudioLabel = option.label)
        }
    }

    fun selectSubtitleTrack(option: SubtitleTrackOption?) {
        val mapped = trackSelector.currentMappedTrackInfo ?: return
        val textRendererIdx = (0 until mapped.rendererCount).firstOrNull { mapped.getRendererType(it) == C.TRACK_TYPE_TEXT } ?: return
        val builder = trackSelector.buildUponParameters()
        if (option == null) {
            builder.setRendererDisabled(textRendererIdx, true).clearSelectionOverrides(textRendererIdx)
            _state.value = _state.value.copy(selectedSubtitleLabel = "Off", activeCueText = null)
        } else {
            val groups = mapped.getTrackGroups(textRendererIdx)
            if (option.groupIndex in 0 until groups.length) {
                builder.setRendererDisabled(textRendererIdx, false)
                    .setSelectionOverride(textRendererIdx, groups, DefaultTrackSelector.SelectionOverride(option.groupIndex, option.trackIndex))
                _state.value = _state.value.copy(selectedSubtitleLabel = option.label)
            }
        }
        trackSelector.setParameters(builder)
    }

    fun applyTrackPreferences() {
        val b = trackSelector.buildUponParameters()
        applyMaxResolutionAndCodec(b)
        trackSelector.setParameters(b)
    }

    private fun applyMaxResolutionAndCodec(builder: DefaultTrackSelector.ParametersBuilder) {
        val s = prefs.state.value
        val effectiveCap = when {
            useSoftwareDecoderFallback && (s.maxResolutionHeight <= 0 || s.maxResolutionHeight > 720) -> 720
            else -> s.maxResolutionHeight
        }
        if (effectiveCap > 0) {
            val maxW = (effectiveCap * 16) / 9
            builder.setMaxVideoSize(maxW, effectiveCap)
                .setViewportSize(maxW, effectiveCap, false)
        } else {
            // Uncapped: let AdaptiveTrackSelection climb straight up to 1080p60 / 4K
            builder.clearVideoSizeConstraints()
                .clearViewportSizeConstraints()
                .setMaxVideoBitrate(Int.MAX_VALUE)
        }
        builder.setPreferredTextLanguage(null)
    }

    private fun refreshAvailableTracks() {
        val mapped: MappingTrackSelector.MappedTrackInfo = trackSelector.currentMappedTrackInfo ?: return
        val videoOpts = mutableListOf<VideoTrackOption>()
        if (mapped.rendererCount > 0 && mapped.getRendererType(0) == C.TRACK_TYPE_VIDEO) {
            val groups = mapped.getTrackGroups(0)
            for (g in 0 until groups.length) {
                val grp = groups[g]
                for (t in 0 until grp.length) {
                    val fmt: Format = grp.getFormat(t)
                    val h = fmt.height.takeIf { it > 0 } ?: continue
                    val fps = fmt.frameRate.takeIf { it > 0f } ?: 30f
                    val codecTag = when {
                        fmt.codecs?.contains("av01", true) == true -> "AV1"
                        fmt.codecs?.contains("vp9", true) == true || fmt.codecs?.contains("vp09", true) == true -> "VP9"
                        else -> "AVC"
                    }
                    val fpsLabel = if (fps >= 48f) "${fps.toInt()}" else ""
                    videoOpts.add(
                        VideoTrackOption(g, t, fmt.width, h, fps, fmt.codecs, fmt.bitrate, "${h}p$fpsLabel ($codecTag)")
                    )
                }
            }
        }
        val distinctVideos = videoOpts.sortedWith(compareByDescending<VideoTrackOption> { it.height }.thenByDescending { it.fps }).distinctBy { it.label }

        val subOpts = mutableListOf<SubtitleTrackOption>()
        val textIdx = (0 until mapped.rendererCount).firstOrNull { mapped.getRendererType(it) == C.TRACK_TYPE_TEXT }
        if (textIdx != null) {
            val groups = mapped.getTrackGroups(textIdx)
            for (g in 0 until groups.length) {
                val grp = groups[g]
                for (t in 0 until grp.length) {
                    val fmt = grp.getFormat(t)
                    val lang = fmt.language ?: continue
                    subOpts.add(SubtitleTrackOption("${g}_$t", fmt.label ?: lang.uppercase(), lang, false, g, t))
                }
            }
        }
        _state.value = _state.value.copy(
            videoTracks = distinctVideos,
            audioTracks = discoveredAudioTracks.ifEmpty { _state.value.audioTracks },
            subtitleTracks = subOpts.distinctBy { it.label }
        )
    }

    fun loadComments(key: String, reset: Boolean = false) {
        commentsJob?.cancel()
        commentsJob = scope.launch {
            _state.value = _state.value.copy(commentsLoading = true)
            val (list, nextKey) = withContext(Dispatchers.IO) { repository.loadComments(key) }
            val merged = if (reset) list else (_state.value.comments + list).distinctBy { it.id }
            _state.value = _state.value.copy(comments = merged, nextCommentsKey = nextKey, commentsLoading = false)
        }
    }

    fun toggleLike(onResult: (String) -> Unit = {}) {
        val video = _state.value.currentVideo ?: return
        val vid = video.videoId ?: return
        if (!repository.isSignedIn()) {
            onResult("Sign in to like videos")
            return
        }
        val cur = _state.value.details ?: VideoDetailsUi(
            videoId = vid,
            title = video.title,
            author = video.author,
            authorAvatarUrl = null,
            channelId = video.channelId,
            subscriberCount = null,
            viewCount = null,
            publishedDate = null,
            description = null,
            likeCount = null,
            dislikeCount = null,
            likeStatus = 0,
            isSubscribed = false,
            isLive = video.isLive,
            commentsKey = null,
            liveChatKey = null,
            suggestions = emptyList(),
            chapters = emptyList()
        )
        val nextLiked = cur.likeStatus != 1
        _state.value = _state.value.copy(details = cur.copy(likeStatus = if (nextLiked) 1 else 0))
        onResult(if (nextLiked) "Liked video" else "Removed like")
        val raw = activeRawItem
        scope.launch(Dispatchers.IO) {
            val ok = repository.setLike(vid, raw, nextLiked)
            if (!ok) {
                withContext(Dispatchers.Main) {
                    val latest = _state.value.details
                    if (latest != null && latest.videoId == vid) {
                        _state.value = _state.value.copy(details = latest.copy(likeStatus = cur.likeStatus))
                    }
                    onResult("Could not update like")
                }
            }
        }
    }

    fun toggleDislike(onResult: (String) -> Unit = {}) {
        val video = _state.value.currentVideo ?: return
        val vid = video.videoId ?: return
        if (!repository.isSignedIn()) {
            onResult("Sign in to dislike videos")
            return
        }
        val cur = _state.value.details ?: VideoDetailsUi(
            videoId = vid,
            title = video.title,
            author = video.author,
            authorAvatarUrl = null,
            channelId = video.channelId,
            subscriberCount = null,
            viewCount = null,
            publishedDate = null,
            description = null,
            likeCount = null,
            dislikeCount = null,
            likeStatus = 0,
            isSubscribed = false,
            isLive = video.isLive,
            commentsKey = null,
            liveChatKey = null,
            suggestions = emptyList(),
            chapters = emptyList()
        )
        val nextDisliked = cur.likeStatus != 2
        _state.value = _state.value.copy(details = cur.copy(likeStatus = if (nextDisliked) 2 else 0))
        onResult(if (nextDisliked) "Disliked video" else "Removed dislike")
        val raw = activeRawItem
        scope.launch(Dispatchers.IO) {
            val ok = repository.setDislike(vid, raw, nextDisliked)
            if (!ok) {
                withContext(Dispatchers.Main) {
                    val latest = _state.value.details
                    if (latest != null && latest.videoId == vid) {
                        _state.value = _state.value.copy(details = latest.copy(likeStatus = cur.likeStatus))
                    }
                    onResult("Could not update dislike")
                }
            }
        }
    }

    fun toggleSubscribe() {
        val cur = _state.value.details ?: return
        val cid = cur.channelId ?: _state.value.currentVideo?.channelId ?: return
        val nextSub = !cur.isSubscribed
        _state.value = _state.value.copy(details = cur.copy(isSubscribed = nextSub))
        scope.launch(Dispatchers.IO) { repository.setSubscribe(cid, nextSub) }
    }

    fun saveWatchLater(onResult: (Boolean) -> Unit) {
        val item = _state.value.currentVideo ?: return
        val vid = item.videoId ?: return
        prefs.toggleWatchLater(item)
        scope.launch {
            val ok = withContext(Dispatchers.IO) { repository.saveToWatchLater(vid) }
            onResult(ok)
        }
    }

    private fun handlePlaybackError(error: ExoPlaybackException) {
        val cur = _state.value.currentVideo ?: return
        Log.e("GSTvPlayer", "Playback error attempt=$recoveryAttempts vid=${cur.videoId} sw=$useSoftwareDecoderFallback avc=$forceAvcFallback", error)
        val causes = generateSequence(error as Throwable?) { it.cause }.toList()
        val isCodecFailure = error.type == ExoPlaybackException.TYPE_RENDERER || causes.any {
            it is MediaCodecRenderer.DecoderInitializationException ||
                it is IllegalStateException ||
                it.message?.contains("MediaCodec", ignoreCase = true) == true ||
                it.message?.contains("CodecName", ignoreCase = true) == true
        }

        if (isCodecFailure && (!useSoftwareDecoderFallback || !forceAvcFallback)) {
            if (!useSoftwareDecoderFallback) {
                Log.w("GSTvPlayer", "HW MediaCodec failed; switching to SW decoder fallback")
                useSoftwareDecoderFallback = true
            } else {
                Log.w("GSTvPlayer", "SW VP9 failed; falling back to 720p AVC")
                forceAvcFallback = true
            }
            recreatePlayerForFallback()
            retryJob?.cancel()
            retryJob = scope.launch {
                delay(220L)
                playVideoInternal(
                    cur, currentQueue, resetRecovery = false,
                    isMusicMode = _state.value.isMusicMode,
                    contentCategory = _state.value.contentCategory,
                    playlistTitle = _state.value.activePlaylistTitle,
                    playlistId = _state.value.activePlaylistId,
                    startBackgroundAudio = _state.value.isBackgroundAudioOnly,
                    openPlayerOverlay = _state.value.isPlayerOpen
                )
            }
            return
        }

        if (recoveryAttempts < 3) {
            recoveryAttempts++
            if (recoveryAttempts >= 2) {
                cur.videoId?.let { repository.clearFormatCache() }
            }
            retryJob?.cancel()
            retryJob = scope.launch {
                delay(700L * recoveryAttempts)
                playVideoInternal(
                    cur, currentQueue, resetRecovery = false,
                    isMusicMode = _state.value.isMusicMode,
                    contentCategory = _state.value.contentCategory,
                    playlistTitle = _state.value.activePlaylistTitle,
                    playlistId = _state.value.activePlaylistId,
                    startBackgroundAudio = _state.value.isBackgroundAudioOnly,
                    openPlayerOverlay = _state.value.isPlayerOpen
                )
            }
        } else {
            _state.value = _state.value.copy(
                isLoadingSource = false,
                isBuffering = false,
                errorMessage = "Playback failed (${error.cause?.localizedMessage ?: "Stream/codec error"})"
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val p = player
                if (p != null && _state.value.currentVideo != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.coerceAtLeast(0L)
                    val buf = p.bufferedPosition.coerceAtLeast(0L)

                    val segs = _state.value.sponsorSegments
                    if (prefs.state.value.sponsorBlockEnabled && segs.isNotEmpty() && p.playWhenReady) {
                        val hit = segs.firstOrNull { seg ->
                            val key = "${seg.startMs}_${seg.endMs}"
                            !skippedSegments.contains(key) && pos in seg.startMs..(seg.endMs - 300)
                        }
                        if (hit != null) {
                            skippedSegments.add("${hit.startMs}_${hit.endMs}")
                            p.seekTo(hit.endMs)
                            _state.value = _state.value.copy(activeSponsorSkipHint = "Skipped ${hit.category}")
                        }
                    }

                    val sec = pos / 1000L
                    val vid = _state.value.currentVideo?.videoId
                    val allowResumeSave = _state.value.currentVideo?.isShorts != true &&
                        prefs.isAutoResumeEnabled(_state.value.contentCategory)
                    if (allowResumeSave && vid != null && p.playWhenReady && sec > 3L) {
                        if (lastLocalSaveSec < 0L || kotlin.math.abs(sec - lastLocalSaveSec) >= 5L) {
                            lastLocalSaveSec = sec
                            prefs.saveWatchProgress(vid, pos, dur, persistToDisk = (sec % 15L == 0L))
                        }
                        if (sec >= 15L && (lastReportedHistorySec < 0L || sec - lastReportedHistorySec >= 30L)) {
                            lastReportedHistorySec = sec
                            scope.launch(Dispatchers.IO) { repository.reportHistoryPosition(vid, sec.toFloat()) }
                        }
                    }

                    _state.value = _state.value.copy(
                        positionMs = pos,
                        durationMs = if (dur > 0) dur else _state.value.durationMs,
                        bufferedMs = buf
                    )
                }
                delay(350L)
            }
        }
    }

    private fun saveCurrentWatchProgress(persistToDisk: Boolean) {
        val cur = _state.value.currentVideo ?: return
        val vid = cur.videoId ?: return
        if (cur.isShorts || !prefs.isAutoResumeEnabled(_state.value.contentCategory)) return
        val p = player ?: return
        val pos = p.currentPosition.coerceAtLeast(0L)
        val dur = p.duration.coerceAtLeast(_state.value.durationMs)
        prefs.saveWatchProgress(vid, pos, dur, persistToDisk = persistToDisk)
    }

    private fun syncForegroundService(shouldRun: Boolean, forceStop: Boolean = false) {
        val bgMode = prefs.state.value.backgroundPlayMode
        val curState = _state.value
        val transitioning = !forceStop && curState.currentVideo != null &&
            (curState.isLoadingSource || curState.isBuffering || curState.isBackgroundAudioOnly)
        val allowService = !forceStop &&
            (curState.isBackgroundAudioOnly || (bgMode != BackgroundPlayMode.OFF && (shouldRun || transitioning)))
        if (allowService) {
            val intent = Intent(appContext, TvMediaPlaybackService::class.java).apply {
                action = TvMediaPlaybackService.ACTION_START
                putExtra(TvMediaPlaybackService.EXTRA_TITLE, curState.currentVideo?.title ?: "GS Tube TV")
                putExtra(TvMediaPlaybackService.EXTRA_AUTHOR, curState.currentVideo?.author ?: "")
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) appContext.startForegroundService(intent)
                else appContext.startService(intent)
            }
        } else if (forceStop || (!shouldRun && !transitioning)) {
            runCatching { appContext.stopService(Intent(appContext, TvMediaPlaybackService::class.java)) }
        }
    }

    fun handleAppBackgrounded() {
        saveCurrentWatchProgress(persistToDisk = true)
        if (prefs.state.value.backgroundPlayMode == BackgroundPlayMode.OFF && !_state.value.isInPip) {
            pausePlayback()
        } else if (prefs.state.value.backgroundPlayMode == BackgroundPlayMode.ALWAYS && !_state.value.isInPip) {
            setBackgroundAudioMode(true)
        }
    }

    fun release() {
        saveCurrentWatchProgress(persistToDisk = true)
        loadJob?.cancel()
        retryJob?.cancel()
        tickerJob?.cancel()
        commentsJob?.cancel()
        mediaSessionConnector?.setPlayer(null)
        mediaSession?.release()
        player?.release()
        player = null
        syncForegroundService(false, forceStop = true)
    }
}
