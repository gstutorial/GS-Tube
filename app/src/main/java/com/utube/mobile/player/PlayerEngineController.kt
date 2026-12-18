package com.utube.mobile.player

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.util.Log
import android.view.TextureView
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.DefaultLoadControl
import com.google.android.exoplayer2.DefaultRenderersFactory
import com.google.android.exoplayer2.ExoPlaybackException
import com.google.android.exoplayer2.ExoPlayerFactory
import com.google.android.exoplayer2.PlaybackParameters
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.SimpleExoPlayer
import com.google.android.exoplayer2.audio.AudioAttributes
import com.google.android.exoplayer2.ext.mediasession.MediaSessionConnector
import com.google.android.exoplayer2.source.TrackGroupArray
import com.google.android.exoplayer2.source.sabr.parser.exceptions.PoTokenError
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrBackoffError
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrReloadPlayerError
import com.google.android.exoplayer2.text.Cue
import com.google.android.exoplayer2.text.TextOutput
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.trackselection.TrackSelectionArray
import com.google.android.exoplayer2.video.VideoListener
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.utube.mobile.engine.AudioTrackOption
import com.utube.mobile.engine.CommentPostResult
import com.utube.mobile.engine.CommentUi
import com.utube.mobile.engine.PlayerUiState
import com.utube.mobile.engine.PreferredCodec
import com.utube.mobile.engine.SponsorSegmentUi
import com.utube.mobile.engine.SubtitleTrackOption
import com.utube.mobile.engine.UTubePreferences
import com.utube.mobile.engine.UTubeRepository
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.engine.VideoTrackOption
import com.utube.mobile.notifications.UploadNotificationManager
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

