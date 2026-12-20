package com.gstube.tv.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gstube.tv.BuildConfig
import com.gstube.tv.R
import com.gstube.tv.engine.AccountUi
import com.gstube.tv.engine.AppUpdateUiState
import com.gstube.tv.engine.BackgroundPlayMode
import com.gstube.tv.engine.HomeCategory
import com.gstube.tv.engine.PreferredCodec
import com.gstube.tv.engine.TvPreferences
import com.gstube.tv.engine.TvSettingsState
import com.gstube.tv.engine.TvSidebarSection
import com.gstube.tv.player.WifiRemoteUiState
import com.gstube.tv.ui.components.TvNewsLocationDialog
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.theme.TvColors

private enum class SettingsTab(val title: String) {
    PREMIUM("GS Tube Premium"),
    PROFILES("Profiles & Accounts"),
    NEWS_LOCATION("News & Location"),
    WIFI_REMOTE("WiFi Remote & Cast"),
    QUALITY("Video & Audio Quality"),
    AUTO_RESUME("Auto Resume"),
    BACKGROUND("Background Play & PiP"),
    SPONSORBLOCK("SponsorBlock & DeArrow"),
    PRIVACY("History & Privacy"),
    ABOUT("About & Updates")
}

@Composable
fun TvSettingsScreen(
    settings: TvSettingsState,
    prefs: TvPreferences,
    updateState: AppUpdateUiState,
    wifiRemoteState: WifiRemoteUiState = WifiRemoteUiState(),
    accounts: List<AccountUi> = emptyList(),
    selectedAccount: AccountUi? = null,
    isGuest: Boolean = false,
    onSetLandingSection: (TvSidebarSection) -> Unit = {},
    onSetDefaultKidsParent: (Int) -> Unit = {},
    onChangeNewsLocation: (String, String) -> Unit = { _, _ -> },
    onToggleDialRemote: (Boolean) -> Unit = {},
    onRefreshTvLinkCode: () -> Unit = {},
    onSwitchProfileClick: () -> Unit,
    onClearAllHistory: () -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit = {}
) {
    var activeTab by remember { mutableStateOf(SettingsTab.PREMIUM) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showLandingDialog by remember { mutableStateOf(false) }
    var showKidsParentDialog by remember { mutableStateOf(false) }

    val activeAccountLabel = if (isGuest || selectedAccount == null) "Guest" else selectedAccount.name.ifBlank { "Account" }
    val activeLandingSection = prefs.getLandingSectionForAccount(if (isGuest) null else selectedAccount?.id)
    val kidsProfile = settings.kidsProfiles.firstOrNull()
    val effectiveKidsParentAcc = accounts.firstOrNull {
        it.id == (settings.defaultKidsParentAccountId ?: kidsProfile?.parentAccountId)
    } ?: accounts.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Settings",
            color = TvColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 14.dp)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .width(296.dp)
                    .fillMaxHeight()
                    .padding(start = 20.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(SettingsTab.values(), key = { it.name }) { tab ->
                    var focused by remember { mutableStateOf(false) }
                    val selected = activeTab == tab
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (tab == SettingsTab.PREMIUM) {
                                    Modifier.onPreviewKeyEvent { ev ->
                                        ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                            ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                    }
                                } else Modifier
                            )
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    focused -> TvColors.FocusFill
                                    selected -> Color(0x28FFFFFF)
                                    else -> Color.Transparent
                                }
                            )
                            .onFocusChanged {
                                focused = it.isFocused
                                if (it.isFocused) activeTab = tab
                            }
                            .focusable()
                            .clickable { activeTab = tab }
                            .padding(horizontal = 16.dp, vertical = 13.dp)
                    ) {
                        Text(
                            text = tab.title,
                            color = if (focused) TvColors.FocusText else TvColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Divider(color = Color(0x1FFFFFFF), modifier = Modifier.fillMaxHeight().width(1.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 42.dp, vertical = 20.dp)
            ) {
                when (activeTab) {
                    SettingsTab.PREMIUM -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_gs_tube_badge),
                                    contentDescription = null,
                                    modifier = Modifier.size(54.dp)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Text("GS Tube TV Premium Experience", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Built by Gobind Sharma • Ad-Free Playback • Background Audio • PiP • 4K HDR Hardware Decoding • Multi-Profile Sync • SponsorBlock & Return YouTube Dislike",
                                color = TvColors.TextSecondary,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF4ADE80))
                                Text("All Premium features unlocked & powered by SmartTube engine", color = Color(0xFF4ADE80), fontSize = 14.sp)
                            }
                            Spacer(Modifier.height(22.dp))
                            SettingsActionRow(
                                title = "Landing page ($activeAccountLabel): ${activeLandingSection.label}",
                                subtitle = "Choose which tab opens instantly after the welcome loading screen for $activeAccountLabel",
                                onClick = { showLandingDialog = true }
                            )
                            if (accounts.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                SettingsActionRow(
                                    title = "GS Kids allotted account: ${effectiveKidsParentAcc?.name?.ifBlank { "Account" } ?: "Not set"}",
                                    subtitle = "Lock GS Kids to one dedicated Google account so adding/switching accounts never switches Kids",
                                    onClick = { showKidsParentDialog = true }
                                )
                            }
                        }
                    }

                    SettingsTab.PROFILES -> {
                        SettingsActionRow(
                            title = "Switch profile / Manage accounts",
                            subtitle = "Open 'Who's watching?' screen, add account via QR/code, or enter Guest mode",
                            onClick = onSwitchProfileClick
                        )
                        Spacer(Modifier.height(12.dp))
                        SettingsActionRow(
                            title = "Default landing page ($activeAccountLabel): ${activeLandingSection.label}",
                            subtitle = "Preload Home, Music, Kids, News, Subscriptions, Library, or Shorts directly after loading screen",
                            onClick = { showLandingDialog = true }
                        )
                        if (accounts.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            SettingsActionRow(
                                title = "Allotted parent account for GS Kids: ${effectiveKidsParentAcc?.name?.ifBlank { "Account" } ?: "None"}",
                                subtitle = if (accounts.size > 1) "Selected account stays locked for GS Kids (${accounts.size} accounts signed in)"
                                else "GS Kids uses this signed-in account",
                                onClick = { showKidsParentDialog = true }
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsToggleRow(
                            title = "Show 'Who's watching?' on cold start",
                            subtitle = "Choose your profile every time GS Tube TV launches",
                            checked = settings.showProfilePickerOnStartup,
                            onToggle = { prefs.setShowProfilePickerOnStartup(!settings.showProfilePickerOnStartup) }
                        )
                    }

                    SettingsTab.NEWS_LOCATION -> {
                        val locDesc = when {
                            settings.newsState.isNotBlank() && settings.newsCountry.isNotBlank() -> "${settings.newsState}, ${settings.newsCountry}"
                            settings.newsState.isNotBlank() -> settings.newsState
                            settings.newsCountry.isNotBlank() -> settings.newsCountry
                            else -> "Auto-detect (via network IP)"
                        }
                        SettingsActionRow(
                            title = "News Country & State: $locDesc",
                            subtitle = "Choose your exact State (e.g., Assam, India) & Country so News shows accurate local & national channels",
                            onClick = { showLocationDialog = true }
                        )
                        Spacer(Modifier.height(12.dp))
                        SettingsActionRow(
                            title = "Quick Set: Assam, India",
                            subtitle = "Set News region directly to Assam & India live channels",
                            onClick = { onChangeNewsLocation("India", "Assam") }
                        )
                    }

                    SettingsTab.WIFI_REMOTE -> {
                        SettingsToggleRow(
                            title = "Wi-Fi TV Cast & Phone Remote (DIAL + Lounge)",
                            subtitle = "Allow YouTube on phones connected to the same Wi-Fi to see playback status, Play/Pause, Next, Previous & Cast to GS Tube TV",
                            checked = wifiRemoteState.enabled,
                            onToggle = { onToggleDialRemote(!wifiRemoteState.enabled) }
                        )
                        Spacer(Modifier.height(14.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF19191E))
                                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                                .padding(18.dp)
                        ) {
                            Text("Link with TV Code (Same Wi-Fi or Remote)", color = TvColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = wifiRemoteState.tvLinkCode ?: "Fetching TV Link Code...",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (!wifiRemoteState.connectedDeviceName.isNullOrBlank()) {
                                    "Connected phone: ${wifiRemoteState.connectedDeviceName}"
                                } else {
                                    "In YouTube mobile on the same Wi-Fi: tap Cast and select GS Tube TV, or enter this code in Watch on TV -> Link with TV code to get Play/Pause/Next/Previous phone controls."
                                },
                                color = if (!wifiRemoteState.connectedDeviceName.isNullOrBlank()) Color(0xFF4ADE80) else TvColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsActionRow(
                            title = "Refresh TV Link Code",
                            subtitle = wifiRemoteState.dialEndpoint?.let { "DIAL server active on $it" } ?: "Start or refresh pairing code",
                            onClick = onRefreshTvLinkCode
                        )
                    }

                    SettingsTab.QUALITY -> {
                        Text("Default Max Resolution", color = TvColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(10.dp))
                        val heights = listOf(0 to "Auto (Up to 4K / 2160p Highest)", 1080 to "1080p Full HD", 720 to "720p HD")
                        heights.forEach { (h, lbl) ->
                            SettingsChoiceRow(
                                label = lbl,
                                selected = settings.maxResolutionHeight == h,
                                onClick = { prefs.setMaxResolutionHeight(h) }
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        Spacer(Modifier.height(18.dp))
                        Text("Preferred Video Codec", color = TvColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(10.dp))
                        PreferredCodec.values().forEach { c ->
                            SettingsChoiceRow(
                                label = c.label,
                                selected = settings.preferredCodec == c,
                                onClick = { prefs.setPreferredCodec(c) }
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        Spacer(Modifier.height(12.dp))
                        SettingsToggleRow(
                            title = "Autoplay next video",
                            subtitle = "Automatically play the next video in Up Next / Music queue",
                            checked = settings.autoplayEnabled,
                            onToggle = { prefs.setAutoplayEnabled(!settings.autoplayEnabled) }
                        )
                    }

                    SettingsTab.AUTO_RESUME -> {
                        Text("Auto Resume Videos by Feed", color = TvColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Choose which feeds resume from your last watched position instead of starting at 0:00",
                            color = TvColors.TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        val resumeFeeds = listOf(
                            Triple(HomeCategory.ALL, "Home Feed", "Resume partially watched videos on the Home tab"),
                            Triple(HomeCategory.MUSIC, "Music Feed", "Off by default so music videos start from 0:00"),
                            Triple(HomeCategory.KIDS, "Kids Feed", "Resume or restart GS Kids cartoons & stories"),
                            Triple(HomeCategory.NEWS, "News Feed", "Resume long news bulletins, panels & debates"),
                            Triple(HomeCategory.LIVE, "Live Feed", "Resume live stream replays where you left off"),
                            Triple(HomeCategory.GAMING, "Gaming Feed", "Resume gaming walkthroughs & streams"),
                            Triple(HomeCategory.PODCASTS, "Podcasts Feed", "Resume long podcast episodes where you left off")
                        )
                        resumeFeeds.forEach { (cat, title, desc) ->
                            val enabled = settings.categoryAutoResume[cat] ?: (cat != HomeCategory.MUSIC && cat != HomeCategory.KIDS)
                            SettingsToggleRow(
                                title = title,
                                subtitle = desc,
                                checked = enabled,
                                onToggle = { prefs.setAutoResumeEnabled(cat, !enabled) }
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                    }

                    SettingsTab.BACKGROUND -> {
                        Text("Background Playback & PiP Mode", color = TvColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(10.dp))
                        BackgroundPlayMode.values().forEach { mode ->
                            val title = when (mode) {
                                BackgroundPlayMode.ALWAYS -> "Background Audio (No PiP)"
                                BackgroundPlayMode.PIP -> "Picture-in-Picture (PiP)"
                                BackgroundPlayMode.OFF -> "Off"
                            }
                            val desc = when (mode) {
                                BackgroundPlayMode.ALWAYS -> "Play songs or videos in the background without any PiP mini window"
                                BackgroundPlayMode.PIP -> "Enter Picture-in-Picture mini player when pressing Home"
                                BackgroundPlayMode.OFF -> "Pause playback when leaving GS Tube TV"
                            }
                            SettingsChoiceRow(
                                label = "$title — $desc",
                                selected = settings.backgroundPlayMode == mode,
                                onClick = { prefs.setBackgroundPlayMode(mode) }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    SettingsTab.SPONSORBLOCK -> {
                        SettingsToggleRow(
                            title = "SponsorBlock auto-skip",
                            subtitle = "Skip sponsored segments, intros, outros, and self-promos automatically",
                            checked = settings.sponsorBlockEnabled,
                            onToggle = { prefs.setSponsorBlockEnabled(!settings.sponsorBlockEnabled) }
                        )
                        Spacer(Modifier.height(10.dp))
                        SettingsToggleRow(
                            title = "DeArrow clean titles",
                            subtitle = "Replace clickbait titles using DeArrow community data",
                            checked = settings.deArrowEnabled,
                            onToggle = { prefs.setDeArrowEnabled(!settings.deArrowEnabled) }
                        )
                        Spacer(Modifier.height(10.dp))
                        SettingsToggleRow(
                            title = "Return YouTube Dislike",
                            subtitle = "Show dislike counts on the TV player bar",
                            checked = settings.returnYouTubeDislikeEnabled,
                            onToggle = { prefs.setRydEnabled(!settings.returnYouTubeDislikeEnabled) }
                        )
                    }

                    SettingsTab.PRIVACY -> {
                        SettingsActionRow(
                            title = "Clear watch & search history",
                            subtitle = "Confirmation required — protects your Google YouTube watch history from accidental taps",
                            danger = true,
                            onClick = { showClearConfirm = true }
                        )
                    }

                    SettingsTab.ABOUT -> {
                        Text("GS Tube TV • Version ${BuildConfig.VERSION_NAME}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("Built by Gobind Sharma", color = TvColors.TextSecondary, fontSize = 15.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("Powered by SmartTube MediaServiceCore & SABR/DASH ExoPlayer", color = TvColors.TextSecondary, fontSize = 14.sp)
                        Spacer(Modifier.height(18.dp))
                        SettingsActionRow(
                            title = when {
                                updateState.updateReady -> "Install GS Tube TV update (${updateState.latestVersionName.orEmpty()})"
                                updateState.isChecking -> "Checking for updates..."
                                else -> "Check for TV app updates"
                            },
                            subtitle = updateState.statusText ?: "Tap to check latest GS Tube TV release",
                            onClick = {
                                if (updateState.updateReady) onInstallUpdate() else onCheckUpdates()
                            }
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = Color(0xFF1F1F24),
            titleContentColor = Color.White,
            textContentColor = TvColors.TextSecondary,
            title = { Text("Clear watch & search history?") },
            text = { Text("This will clear your local search history AND your Google account YouTube watch history. This cannot be undone.") },
            confirmButton = {
                var cfFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (cfFocused) TvColors.Red else Color(0xFF3E1C22))
                        .onFocusChanged { cfFocused = it.isFocused }
                        .focusable()
                        .clickable {
                            showClearConfirm = false
                            onClearAllHistory()
                        }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text("Clear All", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                var dnFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (dnFocused) TvColors.FocusFill else Color(0xFF2B2B32))
                        .onFocusChanged { dnFocused = it.isFocused }
                        .focusable()
                        .clickable { showClearConfirm = false }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", color = if (dnFocused) TvColors.FocusText else Color.White)
                }
            }
        )
    }

    if (showLocationDialog) {
        TvNewsLocationDialog(
            currentCountry = settings.newsCountry,
            currentState = settings.newsState,
            onDismiss = { showLocationDialog = false },
            onApply = { c, s ->
                showLocationDialog = false
                onChangeNewsLocation(c, s)
            }
        )
    }

    if (showLandingDialog) {
        val landingOptions = listOf(
            TvSidebarSection.HOME,
            TvSidebarSection.MUSIC,
            TvSidebarSection.KIDS,
            TvSidebarSection.NEWS,
            TvSidebarSection.SHORTS,
            TvSidebarSection.SUBSCRIPTIONS,
            TvSidebarSection.LIBRARY,
            TvSidebarSection.LIVE,
            TvSidebarSection.GAMING,
            TvSidebarSection.PODCASTS
        )
        val firstOptFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(60L)
            runCatching { firstOptFocus.requestFocus() }
        }
        AlertDialog(
            onDismissRequest = { showLandingDialog = false },
            containerColor = Color(0xFF1A1A20),
            titleContentColor = Color.White,
            textContentColor = TvColors.TextSecondary,
            title = { Text("Landing Page for $activeAccountLabel") },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(landingOptions, key = { _, s -> s.name }) { idx, sec ->
                        var f by remember { mutableStateOf(false) }
                        val sel = sec == activeLandingSection
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (idx == 0) Modifier.focusRequester(firstOptFocus) else Modifier)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (f) TvColors.FocusFill else Color(0xFF23232A))
                                .border(1.dp, if (sel && !f) TvColors.Red else Color.Transparent, RoundedCornerShape(10.dp))
                                .tvClickable(onFocusChange = { f = it }) {
                                    onSetLandingSection(sec)
                                    showLandingDialog = false
                                }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(sec.label, color = if (f) TvColors.FocusText else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (sel) Icon(Icons.Default.CheckCircle, null, tint = if (f) TvColors.Red else Color(0xFF4ADE80), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            confirmButton = {
                var cFoc by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (cFoc) TvColors.FocusFill else Color(0xFF2B2B32))
                        .tvClickable(onFocusChange = { cFoc = it }) { showLandingDialog = false }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text("Close", color = if (cFoc) TvColors.FocusText else Color.White)
                }
            }
        )
    }

    if (showKidsParentDialog && accounts.isNotEmpty()) {
        val firstAccFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(60L)
            runCatching { firstAccFocus.requestFocus() }
        }
        AlertDialog(
            onDismissRequest = { showKidsParentDialog = false },
            containerColor = Color(0xFF1A1A20),
            titleContentColor = Color.White,
            textContentColor = TvColors.TextSecondary,
            title = { Text("Allotted Parent Account for GS Kids") },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(accounts, key = { _, a -> "kpar_${a.id}" }) { idx, acc ->
                        var f by remember { mutableStateOf(false) }
                        val sel = acc.id == effectiveKidsParentAcc?.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (idx == 0) Modifier.focusRequester(firstAccFocus) else Modifier)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (f) TvColors.FocusFill else Color(0xFF23232A))
                                .border(1.dp, if (sel && !f) TvColors.Red else Color.Transparent, RoundedCornerShape(10.dp))
                                .tvClickable(onFocusChange = { f = it }) {
                                    onSetDefaultKidsParent(acc.id)
                                    showKidsParentDialog = false
                                }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(acc.name.ifBlank { "Account" }, color = if (f) TvColors.FocusText else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                if (acc.email.isNotBlank()) {
                                    Text(acc.email, color = if (f) Color(0xFF3F3F46) else TvColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                            if (sel) Icon(Icons.Default.CheckCircle, null, tint = if (f) TvColors.Red else Color(0xFF4ADE80), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            confirmButton = {
                var cFoc by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (cFoc) TvColors.FocusFill else Color(0xFF2B2B32))
                        .tvClickable(onFocusChange = { cFoc = it }) { showKidsParentDialog = false }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text("Close", color = if (cFoc) TvColors.FocusText else Color.White)
                }
            }
        )
    }
}

@Composable
private fun SettingsToggleRow(title: String, subtitle: String, checked: Boolean, onToggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) TvColors.FocusFill else Color(0xFF19191E))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onToggle() }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = if (focused) TvColors.FocusText else TvColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = if (focused) Color(0xFF3F3F46) else TvColors.TextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = TvColors.Red)
        )
    }
}

@Composable
private fun SettingsChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) TvColors.FocusFill else Color(0xFF19191E))
            .border(1.dp, if (selected && !focused) TvColors.Red else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (focused) TvColors.FocusText else TvColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Default.CheckCircle, null, tint = if (focused) TvColors.Red else Color(0xFF4ADE80), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SettingsActionRow(title: String, subtitle: String, danger: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    focused && danger -> TvColors.Red
                    focused -> TvColors.FocusFill
                    danger -> Color(0xFF28181C)
                    else -> Color(0xFF19191E)
                }
            )
            .tvClickable(onFocusChange = { focused = it }) { onClick() }
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Text(
            title,
            color = if (focused && !danger) TvColors.FocusText else Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            color = if (focused && !danger) Color(0xFF3F3F46) else TvColors.TextSecondary,
            fontSize = 13.sp
        )
    }
}
