package com.gstube.tv.ui.player

import android.view.KeyEvent
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.gstube.tv.engine.FeedShelf
import com.gstube.tv.engine.HomeCategory
import com.gstube.tv.engine.PlayerUiState
import com.gstube.tv.engine.TvRepeatMode
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.player.TvPlayerController
import com.gstube.tv.ui.components.TvShelfRow
import com.gstube.tv.ui.components.TvVideoCard
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PlayerSideDrawer {
    NONE, DESCRIPTION, COMMENTS, SETTINGS
}

@Composable
fun TvWatchPlayerOverlay(
    state: PlayerUiState,
    controller: TvPlayerController,
    fallbackRecommended: List<VideoCardItem> = emptyList(),
    fallbackShelves: List<FeedShelf> = emptyList(),
    extraRelatedShelves: List<FeedShelf> = emptyList(),
    isLoadingMoreRelated: Boolean = false,
    onLoadMoreRelated: (List<String>) -> Unit = {},
    onPrefetchCard: (VideoCardItem) -> Unit = {},
    onRequestPip: () -> Unit,
    onOpenChannel: (String, String, String?) -> Unit,
    onClosePlayer: () -> Unit
) {
    // Instant fullscreen on open: no bottom clutter blocking video; brief title fade + full HUD on OK / UP / LEFT / RIGHT
    var hudVisible by remember { mutableStateOf(false) }
    var briefTitleVisible by remember { mutableStateOf(true) }
    var playerScrolledDown by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var activeDrawer by remember { mutableStateOf(PlayerSideDrawer.NONE) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubTargetMs by remember { mutableLongStateOf(0L) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    var returnFocusDrawer by remember { mutableStateOf(PlayerSideDrawer.NONE) }
    var firstDrawerItemFocused by remember(activeDrawer) { mutableStateOf(false) }
    var lastDrawerItemFocused by remember(activeDrawer) { mutableStateOf(false) }

    val rootFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val seekerFocus = remember { FocusRequester() }
    val relatedFirstFocus = remember { FocusRequester() }
    val drawerFirstFocus = remember { FocusRequester() }
    val commentsBtnFocus = remember { FocusRequester() }
    val settingsBtnFocus = remember { FocusRequester() }
    var rootDirectFocus by remember { mutableStateOf(false) }

    fun touchHud() {
        hudVisible = true
        briefTitleVisible = false
        lastInteractionMs = System.currentTimeMillis()
    }

    fun closeDrawerAndRestoreButton() {
        val prev = activeDrawer
        returnFocusDrawer = prev
        activeDrawer = PlayerSideDrawer.NONE
        touchHud()
    }

    LaunchedEffect(state.currentVideo?.videoId) {
        hudVisible = false
        playerScrolledDown = false
        activeDrawer = PlayerSideDrawer.NONE
        isScrubbing = false
        briefTitleVisible = true
        runCatching { rootFocus.requestFocus() }
        delay(2_400L)
        briefTitleVisible = false
    }

    LaunchedEffect(state.remoteActionNonce) {
        if (state.remoteActionNonce > 0 && !state.isInPip && !playerScrolledDown) {
            touchHud()
        }
    }

    LaunchedEffect(hudVisible, playerScrolledDown, activeDrawer, state.isInPip) {
        if (state.isInPip) return@LaunchedEffect
        when {
            playerScrolledDown -> {
                repeat(18) {
                    withFrameNanos {}
                    if (runCatching { relatedFirstFocus.requestFocus() }.isSuccess) return@LaunchedEffect
                }
            }
            activeDrawer != PlayerSideDrawer.NONE -> {
                repeat(16) {
                    withFrameNanos {}
                    if (runCatching { drawerFirstFocus.requestFocus() }.isSuccess) return@LaunchedEffect
                }
            }
            hudVisible && activeDrawer == PlayerSideDrawer.NONE -> {
                val targetBtn = when (returnFocusDrawer) {
                    PlayerSideDrawer.COMMENTS -> commentsBtnFocus
                    PlayerSideDrawer.SETTINGS -> settingsBtnFocus
                    else -> playPauseFocus
                }
                returnFocusDrawer = PlayerSideDrawer.NONE
                repeat(18) {
                    withFrameNanos {}
                    if (runCatching { targetBtn.requestFocus() }.isSuccess) return@LaunchedEffect
                }
            }
            !hudVisible && !playerScrolledDown && activeDrawer == PlayerSideDrawer.NONE -> {
                runCatching { rootFocus.requestFocus() }
            }
        }
    }

    LaunchedEffect(activeDrawer, state.comments.size) {
        if (!state.isInPip && activeDrawer == PlayerSideDrawer.COMMENTS && state.comments.isNotEmpty()) {
            repeat(6) {
                withFrameNanos {}
                if (runCatching { drawerFirstFocus.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(hudVisible, lastInteractionMs, state.isPlaying, activeDrawer, isScrubbing, playerScrolledDown) {
        if (hudVisible && state.isPlaying && activeDrawer == PlayerSideDrawer.NONE && !isScrubbing && !playerScrolledDown) {
            delay(5_000L)
            if (System.currentTimeMillis() - lastInteractionMs >= 4_900L && !playerScrolledDown) {
                hudVisible = false
                runCatching { rootFocus.requestFocus() }
            }
        }
    }

    LaunchedEffect(savedMessage) {
        if (savedMessage != null) {
            delay(2_200L)
            savedMessage = null
        }
    }

    val curVideo = state.currentVideo ?: return
    val details = state.details
    val activeCategory = if (state.isMusicMode) HomeCategory.MUSIC else state.contentCategory
    val upNextList = remember(state.queueVideos, state.currentQueueIndex, details?.suggestions, activeCategory) {
        val raw = if (state.queueVideos.size > 1) {
            state.queueVideos.filterIndexed { i, _ -> i != state.currentQueueIndex }
        } else details?.suggestions.orEmpty()
        raw.filter { !it.isPlaylist && !it.isShorts && !it.isChannel && !it.videoId.isNullOrBlank() }
    }
    val relatedShelves: List<FeedShelf> = remember(upNextList, details, fallbackRecommended, fallbackShelves, extraRelatedShelves, activeCategory) {
        buildList<FeedShelf> {
            val seenIds = mutableSetOf<String>()
            curVideo.videoId?.let { seenIds.add(it) }

            val upNextTitle = when (activeCategory) {
                HomeCategory.MUSIC -> "Up Next • Songs"
                HomeCategory.KIDS -> "Up Next for Kids"
                HomeCategory.NEWS -> "Up Next • News"
                else -> "Up Next"
            }
            if (upNextList.isNotEmpty()) {
                val upItems = upNextList.filter { it.videoId != null && seenIds.add(it.videoId) }
                if (upItems.isNotEmpty()) {
                    add(FeedShelf(upNextTitle, upItems, null))
                }
            }

            details?.suggestionShelves.orEmpty().drop(1).forEach { grp ->
                val filtered = grp.items.filter { !it.isChannel && !it.isPlaylist && !it.isShorts && it.videoId != null && seenIds.add(it.videoId) }
                if (filtered.isNotEmpty()) {
                    add(FeedShelf(grp.title.ifBlank { "Related videos" }, filtered, null))
                }
            }

            if (activeCategory != HomeCategory.MUSIC) {
                val byAuthor = details?.suggestions.orEmpty().filter {
                    !details?.author.isNullOrBlank() && it.author.equals(details?.author, ignoreCase = true) &&
                        !it.isPlaylist && !it.isShorts && it.videoId != null && seenIds.add(it.videoId)
                }.distinctBy { it.videoId ?: it.id }
                if (byAuthor.size >= 2) {
                    add(FeedShelf("More from ${details?.author}", byAuthor, null))
                }
            }

            val moreRec = (details?.suggestions.orEmpty() + fallbackRecommended)
                .filter { !it.isChannel && !it.isPlaylist && !it.isShorts && it.videoId != null && seenIds.add(it.videoId) }
            if (moreRec.isNotEmpty()) {
                val moreTitle = when (activeCategory) {
                    HomeCategory.MUSIC -> "More Music Songs"
                    HomeCategory.KIDS -> "More for Kids"
                    HomeCategory.NEWS -> "More News"
                    else -> "Recommended"
                }
                add(FeedShelf(moreTitle, moreRec, null))
            }

            fallbackShelves.forEach { fb ->
                val fbItems = fb.items.filter {
                    !it.isChannel && !it.isPlaylist && !it.isShorts && it.videoId != null && seenIds.add(it.videoId)
                }
                if (fbItems.size >= 3) {
                    add(FeedShelf(fb.title.ifBlank { "You might also like" }, fbItems, null))
                }
            }

            extraRelatedShelves.forEach { ex ->
                val exItems = ex.items.filter {
                    !it.isChannel && !it.isPlaylist && !it.isShorts && it.videoId != null && seenIds.add(it.videoId)
                }
                if (exItems.isNotEmpty()) {
                    add(FeedShelf(ex.title.ifBlank { "More to watch" }, exItems, null))
                }
            }
        }
    }

    val relatedShownIds = remember(relatedShelves) {
        relatedShelves.flatMap { sh -> sh.items.mapNotNull { it.videoId } }
    }

    fun openRelatedView() {
        if (relatedShelves.isNotEmpty()) {
            // Anchor focus on rootFocus BEFORE hiding HUD so focus never leaks behind player
            runCatching { rootFocus.requestFocus() }
            playerScrolledDown = true
            hudVisible = false
            activeDrawer = PlayerSideDrawer.NONE
        } else {
            touchHud()
        }
    }

    fun returnToHudFromRelated() {
        runCatching { rootFocus.requestFocus() }
        playerScrolledDown = false
        touchHud()
    }

    BackHandler(enabled = state.isPlayerOpen && !state.isInPip) {
        when {
            activeDrawer != PlayerSideDrawer.NONE -> closeDrawerAndRestoreButton()
            playerScrolledDown -> returnToHudFromRelated()
            hudVisible -> {
                hudVisible = false
                runCatching { rootFocus.requestFocus() }
            }
            else -> onClosePlayer()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onFocusChanged { rootDirectFocus = it.isFocused }
            .focusable(enabled = activeDrawer == PlayerSideDrawer.NONE && !playerScrolledDown)
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    val kc = ev.nativeKeyEvent.keyCode
                    if (activeDrawer != PlayerSideDrawer.NONE && !state.isInPip) {
                        touchHud()
                        when (kc) {
                            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_LEFT -> {
                                closeDrawerAndRestoreButton()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> return@onPreviewKeyEvent true
                        }
                    }
                    if (kc == KeyEvent.KEYCODE_BACK) {
                        if (playerScrolledDown) {
                            returnToHudFromRelated()
                            return@onPreviewKeyEvent true
                        }
                        if (hudVisible && !state.isInPip) {
                            hudVisible = false
                            runCatching { rootFocus.requestFocus() }
                            return@onPreviewKeyEvent true
                        }
                        onClosePlayer()
                        return@onPreviewKeyEvent true
                    }

                    // Fullscreen remote handling: rootFocus stays permanently focused so keys NEVER leak behind player!
                    if (!hudVisible && !playerScrolledDown && !state.isInPip) {
                        when (kc) {
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                touchHud()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                touchHud()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                openRelatedView()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                touchHud()
                                controller.seekBy(10_000L)
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                touchHud()
                                controller.seekBy(-10_000L)
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_SPACE -> {
                                controller.togglePlayPause()
                                touchHud()
                                return@onPreviewKeyEvent true
                            }
                        }
                    } else if (playerScrolledDown && rootDirectFocus && !state.isInPip) {
                        // Safety fallback if focus momentarily lands on rootFocus while Related is open
                        when (kc) {
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                returnToHudFromRelated()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT -> {
                                runCatching { relatedFirstFocus.requestFocus() }
                                return@onPreviewKeyEvent true
                            }
                        }
                    } else if (hudVisible && !playerScrolledDown && activeDrawer == PlayerSideDrawer.NONE && !state.isInPip) {
                        lastInteractionMs = System.currentTimeMillis()
                        if (rootDirectFocus) {
                            when (kc) {
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    openRelatedView()
                                    return@onPreviewKeyEvent true
                                }
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    runCatching { seekerFocus.requestFocus() }
                                    return@onPreviewKeyEvent true
                                }
                                KeyEvent.KEYCODE_DPAD_CENTER,
                                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    runCatching { playPauseFocus.requestFocus() }
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }
                    }
                }
                false
            }
    ) {
        // Hardware zero-copy SurfaceView for ultra-smooth 1080p/4K playback
        val aspect = if (state.videoWidth > 0 && state.videoHeight > 0) {
            (state.videoWidth.toFloat() / state.videoHeight.toFloat()).coerceIn(0.45f, 2.5f)
        } else {
            16f / 9f
        }
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).also { sv -> controller.attachSurfaceView(sv) }
            },
            update = { sv -> controller.attachSurfaceView(sv) },
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize()
                .aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1.2f)
        )

        // Instant fullscreen visual thumbnail until first decoded hardware frame renders
        if (!state.hasFirstFrame && !curVideo.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = curVideo.thumbnailUrl,
                contentDescription = curVideo.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color(0x55000000)))
        }

        // Brief sleek non-blocking top title banner on instant fullscreen launch
        AnimatedVisibility(
            visible = briefTitleVisible && !hudVisible && !playerScrolledDown && !state.isInPip,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xC0000000), Color.Transparent)))
                    .padding(horizontal = 44.dp, vertical = 28.dp)
            ) {
                Column {
                    Text(
                        text = details?.title ?: curVideo.title,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val authorTxt = details?.author ?: curVideo.author
                    if (!authorTxt.isNullOrBlank()) {
                        Text(authorTxt, color = Color(0xFFD4D4D8), fontSize = 14.sp)
                    }
                }
            }
        }

        // Captions overlay
        val cue = state.activeCueText
        if (!cue.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (hudVisible && !state.isInPip) 210.dp else 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xB8000000))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(cue, color = Color.White, fontSize = if (state.isInPip) 11.sp else 18.sp, textAlign = TextAlign.Center)
            }
        }

        if (state.isLoadingSource || state.isBuffering) {
            CircularProgressIndicator(
                color = TvColors.Red,
                modifier = Modifier.align(Alignment.Center).size(48.dp)
            )
        }

        // SponsorBlock / Save toast pill
        val bannerToast = savedMessage ?: state.activeSponsorSkipHint
        if (!bannerToast.isNullOrBlank() && !state.isInPip) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 28.dp, end = 36.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC18181D))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(bannerToast, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Official YouTube TV style HUD Overlay (lightweight instant toggle, zero slide lag; unmounted when drawer open so focus stays trapped in drawer)
        if (hudVisible && !playerScrolledDown && !state.isInPip && activeDrawer == PlayerSideDrawer.NONE) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top gradient + Title / Channel / Views / Age
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0xD8000000), Color.Transparent)))
                        .padding(start = 44.dp, end = 220.dp, top = 34.dp, bottom = 52.dp)
                ) {
                    Text(
                        text = details?.title ?: curVideo.title,
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    val subMeta = listOfNotNull(
                        details?.author ?: curVideo.author,
                        details?.viewCount?.let { v -> if (v.contains("view", ignoreCase = true)) v else "$v views" },
                        details?.publishedDate,
                        if (state.isMusicMode) "Music Mode" else null
                    ).joinToString(" • ")
                    Text(subMeta, color = Color(0xFFD4D4D8), fontSize = 15.sp)
                }

                // Bottom scrim + Timeline + Control bar + Up Next shelf
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xC8000000), Color(0xF008080A))
                            )
                        )
                        .padding(top = 48.dp, bottom = 18.dp)
                ) {
                    // Scrubber row + floating storyboard thumbnail when scrubbing (matches 18_player_top_focus.png)
                    val durMs = state.durationMs.coerceAtLeast(1L)
                    val shownPosMs = if (isScrubbing) scrubTargetMs else state.positionMs
                    val progressFrac = (shownPosMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                    val bufFrac = (state.bufferedMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

                    if (isScrubbing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 44.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(Modifier.weight(progressFrac.coerceAtLeast(0.01f)))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .width(196.dp)
                                        .height(110.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF18181D))
                                        .border(2.dp, Color.White, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = curVideo.thumbnailUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(formatDurationMs(shownPosMs), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.weight((1f - progressFrac).coerceAtLeast(0.01f)))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 44.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(formatDurationMs(shownPosMs), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(formatDurationMs(state.durationMs), color = Color(0xFFD4D4D8), fontSize = 13.sp)
                    }

                    Spacer(Modifier.height(6.dp))

                    var seekerFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 44.dp)
                            .height(18.dp)
                            .focusRequester(seekerFocus)
                            .onFocusChanged {
                                seekerFocused = it.isFocused
                                if (!it.isFocused && isScrubbing) {
                                    controller.seekTo(scrubTargetMs)
                                    isScrubbing = false
                                }
                            }
                            .focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                    touchHud()
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP -> {
                                            // Anchor safely at top of HUD progress bar so repeated UP presses never escape/lock
                                            return@onPreviewKeyEvent true
                                        }
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            runCatching { playPauseFocus.requestFocus() }
                                            return@onPreviewKeyEvent true
                                        }
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            if (!isScrubbing) scrubTargetMs = state.positionMs
                                            isScrubbing = true
                                            scrubTargetMs = (scrubTargetMs + 10_000L).coerceAtMost(durMs)
                                            return@onPreviewKeyEvent true
                                        }
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            if (!isScrubbing) scrubTargetMs = state.positionMs
                                            isScrubbing = true
                                            scrubTargetMs = (scrubTargetMs - 10_000L).coerceAtLeast(0L)
                                            return@onPreviewKeyEvent true
                                        }
                                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                            if (isScrubbing) {
                                                controller.seekTo(scrubTargetMs)
                                                isScrubbing = false
                                            } else {
                                                controller.togglePlayPause()
                                            }
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                }
                                false
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (seekerFocused) 6.dp else 4.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0x44FFFFFF))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(bufFrac)
                                    .fillMaxHeight()
                                    .background(Color(0x66FFFFFF))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressFrac)
                                    .fillMaxHeight()
                                    .background(TvColors.Red)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Control row matching official YouTube TV (15_player_hud.png)
                    // Official button bar row (DPAD_DOWN jumps into full multi-row Related Videos browser!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 44.dp)
                            .onPreviewKeyEvent { ev ->
                                if (activeDrawer == PlayerSideDrawer.NONE &&
                                    ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                                ) {
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP -> {
                                            touchHud()
                                            runCatching { seekerFocus.requestFocus() }
                                            return@onPreviewKeyEvent true
                                        }
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            openRelatedView()
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                }
                                false
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Channel avatar, Description, Subscribe
                        var avFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF28282E))
                                .border(if (avFocused) 2.5.dp else 0.dp, Color.White, CircleShape)
                                .tvClickable(onFocusChange = { avFocused = it; if (it) touchHud() }) {
                                    val cid = details?.channelId ?: curVideo.channelId
                                    if (!cid.isNullOrBlank()) {
                                        onOpenChannel(cid, details?.author ?: curVideo.author ?: "Channel", details?.authorAvatarUrl)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val avUrl = details?.authorAvatarUrl
                            if (!avUrl.isNullOrBlank()) {
                                AsyncImage(model = avUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        PlayerTextPill("Description", active = activeDrawer == PlayerSideDrawer.DESCRIPTION) {
                            touchHud()
                            activeDrawer = if (activeDrawer == PlayerSideDrawer.DESCRIPTION) PlayerSideDrawer.NONE else PlayerSideDrawer.DESCRIPTION
                        }

                        Spacer(Modifier.width(8.dp))

                        val isSub = details?.isSubscribed == true
                        PlayerTextPill(if (isSub) "Subscribed" else "Subscribe", active = isSub) {
                            touchHud()
                            controller.toggleSubscribe()
                        }

                        Spacer(Modifier.weight(1f))

                        // Center: Prev / Play-Pause / Next / Repeat (SmartTube-style Repeat Off / Repeat 1 / Repeat All)
                        PlayerGlassIconBtn(Icons.Default.SkipPrevious, "Previous") {
                            touchHud()
                            controller.playPreviousIfAvailable()
                        }
                        Spacer(Modifier.width(12.dp))
                        PlayerGlassIconBtn(
                            icon = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            desc = if (state.isPlaying) "Pause" else "Play",
                            size = 54.dp,
                            modifier = Modifier.focusRequester(playPauseFocus)
                        ) {
                            touchHud()
                            controller.togglePlayPause()
                        }
                        Spacer(Modifier.width(12.dp))
                        PlayerGlassIconBtn(Icons.Default.SkipNext, "Next") {
                            touchHud()
                            controller.playNextIfAvailable()
                        }
                        Spacer(Modifier.width(10.dp))
                        PlayerGlassIconBtn(
                            icon = if (state.repeatMode == TvRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            desc = state.repeatMode.label,
                            active = state.repeatMode != TvRepeatMode.OFF,
                            size = 40.dp
                        ) {
                            touchHud()
                            val next = controller.cycleRepeatMode()
                            savedMessage = next.label
                        }

                        Spacer(Modifier.weight(1f))

                        // Right utility capsule 1: Like, Dislike, Comments, Save, Background Audio, PiP
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0x55202026))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PlayerGlassIconBtn(Icons.Default.ThumbUp, "Like", active = details?.likeStatus == 1, size = 38.dp) {
                                touchHud(); controller.toggleLike { savedMessage = it }
                            }
                            PlayerGlassIconBtn(Icons.Default.ThumbDown, "Dislike", active = details?.likeStatus == 2, size = 38.dp) {
                                touchHud(); controller.toggleDislike { savedMessage = it }
                            }
                            PlayerGlassIconBtn(
                                icon = Icons.Default.ChatBubbleOutline,
                                desc = "Comments",
                                active = activeDrawer == PlayerSideDrawer.COMMENTS,
                                size = 38.dp,
                                modifier = Modifier.focusRequester(commentsBtnFocus)
                            ) {
                                touchHud()
                                activeDrawer = if (activeDrawer == PlayerSideDrawer.COMMENTS) PlayerSideDrawer.NONE else PlayerSideDrawer.COMMENTS
                            }
                            PlayerGlassIconBtn(Icons.Default.BookmarkBorder, "Save to Watch later", size = 38.dp) {
                                touchHud()
                                controller.saveWatchLater { ok -> savedMessage = if (ok) "Saved to Watch later" else "Saved locally" }
                            }
                            PlayerGlassIconBtn(Icons.Default.Headphones, "Play Audio in Background", size = 38.dp) {
                                controller.setBackgroundAudioMode(true)
                            }
                            PlayerGlassIconBtn(Icons.Default.PictureInPictureAlt, "Picture-in-Picture", size = 38.dp) {
                                onRequestPip()
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        // Right utility capsule 2: CC, Settings
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0x55202026))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PlayerGlassIconBtn(Icons.Default.ClosedCaption, "Captions", active = state.selectedSubtitleLabel != "Off", size = 38.dp) {
                                touchHud()
                                val firstSub = state.subtitleTracks.firstOrNull()
                                if (state.selectedSubtitleLabel != "Off" || firstSub == null) controller.selectSubtitleTrack(null)
                                else controller.selectSubtitleTrack(firstSub)
                            }
                            PlayerGlassIconBtn(
                                icon = Icons.Default.Settings,
                                desc = "Player Settings",
                                active = activeDrawer == PlayerSideDrawer.SETTINGS,
                                size = 38.dp,
                                modifier = Modifier.focusRequester(settingsBtnFocus)
                            ) {
                                touchHud()
                                activeDrawer = if (activeDrawer == PlayerSideDrawer.SETTINGS) PlayerSideDrawer.NONE else PlayerSideDrawer.SETTINGS
                            }
                        }
                    }

                    // Bottom peeking Related shelf preview (lightweight non-focusable strip; DPAD_DOWN above opens full browser)
                    if (upNextList.isNotEmpty() && activeDrawer == PlayerSideDrawer.NONE) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 44.dp)
                                .height(104.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            upNextList.take(4).forEach { nextItem ->
                                Box(
                                    modifier = Modifier
                                        .width(216.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF1A1A1E))
                                ) {
                                    AsyncImage(
                                        model = nextItem.thumbnailUrl,
                                        contentDescription = nextItem.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Official YT TV Down-Scroll Multi-Row Related Videos View (isolated from 350ms player ticks, zero focus trap)
        if (playerScrolledDown && !state.isInPip) {
            PlayerRelatedOverlay(
                relatedShelves = relatedShelves,
                isLoadingMore = isLoadingMoreRelated,
                firstShelfFocus = relatedFirstFocus,
                onReturnToHud = { returnToHudFromRelated() },
                onLoadMoreRelated = { onLoadMoreRelated(relatedShownIds) },
                onPrefetchCard = onPrefetchCard,
                onSelectVideo = { clicked, rowQueue ->
                    runCatching { rootFocus.requestFocus() }
                    playerScrolledDown = false
                    controller.playVideo(
                        item = clicked,
                        queue = rowQueue,
                        isMusicMode = state.isMusicMode,
                        contentCategory = activeCategory
                    )
                }
            )
        }

        // Right-side Slide-in Drawers (Description / Comments / Settings)
        AnimatedVisibility(
            visible = activeDrawer != PlayerSideDrawer.NONE && !state.isInPip,
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it },
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Box(
                modifier = Modifier
                    .width(420.dp)
                    .fillMaxHeight()
                    .background(Color(0xF2151519))
                    .border(1.dp, Color(0x22FFFFFF))
                    .onPreviewKeyEvent { ev ->
                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                            touchHud()
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    closeDrawerAndRestoreButton()
                                    return@onPreviewKeyEvent true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> return@onPreviewKeyEvent true
                                KeyEvent.KEYCODE_DPAD_UP -> if (firstDrawerItemFocused) return@onPreviewKeyEvent true
                                KeyEvent.KEYCODE_DPAD_DOWN -> if (lastDrawerItemFocused) return@onPreviewKeyEvent true
                            }
                        }
                        false
                    }
                    .padding(24.dp)
            ) {
                when (activeDrawer) {
                    PlayerSideDrawer.DESCRIPTION -> {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                DrawerOptionRow(
                                    label = "Close Description (◀ / Back)",
                                    selected = false,
                                    modifier = Modifier.focusRequester(drawerFirstFocus),
                                    onFocusChanged = { firstDrawerItemFocused = it }
                                ) { closeDrawerAndRestoreButton() }
                                Spacer(Modifier.height(10.dp))
                                Text("Description", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text(details?.title ?: curVideo.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                details?.dislikeCount?.let {
                                    Text("${details.likeCount ?: "0"} Likes • $it Dislikes", color = TvColors.TextSecondary, fontSize = 13.sp)
                                }
                            }
                            if (!details?.chapters.isNullOrEmpty()) {
                                item {
                                    Text("Chapters", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                }
                                items(details!!.chapters) { ch ->
                                    var chFoc by remember { mutableStateOf(false) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (chFoc) TvColors.FocusFill else Color(0xFF202026))
                                            .tvClickable(onFocusChange = { chFoc = it }) {
                                                controller.seekTo(ch.startTimeMs)
                                                activeDrawer = PlayerSideDrawer.NONE
                                            }
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(ch.title.orEmpty(), color = if (chFoc) TvColors.FocusText else Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                        Text(formatDurationMs(ch.startTimeMs), color = if (chFoc) TvColors.FocusText else TvColors.Red, fontSize = 13.sp)
                                    }
                                }
                            }
                            item {
                                var descFoc by remember { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (descFoc) Color(0xFF26262E) else Color(0xFF1C1C21))
                                        .border(1.dp, if (descFoc) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                                        .tvClickable(onFocusChange = {
                                            descFoc = it
                                            lastDrawerItemFocused = it
                                        }) {}
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        details?.description?.takeIf { it.isNotBlank() } ?: "No description provided.",
                                        color = TvColors.TextSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp
                                    )
                                }
                            }
                        }
                    }

                    PlayerSideDrawer.COMMENTS -> {
                        val hasNextPage = state.nextCommentsKey != null
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Comments (${state.comments.size})", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Text("◀ Close", color = TvColors.TextSecondary, fontSize = 12.sp)
                                }
                                if (state.commentsLoading && state.comments.isEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    DrawerOptionRow(
                                        label = "Loading comments...",
                                        selected = false,
                                        modifier = Modifier.focusRequester(drawerFirstFocus),
                                        onFocusChanged = {
                                            firstDrawerItemFocused = it
                                            lastDrawerItemFocused = it
                                        }
                                    ) { closeDrawerAndRestoreButton() }
                                } else if (state.comments.isEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    DrawerOptionRow(
                                        label = "No comments available • Close",
                                        selected = false,
                                        modifier = Modifier.focusRequester(drawerFirstFocus),
                                        onFocusChanged = {
                                            firstDrawerItemFocused = it
                                            lastDrawerItemFocused = it
                                        }
                                    ) { closeDrawerAndRestoreButton() }
                                }
                            }
                            itemsIndexed(state.comments, key = { idx, c -> "${c.id}_$idx" }) { idx, c ->
                                var cFoc by remember { mutableStateOf(false) }
                                val isLastComment = !hasNextPage && idx == state.comments.lastIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (cFoc) Color(0xFF282832) else Color(0xFF1E1E24))
                                        .border(
                                            width = if (cFoc) 2.dp else 0.dp,
                                            color = if (cFoc) Color.White else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .tvClickable(onFocusChange = {
                                            cFoc = it
                                            if (idx == 0) firstDrawerItemFocused = it
                                            if (isLastComment) lastDrawerItemFocused = it
                                        }) {}
                                        .padding(12.dp)
                                ) {
                                    AsyncImage(
                                        model = c.avatarUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF33333A))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("${c.author} • ${c.publishedDate.orEmpty()}", color = if (cFoc) Color.White else TvColors.TextSecondary, fontSize = 12.sp)
                                        Spacer(Modifier.height(3.dp))
                                        Text(c.message, color = Color.White, fontSize = 13.sp, lineHeight = 18.sp)
                                    }
                                }
                            }
                            state.nextCommentsKey?.let { nextKey ->
                                item("load_more_comments") {
                                    DrawerOptionRow(
                                        label = if (state.commentsLoading) "Loading more comments..." else "Load more comments",
                                        selected = false,
                                        onFocusChanged = { lastDrawerItemFocused = it }
                                    ) {
                                        if (!state.commentsLoading) controller.loadComments(nextKey, reset = false)
                                    }
                                }
                            }
                        }
                    }

                    PlayerSideDrawer.SETTINGS -> {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Playback Settings", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Text("◀ Close", color = TvColors.TextSecondary, fontSize = 12.sp)
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("Video Quality (Active: ${state.selectedVideoLabel})", color = TvColors.TextSecondary, fontSize = 13.sp)
                            }
                            item {
                                DrawerOptionRow(
                                    label = "Auto (Highest Quality)",
                                    selected = state.selectedVideoLabel == "Auto",
                                    modifier = Modifier.focusRequester(drawerFirstFocus),
                                    onFocusChanged = { firstDrawerItemFocused = it }
                                ) {
                                    controller.selectVideoQuality(null)
                                }
                            }
                            items(state.videoTracks) { tr ->
                                DrawerOptionRow(tr.label, state.selectedVideoLabel == tr.label) {
                                    controller.selectVideoQuality(tr)
                                }
                            }
                            if (state.audioTracks.isNotEmpty()) {
                                item {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Audio Language (Active: ${state.selectedAudioLabel})", color = TvColors.TextSecondary, fontSize = 13.sp)
                                }
                                items(state.audioTracks) { aud ->
                                    DrawerOptionRow(aud.label, state.selectedAudioLabel == aud.label) {
                                        controller.selectAudioTrack(aud)
                                    }
                                }
                            }
                            item {
                                Spacer(Modifier.height(8.dp))
                                Text("Playback Speed (Active: ${state.playbackSpeed}x)", color = TvColors.TextSecondary, fontSize = 13.sp)
                            }
                            items(listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { spd ->
                                DrawerOptionRow("${spd}x", state.playbackSpeed == spd) {
                                    controller.setPlaybackSpeed(spd)
                                }
                            }
                            item {
                                Spacer(Modifier.height(8.dp))
                                DrawerOptionRow(
                                    label = state.repeatMode.label,
                                    selected = state.repeatMode != TvRepeatMode.OFF
                                ) {
                                    val next = controller.cycleRepeatMode()
                                    savedMessage = next.label
                                }
                                Spacer(Modifier.height(6.dp))
                                DrawerOptionRow("Autoplay Up Next: ${if (state.autoplayEnabled) "On" else "Off"}", state.autoplayEnabled) {
                                    controller.toggleAutoplay()
                                }
                                Spacer(Modifier.height(6.dp))
                                DrawerOptionRow(
                                    label = "Play Audio in Background (No PiP)",
                                    selected = false,
                                    onFocusChanged = { lastDrawerItemFocused = it }
                                ) {
                                    activeDrawer = PlayerSideDrawer.NONE
                                    controller.setBackgroundAudioMode(true)
                                }
                            }
                        }
                    }
                    PlayerSideDrawer.NONE -> Unit
                }
            }
        }
    }
}

