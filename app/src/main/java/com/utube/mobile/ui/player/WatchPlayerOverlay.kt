package com.utube.mobile.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.PlayerUiState
import com.utube.mobile.engine.SponsorSegmentUi
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.notifications.UploadNotificationManager
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.CompactVideoRow
import com.utube.mobile.ui.components.YouTubeCommentsSheetContent
import com.utube.mobile.ui.screens.PlaylistTrackRow
import com.utube.mobile.ui.theme.YouTubePalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PlayerSheet {
    NONE, SETTINGS, QUALITY, SPEED, AUDIO, CAPTIONS, COMMENTS, QUEUE, DESCRIPTION
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchPlayerOverlay(
    vm: UTubeViewModel,
    onEnterPip: () -> Unit,
    onToggleFullscreen: (Boolean) -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onShareVideo: (VideoCardItem, Long) -> Unit
) {
    val state by vm.playerController.state.collectAsState()
    val prefs by vm.prefs.state.collectAsState()
    val video = state.currentVideo ?: return

    val dark = when (prefs.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf(PlayerSheet.NONE) }
    var isScreenLocked by remember(video.id) { mutableStateOf(false) }
    var descriptionExpanded by remember { mutableStateOf(false) }
    var liveDragY by remember { mutableStateOf(0f) }
    var isDraggingCollapse by remember { mutableStateOf(false) }
    val dragAnim = remember { Animatable(0f) }
    var showMoreVideosInFullscreen by remember(video.id, state.isFullscreen) { mutableStateOf(false) }
    var playlistPanelExpanded by remember(state.activePlaylistTitle, state.activePlaylistId, state.isMusicMode) {
        mutableStateOf(state.activePlaylistTitle != null || state.activePlaylistId != null)
    }

    // Gesture HUD states
    var hudLabel by remember { mutableStateOf<String?>(null) }
    var hudIsVolume by remember { mutableStateOf(true) }
    var hudLevel by remember { mutableStateOf(0f) }
    var holdSpeedActive by remember { mutableStateOf(false) }
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }

    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val minimizeThresholdPx = with(density) { 82.dp.toPx() }
    val fullscreenSwipeThresholdPx = with(density) { 72.dp.toPx() }

    LaunchedEffect(controlsVisible, state.isPlaying) {
        if (controlsVisible && state.isPlaying && activeSheet == PlayerSheet.NONE) {
            delay(3500L)
            controlsVisible = false
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenWPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val screenHPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val miniWPx = with(density) { 186.dp.toPx() }
        val miniHPx = miniWPx * 9f / 16f
        val miniMarginEndPx = with(density) { 12.dp.toPx() }
        val miniBottomOffsetPx = with(density) { 66.dp.toPx() }
        val targetMiniX = (screenWPx - miniMarginEndPx - miniWPx).coerceAtLeast(0f)
        val targetMiniY = (screenHPx - miniBottomOffsetPx - miniHPx).coerceAtLeast(0f)
        val collapseDistancePx = targetMiniY.coerceAtLeast(with(density) { 320.dp.toPx() })
        val miniTargetScale = (miniWPx / screenWPx).coerceIn(0.24f, 0.72f)

        val currentDragY = if (state.isInPip || state.isFullscreen) 0f
        else if (isDraggingCollapse) liveDragY.coerceAtLeast(0f)
        else dragAnim.value.coerceAtLeast(0f)
        val dragProgress = (currentDragY / collapseDistancePx).coerceIn(0f, 1f)
        val videoScale = 1f + (miniTargetScale - 1f) * dragProgress
        val dragTranslateX = targetMiniX * dragProgress
        val dragTranslateY = targetMiniY * dragProgress
        val belowVideoAlpha = (1f - dragProgress * 2.15f).coerceIn(0f, 1f)
        val controlsDragAlpha = (1f - dragProgress * 4.5f).coerceIn(0f, 1f)
        val overlayBgAlpha = (1f - dragProgress * 1.4f).coerceIn(0f, 1f)

        val triggerAnimatedMinimize: () -> Unit = {
            if (!state.isFullscreen && !state.isInPip) {
                scope.launch {
                    val startVal = if (isDraggingCollapse) liveDragY.coerceAtLeast(0f) else dragAnim.value.coerceAtLeast(0f)
                    isDraggingCollapse = false
                    liveDragY = 0f
                    dragAnim.snapTo(startVal)
                    dragAnim.animateTo(
                        targetValue = collapseDistancePx,
                        animationSpec = tween(210, easing = FastOutSlowInEasing)
                    )
                    vm.playerController.setMiniPlayer(true)
                    dragAnim.snapTo(0f)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (state.isFullscreen || state.isInPip) Color.Black
                    else if (dragProgress > 0.005f) Color.Black.copy(alpha = overlayBgAlpha * 0.36f)
                    else Color.Transparent
                )
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val videoBoxModifier = if (state.isFullscreen || state.isInPip) {
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                } else {
                    Modifier
                        .zIndex(2f)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = dragTranslateX
                            translationY = dragTranslateY
                            scaleX = videoScale
                            scaleY = videoScale
                            clip = dragProgress > 0.004f
                            shape = RoundedCornerShape(((12f / videoScale) * dragProgress).dp)
                        }
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                }

            val viewConfig = LocalViewConfiguration.current
            var lastTapTime by remember { mutableStateOf(0L) }
            var lastTapX by remember { mutableStateOf(0f) }

            Box(
                modifier = videoBoxModifier.pointerInput(
                    prefs.swipeGesturesEnabled,
                    state.durationMs,
                    state.isFullscreen,
                    isScreenLocked
                ) {
                    val touchSlop = viewConfig.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (isScreenLocked) return@awaitEachGesture
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        val startX = down.position.x
                        val startY = down.position.y
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val height = size.height.toFloat().coerceAtLeast(1f)
                        val inSideZone = startX < width * 0.28f || startX > width * 0.72f
                        val inTopOrBottomEdge = startY < height * 0.16f || startY > height * 0.84f
                        val useSideBrightnessOrVolume = state.isFullscreen &&
                            prefs.swipeGesturesEnabled &&
                            inSideZone &&
                            !inTopOrBottomEdge &&
                            !showMoreVideosInFullscreen
                        var dragged = false
                        var dragMode = 0 // 1 = vertical, 2 = horizontal
                        var accumY = 0f
                        var accumX = 0f

                        val startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val startBright = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }
                            ?: runCatching {
                                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
                            }.getOrDefault(0.5f)
                        val startPos = vm.playerController.state.value.positionMs
                        val prevSpeed = vm.playerController.state.value.playbackSpeed

                        val longPressJob = scope.launch {
                            delay(380L)
                            if (!dragged && vm.playerController.state.value.isPlaying) {
                                holdSpeedActive = true
                                vm.playerController.setPlaybackSpeed(2.0f)
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                longPressJob.cancel()
                                if (holdSpeedActive && !state.isInPip) {
                                    holdSpeedActive = false
                                    vm.playerController.setPlaybackSpeed(prevSpeed)
                                } else if (dragMode == 2 && seekPreviewMs != null) {
                                    vm.playerController.seekTo(seekPreviewMs!!)
                                    seekPreviewMs = null
                                } else if (dragMode == 1 && !state.isFullscreen) {
                                    // Portrait swipe down -> smooth GPU-composited spring/ease collapse into mini-player
                                    val velY = velocityTracker.calculateVelocity().y
                                    val releasedY = liveDragY
                                    isDraggingCollapse = false
                                    liveDragY = 0f
                                    if (accumY > minimizeThresholdPx || (accumY > 24f && velY > 750f)) {
                                        scope.launch {
                                            dragAnim.snapTo(releasedY)
                                            dragAnim.animateTo(
                                                targetValue = collapseDistancePx,
                                                animationSpec = tween(190, easing = FastOutSlowInEasing)
                                            )
                                            vm.playerController.setMiniPlayer(true)
                                            dragAnim.snapTo(0f)
                                        }
                                    } else if (accumY < -fullscreenSwipeThresholdPx || (accumY < -24f && velY < -850f)) {
                                        scope.launch { dragAnim.snapTo(0f) }
                                        onToggleFullscreen(true)
                                    } else {
                                        scope.launch {
                                            dragAnim.snapTo(releasedY)
                                            dragAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            )
                                        }
                                    }
                                } else if (dragMode == 1 && state.isFullscreen && !useSideBrightnessOrVolume) {
                                    // Fullscreen center / edge vertical swipe:
                                    // Swipe down -> dismiss More Videos if open, else exit landscape to portrait
                                    // Swipe up -> open More Videos carousel to explore next videos
                                    if (accumY > fullscreenSwipeThresholdPx) {
                                        if (showMoreVideosInFullscreen) {
                                            showMoreVideosInFullscreen = false
                                        } else {
                                            onToggleFullscreen(false)
                                        }
                                    } else if (accumY < -fullscreenSwipeThresholdPx) {
                                        showMoreVideosInFullscreen = true
                                        controlsVisible = false
                                    }
                                    hudLabel = null
                                } else if (!dragged) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastTapTime < 280L && abs(startX - lastTapX) < width * 0.35f) {
                                        val forward = startX >= width / 2f
                                        vm.playerController.seekBy(if (forward) 10_000L else -10_000L)
                                        hudLabel = if (forward) "+10s" else "-10s"
                                        scope.launch {
                                            delay(700L)
                                            if (hudLabel == "+10s" || hudLabel == "-10s") hudLabel = null
                                        }
                                        lastTapTime = 0L
                                    } else {
                                        lastTapTime = now
                                        lastTapX = startX
                                        if (!isScreenLocked) {
                                            controlsVisible = !controlsVisible
                                        }
                                    }
                                }
                                if (dragMode == 1 && state.isFullscreen) {
                                    scope.launch {
                                        delay(800L)
                                        hudLabel = null
                                    }
                                }
                                break
                            }

                            val delta = change.positionChange()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            accumX += delta.x
                            accumY += delta.y

                            if (!dragged && (abs(accumX) > touchSlop || abs(accumY) > touchSlop)) {
                                dragged = true
                                longPressJob.cancel()
                                dragMode = if (abs(accumY) > abs(accumX)) 1 else 2
                            }

                            if (dragMode == 1) {
                                change.consume()
                                if (!state.isFullscreen) {
                                    // Direct synchronous 1:1 finger tracking (zero coroutine overhead)
                                    isDraggingCollapse = true
                                    liveDragY = accumY.coerceAtLeast(0f)
                                } else if (useSideBrightnessOrVolume) {
                                    // Landscape edge brightness (left) / volume (right) swipes
                                    val fraction = -accumY / (height * 0.75f)
                                    if (startX >= width / 2f) {
                                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        val nextLevel = (startVol + fraction).coerceIn(0f, 1f)
                                        audioManager.setStreamVolume(
                                            AudioManager.STREAM_MUSIC,
                                            (nextLevel * maxVol).toInt().coerceIn(0, maxVol),
                                            0
                                        )
                                        hudIsVolume = true
                                        hudLevel = nextLevel
                                        hudLabel = "Volume ${(nextLevel * 100).toInt()}%"
                                    } else {
                                        val nextLevel = (startBright + fraction).coerceIn(0.02f, 1f)
                                        activity?.window?.let { win ->
                                            val lp: WindowManager.LayoutParams = win.attributes
                                            lp.screenBrightness = nextLevel
                                            win.attributes = lp
                                        }
                                        hudIsVolume = false
                                        hudLevel = nextLevel
                                        hudLabel = "Brightness ${(nextLevel * 100).toInt()}%"
                                    }
                                } else if (abs(accumY) > touchSlop * 2f) {
                                    hudLabel = if (accumY > 0f) {
                                        if (showMoreVideosInFullscreen) "↓ Close More videos" else "↓ Portrait"
                                    } else {
                                        "↑ More videos"
                                    }
                                }
                            } else if (dragMode == 2 && prefs.swipeGesturesEnabled && state.durationMs > 0L) {
                                change.consume()
                                val deltaMs = (accumX / width * 90_000f).toLong()
                                val target = (startPos + deltaMs).coerceIn(0L, state.durationMs)
                                seekPreviewMs = target
                            }
                        }
                    }
                }
            ) {
                PlayerTextureSurface(
                    vm = vm,
                    modifier = Modifier.fillMaxSize()
                )

                if (!state.activeCueText.isNullOrBlank() && !state.isInPip) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (controlsVisible) 56.dp else 18.dp, start = 16.dp, end = 16.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = state.activeCueText.orEmpty(),
                            color = Color.White,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if ((state.isLoadingSource || state.isBuffering) && !state.isInPip) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                if (holdSpeedActive && !state.isInPip) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                    ) {
                        Text(
                            text = "2.0x Speed ▶▶",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                if (!state.isInPip) {
                    state.activeSponsorSkipHint?.let { hint ->
                        Surface(
                            color = Color(0xFF00A859),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = hint,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                val shownHud = seekPreviewMs?.let { "Seek → ${formatTime(it)}" } ?: hudLabel
                if (shownHud != null && !state.isInPip) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (seekPreviewMs == null && hudLabel?.startsWith("+") != true &&
                                hudLabel?.startsWith("-") != true &&
                                hudLabel?.startsWith("↓") != true &&
                                hudLabel?.startsWith("↑") != true
                            ) {
                                Icon(
                                    imageVector = if (hudIsVolume) Icons.Default.VolumeUp else Icons.Default.BrightnessHigh,
                                    contentDescription = null,
                                    tint = Color.White
                                )
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = hudLevel,
                                    color = Color.White,
                                    trackColor = Color.White.copy(alpha = 0.25f),
                                    modifier = Modifier.width(120.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                            Text(shownHud, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (isScreenLocked && !state.isInPip) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.68f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp)
                            .clickable {
                                isScreenLocked = false
                                controlsVisible = true
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = "Unlock screen", tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Screen locked · Tap to unlock", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = controlsVisible && !isScreenLocked && !state.isInPip && controlsDragAlpha > 0.05f,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = controlsDragAlpha }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (state.isFullscreen) {
                                    onToggleFullscreen(false)
                                } else {
                                    triggerAnimatedMinimize()
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Minimize",
                                    tint = Color.White
                                )
                            }
                            if (state.isFullscreen) {
                                Text(
                                    text = state.details?.title ?: video.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            Surface(
                                color = if (state.autoplayEnabled) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .clickable { vm.playerController.toggleAutoplay() }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = if (state.autoplayEnabled) "Autoplay ON" else "Autoplay OFF",
                                        color = Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            IconButton(onClick = onEnterPip) {
                                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                            }
                            IconButton(onClick = { activeSheet = PlayerSheet.CAPTIONS }) {
                                Icon(
                                    Icons.Default.ClosedCaption,
                                    contentDescription = "Captions",
                                    tint = if (state.selectedSubtitleLabel != "Off") Color(0xFF3EA6FF) else Color.White
                                )
                            }
                            IconButton(onClick = { activeSheet = PlayerSheet.SETTINGS }) {
                                Icon(Icons.Default.Settings, contentDescription = "Player settings", tint = Color.White)
                            }
                        }

                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(26.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { vm.playerController.playPreviousIfAvailable() }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                            IconButton(
                                onClick = { vm.playerController.togglePlayPause() },
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            IconButton(onClick = { vm.playerController.playNextIfAvailable() }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${formatTime(seekPreviewMs ?: state.positionMs)} / ${formatTime(state.durationMs)}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (state.isFullscreen && state.details?.suggestions.orEmpty().isNotEmpty()) {
                                    Spacer(Modifier.width(12.dp))
                                    Surface(
                                        color = Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.clickable {
                                            controlsVisible = false
                                            showMoreVideosInFullscreen = true
                                        }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.KeyboardArrowUp,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                text = "More videos",
                                                color = Color.White,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { onToggleFullscreen(!state.isFullscreen) }) {
                                    Icon(
                                        imageVector = if (state.isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = "Fullscreen",
                                        tint = Color.White
                                    )
                                }
                            }

                            SponsorSeekBar(
                                positionMs = seekPreviewMs ?: state.positionMs,
                                bufferedMs = state.bufferedMs,
                                durationMs = state.durationMs,
                                segments = state.sponsorSegments,
                                onSeek = { vm.playerController.seekTo(it) }
                            )
                        }
                    }
                }

                // Fullscreen "More videos" horizontal explorer (swipe up or tap More videos pill)
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.isFullscreen && showMoreVideosInFullscreen && !state.isInPip,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    val hasActiveQueue = state.isMusicMode || state.activePlaylistTitle != null || state.activePlaylistId != null
                    val suggestions = if (hasActiveQueue) {
                        val upcoming = state.queueVideos.drop((state.currentQueueIndex + 1).coerceAtLeast(0))
                        (upcoming + state.details?.suggestions.orEmpty()).distinctBy { it.videoId ?: it.id }
                    } else {
                        state.details?.suggestions.orEmpty()
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xE0111111), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                            .pointerInput(Unit) {
                                var totalDragY = 0f
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    totalDragY = 0f
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull() ?: break
                                        if (!ch.pressed) {
                                            if (totalDragY > 70f) showMoreVideosInFullscreen = false
                                            break
                                        }
                                        val dy = ch.positionChange().y
                                        totalDragY += dy
                                        if (abs(totalDragY) > 12f) ch.consume()
                                    }
                                }
                            }
                            .padding(top = 8.dp, bottom = 14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(40.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.35f))
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "More videos",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.weight(1f))
                            IconButton(
                                onClick = { showMoreVideosInFullscreen = false },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close More videos",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (suggestions.isEmpty()) {
                            Text(
                                text = "Loading next videos…",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(suggestions, key = { _, it -> it.id }) { idx, next ->
                                    Column(
                                        modifier = Modifier
                                            .width(186.dp)
                                            .clickable {
                                                showMoreVideosInFullscreen = false
                                                val qIdx = if (hasActiveQueue) state.queueVideos.indexOfFirst { it.videoId == next.videoId } else -1
                                                if (qIdx >= 0) {
                                                    vm.playerController.playQueueIndex(qIdx)
                                                } else {
                                                    val nextQueue = if (hasActiveQueue) state.queueVideos else suggestions.drop(idx)
                                                    vm.playerController.playVideo(
                                                        next,
                                                        nextQueue,
                                                        isMusicMode = state.isMusicMode,
                                                        playlistTitle = state.activePlaylistTitle,
                                                        playlistId = state.activePlaylistId
                                                    )
                                                }
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF222222))
                                        ) {
                                            AsyncImage(
                                                model = next.thumbnailUrl,
                                                contentDescription = next.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.matchParentSize()
                                            )
                                            next.durationText?.takeIf { it.isNotBlank() }?.let { dur ->
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(5.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color.Black.copy(alpha = 0.78f))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                ) {
                                                    Text(dur, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = next.title,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        next.author?.takeIf { it.isNotBlank() }?.let { auth ->
                                            Text(
                                                text = auth,
                                                color = Color.White.copy(alpha = 0.7f),
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Modern YouTube 2025/2026 Portrait Watch Page below the video (or docked Comments panel!)
            if (!state.isFullscreen && !state.isInPip) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = belowVideoAlpha
                            translationY = dragProgress * 28.dp.toPx()
                        }
                ) {
                if (activeSheet == PlayerSheet.COMMENTS) {
                    Surface(
                        color = if (dark) Color(0xFF0F0F0F) else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        YouTubeCommentsSheetContent(
                            vm = vm,
                            includeTimestampChip = true,
                            onDismiss = { activeSheet = PlayerSheet.NONE },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                val details = state.details
                val pillBg = if (dark) YouTubePalette.DarkPill else YouTubePalette.LightPill
                val cardBg = if (dark) YouTubePalette.DarkCard else MaterialTheme.colorScheme.surfaceVariant
                val subPillBg = if (dark) Color.White else Color(0xFF0F0F0F)
                val subPillText = if (dark) Color(0xFF0F0F0F) else Color.White

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    state.errorMessage?.let { err ->
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(err, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { vm.playerController.playVideo(video) }) {
                                        Text("Retry")
                                    }
                                }
                            }
                        }
                    }

                    // Title + compact metadata line matching Image 2 (tap opens full Description sheet)
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { activeSheet = PlayerSheet.DESCRIPTION }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = details?.title ?: video.title,
                                fontSize = 18.sp,
                                lineHeight = 23.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = if (descriptionExpanded) 6 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            val handle = (details?.author ?: video.author)?.let { "@${it.replace(" ", "")}" }
                            val views = details?.viewCount?.takeIf { it.isNotBlank() }?.let {
                                if (it.contains("view", ignoreCase = true)) it else "$it views"
                            }
                            val likes = details?.likeCount?.takeIf { it.isNotBlank() }?.let { "$it likes" }
                            val statsLine = listOfNotNull(
                                handle,
                                likes,
                                views,
                                details?.publishedDate?.takeIf { it.isNotBlank() },
                                video.subtitle.takeIf { details == null && it.isNotBlank() }
                            ).joinToString("  ")
                            Text(
                                text = "$statsLine  ${if (descriptionExpanded) "less" else "…more"}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (descriptionExpanded) 3 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (descriptionExpanded && !details?.description.isNullOrBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = details?.description.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }

                    // Channel avatar + Subscribe pill + Segmented Like/Dislike + Share/Save/Quality row (matching Image 2)
                    item {
                        val channelId = details?.channelId ?: video.channelId
                        var bellEnabled by remember(channelId) {
                            mutableStateOf(!UploadNotificationManager.isChannelMuted(context, channelId))
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable {
                                        if (!channelId.isNullOrBlank()) onOpenChannel(channelId, details?.author ?: video.author)
                                    }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!details?.authorAvatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = details?.authorAvatarUrl,
                                                contentDescription = details?.author,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    val subscribed = details?.isSubscribed == true
                                    Surface(
                                        color = if (subscribed) pillBg else subPillBg,
                                        shape = RoundedCornerShape(18.dp),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .clickable { vm.playerController.toggleSubscribe() }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        ) {
                                            Text(
                                                text = if (subscribed) "Subscribed" else "Subscribe",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (subscribed) MaterialTheme.colorScheme.onBackground else subPillText
                                            )
                                        }
                                    }

                                    if (subscribed && !channelId.isNullOrBlank()) {
                                        Spacer(Modifier.width(6.dp))
                                        Surface(
                                            color = pillBg,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clickable {
                                                    bellEnabled = !bellEnabled
                                                    UploadNotificationManager.setChannelNotifications(
                                                        context = context,
                                                        channelId = channelId,
                                                        enabled = bellEnabled,
                                                        authorTitle = details?.author
                                                    )
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (bellEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                                    contentDescription = "Channel notifications",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Segmented Like | Dislike pill
                            item {
                                val liked = details?.likeStatus == MediaItemMetadata.LIKE_STATUS_LIKE
                                val disliked = details?.likeStatus == MediaItemMetadata.LIKE_STATUS_DISLIKE
                                Surface(
                                    color = pillBg,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clickable { vm.playerController.toggleLike() }
                                                .padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                                contentDescription = "Like",
                                                modifier = Modifier.size(17.dp)
                                            )
                                            details?.likeCount?.takeIf { it.isNotBlank() }?.let {
                                                Spacer(Modifier.width(5.dp))
                                                Text(it, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .height(18.dp)
                                                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f))
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clickable { vm.playerController.toggleDislike() }
                                                .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                                                contentDescription = "Dislike",
                                                modifier = Modifier.size(17.dp)
                                            )
                                            details?.dislikeCount?.takeIf { it.isNotBlank() }?.let {
                                                Spacer(Modifier.width(5.dp))
                                                Text(it, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                ActionGlassPill(
                                    bg = pillBg,
                                    onClick = { onShareVideo(video, state.positionMs / 1000L) }
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Share", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }

                            item {
                                ActionGlassPill(
                                    bg = pillBg,
                                    onClick = { video.videoId?.let { vm.openPlaylistPicker(it) } }
                                ) {
                                    Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Save", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }

                            item {
                                ActionGlassPill(
                                    bg = pillBg,
                                    onClick = { activeSheet = PlayerSheet.QUALITY }
                                ) {
                                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(state.selectedVideoLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }

                            item {
                                ActionGlassPill(
                                    bg = pillBg,
                                    onClick = { activeSheet = PlayerSheet.SPEED }
                                ) {
                                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("${state.playbackSpeed}x", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }

                    // Chapters strip (if present)
                    val chapters = details?.chapters.orEmpty()
                    if (chapters.isNotEmpty()) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(chapters) { ch ->
                                    FilledTonalButton(
                                        onClick = { vm.playerController.seekTo(ch.startTimeMs) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("${formatTime(ch.startTimeMs)} • ${ch.title}", maxLines = 1, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Comments Preview Card (matching Image 2 rounded #1A1A1A card)
                    item {
                        Surface(
                            color = cardBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .clickable { activeSheet = PlayerSheet.COMMENTS }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Comments",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (state.comments.isNotEmpty()) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${state.comments.size}",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Box(
                                        modifier = Modifier
                                            .width(12.dp)
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onBackground)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                val first = state.comments.firstOrNull()
                                if (first != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (!first.avatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = first.avatarUrl,
                                                contentDescription = first.author,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(24.dp).clip(CircleShape)
                                            )
                                        } else {
                                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(22.dp))
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = first.message,
                                            fontSize = 12.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                } else {
                                    Text(
                                        text = if (state.commentsLoading) "Loading comments…" else "Tap to view comments",
                                        fontSize = 12.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Official YouTube In-Player Expandable Playlist / Mix Bar & Tracklist
                    val isPlaylistOrMusic = state.isMusicMode || state.activePlaylistTitle != null || state.activePlaylistId != null
                    if (isPlaylistOrMusic && state.queueVideos.size > 1) {
                        item(key = "player_playlist_header_card") {
                            val plTitle = state.activePlaylistTitle?.takeIf { it.isNotBlank() }
                                ?: if (state.isMusicMode) "Music Mix" else "Playlist"
                            val nextTrack = state.queueVideos.getOrNull(state.currentQueueIndex + 1)
                            Surface(
                                color = if (dark) Color(0xFF1A1A1A) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { playlistPanelExpanded = !playlistPanelExpanded }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlaylistPlay,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = plTitle,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        val subText = if (!playlistPanelExpanded && nextTrack != null) {
                                            "Next: ${nextTrack.title} • ${(state.currentQueueIndex + 1).coerceAtLeast(1)}/${state.queueVideos.size}"
                                        } else {
                                            "${(state.currentQueueIndex + 1).coerceAtLeast(1)} / ${state.queueVideos.size} • ${if (state.isMusicMode) "songs" else "videos"}"
                                        }
                                        Text(
                                            text = subText,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { vm.playerController.shuffleQueue() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Shuffle,
                                            contentDescription = "Shuffle playlist",
                                            tint = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { vm.playerController.toggleLoop() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Loop,
                                            contentDescription = "Loop",
                                            tint = if (state.loopVideo) Color(0xFFFF0033) else MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = if (playlistPanelExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = if (playlistPanelExpanded) "Collapse playlist" else "Expand playlist",
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                        if (playlistPanelExpanded) {
                            itemsIndexed(
                                items = state.queueVideos,
                                key = { idx, item -> "player_pl_${idx}_${item.videoId ?: item.id}" }
                            ) { idx, qItem ->
                                PlaylistTrackRow(
                                    index = idx,
                                    item = qItem,
                                    isPlaying = idx == state.currentQueueIndex,
                                    isMusic = state.isMusicMode,
                                    onClick = { vm.playerController.playQueueIndex(idx) },
                                    onMoreClick = { vm.openVideoOptions(qItem) }
                                )
                            }
                        }
                    }

                    // Up Next (Ad-free, clean; Playlist & Music mode preserve remaining queue tracks first)
                    val baseSuggestions = if (isPlaylistOrMusic) {
                        val upcomingMusic = state.queueVideos.drop((state.currentQueueIndex + 1).coerceAtLeast(0))
                        (upcomingMusic + details?.suggestions.orEmpty()).distinctBy { it.videoId ?: it.id }
                    } else {
                        details?.suggestions.orEmpty()
                    }
                    val suggestions = baseSuggestions.filter { item ->
                        val vidOk = item.videoId == null || !prefs.hiddenVideoIds.contains(item.videoId)
                        val cidBlocked = !item.channelId.isNullOrBlank() && prefs.blockedChannelKeys.contains(item.channelId.trim().lowercase())
                        val authBlocked = !item.author.isNullOrBlank() && prefs.blockedChannelKeys.contains(item.author.trim().lowercase())
                        vidOk && !cidBlocked && !authBlocked
                    }
                    if (suggestions.isNotEmpty()) {
                        item {
                            Text(
                                text = if (state.isMusicMode) "Up Next • Music" else "Up Next",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        itemsIndexed(suggestions, key = { _, it -> it.id }) { idx, next ->
                            CompactVideoRow(
                                item = next,
                                onClick = {
                                    val qIdx = if (isPlaylistOrMusic) state.queueVideos.indexOfFirst { it.videoId == next.videoId } else -1
                                    if (qIdx >= 0) {
                                        vm.playerController.playQueueIndex(qIdx)
                                    } else {
                                        val nextQueue = if (isPlaylistOrMusic) state.queueVideos else suggestions.drop(idx)
                                        vm.playerController.playVideo(
                                            next,
                                            nextQueue,
                                            isMusicMode = state.isMusicMode,
                                            playlistTitle = if (isPlaylistOrMusic) state.activePlaylistTitle else null,
                                            playlistId = if (isPlaylistOrMusic) state.activePlaylistId else null
                                        )
                                    }
                                },
                                onMoreClick = { vm.openVideoOptions(next) }
                            )
                        }
                    }
                }
                }
                }
            }
        }
    }
    }

    if (activeSheet != PlayerSheet.NONE && (activeSheet != PlayerSheet.COMMENTS || state.isFullscreen)) {
        ModalBottomSheet(onDismissRequest = { activeSheet = PlayerSheet.NONE }) {
            when (activeSheet) {
                PlayerSheet.SETTINGS -> {
                    Column(modifier = Modifier.padding(bottom = 24.dp)) {
                        Text(
                            "Playback Controls",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        ListItem(
                            headlineContent = { Text("Quality") },
                            supportingContent = { Text(state.selectedVideoLabel) },
                            leadingContent = { Icon(Icons.Default.Tune, contentDescription = null) },
                            modifier = Modifier.clickable { activeSheet = PlayerSheet.QUALITY }
                        )
                        ListItem(
                            headlineContent = { Text("Playback speed") },
                            supportingContent = { Text("${state.playbackSpeed}x") },
                            leadingContent = { Icon(Icons.Default.Speed, contentDescription = null) },
                            modifier = Modifier.clickable { activeSheet = PlayerSheet.SPEED }
                        )
                        ListItem(
                            headlineContent = { Text("Audio track") },
                            supportingContent = { Text(state.selectedAudioLabel) },
                            leadingContent = { Icon(Icons.Default.Audiotrack, contentDescription = null) },
                            modifier = Modifier.clickable { activeSheet = PlayerSheet.AUDIO }
                        )
                        ListItem(
                            headlineContent = { Text("Captions") },
                            supportingContent = { Text(state.selectedSubtitleLabel) },
                            leadingContent = { Icon(Icons.Default.ClosedCaption, contentDescription = null) },
                            modifier = Modifier.clickable { activeSheet = PlayerSheet.CAPTIONS }
                        )
                        ListItem(
                            headlineContent = { Text("Loop video") },
                            supportingContent = { Text(if (state.loopVideo) "On" else "Off") },
                            leadingContent = { Icon(Icons.Default.Loop, contentDescription = null) },
                            modifier = Modifier.clickable {
                                vm.playerController.toggleLoop()
                                activeSheet = PlayerSheet.NONE
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Lock screen") },
                            supportingContent = { Text("Prevent accidental touches") },
                            leadingContent = { Icon(Icons.Default.Lock, contentDescription = null) },
                            modifier = Modifier.clickable {
                                isScreenLocked = true
                                controlsVisible = false
                                activeSheet = PlayerSheet.NONE
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Queue (${state.queueVideos.size})") },
                            supportingContent = { Text("View or manage Up Next queue") },
                            leadingContent = { Icon(Icons.Default.PlaylistPlay, contentDescription = null) },
                            modifier = Modifier.clickable { activeSheet = PlayerSheet.QUEUE }
                        )
                    }
                }
                PlayerSheet.QUALITY -> {
                    LazyColumn(modifier = Modifier.padding(bottom = 24.dp)) {
                        item {
                            Text(
                                "Video Quality & Codec",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            ListItem(
                                headlineContent = { Text("Auto (Recommended)") },
                                trailingContent = {
                                    if (state.selectedVideoLabel == "Auto") Icon(Icons.Default.Check, contentDescription = null)
                                },
                                modifier = Modifier.clickable {
                                    vm.playerController.selectVideoTrack(null)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                        items(state.videoTracks) { track ->
                            ListItem(
                                headlineContent = { Text(track.label) },
                                supportingContent = { Text("${track.bitrate / 1000} kbps") },
                                trailingContent = {
                                    if (state.selectedVideoLabel == track.label) Icon(Icons.Default.Check, contentDescription = null)
                                },
                                modifier = Modifier.clickable {
                                    vm.playerController.selectVideoTrack(track)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                    }
                }
                PlayerSheet.SPEED -> {
                    val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
                    LazyColumn(modifier = Modifier.padding(bottom = 24.dp)) {
                        item {
                            Text(
                                "Playback Speed",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(speeds) { sp ->
                            ListItem(
                                headlineContent = { Text(if (sp == 1.0f) "Normal (1.0x)" else "${sp}x") },
                                trailingContent = {
                                    if (state.playbackSpeed == sp) Icon(Icons.Default.Check, contentDescription = null)
                                },
                                modifier = Modifier.clickable {
                                    vm.playerController.setPlaybackSpeed(sp)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                    }
                }
                PlayerSheet.AUDIO -> {
                    LazyColumn(modifier = Modifier.padding(bottom = 24.dp)) {
                        item {
                            Text(
                                "Audio Track",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            ListItem(
                                headlineContent = { Text("Default") },
                                modifier = Modifier.clickable {
                                    vm.playerController.selectAudioTrack(null)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                        items(state.audioTracks) { tr ->
                            ListItem(
                                headlineContent = { Text(tr.label) },
                                trailingContent = {
                                    if (state.selectedAudioLabel == tr.label) Icon(Icons.Default.Check, contentDescription = null)
                                },
                                modifier = Modifier.clickable {
                                    vm.playerController.selectAudioTrack(tr)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                    }
                }
                PlayerSheet.CAPTIONS -> {
                    LazyColumn(modifier = Modifier.padding(bottom = 24.dp)) {
                        item {
                            Text(
                                "Subtitles / Captions",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            ListItem(
                                headlineContent = { Text("Off") },
                                trailingContent = {
                                    if (state.selectedSubtitleLabel == "Off") Icon(Icons.Default.Check, contentDescription = null)
                                },
                                modifier = Modifier.clickable {
                                    vm.playerController.selectSubtitleTrack(null)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                        items(state.subtitleTracks) { sub ->
                            ListItem(
                                headlineContent = { Text(sub.label) },
                                trailingContent = {
                                    if (state.selectedSubtitleLabel == sub.label) Icon(Icons.Default.Check, contentDescription = null)
                                },
                                modifier = Modifier.clickable {
                                    vm.playerController.selectSubtitleTrack(sub)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                    }
                }
                PlayerSheet.COMMENTS -> {
                    YouTubeCommentsSheetContent(
                        vm = vm,
                        includeTimestampChip = true,
                        onDismiss = { activeSheet = PlayerSheet.NONE },
                        modifier = Modifier.height(520.dp)
                    )
                }
                PlayerSheet.QUEUE -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(480.dp)
                            .padding(bottom = 24.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Queue (${state.queueVideos.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { activeSheet = PlayerSheet.NONE }) {
                                    Icon(Icons.Default.Close, contentDescription = "Close")
                                }
                            }
                            Divider()
                        }
                        itemsIndexed(state.queueVideos, key = { idx, it -> "q_${idx}_${it.id}" }) { idx, qItem ->
                            val isPlayingNow = idx == state.currentQueueIndex
                            ListItem(
                                headlineContent = {
                                    Text(
                                        qItem.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (isPlayingNow) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isPlayingNow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                supportingContent = qItem.author?.takeIf { it.isNotBlank() }?.let { auth ->
                                    { Text(if (isPlayingNow) "Now playing · $auth" else auth, maxLines = 1) }
                                },
                                trailingContent = {
                                    if (!isPlayingNow) {
                                        IconButton(onClick = { vm.playerController.removeFromQueue(idx) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove from queue")
                                        }
                                    }
                                },
                                modifier = Modifier.clickable {
                                    vm.playerController.playQueueIndex(idx)
                                    activeSheet = PlayerSheet.NONE
                                }
                            )
                        }
                    }
                }
                PlayerSheet.DESCRIPTION -> {
                    val details = state.details
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(520.dp)
                            .padding(bottom = 24.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Description",
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { activeSheet = PlayerSheet.NONE }) {
                                    Icon(Icons.Default.Close, contentDescription = "Close")
                                }
                            }
                            Divider()
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = details?.title ?: video.title,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    details?.likeCount?.takeIf { it.isNotBlank() }?.let {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(it, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                            Text("Likes", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    details?.viewCount?.takeIf { it.isNotBlank() }?.let {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(it, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                            Text("Views", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    details?.publishedDate?.takeIf { it.isNotBlank() }?.let {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(it, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text("Published", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                if (!details?.description.isNullOrBlank()) {
                                    Spacer(Modifier.height(14.dp))
                                    Divider()
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = details?.description.orEmpty(),
                                        fontSize = 13.5.sp,
                                        lineHeight = 19.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        val chapters = details?.chapters.orEmpty()
                        if (chapters.isNotEmpty()) {
                            item {
                                Text(
                                    "Chapters",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                            items(chapters) { ch ->
                                ListItem(
                                    headlineContent = { Text(ch.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = { Text(formatTime(ch.startTimeMs), color = Color(0xFF3EA6FF)) },
                                    modifier = Modifier.clickable {
                                        vm.playerController.seekTo(ch.startTimeMs)
                                        activeSheet = PlayerSheet.NONE
                                    }
                                )
                            }
                        }
                    }
                }
                PlayerSheet.NONE -> {}
            }
        }
    }
}

@Composable
private fun PlayerTextureSurface(
    vm: UTubeViewModel,
    modifier: Modifier = Modifier
) {
    val tvRef = remember { mutableStateOf<TextureView?>(null) }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { tv ->
                tvRef.value = tv
                vm.playerController.ensurePlayer().setVideoTextureView(tv)
            }
        },
        modifier = modifier
    )
    DisposableEffect(Unit) {
        onDispose {
            tvRef.value?.let { tv ->
                vm.playerController.exoPlayer?.clearVideoTextureView(tv)
            }
        }
    }
}

@Composable
private fun ActionGlassPill(
    bg: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .height(34.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            content()
        }
    }
}

/**
 * Floating rounded live-video Mini-Player matching modern YouTube Mobile (Image 1 & Image 3).
 * - Tap or Swipe UP to maximize back to Watch Player.
 * - Swipe DOWN or Swipe sideways or tap X to close.
 */
@Composable
fun FloatingMiniPlayer(
    vm: UTubeViewModel,
    state: PlayerUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.currentVideo == null) return
    val density = LocalDensity.current
    val swipeThreshold = with(density) { 48.dp.toPx() }
    val dockThreshold = with(density) { 96.dp.toPx() }
    val dismissSideThreshold = with(density) { 150.dp.toPx() }
    val viewConfig = LocalViewConfiguration.current
    var dockedLeft by remember { mutableStateOf(false) }
    var dragOffsetX by remember { mutableStateOf(0f) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth()
    ) {
        val cardWidthPx = with(density) { 186.dp.toPx() }
        val maxSpanPx = (with(density) { maxWidth.toPx() } - cardWidthPx).coerceAtLeast(0f)
        val anchorX = if (dockedLeft) 0f else maxSpanPx
        val targetX = (anchorX + dragOffsetX).coerceIn(-cardWidthPx * 0.4f, maxSpanPx + cardWidthPx * 0.4f)
        val smoothX by animateFloatAsState(
            targetValue = targetX,
            animationSpec = if (isDragging) spring(stiffness = 10_000f) else spring(stiffness = Spring.StiffnessMediumLow)
        )
        val smoothY by animateFloatAsState(
            targetValue = dragOffsetY,
            animationSpec = if (isDragging) spring(stiffness = 10_000f) else spring(stiffness = Spring.StiffnessMediumLow)
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(smoothX.roundToInt(), smoothY.roundToInt()) }
                .width(186.dp)
                .aspectRatio(16f / 9f)
                .shadow(14.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                .pointerInput(maxSpanPx, dockedLeft) {
                    val slop = viewConfig.touchSlop
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = true)
                        var dragged = false
                        var ax = 0f
                        var ay = 0f
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            if (!ch.pressed) {
                                isDragging = false
                                if (!dragged) {
                                    onExpand()
                                } else {
                                    val dismissVertical = ay > swipeThreshold
                                    val dismissOutward = (dockedLeft && ax < -dismissSideThreshold) ||
                                        (!dockedLeft && ax > dismissSideThreshold)
                                    if (ay < -swipeThreshold) {
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                        onExpand()
                                    } else if (dismissVertical || dismissOutward) {
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                        onClose()
                                    } else {
                                        if (!dockedLeft && ax < -dockThreshold) {
                                            dockedLeft = true
                                        } else if (dockedLeft && ax > dockThreshold) {
                                            dockedLeft = false
                                        }
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                    }
                                }
                                break
                            }
                            val d = ch.positionChange()
                            ax += d.x
                            ay += d.y
                            if (!dragged && (abs(ax) > slop || abs(ay) > slop)) {
                                dragged = true
                                isDragging = true
                            }
                            if (dragged) {
                                ch.consume()
                                dragOffsetX = ax
                                dragOffsetY = ay
                            }
                        }
                    }
                }
        ) {
            PlayerTextureSurface(
                vm = vm,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)
                        )
                    )
            )

            // Top-left Pause/Play button
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            // Top-right Close button
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close mini-player",
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }

            if (state.durationMs > 0L) {
                val progress = (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = progress,
                    color = YouTubePalette.Red,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }
        }
    }
}

@Composable
private fun SponsorSeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    segments: List<SponsorSegmentUi>,
    onSeek: (Long) -> Unit
) {
    val dur = durationMs.coerceAtLeast(1L).toFloat()
    val progress = (positionMs / dur).coerceIn(0f, 1f)
    val buffered = (bufferedMs / dur).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(durationMs) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    onSeek(((down.position.x / w).coerceIn(0f, 1f) * durationMs).toLong())
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        c.consume()
                        onSeek(((c.position.x / w).coerceIn(0f, 1f) * durationMs).toLong())
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
        ) {
            val y = size.height / 2f
            val trackH = 3.5.dp.toPx()

            drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = trackH
            )
            drawLine(
                color = Color.White.copy(alpha = 0.52f),
                start = Offset(0f, y),
                end = Offset(size.width * buffered, y),
                strokeWidth = trackH
            )
            drawLine(
                color = YouTubePalette.Red,
                start = Offset(0f, y),
                end = Offset(size.width * progress, y),
                strokeWidth = trackH
            )
            segments.forEach { seg ->
                val sx = (seg.startMs / dur).coerceIn(0f, 1f) * size.width
                val ex = (seg.endMs / dur).coerceIn(0f, 1f) * size.width
                val col = when (seg.category) {
                    "sponsor" -> Color(0xFF00D400)
                    "intro" -> Color(0xFF00FFFF)
                    "outro" -> Color(0xFF0202ED)
                    "selfpromo" -> Color(0xFFFFFF00)
                    else -> Color(0xFFCC00FF)
                }
                drawLine(
                    color = col,
                    start = Offset(sx, y),
                    end = Offset(ex.coerceAtLeast(sx + 3f), y),
                    strokeWidth = trackH * 1.4f
                )
            }
            drawCircle(
                color = YouTubePalette.Red,
                radius = 6.5.dp.toPx(),
                center = Offset(size.width * progress, y)
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
    else String.format("%d:%02d", m, s)
}
