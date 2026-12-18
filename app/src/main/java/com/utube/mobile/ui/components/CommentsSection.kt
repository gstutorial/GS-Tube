package com.utube.mobile.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.utube.mobile.engine.CommentUi
import com.utube.mobile.ui.UTubeViewModel
import kotlinx.coroutines.launch

@Composable
fun YouTubeCommentsSheetContent(
    vm: UTubeViewModel,
    includeTimestampChip: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    emptyText: String = "No comments available for this video."
) {
    val state by vm.playerController.state.collectAsState()
    val signInState by vm.signIn.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var selectedSort by remember(state.currentVideo?.videoId) { mutableStateOf("Top") }
    var draftText by remember(state.currentVideo?.videoId) { mutableStateOf("") }
    var replyingToHandle by remember(state.currentVideo?.videoId) { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var showGuidelineInfo by remember { mutableStateOf(false) }

    val countBadge = remember(state.comments.size, state.nextCommentsKey) {
        when {
            state.comments.isEmpty() -> ""
            state.nextCommentsKey != null -> "${state.comments.size}+"
            else -> "${state.comments.size}"
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
    ) {
        // Drag handle pill matching Official YouTube Comments sheet
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
            )
        }

        // Header row: Comments + count + (i) info + X close
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Comments",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (countBadge.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = countBadge,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showGuidelineInfo = !showGuidelineInfo }) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "Comments info",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close comments",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Sort pills row: Top | Newest
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("Top", "Newest").forEach { sortLabel ->
                val active = selectedSort == sortLabel
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    },
                    modifier = Modifier.clickable {
                        if (selectedSort != sortLabel) {
                            selectedSort = sortLabel
                            vm.playerController.selectCommentSort(sortLabel)
                        }
                    }
                ) {
                    Text(
                        text = sortLabel,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (active) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

        // Community guidelines banner (matching Official YouTube sheet)
        val bannerText = buildAnnotatedString {
            append("Remember to keep comments respectful by following the YouTube Community Guidelines. ")
            withStyle(SpanStyle(color = Color(0xFF3EA6FF), fontWeight = FontWeight.Medium)) {
                append("Learn more")
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f))
                .clickable { showGuidelineInfo = !showGuidelineInfo }
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = bannerText,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showGuidelineInfo) {
            Text(
                text = "Be respectful in discussions. Likes, dislikes, sorting & replies sync directly via YouTube.",
                fontSize = 12.sp,
                color = Color(0xFF3EA6FF),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
        Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            if (state.comments.isEmpty() && state.commentsLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp))
                    }
                }
            } else if (state.comments.isEmpty()) {
                item {
                    Text(
                        text = emptyText,
                        modifier = Modifier.padding(20.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(state.comments, key = { it.id }) { comment ->
                    CommentThreadCard(
                        comment = comment,
                        onToggleLike = { vm.playerController.toggleCommentLike(comment) },
                        onToggleDislike = { vm.playerController.toggleCommentDislike(comment) },
                        onReplyClick = { handle ->
                            replyingToHandle = handle
                            if (!draftText.startsWith("$handle ")) {
                                draftText = "$handle "
                            }
                        },
                        onLoadReplies = { key -> vm.playerController.loadCommentReplies(key) }
                    )
                    Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f))
                }
                state.nextCommentsKey?.let { key ->
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.commentsLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                TextButton(onClick = { vm.playerController.loadComments(key, reset = false) }) {
                                    Text("Load more comments", color = Color(0xFF3EA6FF))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pinned Official YouTube bottom Comment composer
        Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (!replyingToHandle.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Replying to $replyingToHandle",
                        fontSize = 11.5.sp,
                        color = Color(0xFF3EA6FF),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Cancel",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable {
                            replyingToHandle = null
                        }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val account = signInState.selectedAccount
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (!account?.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = account?.avatarUrl,
                            contentDescription = account?.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = account?.name?.firstOrNull()?.uppercase() ?: "U",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (draftText.isEmpty()) {
                        Text(
                            text = "Add a comment...",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        singleLine = false,
                        maxLines = 4,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(Color(0xFF3EA6FF)),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (includeTimestampChip && state.positionMs > 0L) {
                    Spacer(Modifier.width(6.dp))
                    val ts = formatShortTimestamp(state.positionMs)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier
                            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                            .clickable {
                                val prefix = if (draftText.isBlank() || draftText.endsWith(" ")) "" else " "
                                draftText = "$draftText$prefix$ts "
                            }
                    ) {
                        Text(
                            text = ts,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }
                if (draftText.isNotBlank()) {
                    IconButton(
                        enabled = !isSubmitting,
                        onClick = {
                            val textToSend = draftText.trim()
                            if (textToSend.isNotEmpty()) {
                                isSubmitting = true
                                scope.launch {
                                    val result = vm.playerController.postComment(textToSend)
                                    isSubmitting = false
                                    if (result.success) {
                                        draftText = ""
                                        replyingToHandle = null
                                        Toast.makeText(context, "Comment posted", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Send,
                                contentDescription = "Send comment",
                                tint = Color(0xFF3EA6FF)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentThreadCard(
    comment: CommentUi,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onReplyClick: (String) -> Unit,
    onLoadReplies: suspend (String) -> Pair<List<CommentUi>, String?>
) {
    var expandedText by remember(comment.id) { mutableStateOf(false) }
    var repliesExpanded by remember(comment.id) { mutableStateOf(false) }
    var repliesLoading by remember(comment.id) { mutableStateOf(false) }
    var repliesList by remember(comment.id) { mutableStateOf<List<CommentUi>>(emptyList()) }
    val scope = rememberCoroutineScope()

    val handle = remember(comment.author) {
        val raw = comment.author.trim()
        if (raw.isBlank()) "@user"
        else if (raw.startsWith("@")) raw
        else "@${raw.replace(" ", "")}"
    }
    val hasRepliesThread = !comment.nestedKey.isNullOrBlank()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Left Avatar + vertical reply connector line (matching yt_comments.png)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!comment.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = comment.avatarUrl,
                        contentDescription = comment.author,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = comment.author.trimStart('@').firstOrNull()?.uppercase() ?: "U",
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (hasRepliesThread) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(1.2.dp)
                        .weight(1f, fill = true)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            val metaHeader = listOfNotNull(
                handle,
                comment.publishedDate?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            Text(
                text = metaHeader,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            val isLong = comment.message.length > 160 || comment.message.count { it == '\n' } >= 4
            Text(
                text = comment.message,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (expandedText) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis
            )
            if (isLong) {
                Text(
                    text = if (expandedText) "Show less" else "Read more",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable { expandedText = !expandedText }
                )
            }

            Spacer(Modifier.height(9.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(onClick = onToggleLike)
                ) {
                    Icon(
                        imageVector = if (comment.isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = "Like comment",
                        tint = if (comment.isLiked) Color(0xFF3EA6FF) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    comment.likeCount?.takeIf { it.isNotBlank() }?.let { likes ->
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = likes,
                            fontSize = 12.sp,
                            color = if (comment.isLiked) Color(0xFF3EA6FF) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (comment.isDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                    contentDescription = "Dislike comment",
                    tint = if (comment.isDisliked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable(onClick = onToggleDislike)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { onReplyClick(handle) }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChatBubbleOutline,
                        contentDescription = "Reply",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    comment.replyCount?.takeIf { it.isNotBlank() && it != "0" }?.let { rc ->
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = rc.replace("replies", "", ignoreCase = true)
                                .replace("reply", "", ignoreCase = true).trim(),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (hasRepliesThread) {
                val key = comment.nestedKey!!
                val repliesLabel = comment.replyCount?.takeIf { it.isNotBlank() }
                    ?.let { r -> if (r.contains("repl", ignoreCase = true)) r else "$r replies" }
                    ?: "View replies"
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        if (repliesExpanded) {
                            repliesExpanded = false
                        } else {
                            repliesExpanded = true
                            if (repliesList.isEmpty() && !repliesLoading) {
                                repliesLoading = true
                                scope.launch {
                                    val (loaded, _) = onLoadReplies(key)
                                    repliesList = loaded
                                    repliesLoading = false
                                }
                            }
                        }
                    }
                ) {
                    Text(
                        text = if (repliesExpanded) "Hide replies" else repliesLabel,
                        color = Color(0xFF3EA6FF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        imageVector = if (repliesExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Color(0xFF3EA6FF),
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (repliesExpanded) {
                    if (repliesLoading) {
                        Spacer(Modifier.height(8.dp))
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        repliesList.forEach { rep ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!rep.avatarUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = rep.avatarUrl,
                                            contentDescription = rep.author,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = rep.author.trimStart('@').firstOrNull()?.uppercase() ?: "U",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = listOfNotNull(
                                            rep.author.takeIf { it.isNotBlank() },
                                            rep.publishedDate?.takeIf { it.isNotBlank() }
                                        ).joinToString(" · "),
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = rep.message,
                                        fontSize = 13.sp,
                                        lineHeight = 17.5.sp,
                                        color = MaterialTheme.colorScheme.onSurface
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

private fun formatShortTimestamp(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