class PlayerEngineController(
    context: Context,
    private val repository: UTubeRepository,
    private val prefs: UTubePreferences
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mediaFactory = ExoMediaFactory(appContext)
    private var trackSelector = DefaultTrackSelector(AdaptiveTrackSelection.Factory())

    private var player: SimpleExoPlayer? = null
    private var warmPlayer: SimpleExoPlayer? = null
    private var warmTrackSelector: DefaultTrackSelector? = null
    private var warmVideoId: String? = null
    private var warmFormatInfo: MediaItemFormatInfo? = null
    private var warmAudioTracks: List<AudioTrackOption> = emptyList()
    private var warmDefaultAudioLabel: String? = null
    private var warmIsReady: Boolean = false
    private var mediaSession: MediaSessionCompat? = null
    private var mediaSessionConnector: MediaSessionConnector? = null

    private var loadJob: Job? = null
    private var preloadJob: Job? = null
    private var retryJob: Job? = null
    private var tickerJob: Job? = null
    private var commentsJob: Job? = null

    private var activeRawItem: MediaItem? = null
    private var currentQueue: List<VideoCardItem> = emptyList()
    private var currentIndex: Int = -1
    private var recoveryAttempts = 0
    private var lastReportedHistorySec = -1L
    private var lastLocalSaveSec = -1L
    private var pendingResumeVideoId: String? = null
    private var pendingResumeSeekMs: Long = 0L
    private var initialHistoryReportedForVideoId: String? = null
    private var autoSelectedOriginalVideoId: String? = null
    private var userManuallyPickedAudioForVideoId: String? = null
    private var lastFormatInfo: MediaItemFormatInfo? = null
    private var discoveredAudioTracks: List<AudioTrackOption> = emptyList()
    private val skippedSegments = mutableSetOf<String>()
    private var attachedShortsTv: TextureView? = null
    private var attachedShortsVideoId: String? = null
    private var attachedShortsGen: Int = -1
    private var pendingPlayAfterShortsSurface: Boolean = false

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    val exoPlayer: SimpleExoPlayer? get() = player

    fun ensurePlayer(): SimpleExoPlayer {
        player?.let { return it }

        val newPlayer = buildPlayerInstance(trackSelector, forShortsWarmup = false)
        applyTrackPreferences()

        val session = MediaSessionCompat(appContext, "GSTubeSession").apply {
            isActive = true
        }
        val connector = MediaSessionConnector(session).apply {
            setMediaMetadataProvider {
                val v = _state.value.currentVideo
                val meta = _state.value.details
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, meta?.title ?: v?.title ?: "GS Tube")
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
        MediaPlaybackService.activeSessionToken = session.sessionToken
        startTicker()
        return newPlayer
    }

    private fun buildPlayerInstance(selector: DefaultTrackSelector, forShortsWarmup: Boolean): SimpleExoPlayer {
        val loadControl = if (forShortsWarmup) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(2_500, 6_000, 250, 500)
                .setBackBuffer(0, false)
                .setPrioritizeTimeOverSizeThresholds(true)
                .setTargetBufferBytes(5 * 1024 * 1024)
                .createDefaultLoadControl()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(6_000, 16_000, 350, 900)
                .setBackBuffer(0, false)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setTargetBufferBytes(10 * 1024 * 1024)
                .createDefaultLoadControl()
        }
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val newPlayer = ExoPlayerFactory.newSimpleInstance(
            appContext,
            renderersFactory,
            selector,
            loadControl
        ).apply {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.CONTENT_TYPE_MOVIE)
                .build()
            setAudioAttributes(attrs, !forShortsWarmup)
            playWhenReady = !forShortsWarmup
            if (forShortsWarmup) volume = 0f
            setPlaybackParameters(PlaybackParameters(prefs.state.value.defaultPlaybackSpeed))
        }

        newPlayer.addListener(object : Player.EventListener {
            override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
                if (warmPlayer === newPlayer) {
                    if (playbackState == Player.STATE_READY) {
                        warmIsReady = true
                    }
                    return
                }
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
                        scope.launch(Dispatchers.IO) {
                            repository.reportHistoryPosition(activeId, startSec)
                        }
                    }
                    refreshAvailableTracks()
                }
                if (!playWhenReady && playbackState == Player.STATE_READY) {
                    saveCurrentWatchProgress(persistToDisk = true)
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (_state.value.currentVideo?.isShorts == true || _state.value.loopVideo) {
                        Log.d("UTubeShortsVideo", "loopRestart STATE_ENDED videoId=${_state.value.currentVideo?.videoId}")
                        newPlayer.seekTo(0L)
                        newPlayer.playWhenReady = true
                    } else if (_state.value.autoplayEnabled) {
                        playNextIfAvailable()
                    }
                }
                syncForegroundService(playing)
            }

            override fun onTracksChanged(trackGroups: TrackGroupArray, trackSelections: TrackSelectionArray) {
                if (player !== newPlayer) return
                refreshAvailableTracks()
            }

            override fun onPlayerError(error: ExoPlaybackException) {
                if (warmPlayer === newPlayer) {
                    warmVideoId = null
                    warmIsReady = false
                    return
                }
                if (player !== newPlayer) return
                handlePlaybackError(error)
            }
        })

        newPlayer.addVideoListener(object : VideoListener {
            override fun onVideoSizeChanged(
                width: Int,
                height: Int,
                unappliedRotationDegrees: Int,
                pixelWidthHeightRatio: Float
            ) {
                if (player !== newPlayer) return
                _state.value = _state.value.copy(videoWidth = width, videoHeight = height)
            }

            override fun onRenderedFirstFrame() {
                if (player !== newPlayer) return
                Log.d("UTubeShortsVideo", "onRenderedFirstFrame videoId=${_state.value.currentVideo?.videoId} gen=${_state.value.playerGeneration}")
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

    private fun releaseWarmPlayer() {
        warmPlayer?.stop(true)
        warmPlayer?.release()
        warmPlayer = null
        warmTrackSelector = null
        warmVideoId = null
        warmFormatInfo = null
        warmAudioTracks = emptyList()
        warmDefaultAudioLabel = null
        warmIsReady = false
    }

    private fun scheduleShortsPreload() {
        preloadJob = scope.launch(Dispatchers.IO) {
            val next1 = currentQueue.getOrNull(currentIndex + 1)
            val next2 = currentQueue.getOrNull(currentIndex + 2)
            val next1Id = next1?.videoId
            if (next1 != null && next1Id != null) {
                val fi = repository.loadFormatInfo(next1)
                if (fi != null && !fi.isUnplayable) {
                    val built = withContext(Dispatchers.Default) {
                        mediaFactory.buildMediaSourceWithAudioInfo(
                            fi,
                            preferredAudioKey = null,
                            preferredCodec = prefs.state.value.preferredCodec
                        )
                    }
                    if (built != null) {
                        withContext(Dispatchers.Main) {
                            // Only pre-warm if active queue hasn't moved past next1
                            val expectedId = currentQueue.getOrNull(currentIndex + 1)?.videoId
                            if (expectedId == next1Id && _state.value.currentVideo?.isShorts == true) {
                                val ts = warmTrackSelector ?: DefaultTrackSelector(AdaptiveTrackSelection.Factory()).also {
                                    warmTrackSelector = it
                                }
                                val wp = warmPlayer ?: buildPlayerInstance(
                                    ts,
                                    forShortsWarmup = true
                                ).also { warmPlayer = it }
                                // Keep video renderer disabled during warm-up so ExoPlayer never opens a competing
                                // hardware MediaCodec on a DummySurface (the main cause of frozen/audio-only Shorts).
                                ts.setParameters(
                                    ts.buildUponParameters()
                                        .setRendererDisabled(0, true)
                                        .setMaxVideoSize(1920, 1920)
                                )
                                warmVideoId = next1Id
                                warmFormatInfo = fi
                                warmAudioTracks = built.audioTracks
                                warmDefaultAudioLabel = built.defaultAudioLabel
                                warmIsReady = false
                                // Use REPEAT_MODE_OFF + STATE_ENDED seekTo(0) for reliable SabrMediaSource looping
                                wp.repeatMode = Player.REPEAT_MODE_OFF
                                wp.setVideoTextureView(null)
                                wp.volume = 0f
                                wp.playWhenReady = false
                                wp.prepare(built.source, true, true)
                            }
                        }
                    }
                }
            }
            if (next2 != null) repository.prefetchFormatInfo(next2)
        }
    }

    fun attachShortsTextureView(videoId: String, tv: TextureView) {
        val active = player ?: ensurePlayer()
        if (_state.value.currentVideo?.videoId != videoId) return
        val gen = _state.value.playerGeneration
        warmPlayer?.clearVideoTextureView(tv)
        val sameSurface = attachedShortsTv === tv &&
            attachedShortsVideoId == videoId &&
            attachedShortsGen == gen
        if (!sameSurface) {
            attachedShortsTv = tv
            attachedShortsVideoId = videoId
            attachedShortsGen = gen
            active.setVideoTextureView(tv)
            // Ensure video renderer is enabled ONLY after the real TextureView surface is attached
            val b = trackSelector.buildUponParameters().setRendererDisabled(0, false)
            applyMaxResolutionAndCodec(b)
            trackSelector.setParameters(b)
            Log.d("UTubeShortsVideo", "attachShortsTextureView videoId=$videoId gen=$gen avail=${tv.isAvailable} warmState=${active.playbackState}")
        }
        if (pendingPlayAfterShortsSurface) {
            pendingPlayAfterShortsSurface = false
            active.playWhenReady = true
        }
    }

    fun detachShortsTextureView(tv: TextureView) {
        if (attachedShortsTv === tv) {
            attachedShortsTv = null
            attachedShortsVideoId = null
        }
        player?.clearVideoTextureView(tv)
        warmPlayer?.clearVideoTextureView(tv)
    }

    fun playVideo(
        item: VideoCardItem,
        queue: List<VideoCardItem> = listOf(item),
        isMusicMode: Boolean = false,
        playlistTitle: String? = null,
        playlistId: String? = null
    ) {
        playVideoInternal(
            item = item,
            queue = queue,
            resetRecovery = true,
            isMusicMode = isMusicMode,
            playlistTitle = playlistTitle,
            playlistId = playlistId
        )
    }

    fun shuffleQueue() {
        val current = currentQueue.getOrNull(currentIndex)
        if (currentQueue.size <= 1) return
        val others = currentQueue.filterIndexed { i, _ -> i != currentIndex }.shuffled()
        currentQueue = if (current != null) listOf(current) + others else others
        currentIndex = 0
        _state.value = _state.value.copy(queueVideos = currentQueue, currentQueueIndex = 0)
    }

    fun playNextInQueue(item: VideoCardItem) {
        val vid = item.videoId ?: return
        if (_state.value.currentVideo == null || currentQueue.isEmpty()) {
            playVideo(item, listOf(item))
            return
        }
        val activeId = _state.value.currentVideo?.videoId
        if (activeId == vid) return
        val mutable = currentQueue.filterNot { it.videoId == vid }.toMutableList()
        val activeIdx = mutable.indexOfFirst { it.videoId == activeId }
            .let { if (it >= 0) it else currentIndex.coerceIn(-1, mutable.lastIndex) }
        currentIndex = activeIdx.coerceAtLeast(0)
        val insertAt = (activeIdx + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, item)
        currentQueue = mutable
        _state.value = _state.value.copy(queueVideos = currentQueue, currentQueueIndex = currentIndex)
    }

    fun addLastInQueue(item: VideoCardItem) {
        val vid = item.videoId ?: return
        if (_state.value.currentVideo == null || currentQueue.isEmpty()) {
            playVideo(item, listOf(item))
            return
        }
        val activeId = _state.value.currentVideo?.videoId
        if (activeId == vid) return
        val mutable = currentQueue.filterNot { it.videoId == vid }.toMutableList()
        val activeIdx = mutable.indexOfFirst { it.videoId == activeId }
        if (activeIdx >= 0) currentIndex = activeIdx
        mutable.add(item)
        currentQueue = mutable
        _state.value = _state.value.copy(queueVideos = currentQueue, currentQueueIndex = currentIndex)
    }

    fun removeFromQueue(index: Int) {
        if (index !in currentQueue.indices || index == currentIndex) return
        val mutable = currentQueue.toMutableList()
        mutable.removeAt(index)
        if (index < currentIndex) currentIndex = (currentIndex - 1).coerceAtLeast(0)
        currentQueue = mutable
        _state.value = _state.value.copy(queueVideos = currentQueue, currentQueueIndex = currentIndex)
    }

    fun playQueueIndex(index: Int) {
        val target = currentQueue.getOrNull(index) ?: return
        playVideo(
            target,
            currentQueue,
            isMusicMode = _state.value.isMusicMode,
            playlistTitle = _state.value.activePlaylistTitle,
            playlistId = _state.value.activePlaylistId
        )
    }

    fun toggleAutoplay() {
        _state.value = _state.value.copy(autoplayEnabled = !_state.value.autoplayEnabled)
    }

    fun toggleLoop() {
        val next = !_state.value.loopVideo
        player?.repeatMode = if (next) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        _state.value = _state.value.copy(loopVideo = next)
    }

    private fun playVideoInternal(
        item: VideoCardItem,
        queue: List<VideoCardItem>,
        resetRecovery: Boolean,
        isMusicMode: Boolean = false,
        playlistTitle: String? = null,
        playlistId: String? = null
    ) {
        val videoId = item.videoId ?: return
        saveCurrentWatchProgress(persistToDisk = true)
        activeRawItem = item.raw
        val cleanItem = item.withoutRaw()
        val rawList = if (queue.isNotEmpty()) queue else listOf(cleanItem)
        currentQueue = if (cleanItem.isShorts) {
            val idx = rawList.indexOfFirst { it.videoId == videoId }.coerceAtLeast(0)
            val from = (idx - 2).coerceAtLeast(0)
            val to = (idx + 8).coerceAtMost(rawList.size)
            rawList.subList(from, to).map { it.withoutRaw() }
        } else if (isMusicMode) {
            rawList.filterNot { it.isShorts || it.isChannel }
                .ifEmpty { listOf(cleanItem) }
                .take(60)
                .map { it.withoutRaw() }
        } else {
            rawList.take(50).map { it.withoutRaw() }
        }
        currentIndex = currentQueue.indexOfFirst { it.videoId == videoId }.coerceAtLeast(0)
        if (resetRecovery) {
            recoveryAttempts = 0
            retryJob?.cancel()
        }
        lastReportedHistorySec = -1L
        lastLocalSaveSec = -1L
        pendingResumeVideoId = null
        pendingResumeSeekMs = 0L
        initialHistoryReportedForVideoId = null
        autoSelectedOriginalVideoId = null
        userManuallyPickedAudioForVideoId = null
        lastFormatInfo = null
        discoveredAudioTracks = emptyList()
        skippedSegments.clear()

        loadJob?.cancel()
        preloadJob?.cancel()

        val canPromoteWarm = cleanItem.isShorts && warmVideoId == videoId && warmPlayer != null
        attachedShortsTv = null
        attachedShortsVideoId = null
        pendingPlayAfterShortsSurface = false
        if (!cleanItem.isShorts) {
            releaseWarmPlayer()
        }

        if (canPromoteWarm) {
            val oldPlayer = ensurePlayer()
            val oldTs = trackSelector
            oldPlayer.playWhenReady = false
            oldPlayer.setVideoTextureView(null)
            oldPlayer.stop(true)

            val promoted = warmPlayer!!
            val promotedTs = warmTrackSelector ?: trackSelector
            val promotedFi = warmFormatInfo
            val promotedAudio = warmAudioTracks
            val promotedAudioLabel = warmDefaultAudioLabel
            val wasReady = warmIsReady

            player = promoted
            trackSelector = promotedTs
            // Keep video renderer disabled until attachShortsTextureView binds the real TextureView;
            // applyMaxResolutionAndCodec keeps Shorts resolution/audio preferences ready.
            val b = promotedTs.buildUponParameters()
            applyMaxResolutionAndCodec(b)
            promotedTs.setParameters(b)
            lastFormatInfo = promotedFi
            discoveredAudioTracks = promotedAudio

            // Recycle previous active player into warmPlayer slot for upcoming Shorts
            warmPlayer = oldPlayer
            warmTrackSelector = oldTs
            warmVideoId = null
            warmFormatInfo = null
            warmAudioTracks = emptyList()
            warmDefaultAudioLabel = null
            warmIsReady = false

            promoted.repeatMode = Player.REPEAT_MODE_OFF
            promoted.volume = 1f
            // Defer starting playback until attachShortsTextureView connects the real surface
            promoted.playWhenReady = false
            pendingPlayAfterShortsSurface = true
            mediaSessionConnector?.setPlayer(promoted)

            val fmt = promoted.videoFormat
            if (promoted.playbackState == Player.STATE_READY && initialHistoryReportedForVideoId != videoId) {
                initialHistoryReportedForVideoId = videoId
                prefs.addWatchHistory(cleanItem)
                scope.launch(Dispatchers.IO) {
                    repository.reportHistoryPosition(videoId, 1f)
                }
            }
            _state.value = _state.value.copy(
                currentVideo = cleanItem,
                isLoadingSource = !wasReady,
                hasFirstFrame = false,
                errorMessage = null,
                isMiniPlayer = false,
                details = null,
                sponsorSegments = emptyList(),
                activeSponsorSkipHint = null,
                storyboard = null,
                comments = emptyList(),
                nextCommentsKey = null,
                activeCueText = null,
                positionMs = 0L,
                durationMs = (promotedFi?.mediaDurationMs?.takeIf { it > 0 } ?: cleanItem.durationMs).coerceAtLeast(0L),
                videoWidth = fmt?.width ?: _state.value.videoWidth,
                videoHeight = fmt?.height ?: _state.value.videoHeight,
                audioTracks = promotedAudio,
                selectedAudioLabel = promotedAudioLabel ?: "Original",
                queueVideos = currentQueue,
                currentQueueIndex = currentIndex,
                isMusicMode = isMusicMode,
                activePlaylistTitle = playlistTitle,
                activePlaylistId = playlistId,
                playerGeneration = _state.value.playerGeneration + 1
            )
            loadJob = scope.launch {
                scheduleShortsPreload()
                launch {
                    delay(280L)
                    val (details, sb, _) = withContext(Dispatchers.IO) {
                        repository.loadVideoEnrichment(
                            videoId = videoId,
                            rawItem = activeRawItem,
                            includeHeavyDetails = false
                        )
                    }
                    _state.value = _state.value.copy(details = details, sponsorSegments = sb)
                    mediaSessionConnector?.invalidateMediaSessionMetadata()
                    details?.commentsKey?.let { loadComments(it, reset = true) }
                }
            }
            return
        }

        val p = ensurePlayer()
        // Halt previous playback immediately so swiping Shorts never leaks old audio into new card
        p.playWhenReady = false
        // Keep REPEAT_MODE_OFF for Shorts so SabrMediaSource reaches STATE_ENDED cleanly and loops via seekTo(0)
        p.repeatMode = if (!cleanItem.isShorts && _state.value.loopVideo) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        val resetTs = trackSelector.buildUponParameters().setRendererDisabled(0, false)
        applyMaxResolutionAndCodec(resetTs)
        trackSelector.setParameters(resetTs)

        _state.value = _state.value.copy(
            currentVideo = cleanItem,
            isLoadingSource = true,
            hasFirstFrame = false,
            errorMessage = null,
            isMiniPlayer = false,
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
            activePlaylistTitle = playlistTitle,
            activePlaylistId = playlistId,
            playerGeneration = if (cleanItem.isShorts) _state.value.playerGeneration + 1 else _state.value.playerGeneration
        )

        loadJob = scope.launch {
            // Parallel load: format info (fast/cached for Shorts) + debounced enrichment + storyboard (non-Shorts only)
            val formatJob = launch formatLoad@{
                val formatInfo = withContext(Dispatchers.IO) { repository.loadFormatInfo(item) }
                if (formatInfo == null || formatInfo.isUnplayable) {
                    _state.value = _state.value.copy(
                        isLoadingSource = false,
                        errorMessage = formatInfo?.playabilityReason ?: "Unable to load playable stream"
                    )
                    return@formatLoad
                }
                lastFormatInfo = formatInfo
                val built = withContext(Dispatchers.Default) {
                    mediaFactory.buildMediaSourceWithAudioInfo(
                        formatInfo,
                        preferredAudioKey = null,
                        preferredCodec = prefs.state.value.preferredCodec
                    )
                }
                if (built == null) {
                    _state.value = _state.value.copy(
                        isLoadingSource = false,
                        errorMessage = "No compatible stream format returned"
                    )
                    return@formatLoad
                }
                discoveredAudioTracks = built.audioTracks
                val effectiveDurMs = formatInfo.mediaDurationMs.takeIf { it > 0 } ?: cleanItem.durationMs
                // Music tab songs always play from 0:00 (no auto-resume); Shorts also start at 0:00
                val resumeMs = if (!cleanItem.isShorts && !isMusicMode) {
                    prefs.getResumePositionMs(videoId, effectiveDurMs, cleanItem.percentWatched)
                } else 0L
                if (resumeMs > 2_000L) {
                    pendingResumeVideoId = videoId
                    pendingResumeSeekMs = resumeMs
                    p.seekTo(resumeMs)
                    p.prepare(built.source, false, false)
                } else {
                    pendingResumeVideoId = null
                    pendingResumeSeekMs = 0L
                    p.prepare(built.source, true, true)
                }
                if (cleanItem.isShorts && attachedShortsTv == null) {
                    pendingPlayAfterShortsSurface = true
                    p.playWhenReady = false
                } else {
                    p.playWhenReady = true
                }
                _state.value = _state.value.copy(
                    isLoadingSource = false,
                    positionMs = resumeMs,
                    durationMs = effectiveDurMs.coerceAtLeast(_state.value.durationMs),
                    audioTracks = built.audioTracks,
                    selectedAudioLabel = built.defaultAudioLabel ?: "Original"
                )
                if (cleanItem.isShorts) {
                    scheduleShortsPreload()
                }
            }

            launch {
                if (cleanItem.isShorts) delay(320L)
                val (details, sb, _) = withContext(Dispatchers.IO) {
                    repository.loadVideoEnrichment(
                        videoId = videoId,
                        rawItem = activeRawItem,
                        includeHeavyDetails = !cleanItem.isShorts,
                        musicOnlySuggestions = isMusicMode
                    )
                }
                if (isMusicMode && (currentQueue.size - currentIndex) < 5) {
                    val existingIds = currentQueue.mapNotNull { it.videoId }.toSet()
                    val moreMusic = withContext(Dispatchers.IO) {
                        repository.loadMusicRecommendations(existingIds)
                    }
                    if (moreMusic.isNotEmpty()) {
                        currentQueue = (currentQueue + moreMusic).distinctBy { it.videoId ?: it.id }.take(80)
                    }
                }
                _state.value = _state.value.copy(
                    details = details,
                    sponsorSegments = sb,
                    queueVideos = currentQueue
                )
                mediaSessionConnector?.invalidateMediaSessionMetadata()
                details?.commentsKey?.let { loadComments(it, reset = true) }
            }

            if (!cleanItem.isShorts) {
                launch {
                    val sb = withContext(Dispatchers.IO) { repository.loadStoryboard(videoId) }
                    _state.value = _state.value.copy(storyboard = sb)
                }
            }

            formatJob.join()
        }
    }

    fun togglePlayPause() {
        val p = player ?: return
        p.playWhenReady = !p.playWhenReady
    }

    fun pausePlayback(stopService: Boolean = false) {
        saveCurrentWatchProgress(persistToDisk = true)
        player?.playWhenReady = false
        _state.value = _state.value.copy(isPlaying = false, isBuffering = false)
        if (stopService) {
            appContext.stopService(Intent(appContext, MediaPlaybackService::class.java))
        }
    }

    fun seekTo(positionMs: Long) {
        val p = player ?: return
        val clamped = positionMs.coerceIn(0L, p.duration.coerceAtLeast(0L))
        p.seekTo(clamped)
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun seekBy(deltaMs: Long) {
        val p = player ?: return
        seekTo(p.currentPosition + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        player?.setPlaybackParameters(PlaybackParameters(clamped))
        _state.value = _state.value.copy(playbackSpeed = clamped)
    }

    fun setFullscreen(fullscreen: Boolean) {
        _state.value = _state.value.copy(isFullscreen = fullscreen)
    }

    fun setMiniPlayer(mini: Boolean) {
        _state.value = _state.value.copy(isMiniPlayer = mini)
    }

    fun setInPip(pip: Boolean) {
        _state.value = _state.value.copy(isInPip = pip)
    }

    fun playNextIfAvailable(): Boolean {
        val keepMusic = _state.value.isMusicMode
        val keepPlTitle = _state.value.activePlaylistTitle
        val keepPlId = _state.value.activePlaylistId
        val suggestions = _state.value.details?.suggestions.orEmpty()
        if (currentIndex + 1 in currentQueue.indices) {
            playVideo(
                currentQueue[currentIndex + 1],
                currentQueue,
                isMusicMode = keepMusic,
                playlistTitle = keepPlTitle,
                playlistId = keepPlId
            )
            return true
        }
        val musicFiltered = if (keepMusic) {
            suggestions.filter { repository.isLikelyMusicItem(it) }
        } else {
            suggestions
        }
        val firstNext = musicFiltered.firstOrNull { !it.videoId.isNullOrBlank() }
        if (firstNext != null) {
            playVideo(firstNext, listOf(firstNext) + musicFiltered.drop(1), isMusicMode = keepMusic)
            return true
        }
        return false
    }

    fun playPreviousIfAvailable(): Boolean {
        if ((player?.currentPosition ?: 0L) > 5_000L) {
            seekTo(0L)
            return true
        }
        if (currentIndex - 1 in currentQueue.indices) {
            playVideo(
                currentQueue[currentIndex - 1],
                currentQueue,
                isMusicMode = _state.value.isMusicMode,
                playlistTitle = _state.value.activePlaylistTitle,
                playlistId = _state.value.activePlaylistId
            )
            return true
        }
        return false
    }

    fun selectVideoTrack(option: VideoTrackOption?) {
        val mapped = trackSelector.currentMappedTrackInfo ?: return
        val builder = trackSelector.buildUponParameters()
        if (option == null) {
            builder.clearSelectionOverrides(0)
            applyMaxResolutionAndCodec(builder)
            _state.value = _state.value.copy(selectedVideoLabel = "Auto")
        } else {
            builder.setSelectionOverride(
                0,
                mapped.getTrackGroups(0),
                DefaultTrackSelector.SelectionOverride(option.groupIndex, option.trackIndex)
            )
            _state.value = _state.value.copy(selectedVideoLabel = option.label)
        }
        trackSelector.setParameters(builder)
    }

    fun selectAudioTrack(option: AudioTrackOption?) {
        val fi = lastFormatInfo
        if (fi != null && discoveredAudioTracks.isNotEmpty() && (option == null || option.trackKey != null)) {
            val p = player ?: return
            userManuallyPickedAudioForVideoId = _state.value.currentVideo?.videoId
            scope.launch {
                val resumePos = p.currentPosition.coerceAtLeast(0L)
                val wasPlaying = p.playWhenReady
                val built = withContext(Dispatchers.Default) {
                    mediaFactory.buildMediaSourceWithAudioInfo(
                        fi,
                        preferredAudioKey = option?.trackKey,
                        preferredCodec = prefs.state.value.preferredCodec
                    )
                } ?: return@launch
                p.prepare(built.source, false, false)
                if (resumePos > 0L) p.seekTo(resumePos)
                p.playWhenReady = wasPlaying
                _state.value = _state.value.copy(
                    selectedAudioLabel = option?.label ?: built.defaultAudioLabel ?: "Original"
                )
            }
            return
        }

        val mapped = trackSelector.currentMappedTrackInfo ?: return
        val builder = trackSelector.buildUponParameters()
        userManuallyPickedAudioForVideoId = _state.value.currentVideo?.videoId
        if (option == null) {
            builder.clearSelectionOverrides(1)
            _state.value = _state.value.copy(selectedAudioLabel = "Original")
        } else {
            builder.setSelectionOverride(
                1,
                mapped.getTrackGroups(1),
                DefaultTrackSelector.SelectionOverride(option.groupIndex, option.trackIndex)
            )
            _state.value = _state.value.copy(selectedAudioLabel = option.label)
        }
        trackSelector.setParameters(builder)
    }

    fun selectSubtitleTrack(option: SubtitleTrackOption?) {
        val mapped = trackSelector.currentMappedTrackInfo ?: return
        val builder = trackSelector.buildUponParameters()
        if (option == null || option.groupIndex < 0) {
            builder.setRendererDisabled(2, true)
            builder.clearSelectionOverrides(2)
            _state.value = _state.value.copy(selectedSubtitleLabel = "Off", activeCueText = null)
        } else {
            builder.setRendererDisabled(2, false)
            builder.setSelectionOverride(
                2,
                mapped.getTrackGroups(2),
                DefaultTrackSelector.SelectionOverride(option.groupIndex, option.trackIndex)
            )
            _state.value = _state.value.copy(selectedSubtitleLabel = option.label)
        }
        trackSelector.setParameters(builder)
    }

    fun applyTrackPreferences() {
        val builder = trackSelector.buildUponParameters()
        applyMaxResolutionAndCodec(builder)
        trackSelector.setParameters(builder)
    }

    private fun applyMaxResolutionAndCodec(builder: DefaultTrackSelector.ParametersBuilder) {
        val s = prefs.state.value
        builder.setPreferredAudioLanguage(null)
        if (s.maxResolutionHeight > 0) {
            builder.setMaxVideoSize(Int.MAX_VALUE, s.maxResolutionHeight)
        } else if (_state.value.currentVideo?.isShorts == true) {
            builder.setMaxVideoSize(1920, 1920)
        } else {
            builder.clearVideoSizeConstraints()
        }
    }

    fun loadComments(key: String, reset: Boolean = false) {
        commentsJob?.cancel()
        commentsJob = scope.launch {
            _state.value = _state.value.copy(commentsLoading = true)
            val (list, nextKey) = withContext(Dispatchers.IO) { repository.loadComments(key) }
            val merged = if (reset) list else _state.value.comments + list
            _state.value = _state.value.copy(
                comments = merged,
                nextCommentsKey = nextKey,
                commentsLoading = false
            )
        }
    }

    suspend fun loadCommentReplies(nestedKey: String): Pair<List<CommentUi>, String?> {
        return withContext(Dispatchers.IO) { repository.loadComments(nestedKey) }
    }

    fun selectCommentSort(sort: String) {
        val details = _state.value.details ?: return
        val vid = _state.value.currentVideo?.videoId ?: return
        if (sort == "Newest") {
            val existingNewest = details.newestCommentsKey
            if (!existingNewest.isNullOrBlank()) {
                loadComments(existingNewest, reset = true)
            } else {
                commentsJob?.cancel()
                commentsJob = scope.launch {
                    _state.value = _state.value.copy(commentsLoading = true)
                    val (newestKey, _) = withContext(Dispatchers.IO) {
                        repository.fetchNewestCommentsKeyAndCreateParams(vid)
                    }
                    _state.value.details?.let { d ->
                        _state.value = _state.value.copy(details = d.copy(newestCommentsKey = newestKey))
                    }
                    val target = newestKey ?: details.commentsKey
                    if (target != null) {
                        val (list, nextKey) = withContext(Dispatchers.IO) { repository.loadComments(target) }
                        if (list.isNotEmpty()) {
                            _state.value = _state.value.copy(
                                comments = list,
                                nextCommentsKey = nextKey,
                                commentsLoading = false
                            )
                        } else {
                            _state.value = _state.value.copy(commentsLoading = false)
                        }
                    } else {
                        _state.value = _state.value.copy(commentsLoading = false)
                    }
                }
            }
        } else {
            details.commentsKey?.let { loadComments(it, reset = true) }
        }
    }

    fun toggleCommentLike(comment: CommentUi) {
        val currentList = _state.value.comments
        val nextLiked = !comment.isLiked
        _state.value = _state.value.copy(
            comments = currentList.map { c ->
                if (c.id == comment.id) c.copy(isLiked = nextLiked, isDisliked = if (nextLiked) false else c.isDisliked) else c
            }
        )
        val nested = comment.nestedKey?.takeIf { it.isNotBlank() } ?: return
        scope.launch(Dispatchers.IO) {
            repository.toggleCommentLike(nested)
        }
    }

    fun toggleCommentDislike(comment: CommentUi) {
        val currentList = _state.value.comments
        val nextDisliked = !comment.isDisliked
        _state.value = _state.value.copy(
            comments = currentList.map { c ->
                if (c.id == comment.id) c.copy(isDisliked = nextDisliked, isLiked = if (nextDisliked) false else c.isLiked) else c
            }
        )
        val nested = comment.nestedKey?.takeIf { it.isNotBlank() } ?: return
        scope.launch(Dispatchers.IO) {
            repository.toggleCommentDislike(nested)
        }
    }

    suspend fun postComment(text: String): CommentPostResult {
        val vid = _state.value.currentVideo?.videoId
            ?: return CommentPostResult(false, "No active video")
        val res = withContext(Dispatchers.IO) { repository.postComment(vid, text) }
        if (res.success) {
            val acc = repository.getSelectedAccount()
            val newComment = CommentUi(
                id = "local_${System.currentTimeMillis()}",
                author = acc?.name ?: "@you",
                avatarUrl = acc?.avatarUrl,
                message = text,
                publishedDate = "Just now",
                likeCount = null,
                replyCount = null,
                nestedKey = null,
                isLiked = false
            )
            _state.value = _state.value.copy(comments = listOf(newComment) + _state.value.comments)
        }
        return res
    }

    fun toggleLike() {
        val video = _state.value.currentVideo ?: return
        val details = _state.value.details ?: return
        val currentlyLiked = details.likeStatus == com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata.LIKE_STATUS_LIKE
        val nextStatus = if (currentlyLiked) 0 else 1
        _state.value = _state.value.copy(details = details.copy(likeStatus = nextStatus))
        scope.launch(Dispatchers.IO) {
            (activeRawItem ?: video.raw)?.let { repository.setLike(it, !currentlyLiked) }
        }
    }

    fun toggleDislike() {
        val video = _state.value.currentVideo ?: return
        val details = _state.value.details ?: return
        val currentlyDisliked = details.likeStatus == com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata.LIKE_STATUS_DISLIKE
        val nextStatus = if (currentlyDisliked) 0 else 2
        _state.value = _state.value.copy(details = details.copy(likeStatus = nextStatus))
        scope.launch(Dispatchers.IO) {
            (activeRawItem ?: video.raw)?.let { repository.setDislike(it, !currentlyDisliked) }
        }
    }

    fun toggleSubscribe() {
        val details = _state.value.details ?: return
        val channelId = details.channelId ?: return
        val nextSub = !details.isSubscribed
        _state.value = _state.value.copy(details = details.copy(isSubscribed = nextSub))
        UploadNotificationManager.setChannelSubscribed(
            context = appContext,
            channelId = channelId,
            title = details.author,
            subscribed = nextSub,
            avatarUrl = details.authorAvatarUrl
        )
        scope.launch(Dispatchers.IO) {
            repository.setSubscribe(channelId, nextSub)
            if (nextSub) {
                UploadNotificationManager.seedChannelExistingVideos(appContext, channelId)
            }
        }
    }

    fun stopAndClose() {
        saveCurrentWatchProgress(persistToDisk = true)
        retryJob?.cancel()
        loadJob?.cancel()
        preloadJob?.cancel()
        commentsJob?.cancel()
        activeRawItem = null
        pendingResumeVideoId = null
        pendingResumeSeekMs = 0L
        lastFormatInfo = null
        attachedShortsTv = null
        attachedShortsVideoId = null
        pendingPlayAfterShortsSurface = false
        player?.playWhenReady = false
        player?.stop(true)
        releaseWarmPlayer()
        repository.clearFormatCache()
        syncForegroundService(false)
        _state.value = PlayerUiState()
    }

    fun release() {
        saveCurrentWatchProgress(persistToDisk = true)
        tickerJob?.cancel()
        retryJob?.cancel()
        loadJob?.cancel()
        preloadJob?.cancel()
        commentsJob?.cancel()
        mediaSessionConnector?.setPlayer(null)
        mediaSession?.isActive = false
        mediaSession?.release()
        player?.release()
        player = null
        releaseWarmPlayer()
        syncForegroundService(false)
    }

    private fun handlePlaybackError(error: ExoPlaybackException) {
        val cause = error.cause
        val video = _state.value.currentVideo
        if (video != null && recoveryAttempts < 3) {
            recoveryAttempts++
            val vid = video.videoId
            when {
                cause is SabrReloadPlayerError && vid != null -> {
                    YouTubeServiceManager.instance().reloadPlayerResponse(vid, cause.reloadPlaybackToken)
                }
                cause is PoTokenError || cause is SabrBackoffError ||
                    error.message?.contains("403") == true -> {
                    YouTubeServiceManager.instance().switchNextClientNow()
                }
                else -> {
                    YouTubeServiceManager.instance().invalidateFormatCache()
                }
            }
            val resumePos = player?.currentPosition ?: 0L
            retryJob?.cancel()
            retryJob = scope.launch {
                delay(400L)
                playVideoInternal(
                    video,
                    currentQueue,
                    resetRecovery = false,
                    isMusicMode = _state.value.isMusicMode,
                    playlistTitle = _state.value.activePlaylistTitle,
                    playlistId = _state.value.activePlaylistId
                )
                if (resumePos > 2_000L) {
                    delay(1_000L)
                    seekTo(resumePos)
                }
            }
            return
        }
        _state.value = _state.value.copy(
            isLoadingSource = false,
            errorMessage = error.cause?.localizedMessage ?: error.localizedMessage ?: "Playback failed"
        )
    }

    private fun refreshAvailableTracks() {
        val mapped = trackSelector.currentMappedTrackInfo ?: return
        val videos = mutableListOf<VideoTrackOption>()
        if (mapped.rendererCount > 0) {
            val groups = mapped.getTrackGroups(0)
            for (g in 0 until groups.length) {
                val group = groups[g]
                for (t in 0 until group.length) {
                    val f = group.getFormat(t)
                    val h = f.height
                    val fps = f.frameRate.takeIf { it > 0f } ?: 30f
                    val codecTag = when {
                        f.codecs?.startsWith("av01") == true -> "AV1"
                        f.codecs?.startsWith("vp9") == true || f.codecs?.startsWith("vp09") == true -> "VP9"
                        else -> "AVC"
                    }
                    val fpsTag = if (fps > 45f) "${fps.toInt()}" else ""
                    val label = if (h > 0) "${h}p$fpsTag • $codecTag" else "Video $t"
                    videos.add(
                        VideoTrackOption(g, t, f.width, h, fps, f.codecs, f.bitrate, label)
                    )
                }
            }
        }
        val sortedVideos = videos.sortedWith(
            compareByDescending<VideoTrackOption> { it.height }
                .thenByDescending { it.fps }
                .thenByDescending { it.bitrate }
        )

        val audios = mutableListOf<AudioTrackOption>()
        var bestOriginalGroup = -1
        var bestOriginalTrack = -1
        var bestOriginalBitrate = -1
        var bestOriginalLabel: String? = null
        var hasDubbedTracks = false
        var bestNonDubbedGroup = -1
        var bestNonDubbedTrack = -1
        var bestNonDubbedBitrate = -1
        var bestNonDubbedLabel: String? = null

        if (mapped.rendererCount > 1) {
            val groups = mapped.getTrackGroups(1)
            for (g in 0 until groups.length) {
                val group = groups[g]
                for (t in 0 until group.length) {
                    val f = group.getFormat(t)
                    val rawLang = f.language?.trim().orEmpty()
                    val isExplicitOriginal = rawLang.contains("original", ignoreCase = true)
                    val isDubbedOrDesc = rawLang.contains("dubbed", ignoreCase = true) ||
                        rawLang.contains("descriptive", ignoreCase = true) ||
                        (f.roleFlags and (C.ROLE_FLAG_DUB or C.ROLE_FLAG_DESCRIBES_VIDEO)) != 0
                    if (isDubbedOrDesc) hasDubbedTracks = true

                    val cleanLang = formatAudioLanguageLabel(rawLang, f.bitrate)
                    val opt = AudioTrackOption(g, t, f.language, cleanLang, f.codecs, f.bitrate)
                    audios.add(opt)

                    if (isExplicitOriginal && f.bitrate >= bestOriginalBitrate) {
                        bestOriginalGroup = g
                        bestOriginalTrack = t
                        bestOriginalBitrate = f.bitrate
                        bestOriginalLabel = cleanLang
                    } else if (!isDubbedOrDesc && f.bitrate >= bestNonDubbedBitrate) {
                        bestNonDubbedGroup = g
                        bestNonDubbedTrack = t
                        bestNonDubbedBitrate = f.bitrate
                        bestNonDubbedLabel = cleanLang
                    }
                }
            }

            // Always default multi-audio videos to the uploader's original audio track (not AI/locale dubs)
            val vid = _state.value.currentVideo?.videoId
            if (vid != null &&
                autoSelectedOriginalVideoId != vid &&
                userManuallyPickedAudioForVideoId != vid
            ) {
                val targetGroup: Int
                val targetTrack: Int
                val targetLabel: String?
                if (bestOriginalGroup >= 0) {
                    targetGroup = bestOriginalGroup
                    targetTrack = bestOriginalTrack
                    targetLabel = bestOriginalLabel
                } else if (hasDubbedTracks && bestNonDubbedGroup >= 0) {
                    targetGroup = bestNonDubbedGroup
                    targetTrack = bestNonDubbedTrack
                    targetLabel = bestNonDubbedLabel
                } else {
                    targetGroup = -1
                    targetTrack = -1
                    targetLabel = null
                }
                autoSelectedOriginalVideoId = vid
                if (targetGroup >= 0 && targetTrack >= 0) {
                    val b = trackSelector.buildUponParameters()
                    b.setSelectionOverride(
                        1,
                        groups,
                        DefaultTrackSelector.SelectionOverride(targetGroup, targetTrack)
                    )
                    trackSelector.setParameters(b)
                    targetLabel?.let { lbl ->
                        _state.value = _state.value.copy(selectedAudioLabel = lbl)
                    }
                }
            }
        }

        val subs = mutableListOf<SubtitleTrackOption>()
        if (mapped.rendererCount > 2) {
            val groups = mapped.getTrackGroups(2)
            for (g in 0 until groups.length) {
                val group = groups[g]
                for (t in 0 until group.length) {
                    val f = group.getFormat(t)
                    val lang = f.language ?: "cc"
                    val label = f.label?.takeIf { it.isNotBlank() } ?: lang.uppercase()
                    subs.add(SubtitleTrackOption("${g}_$t", label, f.language, false, g, t))
                }
            }
        }

        _state.value = _state.value.copy(
            videoTracks = sortedVideos,
            audioTracks = if (discoveredAudioTracks.isNotEmpty()) discoveredAudioTracks else audios.distinctBy { it.label },
            subtitleTracks = subs.distinctBy { it.label }
        )
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val p = player
                if (p != null && _state.value.currentVideo != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.coerceAtLeast(_state.value.durationMs)
                    val buf = p.bufferedPosition.coerceAtLeast(0L)
                    val curVid = _state.value.currentVideo
                    if (curVid?.isShorts == true &&
                        p.playbackState == Player.STATE_ENDED &&
                        p.playWhenReady
                    ) {
                        Log.d("UTubeShortsVideo", "loopRestart ticker videoId=${curVid.videoId}")
                        p.seekTo(0L)
                        p.playWhenReady = true
                    }
                    val forceFirstFrame = curVid?.isShorts == true &&
                        !_state.value.hasFirstFrame &&
                        p.playWhenReady &&
                        p.playbackState == Player.STATE_READY &&
                        pos > 700L &&
                        _state.value.videoWidth > 0
                    _state.value = _state.value.copy(
                        positionMs = pos,
                        durationMs = dur,
                        bufferedMs = buf,
                        hasFirstFrame = _state.value.hasFirstFrame || forceFirstFrame
                    )

                    // SponsorBlock auto-skip check
                    if (prefs.state.value.sponsorBlockEnabled && p.playWhenReady) {
                        val hit = _state.value.sponsorSegments.firstOrNull { seg ->
                            pos in seg.startMs until (seg.endMs - 300L).coerceAtLeast(seg.startMs)
                        }
                        if (hit != null) {
                            val key = "${hit.category}_${hit.startMs}"
                            if (skippedSegments.add(key)) {
                                p.seekTo(hit.endMs)
                                _state.value = _state.value.copy(
                                    activeSponsorSkipHint = "Skipped ${hit.category}"
                                )
                                launch {
                                    delay(2500L)
                                    if (_state.value.activeSponsorSkipHint == "Skipped ${hit.category}") {
                                        _state.value = _state.value.copy(activeSponsorSkipHint = null)
                                    }
                                }
                            }
                        }
                    }

                    // Periodic local resume save (every 3s) & remote history sync (every 15s)
                    val vid = curVid?.videoId
                    val sec = pos / 1000L
                    if (vid != null && curVid.isShorts == false && p.playWhenReady && dur > 15_000L) {
                        if (kotlin.math.abs(sec - lastLocalSaveSec) >= 3) {
                            lastLocalSaveSec = sec
                            prefs.saveWatchProgress(vid, pos, dur, persistToDisk = (sec % 12L == 0L))
                        }
                    }
                    if (vid != null && p.playWhenReady && sec >= 5 && kotlin.math.abs(sec - lastReportedHistorySec) >= 15) {
                        lastReportedHistorySec = sec
                        launch(Dispatchers.IO) {
                            repository.reportHistoryPosition(vid, sec.toFloat())
                        }
                    }
                }
                delay(400L)
            }
        }
    }

    private fun saveCurrentWatchProgress(persistToDisk: Boolean) {
        val p = player ?: return
        val cur = _state.value.currentVideo ?: return
        val vid = cur.videoId ?: return
        if (cur.isShorts) return
        val dur = p.duration.coerceAtLeast(_state.value.durationMs)
        val pos = p.currentPosition.coerceAtLeast(0L)
        if (dur > 15_000L && pos >= 3_000L) {
            prefs.saveWatchProgress(vid, pos, dur, persistToDisk = persistToDisk)
        }
    }

    private fun syncForegroundService(playing: Boolean) {
        val video = _state.value.currentVideo
        val intent = Intent(appContext, MediaPlaybackService::class.java)
        if (playing && video != null) {
            intent.action = MediaPlaybackService.ACTION_START
            intent.putExtra(MediaPlaybackService.EXTRA_TITLE, _state.value.details?.title ?: video.title)
            intent.putExtra(MediaPlaybackService.EXTRA_AUTHOR, _state.value.details?.author ?: video.author ?: "")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        } else if (video == null) {
            appContext.stopService(intent)
        }
    }

    private fun formatAudioLanguageLabel(rawLang: String, bitrate: Int): String {
        val kbps = (bitrate / 1000).coerceAtLeast(64)
        if (rawLang.isBlank()) return "Original • $kbps kbps"
        val clean = rawLang
            .replace("(dubbed-auto)", "(Auto-dubbed)", ignoreCase = true)
            .replace("(dubbed)", "(Dubbed)", ignoreCase = true)
            .replace("(original)", "(Original)", ignoreCase = true)
            .replace("(descriptive)", "(Descriptive)", ignoreCase = true)
        val firstSpace = clean.indexOf(' ')
        val formatted = if (firstSpace > 0) {
            clean.substring(0, firstSpace).uppercase() + clean.substring(firstSpace)
        } else {
            clean.uppercase()
        }
        return "$formatted • $kbps kbps"
    }
}
