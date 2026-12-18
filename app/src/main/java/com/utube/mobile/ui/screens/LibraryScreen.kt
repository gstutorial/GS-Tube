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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.CompactVideoRow
import com.utube.mobile.ui.components.ShortsNavIcon
import com.utube.mobile.ui.components.ThumbnailWatchProgressBar
import com.utube.mobile.ui.components.YouTubePullToRefreshBox
import com.utube.mobile.ui.theme.YouTubePalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    vm: UTubeViewModel,
    onOpenSettings: () -> Unit,
    onOpenSignIn: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onPlayVideo: (VideoCardItem, List<VideoCardItem>) -> Unit,
    onOpenPlaylistScreen: () -> Unit = {}
) {
    val state by vm.library.collectAsState()
    val signInState by vm.signIn.collectAsState()
    val playerState by vm.playerController.state.collectAsState()
    val prefs by vm.prefs.state.collectAsState()
    val unreadCount by vm.unreadNotifications.collectAsState()
    var libraryFilter by remember { mutableStateOf("All") }
    var expandedPlaylistKey by remember { mutableStateOf<String?>(null) }

    val dark = when (prefs.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }
    val pillBg = if (dark) YouTubePalette.DarkPill else YouTubePalette.LightPill
    val primaryPillBg = if (dark) Color.White else Color(0xFF0F0F0F)
    val primaryPillText = if (dark) Color(0xFF0F0F0F) else Color.White

    LaunchedEffect(playerState.currentVideo?.videoId) {
        vm.loadLibrary(force = true)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Official YouTube-style "You" top bar: Accounts pill on left + Bell, Search, Settings on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = pillBg,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.clickable { onOpenSignIn() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Accounts",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Box(contentAlignment = Alignment.Center) {
                IconButton(onClick = onOpenNotifications) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Notifications",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                if (unreadCount > 0) {
                    val badge = if (unreadCount > 9) "9+" else unreadCount.toString()
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-4).dp, y = 7.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(YouTubePalette.Red)
                            .padding(horizontal = 4.dp, vertical = 0.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(badge, color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            IconButton(onClick = onOpenSearch) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }

            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        YouTubePullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { vm.loadLibrary(force = true, refreshing = true) },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 90.dp)
        ) {
            // Profile Hero matching Official YouTube You tab
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val account = signInState.selectedAccount
                        if (account?.avatarUrl != null) {
                            AsyncImage(
                                model = account.avatarUrl,
                                contentDescription = account.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(pillBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = account?.name ?: "Guest Mode",
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            val handleLine = state.ownHandle?.takeIf { it.isNotBlank() }
                                ?: account?.email?.takeIf { it.isNotBlank() }
                                ?: "Built By Gobind sharma · Sign in for sync"
                            Text(
                                text = handleLine,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = primaryPillBg,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clickable {
                                    val ownId = state.ownChannelId
                                    val selAcc = signInState.selectedAccount
                                    if (!ownId.isNullOrBlank()) {
                                        onOpenChannel(ownId, selAcc?.name)
                                    } else if (selAcc == null) {
                                        onOpenSignIn()
                                    } else {
                                        onOpenHistory()
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (signInState.selectedAccount != null) "View channel" else "Sign in",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryPillText
                                )
                            }
                        }

                        Surface(
                            color = pillBg,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clickable { onOpenSignIn() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (signInState.selectedAccount != null) "Switch account" else "Accounts",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }
            }

            if (state.isLoading && state.history.isEmpty() && state.playlists.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else {
                // Clickable History Section Header matching Official YouTube ("History >")
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenHistory() }
                            .padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "History",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Open watch history",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                val historyShorts = state.history.filter { it.isShorts }
                val historyVideos = state.history.filterNot { it.isShorts }

                if (state.history.isEmpty()) {
                    item {
                        Text(
                            text = state.error ?: "No watch history yet",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Official YouTube-style grouped Shorts collage card at front of History shelf
                            if (historyShorts.isNotEmpty()) {
                                item(key = "history_shorts_collage") {
                                    Column(
                                        modifier = Modifier
                                            .width(156.dp)
                                            .clickable { vm.openShortsViewer(historyShorts, 0) }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Row(modifier = Modifier.matchParentSize()) {
                                                val thumbs = historyShorts.take(3)
                                                thumbs.forEach { s ->
                                                    AsyncImage(
                                                        model = s.thumbnailUrl,
                                                        contentDescription = s.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .fillMaxSize()
                                                    )
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color.Black.copy(alpha = 0.8f))
                                                    .padding(5.dp)
                                            ) {
                                                ShortsNavIcon(filled = true, tint = Color.White, size = 14.dp)
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Row(verticalAlignment = Alignment.Top) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Shorts",
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onBackground
                                                )
                                                Text(
                                                    text = "${historyShorts.size} watched",
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(
                                                onClick = { onOpenHistory() },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.MoreVert,
                                                    contentDescription = "Open Shorts history",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            itemsIndexed(historyVideos.take(15), key = { _, item -> item.id }) { idx, item ->
                                Column(
                                    modifier = Modifier
                                        .width(156.dp)
                                        .clickable { onPlayVideo(item, historyVideos.drop(idx)) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        AsyncImage(
                                            model = item.thumbnailUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.matchParentSize()
                                        )
                                        if (item.isLive || !item.durationText.isNullOrBlank()) {
                                            val bg = if (item.isLive) YouTubePalette.Red else Color.Black.copy(alpha = 0.8f)
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(5.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(bg)
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = if (item.isLive) "LIVE" else item.durationText.orEmpty(),
                                                    color = Color.White,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        ThumbnailWatchProgressBar(
                                            item = item,
                                            modifier = Modifier.align(Alignment.BottomStart)
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.Top) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onBackground
                                            )
                                            item.author?.takeIf { it.isNotBlank() }?.let { auth ->
                                                Text(
                                                    text = auth,
                                                    fontSize = 11.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { vm.openVideoOptions(item) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "More actions",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 8.dp)
                    ) {
                        Text(
                            text = "Library",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("All", "Watch Later", "Playlists").forEach { chip ->
                                val isSel = libraryFilter == chip
                                Surface(
                                    color = if (isSel) primaryPillBg else pillBg,
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clickable { libraryFilter = chip }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    ) {
                                        Text(
                                            text = chip,
                                            fontSize = 13.5.sp,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isSel) primaryPillText else MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val playlistCards = buildList {
                    if (prefs.watchLaterVideos.isNotEmpty() && (libraryFilter == "All" || libraryFilter == "Watch Later")) {
                        add(Triple("wl_local", "Watch Later", prefs.watchLaterVideos))
                    }
                    if (libraryFilter == "All" || libraryFilter == "Playlists") {
                        state.playlists.forEachIndexed { i, shelf ->
                            if (shelf.items.isNotEmpty()) {
                                add(Triple("pl_${i}_${shelf.title}", shelf.title, shelf.items))
                            }
                        }
                    }
                }

                if (playlistCards.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Sign in to access Liked Videos, Watch Later, and your playlists.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!vm.repository.isSignedIn()) {
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = onOpenSignIn) { Text("Sign in with Google") }
                            }
                        }
                    }
                } else {
                    playlistCards.forEach { (key, title, list) ->
                        val isLiked = title.contains("Liked", ignoreCase = true)
                        val isExpanded = expandedPlaylistKey == key
                        item(key = key) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        vm.openShelfPlaylistScreen(
                                            title = title,
                                            subtitle = if (isLiked) "Private" else "Playlist",
                                            tracks = list,
                                            isMusicMode = false
                                        )
                                        onOpenPlaylistScreen()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Official YouTube stacked playlist card preview
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .width(126.dp)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f))
                                    )
                                    Spacer(Modifier.height(1.5.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(146.dp)
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        list.firstOrNull()?.thumbnailUrl?.let { thumb ->
                                            AsyncImage(
                                                model = thumb,
                                                contentDescription = title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.matchParentSize()
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.72f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isLiked) Icons.Default.ThumbUp else Icons.Default.PlaylistPlay,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (isLiked) "Private • ${list.size} videos" else "Playlist • ${list.size} videos",
                                        fontSize = 12.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (list.isNotEmpty()) {
                                            vm.playPlaylistTracks(
                                                title = title,
                                                playlistId = list.firstOrNull()?.playlistId,
                                                tracks = list,
                                                startIndex = 0,
                                                isMusicMode = false
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Play playlist",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        if (isExpanded) {
                            itemsIndexed(list, key = { _, it -> "${key}_${it.id}" }) { idx, item ->
                                CompactVideoRow(
                                    item = item,
                                    onClick = {
                                        vm.playPlaylistTracks(
                                            title = title,
                                            playlistId = item.playlistId,
                                            tracks = list,
                                            startIndex = idx,
                                            isMusicMode = false
                                        )
                                    },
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
