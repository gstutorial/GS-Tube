package com.gstube.tv

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Rational
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.gstube.tv.engine.BackgroundPlayMode
import com.gstube.tv.engine.HomeCategory
import com.gstube.tv.engine.TvSidebarSection
import com.gstube.tv.ui.CategoryFeedState
import com.gstube.tv.ui.TvViewModel
import com.gstube.tv.ui.components.TvBrandHeader
import com.gstube.tv.ui.components.tvClickable
import com.gstube.tv.ui.player.TvWatchPlayerOverlay
import com.gstube.tv.ui.screens.ProfilePickerScreen
import com.gstube.tv.ui.screens.ProfileSplashOverlay
import com.gstube.tv.ui.screens.TvBrowseScreen
import com.gstube.tv.ui.screens.TvChannelOverlay
import com.gstube.tv.ui.screens.TvLibraryScreen
import com.gstube.tv.ui.screens.TvPlaylistOverlay
import com.gstube.tv.ui.screens.TvSearchScreen
import com.gstube.tv.ui.screens.TvSettingsScreen
import com.gstube.tv.ui.screens.TvShortsScreen
import com.gstube.tv.ui.screens.TvSidebar
import com.gstube.tv.ui.screens.TvSubscriptionsScreen
import com.gstube.tv.ui.theme.GSTubeTvTheme
import com.gstube.tv.ui.theme.TvColors

class MainActivity : ComponentActivity() {

