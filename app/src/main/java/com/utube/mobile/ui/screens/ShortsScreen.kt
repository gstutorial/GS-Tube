package com.utube.mobile.ui.screens

import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subject
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.utube.mobile.engine.CommentUi
import com.utube.mobile.engine.ShortsFeedFilter
import com.utube.mobile.engine.ShortsTrendsSection
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.ShortsNavIcon
import com.utube.mobile.ui.components.YouTubeCommentsSheetContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ShortsScreen(
    vm: UTubeViewModel,
    onOpenChannel: (String, String?) -> Unit,
    onOpenSearch: () -> Unit,
    onShareVideo: (VideoCardItem) -> Unit
) {
    val shorts by vm.shorts.collectAsState()
    val loading by vm.shortsLoading.collectAsState()
    val currentFilter by vm.shortsFilter.collectAsState()
    val trendSections by vm.shortsTrendsSections.collectAsState()
    val activeViewer by vm.activeShortsViewer.collectAsState()

    BackHandler(enabled = currentFilter != ShortsFeedFilter.ALL && activeViewer == null) {
        vm.selectShortsFilter(ShortsFeedFilter.ALL)
    }

    LaunchedEffect(Unit) {
        vm.loadShorts()
    }

    AnimatedContent(
        targetState = currentFilter,
        transitionSpec = {
            val backToAll = targetState == ShortsFeedFilter.ALL && initialState != ShortsFeedFilter.ALL
            if (backToAll) {
                (slideInHorizontally(animationSpec = tween(220, easing = FastOutSlowInEasing)) { -(it * 0.16f).toInt() } +
                    fadeIn(animationSpec = tween(200))) togetherWith
                    (slideOutHorizontally(animationSpec = tween(220, easing = FastOutSlowInEasing)) { (it * 0.25f).toInt() } +
                        fadeOut(animationSpec = tween(180)))
            } else {
                (slideInHorizontally(animationSpec = tween(240, easing = FastOutSlowInEasing)) { (it * 0.24f).toInt() } +
                    fadeIn(animationSpec = tween(220))) togetherWith
                    (slideOutHorizontally(animationSpec = tween(180)) { -(it * 0.14f).toInt() } +
                        fadeOut(animationSpec = tween(160)))
            }
        },
        label = "shortsFilterTransition"
    ) { activeFilter ->
        if (activeFilter == ShortsFeedFilter.TRENDING) {
            ShortsTrendsDiscoveryView(
                vm = vm,
                sections = trendSections,
                isLoading = loading,
                onBack = { vm.selectShortsFilter(ShortsFeedFilter.ALL) },
                onOpenSearch = onOpenSearch,
                onOpenShort = { list, idx -> vm.openShortsViewer(list, idx) },
                onShortMoreClick = { sItem -> vm.openVideoOptions(sItem) }
            )
        } else {
            ShortsFeedPager(
                vm = vm,
                items = shorts,
                isLoading = loading,
                initialIndex = 0,
                bottomNavPadding = 56.dp,
                showBackButton = activeFilter != ShortsFeedFilter.ALL,
                onBack = { vm.selectShortsFilter(ShortsFeedFilter.ALL) },
                onRetry = {
                    if (activeFilter == ShortsFeedFilter.ALL) vm.loadShorts(force = true)
                    else vm.selectShortsFilter(activeFilter)
                },
                onLoadMore = { vm.loadMoreShorts() },
                onOpenChannel = onOpenChannel,
                onOpenSearch = onOpenSearch,
                onShareVideo = onShareVideo
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ShortsFeedPager(
    vm: UTubeViewModel,
    items: List<VideoCardItem>,
    isLoading: Boolean,
    initialIndex: Int,
    bottomNavPadding: Dp,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onOpenSearch: () -> Unit,
    onShareVideo: (VideoCardItem) -> Unit
) {
    val playerState by vm.playerController.state.collectAsState()
    val currentFilter by vm.shortsFilter.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCommentsSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showDescriptionSheet by remember { mutableStateOf(false) }
    var activeTrackSheet by remember { mutableStateOf<String?>(null) }
    var clearScreenMode by remember { mutableStateOf(false) }
    var showFilterDropdown by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }

    val hideForPip = playerState.isInPip
    val effectiveBottomPadding = if (hideForPip) 0.dp else bottomNavPadding

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when {
            isLoading && items.isEmpty() -> {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            items.isEmpty() -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No Shorts loaded", color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetry) {
                        Text("Reload Shorts")
                    }
                }
            }
            else -> {
                val safeInitial = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
                val pagerState = rememberPagerState(
                    initialPage = safeInitial,
                    pageCount = { items.size }
                )
                var userPaused by remember(pagerState.currentPage) { mutableStateOf(false) }
                var doubleTapHeart by remember { mutableStateOf(false) }
                var previousFilter by remember { mutableStateOf(currentFilter) }

                LaunchedEffect(currentFilter) {
                    if (previousFilter != currentFilter) {
                        previousFilter = currentFilter
                        pagerState.scrollToPage(0)
                    }
                }

                LaunchedEffect(currentFilter, pagerState.currentPage, items.firstOrNull()?.videoId, items.size) {
                    userPaused = false
                    val item = items.getOrNull(pagerState.currentPage)
                    if (item != null) {
                        if (item.videoId != playerState.currentVideo?.videoId) {
                            vm.playerController.playVideo(item, items)
                        } else {
                            vm.playerController.exoPlayer?.playWhenReady = true
                        }
                    }
                    // Preload ONLY next 2 upcoming thumbnails at bounded 720p size to avoid heap exhaustion
                    val loader = context.imageLoader
                    for (offset in 1..2) {
                        items.getOrNull(pagerState.currentPage + offset)?.thumbnailUrl?.let { thumb ->
                            loader.enqueue(
                                ImageRequest.Builder(context)
                                    .data(thumb)
                                    .size(720, 1280)
                                    .build()
                            )
                        }
                    }
                    if (pagerState.currentPage >= items.size - 5) {
                        onLoadMore()
                    }
                }

                VerticalPager(
                    state = pagerState,
                    beyondBoundsPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val item = items[page]
                    val isCurrent = pagerState.currentPage == page
                    val details = if (isCurrent) playerState.details else null

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .pointerInput(isCurrent, clearScreenMode) {
                                detectTapGestures(
                                    onTap = {
                                        if (isCurrent) {
                                            if (clearScreenMode) {
                                                clearScreenMode = false
                                            } else {
                                                userPaused = !userPaused
                                                vm.playerController.togglePlayPause()
                                            }
                                        }
                                    },
                                    onDoubleTap = {
                                        if (isCurrent) {
                                            if (details?.likeStatus != 1) {
                                                vm.playerController.toggleLike()
                                            }
                                            doubleTapHeart = true
                                            scope.launch {
                                                delay(650L)
                                                doubleTapHeart = false
                                            }
                                        }
                                    }
                                )
                            }
                    ) {
                        // Fit video above bottom nav bar using exact native aspect ratio (zero vertical stretching)
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = effectiveBottomPadding),
                            contentAlignment = Alignment.Center
                        ) {
                            val vw = if (isCurrent) playerState.videoWidth else 0
                            val vh = if (isCurrent) playerState.videoHeight else 0
                            val videoRatio = if (vw > 0 && vh > 0) {
                                (vw.toFloat() / vh.toFloat()).coerceIn(0.42f, 2.4f)
                            } else {
                                9f / 16f
                            }
                            val maxW = maxWidth.value.coerceAtLeast(1f)
                            val maxH = maxHeight.value.coerceAtLeast(1f)
                            val containerRatio = maxW / maxH
                            val (fitW, fitH) = if (hideForPip) {
                                maxW.dp to maxH.dp
                            } else if (containerRatio > videoRatio) {
                                (maxH * videoRatio).dp to maxH.dp
                            } else {
                                maxW.dp to (maxW / videoRatio).dp
                            }

                            Box(
                                modifier = Modifier
                                    .width(fitW)
                                    .height(fitH)
                                    .clip(RoundedCornerShape(if (hideForPip) 0.dp else 8.dp))
                                    .background(Color.Black)
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(item.thumbnailUrl)
                                        .size(720, 1280)
                                        .build(),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isCurrent) {
                                    val showVideo = playerState.hasFirstFrame &&
                                        playerState.currentVideo?.videoId == item.videoId
                                    val tvRef = remember(page, item.videoId) { mutableStateOf<TextureView?>(null) }
                                    AndroidView(
                                        factory = { ctx ->
                                            TextureView(ctx).also { tv ->
                                                tvRef.value = tv
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    LaunchedEffect(
                                        page,
                                        item.videoId,
                                        tvRef.value,
                                        playerState.currentVideo?.videoId,
                                        playerState.playerGeneration
                                    ) {
                                        val tv = tvRef.value
                                        val vid = item.videoId
                                        if (tv != null && vid != null && playerState.currentVideo?.videoId == vid) {
                                            vm.playerController.attachShortsTextureView(vid, tv)
                                        }
                                    }
                                    DisposableEffect(page, item.videoId) {
                                        onDispose {
                                            tvRef.value?.let { tv ->
                                                vm.playerController.detachShortsTextureView(tv)
                                            }
                                        }
                                    }
                                    if (!showVideo) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(item.thumbnailUrl)
                                                .size(720, 1280)
                                                .build(),
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }

                        if (!clearScreenMode && !hideForPip) {
                            // Subtle top & bottom gradient scrims
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(100.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                                        )
                                    )
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = effectiveBottomPadding)
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                        )
                                    )
                            )

                            if (currentFilter == ShortsFeedFilter.LIVE) {
                                // Official YouTube Live Vertical Stream Header (matching oy_live2.png)
                                val liveAuthor = ((if (isCurrent) details?.author else null) ?: item.author)
                                    ?.trim()?.takeIf { it.isNotBlank() } ?: "Live Creator"
                                val liveAvatar = details?.authorAvatarUrl
                                    ?: item.channelId?.let { vm.avatarRepo.getCachedByChannelId(it) }
                                val liveCid = details?.channelId ?: item.channelId ?: vm.avatarRepo.getResolvedChannelId(item)
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.42f))
                                            .clickable { onBack() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color.DarkGray)
                                            .clickable {
                                                if (!liveCid.isNullOrBlank()) onOpenChannel(liveCid, liveAuthor)
                                                else vm.resolveAndOpenChannel(item.videoId, liveAuthor, onOpenChannel)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!liveAvatar.isNullOrBlank()) {
                                            AsyncImage(
                                                model = liveAvatar,
                                                contentDescription = liveAuthor,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(liveAuthor.trimStart('@').firstOrNull()?.uppercase() ?: "L", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (liveAuthor.startsWith("@")) liveAuthor else "@${liveAuthor.replace(" ", "")}",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Box {
                                            Surface(
                                                color = if (isCurrent && (userPaused || showFilterDropdown)) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { showFilterDropdown = !showFilterDropdown }
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(
                                                        horizontal = if (isCurrent && (userPaused || showFilterDropdown)) 7.dp else 2.dp,
                                                        vertical = 2.dp
                                                    )
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(0xFFFF0033))
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = listOfNotNull("LIVE", details?.likeCount?.let { "👍 $it" }).joinToString("  •  "),
                                                        color = Color.White.copy(alpha = 0.92f),
                                                        fontSize = 11.5.sp,
                                                        fontWeight = if (userPaused) FontWeight.SemiBold else FontWeight.Normal,
                                                        maxLines = 1
                                                    )
                                                    Spacer(Modifier.width(2.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.KeyboardArrowDown,
                                                        contentDescription = "Choose Shorts feed",
                                                        tint = Color.White.copy(alpha = 0.92f),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (isCurrent && details != null && !details.channelId.isNullOrBlank()) {
                                        val isSub = details.isSubscribed
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = if (isSub) Color.White.copy(alpha = 0.22f) else Color.White,
                                            modifier = Modifier
                                                .padding(end = 4.dp)
                                                .clickable { vm.playerController.toggleSubscribe() }
                                        ) {
                                            Text(
                                                text = if (isSub) "Subscribed" else "Subscribe",
                                                color = if (isSub) Color.White else Color.Black,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = { showMoreSheet = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = Color.White)
                                    }
                                }
                            } else {
                            // Top Bar matching Official YouTube Shorts (oy_shorts_paused / oy_sub2)
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (showBackButton) {
                                    IconButton(onClick = onBack) {
                                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                                    }
                                }
                                val showPickerTrigger = isCurrent && (userPaused || showFilterDropdown || currentFilter != ShortsFeedFilter.ALL)
                                if (showPickerTrigger) {
                                    Box(modifier = Modifier.padding(start = if (showBackButton) 2.dp else 8.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { showFilterDropdown = !showFilterDropdown }
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = currentFilter.label,
                                                color = Color.White,
                                                fontSize = 21.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Choose Shorts feed",
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                if (isCurrent && userPaused) {
                                    IconButton(onClick = {
                                        isMuted = !isMuted
                                        vm.playerController.exoPlayer?.volume = if (isMuted) 0f else 1f
                                    }) {
                                        Icon(
                                            imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                            contentDescription = if (isMuted) "Unmute" else "Mute",
                                            tint = Color.White
                                        )
                                    }
                                }
                                IconButton(onClick = onOpenSearch) {
                                    Icon(Icons.Default.Search, contentDescription = "Search", tint = Color.White)
                                }
                                IconButton(onClick = { showMoreSheet = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = Color.White)
                                }
                            }
                            }
                            // Official Frosted Pill Dropdown Menu (matching oy_shorts_picker.png)
                            if (isCurrent && showFilterDropdown) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { showFilterDropdown = false }
                                ) {
                                    ShortsFrostedDropdownCard(
                                        currentFilter = currentFilter,
                                        onSelect = { targetFilter ->
                                            showFilterDropdown = false
                                            userPaused = false
                                            vm.selectShortsFilter(targetFilter)
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .statusBarsPadding()
                                            .padding(
                                                start = if (currentFilter == ShortsFeedFilter.LIVE) 56.dp else if (showBackButton) 52.dp else 14.dp,
                                                top = 56.dp
                                            )
                                    )
                                }
                            }
                        } else if (isCurrent && !hideForPip) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .statusBarsPadding()
                                    .padding(top = 10.dp, end = 12.dp)
                                    .clickable { clearScreenMode = false }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FullscreenExit,
                                        contentDescription = "Exit clear screen",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Show UI", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }

                        // Explicit Pause Play indicator
                        if (isCurrent && userPaused && !hideForPip) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(bottom = effectiveBottomPadding)
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        // Double-tap Heart Pop animation
                        AnimatedVisibility(
                            visible = isCurrent && doubleTapHeart && !hideForPip,
                            enter = scaleIn(initialScale = 0.5f, animationSpec = tween(160)) + fadeIn(tween(120)),
                            exit = scaleOut(targetScale = 1.25f, animationSpec = tween(200)) + fadeOut(tween(180)),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(bottom = effectiveBottomPadding)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                tint = Color(0xFFFF0033),
                                modifier = Modifier.size(86.dp)
                            )
                        }

                        // Live Chat Overlay vs Standard Shorts Rail & Creator Info
                        if (!clearScreenMode && !hideForPip) {
                        if (currentFilter == ShortsFeedFilter.LIVE) {
                            // Official YouTube Live Vertical Bottom Chat & Reaction Bar (matching oy_live2.png)
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = effectiveBottomPadding + 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val chatPreview = if (isCurrent) playerState.comments.take(4) else emptyList()
                                chatPreview.forEachIndexed { idx, c ->
                                    val rowAlpha = (0.55f + idx * 0.14f).coerceAtMost(0.95f)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(0.92f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.22f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!c.avatarUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = c.avatarUrl,
                                                    contentDescription = c.author,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text(
                                                    text = c.author.trimStart('@').firstOrNull()?.uppercase() ?: "U",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "${c.author}  ${c.message}",
                                            color = Color.White.copy(alpha = rowAlpha),
                                            fontSize = 13.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = (if (isCurrent) details?.title else null) ?: item.title,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        color = Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(22.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { if (isCurrent) showCommentsSheet = true }
                                    ) {
                                        Text(
                                            text = if (playerState.comments.isNotEmpty()) "Live chat (${playerState.comments.size})..." else "Chat...",
                                            color = Color.White.copy(alpha = 0.85f),
                                            fontSize = 13.5.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.16f))
                                            .clickable { onShareVideo(item) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(if (details?.likeStatus == 1) Color(0xFFFF0033) else Color.White.copy(alpha = 0.16f))
                                            .clickable { vm.playerController.toggleLike() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (details?.likeStatus == 1) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = "Like",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 10.dp, bottom = effectiveBottomPadding + 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ShortRailAction(
                                icon = Icons.Default.ThumbUp,
                                label = details?.likeCount ?: "Like",
                                active = details?.likeStatus == 1,
                                onClick = { vm.playerController.toggleLike() }
                            )
                            ShortRailAction(
                                icon = Icons.Default.ThumbDown,
                                label = details?.dislikeCount ?: "Dislike",
                                active = details?.likeStatus == 2,
                                onClick = { vm.playerController.toggleDislike() }
                            )
                            ShortRailAction(
                                icon = Icons.Default.Comment,
                                label = "${playerState.comments.size}".takeIf { isCurrent && playerState.comments.isNotEmpty() } ?: "Comments",
                                onClick = { if (isCurrent) showCommentsSheet = true }
                            )
                            ShortRailAction(
                                icon = Icons.Default.BookmarkBorder,
                                label = "Save",
                                onClick = { item.videoId?.let { vm.openPlaylistPicker(it) } }
                            )
                            ShortRailAction(
                                icon = Icons.Default.Share,
                                label = "Share",
                                onClick = { onShareVideo(item) }
                            )
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.DarkGray)
                                    .clickable {
                                        val cid = details?.channelId ?: item.channelId ?: vm.avatarRepo.getResolvedChannelId(item)
                                        if (!cid.isNullOrBlank()) {
                                            onOpenChannel(cid, details?.author ?: item.author)
                                        } else {
                                            vm.resolveAndOpenChannel(item.videoId, details?.author ?: item.author, onOpenChannel)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                val avatar = details?.authorAvatarUrl
                                if (!avatar.isNullOrBlank()) {
                                    AsyncImage(
                                        model = avatar,
                                        contentDescription = item.author,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Default.Person, contentDescription = null, tint = Color.White)
                                }
                            }
                        }

                        // Bottom-Left Creator Row + Subscribe button + Title (matching Official YouTube Shorts)
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth(0.78f)
                                .padding(start = 14.dp, bottom = effectiveBottomPadding + 18.dp)
                        ) {
                            val author = ((if (isCurrent) details?.author else null) ?: item.author)
                                ?.trim()
                                ?.takeIf { it.isNotBlank() }
                            if (author != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val creatorCid = details?.channelId ?: item.channelId ?: vm.avatarRepo.getResolvedChannelId(item)
                                    val creatorAvatar = details?.authorAvatarUrl
                                        ?: item.channelId?.let { vm.avatarRepo.getCachedByChannelId(it) }
                                    val openCreatorChannel: () -> Unit = {
                                        if (!creatorCid.isNullOrBlank()) {
                                            onOpenChannel(creatorCid, author)
                                        } else {
                                            vm.resolveAndOpenChannel(item.videoId, author, onOpenChannel)
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .clickable(onClick = openCreatorChannel)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(Color.DarkGray),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!creatorAvatar.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = creatorAvatar,
                                                    contentDescription = author,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text(
                                                    text = author.trimStart('@').firstOrNull()?.uppercase() ?: "C",
                                                    color = Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        val handle = if (author.startsWith("@")) author else "@${author.replace(" ", "")}"
                                        Text(
                                            text = handle,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isCurrent && details != null && !details.channelId.isNullOrBlank()) {
                                        val isSub = details.isSubscribed
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isSub) Color.White.copy(alpha = 0.22f) else Color.White,
                                            modifier = Modifier.clickable { vm.playerController.toggleSubscribe() }
                                        ) {
                                            Text(
                                                text = if (isSub) "Subscribed" else "Subscribe",
                                                color = if (isSub) Color.White else Color.Black,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            Text(
                                text = (if (isCurrent) details?.title else null) ?: item.title,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                lineHeight = 19.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        } // end else (non-LIVE rail & bottom-left)

                        if (isCurrent && !clearScreenMode && !hideForPip && playerState.durationMs > 0L) {
                            ShortsInteractiveProgressBar(
                                positionMs = playerState.positionMs,
                                durationMs = playerState.durationMs,
                                onSeek = { targetMs -> vm.playerController.seekTo(targetMs) },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = effectiveBottomPadding)
                            )
                        }
                        } // end !clearScreenMode
                    }
                }

                // Official Shorts 3-Dot More Options Sheet (matching oy_shorts_3dot)
                val activeShort = items.getOrNull(pagerState.currentPage)
                val activeDetails = playerState.details
                if (showMoreSheet && activeShort != null) {
                    ModalBottomSheet(onDismissRequest = { showMoreSheet = false }) {
                        Column(modifier = Modifier.padding(bottom = 34.dp)) {
                            ShortsMenuOptionRow(
                                icon = Icons.Default.Subject,
                                title = "Description",
                                onClick = {
                                    showMoreSheet = false
                                    showDescriptionSheet = true
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = if (clearScreenMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                title = if (clearScreenMode) "Show controls" else "Clear screen",
                                onClick = {
                                    clearScreenMode = !clearScreenMode
                                    showMoreSheet = false
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = Icons.Default.ClosedCaption,
                                title = "Captions",
                                trailingValue = playerState.selectedSubtitleLabel,
                                onClick = {
                                    showMoreSheet = false
                                    activeTrackSheet = "CAPTIONS"
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = Icons.Default.Audiotrack,
                                title = "Audio track",
                                trailingValue = playerState.selectedAudioLabel,
                                onClick = {
                                    showMoreSheet = false
                                    activeTrackSheet = "AUDIO"
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = Icons.Default.Settings,
                                title = "Quality",
                                trailingValue = playerState.selectedVideoLabel,
                                onClick = {
                                    showMoreSheet = false
                                    activeTrackSheet = "QUALITY"
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = Icons.Default.PlaylistAdd,
                                title = "Save to playlist",
                                onClick = {
                                    showMoreSheet = false
                                    activeShort.videoId?.let { vm.openPlaylistPicker(it) }
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = Icons.Default.Share,
                                title = "Share",
                                onClick = {
                                    showMoreSheet = false
                                    onShareVideo(activeShort)
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = Icons.Outlined.Block,
                                title = "Not interested",
                                onClick = {
                                    showMoreSheet = false
                                    vm.markNotInterested(activeShort)
                                    android.widget.Toast.makeText(context, "Short removed from feed", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            )
                            ShortsMenuOptionRow(
                                icon = Icons.Outlined.RemoveCircleOutline,
                                title = "Don't recommend this channel",
                                onClick = {
                                    showMoreSheet = false
                                    vm.dontRecommendChannel(activeShort)
                                    android.widget.Toast.makeText(context, "Channel hidden from Shorts", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }

                // Official Shorts Description Sheet (matching oy_shorts_desc)
                if (showDescriptionSheet && activeShort != null) {
                    ModalBottomSheet(onDismissRequest = { showDescriptionSheet = false }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 28.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = activeDetails?.title?.takeIf { it.isNotBlank() } ?: activeShort.title,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { showDescriptionSheet = false },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Close description")
                                }
                            }

                            val descAuthor = activeDetails?.author?.takeIf { it.isNotBlank() } ?: activeShort.author
                            val descAvatar = activeDetails?.authorAvatarUrl
                                ?: activeShort.channelId?.let { vm.avatarRepo.getCachedByChannelId(it) }
                            val descCid = activeDetails?.channelId ?: activeShort.channelId ?: vm.avatarRepo.getResolvedChannelId(activeShort)
                            if (!descAuthor.isNullOrBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable {
                                        showDescriptionSheet = false
                                        if (!descCid.isNullOrBlank()) {
                                            onOpenChannel(descCid, descAuthor)
                                        } else {
                                            vm.resolveAndOpenChannel(activeShort.videoId, descAuthor, onOpenChannel)
                                        }
                                    }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!descAvatar.isNullOrBlank()) {
                                            AsyncImage(
                                                model = descAvatar,
                                                contentDescription = descAuthor,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = descAuthor.trimStart('@').firstOrNull()?.uppercase() ?: "C",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = descAuthor,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            val cleanViews = activeDetails?.viewCount
                                ?.replace(Regex("\\s*views?$", RegexOption.IGNORE_CASE), "")
                                ?.trim()
                                ?.takeIf { it.isNotBlank() } ?: "—"
                            val cleanDate = activeDetails?.publishedDate
                                ?.replace(Regex("^(Published|Streamed|Premiered)\\s+(on\\s+)?", RegexOption.IGNORE_CASE), "")
                                ?.trim()
                                ?.takeIf { it.isNotBlank() } ?: "Recent"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ShortsDescStatColumn(
                                    value = activeDetails?.likeCount?.takeIf { it.isNotBlank() } ?: "—",
                                    label = "Likes",
                                    modifier = Modifier.weight(1f)
                                )
                                ShortsDescStatColumn(
                                    value = cleanViews,
                                    label = "Views",
                                    modifier = Modifier.weight(1f)
                                )
                                ShortsDescStatColumn(
                                    value = cleanDate,
                                    label = "Uploaded",
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(Modifier.height(14.dp))
                            Divider()
                            Spacer(Modifier.height(12.dp))
                            val descBody = activeDetails?.description?.takeIf { it.isNotBlank() }
                                ?: activeShort.subtitle.takeIf { it.isNotBlank() }
                                ?: "No description available for this Short."
                            Text(
                                text = descBody,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Captions / Audio / Quality picker sheet triggered from Shorts 3 dots
                if (activeTrackSheet != null) {
                    ModalBottomSheet(onDismissRequest = { activeTrackSheet = null }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 24.dp)
                        ) {
                            when (activeTrackSheet) {
                                "QUALITY" -> {
                                    Text(
                                        "Quality",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                    ListItem(
                                        headlineContent = { Text("Auto (Recommended)") },
                                        trailingContent = {
                                            if (playerState.selectedVideoLabel.startsWith("Auto")) {
                                                Icon(Icons.Default.Check, contentDescription = null)
                                            }
                                        },
                                        modifier = Modifier.clickable {
                                            vm.playerController.selectVideoTrack(null)
                                            activeTrackSheet = null
                                        }
                                    )
                                    playerState.videoTracks.forEach { tr ->
                                        ListItem(
                                            headlineContent = { Text(tr.label) },
                                            trailingContent = {
                                                if (playerState.selectedVideoLabel == tr.label) {
                                                    Icon(Icons.Default.Check, contentDescription = null)
                                                }
                                            },
                                            modifier = Modifier.clickable {
                                                vm.playerController.selectVideoTrack(tr)
                                                activeTrackSheet = null
                                            }
                                        )
                                    }
                                }
                                "AUDIO" -> {
                                    Text(
                                        "Audio track",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                    if (playerState.audioTracks.isEmpty()) {
                                        Text(
                                            "Original audio",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    } else {
                                        playerState.audioTracks.forEach { aud ->
                                            ListItem(
                                                headlineContent = { Text(aud.label) },
                                                trailingContent = {
                                                    if (playerState.selectedAudioLabel == aud.label) {
                                                        Icon(Icons.Default.Check, contentDescription = null)
                                                    }
                                                },
                                                modifier = Modifier.clickable {
                                                    vm.playerController.selectAudioTrack(aud)
                                                    activeTrackSheet = null
                                                }
                                            )
                                        }
                                    }
                                }
                                "CAPTIONS" -> {
                                    Text(
                                        "Captions",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                    ListItem(
                                        headlineContent = { Text("Off") },
                                        trailingContent = {
                                            if (playerState.selectedSubtitleLabel == "Off") {
                                                Icon(Icons.Default.Check, contentDescription = null)
                                            }
                                        },
                                        modifier = Modifier.clickable {
                                            vm.playerController.selectSubtitleTrack(null)
                                            activeTrackSheet = null
                                        }
                                    )
                                    playerState.subtitleTracks.forEach { sub ->
                                        ListItem(
                                            headlineContent = { Text(sub.label) },
                                            trailingContent = {
                                                if (playerState.selectedSubtitleLabel == sub.label) {
                                                    Icon(Icons.Default.Check, contentDescription = null)
                                                }
                                            },
                                            modifier = Modifier.clickable {
                                                vm.playerController.selectSubtitleTrack(sub)
                                                activeTrackSheet = null
                                            }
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

    if (showCommentsSheet) {
        ModalBottomSheet(onDismissRequest = { showCommentsSheet = false }) {
            YouTubeCommentsSheetContent(
                vm = vm,
                includeTimestampChip = false,
                onDismiss = { showCommentsSheet = false },
                emptyText = "No comments available for this Short.",
                modifier = Modifier.height(500.dp)
            )
        }
    }
}

@Composable
private fun ShortsInteractiveProgressBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableStateOf(0f) }
    val latestDuration by androidx.compose.runtime.rememberUpdatedState(durationMs.coerceAtLeast(1L))
    val baseFraction = (positionMs.toFloat() / latestDuration.toFloat()).coerceIn(0f, 1f)
    val displayFraction = if (isScrubbing) scrubFraction else baseFraction
    val barHeight by animateDpAsState(
        targetValue = if (isScrubbing) 6.dp else 2.5.dp,
        animationSpec = tween(120),
        label = "shortBarH"
    )
    val displayMs = (displayFraction * latestDuration).toLong().coerceIn(0L, latestDuration)

    fun fmtShortTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return "$m:${s.toString().padStart(2, '0')}"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Shorts progress ${fmtShortTime(displayMs)} of ${fmtShortTime(latestDuration)}"
            }
    ) {
        if (isScrubbing) {
            Surface(
                color = Color(0xDD111111),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-36).dp)
            ) {
                Text(
                    text = "${fmtShortTime(displayMs)} / ${fmtShortTime(latestDuration)}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(latestDuration) {
                    var lastLiveSeekAt = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        isScrubbing = true
                        scrubFraction = (down.position.x / w).coerceIn(0f, 1f)
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                val target = (scrubFraction * latestDuration).toLong().coerceIn(0L, latestDuration)
                                onSeek(target)
                                isScrubbing = false
                                change.consume()
                                break
                            }
                            scrubFraction = (change.position.x / w).coerceIn(0f, 1f)
                            change.consume()
                            val now = android.os.SystemClock.uptimeMillis()
                            if (now - lastLiveSeekAt >= 90L) {
                                lastLiveSeekAt = now
                                val target = (scrubFraction * latestDuration).toLong().coerceIn(0L, latestDuration)
                                onSeek(target)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.BottomStart
        ) {
            val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .background(Color.White.copy(alpha = 0.28f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(displayFraction)
                        .height(barHeight)
                        .background(Color(0xFFFF0033))
                )
            }
            if (isScrubbing) {
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = ((displayFraction * trackWidthPx) - 20f).roundToInt()
                                    .coerceIn(0, (trackWidthPx - 40f).roundToInt().coerceAtLeast(0)),
                                y = -8
                            )
                        }
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF0033))
                )
            }
        }
    }
}

@Composable
private fun ShortsMenuOptionRow(
    icon: ImageVector,
    title: String,
    trailingValue: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(18.dp))
        Text(
            text = title,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!trailingValue.isNullOrBlank()) {
            Text(
                text = trailingValue,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ShortsDescStatColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ShortRailAction(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.28f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color(0xFF3EA6FF) else Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ShortsTrendsDiscoveryView(
    vm: UTubeViewModel,
    sections: List<ShortsTrendsSection>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenShort: (List<VideoCardItem>, Int) -> Unit,
    onShortMoreClick: (VideoCardItem) -> Unit
) {
    LaunchedEffect(Unit) {
        if (sections.isEmpty() && !isLoading) {
            vm.selectShortsFilter(ShortsFeedFilter.TRENDING)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Official YouTube Trends Header Bar (matching oy_trends2.png)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back to Shorts",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.width(4.dp))
            ShortsNavIcon(filled = true, tint = Color(0xFFFF0033), size = 24.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Shorts",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenSearch) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            IconButton(onClick = { vm.selectShortsFilter(ShortsFeedFilter.TRENDING) }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        if (isLoading && sections.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (sections.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Unable to load Trends right now",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.selectShortsFilter(ShortsFeedFilter.TRENDING) }) {
                        Text("Reload Trends")
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            val secCount by androidx.compose.runtime.rememberUpdatedState(sections.size)
            val nearEnd by remember {
                derivedStateOf {
                    val total = listState.layoutInfo.totalItemsCount
                    val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    secCount > 0 && total > 0 && last >= total - 2
                }
            }
            LaunchedEffect(nearEnd) {
                if (nearEnd) vm.loadMoreShortsTrends()
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                sections.forEachIndexed { secIdx, sec ->
                    item(key = "tr_sec_$secIdx") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 8.dp)
                        ) {
                            if (sec.isHero) {
                                Text(
                                    text = sec.title,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (sec.shorts.isNotEmpty()) onOpenShort(sec.shorts, 0)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        sec.coverUrl?.let { url ->
                                            AsyncImage(
                                                model = url,
                                                contentDescription = sec.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = sec.title,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onBackground,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Icon(
                                                imageVector = Icons.Default.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onBackground,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        if (!sec.subtitle.isNullOrBlank()) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.Whatshot,
                                                    contentDescription = null,
                                                    tint = Color(0xFFFF0033),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = sec.subtitle,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            sec.shorts.firstOrNull()?.videoId?.let { vm.openPlaylistPicker(it) }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.BookmarkBorder,
                                            contentDescription = "Save sound",
                                            tint = MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                }
                            }

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(
                                    items = sec.shorts,
                                    key = { idx, item -> "tr_${secIdx}_${idx}_${item.videoId ?: item.id}" }
                                ) { sIdx, shortItem ->
                                    Box(
                                        modifier = Modifier
                                            .width(126.dp)
                                            .aspectRatio(9f / 16f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { onOpenShort(sec.shorts, sIdx) }
                                    ) {
                                        AsyncImage(
                                            model = shortItem.thumbnailUrl,
                                            contentDescription = shortItem.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .fillMaxWidth()
                                                .height(44.dp)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent)
                                                    )
                                                )
                                        )
                                        IconButton(
                                            onClick = { onShortMoreClick(shortItem) },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "More",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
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
    }
}

@Composable
private fun ShortsFrostedDropdownCard(
    currentFilter: ShortsFeedFilter,
    onSelect: (ShortsFeedFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xEB181818),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 12.dp,
        modifier = modifier
            .width(204.dp)
            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            if (currentFilter != ShortsFeedFilter.ALL) {
                ShortsDropdownItemRow(
                    label = "Shorts",
                    selected = false,
                    icon = { ShortsNavIcon(filled = false, tint = Color.White, size = 20.dp) },
                    onClick = { onSelect(ShortsFeedFilter.ALL) }
                )
            }
            ShortsDropdownItemRow(
                label = "Subscriptions",
                selected = currentFilter == ShortsFeedFilter.SUBSCRIPTIONS,
                icon = {
                    Icon(Icons.Default.Subscriptions, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                },
                onClick = { onSelect(ShortsFeedFilter.SUBSCRIPTIONS) }
            )
            ShortsDropdownItemRow(
                label = "Live",
                selected = currentFilter == ShortsFeedFilter.LIVE,
                icon = {
                    Icon(Icons.Default.Sensors, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                },
                onClick = { onSelect(ShortsFeedFilter.LIVE) }
            )
            ShortsDropdownItemRow(
                label = "Trends",
                selected = currentFilter == ShortsFeedFilter.TRENDING,
                icon = {
                    Icon(Icons.Default.Whatshot, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                },
                onClick = { onSelect(ShortsFeedFilter.TRENDING) }
            )
        }
    }
}

@Composable
private fun ShortsDropdownItemRow(
    label: String,
    selected: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 15.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