@Composable
private fun DrawerOptionRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) TvColors.FocusFill else Color(0xFF202026))
            .border(1.dp, if (selected && !focused) TvColors.Red else Color.Transparent, RoundedCornerShape(10.dp))
            .tvClickable(onFocusChange = {
                focused = it
                onFocusChanged(it)
            }) { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (focused) TvColors.FocusText else Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (selected) Text("✓", color = if (focused) TvColors.Red else Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PlayerTextPill(label: String, active: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                when {
                    focused -> TvColors.FocusFill
                    active -> Color(0x66FFFFFF)
                    else -> Color(0x44FFFFFF)
                }
            )
            .tvClickable(onFocusChange = { focused = it }) { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(label, color = if (focused) TvColors.FocusText else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PlayerGlassIconBtn(
    icon: ImageVector,
    desc: String,
    active: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    focused -> TvColors.FocusFill
                    active -> TvColors.Red
                    else -> Color(0x44FFFFFF)
                }
            )
            .tvClickable(onFocusChange = { focused = it }) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = if (focused) TvColors.FocusText else Color.White, modifier = Modifier.size(size * 0.52f))
    }
}

@Composable
private fun PlayerRelatedOverlay(
    relatedShelves: List<FeedShelf>,
    isLoadingMore: Boolean,
    firstShelfFocus: FocusRequester,
    onReturnToHud: () -> Unit,
    onLoadMoreRelated: () -> Unit,
    onPrefetchCard: (VideoCardItem) -> Unit,
    onSelectVideo: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    val listState = rememberLazyListState()
    val uiScope = rememberCoroutineScope()
    val shelfFocusers = remember(relatedShelves.size, firstShelfFocus) {
        List(relatedShelves.size) { idx -> if (idx == 0) firstShelfFocus else FocusRequester() }
    }
    var activeRowIdx by remember { mutableStateOf(0) }
    var activeColIdx by remember { mutableStateOf(0) }
    var lastFocusedReq by remember { mutableStateOf<FocusRequester?>(firstShelfFocus) }

    LaunchedEffect(Unit) {
        listState.scrollToItem(0)
        onLoadMoreRelated()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x9908080B), Color(0xEC08080B), Color(0xFA08080B))
                )
            )
            .padding(top = 36.dp)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 64.dp, bottom = 56.dp)
        ) {
            itemsIndexed(relatedShelves, key = { idx, sh -> "rel_${idx}_${sh.title}" }) { sIdx, shelf ->
                if (sIdx >= relatedShelves.size - 2) {
                    LaunchedEffect(relatedShelves.size) { onLoadMoreRelated() }
                }
                Box(
                    modifier = Modifier.onPreviewKeyEvent { ev ->
                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    // Prevent Compose 2D focus finder from escaping row col 0 onto rootFocus or hidden sidebar
                                    if (activeRowIdx == sIdx && activeColIdx <= 0) {
                                        return@onPreviewKeyEvent true
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    if (sIdx == 0) {
                                        onReturnToHud()
                                    } else {
                                        val targetIdx = (sIdx - 1).coerceAtLeast(0)
                                        activeRowIdx = targetIdx
                                        activeColIdx = 0
                                        uiScope.launch {
                                            listState.scrollToItem(targetIdx)
                                            repeat(8) {
                                                withFrameNanos {}
                                                if (runCatching { shelfFocusers[targetIdx].requestFocus() }.isSuccess) return@launch
                                            }
                                        }
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (sIdx < relatedShelves.lastIndex) {
                                        val targetIdx = sIdx + 1
                                        activeRowIdx = targetIdx
                                        activeColIdx = 0
                                        uiScope.launch {
                                            listState.scrollToItem(targetIdx)
                                            repeat(8) {
                                                withFrameNanos {}
                                                if (runCatching { shelfFocusers[targetIdx].requestFocus() }.isSuccess) return@launch
                                            }
                                        }
                                        if (targetIdx >= relatedShelves.size - 2) {
                                            onLoadMoreRelated()
                                        }
                                    } else {
                                        onLoadMoreRelated()
                                    }
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }
                        false
                    }
                ) {
                    TvShelfRow(
                        shelf = shelf,
                        watchProgressMap = emptyMap(),
                        firstCardFocus = shelfFocusers.getOrNull(sIdx),
                        onCardFocused = onPrefetchCard,
                        onCardIndexFocused = { colIdx, req ->
                            activeRowIdx = sIdx
                            activeColIdx = colIdx
                            lastFocusedReq = req
                        },
                        onNearRowEnd = { if (sIdx >= relatedShelves.lastIndex - 1) onLoadMoreRelated() },
                        onItemClick = onSelectVideo
                    )
                }
            }
            if (isLoadingMore) {
                item("rel_loading_more") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TvColors.Red, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
