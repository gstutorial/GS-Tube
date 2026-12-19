package com.gstube.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gstube.tv.engine.FeedShelf
import com.gstube.tv.engine.TvSidebarSection
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.ui.LibraryTvUiState
import com.gstube.tv.ui.components.TvShelfRow
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors
import kotlinx.coroutines.launch

private enum class LibraryActionKind {
    HISTORY, WATCH_LATER, PLAYLISTS, MUSIC, KIDS, NEWS
}

private data class LibraryTileSpec(
    val title: String,
    val subtitle: String,
    val gradientColors: List<Color>,
    val kind: LibraryActionKind
)

@Composable
fun TvLibraryScreen(
    state: LibraryTvUiState,
    localWatchLater: List<VideoCardItem>,
    watchProgressMap: Map<String, Float>,
    suppressAutoFocus: Boolean = false,
    restoreFocusTrigger: Int = 0,
    onJumpToSection: (TvSidebarSection) -> Unit,
    onRefreshLibrary: () -> Unit = {},
    onCardFocused: (VideoCardItem) -> Unit,
    onItemClick: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    val listState = rememberLazyListState()
    val uiScope = rememberCoroutineScope()
    val firstTileFocus = remember { FocusRequester() }
    val historyRowFocus = remember { FocusRequester() }
    val watchLaterRowFocus = remember { FocusRequester() }
    val playlistRowFocus = remember { FocusRequester() }
    var lastCardFocus by remember { mutableStateOf<FocusRequester?>(null) }

    val mergedWatchLater = remember(state.watchLater, localWatchLater) {
        (localWatchLater + state.watchLater).distinctBy { it.videoId ?: it.id }
    }
    val historyCount = state.history?.sections?.sumOf { it.items.size } ?: 0
    val playlistCount = state.playlists.sumOf { it.items.size }

    LaunchedEffect(restoreFocusTrigger, suppressAutoFocus) {
        if (!suppressAutoFocus && (restoreFocusTrigger > 0 || lastCardFocus == null)) {
            val target = lastCardFocus ?: firstTileFocus
            repeat(10) {
                withFrameNanos {}
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    val categoryTiles = listOf(
        LibraryTileSpec(
            "History",
            if (historyCount > 0) "$historyCount videos" else "Recently watched",
            listOf(Color(0xFF5B21B6), Color(0xFF7C3AED)),
            LibraryActionKind.HISTORY
        ),
        LibraryTileSpec(
            "Watch later",
            if (mergedWatchLater.isNotEmpty()) "${mergedWatchLater.size} saved" else "Saved videos",
            listOf(Color(0xFF0369A1), Color(0xFF0284C7)),
            LibraryActionKind.WATCH_LATER
        ),
        LibraryTileSpec(
            "Playlists",
            if (playlistCount > 0) "${state.playlists.size} collections" else "Your playlists",
            listOf(Color(0xFF047857), Color(0xFF059669)),
            LibraryActionKind.PLAYLISTS
        ),
        LibraryTileSpec("Music", "Personalized songs", listOf(Color(0xFFC2410C), Color(0xFFEA580C)), LibraryActionKind.MUSIC),
        LibraryTileSpec("Kids", "Safe & curated", listOf(Color(0xFF0E7490), Color(0xFF06B6D4)), LibraryActionKind.KIDS),
        LibraryTileSpec("News", "Live & headlines", listOf(Color(0xFF1D4ED8), Color(0xFF2563EB)), LibraryActionKind.NEWS)
    )

    val historySections = state.history?.sections.orEmpty()
    val hasWatchLater = mergedWatchLater.isNotEmpty()
    val hasLiked = state.likedVideos.isNotEmpty()
    val historyStartIdx = 1
    val watchLaterIdx = historyStartIdx + historySections.size
    val likedIdx = watchLaterIdx + (if (hasWatchLater) 1 else 0)
    val playlistsStartIdx = likedIdx + (if (hasLiked) 1 else 0)

    fun jumpAndFocus(itemIdx: Int, req: FocusRequester?) {
        uiScope.launch {
            listState.animateScrollToItem(itemIdx)
            if (req != null) {
                repeat(12) {
                    withFrameNanos {}
                    if (runCatching { req.requestFocus() }.isSuccess) return@launch
                }
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 36.dp)
    ) {
        item("library_tiles") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(categoryTiles, key = { _, it -> it.title }) { idx, tile ->
                    var focused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(if (focused) 1.05f else 1.0f, label = "libTile")
                    val shape = RoundedCornerShape(14.dp)
                    Box(
                        modifier = Modifier
                            .width(214.dp)
                            .height(114.dp)
                            .scale(scale)
                            .then(if (idx == 0) Modifier.focusRequester(firstTileFocus) else Modifier)
                            .clip(shape)
                            .background(Brush.linearGradient(tile.gradientColors))
                            .then(if (focused) Modifier.border(3.dp, Color.White, shape) else Modifier)
                            .tvClickable(onFocusChange = { focused = it }) {
                                when (tile.kind) {
                                    LibraryActionKind.HISTORY -> {
                                        if (historySections.isNotEmpty()) jumpAndFocus(historyStartIdx, historyRowFocus)
                                        else onRefreshLibrary()
                                    }
                                    LibraryActionKind.WATCH_LATER -> {
                                        if (hasWatchLater) jumpAndFocus(watchLaterIdx, watchLaterRowFocus)
                                        else onRefreshLibrary()
                                    }
                                    LibraryActionKind.PLAYLISTS -> {
                                        if (state.playlists.isNotEmpty()) jumpAndFocus(playlistsStartIdx, playlistRowFocus)
                                        else onRefreshLibrary()
                                    }
                                    LibraryActionKind.MUSIC -> onJumpToSection(TvSidebarSection.MUSIC)
                                    LibraryActionKind.KIDS -> onJumpToSection(TvSidebarSection.KIDS)
                                    LibraryActionKind.NEWS -> onJumpToSection(TvSidebarSection.NEWS)
                                }
                            }
                            .padding(18.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Column {
                            Text(tile.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(tile.subtitle, color = Color(0xFFE4E4E7), fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }

        if (state.isLoading && state.history == null && state.playlists.isEmpty()) {
            item("lib_loading") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TvColors.Red)
                }
            }
        }

        historySections.forEachIndexed { idx, sec ->
            item("hist_${idx}_${sec.title}") {
                TvShelfRow(
                    shelf = sec,
                    watchProgressMap = watchProgressMap,
                    firstCardFocus = if (idx == 0) historyRowFocus else null,
                    onCardFocused = onCardFocused,
                    onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                    onItemClick = onItemClick
                )
            }
        }

        if (hasWatchLater) {
            item("watch_later_shelf") {
                TvShelfRow(
                    shelf = FeedShelf("Watch later", mergedWatchLater, null),
                    watchProgressMap = watchProgressMap,
                    firstCardFocus = watchLaterRowFocus,
                    onCardFocused = onCardFocused,
                    onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                    onItemClick = onItemClick
                )
            }
        }

        if (hasLiked) {
            item("liked_videos_shelf") {
                TvShelfRow(
                    shelf = FeedShelf("Liked videos", state.likedVideos, null),
                    watchProgressMap = watchProgressMap,
                    onCardFocused = onCardFocused,
                    onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                    onItemClick = onItemClick
                )
            }
        }

        state.playlists.forEachIndexed { idx, plShelf ->
            item("pl_shelf_$idx") {
                TvShelfRow(
                    shelf = plShelf,
                    watchProgressMap = watchProgressMap,
                    firstCardFocus = if (idx == 0) playlistRowFocus else null,
                    onCardFocused = onCardFocused,
                    onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                    onItemClick = onItemClick
                )
            }
        }

        if (!state.isLoading && historySections.isEmpty() && !hasWatchLater && !hasLiked && state.playlists.isEmpty()) {
            item("lib_empty") {
                Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
                    Text("Your Library is ready to sync", color = TvColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Watch videos, save to Watch later, or sign in via Profile to sync History & Playlists.",
                        color = TvColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
