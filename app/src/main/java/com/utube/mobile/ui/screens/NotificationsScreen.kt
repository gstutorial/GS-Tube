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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.ChannelAvatarRepository
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.notifications.UploadNotificationItem
import com.utube.mobile.notifications.UploadNotificationManager
import com.utube.mobile.ui.UTubeViewModel
import java.util.concurrent.TimeUnit

private enum class NotificationFilterChip(val label: String) {
    ALL("All"),
    MENTIONS("Mentions")
}

private data class DisplayNotificationEntry(
    val item: UploadNotificationItem,
    val subtitleText: String,
    val bucket: String,
    val relativeTimeText: String
)

@Composable
fun NotificationsScreen(
    vm: UTubeViewModel,
    onBack: () -> Unit,
    onPlayNotificationVideo: (VideoCardItem) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenChannel: (String, String?) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val historyItems by vm.notifications.collectAsState()
    val subsState by vm.subscriptions.collectAsState()
    val prefs by vm.prefs.state.collectAsState()
    val dark = when (prefs.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }

    var alertsEnabled by remember { mutableStateOf(UploadNotificationManager.isEnabled(context)) }
    var selectedChip by remember { mutableStateOf(NotificationFilterChip.ALL) }
    var topMenuExpanded by remember { mutableStateOf(false) }

    // Preserve initial unread highlight for this visit before marking read on exit/interaction
    val initialUnreadIds = remember(historyItems.size) {
        historyItems.filter { !it.isRead }.map { it.videoId }.toSet()
    }

    LaunchedEffect(Unit) {
        vm.refreshNotifications(markRead = true)
    }

    // Blend saved upload alerts with recent subscribed uploads (read-only visual feed, never creates fake push alerts)
    val displayEntries = remember(historyItems, subsState.videos, initialUnreadIds) {
        val now = System.currentTimeMillis()
        val entries = mutableListOf<DisplayNotificationEntry>()
        val seenIds = mutableSetOf<String>()

        historyItems.forEach { n ->
            if (seenIds.add(n.videoId)) {
                val ageMs = (now - n.timestampMs).coerceAtLeast(0L)
                val bucket = when {
                    initialUnreadIds.contains(n.videoId) || ageMs < TimeUnit.HOURS.toMillis(6) -> "Important"
                    ageMs < TimeUnit.HOURS.toMillis(24) -> "Today"
                    ageMs < TimeUnit.DAYS.toMillis(7) -> "This week"
                    else -> "Earlier"
                }
                entries.add(
                    DisplayNotificationEntry(
                        item = n.copy(isRead = !initialUnreadIds.contains(n.videoId)),
                        subtitleText = "Uploaded: ${n.title}",
                        bucket = bucket,
                        relativeTimeText = formatRelativeTime(ageMs)
                    )
                )
            }
        }

        subsState.videos
            .filter { v ->
                val vid = v.videoId
                !vid.isNullOrBlank() &&
                    seenIds.contains(vid).not() &&
                    !UploadNotificationManager.isChannelMuted(context, v.channelId, v.author)
            }
            .take(18)
            .forEachIndexed { idx, v ->
                val vid = v.videoId ?: return@forEachIndexed
                seenIds.add(vid)
                val author = v.author?.takeIf { it.isNotBlank() }
                    ?: v.subtitle.substringBefore("•").trim().ifBlank { "Subscribed channel" }
                val rawTime = parseRelativeHintFromSubtitle(v.subtitle)
                val bucket = when {
                    rawTime != null && (rawTime.contains("minute") || rawTime.contains("min") || rawTime.contains("hr") || rawTime.contains("hour")) ->
                        if (idx < 3) "Important" else "Today"
                    rawTime != null && rawTime.contains("day") -> "This week"
                    idx < 3 -> "Important"
                    idx < 8 -> "Today"
                    else -> "This week"
                }
                entries.add(
                    DisplayNotificationEntry(
                        item = UploadNotificationItem(
                            videoId = vid,
                            title = v.title,
                            channelTitle = author,
                            channelId = v.channelId,
                            thumbnailUrl = v.thumbnailUrl,
                            timestampMs = now - ((idx + 1) * 3_600_000L),
                            isRead = true,
                            isShorts = v.isShorts
                        ),
                        subtitleText = "Uploaded: ${v.title}",
                        bucket = bucket,
                        relativeTimeText = rawTime ?: "${idx + 1} hours ago"
                    )
                )
            }
        entries
    }

    val groupedSections = remember(displayEntries, selectedChip) {
        if (selectedChip == NotificationFilterChip.MENTIONS) {
            emptyList()
        } else {
            val order = listOf("Important", "Today", "This week", "Earlier")
            order.mapNotNull { label ->
                val list = displayEntries.filter { it.bucket == label }
                if (list.isEmpty()) null else label to list
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Official YouTube Notifications Header Bar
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
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(
                text = "Notifications",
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
            Box {
                IconButton(onClick = { topMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Notification options",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                DropdownMenu(
                    expanded = topMenuExpanded,
                    onDismissRequest = { topMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (alertsEnabled) "Subscribed upload alerts: On"
                                else "Subscribed upload alerts: Off"
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (alertsEnabled) Icons.Default.Check else Icons.Default.NotificationsOff,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            alertsEnabled = !alertsEnabled
                            UploadNotificationManager.setEnabled(context, alertsEnabled)
                            topMenuExpanded = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Check for new uploads") },
                        onClick = {
                            topMenuExpanded = false
                            vm.checkForNewUploadsNow(forceTest = false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Send test notification") },
                        onClick = {
                            topMenuExpanded = false
                            vm.checkForNewUploadsNow(forceTest = true)
                        }
                    )
                }
            }
        }

        // Official Filter Chips ("All" | "Mentions")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NotificationFilterChip.values().forEach { chip ->
                val selected = selectedChip == chip
                Surface(
                    color = if (selected) {
                        MaterialTheme.colorScheme.onBackground
                    } else if (dark) {
                        Color(0xFF272727)
                    } else {
                        Color(0xFFF2F2F2)
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedChip = chip }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = chip.label,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        if (groupedSections.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (selectedChip == NotificationFilterChip.MENTIONS) {
                            "No mentions yet"
                        } else {
                            "Your notifications live here"
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (selectedChip == NotificationFilterChip.MENTIONS) {
                            "When someone @mentions your channel, it will appear here."
                        } else {
                            "Subscribe to your favorite channels to get notified about their latest videos."
                        },
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (selectedChip == NotificationFilterChip.ALL) {
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { vm.checkForNewUploadsNow(forceTest = true) }) {
                            Text("Check latest uploads")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                groupedSections.forEach { (sectionLabel, entries) ->
                    item(key = "notif_sec_$sectionLabel") {
                        Text(
                            text = sectionLabel,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
                        )
                    }
                    items(
                        items = entries,
                        key = { "${sectionLabel}_${it.item.videoId}" }
                    ) { entry ->
                        OfficialNotificationRow(
                            entry = entry,
                            avatarRepo = vm.avatarRepo,
                            onClick = {
                                val n = entry.item
                                val stub = object : YouTubeMediaItem() {
                                    override fun getVideoId(): String = n.videoId
                                    override fun getTitle(): String = n.title
                                    override fun getAuthor(): String = n.channelTitle
                                    override fun getCardImageUrl(): String? = n.thumbnailUrl
                                    override fun getChannelId(): String? = n.channelId
                                }
                                onPlayNotificationVideo(VideoCardItem.from(stub).copy(isShorts = n.isShorts))
                            },
                            onOpenChannel = {
                                entry.item.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                    onOpenChannel(cid, entry.item.channelTitle)
                                }
                            },
                            onTurnOffChannelNotifs = { vm.muteChannelFromNotification(entry.item) },
                            onDismiss = { vm.dismissNotification(entry.item.videoId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfficialNotificationRow(
    entry: DisplayNotificationEntry,
    avatarRepo: ChannelAvatarRepository,
    onClick: () -> Unit,
    onOpenChannel: () -> Unit,
    onTurnOffChannelNotifs: () -> Unit,
    onDismiss: () -> Unit
) {
    val item = entry.item
    val avatarMap by avatarRepo.avatars.collectAsState()
    val stubCard = remember(item.videoId, item.channelId, item.channelTitle) {
        VideoCardItem(
            id = "n_${item.videoId}",
            videoId = item.videoId,
            title = item.title,
            subtitle = "",
            author = item.channelTitle,
            channelId = item.channelId,
            channelUrl = null,
            thumbnailUrl = item.thumbnailUrl,
            durationText = null,
            durationMs = 0L,
            percentWatched = 0,
            isLive = false,
            isUpcoming = false,
            isShorts = false,
            isChannel = false,
            isPlaylist = false,
            playlistId = null,
            playlistIndex = 0,
            clickTrackingParams = null,
            reloadPageKey = null,
            params = null,
            raw = null
        )
    }
    val avatarKey = avatarRepo.keyFor(stubCard)
    val avatarUrl = remember(avatarKey, avatarMap) { avatarRepo.getCached(stubCard) }

    LaunchedEffect(item.videoId) {
        avatarRepo.requestAvatar(stubCard)
    }

    var rowMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Blue unread dot matching Official YouTube (#3EA6FF)
        Box(
            modifier = Modifier
                .width(12.dp)
                .padding(top = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!item.isRead) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3EA6FF))
                )
            }
        }

        // Circular Channel Avatar
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(enabled = !item.channelId.isNullOrBlank(), onClick = onOpenChannel),
            contentAlignment = Alignment.Center
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = item.channelTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Text(
                    text = item.channelTitle.firstOrNull()?.uppercaseChar()?.toString() ?: "U",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        // Channel + "Uploaded: Title" + Relative Time
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.channelTitle,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.subtitleText,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = entry.relativeTimeText,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.width(10.dp))

        // Right-side 16:9 Thumbnail
        AsyncImage(
            model = item.thumbnailUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(100.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )

        // Row overflow menu button (horizontal dots like Official YouTube)
        Box {
            IconButton(
                onClick = { rowMenuExpanded = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreHoriz,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = rowMenuExpanded,
                onDismissRequest = { rowMenuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Hide this notification") },
                    onClick = {
                        rowMenuExpanded = false
                        onDismiss()
                    }
                )
                if (!item.channelId.isNullOrBlank()) {
                    DropdownMenuItem(
                        text = { Text("Go to channel") },
                        onClick = {
                            rowMenuExpanded = false
                            onOpenChannel()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Turn off all from ${item.channelTitle}") },
                    onClick = {
                        rowMenuExpanded = false
                        onTurnOffChannelNotifs()
                    }
                )
            }
        }
    }
}

private fun formatRelativeTime(ageMs: Long): String {
    val mins = TimeUnit.MILLISECONDS.toMinutes(ageMs).coerceAtLeast(1L)
    val hrs = TimeUnit.MILLISECONDS.toHours(ageMs)
    val days = TimeUnit.MILLISECONDS.toDays(ageMs)
    return when {
        mins < 2 -> "1 minute ago"
        mins < 60 -> "$mins minutes ago"
        hrs < 2 -> "1 hour ago"
        hrs < 24 -> "$hrs hours ago"
        days < 2 -> "1 day ago"
        days < 7 -> "$days days ago"
        else -> "${days / 7} weeks ago"
    }
}

private fun parseRelativeHintFromSubtitle(sub: String): String? {
    val parts = sub.split("•").map { it.trim() }
    return parts.lastOrNull { p ->
        p.contains("ago", ignoreCase = true) ||
            p.contains("min", ignoreCase = true) ||
            p.contains("hour", ignoreCase = true) ||
            p.contains("hr", ignoreCase = true) ||
            p.contains("day", ignoreCase = true)
    }
}
