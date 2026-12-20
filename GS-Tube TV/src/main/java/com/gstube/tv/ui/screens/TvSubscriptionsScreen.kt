package com.gstube.tv.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gstube.tv.engine.FeedShelf
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.ui.SubscriptionsTvUiState
import com.gstube.tv.ui.components.TvShelfRow
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors
import kotlinx.coroutines.delay

@Composable
fun TvSubscriptionsScreen(
    state: SubscriptionsTvUiState,
    watchProgressMap: Map<String, Float>,
    suppressAutoFocus: Boolean = false,
    restoreFocusTrigger: Int = 0,
    onSelectChannel: (String?) -> Unit,
    onOpenChannelPage: (VideoCardItem) -> Unit,
    onCardFocused: (VideoCardItem) -> Unit,
    onItemClick: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    val allSubsFocus = remember { FocusRequester() }
    val firstVideoFocus = remember { FocusRequester() }
    val firstShortFocus = remember { FocusRequester() }
    val channelFocusMap = remember { mutableMapOf<String, FocusRequester>() }
    var lastCardFocus by remember { mutableStateOf<FocusRequester?>(null) }
    var focusedRightCol by remember { mutableStateOf(0) }
    var pendingFocusRight by remember { mutableStateOf(false) }

    fun jumpToRightPanel(targetKey: String?) {
        val needsSwitch = state.selectedChannelId != targetKey
        if (needsSwitch) {
            pendingFocusRight = true
            onSelectChannel(targetKey)
            return
        }
        if (state.isLoading) {
            pendingFocusRight = true
            return
        }
        val target = when {
            state.videos.isNotEmpty() -> firstVideoFocus
            state.shorts.isNotEmpty() -> firstShortFocus
            else -> null
        }
        target?.let {
            if (runCatching { it.requestFocus() }.isFailure) {
                pendingFocusRight = true
            }
        }
    }

    LaunchedEffect(state.isLoading, state.selectedChannelId, state.videos.size, state.shorts.size, pendingFocusRight) {
        if (pendingFocusRight && !state.isLoading) {
            val target = when {
                state.videos.isNotEmpty() -> firstVideoFocus
                state.shorts.isNotEmpty() -> firstShortFocus
                else -> null
            }
            if (target != null) {
                repeat(8) {
                    withFrameNanos {}
                    if (runCatching { target.requestFocus() }.isSuccess) {
                        pendingFocusRight = false
                        return@LaunchedEffect
                    }
                }
            }
            pendingFocusRight = false
        }
    }

    LaunchedEffect(restoreFocusTrigger, suppressAutoFocus) {
        if (!suppressAutoFocus && (restoreFocusTrigger > 0 || lastCardFocus == null)) {
            val target = lastCardFocus ?: allSubsFocus
            repeat(10) {
                withFrameNanos {}
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Subscriptions",
            color = TvColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 14.dp)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            // Left sub-navigation column (matches official TV Subscriptions off_subs_ui.png)
            LazyColumn(
                modifier = Modifier
                    .width(268.dp)
                    .fillMaxHeight()
                    .padding(start = 20.dp, end = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item("all_subs") {
                    var allFocused by remember { mutableStateOf(false) }
                    val selected = state.selectedChannelId == null
                    LaunchedEffect(allFocused) {
                        if (allFocused && !selected) {
                            delay(180L)
                            if (allFocused && state.selectedChannelId != null) {
                                onSelectChannel(null)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(allSubsFocus)
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_UP -> true
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (ev.nativeKeyEvent.repeatCount == 0) jumpToRightPanel(null)
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    allFocused -> TvColors.FocusFill
                                    selected -> Color(0x28FFFFFF)
                                    else -> Color.Transparent
                                }
                            )
                            .tvClickable(onFocusChange = { allFocused = it }) { onSelectChannel(null) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.List,
                            null,
                            tint = if (allFocused) TvColors.FocusText else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "All",
                            color = if (allFocused) TvColors.FocusText else Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                itemsIndexed(state.channels, key = { idx, ch -> "sub_${idx}_${ch.channelId ?: ch.reloadPageKey ?: ch.id}" }) { _, ch ->
                    var chFocused by remember { mutableStateOf(false) }
                    val chKey = ch.channelId ?: ch.reloadPageKey ?: ch.id
                    val rowFocus = remember(chKey) { FocusRequester().also { channelFocusMap[chKey] = it } }
                    val selected = state.selectedChannelId != null && state.selectedChannelId == chKey
                    LaunchedEffect(chFocused, chKey) {
                        if (chFocused && state.selectedChannelId != chKey) {
                            delay(220L)
                            if (chFocused && state.selectedChannelId != chKey) {
                                onSelectChannel(chKey)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(rowFocus)
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                    ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                                ) {
                                    if (ev.nativeKeyEvent.repeatCount == 0) jumpToRightPanel(chKey)
                                    true
                                } else {
                                    false
                                }
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    chFocused -> TvColors.FocusFill
                                    selected -> Color(0x28FFFFFF)
                                    else -> Color.Transparent
                                }
                            )
                            .tvClickable(onFocusChange = { chFocused = it }) {
                                onOpenChannelPage(ch)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(32.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF28282E)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!ch.thumbnailUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ch.thumbnailUrl,
                                        contentDescription = ch.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (ch.params == "NEW") {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(Color(0xFF3EA6FF))
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = ch.title,
                            color = if (chFocused) TvColors.FocusText else TvColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (selected || chFocused) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Right content feed
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (state.isLoading && state.videos.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TvColors.Red)
                    }
                } else if (state.channels.isEmpty() && state.videos.isEmpty() && state.shorts.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.Person,
                                contentDescription = null,
                                tint = TvColors.TextSecondary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Sign in to view your Subscriptions",
                                color = TvColors.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Open Profile in the sidebar to add your YouTube account and sync subscribed channels.",
                                color = TvColors.TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                    }
                } else {
                    val primaryVideos = state.videos.take(12)
                    val moreVideos = state.videos.drop(12)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                    ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT &&
                                    focusedRightCol == 0
                                ) {
                                    val leftTarget = state.selectedChannelId?.let { channelFocusMap[it] } ?: allSubsFocus
                                    runCatching { leftTarget.requestFocus() }
                                    true
                                } else {
                                    false
                                }
                            },
                        contentPadding = PaddingValues(bottom = 36.dp)
                    ) {
                        if (primaryVideos.isNotEmpty()) {
                            item("subs_videos") {
                                Box(
                                    modifier = Modifier.onPreviewKeyEvent { ev ->
                                        ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                            ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                    }
                                ) {
                                    TvShelfRow(
                                        shelf = FeedShelf(
                                            title = if (state.selectedChannelId == null) "Most relevant" else "Latest videos",
                                            items = primaryVideos,
                                            rawGroup = null
                                        ),
                                        watchProgressMap = watchProgressMap,
                                        firstCardFocus = firstVideoFocus,
                                        onCardFocused = onCardFocused,
                                        onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                                        onCardIndexFocused = { col, _ -> focusedRightCol = col },
                                        onItemClick = onItemClick
                                    )
                                }
                            }
                        }
                        if (state.shorts.isNotEmpty()) {
                            item("subs_shorts") {
                                TvShelfRow(
                                    shelf = FeedShelf("Shorts", state.shorts, null),
                                    watchProgressMap = emptyMap(),
                                    firstCardFocus = if (primaryVideos.isEmpty()) firstShortFocus else null,
                                    onCardFocused = onCardFocused,
                                    onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                                    onCardIndexFocused = { col, _ -> focusedRightCol = col },
                                    onItemClick = onItemClick
                                )
                            }
                        }
                        if (moreVideos.isNotEmpty()) {
                            item("subs_more_videos") {
                                TvShelfRow(
                                    shelf = FeedShelf("More from your subscriptions", moreVideos, null),
                                    watchProgressMap = watchProgressMap,
                                    onCardFocused = onCardFocused,
                                    onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                                    onCardIndexFocused = { col, _ -> focusedRightCol = col },
                                    onItemClick = onItemClick
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
