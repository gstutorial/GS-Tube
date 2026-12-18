package com.utube.mobile.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.HomeCategory
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.ui.HomeCategoryFeedState
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.ShortsHomeGridSection
import com.utube.mobile.ui.components.VideoFeedCard
import com.utube.mobile.ui.components.YouTubePullToRefreshBox
import com.utube.mobile.ui.components.YouTubeWordmark
import com.utube.mobile.ui.theme.YouTubePalette
import kotlinx.coroutines.launch

private sealed interface HomeTopTab {
    val label: String
    data class CategoryTab(val category: HomeCategory, override val label: String) : HomeTopTab
    object SubsTab : HomeTopTab {
        override val label: String = "Subs"
    }
}

private val HOME_TOP_TABS: List<HomeTopTab> = listOf(
    HomeTopTab.CategoryTab(HomeCategory.ALL, "Home"),
    HomeTopTab.SubsTab,
    HomeTopTab.CategoryTab(HomeCategory.MUSIC, "Music"),
    HomeTopTab.CategoryTab(HomeCategory.LIVE, "Live"),
    HomeTopTab.CategoryTab(HomeCategory.PODCASTS, "Podcasts"),
    HomeTopTab.CategoryTab(HomeCategory.GAMING, "Gaming"),
    HomeTopTab.CategoryTab(HomeCategory.SPORTS, "Sports"),
    HomeTopTab.CategoryTab(HomeCategory.NEWS, "News"),
    HomeTopTab.CategoryTab(HomeCategory.KIDS, "Kids")
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: UTubeViewModel,
    resetToHomeTick: Int = 0,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSubsTab: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onOpenPlaylist: (VideoCardItem, Boolean) -> Unit,
    onPlayVideo: (VideoCardItem, List<VideoCardItem>) -> Unit,
    onShareVideo: (VideoCardItem) -> Unit
) {
    val homeState by vm.home.collectAsState()
    val subsState by vm.subscriptions.collectAsState()
    val prefs by vm.prefs.state.collectAsState()
    val unreadCount by vm.unreadNotifications.collectAsState()
    val scope = rememberCoroutineScope()
    val chipRowState = rememberLazyListState()
    val homeAllListState = rememberLazyListState()
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { HOME_TOP_TABS.size }
    )

    LaunchedEffect(resetToHomeTick) {
        if (resetToHomeTick > 0) {
            pagerState.scrollToPage(0)
            chipRowState.scrollToItem(0)
            homeAllListState.animateScrollToItem(0)
        }
    }

    val dark = when (prefs.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }

    LaunchedEffect(pagerState.currentPage) {
        val activeTab = HOME_TOP_TABS[pagerState.currentPage]
        when (activeTab) {
            is HomeTopTab.CategoryTab -> vm.selectHomeCategory(activeTab.category)
            HomeTopTab.SubsTab -> vm.loadSubscriptions()
        }
        // Keep active chip scrolled cleanly into view (index + 1 accounts for leading '+' pill)
        chipRowState.animateScrollToItem((pagerState.currentPage + 1).coerceAtMost(HOME_TOP_TABS.size))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            beyondBoundsPageCount = 1,
            modifier = Modifier.fillMaxSize()
        ) { pageIdx ->
            when (val tab = HOME_TOP_TABS[pageIdx]) {
                HomeTopTab.SubsTab -> {
                    val subsListState = rememberLazyListState()
                    val subsVideosLatest by androidx.compose.runtime.rememberUpdatedState(subsState.videos)
                    val subsNearEnd by remember {
                        derivedStateOf {
                            val total = subsListState.layoutInfo.totalItemsCount
                            val last = subsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            subsVideosLatest.isNotEmpty() && total > 0 && last >= total - 4
                        }
                    }
                    LaunchedEffect(subsNearEnd) {
                        if (subsNearEnd) vm.loadMoreSubscriptions()
                    }
                    HomeCategoryFeedContent(
                        feedState = HomeCategoryFeedState(
                            items = subsState.videos,
                            isLoading = subsState.isLoading,
                            isRefreshing = subsState.isRefreshing,
                            error = subsState.error
                        ),
                        listState = subsListState,
                        vm = vm,
                        onRefresh = { vm.loadSubscriptions(force = true, refreshing = true) },
                        onOpenChannel = onOpenChannel,
                        onOpenPlaylist = onOpenPlaylist,
                        onPlayVideo = onPlayVideo,
                        onShareVideo = onShareVideo,
                        emptyFallbackActionLabel = "Open Subscriptions",
                        onEmptyFallbackAction = onOpenSubsTab
                    )
                }
                is HomeTopTab.CategoryTab -> {
                    val cat = tab.category
                    val pageState = homeState.pages[cat] ?: if (cat == HomeCategory.ALL) {
                        HomeCategoryFeedState(
                            items = homeState.items,
                            shortsShelf = homeState.shortsShelf,
                            shelves = homeState.shelves,
                            isLoading = homeState.isLoading,
                            isRefreshing = homeState.isRefreshing,
                            error = homeState.error
                        )
                    } else {
                        HomeCategoryFeedState(isLoading = true)
                    }
                    val catListState = if (cat == HomeCategory.ALL) homeAllListState else rememberLazyListState()
                    val currentPageState by androidx.compose.runtime.rememberUpdatedState(pageState)
                    val nearEnd by remember(cat) {
                        derivedStateOf {
                            val total = catListState.layoutInfo.totalItemsCount
                            val lastVisible = catListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            currentPageState.items.isNotEmpty() && total > 0 && lastVisible >= (total - 6).coerceAtLeast(0)
                        }
                    }
                    LaunchedEffect(nearEnd) {
                        if (nearEnd) vm.loadMoreHome(cat)
                    }
                    HomeCategoryFeedContent(
                        feedState = pageState,
                        listState = catListState,
                        vm = vm,
                        isMusicCategory = (cat == HomeCategory.MUSIC),
                        onRefresh = { vm.refreshHome(cat) },
                        onOpenChannel = onOpenChannel,
                        onOpenPlaylist = onOpenPlaylist,
                        onPlayVideo = onPlayVideo,
                        onShareVideo = onShareVideo
                    )
                }
            }
        }

        // Translucent frosted YouTube header floating over scrolling feed
        val barTopColor = if (dark) Color(0xEC0F0F0F) else Color(0xF0FFFFFF)
        val barBottomColor = if (dark) Color(0xBD0F0F0F) else Color(0xC8FFFFFF)
        val pillUnselected = if (dark) Color(0x18FFFFFF) else Color(0x0D000000)
        val pillSelectedBg = if (dark) Color(0x3DFFFFFF) else Color(0xFF0F0F0F)
        val pillSelectedBorder = if (dark) Color(0x36FFFFFF) else Color.Transparent
        val pillSelectedText = if (dark) Color(0xFFFFFFFF) else Color(0xFFFFFFFF)

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(barTopColor, barBottomColor)))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                YouTubeWordmark(modifier = Modifier.clickable {
                    when (val activeTab = HOME_TOP_TABS[pagerState.currentPage]) {
                        is HomeTopTab.CategoryTab -> vm.refreshHome(activeTab.category)
                        HomeTopTab.SubsTab -> vm.loadSubscriptions(force = true, refreshing = true)
                    }
                })
                Spacer(Modifier.weight(1f))

                // Notification bell with YouTube red count badge
                Box(contentAlignment = Alignment.Center) {
                    IconButton(onClick = onOpenNotifications) {
                        Icon(
                            imageVector = Icons.Outlined.Notifications,
                            contentDescription = "Notifications",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                    if (unreadCount > 0) {
                        val badgeText = if (unreadCount > 9) "9+" else unreadCount.toString()
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (-4).dp, y = 7.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(YouTubePalette.Red)
                                .padding(horizontal = 4.dp, vertical = 0.5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = badgeText,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }

            // Frosted glass Category Chips row (+ | Home | Subs | Music | Live | Podcasts | Gaming | Sports | News | Kids)
            LazyRow(
                state = chipRowState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(pillUnselected)
                            .clickable { onOpenSettings() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Settings & Explore",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                itemsIndexed(HOME_TOP_TABS) { idx, tab ->
                    GlassCategoryPill(
                        label = tab.label,
                        selected = pagerState.currentPage == idx,
                        selectedBg = pillSelectedBg,
                        selectedBorder = pillSelectedBorder,
                        selectedText = pillSelectedText,
                        unselectedBg = pillUnselected,
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryFeedContent(
    feedState: HomeCategoryFeedState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    vm: UTubeViewModel,
    isMusicCategory: Boolean = false,
    onRefresh: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onOpenPlaylist: (VideoCardItem, Boolean) -> Unit,
    onPlayVideo: (VideoCardItem, List<VideoCardItem>) -> Unit,
    onShareVideo: (VideoCardItem) -> Unit,
    emptyFallbackActionLabel: String = "Retry",
    onEmptyFallbackAction: (() -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxSize()) {
        when {
            feedState.isLoading && feedState.items.isEmpty() -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            (feedState.error != null && feedState.items.isEmpty()) ||
                (!feedState.isLoading && feedState.items.isEmpty() && feedState.shortsShelf.isEmpty()) -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = feedState.error ?: "Unable to load feed",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { (onEmptyFallbackAction ?: onRefresh)() }) {
                        Text(emptyFallbackActionLabel)
                    }
                }
            }
            else -> {
                YouTubePullToRefreshBox(
                    isRefreshing = feedState.isRefreshing,
                    onRefresh = onRefresh,
                    indicatorTopOffset = 108.dp,
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 104.dp, bottom = 96.dp)
                    ) {
                        val playQueueSource = if (isMusicCategory) {
                            feedState.items.filterNot { it.isShorts || it.isChannel || it.isPlaylist || it.videoId.isNullOrBlank() }
                        } else {
                            feedState.items
                        }
                        val triggerPlay: (VideoCardItem, Int) -> Unit = { selected, idx ->
                            val q = if (isMusicCategory) {
                                val startIdx = playQueueSource.indexOfFirst { it.videoId == selected.videoId }.coerceAtLeast(0)
                                playQueueSource.drop(startIdx).ifEmpty { listOf(selected) }
                            } else {
                                playQueueSource.drop(idx).ifEmpty { listOf(selected) }
                            }
                            if (isMusicCategory) {
                                vm.playerController.playVideo(selected, q, isMusicMode = true)
                            } else {
                                onPlayVideo(selected, q)
                            }
                        }
                        val handleItemClick: (VideoCardItem, Int) -> Unit = { item, idx ->
                            val isPlaylistCard = item.isPlaylist || (item.videoId.isNullOrBlank() && !item.playlistId.isNullOrBlank())
                            val isMix = isPlaylistCard && (item.playlistId?.startsWith("RD") == true || item.title.startsWith("Mix", ignoreCase = true))
                            when {
                                item.isChannel && !item.channelId.isNullOrBlank() -> onOpenChannel(item.channelId, item.title)
                                item.isShorts -> vm.openShortsViewer(listOf(item) + feedState.shortsShelf, 0)
                                isMix -> vm.playPlaylistItem(item, isMusicMode = true)
                                isPlaylistCard -> onOpenPlaylist(item, isMusicCategory)
                                else -> triggerPlay(item, idx)
                            }
                        }

                        if (isMusicCategory) {
                            val mixAndPlaylistItems = feedState.items.filter { it.isPlaylist || (it.videoId.isNullOrBlank() && !it.playlistId.isNullOrBlank()) }
                            val mixShelfTitle = feedState.shelves
                                .firstOrNull { s -> s.items.any { it.isPlaylist } && s.title.isNotBlank() }
                                ?.title
                                ?.takeIf { !it.equals("Recommended Music", ignoreCase = true) }
                                ?: "Mixed for you"
                            val songItems = feedState.items.filterNot { it.isShorts || it.isChannel || it.isPlaylist || it.videoId.isNullOrBlank() }
                            val topFeaturedSongs = songItems.take(2)
                            val topGridMixes = mixAndPlaylistItems.take(4)
                            val extraMixes = mixAndPlaylistItems.drop(4)

                            val carouselShelf = feedState.shelves.firstOrNull { shelf ->
                                shelf.items.count { !it.isPlaylist && !it.videoId.isNullOrBlank() } >= 3 &&
                                    !shelf.title.equals("Recommended Music", ignoreCase = true) &&
                                    !shelf.title.equals("More Music", ignoreCase = true) &&
                                    !shelf.title.equals("Mixed for your taste", ignoreCase = true)
                            }
                            val carouselVideos = carouselShelf?.items
                                ?.filterNot { it.isPlaylist || it.videoId.isNullOrBlank() }
                                ?.take(10)
                                .orEmpty()
                            val carouselIds = if (songItems.size > carouselVideos.size + 6) {
                                carouselVideos.mapNotNull { it.videoId }.toSet()
                            } else {
                                emptySet()
                            }
                            val restSongs = songItems
                                .drop(topFeaturedSongs.size)
                                .filterNot { it.videoId != null && carouselIds.contains(it.videoId) }

                            // Interleave full-width Mix cards every 4 Music videos below, matching Official Music feed (oy_ms2..6)
                            val verticalMusicFeed = buildList<VideoCardItem> {
                                var mixCursor = 0
                                restSongs.forEachIndexed { sIdx, song ->
                                    add(song)
                                    if ((sIdx + 1) % 4 == 0 && mixCursor < extraMixes.size) {
                                        add(extraMixes[mixCursor++])
                                    }
                                }
                                while (mixCursor < extraMixes.size) {
                                    add(extraMixes[mixCursor++])
                                }
                            }

                            itemsIndexed(
                                items = topFeaturedSongs,
                                key = { idx, item -> "music_top_${idx}_${item.id}" }
                            ) { idx, item ->
                                VideoFeedCard(
                                    item = item,
                                    avatarRepo = vm.avatarRepo,
                                    showMusicBadge = true,
                                    onClick = { handleItemClick(item, idx) },
                                    onChannelClick = { cid -> onOpenChannel(cid, item.author) },
                                    onQuickLike = { vm.quickLikeVideo(item) },
                                    onCommentClick = { handleItemClick(item, idx) },
                                    onSaveToPlaylist = item.videoId?.let { vid -> { vm.openPlaylistPicker(vid) } },
                                    onShare = { onShareVideo(item) },
                                    onMoreClick = { vm.openVideoOptions(item) }
                                )
                            }

                            if (topGridMixes.isNotEmpty()) {
                                item(key = "music_mix_grid") {
                                    MusicMixGridSection(
                                        title = mixShelfTitle,
                                        items = topGridMixes,
                                        onItemClick = { item ->
                                            val isMix = item.playlistId?.startsWith("RD") == true || item.title.startsWith("Mix", ignoreCase = true)
                                            if (isMix) vm.playPlaylistItem(item, isMusicMode = true)
                                            else onOpenPlaylist(item, true)
                                        },
                                        onPlayClick = { item -> vm.playPlaylistItem(item, isMusicMode = true) }
                                    )
                                }
                            }

                            if (carouselShelf != null && carouselVideos.isNotEmpty()) {
                                item(key = "music_carousel_${carouselShelf.title}") {
                                    MusicCarouselShelf(
                                        title = carouselShelf.title.ifBlank { "New to you" },
                                        items = carouselVideos,
                                        avatarRepo = vm.avatarRepo,
                                        onItemClick = { item ->
                                            val sIdx = carouselVideos.indexOfFirst { it.videoId == item.videoId }.coerceAtLeast(0)
                                            vm.playerController.playVideo(
                                                item = item,
                                                queue = carouselVideos.drop(sIdx) + restSongs,
                                                isMusicMode = true
                                            )
                                        },
                                        onChannelClick = { cid, name -> onOpenChannel(cid, name) },
                                        onQuickLike = { vm.quickLikeVideo(it) },
                                        onSaveToPlaylist = { vid -> vm.openPlaylistPicker(vid) },
                                        onShare = onShareVideo,
                                        onMoreClick = { vm.openVideoOptions(it) }
                                    )
                                }
                            }

                            itemsIndexed(
                                items = verticalMusicFeed,
                                key = { idx, item -> "music_v_${idx}_${item.id}" }
                            ) { relIdx, item ->
                                val feedIdx = topFeaturedSongs.size + relIdx
                                VideoFeedCard(
                                    item = item,
                                    avatarRepo = vm.avatarRepo,
                                    showMusicBadge = true,
                                    onClick = { handleItemClick(item, feedIdx) },
                                    onChannelClick = { cid -> onOpenChannel(cid, item.author) },
                                    onQuickLike = { vm.quickLikeVideo(item) },
                                    onCommentClick = { handleItemClick(item, feedIdx) },
                                    onSaveToPlaylist = item.videoId?.let { vid -> { vm.openPlaylistPicker(vid) } },
                                    onShare = { onShareVideo(item) },
                                    onMoreClick = { vm.openVideoOptions(item) }
                                )
                            }

                            item(key = "music_end_loader") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                }
                            }
                        } else {
                            val homeFeedItems = feedState.items.filterNot { it.isChannel }
                            val firstCount = if (feedState.shortsShelf.isNotEmpty() && homeFeedItems.size > 2) 1 else homeFeedItems.size
                            itemsIndexed(
                                items = homeFeedItems.take(firstCount),
                                key = { _, item -> "top_${item.id}" }
                            ) { idx, item ->
                                VideoFeedCard(
                                    item = item,
                                    avatarRepo = vm.avatarRepo,
                                    onClick = { handleItemClick(item, idx) },
                                    onChannelClick = { cid -> onOpenChannel(cid, item.author) },
                                    onQuickLike = { vm.quickLikeVideo(item) },
                                    onCommentClick = { handleItemClick(item, idx) },
                                    onSaveToPlaylist = item.videoId?.let { vid -> { vm.openPlaylistPicker(vid) } },
                                    onShare = { onShareVideo(item) },
                                    onMoreClick = { vm.openVideoOptions(item) }
                                )
                            }

                            if (feedState.shortsShelf.isNotEmpty()) {
                                item(key = "home_shorts_shelf") {
                                    ShortsHomeGridSection(
                                        shorts = feedState.shortsShelf,
                                        onShortClick = { startIdx ->
                                            vm.openShortsViewer(feedState.shortsShelf, startIdx)
                                        },
                                        onShortMoreClick = { sItem -> vm.openVideoOptions(sItem) }
                                    )
                                }
                            }

                            if (homeFeedItems.size > firstCount) {
                                itemsIndexed(
                                    items = homeFeedItems.drop(firstCount),
                                    key = { _, item -> item.id }
                                ) { relIdx, item ->
                                    val idx = firstCount + relIdx
                                    VideoFeedCard(
                                        item = item,
                                        avatarRepo = vm.avatarRepo,
                                        onClick = { handleItemClick(item, idx) },
                                        onChannelClick = { cid -> onOpenChannel(cid, item.author) },
                                        onQuickLike = { vm.quickLikeVideo(item) },
                                        onCommentClick = { handleItemClick(item, idx) },
                                        onSaveToPlaylist = item.videoId?.let { vid -> { vm.openPlaylistPicker(vid) } },
                                        onShare = { onShareVideo(item) },
                                        onMoreClick = { vm.openVideoOptions(item) }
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
private fun GlassCategoryPill(
    label: String,
    selected: Boolean,
    selectedBg: Color,
    selectedBorder: Color,
    selectedText: Color,
    unselectedBg: Color,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) selectedBg else unselectedBg,
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier
            .height(33.dp)
            .then(
                if (selected && selectedBorder != Color.Transparent) {
                    Modifier.border(0.8.dp, selectedBorder, RoundedCornerShape(9.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 13.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) selectedText else MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun MusicMixGridSection(
    title: String,
    items: List<VideoCardItem>,
    onItemClick: (VideoCardItem) -> Unit,
    onPlayClick: (VideoCardItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        val rows = items.chunked(2)
        rows.forEachIndexed { rIdx, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { card ->
                    val isMix = card.playlistId?.startsWith("RD") == true || card.title.startsWith("Mix", ignoreCase = true)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onItemClick(card) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 10f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            AsyncImage(
                                model = card.thumbnailUrl,
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                            Surface(
                                color = Color.Black.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .clickable { onPlayClick(card) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isMix) Icons.Default.GraphicEq else Icons.Default.PlaylistPlay,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = if (isMix) "Mix" else (card.durationText?.takeIf { it.isNotBlank() } ?: "Playlist"),
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = card.title,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onBackground,
                            lineHeight = 17.sp
                        )
                        val artistSub = card.author?.takeIf { it.isNotBlank() } ?: card.subtitle
                        if (artistSub.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = artistSub,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
            if (rIdx < rows.lastIndex) {
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun MusicCarouselShelf(
    title: String,
    items: List<VideoCardItem>,
    avatarRepo: com.utube.mobile.engine.ChannelAvatarRepository,
    onItemClick: (VideoCardItem) -> Unit,
    onChannelClick: (String, String?) -> Unit,
    onQuickLike: (VideoCardItem) -> Unit,
    onSaveToPlaylist: (String) -> Unit,
    onShare: (VideoCardItem) -> Unit,
    onMoreClick: (VideoCardItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(
            text = title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "mc_${it.id}" }) { item ->
                VideoFeedCard(
                    item = item,
                    avatarRepo = avatarRepo,
                    showMusicBadge = true,
                    onClick = { onItemClick(item) },
                    onChannelClick = { cid -> onChannelClick(cid, item.author) },
                    onQuickLike = { onQuickLike(item) },
                    onCommentClick = { onItemClick(item) },
                    onSaveToPlaylist = item.videoId?.let { vid -> { onSaveToPlaylist(vid) } },
                    onShare = { onShare(item) },
                    onMoreClick = { onMoreClick(item) },
                    modifier = Modifier.width(304.dp)
                )
            }
        }
    }
}
