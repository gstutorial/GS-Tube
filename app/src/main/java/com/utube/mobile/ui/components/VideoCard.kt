package com.utube.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.utube.mobile.engine.ChannelAvatarRepository
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.ui.theme.YouTubePalette

val LocalWatchProgress = compositionLocalOf<Map<String, Float>> { emptyMap() }

@Composable
fun ThumbnailWatchProgressBar(
    item: VideoCardItem,
    modifier: Modifier = Modifier
) {
    if (item.isShorts) return
    val localProgress = item.videoId?.let { LocalWatchProgress.current[it] } ?: 0f
    val fraction = maxOf(
        localProgress,
        if (item.percentWatched > 0) item.percentWatched.coerceIn(1, 100) / 100f else 0f
    )
    if (fraction > 0.01f) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(Color.White.copy(alpha = 0.3f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(3.dp)
                    .background(YouTubePalette.Red)
            )
        }
    }
}

@Composable
fun VideoFeedCard(
    item: VideoCardItem,
    avatarRepo: ChannelAvatarRepository,
    onClick: () -> Unit,
    onChannelClick: ((String) -> Unit)? = null,
    onQuickLike: (() -> Unit)? = null,
    onCommentClick: (() -> Unit)? = null,
    onSaveToPlaylist: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    showMusicBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val avatarMap by avatarRepo.avatars.collectAsState()
    val infoMap by avatarRepo.channelInfo.collectAsState()
    val key = avatarRepo.keyFor(item)
    val avatarUrl = remember(key, avatarMap) { avatarRepo.getCached(item) }
    val resolvedMeta = remember(item.videoId, infoMap) {
        item.videoId?.let { infoMap["v:$it"] }
    }
    val effectiveChannelId = item.channelId?.takeIf { it.isNotBlank() } ?: resolvedMeta?.channelId

    LaunchedEffect(item.id) {
        avatarRepo.requestAvatar(item)
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var likedLocally by remember(item.id) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(bottom = 18.dp)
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
                modifier = Modifier.matchParentSize()
            )

            if (item.isPlaylist) {
                val isMix = item.playlistId?.startsWith("RD") == true ||
                    item.title.startsWith("Mix", ignoreCase = true)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isMix) Icons.Default.GraphicEq else Icons.Default.PlaylistPlay,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isMix) "Mix" else (item.durationText?.takeIf { it.isNotBlank() } ?: "Playlist"),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else if (item.isLive || !item.durationText.isNullOrBlank()) {
                val badgeBg = if (item.isLive) YouTubePalette.Red else Color.Black.copy(alpha = 0.78f)
                val label = if (item.isLive) "LIVE" else item.durationText.orEmpty()
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showMusicBadge && !item.isLive) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                        }
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            ThumbnailWatchProgressBar(
                item = item,
                modifier = Modifier.align(Alignment.BottomStart)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 6.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))

            val rawSub = item.subtitle.trim()
            val subTokens = remember(rawSub) {
                rawSub.split(Regex("""\s*[•·]\s*|[\s\u00A0]{2,}"""))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            }
            fun isLikelyStatToken(tok: String): Boolean {
                val lower = tok.lowercase()
                return lower.contains("view") ||
                    lower.contains("lakh") ||
                    lower.contains("crore") ||
                    lower.contains("watching") ||
                    lower.contains("subscriber") ||
                    lower.contains("ago") ||
                    lower.matches(Regex("""[\d.,]+\s*[kmb]?"""))
            }
            val safeItemAuthor = item.author?.trim()?.takeIf { it.isNotBlank() && !isLikelyStatToken(it) }
            val safeResolvedAuthor = resolvedMeta?.author?.trim()?.takeIf { it.isNotBlank() && !isLikelyStatToken(it) }
            val extractedAuthor = if (item.channelId.isNullOrBlank() && safeResolvedAuthor != null) {
                safeResolvedAuthor
            } else {
                safeItemAuthor ?: safeResolvedAuthor ?: subTokens.firstOrNull()?.takeIf { !isLikelyStatToken(it) }
            }
            val statsOnly = cleanMetadataLine(rawSub, extractedAuthor)
            val displayAuthor = extractedAuthor?.let { rawAuthor ->
                val trimmed = rawAuthor.trim()
                if (trimmed.contains("•") || trimmed.contains("·")) {
                    trimmed
                } else {
                    val cleanHandle = trimmed.trimStart('@').replace(" ", "")
                    if (cleanHandle.isNotEmpty()) "@$cleanHandle" else trimmed
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = !effectiveChannelId.isNullOrBlank() && onChannelClick != null) {
                            effectiveChannelId?.let { onChannelClick?.invoke(it) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (!avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = extractedAuthor ?: item.author,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        val initial = extractedAuthor?.trim()?.firstOrNull()?.uppercaseChar()?.toString()
                        if (initial != null) {
                            Text(
                                text = initial,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    if (!displayAuthor.isNullOrBlank()) {
                        Text(
                            text = displayAuthor,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (statsOnly.isNotBlank()) {
                        Text(
                            text = "▷ $statsOnly",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Inline modern YouTube feed quick-actions: Like, Comment, Save, More
                if (onQuickLike != null && !item.videoId.isNullOrBlank()) {
                    IconButton(
                        onClick = {
                            likedLocally = !likedLocally
                            onQuickLike()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (likedLocally) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = "Like",
                            tint = if (likedLocally) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                if (onCommentClick != null && !item.videoId.isNullOrBlank()) {
                    IconButton(
                        onClick = onCommentClick,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Comments",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                if (onSaveToPlaylist != null && !item.videoId.isNullOrBlank()) {
                    IconButton(
                        onClick = onSaveToPlaylist,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = {
                            if (onMoreClick != null) {
                                onMoreClick()
                            } else {
                                menuExpanded = true
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        if (onSaveToPlaylist != null && !item.videoId.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text("Save to playlist") },
                                onClick = {
                                    menuExpanded = false
                                    onSaveToPlaylist()
                                }
                            )
                        }
                        if (!effectiveChannelId.isNullOrBlank() && onChannelClick != null) {
                            DropdownMenuItem(
                                text = { Text("Go to channel") },
                                onClick = {
                                    menuExpanded = false
                                    onChannelClick(effectiveChannelId)
                                }
                            )
                        }
                        if (onShare != null && !item.videoId.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                onClick = {
                                    menuExpanded = false
                                    onShare()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CompactVideoRow(
    item: VideoCardItem,
    onClick: () -> Unit,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = if (onMoreClick != null) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .width(156.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            if (item.isLive || !item.durationText.isNullOrBlank()) {
                val badgeBg = if (item.isLive) YouTubePalette.Red else Color.Black.copy(alpha = 0.8f)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(badgeBg)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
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

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val dedupMeta = buildCompactMetadata(item.author, item.subtitle)
            if (dedupMeta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = dedupMeta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onMoreClick != null) {
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsBottomSheet(
    item: VideoCardItem,
    onDismiss: () -> Unit,
    onPlayNextInQueue: () -> Unit,
    onPlayLastInQueue: () -> Unit,
    onSaveToWatchLater: () -> Unit,
    onSaveToPlaylist: () -> Unit,
    onGoToChannel: ((String) -> Unit)? = null,
    onShare: () -> Unit,
    onNotInterested: () -> Unit,
    onDontRecommendChannel: () -> Unit
) {
    val effectiveChannelId = item.channelId?.takeIf { it.isNotBlank() }
    val hasChannelInfo = effectiveChannelId != null || !item.author.isNullOrBlank()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF212121),
        contentColor = Color.White
    ) {
        val itemColors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = Color.White,
            leadingIconColor = Color.White
        )
        Column(modifier = Modifier.padding(bottom = 20.dp)) {
            if (!item.videoId.isNullOrBlank()) {
                ListItem(
                    headlineContent = { Text("Play next in queue", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Default.PlaylistPlay, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onPlayNextInQueue()
                        onDismiss()
                    }
                )
                ListItem(
                    headlineContent = { Text("Play last in queue", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Default.PlaylistAdd, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onPlayLastInQueue()
                        onDismiss()
                    }
                )
                ListItem(
                    headlineContent = { Text("Save to Watch Later", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Outlined.WatchLater, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onSaveToWatchLater()
                        onDismiss()
                    }
                )
                ListItem(
                    headlineContent = { Text("Save to playlist", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onSaveToPlaylist()
                        onDismiss()
                    }
                )
            }
            if (effectiveChannelId != null && onGoToChannel != null) {
                ListItem(
                    headlineContent = { Text("Go to channel", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Outlined.AccountCircle, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onDismiss()
                        onGoToChannel(effectiveChannelId)
                    }
                )
            }
            if (!item.videoId.isNullOrBlank()) {
                ListItem(
                    headlineContent = { Text("Share", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Outlined.Share, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onDismiss()
                        onShare()
                    }
                )
                ListItem(
                    headlineContent = { Text("Not interested", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Outlined.Block, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onNotInterested()
                        onDismiss()
                    }
                )
            }
            if (hasChannelInfo) {
                ListItem(
                    headlineContent = { Text("Don't recommend channel", fontSize = 15.sp) },
                    leadingContent = { Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable {
                        onDontRecommendChannel()
                        onDismiss()
                    }
                )
            }
        }
    }
}

internal fun cleanMetadataLine(rawSubtitle: String, author: String?): String {
    if (rawSubtitle.isBlank()) return ""
    val normalizedAuthor = author?.trim().orEmpty()
    val tokens = rawSubtitle.split(Regex("""\s*[•·]\s*|[\s\u00A0]{2,}"""))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val filtered = mutableListOf<String>()
    val seenLower = mutableSetOf<String>()
    tokens.forEach { tok ->
        val low = tok.lowercase()
        val isDupAuthor = normalizedAuthor.isNotEmpty() &&
            (low == normalizedAuthor.lowercase() ||
                low.trimStart('@') == normalizedAuthor.trimStart('@').lowercase() ||
                low.replace(" ", "") == "@${normalizedAuthor.trimStart('@').lowercase().replace(" ", "")}")
        if (!isDupAuthor && seenLower.add(low)) {
            filtered.add(tok)
        }
    }
    return filtered.joinToString("  ")
}

@Composable
fun ChannelSearchCard(
    item: VideoCardItem,
    avatarRepo: ChannelAvatarRepository,
    isSubscribed: Boolean,
    onClick: () -> Unit,
    onToggleSubscribe: () -> Unit,
    modifier: Modifier = Modifier
) {
    val avatarMap by avatarRepo.avatars.collectAsState()
    val cachedAvatar = remember(item.channelId, avatarMap) {
        item.thumbnailUrl?.takeIf { it.isNotBlank() } ?: avatarRepo.getCached(item)
    }
    val cleanSub = remember(item.subtitle, item.author) {
        val raw = item.subtitle.ifBlank { item.author.orEmpty() }.trim()
        val tokens = raw.split(Regex("""\s*[•·]\s*|[\s\u00A0]{2,}"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { tok -> if (tok.startsWith("@@")) tok.drop(1) else tok }
        if (tokens.isNotEmpty()) tokens.joinToString(" · ") else raw.replace("@@", "@")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (!cachedAvatar.isNullOrBlank()) {
                AsyncImage(
                    model = cachedAvatar,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Text(
                    text = item.title.firstOrNull()?.uppercase() ?: "C",
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (cleanSub.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = cleanSub,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        val subBg = if (isSubscribed) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.onBackground
        val subFg = if (isSubscribed) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.background
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(subBg)
                .clickable(onClick = onToggleSubscribe)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isSubscribed) "Subscribed" else "Subscribe",
                color = subFg,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun buildCompactMetadata(author: String?, rawSubtitle: String): String {
    val cleanAuthor = author?.trim()?.takeIf { it.isNotBlank() }
    val rest = cleanMetadataLine(rawSubtitle, cleanAuthor)
    return listOfNotNull(cleanAuthor, rest.takeIf { it.isNotBlank() }).joinToString(" · ")
}

@Composable
fun ShortsHomeGridSection(
    shorts: List<VideoCardItem>,
    onShortClick: (Int) -> Unit,
    onShortMoreClick: (VideoCardItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridItems = shorts.take(4)
    if (gridItems.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(YouTubePalette.Red),
                contentAlignment = Alignment.Center
            ) {
                ShortsNavIcon(filled = true, tint = Color.White, size = 16.dp)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Shorts",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            gridItems.chunked(2).forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEachIndexed { colIdx, item ->
                        val flatIdx = rowIdx * 2 + colIdx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.62f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onShortClick(flatIdx) }
                        ) {
                            AsyncImage(
                                model = item.thumbnailUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(92.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f))
                                        )
                                    )
                            )
                            IconButton(
                                onClick = { onShortMoreClick(item) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "More options",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                            )
                        }
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
