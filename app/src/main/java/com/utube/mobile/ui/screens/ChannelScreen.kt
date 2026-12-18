package com.utube.mobile.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.ChannelTabData
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.notifications.UploadNotificationManager
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.CompactVideoRow
import com.utube.mobile.ui.components.ShortsNavIcon
import com.utube.mobile.ui.components.VideoFeedCard
import com.utube.mobile.ui.components.YouTubePullToRefreshBox
import com.utube.mobile.ui.theme.YouTubePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelScreen(
    vm: UTubeViewModel,
    onBack: () -> Unit,
    onPlayVideo: (VideoCardItem, List<VideoCardItem>) -> Unit,
    onOpenPlaylist: (VideoCardItem) -> Unit = { vm.playPlaylistItem(it) }
) {
    val state by vm.channel.collectAsState()
    val subsState by vm.subscriptions.collectAsState()
    val libraryState by vm.library.collectAsState()
    val avatarMap by vm.avatarRepo.avatars.collectAsState()
    val prefs by vm.prefs.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val dark = when (prefs.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }
    val pillBg = if (dark) YouTubePalette.DarkPill else YouTubePalette.LightPill
    val primaryPillBg = if (dark) Color.White else Color(0xFF0F0F0F)
    val primaryPillText = if (dark) Color(0xFF0F0F0F) else Color.White

    var searching by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var topMenuExpanded by remember { mutableStateOf(false) }
    var showBellSheet by remember { mutableStateOf(false) }
    var showDescriptionDialog by remember { mutableStateOf(false) }
    var showAnalyticsDialog by remember { mutableStateOf(false) }

    var isSubscribed by remember(state.channelId, subsState.channels) {
        mutableStateOf(
            subsState.channels.any { it.channelId == state.channelId } ||
                UploadNotificationManager.isLocallySubscribed(context, state.channelId)
        )
    }
    var bellEnabled by remember(state.channelId) {
        mutableStateOf(!UploadNotificationManager.isChannelMuted(context, state.channelId))
    }

    val activeTabs = state.officialTabs
    val selectedTabIdx = state.selectedTabIndex.coerceIn(0, (activeTabs.size - 1).coerceAtLeast(0))
    val currentTab: ChannelTabData? = activeTabs.getOrNull(selectedTabIdx)

    val sampleVideo = remember(activeTabs) {
        activeTabs.asSequence()
            .flatMap { it.items.asSequence() }
            .firstOrNull { !it.videoId.isNullOrBlank() }
    }
    val channelAvatarUrl = remember(state.channelId, state.avatarUrl, avatarMap, sampleVideo) {
        state.avatarUrl?.takeIf { it.isNotBlank() }
            ?: vm.avatarRepo.getCachedByChannelId(state.channelId)
            ?: sampleVideo?.let { vm.avatarRepo.getCached(it) }
    }
    LaunchedEffect(state.channelId, sampleVideo?.videoId) {
        vm.avatarRepo.requestChannelAvatar(state.channelId, sampleVideo?.videoId)
    }

    val cleanChannelName = remember(state.title, sampleVideo) {
        val raw = state.title.trim()
        val sampleAuthor = sampleVideo?.author?.takeIf { it.isNotBlank() }
        when {
            raw.contains("•") && sampleAuthor != null -> sampleAuthor
            raw.contains("•") -> raw.substringBefore("•").trim()
            else -> raw.ifBlank { sampleAuthor ?: "Channel" }
        }
    }

    val listState = rememberLazyListState()
    val latestTabItems by rememberUpdatedState(currentTab?.items.orEmpty())
    val nearEnd by remember(selectedTabIdx) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            latestTabItems.isNotEmpty() && total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd) vm.loadMoreChannelTab()
    }

    fun shareChannel() {
        val url = "https://www.youtube.com/channel/${state.channelId}"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, cleanChannelName)
            putExtra(Intent.EXTRA_TEXT, "$cleanChannelName\n$url")
        }
        context.startActivity(Intent.createChooser(intent, "Share channel"))
    }

    if (showDescriptionDialog) {
        AlertDialog(
            onDismissRequest = { showDescriptionDialog = false },
            title = { Text(cleanChannelName, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    state.handle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
                    listOfNotNull(state.subscriberCount, state.videoCount).takeIf { it.isNotEmpty() }?.let {
                        Text(it.joinToString(" • "), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    if (!state.description.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(state.description.orEmpty(), fontSize = 14.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDescriptionDialog = false }) { Text("Close") }
            }
        )
    }

    if (showAnalyticsDialog) {
        val uploadedCount = activeTabs.firstOrNull { it.title.equals("Videos", true) }?.items?.size ?: 0
        AlertDialog(
            onDismissRequest = { showAnalyticsDialog = false },
            title = { Text("Channel Overview") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Channel: $cleanChannelName ${state.handle.orEmpty()}")
                    state.subscriberCount?.let { Text("Subscribers: $it") }
                    Text("Public uploads loaded: ${state.videoCount ?: "$uploadedCount videos"}")
                    Text("Watched items in History: ${libraryState.history.size}")
                    Text("Subscriptions synced: ${subsState.channels.size}")
                }
            },
            confirmButton = {
                TextButton(onClick = { showAnalyticsDialog = false }) { Text("Done") }
            }
        )
    }

    if (showBellSheet) {
        ModalBottomSheet(onDismissRequest = { showBellSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = "Notifications for $cleanChannelName",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
                ListMenuOptionRow(
                    icon = Icons.Default.NotificationsActive,
                    label = if (bellEnabled) "All notifications (Active)" else "Turn on notifications",
                    onClick = {
                        bellEnabled = true
                        UploadNotificationManager.setChannelNotifications(context, state.channelId, true, cleanChannelName)
                        showBellSheet = false
                    }
                )
                ListMenuOptionRow(
                    icon = Icons.Default.NotificationsOff,
                    label = if (!bellEnabled) "Notifications muted (Active)" else "Mute upload notifications",
                    onClick = {
                        bellEnabled = false
                        UploadNotificationManager.setChannelNotifications(context, state.channelId, false, cleanChannelName)
                        showBellSheet = false
                    }
                )
                ListMenuOptionRow(
                    icon = Icons.Default.Close,
                    label = "Unsubscribe",
                    tint = YouTubePalette.Red,
                    onClick = {
                        showBellSheet = false
                        isSubscribed = false
                        UploadNotificationManager.setChannelSubscribed(context, state.channelId, cleanChannelName, false, channelAvatarUrl)
                        scope.launch(Dispatchers.IO) {
                            vm.repository.setSubscribe(state.channelId, false)
                            vm.loadSubscriptions(force = true)
                        }
                    }
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Official Clean Top AppBar (Back, optional inline Search, Search icon, More menu)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            if (searching) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search channel") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        searching = false
                        vm.searchInChannel(searchQuery)
                    }),
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            IconButton(onClick = {
                if (searching) {
                    searching = false
                    searchQuery = ""
                } else {
                    searching = true
                }
            }) {
                Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = "Search channel")
            }
            Box {
                IconButton(onClick = { topMenuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = topMenuExpanded, onDismissRequest = { topMenuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Share") },
                        onClick = {
                            topMenuExpanded = false
                            shareChannel()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Refresh channel") },
                        onClick = {
                            topMenuExpanded = false
                            vm.openChannel(state.channelId, state.title)
                        }
                    )
                }
            }
        }

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            activeTabs.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(state.error ?: "No public content available", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> {
                YouTubePullToRefreshBox(
                    isRefreshing = state.isLoading,
                    onRefresh = { vm.openChannel(state.channelId, state.title) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        // Channel Profile Hero: Own Channel vs Other Creator Channel matching Official YouTube
                        item(key = "channel_hero") {
                            if (state.isOwnChannel) {
                                // Own Channel Hero (Centered avatar, bold name, @handle, subs count, Analytics & Edit pills)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    if (dark) Color(0xFF141B22) else Color(0xFFF2F5F8),
                                                    MaterialTheme.colorScheme.background
                                                )
                                            )
                                        )
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.size(82.dp)
                                    ) {
                                        if (!channelAvatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = channelAvatarUrl,
                                                contentDescription = cleanChannelName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(CircleShape)
                                            )
                                        } else {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = cleanChannelName.firstOrNull()?.uppercase() ?: "G",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 30.sp
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = cleanChannelName,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        textAlign = TextAlign.Center
                                    )
                                    state.handle?.takeIf { it.isNotBlank() }?.let { h ->
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = h,
                                            fontSize = 13.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    state.subscriberCount?.takeIf { it.isNotBlank() }?.let { subs ->
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "$subs ›",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.clickable { showDescriptionDialog = true }
                                        )
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            color = pillBg,
                                            shape = RoundedCornerShape(20.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .clickable { showAnalyticsDialog = true }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.BarChart,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onBackground,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Analytics",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onBackground
                                                )
                                            }
                                        }
                                        Surface(
                                            color = pillBg,
                                            shape = RoundedCornerShape(20.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .clickable { showDescriptionDialog = true }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onBackground,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "About channel",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onBackground
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Other Creator Channel Hero (Banner + Avatar/Handle/Subs/Videos + Description + Subscribe pill)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                ) {
                                    state.bannerUrl?.takeIf { it.isNotBlank() }?.let { banner ->
                                        AsyncImage(
                                            model = banner,
                                            contentDescription = "$cleanChannelName banner",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(102.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        )
                                        Spacer(Modifier.height(14.dp))
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.size(72.dp)
                                        ) {
                                            if (!channelAvatarUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = channelAvatarUrl,
                                                    contentDescription = cleanChannelName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(CircleShape)
                                                )
                                            } else {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = cleanChannelName.firstOrNull()?.uppercase() ?: "C",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 26.sp
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = cleanChannelName,
                                                    fontSize = 22.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (state.isVerified) {
                                                    Spacer(Modifier.width(5.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = "Verified",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            state.handle?.takeIf { it.isNotBlank() }?.let { h ->
                                                Text(
                                                    text = h,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            val statsText = listOfNotNull(state.subscriberCount, state.videoCount)
                                                .joinToString(" • ")
                                            if (statsText.isNotBlank()) {
                                                Text(
                                                    text = statsText,
                                                    fontSize = 12.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    state.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            text = desc,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable { showDescriptionDialog = true }
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    if (!isSubscribed) {
                                        Surface(
                                            color = primaryPillBg,
                                            shape = RoundedCornerShape(20.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(40.dp)
                                                .clickable {
                                                    isSubscribed = true
                                                    UploadNotificationManager.setChannelSubscribed(
                                                        context, state.channelId, cleanChannelName, true, channelAvatarUrl
                                                    )
                                                    scope.launch(Dispatchers.IO) {
                                                        vm.repository.setSubscribe(state.channelId, true)
                                                        UploadNotificationManager.seedChannelExistingVideos(context, state.channelId)
                                                        vm.loadSubscriptions(force = true)
                                                    }
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "Subscribe",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = primaryPillText
                                                )
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                color = pillBg,
                                                shape = RoundedCornerShape(20.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(40.dp)
                                                    .clickable { showBellSheet = true }
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center
                                                ) {
                                                    Icon(
                                                        imageVector = if (bellEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onBackground,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = "Subscribed",
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onBackground
                                                    )
                                                    Spacer(Modifier.width(2.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.KeyboardArrowDown,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onBackground,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Surface(
                                                color = pillBg,
                                                shape = RoundedCornerShape(20.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(40.dp)
                                                    .clickable { shareChannel() }
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Share,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onBackground,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = "Share",
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onBackground
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Official YouTube Clean Channel Tabs (White indicator & text, muted grey unselected)
                        item(key = "channel_tabs") {
                            Spacer(Modifier.height(6.dp))
                            ScrollableTabRow(
                                selectedTabIndex = selectedTabIdx,
                                edgePadding = 12.dp,
                                containerColor = MaterialTheme.colorScheme.background,
                                contentColor = MaterialTheme.colorScheme.onBackground,
                                indicator = { tabPositions ->
                                    if (selectedTabIdx in tabPositions.indices) {
                                        TabRowDefaults.Indicator(
                                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTabIdx]),
                                            height = 2.5.dp,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                },
                                divider = {
                                    Divider(
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                                        thickness = 0.7.dp
                                    )
                                }
                            ) {
                                activeTabs.forEachIndexed { idx, tabData ->
                                    val isSel = idx == selectedTabIdx
                                    Tab(
                                        selected = isSel,
                                        onClick = { vm.selectChannelTab(idx) },
                                        selectedContentColor = MaterialTheme.colorScheme.onBackground,
                                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        text = {
                                            Text(
                                                text = tabData.title,
                                                fontSize = 15.sp,
                                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        // Sort Pills row (Latest | Popular | Oldest)
                        if (currentTab != null && currentTab.sortChips.isNotEmpty()) {
                            item(key = "sort_chips_$selectedTabIdx") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(currentTab.sortChips) { chip ->
                                        val isSel = currentTab.selectedSortLabel == chip.label
                                        Surface(
                                            color = if (isSel) primaryPillBg else pillBg,
                                            shape = RoundedCornerShape(9.dp),
                                            modifier = Modifier
                                                .height(34.dp)
                                                .clickable { vm.selectChannelSortChip(selectedTabIdx, chip) }
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 14.dp)
                                            ) {
                                                Text(
                                                    text = chip.label,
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

                        if (state.isTabLoading && currentTab?.items.isNullOrEmpty()) {
                            item(key = "tab_loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            }
                        } else if (currentTab != null) {
                            val tabItems = currentTab.items
                            val isShortsTab = currentTab.title.equals("Shorts", ignoreCase = true)
                            val isHomeTab = currentTab.title.equals("Home", ignoreCase = true)

                            if (tabItems.isEmpty() && currentTab.shelves.isEmpty()) {
                                item(key = "tab_empty") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(40.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "No ${currentTab.title.lowercase()} on this channel",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else if (isShortsTab) {
                                // 3-column Official Shorts grid matching YouTube Channel Shorts tab
                                val rows = tabItems.chunked(3)
                                itemsIndexed(rows, key = { rIdx, _ -> "sr_$rIdx" }) { rIdx, row ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        row.forEachIndexed { cIdx, sItem ->
                                            val flatIdx = rIdx * 3 + cIdx
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(9f / 16f)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                                    .clickable { vm.openShortsViewer(tabItems, flatIdx) }
                                            ) {
                                                AsyncImage(
                                                    model = sItem.thumbnailUrl,
                                                    contentDescription = sItem.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .fillMaxWidth()
                                                        .height(54.dp)
                                                        .background(
                                                            Brush.verticalGradient(
                                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                                            )
                                                        )
                                                )
                                                Text(
                                                    text = sItem.subtitle.ifBlank { sItem.title },
                                                    color = Color.White,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(6.dp)
                                                )
                                            }
                                        }
                                        repeat(3 - row.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else if (isHomeTab && tabItems.isNotEmpty()) {
                                // Official Channel Home Tab: non-Short featured top VideoFeedCard + Shorts shelf + clean shelf rows
                                val regularItems = tabItems.filter { !it.isShorts }
                                val homeShorts = tabItems.filter { it.isShorts }
                                val featured = regularItems.firstOrNull { !it.isPlaylist } ?: regularItems.firstOrNull()
                                if (featured != null) {
                                    item(key = "ch_featured_${featured.id}") {
                                        VideoFeedCard(
                                            item = featured.copy(
                                                author = featured.author ?: cleanChannelName,
                                                channelId = featured.channelId ?: state.channelId
                                            ),
                                            avatarRepo = vm.avatarRepo,
                                            onClick = { onPlayVideo(featured, regularItems) },
                                            onQuickLike = { vm.quickLikeVideo(featured) },
                                            onCommentClick = { onPlayVideo(featured, regularItems) },
                                            onSaveToPlaylist = featured.videoId?.let { vid -> { vm.openPlaylistPicker(vid) } },
                                            onMoreClick = { vm.openVideoOptions(featured) }
                                        )
                                    }
                                }
                                if (homeShorts.isNotEmpty()) {
                                    item(key = "ch_home_shorts_header") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 16.dp, height = 20.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color(0xFFFF0033))
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "Shorts",
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onBackground
                                            )
                                        }
                                    }
                                    item(key = "ch_home_shorts_row") {
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            itemsIndexed(homeShorts, key = { _, it -> "chs_${it.id}" }) { sIdx, sItem ->
                                                Box(
                                                    modifier = Modifier
                                                        .width(124.dp)
                                                        .aspectRatio(9f / 16f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                                        .clickable { vm.openShortsViewer(homeShorts, sIdx) }
                                                ) {
                                                    AsyncImage(
                                                        model = sItem.thumbnailUrl,
                                                        contentDescription = sItem.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomCenter)
                                                            .fillMaxWidth()
                                                            .height(60.dp)
                                                            .background(
                                                                Brush.verticalGradient(
                                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                                                                )
                                                            )
                                                    )
                                                    Text(
                                                        text = sItem.title,
                                                        color = Color.White,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(8.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }
                                }
                                val rest = if (featured != null) regularItems.filterNot { it.id == featured.id } else regularItems
                                itemsIndexed(rest, key = { _, it -> "ch_home_${it.id}" }) { relIdx, item ->
                                    CompactVideoRow(
                                        item = item,
                                        onClick = {
                                            if (item.isPlaylist || (item.videoId.isNullOrBlank() && !item.playlistId.isNullOrBlank())) {
                                                onOpenPlaylist(item)
                                            } else {
                                                onPlayVideo(item, rest.drop(relIdx))
                                            }
                                        },
                                        onMoreClick = { vm.openVideoOptions(item) }
                                    )
                                }
                            } else {
                                itemsIndexed(tabItems, key = { _, it -> "ch_${selectedTabIdx}_${it.id}" }) { idx, item ->
                                    CompactVideoRow(
                                        item = item,
                                        onClick = {
                                            if (item.isShorts) {
                                                val sList = tabItems.filter { it.isShorts }.ifEmpty { listOf(item) }
                                                val sIdx = sList.indexOfFirst { it.videoId == item.videoId }.coerceAtLeast(0)
                                                vm.openShortsViewer(sList, sIdx)
                                            } else if (item.isPlaylist || (item.videoId.isNullOrBlank() && !item.playlistId.isNullOrBlank())) {
                                                onOpenPlaylist(item)
                                            } else {
                                                onPlayVideo(item, tabItems.drop(idx))
                                            }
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

@Composable
private fun ListMenuOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onBackground,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, fontSize = 15.sp, color = tint)
    }
}
