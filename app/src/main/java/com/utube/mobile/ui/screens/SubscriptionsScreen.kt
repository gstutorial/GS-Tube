package com.utube.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.notifications.UploadNotificationManager
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.VideoFeedCard
import com.utube.mobile.ui.components.YouTubePullToRefreshBox

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    vm: UTubeViewModel,
    onOpenSearch: () -> Unit,
    onOpenSignIn: () -> Unit,
    onOpenChannel: (String, String?) -> Unit,
    onPlayVideo: (VideoCardItem, List<VideoCardItem>) -> Unit,
    onShareVideo: (VideoCardItem) -> Unit
) {
    val state by vm.subscriptions.collectAsState()
    val avatarMap by vm.avatarRepo.avatars.collectAsState()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    var showAllChannels by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf("All") }

    LaunchedEffect(Unit) {
        vm.loadSubscriptions()
    }

    val filteredVideos = remember(state.videos, activeFilter) {
        when (activeFilter) {
            "Today" -> state.videos.filter { v ->
                val s = v.subtitle.lowercase()
                v.isLive || s.contains("min") || s.contains("sec") || s.contains("hour") || s.contains("hr") || s.contains("just now")
            }
            "Videos" -> state.videos.filter { !it.isShorts && !it.isLive }
            "Shorts" -> state.videos.filter { it.isShorts }
            "Live" -> state.videos.filter { it.isLive }
            else -> state.videos
        }
    }

    val latestVideos by androidx.compose.runtime.rememberUpdatedState(state.videos)
    val nearEnd by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            latestVideos.isNotEmpty() && total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd) vm.loadMoreSubscriptions()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Subscriptions", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = { vm.loadSubscriptions(force = true) }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                }
                IconButton(onClick = onOpenSearch) {
                    Icon(Icons.Default.Search, contentDescription = "Search")
                }
            }
        )

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                state.videos.isEmpty() && state.channels.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (!vm.repository.isSignedIn()) {
                                "Sign in with your Google account once to load all your subscribed channels automatically — or subscribe to any channel inside GS Tube."
                            } else {
                                state.error ?: "No subscription videos yet"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        if (!vm.repository.isSignedIn()) {
                            Button(onClick = onOpenSignIn) {
                                Text("Sign in with Google")
                            }
                        } else {
                            Button(onClick = { vm.loadSubscriptions(force = true) }) {
                                Text("Retry")
                            }
                        }
                    }
                }
                else -> {
                    YouTubePullToRefreshBox(
                        isRefreshing = state.isRefreshing,
                        onRefresh = { vm.loadSubscriptions(force = true, refreshing = true) },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                        if (state.channels.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LazyRow(
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        items(state.channels, key = { it.id }) { ch ->
                                            val resolvedThumb = ch.thumbnailUrl?.takeIf { it.isNotBlank() }
                                                ?: ch.channelId?.let { vm.avatarRepo.getCachedByChannelId(it) }
                                                ?: vm.avatarRepo.getCached(ch)
                                            val isMuted = remember(ch.channelId, ch.title) {
                                                UploadNotificationManager.isChannelMuted(context, ch.channelId, ch.title)
                                            }
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .width(64.dp)
                                                    .clickable {
                                                        ch.channelId?.let { onOpenChannel(it, ch.title) }
                                                    }
                                            ) {
                                                Box(modifier = Modifier.size(56.dp)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(54.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (!resolvedThumb.isNullOrBlank()) {
                                                            AsyncImage(
                                                                model = resolvedThumb,
                                                                contentDescription = ch.title,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        } else {
                                                            Text(
                                                                text = ch.title.firstOrNull()?.uppercase() ?: "C",
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 18.sp
                                                            )
                                                        }
                                                    }
                                                    if (!isMuted) {
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomEnd)
                                                                .size(12.dp)
                                                                .clip(CircleShape)
                                                                .background(MaterialTheme.colorScheme.background)
                                                                .padding(2.dp)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxSize()
                                                                    .clip(CircleShape)
                                                                    .background(Color(0xFF3EA6FF))
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = ch.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    TextButton(
                                        onClick = { showAllChannels = true },
                                        modifier = Modifier.padding(end = 6.dp)
                                    ) {
                                        Text(
                                            text = "All",
                                            color = Color(0xFF3EA6FF),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (!vm.repository.isSignedIn()) {
                            item {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Sign in to sync all Google YouTube subscriptions & upload alerts",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(onClick = onOpenSignIn) {
                                            Text("Sign in", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            val chips = listOf("All", "Today", "Videos", "Shorts", "Live")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(chips) { label ->
                                    val selected = activeFilter == label
                                    FilterChip(
                                        selected = selected,
                                        onClick = { activeFilter = label },
                                        label = { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                                    )
                                }
                            }
                            Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }

                        itemsIndexed(filteredVideos, key = { _, item -> item.id }) { idx, item ->
                            VideoFeedCard(
                                item = item,
                                avatarRepo = vm.avatarRepo,
                                onClick = {
                                    if (item.isShorts) {
                                        val sList = filteredVideos.filter { it.isShorts }.ifEmpty { listOf(item) }
                                        val sIdx = sList.indexOfFirst { it.videoId == item.videoId }.coerceAtLeast(0)
                                        vm.openShortsViewer(sList, sIdx)
                                    } else {
                                        onPlayVideo(item, filteredVideos.drop(idx))
                                    }
                                },
                                onChannelClick = { cid -> onOpenChannel(cid, item.author) },
                                onQuickLike = { vm.quickLikeVideo(item) },
                                onCommentClick = { onPlayVideo(item, filteredVideos.drop(idx)) },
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

    if (showAllChannels) {
        val sortedChannels = remember(state.channels) {
            state.channels.sortedBy { it.title.lowercase() }
        }
        ModalBottomSheet(onDismissRequest = { showAllChannels = false }) {
            Text(
                text = "All subscriptions (${sortedChannels.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                items(sortedChannels, key = { it.id }) { ch ->
                    val cid = ch.channelId
                    var bellEnabled by remember(cid) {
                        mutableStateOf(!UploadNotificationManager.isChannelMuted(context, cid, ch.title))
                    }
                    val resolvedSheetThumb = ch.thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: cid?.let { vm.avatarRepo.getCachedByChannelId(it) }
                        ?: vm.avatarRepo.getCached(ch)
                    ListItem(
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.size(44.dp)
                            ) {
                                if (!resolvedSheetThumb.isNullOrBlank()) {
                                    AsyncImage(
                                        model = resolvedSheetThumb,
                                        contentDescription = ch.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = ch.title.firstOrNull()?.uppercase() ?: "C",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        },
                        headlineContent = {
                            Text(ch.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = ch.subtitle.takeIf { it.isNotBlank() }?.let { sub ->
                            { Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        },
                        trailingContent = {
                            if (!cid.isNullOrBlank()) {
                                IconButton(onClick = {
                                    val next = !bellEnabled
                                    bellEnabled = next
                                    UploadNotificationManager.setChannelNotifications(
                                        context = context,
                                        channelId = cid,
                                        enabled = next,
                                        authorTitle = ch.title
                                    )
                                }) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Icon(
                                            imageVector = if (bellEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                            contentDescription = "Channel alerts",
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).size(18.dp)
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            showAllChannels = false
                            if (!cid.isNullOrBlank()) onOpenChannel(cid, ch.title)
                        }
                    )
                }
            }
        }
    }
}
