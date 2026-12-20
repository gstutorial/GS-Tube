package com.gstube.tv.ui.screens

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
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
    onToggleSubscribe: () -> Unit = {},
    onCardFocused: (VideoCardItem) -> Unit,
    onItemClick: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    BackHandler { onClose() }

    val backFocus = remember { FocusRequester() }
    val playAllFocus = remember { FocusRequester() }
    val subscribeFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    var lastCardFocus by remember { mutableStateOf<FocusRequester?>(null) }
    var activeTab by remember(state.channelId) { mutableStateOf("All") }
    var focusedShelfRowIdx by remember { mutableStateOf(0) }
    var focusedShelfColIdx by remember { mutableStateOf(0) }

    val tabs = remember(state.shelves) {
        val list = mutableListOf("All")
        if (state.shelves.any { s -> s.items.any { !it.isShorts && !it.isPlaylist } }) list.add("Videos")
        if (state.shelves.any { s -> s.title.contains("short", true) || s.items.any { it.isShorts } }) list.add("Shorts")
        if (state.shelves.any { s -> s.title.contains("playlist", true) || s.items.any { it.isPlaylist } }) list.add("Playlists")
        list
    }
    val tabFocusMap = remember(tabs) { tabs.associateWith { FocusRequester() } }

    val displayedShelves = remember(state.shelves, activeTab) {
        when (activeTab) {
            "Videos" -> state.shelves.mapNotNull { s ->
                val v = s.items.filter { !it.isShorts && !it.isPlaylist }
                if (v.isEmpty()) null else s.copy(items = v)
            }
            "Shorts" -> state.shelves.mapNotNull { s ->
                val sh = s.items.filter { it.isShorts || s.title.contains("short", true) }
                if (sh.isEmpty()) null else s.copy(items = sh)
            }
            "Playlists" -> state.shelves.mapNotNull { s ->
                val pl = s.items.filter { it.isPlaylist || s.title.contains("playlist", true) }
                if (pl.isEmpty()) null else s.copy(items = pl)
            }
            else -> state.shelves
        }
    }
    val allPlayable = remember(displayedShelves) {
        displayedShelves.flatMap { it.items }.filter { !it.videoId.isNullOrBlank() && !it.isPlaylist && !it.isChannel }
    }

    LaunchedEffect(activeTab) {
        lastCardFocus = null
        focusedShelfRowIdx = 0
        focusedShelfColIdx = 0
    }

    LaunchedEffect(displayedShelves.isNotEmpty(), state.isLoading, isTopOverlayOpen) {
        if (!isTopOverlayOpen && !state.isLoading) {
            val target = when {
                displayedShelves.isNotEmpty() -> lastCardFocus ?: firstFocus
                allPlayable.isNotEmpty() -> playAllFocus
                !state.channelId.isNullOrBlank() -> subscribeFocus
                else -> backFocus
            }
            repeat(10) {
                withFrameNanos {}
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background)
    ) {
        // Subtle ambient atmospheric top glow matching official YouTube TV channel view
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF282B36), Color(0xFF17181E), TvColors.Background)
                    )
                )
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Banner + Compact Back Header + Channel Identity + Pills (official YouTube TV layout)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 10.dp)
            ) {
                // Optional right-aligned rounded channel banner like off_ch_visit.png
                state.bannerUrl?.takeIf { it.isNotBlank() }?.let { bUrl ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .fillMaxWidth(0.62f)
                            .height(114.dp)
                            .clip(RoundedCornerShape(14.dp))
                    ) {
                        AsyncImage(
                            model = bUrl,
                            contentDescription = "${state.title} banner",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().alpha(0.88f)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xEE181A20), Color(0x44181A20), Color.Transparent)
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color(0xBB14151A))
                                    )
                                )
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    // Top Back Pill Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        var backFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .focusRequester(backFocus)
                                .scale(if (backFocused) 1.08f else 1f)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP,
                                        KeyEvent.KEYCODE_DPAD_LEFT,
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> true
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            val downTarget = if (allPlayable.isNotEmpty()) playAllFocus else subscribeFocus
                                            runCatching { downTarget.requestFocus() }
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (backFocused) TvColors.FocusFill else Color(0x6623232A))
                                .tvClickable(onFocusChange = { backFocused = it }) { onClose() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.ArrowBack,
                                contentDescription = "Back",
                                tint = if (backFocused) TvColors.FocusText else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Channel Avatar + Name + @Handle • Subscribers + Tagline
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF28282E))
                                .border(1.5.dp, Color(0x33FFFFFF), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!state.avatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = state.avatarUrl,
                                    contentDescription = state.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    state.title.take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.title,
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaLine = listOfNotNull(
                                state.handle?.takeIf { it.isNotBlank() },
                                state.subscriberCount?.takeIf { it.isNotBlank() }
                            ).joinToString(" • ")
                            if (metaLine.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = metaLine,
                                    color = Color(0xFFBDBDC5),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            state.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = desc,
                                    color = Color(0xFFD4D4DC),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(0.72f)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Action Pills ("Play all" + "Subscribe/Subscribed") & Category Tabs ("All", "Videos", "Shorts", "Playlists")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val hasChannelId = !state.channelId.isNullOrBlank()
                        if (allPlayable.isNotEmpty()) {
                            var playFocused by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .focusRequester(playAllFocus)
                                    .scale(if (playFocused) 1.05f else 1f)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_UP -> {
                                                runCatching { backFocus.requestFocus() }
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_LEFT -> true
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                val rightTarget = if (hasChannelId) subscribeFocus else tabFocusMap[tabs.firstOrNull()]
                                                rightTarget?.let { runCatching { it.requestFocus() } }
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                if (displayedShelves.isNotEmpty()) {
                                                    runCatching { (lastCardFocus ?: firstFocus).requestFocus() }
                                                }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(if (playFocused) TvColors.FocusFill else Color(0xFFEBEBF0))
                                    .tvClickable(onFocusChange = { playFocused = it }) {
                                        onItemClick(allPlayable.first(), allPlayable)
                                    }
                                    .padding(horizontal = 18.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color(0xFF0F0F0F),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Play all",
                                    color = Color(0xFF0F0F0F),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (hasChannelId) {
                            var subFocused by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .focusRequester(subscribeFocus)
                                    .scale(if (subFocused) 1.05f else 1f)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_UP -> {
                                                runCatching { backFocus.requestFocus() }
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                if (allPlayable.isNotEmpty()) runCatching { playAllFocus.requestFocus() }
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                tabFocusMap[tabs.firstOrNull()]?.let { runCatching { it.requestFocus() } }
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                if (displayedShelves.isNotEmpty()) {
                                                    runCatching { (lastCardFocus ?: firstFocus).requestFocus() }
                                                }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        when {
                                            subFocused -> TvColors.FocusFill
                                            state.isSubscribed -> Color(0x36FFFFFF)
                                            else -> TvColors.Red
                                        }
                                    )
                                    .tvClickable(onFocusChange = { subFocused = it }) { onToggleSubscribe() }
                                    .padding(horizontal = 18.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (state.isSubscribed) Icons.Default.NotificationsActive else Icons.Default.Add,
                                    contentDescription = null,
                                    tint = if (subFocused) TvColors.FocusText else Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (state.isSubscribed) "Subscribed" else "Subscribe",
                                    color = if (subFocused) TvColors.FocusText else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (tabs.size > 1) {
                            Spacer(Modifier.width(6.dp))
                            tabs.forEachIndexed { tIdx, tab ->
                                var tabFocused by remember { mutableStateOf(false) }
                                val isSel = activeTab == tab
                                val tabReq = tabFocusMap[tab] ?: FocusRequester()
                                Box(
                                    modifier = Modifier
                                        .focusRequester(tabReq)
                                        .scale(if (tabFocused) 1.05f else 1f)
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                            when (ev.nativeKeyEvent.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_UP -> {
                                                    runCatching { backFocus.requestFocus() }
                                                    true
                                                }
                                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                    if (tIdx > 0) {
                                                        tabFocusMap[tabs[tIdx - 1]]?.let { runCatching { it.requestFocus() } }
                                                    } else if (hasChannelId) {
                                                        runCatching { subscribeFocus.requestFocus() }
                                                    } else if (allPlayable.isNotEmpty()) {
                                                        runCatching { playAllFocus.requestFocus() }
                                                    }
                                                    true
                                                }
                                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                    if (tIdx < tabs.lastIndex) {
                                                        tabFocusMap[tabs[tIdx + 1]]?.let { runCatching { it.requestFocus() } }
                                                    }
                                                    true
                                                }
                                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    if (displayedShelves.isNotEmpty()) {
                                                        runCatching { (lastCardFocus ?: firstFocus).requestFocus() }
                                                    }
                                                    true
                                                }
                                                else -> false
                                            }
                                        }
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(
                                            when {
                                                tabFocused -> TvColors.FocusFill
                                                isSel -> Color(0x44FFFFFF)
                                                else -> Color(0x20FFFFFF)
                                            }
                                        )
                                        .tvClickable(onFocusChange = { tabFocused = it }) {
                                            activeTab = tab
                                        }
                                        .padding(horizontal = 16.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = tab,
                                        color = if (tabFocused) TvColors.FocusText else Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSel || tabFocused) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TvColors.Red)
                }
            } else if (displayedShelves.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No videos available in this section.",
                        color = TvColors.TextSecondary,
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    if (focusedShelfRowIdx == 0) {
                                        val topTarget = when {
                                            allPlayable.isNotEmpty() -> playAllFocus
                                            !state.channelId.isNullOrBlank() -> subscribeFocus
                                            else -> backFocus
                                        }
                                        runCatching { topTarget.requestFocus() }
                                        true
                                    } else false
                                }
                                KeyEvent.KEYCODE_DPAD_LEFT -> focusedShelfColIdx == 0
                                else -> false
                            }
                        },
                    contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp)
                ) {
                    itemsIndexed(displayedShelves, key = { i, s -> "ch_${activeTab}_${i}_${s.title}" }) { idx, shelf ->
                        TvShelfRow(
                            shelf = shelf,
                            watchProgressMap = watchProgressMap,
                            firstCardFocus = if (idx == 0) firstFocus else null,
                            onCardFocused = onCardFocused,
                            onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                            onCardIndexFocused = { colIdx, req ->
                                focusedShelfRowIdx = idx
                                focusedShelfColIdx = colIdx
                                lastCardFocus = req
                            },
                            onItemClick = onItemClick
                        )
                    }
                }
            }
        }
    }
}