    private val vm: TvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GSTubeTvTheme {
                GSTubeTvAppRoot(
                    vm = vm,
                    onRequestPip = { tryEnterPip() }
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val pState = vm.playerController.state.value
        val bgMode = vm.prefs.state.value.backgroundPlayMode
        if (bgMode == BackgroundPlayMode.PIP && pState.isPlayerOpen && pState.currentVideo != null && !pState.isInPip) {
            tryEnterPip()
        } else if (bgMode == BackgroundPlayMode.ALWAYS && pState.currentVideo != null) {
            vm.playerController.setBackgroundAudioMode(true)
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        vm.playerController.setInPip(isInPictureInPictureMode)
        if (!isInPictureInPictureMode && vm.playerController.state.value.isPlayerOpen) {
            vm.playerController.openActivePlayerUi()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode && !isChangingConfigurations) {
            vm.playerController.handleAppBackgrounded()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    vm.playerController.togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    vm.playerController.setPlayWhenReadyRemote(true)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    vm.playerController.setPlayWhenReadyRemote(false)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_STOP -> {
                    val pState = vm.playerController.state.value
                    if (pState.isPlayerOpen) {
                        vm.playerController.closePlayerUi(keepAudioInBackground = false)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> {
                    if (vm.playerController.state.value.currentVideo != null) {
                        vm.playerController.seekBy(10_000L)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> {
                    if (vm.playerController.state.value.currentVideo != null) {
                        vm.playerController.seekBy(-10_000L)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    if (vm.playerController.playNextIfAvailable()) return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if (vm.playerController.playPreviousIfAvailable()) return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    val pState = vm.playerController.state.value
                    // Let WatchPlayer overlay & ProfilePicker modal handle their own Back key cleanly when open
                    if (pState.isPlayerOpen && !pState.isInPip) return super.dispatchKeyEvent(event)
                    if (vm.playlistOverlay.value != null) {
                        vm.closePlaylistOverlay()
                        return true
                    }
                    if (vm.channelOverlay.value != null) {
                        vm.closeChannelOverlay()
                        return true
                    }
                    if (vm.showProfilePicker.value && vm.pairingCode.value != null) {
                        vm.cancelPairing()
                        return true
                    }
                    if (!vm.showProfilePicker.value && vm.selectedSection.value != TvSidebarSection.HOME) {
                        vm.selectSection(TvSidebarSection.HOME)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    fun tryEnterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val pState = vm.playerController.state.value
            if (pState.currentVideo == null) return
            val w = pState.videoWidth.takeIf { it > 0 } ?: 16
            val h = pState.videoHeight.takeIf { it > 0 } ?: 9
            val ratio = if (w.toFloat() / h.toFloat() in 0.45f..2.3f) Rational(w, h) else Rational(16, 9)
            runCatching {
                val params = PictureInPictureParams.Builder().setAspectRatio(ratio).build()
                enterPictureInPictureMode(params)
            }
        }
    }
}

@Composable
private fun GSTubeTvAppRoot(
    vm: TvViewModel,
    onRequestPip: () -> Unit
) {
    val showProfilePicker by vm.showProfilePicker.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val selectedAccount by vm.selectedAccount.collectAsState()
    val isGuest by vm.isGuestMode.collectAsState()
    val activeKidsProfile by vm.activeKidsProfile.collectAsState()
    val profileSplash by vm.profileSplash.collectAsState()
    val pairingCode by vm.pairingCode.collectAsState()

    val selectedSection by vm.selectedSection.collectAsState()
    val feeds by vm.feeds.collectAsState()
    val subsState by vm.subsState.collectAsState()
    val libraryState by vm.libraryState.collectAsState()
    val searchState by vm.searchState.collectAsState()
    val shortsState by vm.shortsState.collectAsState()
    val playlistOverlay by vm.playlistOverlay.collectAsState()
    val channelOverlay by vm.channelOverlay.collectAsState()

    val settings by vm.prefs.state.collectAsState()
    val watchProgress by vm.prefs.watchProgressFractions.collectAsState()
    val playerState by vm.playerController.state.collectAsState()
    val updateState by vm.updateManager.state.collectAsState()
    val extraRelatedShelves by vm.playerRelatedShelves.collectAsState()
    val isLoadingMoreRelated by vm.isLoadingMoreRelated.collectAsState()
    val wifiRemoteState by vm.wifiRemoteState.collectAsState()

    var sidebarExpanded by remember { mutableStateOf(false) }
    var restoreFocusNonce by remember { mutableIntStateOf(0) }
    var wasOverlayOpen by remember { mutableStateOf(false) }
    val anyOverlayOpen = playerState.isPlayerOpen || playlistOverlay != null || channelOverlay != null
    LaunchedEffect(anyOverlayOpen) {
        if (wasOverlayOpen && !anyOverlayOpen) {
            restoreFocusNonce++
        }
        wasOverlayOpen = anyOverlayOpen
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    var isVoiceListening by remember { mutableStateOf(false) }
    var voicePartialText by remember { mutableStateOf("") }
    var activeRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    val voiceFallbackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        isVoiceListening = false
        voicePartialText = ""
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            vm.selectSection(TvSidebarSection.SEARCH)
            vm.updateSearchQuery(spoken)
            vm.runSearch(spoken)
        }
    }

    fun stopInAppVoiceSearch() {
        runCatching {
            activeRecognizer?.stopListening()
            activeRecognizer?.destroy()
        }
        activeRecognizer = null
        isVoiceListening = false
        voicePartialText = ""
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecognizer?.destroy() }
            activeRecognizer = null
        }
    }

    fun startVoiceRecognizerSession() {
        vm.selectSection(TvSidebarSection.SEARCH)
        vm.setSearchKeyboardVisible(true)
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            isVoiceListening = true
            voicePartialText = ""
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now...")
            }
            runCatching { voiceFallbackLauncher.launch(intent) }.onFailure {
                isVoiceListening = false
                Toast.makeText(context, "Voice search unavailable — use on-screen keyboard", Toast.LENGTH_SHORT).show()
            }
            return
        }
        stopInAppVoiceSearch()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        activeRecognizer = recognizer
        isVoiceListening = true
        voicePartialText = ""
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onPartialResults(partialResults: Bundle?) {
                val part = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!part.isNullOrBlank()) voicePartialText = part
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                stopInAppVoiceSearch()
                if (!spoken.isNullOrBlank()) {
                    vm.updateSearchQuery(spoken)
                    vm.runSearch(spoken)
                }
            }
            override fun onError(error: Int) {
                stopInAppVoiceSearch()
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    Toast.makeText(context, "Didn't catch that. Try again or type.", Toast.LENGTH_SHORT).show()
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { recognizer.startListening(intent) }.onFailure {
            stopInAppVoiceSearch()
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceRecognizerSession()
        else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            }
            runCatching { voiceFallbackLauncher.launch(intent) }.onFailure {
                Toast.makeText(context, "Microphone permission required for voice search", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchVoiceSearch() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) startVoiceRecognizerSession()
        else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    BackHandler(
        enabled = isVoiceListening || playerState.isPlayerOpen || playlistOverlay != null || channelOverlay != null ||
            (selectedSection != TvSidebarSection.HOME && !showProfilePicker)
    ) {
        when {
            isVoiceListening -> stopInAppVoiceSearch()
            playerState.isPlayerOpen -> {
                val keepAudio = settings.backgroundPlayMode == BackgroundPlayMode.ALWAYS
                vm.playerController.closePlayerUi(keepAudioInBackground = keepAudio)
            }
            playlistOverlay != null -> vm.closePlaylistOverlay()
            channelOverlay != null -> vm.closeChannelOverlay()
            selectedSection == TvSidebarSection.SEARCH && !searchState.showKeyboard -> vm.setSearchKeyboardVisible(true)
            selectedSection != TvSidebarSection.HOME -> vm.selectSection(TvSidebarSection.HOME)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(TvColors.Background)) {
        if (showProfilePicker && !playerState.isPlayerOpen) {
            ProfilePickerScreen(
                accounts = accounts,
                kidsProfiles = settings.kidsProfiles,
                defaultKidsParentAccountId = settings.defaultKidsParentAccountId,
                pairingCode = pairingCode,
                onSelectAccount = { vm.selectProfileAndEnter(it) },
                onSelectKidsProfile = { vm.selectKidsProfileAndEnter(it) },
                onWatchAsGuest = { vm.enterAsGuest() },
                onStartAddAccount = { vm.startAddAccountPairing() },
                onCancelPairing = { vm.cancelPairing() },
                onCreateKidsProfile = { pid, name, avIdx, age ->
                    vm.createKidsProfileForAccount(pid, name, avIdx, age)
                },
                onUpdateKidsProfile = { id, name, avIdx, age, parentId ->
                    vm.updateKidsProfile(id, name, avIdx, age, parentId)
                },
                onRemoveKidsProfile = { vm.deleteKidsProfile(it) },
                onRemoveAccount = { vm.removeAccount(it) }
            )
        } else {
            Row(modifier = Modifier.fillMaxSize()) {
                TvSidebar(
                    selectedSection = selectedSection,
                    account = selectedAccount,
                    activeKidsProfile = activeKidsProfile,
                    isGuest = isGuest,
                    isExpanded = sidebarExpanded,
                    overlayActive = anyOverlayOpen,
                    onSidebarFocusChange = { sidebarExpanded = it },
                    onProfileClick = { vm.openProfilePicker() },
                    onSelectSection = { vm.selectSection(it) },
                    onEnterContent = {
                        sidebarExpanded = false
                        restoreFocusNonce++
                    }
                )

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (selectedSection != TvSidebarSection.SHORTS &&
                        selectedSection != TvSidebarSection.SEARCH &&
                        selectedSection != TvSidebarSection.SETTINGS &&
                        selectedSection != TvSidebarSection.SUBSCRIPTIONS
                    ) {
                        TvBrandHeader(
                            section = selectedSection,
                            backgroundTrackTitle = if (playerState.isBackgroundAudioOnly) playerState.currentVideo?.title else null,
                            onVoiceSearchClick = { launchVoiceSearch() },
                            onSearchBarClick = { vm.selectSection(TvSidebarSection.SEARCH) },
                            onResumeBackgroundPlayer = { vm.playerController.openActivePlayerUi() }
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedSection) {
                            TvSidebarSection.HOME,
                            TvSidebarSection.MUSIC,
                            TvSidebarSection.KIDS,
                            TvSidebarSection.NEWS,
                            TvSidebarSection.LIVE,
                            TvSidebarSection.GAMING,
                            TvSidebarSection.PODCASTS -> {
                                val cat = when (selectedSection) {
                                    TvSidebarSection.MUSIC -> HomeCategory.MUSIC
                                    TvSidebarSection.KIDS -> HomeCategory.KIDS
                                    TvSidebarSection.NEWS -> HomeCategory.NEWS
                                    TvSidebarSection.LIVE -> HomeCategory.LIVE
                                    TvSidebarSection.GAMING -> HomeCategory.GAMING
                                    TvSidebarSection.PODCASTS -> HomeCategory.PODCASTS
                                    else -> HomeCategory.ALL
                                }
                                val feedState = feeds[cat] ?: CategoryFeedState()
                                TvBrowseScreen(
                                    section = selectedSection,
                                    category = cat,
                                    feed = feedState,
                                    watchProgressMap = watchProgress,
                                    newsCountry = settings.newsCountry,
                                    newsState = settings.newsState,
                                    autoResumeEnabled = vm.prefs.isAutoResumeEnabled(cat),
                                    suppressAutoFocus = sidebarExpanded,
                                    restoreFocusTrigger = restoreFocusNonce,
                                    onRefresh = { vm.loadCategory(cat, force = true) },
                                    onLoadMore = { vm.loadMoreCategory(cat) },
                                    onChangeNewsLocation = { c, s -> vm.setNewsLocation(c, s) },
                                    onCardFocused = { vm.onCardFocused(it) },
                                    onItemClick = { item, queue -> vm.openItem(item, queue) }
                                )
                            }

                            TvSidebarSection.SEARCH -> {
                                val rec = feeds[HomeCategory.ALL]?.items.orEmpty()
                                TvSearchScreen(
                                    state = searchState,
                                    searchHistory = settings.searchHistory,
                                    recommendedVideos = rec,
                                    watchProgressMap = watchProgress,
                                    isVoiceListening = isVoiceListening,
                                    voicePartialText = voicePartialText,
                                    suppressAutoFocus = sidebarExpanded,
                                    restoreFocusTrigger = restoreFocusNonce,
                                    onQueryChange = { vm.updateSearchQuery(it) },
                                    onSubmitSearch = { vm.runSearch(it) },
                                    onSetKeyboardVisible = { vm.setSearchKeyboardVisible(it) },
                                    onLoadMoreResults = { vm.loadMoreSearch() },
                                    onVoiceSearchClick = { launchVoiceSearch() },
                                    onCancelVoiceSearch = { stopInAppVoiceSearch() },
                                    onCardFocused = { vm.onCardFocused(it) },
                                    onItemClick = { item, queue -> vm.openItem(item, queue, forceMusicMode = false) }
                                )
                            }

                            TvSidebarSection.SHORTS -> {
                                TvShortsScreen(
                                    state = shortsState,
                                    playerController = vm.playerController,
                                    suppressAutoFocus = sidebarExpanded,
                                    onOpenChannel = { item ->
                                        item.channelId?.let { cid ->
                                            vm.openChannel(cid, item.author ?: "Channel", null)
                                        }
                                    }
                                )
                            }

                            TvSidebarSection.SUBSCRIPTIONS -> {
                                TvSubscriptionsScreen(
                                    state = subsState,
                                    watchProgressMap = watchProgress,
                                    suppressAutoFocus = sidebarExpanded,
                                    restoreFocusTrigger = restoreFocusNonce,
                                    onSelectChannel = { vm.filterSubscriptionsByChannel(it) },
                                    onOpenChannelPage = { ch -> vm.openChannelCard(ch) },
                                    onCardFocused = { vm.onCardFocused(it) },
                                    onItemClick = { item, queue -> vm.openItem(item, queue, forceMusicMode = false) }
                                )
                            }

                            TvSidebarSection.LIBRARY -> {
                                TvLibraryScreen(
                                    state = libraryState,
                                    localWatchLater = settings.watchLaterVideos,
                                    watchProgressMap = watchProgress,
                                    suppressAutoFocus = sidebarExpanded,
                                    restoreFocusTrigger = restoreFocusNonce,
                                    onJumpToSection = { vm.selectSection(it) },
                                    onRefreshLibrary = { vm.loadLibrary(force = true) },
                                    onCardFocused = { vm.onCardFocused(it) },
                                    onItemClick = { item, queue -> vm.openItem(item, queue) }
                                )
                            }

                            TvSidebarSection.SETTINGS -> {
                                TvSettingsScreen(
                                    settings = settings,
                                    prefs = vm.prefs,
                                    updateState = updateState,
                                    wifiRemoteState = wifiRemoteState,
                                    accounts = accounts,
                                    selectedAccount = selectedAccount,
                                    isGuest = isGuest,
                                    onSetLandingSection = { vm.setLandingSectionForCurrentAccount(it) },
                                    onSetDefaultKidsParent = { vm.setDefaultKidsParentAccount(it) },
                                    onChangeNewsLocation = { c, s -> vm.setNewsLocation(c, s) },
                                    onToggleDialRemote = { vm.dialRemoteManager.setEnabled(it) },
                                    onRefreshTvLinkCode = { vm.dialRemoteManager.refreshPairingCode() },
                                    onSwitchProfileClick = { vm.openProfilePicker() },
                                    onClearAllHistory = { vm.clearWatchAndSearchHistory() },
                                    onCheckUpdates = { vm.updateManager.checkNowManual() },
                                    onInstallUpdate = { vm.updateManager.reopenDialog() }
                                )
                            }
                        }
                    }
                }
            }
        }

        channelOverlay?.let { chState ->
            TvChannelOverlay(
                state = chState,
                watchProgressMap = watchProgress,
                isTopOverlayOpen = playerState.isPlayerOpen || playlistOverlay != null,
                onClose = { vm.closeChannelOverlay() },
                onToggleSubscribe = { vm.toggleChannelSubscription() },
                onCardFocused = { vm.onCardFocused(it) },
                onItemClick = { item, queue -> vm.openItem(item, queue) }
            )
        }

        playlistOverlay?.let { plState ->
            TvPlaylistOverlay(
                state = plState,
                isPlayerOpen = playerState.isPlayerOpen,
                onClose = { vm.closePlaylistOverlay() },
                onTrackFocused = { vm.onCardFocused(it) },
                onPlayTrack = { track, all ->
                    vm.playerController.playVideo(
                        item = track,
                        queue = all,
                        isMusicMode = plState.isMusicMode,
                        contentCategory = if (plState.isMusicMode) HomeCategory.MUSIC else HomeCategory.ALL,
                        playlistTitle = plState.title,
                        playlistId = plState.playlistId
                    )
                }
            )
        }

        if (playerState.isPlayerOpen && playerState.currentVideo != null) {
            val activeCat = if (playerState.isMusicMode) HomeCategory.MUSIC else playerState.contentCategory
            val fallbackRec = feeds[activeCat]?.items.orEmpty().let { list ->
                if (activeCat == HomeCategory.ALL) list.ifEmpty { feeds[HomeCategory.ALL]?.items.orEmpty() } else list
            }
            val fallbackShelves = feeds[activeCat]?.shelves.orEmpty()
            TvWatchPlayerOverlay(
                state = playerState,
                controller = vm.playerController,
                fallbackRecommended = fallbackRec,
                fallbackShelves = fallbackShelves,
                extraRelatedShelves = extraRelatedShelves,
                isLoadingMoreRelated = isLoadingMoreRelated,
                onLoadMoreRelated = { existing ->
                    playerState.currentVideo?.let { curVid ->
                        vm.loadMorePlayerRelated(curVid, activeCat, existing)
                    }
                    vm.loadMoreCategory(activeCat)
                },
                onPrefetchCard = { vm.onCardFocused(it) },
                onRequestPip = onRequestPip,
                onOpenChannel = { cid, title, av -> vm.openChannel(cid, title, av) },
                onClosePlayer = {
                    val keepAudio = settings.backgroundPlayMode == BackgroundPlayMode.ALWAYS
                    vm.playerController.closePlayerUi(keepAudioInBackground = keepAudio)
                }
            )
        }

        profileSplash?.let { splash ->
            ProfileSplashOverlay(splash)
        }

        if (updateState.showDialog && !playerState.isInPip && profileSplash == null) {
            val installFocus = remember { FocusRequester() }
            val laterFocus = remember { FocusRequester() }
            LaunchedEffect(updateState.latestVersionName, updateState.showDialog) {
                kotlinx.coroutines.delay(80L)
                runCatching { installFocus.requestFocus() }
            }
            AlertDialog(
                onDismissRequest = { vm.updateManager.dismissDialog() },
                containerColor = Color(0xFF1A1A20),
                titleContentColor = Color.White,
                textContentColor = TvColors.TextSecondary,
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "GS Tube TV Update Available",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Installed v${BuildConfig.VERSION_NAME}  →  New v${updateState.latestVersionName.orEmpty()}",
                            color = Color(0xFFFCA5A5),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = updateState.changelog.takeIf { it.isNotEmpty() }
                                ?.take(6)
                                ?.joinToString("\n• ", prefix = "• ")
                                ?: "• Updated SmartTube engine & YouTube API compatibility fixes ready to install.",
                            color = Color(0xFFE4E4E7),
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                        val hint = updateState.statusText?.takeIf {
                            it.contains("source", ignoreCase = true) ||
                                it.contains("Allow", ignoreCase = true)
                        }
                        if (hint != null) {
                            Text(
                                text = hint,
                                color = Color(0xFFFBBF24),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                },
                confirmButton = {
                    var upFoc by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .focusRequester(installFocus)
                            .scale(if (upFoc) 1.05f else 1f)
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        runCatching { laterFocus.requestFocus() }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT,
                                    KeyEvent.KEYCODE_DPAD_UP,
                                    KeyEvent.KEYCODE_DPAD_DOWN -> true
                                    else -> false
                                }
                            }
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (upFoc) TvColors.Red else Color(0xFF991B1B))
                            .border(
                                width = if (upFoc) 2.dp else 1.dp,
                                color = if (upFoc) Color.White else Color(0x66FFFFFF),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .tvClickable(onFocusChange = { upFoc = it }) {
                                vm.updateManager.installUpdate()
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Install Update", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    var laterFoc by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .focusRequester(laterFocus)
                            .scale(if (laterFoc) 1.05f else 1f)
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        runCatching { installFocus.requestFocus() }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_LEFT,
                                    KeyEvent.KEYCODE_DPAD_UP,
                                    KeyEvent.KEYCODE_DPAD_DOWN -> true
                                    else -> false
                                }
                            }
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (laterFoc) TvColors.Red else Color(0xFF2B2B32))
                            .border(
                                width = if (laterFoc) 2.dp else 1.dp,
                                color = if (laterFoc) Color.White else Color(0x44FFFFFF),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .tvClickable(onFocusChange = { laterFoc = it }) {
                                vm.updateManager.dismissDialog()
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Later", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    }
}
