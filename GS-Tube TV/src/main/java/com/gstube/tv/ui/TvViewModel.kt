package com.gstube.tv.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import coil.request.ImageRequest
import com.gstube.tv.engine.AccountUi
import com.gstube.tv.engine.ChannelAvatarRepository
import com.gstube.tv.engine.FeedShelf
import com.gstube.tv.engine.HistoryFeedPage
import com.gstube.tv.engine.HomeCategory
import com.gstube.tv.engine.HomeFeedPage
import com.gstube.tv.engine.KidsProfileUi
import com.gstube.tv.engine.PlaylistScreenUiState
import com.gstube.tv.engine.ProfileSplashState
import com.gstube.tv.engine.TvPreferences
import com.gstube.tv.engine.TvRepository
import com.gstube.tv.engine.TvSidebarSection
import com.gstube.tv.engine.UpdateManager
import com.gstube.tv.engine.VideoCardItem
import com.gstube.tv.player.TvDialRemoteManager
import com.gstube.tv.player.TvPlayerController
import com.gstube.tv.player.WifiRemoteUiState
import com.liskovsoft.mediaserviceinterfaces.RemoteControlService
import com.liskovsoft.mediaserviceinterfaces.data.Command
import io.reactivex.disposables.Disposable
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class CategoryFeedState(
    val shelves: List<FeedShelf> = emptyList(),
    val items: List<VideoCardItem> = emptyList(),
    val tvCont: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val radioOffset: Int = 0,
    val subtitleHint: String? = null
)

data class SubscriptionsTvUiState(
    val channels: List<VideoCardItem> = emptyList(),
    val selectedChannelId: String? = null, // null = All
    val videos: List<VideoCardItem> = emptyList(),
    val shorts: List<VideoCardItem> = emptyList(),
    val isLoading: Boolean = false
)

data class LibraryTvUiState(
    val history: HistoryFeedPage? = null,
    val watchLater: List<VideoCardItem> = emptyList(),
    val likedVideos: List<VideoCardItem> = emptyList(),
    val playlists: List<FeedShelf> = emptyList(),
    val isLoading: Boolean = false
)

data class SearchTvUiState(
    val query: String = "",
    val results: List<VideoCardItem> = emptyList(),
    val shelves: List<FeedShelf> = emptyList(),
    val continuationToken: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val showKeyboard: Boolean = true
)

data class ShortsTvUiState(
    val items: List<VideoCardItem> = emptyList(),
    val currentIndex: Int = 0,
    val reelCont: String? = null,
    val isLoading: Boolean = false
)

data class ChannelOverlayUiState(
    val channelId: String? = null,
    val title: String = "",
    val handle: String? = null,
    val subscriberCount: String? = null,
    val description: String? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val isSubscribed: Boolean = false,
    val isTogglingSub: Boolean = false,
    val shelves: List<FeedShelf> = emptyList(),
    val isLoading: Boolean = false
)

class TvViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = TvPreferences(app)
    val repository = TvRepository(prefs)
    val avatarRepository = ChannelAvatarRepository(app)
    val playerController = TvPlayerController(app, repository, prefs)
    val updateManager = UpdateManager(app)

    private val _selectedSection = MutableStateFlow(TvSidebarSection.HOME)
    val selectedSection: StateFlow<TvSidebarSection> = _selectedSection.asStateFlow()

    private val _showProfilePicker = MutableStateFlow(prefs.state.value.showProfilePickerOnStartup)
    val showProfilePicker: StateFlow<Boolean> = _showProfilePicker.asStateFlow()

    private val _accounts = MutableStateFlow<List<AccountUi>>(emptyList())
    val accounts: StateFlow<List<AccountUi>> = _accounts.asStateFlow()

    private val _selectedAccount = MutableStateFlow<AccountUi?>(null)
    val selectedAccount: StateFlow<AccountUi?> = _selectedAccount.asStateFlow()

    private val _isGuestMode = MutableStateFlow(false)
    val isGuestMode: StateFlow<Boolean> = _isGuestMode.asStateFlow()

    private val _activeKidsProfile = MutableStateFlow<KidsProfileUi?>(null)
    val activeKidsProfile: StateFlow<KidsProfileUi?> = _activeKidsProfile.asStateFlow()

    private val _profileSplash = MutableStateFlow<ProfileSplashState?>(null)
    val profileSplash: StateFlow<ProfileSplashState?> = _profileSplash.asStateFlow()

    private val _pairingCode = MutableStateFlow<String?>(null)
    val pairingCode: StateFlow<String?> = _pairingCode.asStateFlow()

    private val _feeds = MutableStateFlow<Map<HomeCategory, CategoryFeedState>>(emptyMap())
    val feeds: StateFlow<Map<HomeCategory, CategoryFeedState>> = _feeds.asStateFlow()

    private val _subsState = MutableStateFlow(SubscriptionsTvUiState())
    val subsState: StateFlow<SubscriptionsTvUiState> = _subsState.asStateFlow()

    private val _libraryState = MutableStateFlow(LibraryTvUiState())
    val libraryState: StateFlow<LibraryTvUiState> = _libraryState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchTvUiState())
    val searchState: StateFlow<SearchTvUiState> = _searchState.asStateFlow()

    private val _shortsState = MutableStateFlow(ShortsTvUiState())
    val shortsState: StateFlow<ShortsTvUiState> = _shortsState.asStateFlow()

    private val _playlistOverlay = MutableStateFlow<PlaylistScreenUiState?>(null)
    val playlistOverlay: StateFlow<PlaylistScreenUiState?> = _playlistOverlay.asStateFlow()

    private val _channelOverlay = MutableStateFlow<ChannelOverlayUiState?>(null)
    val channelOverlay: StateFlow<ChannelOverlayUiState?> = _channelOverlay.asStateFlow()

    private val _playerRelatedShelves = MutableStateFlow<List<FeedShelf>>(emptyList())
    val playerRelatedShelves: StateFlow<List<FeedShelf>> = _playerRelatedShelves.asStateFlow()

    private val _isLoadingMoreRelated = MutableStateFlow(false)
    val isLoadingMoreRelated: StateFlow<Boolean> = _isLoadingMoreRelated.asStateFlow()

    private var playerRelatedVideoId: String? = null
    private var playerRelatedPageIndex = 0
    private val playerRelatedSeenIds = mutableSetOf<String>()

    val dialRemoteManager: TvDialRemoteManager = TvDialRemoteManager(
        context = app,
        prefs = prefs,
        onRemoteCommand = { cmd -> handleRemoteCommand(cmd) },
        onQueryPlaybackState = {
            val st = playerController.state.value
            val vid = st.currentVideo?.videoId
            val stateCode = if (st.isPlaying) RemoteControlService.STATE_PLAYING
            else if (vid != null) RemoteControlService.STATE_PAUSED
            else RemoteControlService.STATE_IDLE
            Triple(vid, st.positionMs, st.durationMs to stateCode)
        }
    )
    val wifiRemoteState: StateFlow<WifiRemoteUiState> = dialRemoteManager.uiState

    private var signInDisposable: Disposable? = null
    private var hoverPrefetchJob: Job? = null

    init {
        playerController.onPlaybackRemoteEvent = { vid, posMs, durMs, isPlaying, isNewStart ->
            if (isNewStart && !vid.isNullOrBlank()) {
                dialRemoteManager.publishStartPlaying(vid, posMs, durMs, isPlaying)
            } else {
                val code = when {
                    vid.isNullOrBlank() -> RemoteControlService.STATE_IDLE
                    isPlaying -> RemoteControlService.STATE_PLAYING
                    else -> RemoteControlService.STATE_PAUSED
                }
                dialRemoteManager.publishStateChange(posMs, durMs, code)
            }
        }
        viewModelScope.launch {
            repository.ensureAuthReady()
            refreshAccounts()
            // Start loading landing page + warming ExoPlayer cache in background so video playback starts fast
            if (!_showProfilePicker.value) {
                val landing = prefs.getLandingSectionForAccount(_selectedAccount.value?.id)
                _selectedSection.value = landing
                loadSection(landing, force = true)
            }
            launch {
                delay(800L)
                playerController.warmUp()
                dialRemoteManager.start()
            }
            updateManager.checkOnStartup()
        }
        viewModelScope.launch {
            playerController.state.collect { st ->
                val vid = st.currentVideo?.videoId
                if (vid != playerRelatedVideoId) {
                    playerRelatedVideoId = vid
                    playerRelatedPageIndex = 0
                    playerRelatedSeenIds.clear()
                    if (vid != null) playerRelatedSeenIds.add(vid)
                    _playerRelatedShelves.value = emptyList()
                    _isLoadingMoreRelated.value = false
                }
            }
        }
        repository.addOnAccountChangeListener {
            viewModelScope.launch(Dispatchers.Main) {
                refreshAccounts()
            }
        }
    }

    fun refreshAccounts() {
        val list = repository.getAccounts()
        val sel = repository.getSelectedAccount()
        _accounts.value = list
        _selectedAccount.value = sel
        _isGuestMode.value = sel == null
        val savedKidId = prefs.state.value.activeKidsProfileId
        val effKidsParentId = prefs.state.value.defaultKidsParentAccountId
        _activeKidsProfile.value = if (sel != null && !savedKidId.isNullOrBlank()) {
            prefs.state.value.kidsProfiles.firstOrNull { kid ->
                kid.id == savedKidId && (effKidsParentId ?: kid.parentAccountId) == sel.id
            }
        } else null
    }

    fun selectProfileAndEnter(accountId: Int) {
        viewModelScope.launch {
            val acc = _accounts.value.firstOrNull { it.id == accountId } ?: repository.getAccounts().firstOrNull { it.id == accountId }
            prefs.setActiveKidsProfileId(null)
            _activeKidsProfile.value = null
            _profileSplash.value = ProfileSplashState(
                name = acc?.name?.ifBlank { "Account" } ?: "YouTube",
                avatarUrl = acc?.avatarUrl,
                isKids = false
            )
            _showProfilePicker.value = false
            repository.selectAccount(accountId)
            refreshAccounts()
            _isGuestMode.value = false
            val landing = prefs.getLandingSectionForAccount(accountId)
            _selectedSection.value = landing
            reloadAllFeedsForAccountChange()
            awaitSectionReadyWithSplash(landing)
        }
    }

    fun selectKidsProfileAndEnter(kid: KidsProfileUi) {
        viewModelScope.launch {
            val lockedParentId = prefs.getEffectiveKidsParentId(kid, _accounts.value)
            val lockedKid = if (lockedParentId != kid.parentAccountId) {
                prefs.updateKidsProfile(kid.id, kid.name, kid.avatarIndex, kid.ageTier, lockedParentId)
                    ?: kid.copy(parentAccountId = lockedParentId)
            } else kid
            _profileSplash.value = ProfileSplashState(
                name = lockedKid.name,
                avatarUrl = null,
                isKids = true,
                kidsAvatarIndex = lockedKid.avatarIndex
            )
            _showProfilePicker.value = false
            repository.selectAccount(lockedParentId)
            prefs.setActiveKidsProfileId(lockedKid.id)
            refreshAccounts()
            _activeKidsProfile.value = lockedKid
            _isGuestMode.value = false
            _selectedSection.value = TvSidebarSection.KIDS
            reloadAllFeedsForAccountChange()
            awaitSectionReadyWithSplash(TvSidebarSection.KIDS)
        }
    }

    fun enterAsGuest() {
        viewModelScope.launch {
            prefs.setActiveKidsProfileId(null)
            _activeKidsProfile.value = null
            _profileSplash.value = ProfileSplashState(
                name = "Guest",
                avatarUrl = null,
                isKids = false
            )
            _showProfilePicker.value = false
            repository.switchToGuest()
            refreshAccounts()
            _isGuestMode.value = true
            val landing = prefs.getLandingSectionForAccount(null)
            _selectedSection.value = landing
            reloadAllFeedsForAccountChange()
            awaitSectionReadyWithSplash(landing)
        }
    }

    private fun sectionToHomeCategory(section: TvSidebarSection): HomeCategory? = when (section) {
        TvSidebarSection.HOME -> HomeCategory.ALL
        TvSidebarSection.MUSIC -> HomeCategory.MUSIC
        TvSidebarSection.KIDS -> HomeCategory.KIDS
        TvSidebarSection.NEWS -> HomeCategory.NEWS
        TvSidebarSection.LIVE -> HomeCategory.LIVE
        TvSidebarSection.GAMING -> HomeCategory.GAMING
        TvSidebarSection.PODCASTS -> HomeCategory.PODCASTS
        else -> null
    }

    private suspend fun awaitSectionReadyWithSplash(section: TvSidebarSection) {
        val startMs = System.currentTimeMillis()
        val category = sectionToHomeCategory(section)
        // Wait for the chosen landing section to finish loading before dismissing the splash
        // so Home, Music, Kids, News, Subscriptions, Library, or Shorts appear instantaneously.
        withTimeoutOrNull(6_000L) {
            while (true) {
                val ready = when {
                    category != null -> {
                        val cur = _feeds.value[category]
                        cur != null && !cur.isLoading && (cur.shelves.isNotEmpty() || cur.items.isNotEmpty())
                    }
                    section == TvSidebarSection.SHORTS -> {
                        val s = _shortsState.value
                        !s.isLoading && s.items.isNotEmpty()
                    }
                    section == TvSidebarSection.SUBSCRIPTIONS -> {
                        val sub = _subsState.value
                        !sub.isLoading && (sub.videos.isNotEmpty() || sub.channels.isNotEmpty())
                    }
                    section == TvSidebarSection.LIBRARY -> {
                        val lib = _libraryState.value
                        !lib.isLoading && (lib.history != null || lib.watchLater.isNotEmpty() || lib.playlists.isNotEmpty())
                    }
                    else -> true
                }
                if (ready) break
                delay(70L)
            }
        }
        val thumbsToWarm = when {
            category != null -> _feeds.value[category]?.shelves?.take(2)?.flatMap { it.items.take(4) }.orEmpty()
            section == TvSidebarSection.SHORTS -> _shortsState.value.items.take(3)
            section == TvSidebarSection.SUBSCRIPTIONS -> _subsState.value.videos.take(8)
            section == TvSidebarSection.LIBRARY -> _libraryState.value.watchLater.take(4) + _libraryState.value.history?.items.orEmpty().take(4)
            else -> emptyList()
        }.mapNotNull { it.thumbnailUrl?.takeIf { url -> url.isNotBlank() } }

        if (thumbsToWarm.isNotEmpty()) {
            val loader = Coil.imageLoader(getApplication())
            thumbsToWarm.forEach { url ->
                loader.enqueue(ImageRequest.Builder(getApplication()).data(url).build())
            }
            delay(220L)
        }
        val elapsed = System.currentTimeMillis() - startMs
        if (elapsed < 750L) delay(750L - elapsed)
        _profileSplash.value = null
    }

    fun setLandingSectionForCurrentAccount(section: TvSidebarSection) {
        val accId = if (_isGuestMode.value) null else _selectedAccount.value?.id
        prefs.setLandingSectionForAccount(accId, section)
        val targetLabel = _selectedAccount.value?.name?.takeIf { it.isNotBlank() && !_isGuestMode.value } ?: "Guest"
        Toast.makeText(getApplication(), "Landing page for $targetLabel set to ${section.label}", Toast.LENGTH_SHORT).show()
    }

    fun setDefaultKidsParentAccount(accountId: Int) {
        prefs.setDefaultKidsParentAccountId(accountId)
        val accName = _accounts.value.firstOrNull { it.id == accountId }?.name?.ifBlank { "Account" } ?: "Account"
        Toast.makeText(getApplication(), "GS Kids locked to $accName", Toast.LENGTH_SHORT).show()
    }

    fun createKidsProfileForAccount(
        parentAccountId: Int,
        name: String,
        avatarIndex: Int,
        ageTier: String
    ): KidsProfileUi = prefs.addKidsProfile(parentAccountId, name, avatarIndex, ageTier)

    fun updateKidsProfile(
        profileId: String,
        name: String,
        avatarIndex: Int,
        ageTier: String,
        parentAccountId: Int? = null
    ) {
        val updated = prefs.updateKidsProfile(profileId, name, avatarIndex, ageTier, parentAccountId) ?: return
        if (_activeKidsProfile.value?.id == profileId) {
            _activeKidsProfile.value = updated
        }
    }

    fun deleteKidsProfile(profileId: String) {
        prefs.removeKidsProfile(profileId)
        if (_activeKidsProfile.value?.id == profileId) {
            _activeKidsProfile.value = null
        }
    }

    fun openProfilePicker() {
        refreshAccounts()
        _showProfilePicker.value = true
    }

    fun closeProfilePickerWithoutChange() {
        _showProfilePicker.value = false
    }

    fun removeAccount(accountId: Int) {
        prefs.removeKidsProfilesForParent(accountId)
        repository.removeAccount(accountId)
        refreshAccounts()
    }

    fun startAddAccountPairing() {
        signInDisposable?.dispose()
        _pairingCode.value = "..."
        signInDisposable = repository.startSignInDeviceCodeObserve()
            .subscribeOn(Schedulers.io())
            .subscribe(
                { code -> _pairingCode.value = code },
                { err ->
                    viewModelScope.launch(Dispatchers.Main) {
                        _pairingCode.value = null
                        Toast.makeText(getApplication(), "Sign-in error: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                },
                {
                    viewModelScope.launch(Dispatchers.Main) {
                        _pairingCode.value = null
                        repository.invalidateAuthDerivedCaches()
                        refreshAccounts()
                        _isGuestMode.value = false
                        _showProfilePicker.value = false
                        reloadAllFeedsForAccountChange()
                        Toast.makeText(getApplication(), "Account added!", Toast.LENGTH_SHORT).show()
                    }
                }
            )
    }

    fun cancelPairing() {
        signInDisposable?.dispose()
        signInDisposable = null
        _pairingCode.value = null
    }

    private fun reloadAllFeedsForAccountChange() {
        _feeds.value = emptyMap()
        _subsState.value = SubscriptionsTvUiState()
        _libraryState.value = LibraryTvUiState()
        _shortsState.value = ShortsTvUiState()
        loadSection(_selectedSection.value, force = true)
    }

    fun selectSection(section: TvSidebarSection) {
        _selectedSection.value = section
        _playlistOverlay.value = null
        _channelOverlay.value = null
        loadSection(section, force = false)
    }

    fun loadSection(section: TvSidebarSection, force: Boolean = false) {
        when (section) {
            TvSidebarSection.HOME -> loadCategory(HomeCategory.ALL, force)
            TvSidebarSection.MUSIC -> loadCategory(HomeCategory.MUSIC, force)
            TvSidebarSection.KIDS -> loadCategory(HomeCategory.KIDS, force)
            TvSidebarSection.NEWS -> loadCategory(HomeCategory.NEWS, force)
            TvSidebarSection.LIVE -> loadCategory(HomeCategory.LIVE, force)
            TvSidebarSection.GAMING -> loadCategory(HomeCategory.GAMING, force)
            TvSidebarSection.PODCASTS -> loadCategory(HomeCategory.PODCASTS, force)
            TvSidebarSection.SHORTS -> loadShorts(force)
            TvSidebarSection.SUBSCRIPTIONS -> loadSubscriptions(force)
            TvSidebarSection.LIBRARY -> loadLibrary(force)
            TvSidebarSection.SEARCH -> {
                if (_searchState.value.results.isEmpty() && _searchState.value.query.isBlank()) {
                    loadCategory(HomeCategory.ALL, force = false)
                }
            }
            TvSidebarSection.SETTINGS -> Unit
        }
    }

    fun loadCategory(category: HomeCategory, force: Boolean = false) {
        val current = _feeds.value[category]
        if (!force && current != null && (current.isLoading || current.shelves.isNotEmpty())) return
        _feeds.value = _feeds.value + (category to (current ?: CategoryFeedState()).copy(isLoading = true))
        viewModelScope.launch {
            val page: HomeFeedPage = withContext(Dispatchers.IO) { repository.loadCategoryFeed(category) }
            _feeds.value = _feeds.value + (category to CategoryFeedState(
                shelves = page.shelves,
                items = page.items,
                tvCont = page.tvContinuationToken,
                isLoading = false,
                radioOffset = if (category == HomeCategory.MUSIC) 1 else 0,
                subtitleHint = page.subtitleHint
            ))
            // Pre-warm first 2 visible video cards for instant launch on click
            launch(Dispatchers.IO) {
                page.items.filter { !it.isChannel && !it.isPlaylist && !it.videoId.isNullOrBlank() }
                    .take(2)
                    .forEach { repository.prefetchFormatInfo(it) }
            }
        }
    }

    fun loadMoreCategory(category: HomeCategory) {
        val cur = _feeds.value[category] ?: return
        if (cur.isLoading || cur.isLoadingMore) return
        val canCont = !cur.tvCont.isNullOrBlank() || category == HomeCategory.MUSIC || category == HomeCategory.KIDS ||
            cur.shelves.any { it.rawGroup?.nextPageKey != null }
        if (!canCont) return
        _feeds.value = _feeds.value + (category to cur.copy(isLoadingMore = true))
        viewModelScope.launch {
            val (added, updatedShelves, nextCont) = withContext(Dispatchers.IO) {
                repository.loadMoreHome(cur.shelves, cur.tvCont, category, cur.items, cur.radioOffset)
            }
            val latest = _feeds.value[category] ?: cur
            _feeds.value = _feeds.value + (category to latest.copy(
                shelves = updatedShelves,
                items = (latest.items + added).distinctBy { it.videoId ?: it.id },
                tvCont = nextCont,
                isLoadingMore = false,
                radioOffset = latest.radioOffset + 1
            ))
        }
    }

    fun loadSubscriptions(force: Boolean = false) {
        val cur = _subsState.value
        if (!force && (cur.isLoading || cur.videos.isNotEmpty())) return
        _subsState.value = cur.copy(isLoading = true)
        viewModelScope.launch {
            val channels = withContext(Dispatchers.IO) { repository.loadSubscribedChannels() }
            val (videos, _) = withContext(Dispatchers.IO) { repository.loadSubscriptions() }
            val longs = videos.filterNot { it.isShorts }
            val shorts = videos.filter { it.isShorts }
            _subsState.value = SubscriptionsTvUiState(
                channels = channels,
                selectedChannelId = null,
                videos = longs.ifEmpty { videos },
                shorts = shorts,
                isLoading = false
            )
        }
    }

    fun filterSubscriptionsByChannel(channelKey: String?) {
        val cur = _subsState.value
        _subsState.value = cur.copy(selectedChannelId = channelKey, isLoading = channelKey != null)
        if (channelKey == null) {
            loadSubscriptions(force = true)
            return
        }
        val channelCard = cur.channels.firstOrNull {
            (it.channelId ?: it.reloadPageKey ?: it.id) == channelKey
        }
        viewModelScope.launch {
            val shelves = withContext(Dispatchers.IO) {
                if (channelCard != null) repository.loadChannelForSubscription(channelCard)
                else repository.loadChannel(channelKey)
            }
            val all = shelves.flatMap { it.items }.distinctBy { it.videoId ?: it.id }
            _subsState.value = _subsState.value.copy(
                videos = all.filterNot { it.isShorts },
                shorts = all.filter { it.isShorts },
                isLoading = false
            )
        }
    }

    fun openChannelCard(ch: VideoCardItem) {
        _channelOverlay.value = ChannelOverlayUiState(
            channelId = ch.channelId,
            title = ch.title,
            avatarUrl = ch.thumbnailUrl,
            isLoading = true
        )
        viewModelScope.launch {
            val details = withContext(Dispatchers.IO) { repository.loadChannelDetails(ch.channelId, ch) }
            _channelOverlay.value = _channelOverlay.value?.copy(
                title = details.title,
                handle = details.handle,
                subscriberCount = details.subscriberCount,
                description = details.description,
                avatarUrl = details.avatarUrl ?: ch.thumbnailUrl,
                bannerUrl = details.bannerUrl,
                isSubscribed = details.isSubscribed,
                shelves = details.shelves,
                isLoading = false
            )
        }
    }

    fun loadLibrary(force: Boolean = false) {
        val cur = _libraryState.value
        if (cur.isLoading) return
        if (!force && cur.history != null && (cur.watchLater.isNotEmpty() || cur.playlists.isNotEmpty())) {
            // Silently refresh history & watch later when re-entering Library so recent watches/saves sync
            viewModelScope.launch {
                val hist = withContext(Dispatchers.IO) { repository.loadHistory() }
                val wl = withContext(Dispatchers.IO) { repository.loadWatchLaterVideosSynced() }
                _libraryState.value = _libraryState.value.copy(history = hist, watchLater = wl)
            }
            return
        }
        _libraryState.value = cur.copy(isLoading = true)
        viewModelScope.launch {
            coroutineScope {
                val histJob = async(Dispatchers.IO) { repository.loadHistory() }
                val wlJob = async(Dispatchers.IO) { repository.loadWatchLaterVideosSynced() }
                val likedJob = async(Dispatchers.IO) { repository.loadLikedVideosSynced() }
                val plJob = async(Dispatchers.IO) { repository.loadPlaylists() }
                _libraryState.value = LibraryTvUiState(
                    history = histJob.await(),
                    watchLater = wlJob.await(),
                    likedVideos = likedJob.await(),
                    playlists = plJob.await(),
                    isLoading = false
                )
            }
        }
    }

    fun loadShorts(force: Boolean = false) {
        val cur = _shortsState.value
        if (!force && (cur.isLoading || cur.items.isNotEmpty())) return
        _shortsState.value = cur.copy(isLoading = true)
        viewModelScope.launch {
            val page = withContext(Dispatchers.IO) { repository.loadShorts() }
            _shortsState.value = ShortsTvUiState(
                items = page.items,
                currentIndex = 0,
                reelCont = page.reelContinuation,
                isLoading = false
            )
        }
    }

    fun runSearch(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        prefs.addSearchQuery(q)
        _searchState.value = SearchTvUiState(
            query = q,
            isLoading = true,
            showKeyboard = false
        )
        viewModelScope.launch {
            val page = withContext(Dispatchers.IO) { repository.searchPaged(q) }
            _searchState.value = SearchTvUiState(
                query = q,
                results = page.flatItems,
                shelves = page.shelves,
                continuationToken = page.continuationToken,
                isLoading = false,
                showKeyboard = false
            )
        }
    }

    fun loadMoreSearch() {
        val cur = _searchState.value
        val cont = cur.continuationToken?.takeIf { it.isNotBlank() } ?: return
        if (cur.isLoading || cur.isLoadingMore) return
        _searchState.value = cur.copy(isLoadingMore = true)
        viewModelScope.launch {
            val more = withContext(Dispatchers.IO) { repository.searchPaged(cur.query, continuationToken = cont) }
            val mergedFlat = (cur.results + more.flatItems).distinctBy { it.channelId?.let { c -> if (it.isChannel) "ch_$c" else null } ?: it.videoId ?: it.id }
            _searchState.value = _searchState.value.copy(
                results = mergedFlat,
                shelves = cur.shelves + more.shelves,
                continuationToken = more.continuationToken,
                isLoadingMore = false
            )
        }
    }

    fun setSearchKeyboardVisible(visible: Boolean) {
        _searchState.value = _searchState.value.copy(showKeyboard = visible)
    }

    fun updateSearchQuery(query: String) {
        _searchState.value = _searchState.value.copy(query = query)
    }

    fun openItem(
        item: VideoCardItem,
        queue: List<VideoCardItem> = emptyList(),
        forceMusicMode: Boolean? = null,
        forceCategory: HomeCategory? = null
    ) {
        val inferredCategory = forceCategory ?: when (_selectedSection.value) {
            TvSidebarSection.MUSIC -> HomeCategory.MUSIC
            TvSidebarSection.KIDS -> HomeCategory.KIDS
            TvSidebarSection.NEWS -> HomeCategory.NEWS
            TvSidebarSection.LIVE -> HomeCategory.LIVE
            TvSidebarSection.GAMING -> HomeCategory.GAMING
            TvSidebarSection.PODCASTS -> HomeCategory.PODCASTS
            else -> HomeCategory.ALL
        }
        val isMusic = forceMusicMode ?: (inferredCategory == HomeCategory.MUSIC)
        val effectiveCat = if (isMusic) HomeCategory.MUSIC else if (forceMusicMode == false) HomeCategory.ALL else inferredCategory
        if (item.isChannel) {
            openChannelCard(item)
            return
        }
        if (item.isPlaylist && !item.playlistId.isNullOrBlank()) {
            openPlaylist(item, isMusicMode = isMusic)
            return
        }
        playerController.playVideo(
            item = item,
            queue = queue.ifEmpty { listOf(item) },
            isMusicMode = isMusic,
            contentCategory = effectiveCat
        )
    }

    fun openPlaylist(item: VideoCardItem, isMusicMode: Boolean = false) {
        _playlistOverlay.value = PlaylistScreenUiState(
            sourceItem = item,
            playlistId = item.playlistId,
            title = item.title,
            subtitle = item.subtitle,
            author = item.author,
            thumbnailUrl = item.thumbnailUrl,
            isLoading = true,
            isMusicMode = isMusicMode
        )
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) { repository.loadPlaylistVideos(item) }
            _playlistOverlay.value = _playlistOverlay.value?.copy(
                tracks = tracks,
                isLoading = false,
                error = if (tracks.isEmpty()) "No playable tracks found in playlist" else null
            )
        }
    }

    fun closePlaylistOverlay() {
        _playlistOverlay.value = null
    }

    fun openChannel(channelId: String, title: String, avatarUrl: String? = null) {
        _channelOverlay.value = ChannelOverlayUiState(
            channelId = channelId,
            title = title,
            avatarUrl = avatarUrl,
            isLoading = true
        )
        viewModelScope.launch {
            val details = withContext(Dispatchers.IO) { repository.loadChannelDetails(channelId) }
            _channelOverlay.value = _channelOverlay.value?.copy(
                title = details.title.ifBlank { title },
                handle = details.handle,
                subscriberCount = details.subscriberCount,
                description = details.description,
                avatarUrl = details.avatarUrl ?: avatarUrl,
                bannerUrl = details.bannerUrl,
                isSubscribed = details.isSubscribed,
                shelves = details.shelves,
                isLoading = false
            )
        }
    }

    fun toggleChannelSubscription() {
        val cur = _channelOverlay.value ?: return
        val cid = cur.channelId?.takeIf { it.isNotBlank() } ?: return
        if (cur.isTogglingSub) return
        val next = !cur.isSubscribed
        _channelOverlay.value = cur.copy(isSubscribed = next, isTogglingSub = true)
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.setSubscribe(cid, next) }
            _channelOverlay.value = _channelOverlay.value?.copy(isTogglingSub = false)
            if (_selectedSection.value == TvSidebarSection.SUBSCRIPTIONS) {
                loadSubscriptions(force = true)
            }
        }
    }

    fun closeChannelOverlay() {
        _channelOverlay.value = null
    }

    /**
     * Pre-resolves video streams silently when D-Pad focus rests on a card for 320ms,
     * eliminating startup latency when pressing OK on TV remote.
     */
    fun onCardFocused(item: VideoCardItem) {
        if (item.videoId.isNullOrBlank() || item.isChannel || item.isPlaylist) return
        hoverPrefetchJob?.cancel()
        hoverPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(120L)
            repository.prefetchFormatInfo(item)
        }
    }

    fun clearWatchAndSearchHistory() {
        viewModelScope.launch {
            repository.clearHistory(clearRemoteAccount = true)
            prefs.clearSearchHistory()
            _libraryState.value = _libraryState.value.copy(history = null)
            Toast.makeText(getApplication(), "Watch & Search history cleared", Toast.LENGTH_SHORT).show()
        }
    }

    fun setNewsLocation(country: String, state: String) {
        prefs.setNewsLocation(country, state)
        repository.invalidateLocationCache()
        _feeds.value = _feeds.value - HomeCategory.NEWS
        loadCategory(HomeCategory.NEWS, force = true)
    }

    fun loadMorePlayerRelated(
        currentVideo: VideoCardItem,
        category: HomeCategory,
        existingIds: List<String>
    ) {
        val vid = currentVideo.videoId ?: return
        if (_isLoadingMoreRelated.value) return
        if (playerRelatedVideoId != vid) {
            playerRelatedVideoId = vid
            playerRelatedPageIndex = 0
            playerRelatedSeenIds.clear()
            _playerRelatedShelves.value = emptyList()
        }
        playerRelatedSeenIds.add(vid)
        playerRelatedSeenIds.addAll(existingIds)
        _isLoadingMoreRelated.value = true
        val pageIdx = playerRelatedPageIndex
        viewModelScope.launch {
            val newShelves = repository.loadMorePlayerRelated(currentVideo, category, pageIdx, playerRelatedSeenIds)
            if (playerRelatedVideoId == vid) {
                playerRelatedPageIndex = pageIdx + 1
                if (newShelves.isNotEmpty()) {
                    _playerRelatedShelves.value = _playerRelatedShelves.value + newShelves
                }
                _isLoadingMoreRelated.value = false
            }
        }
    }

    private fun handleRemoteCommand(cmd: Command) {
        viewModelScope.launch(Dispatchers.Main) {
            when (cmd.type) {
                Command.TYPE_PLAY -> playerController.setPlayWhenReadyRemote(true)
                Command.TYPE_PAUSE -> playerController.setPlayWhenReadyRemote(false)
                Command.TYPE_NEXT -> playerController.playNextIfAvailable()
                Command.TYPE_PREVIOUS -> playerController.playPreviousIfAvailable()
                Command.TYPE_SEEK -> {
                    val posMs = cmd.currentTimeMs
                    if (posMs >= 0L) playerController.seekTo(posMs)
                }
                Command.TYPE_STOP -> playerController.stopAndClearPlayer()
                Command.TYPE_OPEN_VIDEO -> {
                    val vid = cmd.videoId?.takeIf { it.isNotBlank() } ?: return@launch
                    val pid = cmd.playlistId?.takeIf { it.isNotBlank() }
                    val card = VideoCardItem(
                        id = vid,
                        videoId = vid,
                        title = "Playing from Phone",
                        subtitle = cmd.deviceName ?: "Cast from Wi-Fi",
                        author = null,
                        channelId = null,
                        channelUrl = null,
                        thumbnailUrl = VideoCardItem.upgradeThumbnailUrl(null, vid, false),
                        durationText = null,
                        durationMs = 0L,
                        percentWatched = 0,
                        isLive = false,
                        isUpcoming = false,
                        isShorts = false,
                        isChannel = false,
                        isPlaylist = false,
                        playlistId = pid,
                        playlistIndex = cmd.playlistIndex,
                        clickTrackingParams = null,
                        reloadPageKey = null,
                        params = null
                    )
                    val q = if (pid != null) {
                        withContext(Dispatchers.IO) { repository.loadPlaylistVideos(card) }
                    } else emptyList()
                    playerController.playVideo(
                        item = card,
                        queue = q,
                        playlistId = pid,
                        openPlayerOverlay = true
                    )
                    if (cmd.currentTimeMs > 2_000L) {
                        delay(800L)
                        playerController.seekTo(cmd.currentTimeMs)
                    }
                }
            }
        }
    }

    override fun onCleared() {
        signInDisposable?.dispose()
        dialRemoteManager.stop()
        playerController.release()
        super.onCleared()
    }
}
