package com.gstube.tv.ui.components

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gstube.tv.R
import com.gstube.tv.engine.FeedShelf
import com.gstube.tv.engine.TvSidebarSection
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.ui.theme.TvColors

@Composable
fun TvBrandHeader(
    section: TvSidebarSection,
    backgroundTrackTitle: String?,
    onVoiceSearchClick: () -> Unit,
    onSearchBarClick: () -> Unit,
    onResumeBackgroundPlayer: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 28.dp, top = 16.dp, bottom = 12.dp)
            .onPreviewKeyEvent { ev ->
                ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        var micFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (micFocused) TvColors.FocusFill else Color(0xFF232326))
                .tvClickable(onFocusChange = { micFocused = it }) { onVoiceSearchClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Mic,
                contentDescription = "Voice search",
                tint = if (micFocused) TvColors.FocusText else TvColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        var searchFocused by remember { mutableStateOf(false) }
        val maxSearchWidth = if (!backgroundTrackTitle.isNullOrBlank()) 240.dp else 340.dp
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxSearchWidth)
                        .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (searchFocused) TvColors.FocusFill else Color(0xFF232326))
                    .tvClickable(onFocusChange = { searchFocused = it }) { onSearchBarClick() }
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = if (searchFocused) TvColors.FocusText else TvColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Search",
                    color = if (searchFocused) TvColors.FocusText else TvColors.TextSecondary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            }

            if (!backgroundTrackTitle.isNullOrBlank()) {
                Spacer(Modifier.width(14.dp))
                var bgFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (bgFocused) TvColors.FocusFill else Color(0xFF26181B))
                        .border(1.dp, if (bgFocused) Color.White else TvColors.Red.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                        .tvClickable(onFocusChange = { bgFocused = it }) { onResumeBackgroundPlayer() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = if (bgFocused) TvColors.FocusText else TvColors.Red,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Playing: $backgroundTrackTitle",
                        color = if (bgFocused) TvColors.FocusText else TvColors.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.ic_gs_tube_badge),
                contentDescription = "GS Tube",
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(10.dp))
            Column {
                val labelText = when (section) {
                    TvSidebarSection.MUSIC -> "GS Music"
                    TvSidebarSection.KIDS -> "GS Kids"
                    TvSidebarSection.NEWS -> "GS News"
                    else -> "GS Tube"
                }
                Text(
                    text = labelText,
                    color = TvColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Built by Gobind Sharma",
                    color = TvColors.TextSecondary,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun TvVideoCard(
    item: VideoCardItem,
    progressFraction: Float = 0f,
    cardWidth: Dp = 276.dp,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.045f else 1.0f, label = "cardScale")

    LaunchedEffect(focused) {
        if (focused) {
            kotlinx.coroutines.delay(220L)
            onFocused()
        }
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .scale(scale)
            .tvClickable(onFocusChange = { focused = it }) { onClick() }
    ) {
        if (item.isPlaylist) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(Color(0xFF4F4F56))
            )
            Spacer(Modifier.height(2.dp))
        }

        val thumbShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(thumbShape)
                .background(Color(0xFF202024))
                .then(
                    if (focused) Modifier.border(3.dp, Color.White, thumbShape) else Modifier
                )
        ) {
            if (item.isChannel) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF2D2E38), Color(0xFF17171B))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .border(2.dp, Color(0x55FFFFFF), CircleShape)
                    )
                }
            } else {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Bottom subtle vignette when progress bar or badge is shown
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xAA000000))
                        )
                    )
            )

            val badgeText = when {
                item.isLive -> "LIVE"
                item.isChannel -> "CHANNEL"
                item.isPlaylist -> item.durationText ?: "Playlist"
                !item.durationText.isNullOrBlank() -> item.durationText
                else -> null
            }
            if (badgeText != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (item.isLive) TvColors.Red else Color(0xCC0F0F0F))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.isPlaylist) {
                        Icon(
                            Icons.Default.PlaylistPlay,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            val pct = when {
                progressFraction > 0.02f -> progressFraction
                item.percentWatched in 2..99 -> item.percentWatched / 100f
                else -> 0f
            }
            if (pct > 0f && !item.isPlaylist && !item.isLive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x55FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(pct.coerceIn(0.03f, 1f))
                            .height(3.dp)
                            .background(TvColors.Red)
                    )
                }
            }
        }

        Spacer(Modifier.height(9.dp))

        // Uniform fixed metadata height prevents Compose 2D focus search from jumping horizontally on DPAD_DOWN
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
        ) {
            Text(
                text = item.title,
                color = TvColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val metaLine = buildString {
                item.author?.takeIf { it.isNotBlank() }?.let { append(it) }
                if (item.subtitle.isNotBlank() && item.subtitle != item.author) {
                    if (isNotEmpty()) append("  ▷ ")
                    append(item.subtitle)
                }
            }
            if (metaLine.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = metaLine,
                    color = TvColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TvBrowseSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        repeat(2) {
            Column {
                Box(
                    modifier = Modifier
                        .width(170.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF212125))
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    repeat(3) {
                        Column(modifier = Modifier.width(308.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF212125))
                            )
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF212125))
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(13.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF1A1A1E))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvShelfRow(
    shelf: FeedShelf,
    watchProgressMap: Map<String, Float>,
    firstCardFocus: FocusRequester? = null,
    rowListState: LazyListState = rememberLazyListState(),
    onCardFocused: (VideoCardItem) -> Unit,
    onCardFocusRequesterReady: ((VideoCardItem, FocusRequester) -> Unit)? = null,
    onCardIndexFocused: ((Int, FocusRequester) -> Unit)? = null,
    onNearRowEnd: () -> Unit = {},
    onItemClick: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (shelf.title.isNotBlank()) {
            Text(
                text = shelf.title,
                color = TvColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 24.dp, bottom = 12.dp)
            )
        }
        LazyRow(
            state = rowListState,
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            itemsIndexed(shelf.items, key = { idx, item -> "${item.id}_$idx" }) { idx, item ->
                if (idx >= shelf.items.size - 3) {
                    LaunchedEffect(shelf.items.size) { onNearRowEnd() }
                }
                val cardFocus = remember(item.id, idx) { FocusRequester() }
                val focusMod = if (idx == 0 && firstCardFocus != null) {
                    Modifier.focusRequester(firstCardFocus).focusRequester(cardFocus)
                } else {
                    Modifier.focusRequester(cardFocus)
                }
                TvVideoCard(
                    item = item,
                    progressFraction = item.videoId?.let { watchProgressMap[it] } ?: 0f,
                    modifier = focusMod,
                    onFocused = {
                        onCardFocusRequesterReady?.invoke(item, cardFocus)
                        onCardIndexFocused?.invoke(idx, cardFocus)
                        onCardFocused(item)
                    },
                    onClick = {
                        onCardFocusRequesterReady?.invoke(item, cardFocus)
                        onCardIndexFocused?.invoke(idx, cardFocus)
                        onItemClick(item, shelf.items)
                    }
                )
            }
        }
        Spacer(Modifier.height(26.dp))
    }
}

