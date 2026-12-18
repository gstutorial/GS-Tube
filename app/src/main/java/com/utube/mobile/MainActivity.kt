package com.utube.mobile

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.Settings
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.lifecycle.Lifecycle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.utube.mobile.engine.AppThemeMode
import com.utube.mobile.engine.BackgroundPlayMode
import com.utube.mobile.engine.HomeCategory
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.notifications.UploadNotificationManager
import com.utube.mobile.ui.UTubeViewModel
import com.utube.mobile.ui.components.LocalWatchProgress
import com.utube.mobile.ui.components.ShortsNavIcon
import com.utube.mobile.ui.components.SubscriptionsNavIcon
import com.utube.mobile.ui.player.FloatingMiniPlayer
import com.utube.mobile.ui.player.WatchPlayerOverlay
import com.utube.mobile.ui.screens.ChannelScreen
import com.utube.mobile.ui.screens.HistoryScreen
import com.utube.mobile.ui.screens.HomeScreen
import com.utube.mobile.ui.screens.LibraryScreen
import com.utube.mobile.ui.screens.NotificationsScreen
import com.utube.mobile.ui.screens.PlaylistPickerDialog
import com.utube.mobile.ui.screens.PlaylistScreen
import com.utube.mobile.ui.screens.SearchScreen
import com.utube.mobile.ui.screens.SettingsScreen
import com.utube.mobile.ui.screens.ShortsFeedPager
import com.utube.mobile.ui.screens.ShortsScreen
import com.utube.mobile.ui.screens.SignInDialog
import com.utube.mobile.ui.screens.SubscriptionsScreen
import com.utube.mobile.ui.theme.UTubeTheme
import com.utube.mobile.ui.theme.YouTubePalette

private enum class MainTab {
    HOME, SHORTS, SUBSCRIPTIONS, YOU
}

private enum class OverlayPage {
    NONE, SEARCH, CHANNEL, SETTINGS, NOTIFICATIONS, HISTORY, PLAYLIST
}

class MainActivity : ComponentActivity() {
    companion object {
        private const val ACTION_PIP_CONTROL = "com.gstube.mobile.PIP_CONTROL"
        private const val EXTRA_PIP_ACTION = "extra_pip_action"
        private const val PIP_PLAY_PAUSE = 1
        private const val PIP_PREV = 2
        private const val PIP_NEXT = 3
    }

