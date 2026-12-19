package com.gstube.tv.ui.screens

import android.view.KeyEvent
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.player.TvPlayerController
import com.gstube.tv.ui.ShortsTvUiState
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors

@Composable
fun TvShortsScreen(
    state: ShortsTvUiState,
    playerController: TvPlayerController,
    suppressAutoFocus: Boolean = false,
    onOpenChannel: (VideoCardItem) -> Unit
) {
    var activeIndex by remember { mutableIntStateOf(0) }
    var lastRequestedVideoId by remember { mutableStateOf<String?>(null) }
    var shortsSurface by remember { mutableStateOf<SurfaceView?>(null) }
    val playerState by playerController.state.collectAsState()
    val shortsFocus = remember { FocusRequester() }

    LaunchedEffect(state.items, activeIndex, suppressAutoFocus) {
        if (suppressAutoFocus) return@LaunchedEffect
        val target = state.items.getOrNull(activeIndex) ?: state.items.firstOrNull() ?: return@LaunchedEffect
        if (target.videoId != null && lastRequestedVideoId != target.videoId) {
            lastRequestedVideoId = target.videoId
            playerController.playVideo(
                item = target,
                queue = state.items,
                startBackgroundAudio = false,
                openPlayerOverlay = false
            )
            runCatching { shortsFocus.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            playerController.pausePlayback()
            playerController.detachSurfaceView(shortsSurface)
        }
    }

    if (state.isLoading && state.items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = TvColors.Red)
        }
        return
    }

    val currentItem = state.items.getOrNull(activeIndex) ?: return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background)
    ) {
        // Subtle ambient thumbnail backdrop matching official Shorts TV
        AsyncImage(
            model = currentItem.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.16f)
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 28.dp, horizontal = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            var frameFocused by remember { mutableStateOf(true) }
            val shape = RoundedCornerShape(22.dp)

            Box(
                modifier = Modifier
                    .fillMaxHeight(0.95f)
                    .aspectRatio(9f / 16f)
                    .clip(shape)
                    .background(Color.Black)
                    .border(if (frameFocused) 3.dp else 1.dp, if (frameFocused) Color.White else Color(0x44FFFFFF), shape)
                    .focusRequester(shortsFocus)
                    .onFocusChanged { frameFocused = it.isFocused }
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (activeIndex < state.items.lastIndex) activeIndex++
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    if (activeIndex > 0) activeIndex--
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                    playerController.togglePlayPause()
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
                    .clickable { playerController.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).also { sv ->
                            shortsSurface = sv
                            playerController.attachSurfaceView(sv)
                        }
                    },
                    update = { sv ->
                        shortsSurface = sv
                        playerController.attachSurfaceView(sv)
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (!playerState.hasFirstFrame) {
                    AsyncImage(
                        model = currentItem.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(Modifier.width(42.dp))

            // Right-side title, channel & actions (matches 05_library screenshot)
            Column(
                modifier = Modifier.width(340.dp).align(Alignment.Bottom).padding(bottom = 36.dp)
            ) {
                Text(
                    text = playerState.details?.title ?: currentItem.title,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(14.dp))

                var chFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (chFocused) TvColors.FocusFill else Color.Transparent)
                        .tvClickable(onFocusChange = { chFocused = it }) { onOpenChannel(currentItem) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF28282E)),
                        contentAlignment = Alignment.Center
                    ) {
                        val avatar = playerState.details?.authorAvatarUrl
                        if (!avatar.isNullOrBlank()) {
                            AsyncImage(model = avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = playerState.details?.author ?: currentItem.author ?: "Creator",
                        color = if (chFocused) TvColors.FocusText else Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(18.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShortsActionCircle(
                        icon = Icons.Default.ThumbUp,
                        selected = playerState.details?.likeStatus == 1,
                        onClick = { playerController.toggleLike() }
                    )
                    ShortsActionCircle(
                        icon = Icons.Default.BookmarkBorder,
                        selected = false,
                        onClick = { playerController.saveWatchLater {} }
                    )
                    ShortsActionCircle(
                        icon = Icons.Default.KeyboardArrowUp,
                        selected = false,
                        onClick = { if (activeIndex > 0) activeIndex-- }
                    )
                    ShortsActionCircle(
                        icon = Icons.Default.KeyboardArrowDown,
                        selected = false,
                        onClick = { if (activeIndex < state.items.lastIndex) activeIndex++ }
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    "Press ▲ / ▼ on remote for previous / next Short",
                    color = TvColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun ShortsActionCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
                when {
                    focused -> TvColors.FocusFill
                    selected -> TvColors.Red
                    else -> Color(0xFF28282E)
                }
            )
            .tvClickable(onFocusChange = { focused = it }) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (focused) TvColors.FocusText else Color.White, modifier = Modifier.size(20.dp))
    }
}
