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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.FeedShelf
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.CompactVideoRow
import com.utube.mobile.ui.components.ShortsNavIcon
import com.utube.mobile.ui.components.YouTubePullToRefreshBox
import com.utube.mobile.ui.theme.YouTubePalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    vm: UTubeViewModel,
    onBack: () -> Unit,
    onPlayVideo: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    val state by vm.library.collectAsState()
    val prefs by vm.prefs.state.collectAsState()
    val dark = when (prefs.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }
    val pillBg = if (dark) YouTubePalette.DarkPill else YouTubePalette.LightPill
    val selectedBg = if (dark) Color.White else Color(0xFF0F0F0F)
    val selectedText = if (dark) Color(0xFF0F0F0F) else Color.White

    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        vm.loadLibrary(force = true)
    }

    val filteredAll = remember(state.history, query, selectedFilter) {
        val q = query.trim().lowercase()
        state.history.filter { item ->
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.author?.lowercase()?.contains(q) == true
            val matchesFilter = when (selectedFilter) {
                "Videos" -> !item.isShorts
                "Shorts" -> item.isShorts
                "Live" -> item.isLive
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    val allShortsQueue = remember(filteredAll) { filteredAll.filter { it.isShorts } }
    val filteredSections = remember(state.historySections, filteredAll, query, selectedFilter) {
        val q = query.trim().lowercase()
        val base = state.historySections.ifEmpty {
            if (filteredAll.isNotEmpty()) listOf(FeedShelf("Today", filteredAll, null)) else emptyList()
        }
        base.mapNotNull { sec ->
            val secItems = sec.items.filter { item ->
                val matchesQuery = q.isEmpty() ||
                    item.title.lowercase().contains(q) ||
                    item.author?.lowercase()?.contains(q) == true
                val matchesFilter = when (selectedFilter) {
                    "Videos" -> !item.isShorts
                    "Shorts" -> item.isShorts
                    "Live" -> item.isLive
                    else -> true
                }
                matchesQuery && matchesFilter
            }
            if (secItems.isEmpty()) null else sec.copy(items = secItems)
        }
    }

    val latestItems by rememberUpdatedState(filteredAll)
    val nearEnd by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            latestItems.isNotEmpty() && total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd) vm.loadMoreHistory()
    }

    if (confirmClear) {
        var clearRemoteAccount by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear watch history?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("This clears GS Tube's local watch cache on this device. Your Google/YouTube account watch history stays intact unless you check below.")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { clearRemoteAccount = !clearRemoteAccount }
                    ) {
                        Checkbox(
                            checked = clearRemoteAccount,
                            onCheckedChange = { clearRemoteAccount = it }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Also permanently delete synced YouTube account history",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val wipeRemote = clearRemoteAccount
                    confirmClear = false
                    vm.clearAllWatchHistory(clearRemoteAccount = wipeRemote, clearSearch = false)
                }) {
                    Text(if (clearRemoteAccount) "Clear Everywhere" else "Clear Local Cache", color = YouTubePalette.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Official YouTube History Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "History",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Refresh watch history") },
                        onClick = {
                            menuExpanded = false
                            vm.loadLibrary(force = true, refreshing = true)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Clear all watch history") },
                        onClick = {
                            menuExpanded = false
                            confirmClear = true
                        }
                    )
                }
            }
        }

        // "Search watch history" pill matching Official YouTube
        Surface(
            color = pillBg,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .height(44.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search watch history",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Filter Chips row: All | Videos | Shorts | Live
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(listOf("All", "Videos", "Shorts", "Live")) { _, chip ->
                val isSelected = selectedFilter == chip
                Surface(
                    color = if (isSelected) selectedBg else pillBg,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .clickable { selectedFilter = chip }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = chip,
                            fontSize = 13.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) selectedText else MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        YouTubePullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { vm.loadLibrary(force = true, refreshing = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            if (state.isLoading && state.history.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (filteredAll.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (query.isNotBlank()) "No matching watch history" else "No watch history yet",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    filteredSections.forEachIndexed { secIdx, section ->
                        val secTitle = section.title.ifBlank { "History" }
                        val secShorts = section.items.filter { it.isShorts }
                        val secVideos = if (selectedFilter == "Shorts") emptyList() else section.items.filterNot { it.isShorts }

                        item(key = "sec_hdr_${secIdx}_$secTitle") {
                            Text(
                                text = secTitle,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }

                        // Horizontal Shorts Watch History Strip for each day section (Official YouTube style)
                        if (secShorts.isNotEmpty()) {
                            item(key = "sec_shorts_${secIdx}_$secTitle") {
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                    ) {
                                        ShortsNavIcon(filled = true, tint = YouTubePalette.Red, size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Shorts",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        itemsIndexed(secShorts, key = { _, s -> "hs_${secIdx}_${s.id}" }) { _, shortItem ->
                                            val globalIdx = allShortsQueue.indexOfFirst { it.videoId == shortItem.videoId }.coerceAtLeast(0)
                                            Box(
                                                modifier = Modifier
                                                    .width(126.dp)
                                                    .height(206.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                                    .clickable { vm.openShortsViewer(allShortsQueue.ifEmpty { secShorts }, globalIdx) }
                                            ) {
                                                AsyncImage(
                                                    model = shortItem.thumbnailUrl,
                                                    contentDescription = shortItem.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .fillMaxWidth()
                                                        .height(92.dp)
                                                        .background(
                                                            Brush.verticalGradient(
                                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                                            )
                                                        )
                                                )
                                                IconButton(
                                                    onClick = { vm.openVideoOptions(shortItem) },
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.MoreVert,
                                                        contentDescription = "More actions",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Column(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(8.dp)
                                                ) {
                                                    Text(
                                                        text = shortItem.title,
                                                        color = Color.White,
                                                        fontSize = 12.5.sp,
                                                        lineHeight = 16.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    shortItem.subtitle.takeIf { it.isNotBlank() }?.let { sub ->
                                                        Text(
                                                            text = sub,
                                                            color = Color.White.copy(alpha = 0.82f),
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

                        if (secVideos.isNotEmpty()) {
                            itemsIndexed(secVideos, key = { _, it -> "hv_${secIdx}_${it.id}" }) { idx, item ->
                                CompactVideoRow(
                                    item = item,
                                    onClick = { onPlayVideo(item, secVideos.drop(idx)) },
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
