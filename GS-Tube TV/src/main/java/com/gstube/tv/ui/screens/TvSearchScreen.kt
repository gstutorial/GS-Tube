package com.gstube.tv.ui.screens

import android.view.KeyEvent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gstube.tv.R
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.ui.SearchTvUiState
import com.gstube.tv.ui.components.TvShelfRow
import com.gstube.tv.ui.components.TvVideoCard
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors
import kotlinx.coroutines.launch

@Composable
fun TvSearchScreen(
    state: SearchTvUiState,
    searchHistory: List<String>,
    recommendedVideos: List<VideoCardItem>,
    watchProgressMap: Map<String, Float>,
    isVoiceListening: Boolean = false,
    voicePartialText: String = "",
    suppressAutoFocus: Boolean = false,
    restoreFocusTrigger: Int = 0,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSetKeyboardVisible: (Boolean) -> Unit = {},
    onLoadMoreResults: () -> Unit = {},
    onVoiceSearchClick: () -> Unit,
    onCancelVoiceSearch: () -> Unit = {},
    onCardFocused: (VideoCardItem) -> Unit,
    onItemClick: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    var numbersMode by remember { mutableStateOf(false) }
    var lastCardFocus by remember { mutableStateOf<FocusRequester?>(null) }
    val firstKeyFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }
    val micFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    val resultsListState = rememberLazyListState()
    val rowListStates = remember { mutableStateMapOf<String, LazyListState>() }
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(restoreFocusTrigger, suppressAutoFocus) {
        if (!suppressAutoFocus && restoreFocusTrigger > 0) {
            val target = lastCardFocus ?: if (state.showKeyboard) firstKeyFocus else firstResultFocus
            repeat(10) {
                withFrameNanos {}
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(state.showKeyboard, state.isLoading, state.shelves.size, suppressAutoFocus, isVoiceListening) {
        if (suppressAutoFocus) return@LaunchedEffect
        if (isVoiceListening) {
            runCatching { micFocus.requestFocus() }
        } else if (state.showKeyboard) {
            repeat(8) {
                withFrameNanos {}
                if (runCatching { firstKeyFocus.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        } else if (!state.isLoading && state.shelves.isNotEmpty()) {
            val target = lastCardFocus ?: firstResultFocus
            repeat(10) {
                withFrameNanos {}
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    val letterRows = listOf(
        listOf("A", "B", "C", "D", "E", "F", "G"),
        listOf("H", "I", "J", "K", "L", "M", "N"),
        listOf("O", "P", "Q", "R", "S", "T", "U"),
        listOf("V", "W", "X", "Y", "Z", "-", "'")
    )
    val numRows = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7"),
        listOf("8", "9", "0", "@", "#", "&", "!"),
        listOf("?", "/", ":", "_", "+", "=", "."),
        listOf(",", "(", ")", "\"", "*", "%", "-")
    )
    val activeRows = if (numbersMode) numRows else letterRows

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, bottom = 12.dp)
    ) {
        // Top query bar matching Official YouTube TV Search (off_search_kbd_real.png + off_mic_ui.png)
        // Clamp DPAD_UP on the top bar so UP never jumps into Sidebar / Profile!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 28.dp, top = 4.dp)
                .onPreviewKeyEvent { ev ->
                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP -> return@onPreviewKeyEvent true
                            KeyEvent.KEYCODE_BACK -> if (isVoiceListening) {
                                onCancelVoiceSearch()
                                return@onPreviewKeyEvent true
                            }
                        }
                    }
                    false
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            var micFocused by remember { mutableStateOf(false) }
            val inf = rememberInfiniteTransition(label = "micPulse")
            val pulseScale by inf.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.14f,
                animationSpec = infiniteRepeatable(tween(550, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "micPulseScale"
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .scale(if (isVoiceListening) pulseScale else 1f)
                    .focusRequester(micFocus)
                    .clip(CircleShape)
                    .background(
                        when {
                            isVoiceListening -> TvColors.Red
                            micFocused -> TvColors.FocusFill
                            else -> Color(0xFF28282C)
                        }
                    )
                    .tvClickable(onFocusChange = { micFocused = it }) {
                        if (isVoiceListening) onCancelVoiceSearch() else onVoiceSearchClick()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Mic,
                    "Voice search",
                    tint = if (isVoiceListening) Color.White else if (micFocused) TvColors.FocusText else Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            Spacer(Modifier.width(12.dp))

            var pillFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .height(44.dp)
                        .focusRequester(pillFocus)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            when {
                                isVoiceListening -> Color(0xFF232328)
                                pillFocused -> TvColors.FocusFill
                                else -> Color(0xFF26262A)
                            }
                        )
                        .onPreviewKeyEvent { ev ->
                            if (!state.showKeyboard && ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && state.shelves.isNotEmpty()
                            ) {
                                uiScope.launch {
                                    resultsListState.animateScrollToItem(0)
                                    repeat(8) {
                                        withFrameNanos {}
                                        if (runCatching { firstResultFocus.requestFocus() }.isSuccess) return@launch
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }
                            false
                        }
                        .tvClickable(onFocusChange = { pillFocused = it }) {
                            if (isVoiceListening) {
                                onCancelVoiceSearch()
                            } else {
                                lastCardFocus = null
                                onSetKeyboardVisible(true)
                            }
                        }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!state.showKeyboard && !isVoiceListening) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = if (pillFocused) TvColors.FocusText else TvColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    val displayText = when {
                        isVoiceListening && voicePartialText.isNotBlank() -> voicePartialText
                        isVoiceListening -> "Speak now..."
                        state.query.isNotEmpty() -> state.query
                        else -> "Voice search"
                    }
                    Text(
                        text = displayText,
                        color = when {
                            isVoiceListening -> Color.White
                            pillFocused -> TvColors.FocusText
                            state.query.isNotEmpty() -> Color.White
                            else -> Color(0xFF8E8E93)
                        },
                        fontSize = 17.sp,
                        fontWeight = if (isVoiceListening) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isVoiceListening) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF28282E))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Language, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("EN", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_gs_tube_badge),
                        contentDescription = "GS Tube",
                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("GS Tube", color = TvColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Built by Gobind Sharma", color = TvColors.TextSecondary, fontSize = 10.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (state.showKeyboard) {
            // History + Official borderless 7x4 D-Pad On-Screen Keyboard row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Left: Recent search queries matching official YouTube TV
                LazyColumn(
                    modifier = Modifier
                        .width(275.dp)
                        .height(216.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val suggestions = if (searchHistory.isNotEmpty()) searchHistory.take(5)
                    else listOf("4K HDR videos", "Hindi lofi songs", "Assam live news", "Tech reviews", "Kids rhymes")
                    itemsIndexed(suggestions, key = { idx, q -> "sug_${idx}_$q" }) { _, q ->
                        var histFocused by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (histFocused) TvColors.FocusFill else Color.Transparent)
                                .tvClickable(onFocusChange = { histFocused = it }) {
                                    lastCardFocus = null
                                    onQueryChange(q)
                                    onSubmitSearch(q)
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.History,
                                null,
                                tint = if (histFocused) TvColors.FocusText else Color(0xFFD4D4D8),
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = q,
                                color = if (histFocused) TvColors.FocusText else Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Center: Official TV borderless 7x4 D-Pad Keyboard
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    activeRows.forEachIndexed { rowIdx, chars ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            chars.forEachIndexed { colIdx, ch ->
                                val keyMod = if (rowIdx == 0 && colIdx == 0) {
                                    Modifier.focusRequester(firstKeyFocus)
                                } else Modifier
                                TvKeyButton(label = ch, width = 40.dp, flat = true, modifier = keyMod) {
                                    onQueryChange(state.query + ch.lowercase())
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            when (rowIdx) {
                                0 -> TvKeyButton(label = "DEL", width = 56.dp, flat = true, isBackspace = true) {
                                    if (state.query.isNotEmpty()) onQueryChange(state.query.dropLast(1))
                                }
                                1 -> TvKeyButton(label = if (numbersMode) "ABC" else "&123", width = 56.dp, flat = true) {
                                    numbersMode = !numbersMode
                                }
                                2 -> TvKeyButton(label = "LANG", width = 56.dp, flat = true, isLanguage = true) {
                                    numbersMode = !numbersMode
                                }
                                else -> Spacer(Modifier.width(56.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvKeyButton(label = "SPACE", width = 98.dp, pillAction = true) { onQueryChange(state.query + " ") }
                        TvKeyButton(label = "CLEAR", width = 98.dp, pillAction = true) { onQueryChange("") }
                        TvKeyButton(label = "SEARCH", width = 108.dp, pillAction = true) {
                            lastCardFocus = null
                            onSubmitSearch(state.query)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Bottom preview shelf while typing — clamp DPAD_DOWN so focus NEVER escapes to Settings/Sidebar!
            val previewItems = if (state.results.isNotEmpty()) state.results else recommendedVideos.take(12)
            val previewLabel = if (state.results.isNotEmpty()) "Results for \"${state.query}\"" else "From recommended searches"
            Text(
                text = previewLabel,
                color = TvColors.TextSecondary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
            )
            LazyRow(
                modifier = Modifier.onPreviewKeyEvent { ev ->
                    ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                },
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                itemsIndexed(previewItems, key = { idx, item -> "prev_${idx}_${item.id}" }) { idx, item ->
                    val cardFocus = remember(item.id, idx) { FocusRequester() }
                    TvVideoCard(
                        item = item,
                        progressFraction = item.videoId?.let { watchProgressMap[it] } ?: 0f,
                        cardWidth = 268.dp,
                        modifier = Modifier.focusRequester(cardFocus),
                        onFocused = {
                            lastCardFocus = cardFocus
                            onCardFocused(item)
                        },
                        onClick = {
                            lastCardFocus = cardFocus
                            onItemClick(item, previewItems)
                        }
                    )
                }
            }
        } else if (state.isLoading && state.shelves.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TvColors.Red)
            }
        } else if (state.shelves.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No results found for \"${state.query}\"",
                    color = TvColors.TextSecondary,
                    fontSize = 18.sp
                )
            }
        } else {
            // Official YouTube TV Multi-Shelf Vertical Search Results View with clean UP/DOWN shelf scrolling
            val shelfFocusers = remember(state.query, state.shelves.size, firstResultFocus) {
                List(state.shelves.size) { idx -> if (idx == 0) firstResultFocus else FocusRequester() }
            }
            LazyColumn(
                state = resultsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp)
            ) {
                itemsIndexed(state.shelves, key = { idx, sh -> "srch_shelf_${idx}_${sh.title}" }) { sIdx, shelf ->
                    if (sIdx >= state.shelves.size - 2) {
                        LaunchedEffect(state.shelves.size) { onLoadMoreResults() }
                    }
                    val rState = remember(state.query, sIdx, shelf.title) {
                        rowListStates.getOrPut("${state.query}_${sIdx}_${shelf.title}") { LazyListState() }
                    }
                    Box(
                        modifier = Modifier.onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        if (sIdx > 0) {
                                            val targetIdx = sIdx - 1
                                            uiScope.launch {
                                                resultsListState.animateScrollToItem(targetIdx)
                                                repeat(8) {
                                                    withFrameNanos {}
                                                    if (runCatching { shelfFocusers[targetIdx].requestFocus() }.isSuccess) return@launch
                                                }
                                            }
                                            return@onPreviewKeyEvent true
                                        } else {
                                            // At row 0: move cleanly to Search query pill (NOT Mic/Sidebar)
                                            runCatching { pillFocus.requestFocus() }
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                                        if (sIdx < state.shelves.lastIndex) {
                                            val targetIdx = sIdx + 1
                                            uiScope.launch {
                                                resultsListState.animateScrollToItem(targetIdx)
                                                repeat(8) {
                                                    withFrameNanos {}
                                                    if (runCatching { shelfFocusers[targetIdx].requestFocus() }.isSuccess) return@launch
                                                }
                                            }
                                            return@onPreviewKeyEvent true
                                        } else if (state.continuationToken.isNullOrBlank()) {
                                            return@onPreviewKeyEvent true
                                        } else {
                                            onLoadMoreResults()
                                        }
                                    }
                                }
                            }
                            false
                        }
                    ) {
                        TvShelfRow(
                            shelf = shelf,
                            watchProgressMap = watchProgressMap,
                            firstCardFocus = shelfFocusers.getOrNull(sIdx),
                            rowListState = rState,
                            onCardFocused = onCardFocused,
                            onCardFocusRequesterReady = { _, req -> lastCardFocus = req },
                            onNearRowEnd = { if (sIdx == state.shelves.lastIndex) onLoadMoreResults() },
                            onItemClick = onItemClick
                        )
                    }
                }
                if (state.isLoadingMore) {
                    item("search_loading_more") {
                        Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = TvColors.Red, modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
    }

    // Official dark translucent dim overlay below top bar when Voice Search is actively listening (off_mic_ui.png)
    if (isVoiceListening) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 70.dp)
                .background(Color(0xC8000000))
        )
    }
    }
}

@Composable
private fun TvKeyButton(
    label: String,
    width: Dp,
    flat: Boolean = false,
    pillAction: Boolean = false,
    isBackspace: Boolean = false,
    isLanguage: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> TvColors.FocusFill
        pillAction -> Color(0xFF28282E)
        flat -> Color.Transparent
        else -> Color(0xFF212126)
    }
    val fg = if (focused) TvColors.FocusText else if (pillAction) Color(0xFFD4D4D8) else Color.White
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .width(width)
            .height(38.dp)
            .clip(shape)
            .background(bg)
            .tvClickable(onFocusChange = { focused = it }) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        when {
            isBackspace -> Icon(Icons.Default.Backspace, contentDescription = "Delete", tint = fg, modifier = Modifier.size(19.dp))
            isLanguage -> Icon(Icons.Default.Language, contentDescription = "Symbols / ABC", tint = fg, modifier = Modifier.size(19.dp))
            else -> Text(
                text = label,
                color = fg,
                fontSize = if (pillAction) 13.sp else if (label.length > 1) 14.sp else 18.sp,
                fontWeight = if (focused || pillAction) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}
