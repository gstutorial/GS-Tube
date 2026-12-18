package com.utube.mobile.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.ChannelSearchCard
import com.utube.mobile.ui.components.ShortsNavIcon
import com.utube.mobile.ui.components.ThumbnailWatchProgressBar
import com.utube.mobile.ui.theme.YouTubePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    vm: UTubeViewModel,
    onBack: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onPlayVideo: (VideoCardItem, List<VideoCardItem>) -> Unit,
    onShareVideo: (VideoCardItem) -> Unit,
    onOpenPlaylist: (VideoCardItem) -> Unit = { vm.playPlaylistItem(it) }
) {
    val state by vm.search.collectAsState()
    val prefsState by vm.prefs.state.collectAsState()
    val subsState by vm.subscriptions.collectAsState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    var showFilters by remember { mutableStateOf(false) }
    var selectedTypeChip by remember { mutableStateOf("All") }

    val submitSearch: (String) -> Unit = { q ->
        keyboardController?.hide()
        focusManager.clearFocus()
        vm.executeSearch(q)
    }

    LaunchedEffect(Unit) {
        if (!state.hasSearched) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val dark = when (prefsState.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }
    val pillBg = if (dark) YouTubePalette.DarkPill else YouTubePalette.LightPill
    val selectedChipBg = if (dark) Color.White else Color(0xFF0F0F0F)
    val selectedChipText = if (dark) Color(0xFF0F0F0F) else Color.White

    LaunchedEffect(state.query, state.hasSearched) {
        if (!state.hasSearched) selectedTypeChip = "All"
    }

    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.results.isNotEmpty() && last >= state.results.size - 4
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd) vm.loadMoreSearch()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sleek Official YouTube-style Pill Search Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }

            Surface(
                color = pillBg,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 16.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = "Search GS Tube",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 15.5.sp
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = { vm.onSearchQueryChanged(it) },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 15.5.sp
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submitSearch(state.query) }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { vm.onSearchQueryChanged("") },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            IconButton(onClick = { showFilters = true }) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Filters",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                !state.hasSearched || (state.query.isNotEmpty() && state.suggestions.isNotEmpty() && state.results.isEmpty()) -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (state.suggestions.isNotEmpty()) {
                            items(state.suggestions) { suggestion ->
                                SearchSuggestionRow(
                                    icon = Icons.Default.Search,
                                    text = suggestion,
                                    onClick = { submitSearch(suggestion) },
                                    onInsert = { vm.onSearchQueryChanged(suggestion) }
                                )
                            }
                        } else if (prefsState.searchHistory.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Recent searches",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = { vm.prefs.clearSearchHistory() }) {
                                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Clear", fontSize = 12.sp)
                                    }
                                }
                            }
                            items(prefsState.searchHistory) { historyItem ->
                                SearchSuggestionRow(
                                    icon = Icons.Default.History,
                                    text = historyItem,
                                    onClick = { submitSearch(historyItem) },
                                    onInsert = { vm.onSearchQueryChanged(historyItem) }
                                )
                            }
                        }
                    }
                }
                state.results.isEmpty() -> {
                    Text(
                        text = state.error ?: "No results found",
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val allShorts = remember(state.results) { state.results.filter { it.isShorts } }
                    val nonShorts = remember(state.results) { state.results.filterNot { it.isShorts } }
                    val channelsOnly = remember(nonShorts) { nonShorts.filter { it.isChannel } }
                    val videosOnly = remember(nonShorts) { nonShorts.filterNot { it.isChannel } }
                    val videoQueueAll = remember(videosOnly) { videosOnly.filter { !it.videoId.isNullOrBlank() } }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Official YouTube Search horizontal filter chips row
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val chips = listOf("All", "Shorts", "Videos", "Channels", "Today", "Most viewed")
                            items(chips) { chip ->
                                val isSel = when (chip) {
                                    "Today" -> state.filterOptions == SearchOptions.UPLOAD_DATE_TODAY
                                    "Most viewed" -> state.filterOptions == SearchOptions.SORT_BY_VIEW_COUNT
                                    else -> selectedTypeChip == chip && state.filterOptions == 0
                                }
                                Surface(
                                    color = if (isSel) selectedChipBg else pillBg,
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clickable {
                                            when (chip) {
                                                "Today" -> {
                                                    selectedTypeChip = "All"
                                                    vm.executeSearch(state.query, SearchOptions.UPLOAD_DATE_TODAY)
                                                }
                                                "Most viewed" -> {
                                                    selectedTypeChip = "All"
                                                    vm.executeSearch(state.query, SearchOptions.SORT_BY_VIEW_COUNT)
                                                }
                                                else -> {
                                                    selectedTypeChip = chip
                                                    if (state.filterOptions != 0) {
                                                        vm.executeSearch(state.query, 0)
                                                    }
                                                }
                                            }
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 13.dp)
                                    ) {
                                        Text(
                                            text = chip,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isSel) selectedChipText else MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                }
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                            when (selectedTypeChip) {
                                "Shorts" -> {
                                    if (allShorts.isEmpty()) {
                                        item(key = "no_shorts_search") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(48.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "No Shorts matched \"${state.query}\"",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    } else {
                                        val rows = allShorts.chunked(3)
                                        itemsIndexed(rows, key = { rIdx, _ -> "ss_row_$rIdx" }) { rIdx, row ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                row.forEachIndexed { cIdx, sItem ->
                                                    val flatIdx = rIdx * 3 + cIdx
                                                    SearchShortPortraitCard(
                                                        item = sItem,
                                                        onClick = { vm.openShortsViewer(allShorts, flatIdx) },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                    }
                                }
                                "Channels" -> {
                                    if (channelsOnly.isEmpty()) {
                                        item(key = "no_ch_search") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(48.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "No channels matched \"${state.query}\"",
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    } else {
                                        items(channelsOnly, key = { it.id }) { chItem ->
                                            SearchChannelRowItem(
                                                item = chItem,
                                                vm = vm,
                                                subsChannels = subsState.channels,
                                                context = context,
                                                scope = scope,
                                                onOpenChannel = onOpenChannel
                                            )
                                        }
                                    }
                                }
                                "Videos" -> {
                                    itemsIndexed(videosOnly, key = { _, item -> item.id }) { idx, item ->
                                        SearchResultVideoCard(
                                            item = item,
                                            avatarRepo = vm.avatarRepo,
                                            onClick = {
                                                if (item.isPlaylist || (item.videoId.isNullOrBlank() && !item.playlistId.isNullOrBlank())) {
                                                    onOpenPlaylist(item)
                                                } else {
                                                    onPlayVideo(item, videosOnly.drop(idx))
                                                }
                                            },
                                            onChannelClick = { cid -> onOpenChannel(cid, item.author) },
                                            onMoreClick = { vm.openVideoOptions(item) }
                                        )
                                    }
                                }
                                else -> {
                                    // "All": Channels + top video results + Official horizontal Shorts strip + remaining videos
                                    val leading = nonShorts.take(2)
                                    val trailing = nonShorts.drop(2)

                                    itemsIndexed(leading, key = { _, it -> "lead_${it.id}" }) { _, item ->
                                        if (item.isChannel) {
                                            SearchChannelRowItem(
                                                item = item,
                                                vm = vm,
                                                subsChannels = subsState.channels,
                                                context = context,
                                                scope = scope,
                                                onOpenChannel = onOpenChannel
                                            )
                                        } else {
                                            val vIdx = videoQueueAll.indexOfFirst { it.videoId == item.videoId }.coerceAtLeast(0)
                                            SearchResultVideoCard(
                                                item = item,
                                                avatarRepo = vm.avatarRepo,
                                                onClick = {
                                                    if (item.isPlaylist || (item.videoId.isNullOrBlank() && !item.playlistId.isNullOrBlank())) {
                                                        onOpenPlaylist(item)
                                                    } else {
                                                        onPlayVideo(item, videoQueueAll.drop(vIdx))
                                                    }
                                                },
                                                onChannelClick = { cid -> onOpenChannel(cid, item.author) },
                                                onMoreClick = { vm.openVideoOptions(item) }
                                            )
                                        }
                                    }

                                    if (allShorts.isNotEmpty()) {
                                        item(key = "search_shorts_shelf") {
                                            Column(modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                                ) {
                                                    ShortsNavIcon(filled = true, tint = YouTubePalette.Red, size = 20.dp)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = "Shorts",
                                                        fontSize = 18.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onBackground
                                                    )
                                                }
                                                LazyRow(
                                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    itemsIndexed(allShorts, key = { _, s -> "ss_${s.id}" }) { sIdx, sItem ->
                                                        SearchShortPortraitCard(
                                                            item = sItem,
                                                            onClick = { vm.openShortsViewer(allShorts, sIdx) },
                                                            modifier = Modifier.width(142.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    itemsIndexed(trailing, key = { _, it -> "trail_${it.id}" }) { _, item ->
                                        if (item.isChannel) {
                                            SearchChannelRowItem(
                                                item = item,
                                                vm = vm,
                                                subsChannels = subsState.channels,
                                                context = context,
                                                scope = scope,
                                                onOpenChannel = onOpenChannel
                                            )
                                        } else {
                                            val vIdx = videoQueueAll.indexOfFirst { it.videoId == item.videoId }.coerceAtLeast(0)
                                            SearchResultVideoCard(
                                                item = item,
                                                avatarRepo = vm.avatarRepo,
                                                onClick = {
                                                    if (item.isPlaylist || (item.videoId.isNullOrBlank() && !item.playlistId.isNullOrBlank())) {
                                                        onOpenPlaylist(item)
                                                    } else {
                                                        onPlayVideo(item, videoQueueAll.drop(vIdx))
                                                    }
                                                },
                                                onChannelClick = { cid -> onOpenChannel(cid, item.author) },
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
    }

    if (showFilters) {
        SearchFilterDialog(
            currentOptions = state.filterOptions,
            onDismiss = { showFilters = false },
            onApply = { opts ->
                showFilters = false
                if (state.query.isNotBlank()) {
                    vm.executeSearch(state.query, opts)
                }
            }
        )
    }
}

@Composable
private fun SearchChannelRowItem(
    item: VideoCardItem,
    vm: UTubeViewModel,
    subsChannels: List<VideoCardItem>,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    onOpenChannel: (String, String?) -> Unit
) {
    val cid = item.channelId
    var isSub by remember(cid, subsChannels) {
        mutableStateOf(
            cid != null && (
                subsChannels.any { it.channelId == cid } ||
                    com.utube.mobile.notifications.UploadNotificationManager.isLocallySubscribed(context, cid)
                )
        )
    }
    ChannelSearchCard(
        item = item,
        avatarRepo = vm.avatarRepo,
        isSubscribed = isSub,
        onClick = { if (!cid.isNullOrBlank()) onOpenChannel(cid, item.title) },
        onToggleSubscribe = {
            if (!cid.isNullOrBlank()) {
                val next = !isSub
                isSub = next
                com.utube.mobile.notifications.UploadNotificationManager.setChannelSubscribed(
                    context = context,
                    channelId = cid,
                    title = item.title,
                    subscribed = next,
                    avatarUrl = item.thumbnailUrl ?: vm.avatarRepo.getCached(item)
                )
                scope.launch(Dispatchers.IO) {
                    vm.repository.setSubscribe(cid, next)
                    if (next) {
                        com.utube.mobile.notifications.UploadNotificationManager.seedChannelExistingVideos(context, cid)
                    }
                    vm.loadSubscriptions(force = true)
                }
            }
        }
    )
}

@Composable
private fun SearchShortPortraitCard(
    item: VideoCardItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(235.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = item.thumbnailUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(84.dp)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            item.subtitle.takeIf { it.isNotBlank() }?.let { sub ->
                Text(
                    text = sub,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SearchResultVideoCard(
    item: VideoCardItem,
    avatarRepo: com.utube.mobile.engine.ChannelAvatarRepository,
    onClick: () -> Unit,
    onChannelClick: (String) -> Unit,
    onMoreClick: () -> Unit
) {
    val avatarMap by avatarRepo.avatars.collectAsState()
    val infoMap by avatarRepo.channelInfo.collectAsState()
    val key = avatarRepo.keyFor(item)
    val avatarUrl = remember(key, avatarMap) { avatarRepo.getCached(item) }
    val resolvedMeta = remember(item.videoId, infoMap) { item.videoId?.let { infoMap["v:$it"] } }
    val cid = item.channelId?.takeIf { it.isNotBlank() } ?: resolvedMeta?.channelId

    LaunchedEffect(item.id) { avatarRepo.requestAvatar(item) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(bottom = 16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val badgeText = when {
                item.isLive -> "LIVE"
                !item.durationText.isNullOrBlank() -> item.durationText
                else -> null
            }
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (item.isLive) YouTubePalette.Red else Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            ThumbnailWatchProgressBar(item = item, modifier = Modifier.align(Alignment.BottomStart))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(enabled = !cid.isNullOrBlank()) { cid?.let(onChannelClick) },
                contentAlignment = Alignment.Center
            ) {
                if (!avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = item.author,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = (item.author ?: resolvedMeta?.author ?: item.title).firstOrNull()?.uppercase() ?: "Y",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                val chName = item.author?.takeIf { it.isNotBlank() } ?: resolvedMeta?.author
                val metaText = listOfNotNull(chName, item.subtitle.takeIf { it.isNotBlank() && it != chName })
                    .joinToString(" · ")
                if (metaText.isNotBlank()) {
                    Text(
                        text = metaText,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onMoreClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchSuggestionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    onClick: () -> Unit,
    onInsert: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(18.dp))
        Text(
            text = text,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onInsert, modifier = Modifier.size(38.dp)) {
            Icon(
                imageVector = Icons.Default.NorthWest,
                contentDescription = "Insert query",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchFilterDialog(
    currentOptions: Int,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit
) {
    var selectedSort by remember { mutableStateOf(currentOptions) }
    val options = listOf(
        0 to "Relevance",
        SearchOptions.UPLOAD_DATE_TODAY to "Today",
        SearchOptions.UPLOAD_DATE_THIS_WEEK to "This Week",
        SearchOptions.UPLOAD_DATE_THIS_MONTH to "This Month",
        SearchOptions.FEATURE_4K to "4K / Ultra HD",
        SearchOptions.FEATURE_LIVE to "Live Now",
        SearchOptions.SORT_BY_RATING to "Top Rated",
        SearchOptions.SORT_BY_VIEW_COUNT to "Most Viewed"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search Filters", fontWeight = FontWeight.Bold) },
        text = {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(options) { (flag, label) ->
                    FilterChip(
                        selected = selectedSort == flag,
                        onClick = { selectedSort = flag },
                        label = { Text(label) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(selectedSort) }) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