    private val vm: UTubeViewModel by viewModels()
    private var wasInPipSession = false
    private var pipExitedAtMs = 0L

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null || intent.action != ACTION_PIP_CONTROL) return
            when (intent.getIntExtra(EXTRA_PIP_ACTION, 0)) {
                PIP_PLAY_PAUSE -> vm.playerController.togglePlayPause()
                PIP_PREV -> vm.playerController.playPreviousIfAvailable()
                PIP_NEXT -> vm.playerController.playNextIfAvailable()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(
            this,
            pipControlReceiver,
            IntentFilter(ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        setContent {
            val prefs by vm.prefs.state.collectAsState()
            val watchProgressFractions by vm.prefs.watchProgressFractions.collectAsState()
            val playerState by vm.playerController.state.collectAsState()
            val signInState by vm.signIn.collectAsState()
            val activeShortsViewer by vm.activeShortsViewer.collectAsState()
            val trendsRequestedTick by vm.trendsRequestedTick.collectAsState()
            val updateState by vm.updateManager.state.collectAsState()

            var currentTab by remember { mutableStateOf(MainTab.HOME) }
            var overlayPage by remember { mutableStateOf(OverlayPage.NONE) }
            var homeResetTick by remember { mutableStateOf(0) }
            var showSignInDialog by remember { mutableStateOf(false) }
            var showSplash by remember { mutableStateOf(true) }
            var wasInShortsTab by remember { mutableStateOf(false) }

            LaunchedEffect(trendsRequestedTick) {
                if (trendsRequestedTick > 0) {
                    if (vm.activeShortsViewer.value != null) {
                        vm.closeShortsViewer()
                    }
                    currentTab = MainTab.SHORTS
                }
            }

            LaunchedEffect(currentTab) {
                if (currentTab == MainTab.SHORTS) {
                    wasInShortsTab = true
                    if (playerState.currentVideo?.isShorts == false) {
                        vm.playerController.stopAndClose()
                    }
                } else if (wasInShortsTab) {
                    wasInShortsTab = false
                    if (vm.shortsFilter.value != com.utube.mobile.engine.ShortsFeedFilter.ALL) {
                        vm.selectShortsFilter(com.utube.mobile.engine.ShortsFeedFilter.ALL)
                    }
                    // Leaving Shorts tab stops Shorts playback (never keep Shorts in small landscape mini-player)
                    if (playerState.currentVideo?.isShorts == true) {
                        vm.playerController.stopAndClose()
                    }
                }
            }

            LaunchedEffect(playerState.currentVideo?.videoId) {
                val cur = playerState.currentVideo
                if (cur != null && !cur.isShorts && currentTab == MainTab.SHORTS) {
                    currentTab = MainTab.HOME
                }
            }

            LaunchedEffect(
                playerState.isPlaying,
                playerState.currentVideo?.videoId,
                playerState.currentVideo?.isShorts,
                playerState.videoWidth,
                playerState.videoHeight,
                prefs.backgroundPlayMode
            ) {
                updatePipParamsIfSupported()
            }

            LaunchedEffect(Unit) {
                delay(1600L)
                showSplash = false
            }

            val dark = when (prefs.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK, AppThemeMode.AMOLED -> true
            }

            val showFullPlayer = playerState.currentVideo != null &&
                (!playerState.isMiniPlayer || playerState.isInPip) &&
                currentTab != MainTab.SHORTS &&
                activeShortsViewer == null

            BackHandler(enabled = activeShortsViewer != null || showFullPlayer || overlayPage != OverlayPage.NONE) {
                when {
                    activeShortsViewer != null -> {
                        vm.closeShortsViewer()
                    }
                    showFullPlayer && playerState.isFullscreen -> {
                        setFullscreenMode(false)
                    }
                    showFullPlayer -> {
                        vm.playerController.setMiniPlayer(true)
                    }
                    overlayPage != OverlayPage.NONE -> {
                        overlayPage = OverlayPage.NONE
                    }
                }
            }

            CompositionLocalProvider(LocalWatchProgress provides watchProgressFractions) {
            UTubeTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Main Content
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (overlayPage) {
                            OverlayPage.SEARCH -> SearchScreen(
                                vm = vm,
                                onBack = { overlayPage = OverlayPage.NONE },
                                onOpenChannel = { cid, title ->
                                    vm.openChannel(cid, title)
                                    overlayPage = OverlayPage.CHANNEL
                                },
                                onPlayVideo = { item, queue ->
                                    vm.playerController.playVideo(item, queue)
                                },
                                onShareVideo = { item -> shareVideo(item, 0L) },
                                onOpenPlaylist = { plItem ->
                                    vm.openPlaylistScreen(plItem, isMusicMode = false)
                                    overlayPage = OverlayPage.PLAYLIST
                                }
                            )
                            OverlayPage.CHANNEL -> ChannelScreen(
                                vm = vm,
                                onBack = { overlayPage = OverlayPage.NONE },
                                onPlayVideo = { item, queue ->
                                    vm.playerController.playVideo(item, queue)
                                },
                                onOpenPlaylist = { plItem ->
                                    vm.openPlaylistScreen(plItem, isMusicMode = false)
                                    overlayPage = OverlayPage.PLAYLIST
                                }
                            )
                            OverlayPage.SETTINGS -> SettingsScreen(
                                vm = vm,
                                onBack = { overlayPage = OverlayPage.NONE },
                                onOpenSignIn = { showSignInDialog = true }
                            )
                            OverlayPage.NOTIFICATIONS -> NotificationsScreen(
                                vm = vm,
                                onBack = { overlayPage = OverlayPage.NONE },
                                onPlayNotificationVideo = { item ->
                                    overlayPage = OverlayPage.NONE
                                    if (item.isShorts) {
                                        vm.openShortsViewer(listOf(item), 0)
                                    } else {
                                        vm.playerController.playVideo(item)
                                    }
                                },
                                onOpenSearch = { overlayPage = OverlayPage.SEARCH },
                                onOpenChannel = { cid, title ->
                                    vm.openChannel(cid, title)
                                    overlayPage = OverlayPage.CHANNEL
                                }
                            )
                            OverlayPage.HISTORY -> HistoryScreen(
                                vm = vm,
                                onBack = { overlayPage = OverlayPage.NONE },
                                onPlayVideo = { item, queue ->
                                    vm.playerController.playVideo(item, queue)
                                }
                            )
                            OverlayPage.PLAYLIST -> PlaylistScreen(
                                vm = vm,
                                onBack = { overlayPage = OverlayPage.NONE },
                                onOpenSearch = { overlayPage = OverlayPage.SEARCH }
                            )
                            OverlayPage.NONE -> when (currentTab) {
                                MainTab.HOME -> HomeScreen(
                                    vm = vm,
                                    resetToHomeTick = homeResetTick,
                                    onOpenSearch = { overlayPage = OverlayPage.SEARCH },
                                    onOpenNotifications = { overlayPage = OverlayPage.NOTIFICATIONS },
                                    onOpenSubsTab = { currentTab = MainTab.SUBSCRIPTIONS },
                                    onOpenSettings = { overlayPage = OverlayPage.SETTINGS },
                                    onOpenChannel = { cid, title ->
                                        vm.openChannel(cid, title)
                                        overlayPage = OverlayPage.CHANNEL
                                    },
                                    onOpenPlaylist = { plItem, isMusic ->
                                        vm.openPlaylistScreen(plItem, isMusicMode = isMusic)
                                        overlayPage = OverlayPage.PLAYLIST
                                    },
                                    onPlayVideo = { item, queue ->
                                        vm.playerController.playVideo(item, queue)
                                    },
                                    onShareVideo = { item -> shareVideo(item, 0L) }
                                )
                                MainTab.SHORTS -> ShortsScreen(
                                    vm = vm,
                                    onOpenChannel = { cid, title ->
                                        vm.playerController.stopAndClose()
                                        vm.openChannel(cid, title)
                                        overlayPage = OverlayPage.CHANNEL
                                    },
                                    onOpenSearch = { overlayPage = OverlayPage.SEARCH },
                                    onShareVideo = { item -> shareVideo(item, 0L) }
                                )
                                MainTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                                    vm = vm,
                                    onOpenSearch = { overlayPage = OverlayPage.SEARCH },
                                    onOpenSignIn = { showSignInDialog = true },
                                    onOpenChannel = { cid, title ->
                                        vm.openChannel(cid, title)
                                        overlayPage = OverlayPage.CHANNEL
                                    },
                                    onPlayVideo = { item, queue ->
                                        vm.playerController.playVideo(item, queue)
                                    },
                                    onShareVideo = { item -> shareVideo(item, 0L) }
                                )
                                MainTab.YOU -> LibraryScreen(
                                    vm = vm,
                                    onOpenSettings = { overlayPage = OverlayPage.SETTINGS },
                                    onOpenSignIn = { showSignInDialog = true },
                                    onOpenSearch = { overlayPage = OverlayPage.SEARCH },
                                    onOpenNotifications = { overlayPage = OverlayPage.NOTIFICATIONS },
                                    onOpenHistory = { overlayPage = OverlayPage.HISTORY },
                                    onOpenChannel = { cid, title ->
                                        vm.openChannel(cid, title)
                                        overlayPage = OverlayPage.CHANNEL
                                    },
                                    onPlayVideo = { item, queue ->
                                        vm.playerController.playVideo(item, queue)
                                    },
                                    onOpenPlaylistScreen = { overlayPage = OverlayPage.PLAYLIST }
                                )
                            }
                        }
                    }

                    // Floating Mini-Player + Frosted YouTube Bottom Navigation Bar
                    val hideBottomNavOverlay = overlayPage == OverlayPage.SEARCH || overlayPage == OverlayPage.SETTINGS
                    if (!showFullPlayer && !hideBottomNavOverlay && !playerState.isInPip) {
                        val bottomGradTop = if (dark) Color(0xCC0F0F0F) else Color(0xCCFFFFFF)
                        val bottomGradEnd = if (dark) Color(0xF50F0F0F) else Color(0xF5FFFFFF)

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = playerState.currentVideo != null &&
                                    playerState.isMiniPlayer &&
                                    playerState.currentVideo?.isShorts != true &&
                                    activeShortsViewer == null,
                                enter = androidx.compose.animation.EnterTransition.None,
                                exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.88f, animationSpec = tween(100))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                        .padding(bottom = 10.dp)
                                ) {
                                    FloatingMiniPlayer(
                                        vm = vm,
                                        state = playerState,
                                        onExpand = {
                                            setFullscreenMode(false)
                                            vm.playerController.setMiniPlayer(false)
                                        },
                                        onTogglePlayPause = { vm.playerController.togglePlayPause() },
                                        onClose = { vm.playerController.stopAndClose() }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(bottomGradTop, bottomGradEnd)))
                                    .navigationBarsPadding()
                                    .height(56.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BottomNavButton(
                                    label = "Home",
                                    selected = currentTab == MainTab.HOME && overlayPage == OverlayPage.NONE,
                                    onClick = {
                                        if (activeShortsViewer != null) vm.closeShortsViewer()
                                        if (playerState.currentVideo != null && !playerState.isMiniPlayer && currentTab != MainTab.SHORTS) {
                                            vm.playerController.setMiniPlayer(true)
                                        }
                                        setFullscreenMode(false)
                                        overlayPage = OverlayPage.NONE
                                        currentTab = MainTab.HOME
                                        vm.selectHomeCategory(HomeCategory.ALL)
                                        homeResetTick++
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (currentTab == MainTab.HOME && overlayPage == OverlayPage.NONE) Icons.Filled.Home else Icons.Outlined.Home,
                                        contentDescription = "Home",
                                        modifier = Modifier.size(25.dp)
                                    )
                                }

                                BottomNavButton(
                                    label = "Shorts",
                                    selected = currentTab == MainTab.SHORTS && overlayPage == OverlayPage.NONE,
                                    onClick = {
                                        overlayPage = OverlayPage.NONE
                                        currentTab = MainTab.SHORTS
                                    }
                                ) {
                                    ShortsNavIcon(
                                        filled = currentTab == MainTab.SHORTS && overlayPage == OverlayPage.NONE,
                                        size = 24.dp
                                    )
                                }

                                BottomNavButton(
                                    label = "Subs",
                                    selected = currentTab == MainTab.SUBSCRIPTIONS && overlayPage == OverlayPage.NONE,
                                    onClick = {
                                        overlayPage = OverlayPage.NONE
                                        currentTab = MainTab.SUBSCRIPTIONS
                                    }
                                ) {
                                    SubscriptionsNavIcon(
                                        filled = currentTab == MainTab.SUBSCRIPTIONS && overlayPage == OverlayPage.NONE,
                                        size = 24.dp
                                    )
                                }

                                BottomNavButton(
                                    label = "You",
                                    selected = currentTab == MainTab.YOU && overlayPage == OverlayPage.NONE,
                                    onClick = {
                                        overlayPage = OverlayPage.NONE
                                        currentTab = MainTab.YOU
                                    }
                                ) {
                                    val avatar = signInState.selectedAccount?.avatarUrl
                                    if (!avatar.isNullOrBlank()) {
                                        AsyncImage(
                                            model = avatar,
                                            contentDescription = "You",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (currentTab == MainTab.YOU) Icons.Filled.AccountCircle else Icons.Outlined.AccountCircle,
                                            contentDescription = "You",
                                            modifier = Modifier.size(25.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showFullPlayer,
                        enter = slideInVertically(
                            initialOffsetY = { (it * 0.16f).toInt() },
                            animationSpec = tween(230, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(170)),
                        exit = if (playerState.isMiniPlayer) {
                            androidx.compose.animation.ExitTransition.None
                        } else {
                            fadeOut(animationSpec = tween(110))
                        }
                    ) {
                        WatchPlayerOverlay(
                            vm = vm,
                            onEnterPip = { enterPipIfSupported() },
                            onToggleFullscreen = { fs -> setFullscreenMode(fs) },
                            onOpenChannel = { cid, title ->
                                vm.playerController.setMiniPlayer(true)
                                setFullscreenMode(false)
                                vm.openChannel(cid, title)
                                overlayPage = OverlayPage.CHANNEL
                            },
                            onShareVideo = { item, sec -> shareVideo(item, sec) }
                        )
                    }

                    activeShortsViewer?.let { (shortsItems, startIdx) ->
                        val targetKey = "${shortsItems.getOrNull(startIdx)?.videoId ?: ""}_$startIdx"
                        val handleViewerBack: () -> Unit = {
                            val curF = vm.shortsFilter.value
                            if (curF == com.utube.mobile.engine.ShortsFeedFilter.LIVE ||
                                curF == com.utube.mobile.engine.ShortsFeedFilter.SUBSCRIPTIONS
                            ) {
                                vm.selectShortsFilter(com.utube.mobile.engine.ShortsFeedFilter.ALL)
                            } else {
                                vm.closeShortsViewer()
                            }
                        }
                        androidx.compose.runtime.key(targetKey) {
                            BackHandler(enabled = true, onBack = handleViewerBack)
                            ShortsFeedPager(
                                vm = vm,
                                items = shortsItems,
                                isLoading = false,
                                initialIndex = startIdx,
                                bottomNavPadding = 0.dp,
                                showBackButton = true,
                                onBack = handleViewerBack,
                                onRetry = {},
                                onLoadMore = { vm.loadMoreShorts() },
                                onOpenChannel = { cid, title ->
                                    vm.closeShortsViewer()
                                    vm.openChannel(cid, title)
                                    overlayPage = OverlayPage.CHANNEL
                                },
                                onOpenSearch = {
                                    vm.closeShortsViewer()
                                    overlayPage = OverlayPage.SEARCH
                                },
                                onShareVideo = { item -> shareVideo(item, 0L) }
                            )
                        }
                    }
                }

                val optionsVideo by vm.selectedOptionsVideo.collectAsState()
                if (showSignInDialog) {
                    SignInDialog(vm = vm, onDismiss = { showSignInDialog = false })
                }
                if (updateState.showDialog && updateState.updateReady) {
                    AlertDialog(
                        onDismissRequest = { vm.updateManager.dismissDialog() },
                        title = {
                            Text(
                                "GS Tube Update Available (${updateState.latestVersionName.orEmpty()})",
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("A new signed GS Tube release with updated SmartTube engine & API support is ready.")
                                if (updateState.changelog.isNotEmpty()) {
                                    updateState.changelog.take(6).forEach { line ->
                                        Text("• $line", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = { vm.updateManager.installUpdate() }) {
                                Text("Update Now")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { vm.updateManager.dismissDialog() }) {
                                Text("Later")
                            }
                        }
                    )
                }
                PlaylistPickerDialog(vm = vm)
                optionsVideo?.let { target ->
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    com.utube.mobile.ui.components.VideoOptionsBottomSheet(
                        item = target,
                        onDismiss = { vm.closeVideoOptions() },
                        onPlayNextInQueue = {
                            vm.playNextInQueue(target)
                            android.widget.Toast.makeText(ctx, "Added to play next", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onPlayLastInQueue = {
                            vm.addLastInQueue(target)
                            android.widget.Toast.makeText(ctx, "Added to queue", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onSaveToWatchLater = {
                            vm.saveToWatchLater(target)
                            android.widget.Toast.makeText(ctx, "Saved to Watch later", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onSaveToPlaylist = {
                            target.videoId?.let { vm.openPlaylistPicker(it) }
                        },
                        onGoToChannel = { cid ->
                            vm.playerController.setMiniPlayer(true)
                            setFullscreenMode(false)
                            vm.openChannel(cid, target.author)
                            overlayPage = OverlayPage.CHANNEL
                        },
                        onShare = { shareVideo(target, 0L) },
                        onNotInterested = {
                            vm.markNotInterested(target)
                            android.widget.Toast.makeText(ctx, "Video removed", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onDontRecommendChannel = {
                            vm.dontRecommendChannel(target)
                            android.widget.Toast.makeText(ctx, "Channel hidden from recommendations", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    )
                }

                AnimatedVisibility(
                    visible = showSplash,
                    exit = fadeOut(animationSpec = tween(280))
                ) {
                    YouTubeLaunchSplash(dark = dark)
                }
            }
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipControlReceiver) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val playerState = vm.playerController.state.value
            val mode = vm.prefs.state.value.backgroundPlayMode
            if (playerState.isPlaying && mode == BackgroundPlayMode.PIP) {
                enterPipIfSupported()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isInPictureInPictureMode) {
            wasInPipSession = false
            pipExitedAtMs = 0L
        }
    }

    override fun onStop() {
        super.onStop()
        val mode = vm.prefs.state.value.backgroundPlayMode
        val activityStopped = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val recentPipExit = pipExitedAtMs > 0L && (System.currentTimeMillis() - pipExitedAtMs) < 2500L
        val dismissedFromPip = (wasInPipSession || recentPipExit) && activityStopped
        if ((mode == BackgroundPlayMode.OFF || dismissedFromPip) && !isChangingConfigurations) {
            vm.playerController.pausePlayback(stopService = true)
        }
        if (!isInPictureInPictureMode && activityStopped) {
            wasInPipSession = false
            pipExitedAtMs = 0L
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            wasInPipSession = true
            pipExitedAtMs = 0L
        }
        vm.playerController.setInPip(isInPictureInPictureMode)
        if (!isInPictureInPictureMode) {
            pipExitedAtMs = System.currentTimeMillis()
            val closedInBackground = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (closedInBackground) {
                wasInPipSession = false
                pipExitedAtMs = 0L
                vm.playerController.pausePlayback(stopService = true)
            } else {
                // Keep pipExitedAtMs active briefly until onResume() or onStop() clarifies expand vs PiP X-dismiss
                val cur = vm.playerController.state.value.currentVideo
                if (cur?.isShorts != true) {
                    // Clicking the normal video PiP window restores in portrait default mode
                    setFullscreenMode(false)
                    vm.playerController.setMiniPlayer(false)
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val isLand = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        val st = vm.playerController.state.value
        if (st.currentVideo != null && !st.isMiniPlayer) {
            vm.playerController.setFullscreen(isLand)
            applySystemBars(!isLand)
        }
    }

    private fun setFullscreenMode(fullscreen: Boolean) {
        vm.playerController.setFullscreen(fullscreen)
        requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        applySystemBars(!fullscreen)
    }

    private fun applySystemBars(show: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (show) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun buildPipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) return null

        val st = vm.playerController.state.value
        val isShort = st.currentVideo?.isShorts == true
        val rawW = st.videoWidth.takeIf { it > 0 } ?: if (isShort) 9 else 16
        val rawH = st.videoHeight.takeIf { it > 0 } ?: if (isShort) 16 else 9
        // Android requires PiP aspect ratio strictly in [0.418410, 2.390000]
        val clampedRatio = (rawW.toFloat() / rawH.toFloat()).coerceIn(0.42f, 2.38f)
        val scaledW = (clampedRatio * 1000f).toInt().coerceAtLeast(420)
        val ratio = Rational(scaledW, 1000)

        fun pipAction(actionCode: Int, iconRes: Int, title: String): RemoteAction {
            val intent = Intent(ACTION_PIP_CONTROL).apply {
                setPackage(packageName)
                putExtra(EXTRA_PIP_ACTION, actionCode)
            }
            val pi = PendingIntent.getBroadcast(
                this,
                actionCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return RemoteAction(Icon.createWithResource(this, iconRes), title, title, pi)
        }

        val actions = arrayListOf(
            pipAction(PIP_PREV, android.R.drawable.ic_media_previous, "Previous"),
            pipAction(
                PIP_PLAY_PAUSE,
                if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (st.isPlaying) "Pause" else "Play"
            ),
            pipAction(PIP_NEXT, android.R.drawable.ic_media_next, "Next")
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(actions)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val autoEnter = st.currentVideo != null &&
                st.isPlaying &&
                vm.prefs.state.value.backgroundPlayMode == BackgroundPlayMode.PIP
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updatePipParamsIfSupported() {
        val params = buildPipParams() ?: return
        runCatching { setPictureInPictureParams(params) }
    }

    private fun enterPipIfSupported() {
        val params = buildPipParams() ?: return
        runCatching { enterPictureInPictureMode(params) }
    }

    private fun shareVideo(item: VideoCardItem, positionSec: Long) {
        val vid = item.videoId ?: return
        val url = if (positionSec > 0) "https://youtu.be/$vid?t=$positionSec" else "https://youtu.be/$vid"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(shareIntent, "Share video"))
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val notifVideoId = intent.getStringExtra(UploadNotificationManager.EXTRA_VIDEO_ID)
        if (!notifVideoId.isNullOrBlank()) {
            val title = intent.getStringExtra(UploadNotificationManager.EXTRA_VIDEO_TITLE) ?: "Loading…"
            val author = intent.getStringExtra(UploadNotificationManager.EXTRA_VIDEO_AUTHOR)
            val thumb = intent.getStringExtra(UploadNotificationManager.EXTRA_VIDEO_THUMB)
            val isShortNotif = intent.getBooleanExtra(UploadNotificationManager.EXTRA_IS_SHORTS, false)
            val stubItem = createVideoStub(notifVideoId, title, author, thumb).copy(isShorts = isShortNotif)
            if (isShortNotif) {
                vm.openShortsViewer(listOf(stubItem), 0)
            } else {
                vm.playerController.playVideo(stubItem)
            }
            vm.refreshNotifications(markRead = true)
            return
        }

        val text = intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val vid = extractVideoId(text)
        if (vid != null) {
            if (text.contains("/shorts/", ignoreCase = true)) {
                vm.openShortsViewer(listOf(createVideoStub(vid, "Short", null, null).copy(isShorts = true)), 0)
            } else {
                vm.playerController.playVideo(createVideoStub(vid, "Loading…", null, null))
            }
            return
        }
        extractChannelId(text)?.let { cid ->
            vm.openChannel(cid, null)
            return
        }
        extractHandleOrQuery(text)?.let { q ->
            vm.executeSearch(q)
        }
    }

    private fun extractVideoId(url: String): String? {
        val patterns = listOf(
            Regex("""vnd\.youtube:(?://)?([A-Za-z0-9_-]{11})"""),
            Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
            Regex("""[?&]v=([A-Za-z0-9_-]{11})"""),
            Regex("""/shorts/([A-Za-z0-9_-]{11})"""),
            Regex("""/live/([A-Za-z0-9_-]{11})"""),
            Regex("""/embed/([A-Za-z0-9_-]{11})"""),
            Regex("""/v/([A-Za-z0-9_-]{11})""")
        )
        for (p in patterns) {
            val m = p.find(url)
            if (m != null) return m.groupValues[1]
        }
        return null
    }

    private fun extractChannelId(url: String): String? {
        val m = Regex("""youtube\.com/channel/(UC[A-Za-z0-9_-]+)""").find(url)
        return m?.groupValues?.getOrNull(1)
    }

    private fun extractHandleOrQuery(url: String): String? {
        val m = Regex("""youtube\.com/@([A-Za-z0-9_.-]+)""").find(url)
        return m?.groupValues?.getOrNull(1)?.let { "@$it" }
    }

    private fun createVideoStub(
        videoId: String,
        titleText: String,
        authorText: String?,
        thumbUrl: String?
    ): VideoCardItem {
        val item: MediaItem = object : YouTubeMediaItem() {
            override fun getVideoId(): String = videoId
            override fun getTitle(): String = titleText
            override fun getAuthor(): String? = authorText
            override fun getCardImageUrl(): String? = thumbUrl
        }
        return VideoCardItem.from(item)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
    }
}

@androidx.compose.runtime.Composable
private fun BottomNavButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @androidx.compose.runtime.Composable () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .semantics { contentDescription = label }
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides
                if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            icon()
        }
    }
}

@androidx.compose.runtime.Composable
private fun YouTubeLaunchSplash(dark: Boolean) {
    val logoScale = remember { Animatable(0.74f) }
    val textAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            logoScale.animateTo(1.06f, animationSpec = tween(320, easing = FastOutSlowInEasing))
            logoScale.animateTo(1.0f, animationSpec = tween(160, easing = FastOutSlowInEasing))
        }
        launch {
            delay(80L)
            textAlpha.animateTo(1f, animationSpec = tween(260))
        }
    }

    val bg = if (dark) Color(0xFF0F0F0F) else Color(0xFFFFFFFF)
    val fg = if (dark) Color(0xFFF1F1F1) else Color(0xFF0F0F0F)
    val subFg = if (dark) Color(0xFFAAAAAA) else Color(0xFF606060)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(id = R.drawable.ic_gs_tube_badge),
                contentDescription = "GS Tube",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                    }
                    .width(96.dp)
                    .height(68.dp)
            )

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "GS Tube",
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
                color = fg,
                modifier = Modifier.graphicsLayer { alpha = textAlpha.value }
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Built By Gobind sharma",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = subFg,
                modifier = Modifier.graphicsLayer { alpha = textAlpha.value }
            )
        }
    }
}