/**
 * Single-focus-node clickable modifier for Android TV.
 * Avoids Compose 1.4 `.focusable().clickable()` creating duplicate focus stops on one control.
 */
fun Modifier.tvClickable(
    onFocusChange: (Boolean) -> Unit = {},
    onClick: () -> Unit
): Modifier = composed {
    var downPressedHere by remember { mutableStateOf(false) }
    this
        .onFocusChanged { st ->
            if (!st.isFocused) downPressedHere = false
            onFocusChange(st.isFocused)
        }
        .onPreviewKeyEvent { ev ->
            val kc = ev.nativeKeyEvent.keyCode
            if (kc == KeyEvent.KEYCODE_DPAD_CENTER ||
                kc == KeyEvent.KEYCODE_ENTER ||
                kc == KeyEvent.KEYCODE_NUMPAD_ENTER
            ) {
                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && ev.nativeKeyEvent.repeatCount == 0) {
                    downPressedHere = true
                    return@onPreviewKeyEvent true
                }
                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_UP) {
                    if (downPressedHere) {
                        downPressedHere = false
                        onClick()
                    }
                    return@onPreviewKeyEvent true
                }
            }
            false
        }
        .focusable()
        .pointerInput(onClick) {
            detectTapGestures(onTap = { onClick() })
        }
}
