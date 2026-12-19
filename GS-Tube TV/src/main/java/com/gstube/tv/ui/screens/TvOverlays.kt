package com.gstube.tv.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.key.onPreviewKeyEvent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gstube.tv.engine.PlaylistScreenUiState
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.ui.ChannelOverlayUiState
import com.gstube.tv.ui.components.TvShelfRow
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors

@Composable
fun TvPlaylistOverlay(
    state: PlaylistScreenUiState,
    isPlayerOpen: Boolean = false,
    onClose: () -> Unit,
    onTrackFocused: (VideoCardItem) -> Unit = {},
    onPlayTrack: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    val firstTrackFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val playAllFocus = remember { FocusRequester() }
    val shuffleFocus = remember { FocusRequester() }
    var focusedTrackThumb by remember { mutableStateOf<String?>(null) }
    var lastFocusedTrackFocus by remember { mutableStateOf<FocusRequester?>(null) }

    LaunchedEffect(state.tracks.isNotEmpty(), state.isLoading, isPlayerOpen) {
        if (isPlayerOpen) return@LaunchedEffect
        val target = if (!state.isLoading && state.tracks.isNotEmpty()) {
            lastFocusedTrackFocus ?: firstTrackFocus
        } else if (!state.isLoading) {
            backFocus
        } else null
        if (target != null) {
            repeat(10) {
                withFrameNanos {}
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    val backdropUrl = focusedTrackThumb ?: state.tracks.firstOrNull()?.thumbnailUrl ?: state.thumbnailUrl

    // Official YouTube TV Playlist View (off_playlist.png): ambient blurred artwork + 2-column cover & track list
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0E))
    ) {
        if (!backdropUrl.isNullOrBlank()) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.24f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xE00B0B0E), Color(0xB80B0B0E), Color(0xD80B0B0E))
                        )
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 42.dp, vertical = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(38.dp)
        ) {
            // Left Column: Cover Art + Title + Meta + Play All / Shuffle / Back
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Top
            ) {
                var backFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .focusRequester(backFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP,
                                KeyEvent.KEYCODE_DPAD_LEFT -> true
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (state.tracks.isNotEmpty()) {
                                        runCatching { playAllFocus.requestFocus() }
                                    }
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    runCatching { (lastFocusedTrackFocus ?: firstTrackFocus).requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        }
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (backFocused) TvColors.Red else Color(0x44FFFFFF))
                        .border(
                            width = if (backFocused) 2.dp else 1.dp,
                            color = if (backFocused) Color.White else Color(0x44FFFFFF),
                            shape = RoundedCornerShape(22.dp)
                        )
                        .tvClickable(onFocusChange = { backFocused = it }) { onClose() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = if (backFocused) TvColors.FocusText else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Back",
                        color = if (backFocused) TvColors.FocusText else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(Modifier.height(20.dp))

                // Stacked playlist artwork card
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                        .background(Color(0x66FFFFFF))
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1F1F24))
                ) {
                    val coverUrl = state.thumbnailUrl ?: state.tracks.firstOrNull()?.thumbnailUrl
                    if (!coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = state.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = state.title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaTxt = listOfNotNull(
                    state.author?.takeIf { it.isNotBlank() },
                    if (state.tracks.isNotEmpty()) "${state.tracks.size} songs" else null,
                    state.subtitle.takeIf { it.isNotBlank() }
                ).distinct().joinToString(" • ")
                if (metaTxt.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = metaTxt,
                        color = Color(0xFFD4D4D8),
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(22.dp))

                if (state.tracks.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        var playAllFocused by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .focusRequester(playAllFocus)
                                .scale(if (playAllFocused) 1.06f else 1f)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP -> {
                                            runCatching { backFocus.requestFocus() }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_LEFT,
                                        KeyEvent.KEYCODE_DPAD_DOWN -> true
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            runCatching { shuffleFocus.requestFocus() }
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (playAllFocused) TvColors.Red else Color(0x38FFFFFF))
                                .border(
                                    width = if (playAllFocused) 2.dp else 1.dp,
                                    color = if (playAllFocused) Color.White else Color(0x55FFFFFF),
                                    shape = RoundedCornerShape(24.dp)
                                )
                                .tvClickable(onFocusChange = { playAllFocused = it }) {
                                    onPlayTrack(state.tracks.first(), state.tracks)
                                }
                                .padding(horizontal = 20.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play All", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }

                        var shuffleFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .focusRequester(shuffleFocus)
                                .scale(if (shuffleFocused) 1.06f else 1f)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP -> {
                                            runCatching { backFocus.requestFocus() }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            runCatching { playAllFocus.requestFocus() }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            runCatching { (lastFocusedTrackFocus ?: firstTrackFocus).requestFocus() }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_DOWN -> true
                                        else -> false
                                    }
                                }
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (shuffleFocused) TvColors.Red else Color(0x38FFFFFF))
                                .border(
                                    width = if (shuffleFocused) 2.dp else 1.dp,
                                    color = if (shuffleFocused) Color.White else Color(0x55FFFFFF),
                                    shape = CircleShape
                                )
                                .tvClickable(onFocusChange = { shuffleFocused = it }) {
                                    val shuffled = state.tracks.shuffled()
                                    onPlayTrack(shuffled.first(), shuffled)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Shuffle,
                                contentDescription = "Shuffle",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Right Column: Scrollable Track List (matches off_playlist.png white-bordered thumbnail style)
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (state.isLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TvColors.Red)
                    }
                } else if (state.tracks.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            state.error ?: "No playable tracks found in this playlist.",
                            color = TvColors.TextSecondary,
                            fontSize = 16.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(state.tracks, key = { i, t -> "${t.videoId}_$i" }) { idx, track ->
                            var focused by remember { mutableStateOf(false) }
                            val rowFocus = remember(track.id, idx) { FocusRequester() }
                            LaunchedEffect(focused) {
                                if (focused) {
                                    lastFocusedTrackFocus = rowFocus
                                    focusedTrackThumb = track.thumbnailUrl
                                    onTrackFocused(track)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (idx == 0) Modifier.focusRequester(firstTrackFocus) else Modifier)
                                    .focusRequester(rowFocus)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_UP -> {
                                                if (idx == 0) {
                                                    if (ev.nativeKeyEvent.repeatCount == 0) {
                                                        runCatching { backFocus.requestFocus() }
                                                    }
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            KeyEvent.KEYCODE_DPAD_DOWN -> idx == state.tracks.lastIndex
                                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                runCatching {
                                                    (if (state.tracks.isNotEmpty()) playAllFocus else backFocus).requestFocus()
                                                }
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> true
                                            else -> false
                                        }
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (focused) Color(0x28FFFFFF) else Color.Transparent)
                                    .border(
                                        width = if (focused) 1.5.dp else 0.dp,
                                        color = if (focused) Color(0x99FFFFFF) else Color.Transparent,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .tvClickable(onFocusChange = { focused = it }) {
                                        lastFocusedTrackFocus = rowFocus
                                        onPlayTrack(track, state.tracks)
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(172.dp)
                                        .height(97.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1F1F24))
                                        .then(
                                            if (focused) Modifier.border(3.dp, Color.White, RoundedCornerShape(10.dp)) else Modifier
                                        )
                                ) {
                                    AsyncImage(
                                        model = track.thumbnailUrl,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    track.durationText?.takeIf { it.isNotBlank() }?.let { dur ->
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xCC0F0F0F))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(dur, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }

                                Spacer(Modifier.width(18.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        color = Color.White,
                                        fontSize = 17.sp,
                                        fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    val subMeta = listOfNotNull(
                                        track.author?.takeIf { it.isNotBlank() },
                                        track.subtitle.takeIf { it.isNotBlank() && it != track.author }
                                    ).joinToString("  ▷ ")
                                    Text(
                                        text = subMeta.ifBlank { "Track ${idx + 1}" },
                                        color = if (focused) Color(0xFFE4E4E7) else TvColors.TextSecondary,
                                        fontSize = 13.sp,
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
}

@Composable
fun TvChannelOverlay(
    state: ChannelOverlayUiState,
    watchProgressMap: Map<String, Float>,
    isTopOverlayOpen: Boolean = false,
    onClose: () -> Unit,
    onCardFocused: (VideoCardItem) -> Unit,
    onItemClick: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    var lastCardFocus by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(state.shelves.isNotEmpty(), state.isLoading, isTopOverlayOpen) {
        if (!isTopOverlayOpen && !state.isLoading && state.shelves.isNotEmpty()) {
            val target = lastCardFocus ?: firstFocus
            repeat(10) {
                withFrameNanos {}
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var backFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (backFocused) TvColors.FocusFill else Color(0xFF232328))
                    .tvClickable(onFocusChange = { backFocused = it }) { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.ArrowBack, "Back", tint = if (backFocused) TvColors.FocusText else Color.White)
            }
            Spacer(Modifier.width(16.dp))
            state.avatarUrl?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = state.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(CircleShape)
                )
                Spacer(Modifier.width(14.dp))
            }
            Text(state.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }

        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TvColors.Red)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                itemsIndexed(state.shelves, key = { i, s -> "ch_${i}_${s.title}" }) { idx, shelf ->
                    TvShelfRow(
                        shelf = shelf,
                        watchProgressMap = watchProgressMap,
                        firstCardFocus = if (idx == 0) firstFocus else null,
                        onCardFocused = onCardFocused,
                        onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                        onItemClick = onItemClick
                    )
                }
            }
        }
    }
}
