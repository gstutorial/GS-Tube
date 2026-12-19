package com.gstube.tv.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gstube.tv.engine.HomeCategory
import com.gstube.tv.engine.TvSidebarSection
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.ui.CategoryFeedState
import com.gstube.tv.ui.components.TvBrowseSkeleton
import com.gstube.tv.ui.components.TvNewsLocationDialog
import com.gstube.tv.ui.components.TvShelfRow
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors

@Composable
fun TvBrowseScreen(
    section: TvSidebarSection,
    category: HomeCategory,
    feed: CategoryFeedState,
    watchProgressMap: Map<String, Float>,
    newsCountry: String = "",
    newsState: String = "",
    suppressAutoFocus: Boolean = false,
    restoreFocusTrigger: Int = 0,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onChangeNewsLocation: (String, String) -> Unit = { _, _ -> },
    onCardFocused: (VideoCardItem) -> Unit,
    onItemClick: (VideoCardItem, List<VideoCardItem>) -> Unit
) {
    val sectionListStates = remember { mutableStateMapOf<TvSidebarSection, LazyListState>() }
    val rowListStates = remember { mutableStateMapOf<String, LazyListState>() }
    val lastCardFocusMap = remember { mutableStateMapOf<TvSidebarSection, FocusRequester>() }
    val firstCardFocusMap = remember { mutableStateMapOf<TvSidebarSection, FocusRequester>() }
    var showNewsLocationDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (feed.isLoading && feed.shelves.isEmpty()) {
            TvBrowseSkeleton()
        } else if (feed.shelves.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("No videos loaded for ${section.label}", color = TvColors.TextSecondary, fontSize = 18.sp)
                Spacer(Modifier.height(16.dp))
                var retryFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (retryFocused) TvColors.FocusFill else Color(0xFF28282E))
                        .onFocusChanged { retryFocused = it.isFocused }
                        .focusable()
                        .clickable { onRefresh() }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Refresh, null, tint = if (retryFocused) TvColors.FocusText else Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Retry", color = if (retryFocused) TvColors.FocusText else Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            val firstCardFocus = remember(section) {
                firstCardFocusMap.getOrPut(section) { FocusRequester() }
            }
            val listState = remember(section) {
                sectionListStates.getOrPut(section) { LazyListState() }
            }
            LaunchedEffect(section, feed.shelves.isNotEmpty(), restoreFocusTrigger, suppressAutoFocus) {
                if (!suppressAutoFocus && feed.shelves.isNotEmpty()) {
                    val target = lastCardFocusMap[section] ?: firstCardFocus
                    repeat(10) {
                        withFrameNanos {}
                        if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                    }
                    runCatching { firstCardFocus.requestFocus() }
                }
            }
            LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 40.dp)
        ) {
            if (section == TvSidebarSection.KIDS) {
                item("kids_banner") {
                    Row(
                        modifier = Modifier
                            .padding(start = 24.dp, end = 28.dp, bottom = 18.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF0A4D68), Color(0xFF0E7490), Color(0xFF155E75))
                                )
                            )
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ChildCare, null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(30.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("GS Kids TV • Safe & Curated", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Age-safe rhymes, cartoons, science & stories optimized for TV", color = Color(0xFFE0F2FE), fontSize = 13.sp)
                        }
                    }
                }
            } else if (section == TvSidebarSection.MUSIC) {
                item("music_banner") {
                    Row(
                        modifier = Modifier
                            .padding(start = 24.dp, end = 28.dp, bottom = 14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1C1820))
                            .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.MusicNote, null, tint = TvColors.Red, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "High-Quality Music Mode • Tracks always start from 0:00 (Auto-resume off)",
                            color = Color(0xFFE4E4E7),
                            fontSize = 13.sp
                        )
                    }
                }
            } else if (section == TvSidebarSection.NEWS) {
                item("news_banner") {
                    var locFoc by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .padding(start = 24.dp, end = 28.dp, bottom = 14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (locFoc) TvColors.FocusFill else Color(0xFF1B1C22))
                            .border(1.dp, if (locFoc) Color.White else Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                            .tvClickable(onFocusChange = { locFoc = it }) { showNewsLocationDialog = true }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Newspaper,
                            null,
                            tint = if (locFoc) TvColors.FocusText else Color(0xFF60A5FA),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            feed.subtitleHint ?: "Live Headlines & Top News",
                            color = if (locFoc) TvColors.FocusText else Color(0xFFE4E4E7),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.Default.EditLocationAlt,
                            null,
                            tint = if (locFoc) TvColors.Red else Color(0xFF93C5FD),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Change Country / State",
                            color = if (locFoc) TvColors.Red else Color(0xFF93C5FD),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            itemsIndexed(feed.shelves, key = { idx, s -> "${section.name}_${idx}_${s.title}" }) { idx, shelf ->
                if (idx >= feed.shelves.size - 2) {
                    LaunchedEffect(feed.shelves.size) { onLoadMore() }
                }
                val rState = remember(section, idx, shelf.title) {
                    rowListStates.getOrPut("${section.name}_${idx}_${shelf.title}") { LazyListState() }
                }
                TvShelfRow(
                    shelf = shelf,
                    watchProgressMap = if (section == TvSidebarSection.MUSIC || section == TvSidebarSection.KIDS) emptyMap() else watchProgressMap,
                    firstCardFocus = if (idx == 0) firstCardFocus else null,
                    rowListState = rState,
                    onCardFocused = onCardFocused,
                    onCardFocusRequesterReady = { _, req -> lastCardFocusMap[section] = req },
                    onNearRowEnd = { if (idx == feed.shelves.lastIndex) onLoadMore() },
                    onItemClick = onItemClick
                )
            }

            if (feed.isLoadingMore) {
                item("loading_more") {
                    Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TvColors.Red, modifier = Modifier.size(28.dp))
                    }
                }
            }
            }
        }
        if (showNewsLocationDialog) {
            TvNewsLocationDialog(
                currentCountry = newsCountry,
                currentState = newsState,
                onDismiss = { showNewsLocationDialog = false },
                onApply = { c, s ->
                    showNewsLocationDialog = false
                    onChangeNewsLocation(c, s)
                }
            )
        }
    }
}
