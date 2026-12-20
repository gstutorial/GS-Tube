package com.gstube.tv.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.Divider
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gstube.tv.engine.AccountUi
import com.gstube.tv.engine.KidsProfileUi
import com.gstube.tv.engine.TvSidebarSection
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors
import kotlinx.coroutines.delay

@Composable
fun TvSidebar(
    selectedSection: TvSidebarSection,
    account: AccountUi?,
    activeKidsProfile: KidsProfileUi?,
    isGuest: Boolean,
    isExpanded: Boolean,
    overlayActive: Boolean = false,
    onSidebarFocusChange: (Boolean) -> Unit,
    onProfileClick: () -> Unit,
    onSelectSection: (TvSidebarSection) -> Unit,
    onEnterContent: () -> Unit = {}
) {
    val width by animateDpAsState(if (isExpanded && !overlayActive) 236.dp else 72.dp, label = "sidebarWidth")
    val focusRequesters = remember { TvSidebarSection.values().associateWith { FocusRequester() } }
    var rawHasFocus by remember { mutableStateOf(false) }
    var settledHasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(rawHasFocus, overlayActive) {
        if (overlayActive) {
            rawHasFocus = false
            settledHasFocus = false
            onSidebarFocusChange(false)
            return@LaunchedEffect
        }
        if (rawHasFocus) {
            delay(40L)
            if (rawHasFocus && !overlayActive) {
                val wasOutside = !settledHasFocus
                settledHasFocus = true
                onSidebarFocusChange(true)
                if (wasOutside) {
                    runCatching { focusRequesters[selectedSection]?.requestFocus() }
                }
            }
        } else {
            delay(40L)
            settledHasFocus = false
            onSidebarFocusChange(false)
        }
    }

    val showLabels = isExpanded && width > 120.dp

    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clipToBounds()
            .background(TvColors.Background)
            .onFocusChanged { st ->
                rawHasFocus = st.hasFocus
            }
            .padding(vertical = 10.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Profile switcher at top (matches official TV app)
        var profileFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (profileFocused) TvColors.FocusFill else Color.Transparent)
                .tvClickable(onFocusChange = { profileFocused = it }) { onProfileClick() }
                .padding(horizontal = if (showLabels) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (showLabels) Arrangement.Start else Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF28282E)),
                contentAlignment = Alignment.Center
            ) {
                if (activeKidsProfile != null) {
                    KidsProfileBadgeAvatar(avatarIndex = activeKidsProfile.avatarIndex, size = 28.dp, iconSize = 15.dp)
                } else if (account != null && !account.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = account.avatarUrl,
                        contentDescription = account.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(Icons.Default.Person, null, tint = TvColors.TextPrimary, modifier = Modifier.size(17.dp))
                }
            }
            if (showLabels) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = activeKidsProfile?.name ?: if (isGuest || account == null) "Guest" else account.name.ifBlank { "Profile" },
                    color = if (profileFocused) TvColors.FocusText else TvColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Unified compact column so every item + Settings at bottom stays 100% reachable via DPAD_DOWN on 1080p TV
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val priorityItems = TvSidebarSection.values().filter { it.isPriority }
            val secondaryItems = TvSidebarSection.values().filter { !it.isPriority && it != TvSidebarSection.SETTINGS }

            priorityItems.forEach { sec ->
                SidebarNavItem(
                    section = sec,
                    isSelected = selectedSection == sec,
                    isExpanded = showLabels,
                    hideSelectionPill = rawHasFocus || settledHasFocus,
                    autoSelectActive = settledHasFocus && !overlayActive,
                    isPriority = true,
                    itemHeight = 36.dp,
                    focusRequester = focusRequesters[sec],
                    onAutoSelect = { onSelectSection(sec) },
                    onClick = {
                        onSelectSection(sec)
                        onEnterContent()
                    }
                )
            }

            Divider(
                color = Color(0x22FFFFFF),
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 6.dp)
            )

            secondaryItems.forEach { sec ->
                SidebarNavItem(
                    section = sec,
                    isSelected = selectedSection == sec,
                    isExpanded = showLabels,
                    hideSelectionPill = rawHasFocus || settledHasFocus,
                    autoSelectActive = settledHasFocus && !overlayActive,
                    isPriority = false,
                    itemHeight = 32.dp,
                    focusRequester = focusRequesters[sec],
                    onAutoSelect = { onSelectSection(sec) },
                    onClick = {
                        onSelectSection(sec)
                        onEnterContent()
                    }
                )
            }

            Spacer(Modifier.weight(1f))

            SidebarNavItem(
                section = TvSidebarSection.SETTINGS,
                isSelected = selectedSection == TvSidebarSection.SETTINGS,
                isExpanded = showLabels,
                hideSelectionPill = rawHasFocus || settledHasFocus,
                autoSelectActive = settledHasFocus && !overlayActive,
                isPriority = false,
                itemHeight = 36.dp,
                focusRequester = focusRequesters[TvSidebarSection.SETTINGS],
                onAutoSelect = { onSelectSection(TvSidebarSection.SETTINGS) },
                onClick = {
                    onSelectSection(TvSidebarSection.SETTINGS)
                    onEnterContent()
                }
            )
        }
    }
}

@Composable
private fun SidebarNavItem(
    section: TvSidebarSection,
    isSelected: Boolean,
    isExpanded: Boolean,
    hideSelectionPill: Boolean,
    autoSelectActive: Boolean,
    isPriority: Boolean,
    itemHeight: Dp = 36.dp,
    focusRequester: FocusRequester?,
    onAutoSelect: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(focused, autoSelectActive) {
        if (focused && autoSelectActive && !isSelected) {
            delay(65L)
            if (focused && autoSelectActive && !isSelected) {
                onAutoSelect()
            }
        }
    }

    val icon = when (section) {
        TvSidebarSection.SEARCH -> Icons.Default.Search
        TvSidebarSection.HOME -> Icons.Default.Home
        TvSidebarSection.MUSIC -> Icons.Default.LibraryMusic
        TvSidebarSection.KIDS -> Icons.Default.ChildCare
        TvSidebarSection.NEWS -> Icons.Default.Newspaper
        TvSidebarSection.SHORTS -> Icons.Outlined.Bolt
        TvSidebarSection.SUBSCRIPTIONS -> Icons.Default.Subscriptions
        TvSidebarSection.LIBRARY -> Icons.Default.Bookmarks
        TvSidebarSection.LIVE -> Icons.Default.Sensors
        TvSidebarSection.GAMING -> Icons.Default.SportsEsports
        TvSidebarSection.PODCASTS -> Icons.Default.Podcasts
        TvSidebarSection.SETTINGS -> Icons.Default.Settings
    }

    val bgColor = when {
        focused -> TvColors.FocusFill
        isSelected && isExpanded && !hideSelectionPill -> Color(0x24FFFFFF)
        else -> Color.Transparent
    }
    val tint = when {
        focused -> TvColors.FocusText
        isSelected && !hideSelectionPill -> Color.White
        isPriority -> Color(0xFFDCDCE0)
        else -> TvColors.TextSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(itemHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .tvClickable(onFocusChange = { focused = it }) { onClick() }
            .padding(horizontal = if (isExpanded) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isExpanded) Arrangement.Start else Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = section.label,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
        if (isExpanded) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = section.label,
                color = tint,
                fontSize = if (isPriority) 16.sp else 14.sp,
                fontWeight = when {
                    focused || isSelected -> FontWeight.Bold
                    isPriority -> FontWeight.SemiBold
                    else -> FontWeight.Normal
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
