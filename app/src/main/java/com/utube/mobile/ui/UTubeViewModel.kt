package com.utube.mobile.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.utube.mobile.engine.AccountUi
import com.utube.mobile.engine.ChannelAvatarRepository
import com.utube.mobile.engine.ChannelSortChip
import com.utube.mobile.engine.ChannelTabData
import com.utube.mobile.engine.FeedShelf
import com.utube.mobile.engine.HomeCategory
import com.utube.mobile.engine.ShortsFeedFilter
import com.utube.mobile.engine.ShortsTrendsSection
import com.utube.mobile.engine.PlaylistScreenUiState
import com.utube.mobile.engine.PlaylistUi
import com.utube.mobile.engine.UTubePreferences
import com.utube.mobile.engine.UTubeRepository
import com.utube.mobile.engine.UpdateManager
import com.utube.mobile.engine.VideoCardItem
import com.utube.mobile.notifications.UploadNotificationItem
import com.utube.mobile.notifications.UploadNotificationManager
import com.utube.mobile.player.PlayerEngineController
import io.reactivex.disposables.Disposable
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeCategoryFeedState(
    val items: List<VideoCardItem> = emptyList(),
    val shortsShelf: List<VideoCardItem> = emptyList(),
    val shelves: List<FeedShelf> = emptyList(),
    val tvContinuationToken: String? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null
)

data class HomeUiState(
    val selectedCategory: HomeCategory = HomeCategory.ALL,
    val items: List<VideoCardItem> = emptyList(),
    val shortsShelf: List<VideoCardItem> = emptyList(),
    val shelves: List<FeedShelf> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val pages: Map<HomeCategory, HomeCategoryFeedState> = emptyMap()
)

data class SearchUiState(
    val query: String = "",
    val suggestions: List<String> = emptyList(),
    val results: List<VideoCardItem> = emptyList(),
    val filterOptions: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,
    val hasSearched: Boolean = false
)

data class SubscriptionsUiState(
    val channels: List<VideoCardItem> = emptyList(),
    val videos: List<VideoCardItem> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null
)

data class LibraryUiState(
    val history: List<VideoCardItem> = emptyList(),
    val historySections: List<FeedShelf> = emptyList(),
    val historyContinuation: String? = null,
    val ownChannelId: String? = null,
    val ownHandle: String? = null,
    val playlists: List<FeedShelf> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null
)

data class ChannelUiState(
    val channelId: String = "",
    val title: String = "Channel",
    val isOwnChannel: Boolean = false,
    val handle: String? = null,
    val subscriberCount: String? = null,
    val videoCount: String? = null,
    val description: String? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val isVerified: Boolean = false,
    val officialTabs: List<ChannelTabData> = emptyList(),
    val tabs: List<FeedShelf> = emptyList(),
    val sortOptions: List<FeedShelf> = emptyList(),
    val selectedTabIndex: Int = 0,
    val isLoading: Boolean = false,
    val isTabLoading: Boolean = false,
    val error: String? = null
)

data class SignInUiState(
    val isSigningIn: Boolean = false,
    val activationCode: String? = null,
    val accounts: List<AccountUi> = emptyList(),
    val selectedAccount: AccountUi? = null,
    val error: String? = null
)

class UTubeViewModel(application: Application) : AndroidViewModel(application) {
    val prefs = UTubePreferences(application)
    val repository = UTubeRepository(prefs)
    val avatarRepo = ChannelAvatarRepository(application)
    val playerController = PlayerEngineController(application, repository, prefs)
    val updateManager = UpdateManager(application)

    private val _home = MutableStateFlow(HomeUiState())
    val home: StateFlow<HomeUiState> = _home.asStateFlow()

    private val _shorts = MutableStateFlow<List<VideoCardItem>>(emptyList())
    val shorts: StateFlow<List<VideoCardItem>> = _shorts.asStateFlow()
    private val _shortsLoading = MutableStateFlow(false)
    val shortsLoading: StateFlow<Boolean> = _shortsLoading.asStateFlow()
    private val _shortsFilter = MutableStateFlow(ShortsFeedFilter.ALL)
    val shortsFilter: StateFlow<ShortsFeedFilter> = _shortsFilter.asStateFlow()
    private val _trendsRequestedTick = MutableStateFlow(0)
    val trendsRequestedTick: StateFlow<Int> = _trendsRequestedTick.asStateFlow()
    private val _shortsTrendsSections = MutableStateFlow<List<ShortsTrendsSection>>(emptyList())
    val shortsTrendsSections: StateFlow<List<ShortsTrendsSection>> = _shortsTrendsSections.asStateFlow()
    private var shortsGroup: MediaGroup? = null
    private var shortsReelContinuation: String? = null
    private var isLoadingMoreShorts = false
    private var shortsFallbackCursor = 0
    private val shortsFilterCache = mutableMapOf<ShortsFeedFilter, List<VideoCardItem>>()
    private var shortsFilterJob: Job? = null
    private var trendsPageOffset = 0
    private var isLoadingMoreTrends = false
    private var hasPrewarmedShortsDropdown = false
    private val homeLoadingMore = mutableSetOf<HomeCategory>()
    private var musicRadioOffset = 0

    private val _activeShortsViewer = MutableStateFlow<Pair<List<VideoCardItem>, Int>?>(null)
    val activeShortsViewer: StateFlow<Pair<List<VideoCardItem>, Int>?> = _activeShortsViewer.asStateFlow()
    private var preFilterViewerState: Pair<List<VideoCardItem>, Int>? = null

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()
    private var searchGroup: MediaGroup? = null
    private var searchContinuation: String? = null
    private var suggestionJob: Job? = null

    private val _subscriptions = MutableStateFlow(SubscriptionsUiState())
    val subscriptions: StateFlow<SubscriptionsUiState> = _subscriptions.asStateFlow()
    private var subsGroup: MediaGroup? = null
    private var historyGroup: MediaGroup? = null
    private var isLoadingMoreHistory = false

    private val _library = MutableStateFlow(LibraryUiState())
    val library: StateFlow<LibraryUiState> = _library.asStateFlow()

    private val _channel = MutableStateFlow(ChannelUiState())
    val channel: StateFlow<ChannelUiState> = _channel.asStateFlow()

    private val _signIn = MutableStateFlow(SignInUiState())
    val signIn: StateFlow<SignInUiState> = _signIn.asStateFlow()

    private val _playlistPickerVideoId = MutableStateFlow<String?>(null)
    val playlistPickerVideoId: StateFlow<String?> = _playlistPickerVideoId.asStateFlow()
    private val _playlistChoices = MutableStateFlow<List<PlaylistUi>>(emptyList())
    val playlistChoices: StateFlow<List<PlaylistUi>> = _playlistChoices.asStateFlow()

    private val _playlistScreen = MutableStateFlow(PlaylistScreenUiState())
    val playlistScreen: StateFlow<PlaylistScreenUiState> = _playlistScreen.asStateFlow()

    private val _selectedOptionsVideo = MutableStateFlow<VideoCardItem?>(null)
    val selectedOptionsVideo: StateFlow<VideoCardItem?> = _selectedOptionsVideo.asStateFlow()

    private val _notifications = MutableStateFlow<List<UploadNotificationItem>>(emptyList())
    val notifications: StateFlow<List<UploadNotificationItem>> = _notifications.asStateFlow()
    private val _unreadNotifications = MutableStateFlow(0)
    val unreadNotifications: StateFlow<Int> = _unreadNotifications.asStateFlow()

    private var signInDisposable: Disposable? = null

    init {
        refreshNotifications(markRead = false)
        repository.addOnAccountChangeListener {
            viewModelScope.launch(Dispatchers.Main) {
                refreshAccounts()
            }
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.ensureAuthReady()
            }
            refreshAccounts()
            loadHome(HomeCategory.ALL)
            loadSubscriptions()
            launch(Dispatchers.IO) {
                UploadNotificationManager.pollAndNotify(getApplication(), forceLatestForTest = false)
                refreshNotifications(markRead = false)
            }
            updateManager.checkOnStartup()
        }
    }

    fun selectHomeCategory(category: HomeCategory) {
        val existing = _home.value.pages[category]
        if (existing != null && existing.items.isNotEmpty()) {
            _home.value = _home.value.copy(
                selectedCategory = category,
                items = existing.items,
                shortsShelf = existing.shortsShelf,
                shelves = existing.shelves,
                isLoading = false,
                isRefreshing = false,
                error = existing.error
            )
            return
        }
        loadHome(category)
    }

    fun refreshHome(category: HomeCategory = _home.value.selectedCategory) {
        loadHome(category, refreshing = true)
    }

    private fun updateCategoryPage(category: HomeCategory, pageState: HomeCategoryFeedState) {
        val updatedPages = _home.value.pages + (category to pageState)
        val isSelected = _home.value.selectedCategory == category
        _home.value = _home.value.copy(
            pages = updatedPages,
            items = if (isSelected) pageState.items else _home.value.items,
            shortsShelf = if (isSelected) pageState.shortsShelf else _home.value.shortsShelf,
            shelves = if (isSelected) pageState.shelves else _home.value.shelves,
            isLoading = if (isSelected) pageState.isLoading else _home.value.isLoading,
            isRefreshing = if (isSelected) pageState.isRefreshing else _home.value.isRefreshing,
            error = if (isSelected) pageState.error else _home.value.error
        )
    }

    private fun loadHome(category: HomeCategory, refreshing: Boolean = false) {
        viewModelScope.launch {
            val prevPage = _home.value.pages[category] ?: HomeCategoryFeedState()
            _home.value = _home.value.copy(selectedCategory = category)
            updateCategoryPage(
                category,
                prevPage.copy(
                    isLoading = !refreshing && prevPage.items.isEmpty(),
                    isRefreshing = refreshing,
                    error = null
                )
            )
            runCatching {
                withContext(Dispatchers.IO) {
                    var pageResult = repository.loadCategoryFeed(category)
                    var items = pageResult.items
                    var shelves = pageResult.shelves
                    var tvCont = pageResult.tvContinuationToken
                    // If page 1 is compact, automatically pull page 2 so initial Home / Music feed is rich
                    if (category == HomeCategory.ALL && items.size < 14 && !tvCont.isNullOrBlank()) {
                        val (extra, updatedShelves, nextCont) = repository.loadMoreHome(shelves, tvCont, category, items, 0)
                        items = (items + extra).distinctBy {
                            if (it.isPlaylist && !it.playlistId.isNullOrBlank()) "pl_${it.playlistId}" else (it.videoId ?: it.id)
                        }
                        shelves = updatedShelves
                        tvCont = nextCont
                    } else if (category == HomeCategory.MUSIC && items.count { !it.isPlaylist } < 24) {
                        val (extra, updatedShelves, nextCont) = repository.loadMoreHome(shelves, tvCont, category, items, 0)
                        items = (items + extra).distinctBy {
                            if (it.isPlaylist && !it.playlistId.isNullOrBlank()) "pl_${it.playlistId}" else (it.videoId ?: it.id)
                        }
                        shelves = updatedShelves
                        tvCont = nextCont
                        musicRadioOffset = 1
                    } else if (category == HomeCategory.MUSIC) {
                        musicRadioOffset = 0
                    }
                    val inlineShorts = items.filter { it.isShorts }
                    val shelfShorts = if (category == HomeCategory.ALL && inlineShorts.size < 4) {
                        val sPage = runCatching { repository.loadShorts() }.getOrNull()
                        if (sPage != null && sPage.items.isNotEmpty() && _shorts.value.isEmpty()) {
                            shortsReelContinuation = sPage.reelContinuation
                            shortsGroup = sPage.legacyGroup
                            _shorts.value = filterVisibleVideos(sPage.items)
                        }
                        (inlineShorts + (sPage?.items.orEmpty())).distinctBy { it.videoId ?: it.id }.take(10)
                    } else {
                        inlineShorts.take(10)
                    }
                    Pair(Triple(items, shelves, shelfShorts), tvCont)
                }
            }.onSuccess { (triple, tvCont) ->
                val (items, shelves, shelfShorts) = triple
                val regularFeed = items.filterNot {
                    it.isShorts || (category == HomeCategory.ALL && it.isChannel)
                }
                val filteredItems = filterVisibleVideos(regularFeed.ifEmpty { items }).map { it.withoutRaw() }
                val filteredShorts = filterVisibleVideos(shelfShorts).map { it.withoutRaw() }
                filteredItems.take(18).forEach { avatarRepo.requestAvatar(it) }
                updateCategoryPage(
                    category,
                    HomeCategoryFeedState(
                        items = filteredItems,
                        shortsShelf = filteredShorts,
                        shelves = shelves,
                        tvContinuationToken = tvCont,
                        isLoading = false,
                        isRefreshing = false,
                        error = if (filteredItems.isEmpty() && filteredShorts.isEmpty()) "No videos available right now" else null
                    )
                )
            }.onFailure { err ->
                updateCategoryPage(
                    category,
                    prevPage.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = err.localizedMessage ?: "Failed to load feed"
                    )
                )
            }
        }
    }

    fun loadMoreHome(category: HomeCategory = _home.value.selectedCategory) {
        val page = _home.value.pages[category] ?: return
        val hasContinuation = category == HomeCategory.MUSIC ||
            !page.tvContinuationToken.isNullOrBlank() ||
            page.shelves.any { it.rawGroup?.nextPageKey != null }
        if (!hasContinuation || !homeLoadingMore.add(category)) return
        val currentOffset = if (category == HomeCategory.MUSIC) musicRadioOffset++ else 0
        viewModelScope.launch {
            try {
                runCatching {
                    withContext(Dispatchers.IO) {
                        repository.loadMoreHome(
                            shelves = page.shelves,
                            tvContinuationToken = page.tvContinuationToken,
                            category = category,
                            currentItems = page.items,
                            radioBatchOffset = currentOffset
                        )
                    }
                }.onSuccess { (more, updatedShelves, nextToken) ->
                    val visibleMore = filterVisibleVideos(
                        more.filterNot { it.isShorts || (category == HomeCategory.ALL && it.isChannel) }
                    )
                        .ifEmpty {
                            filterVisibleVideos(more.filterNot { category == HomeCategory.ALL && it.isChannel })
                        }
                        .map { it.withoutRaw() }
                    val latestPage = _home.value.pages[category] ?: page
                    val updatedItems = if (visibleMore.isNotEmpty()) {
                        visibleMore.take(18).forEach { avatarRepo.requestAvatar(it) }
                        (latestPage.items + visibleMore).distinctBy {
                            if (it.isPlaylist && !it.playlistId.isNullOrBlank()) "pl_${it.playlistId}" else (it.videoId ?: it.id)
                        }
                    } else {
                        latestPage.items
                    }
                    updateCategoryPage(
                        category,
                        latestPage.copy(
                            items = updatedItems,
                            shelves = updatedShelves,
                            tvContinuationToken = nextToken
                        )
                    )
                }
            } finally {
                homeLoadingMore.remove(category)
            }
        }
    }

    fun selectShortsFilter(filter: ShortsFeedFilter) {
        if (filter == ShortsFeedFilter.TRENDING) {
            shortsFilterJob?.cancel()
            preFilterViewerState = null
            _activeShortsViewer.value = null
            playerController.stopAndClose()
            _shortsFilter.value = ShortsFeedFilter.TRENDING
            _trendsRequestedTick.value += 1
            if (_shortsTrendsSections.value.isNotEmpty()) {
                _shortsLoading.value = false
                return
            }
            shortsFilterJob = viewModelScope.launch {
                _shortsLoading.value = true
                runCatching {
                    withContext(Dispatchers.IO) { repository.loadShortsTrendsSections(pageOffset = 0) }
                }.onSuccess { sections ->
                    trendsPageOffset = 1
                    _shortsTrendsSections.value = sections
                    _shortsLoading.value = false
                }.onFailure {
                    _shortsLoading.value = false
                }
            }
            return
        }
        if (_activeShortsViewer.value != null && filter != ShortsFeedFilter.ALL && preFilterViewerState == null) {
            preFilterViewerState = _activeShortsViewer.value
        }
        if (_shortsFilter.value == filter && _shorts.value.isNotEmpty()) return
        if (_shortsFilter.value != ShortsFeedFilter.TRENDING && _shorts.value.isNotEmpty()) {
            shortsFilterCache[_shortsFilter.value] = _shorts.value
        }
        shortsFilterJob?.cancel()
        _shortsFilter.value = filter
        shortsFallbackCursor = 0
        isLoadingMoreShorts = false

        if (filter == ShortsFeedFilter.ALL && _activeShortsViewer.value != null) {
            val restored = preFilterViewerState
            preFilterViewerState = null
            if (restored != null) {
                _activeShortsViewer.value = restored
                shortsFilterCache[ShortsFeedFilter.ALL]?.let { _shorts.value = it }
                _shortsLoading.value = false
                return
            }
        }

        val cached = shortsFilterCache[filter]
        if (!cached.isNullOrEmpty()) {
            _shorts.value = cached
            if (_activeShortsViewer.value != null) {
                _activeShortsViewer.value = cached to 0
            }
            _shortsLoading.value = false
            return
        }

        if (filter == ShortsFeedFilter.ALL) {
            loadShorts(force = true)
            return
        }

        shortsFilterJob = viewModelScope.launch {
            _shortsLoading.value = true
            runCatching {
                withContext(Dispatchers.IO) { repository.loadFilteredShorts(filter) }
            }.onSuccess { filteredList ->
                val visible = filterVisibleVideos(filteredList)
                if (visible.isNotEmpty()) {
                    shortsFilterCache[filter] = visible
                    _shorts.value = visible
                    if (_activeShortsViewer.value != null) {
                        _activeShortsViewer.value = visible to 0
                    }
                } else {
                    android.widget.Toast.makeText(
                        getApplication(),
                        "No ${filter.label} Shorts found right now",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
                _shortsLoading.value = false
            }.onFailure {
                _shortsLoading.value = false
            }
        }
    }

    fun loadMoreShortsTrends() {
        if (isLoadingMoreTrends) return
        isLoadingMoreTrends = true
        viewModelScope.launch {
            try {
                val curSections = _shortsTrendsSections.value
                val existingTitles = curSections.map { it.title }.toSet()
                val existingIds = curSections.flatMap { s -> s.shorts.mapNotNull { it.videoId } }.toSet()
                val more = withContext(Dispatchers.IO) {
                    repository.loadShortsTrendsSections(
                        pageOffset = trendsPageOffset++,
                        existingTitles = existingTitles,
                        existingVideoIds = existingIds
                    )
                }
                if (more.isNotEmpty()) {
                    _shortsTrendsSections.value = _shortsTrendsSections.value + more
                }
            } finally {
                isLoadingMoreTrends = false
            }
        }
    }

    private fun prewarmShortsDropdownsOnce() {
        if (hasPrewarmedShortsDropdown) return
        hasPrewarmedShortsDropdown = true
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(1400L)
            if (!shortsFilterCache.containsKey(ShortsFeedFilter.LIVE)) {
                runCatching { repository.loadFilteredShorts(ShortsFeedFilter.LIVE) }.getOrNull()?.let { raw ->
                    val vis = filterVisibleVideos(raw)
                    if (vis.isNotEmpty()) withContext(Dispatchers.Main) { shortsFilterCache[ShortsFeedFilter.LIVE] = vis }
                }
            }
            if (!shortsFilterCache.containsKey(ShortsFeedFilter.SUBSCRIPTIONS)) {
                runCatching { repository.loadFilteredShorts(ShortsFeedFilter.SUBSCRIPTIONS) }.getOrNull()?.let { raw ->
                    val vis = filterVisibleVideos(raw)
                    if (vis.isNotEmpty()) withContext(Dispatchers.Main) { shortsFilterCache[ShortsFeedFilter.SUBSCRIPTIONS] = vis }
                }
            }
            if (_shortsTrendsSections.value.isEmpty()) {
                runCatching { repository.loadShortsTrendsSections(pageOffset = 0) }.getOrNull()?.let { sec ->
                    if (sec.isNotEmpty()) withContext(Dispatchers.Main) {
                        if (_shortsTrendsSections.value.isEmpty()) {
                            trendsPageOffset = 1
                            _shortsTrendsSections.value = sec
                        }
                    }
                }
            }
        }
    }

    fun loadShorts(force: Boolean = false) {
        if (!force && _shorts.value.isNotEmpty()) return
        shortsFallbackCursor = 0
        isLoadingMoreShorts = false
        viewModelScope.launch {
            _shortsLoading.value = true
            runCatching {
                withContext(Dispatchers.IO) { repository.loadShorts() }
            }.onSuccess { page ->
                shortsReelContinuation = page.reelContinuation
                shortsGroup = page.legacyGroup
                val visible = filterVisibleVideos(page.items)
                if (visible.isNotEmpty()) {
                    shortsFilterCache[ShortsFeedFilter.ALL] = visible
                }
                _shorts.value = visible
                _shortsLoading.value = false
                prewarmShortsDropdownsOnce()
            }.onFailure {
                _shortsLoading.value = false
            }
        }
    }

    fun loadMoreShorts() {
        if (isLoadingMoreShorts) return
        isLoadingMoreShorts = true
        viewModelScope.launch {
            try {
                val activeList = _activeShortsViewer.value?.first.orEmpty()
                val existingIds = (_shorts.value + activeList).mapNotNull { it.videoId ?: it.id }.toSet()
                var added: List<VideoCardItem> = emptyList()
                if (!shortsReelContinuation.isNullOrBlank() || shortsGroup?.nextPageKey != null) {
                    val page = runCatching {
                        withContext(Dispatchers.IO) {
                            repository.loadMoreShortsNative(shortsReelContinuation, shortsGroup)
                        }
                    }.getOrNull()
                    if (page != null) {
                        shortsReelContinuation = page.reelContinuation
                        shortsGroup = page.legacyGroup
                        added = page.items.map { it.copy(isShorts = true) }
                            .filter { (it.videoId ?: it.id) !in existingIds }
                    }
                }
                if (added.isEmpty() && shortsReelContinuation.isNullOrBlank() && shortsGroup?.nextPageKey == null) {
                    // First seed native personalized Shorts if loadMore was triggered from a Home/History viewer before Shorts tab loaded
                    if (_shorts.value.isEmpty()) {
                        val seeded = runCatching { withContext(Dispatchers.IO) { repository.loadShorts() } }.getOrNull()
                        if (seeded != null && seeded.items.isNotEmpty()) {
                            shortsReelContinuation = seeded.reelContinuation
                            shortsGroup = seeded.legacyGroup
                            added = seeded.items.map { it.copy(isShorts = true) }
                                .filter { (it.videoId ?: it.id) !in existingIds }
                        }
                    }
                    if (added.isEmpty()) {
                        val fallback = withContext(Dispatchers.IO) {
                            repository.loadMoreShortsFallback(shortsFallbackCursor++)
                        }.filter { (it.videoId ?: it.id) !in existingIds }
                        added = fallback.distinctBy { it.videoId ?: it.id }
                    }
                }
                val filteredAdded = filterVisibleVideos(added)
                if (filteredAdded.isNotEmpty()) {
                    _shorts.value = (_shorts.value + filteredAdded).distinctBy { it.videoId ?: it.id }
                    _activeShortsViewer.value?.let { (curItems, curIdx) ->
                        val updatedViewer = (curItems + filteredAdded).distinctBy { it.videoId ?: it.id }
                        _activeShortsViewer.value = updatedViewer to curIdx
                    }
                }
            } finally {
                isLoadingMoreShorts = false
            }
        }
    }

    fun openShortsViewer(items: List<VideoCardItem>, startIndex: Int) {
        if (items.isEmpty()) return
        preFilterViewerState = null
        if (_shortsFilter.value != ShortsFeedFilter.TRENDING && _shortsFilter.value != ShortsFeedFilter.ALL) {
            _shortsFilter.value = ShortsFeedFilter.ALL
        }
        val normalizedBase = items.map { it.copy(isShorts = true) }
        val extraFeed = if (normalizedBase.size <= 15 && _shorts.value.isNotEmpty()) {
            _shorts.value.map { it.copy(isShorts = true) }
        } else {
            emptyList()
        }
        val combined = (normalizedBase + extraFeed).distinctBy { it.videoId ?: it.id }
        val safeIdx = startIndex.coerceIn(0, combined.lastIndex)
        playerController.stopAndClose()
        _activeShortsViewer.value = combined to safeIdx
        if (combined.size - safeIdx <= 8) {
            loadMoreShorts()
        }
    }

    fun closeShortsViewer() {
        preFilterViewerState = null
        _activeShortsViewer.value = null
        if (_shortsFilter.value != ShortsFeedFilter.TRENDING && _shortsFilter.value != ShortsFeedFilter.ALL) {
            _shortsFilter.value = ShortsFeedFilter.ALL
            shortsFilterCache[ShortsFeedFilter.ALL]?.let { _shorts.value = it }
        }
        playerController.stopAndClose()
    }

    fun onSearchQueryChanged(query: String) {
        _search.value = _search.value.copy(query = query)
        suggestionJob?.cancel()
        if (query.isBlank()) {
            _search.value = _search.value.copy(suggestions = emptyList())
            return
        }
        suggestionJob = viewModelScope.launch {
            val tags = runCatching {
                withContext(Dispatchers.IO) { repository.getSearchSuggestions(query) }
            }.getOrDefault(emptyList())
            _search.value = _search.value.copy(suggestions = tags)
        }
    }

    fun executeSearch(query: String = _search.value.query, options: Int = _search.value.filterOptions) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        prefs.addSearchQuery(trimmed)
        viewModelScope.launch {
            _search.value = _search.value.copy(
                query = trimmed,
                filterOptions = options,
                isLoading = true,
                error = null,
                hasSearched = true,
                suggestions = emptyList()
            )
            runCatching {
                withContext(Dispatchers.IO) { repository.search(trimmed, options) }
            }.onSuccess { (items, group, cont) ->
                searchGroup = group
                searchContinuation = cont
                _search.value = _search.value.copy(
                    results = items,
                    isLoading = false,
                    error = if (items.isEmpty()) "No results found" else null
                )
            }.onFailure { err ->
                _search.value = _search.value.copy(
                    isLoading = false,
                    error = err.localizedMessage ?: "Search failed"
                )
            }
        }
    }

    fun loadMoreSearch() {
        val webCont = searchContinuation
        val group = searchGroup
        if (webCont.isNullOrBlank() && group?.nextPageKey == null) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (!webCont.isNullOrBlank()) {
                        val (more, nextCont) = repository.continueWebSearch(webCont)
                        Triple(more, null as MediaGroup?, nextCont)
                    } else {
                        val (more, nextGrp) = repository.continueGroup(group!!)
                        Triple(more, nextGrp, null)
                    }
                }
            }.onSuccess { (more, nextGrp, nextCont) ->
                searchGroup = nextGrp
                searchContinuation = nextCont
                if (more.isNotEmpty()) {
                    _search.value = _search.value.copy(
                        results = (_search.value.results + more).distinctBy { it.videoId ?: it.id }
                    )
                }
            }
        }
    }

    fun loadSubscriptions(force: Boolean = false, refreshing: Boolean = false) {
        if (!force && (_subscriptions.value.videos.isNotEmpty() || _subscriptions.value.channels.isNotEmpty())) return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _subscriptions.value = _subscriptions.value.copy(
                isLoading = !refreshing && _subscriptions.value.videos.isEmpty(),
                isRefreshing = refreshing,
                error = null
            )
            runCatching {
                withContext(Dispatchers.IO) {
                    val apiChannels = repository.loadSubscribedChannels()
                    val (apiVideos, group) = repository.loadSubscriptions()
                    val localChannels = UploadNotificationManager.getLocalSubscribedChannels(ctx)
                    val mergedChannels = (apiChannels + localChannels)
                        .distinctBy { it.channelId?.takeIf { cid -> cid.isNotBlank() } ?: it.title.lowercase() }
                    UploadNotificationManager.syncSignedInChannels(ctx, mergedChannels)

                    // If local subscriptions exist in guest mode without API sub feed, load latest uploads from them
                    val allVideos = if (apiVideos.isNotEmpty() || localChannels.isEmpty()) {
                        apiVideos
                    } else {
                        localChannels.take(10).flatMap { ch ->
                            val cid = ch.channelId ?: return@flatMap emptyList()
                            repository.loadChannel(cid).firstOrNull()?.items.orEmpty()
                                .filter { !it.videoId.isNullOrBlank() }
                                .take(5)
                        }.distinctBy { it.videoId ?: it.id }
                    }

                    // Merge derived channels from subscription feed too so strip never feels sparse
                    val derivedFromVideos = deriveChannelsFromVideos(allVideos)
                    val finalChannels = (mergedChannels + derivedFromVideos)
                        .distinctBy { it.channelId?.takeIf { cid -> cid.isNotBlank() } ?: it.title.lowercase() }

                    Triple(finalChannels, filterVisibleVideos(allVideos), group)
                }
            }.onSuccess { (channels, videos, group) ->
                subsGroup = group
                videos.take(18).forEach { avatarRepo.requestAvatar(it) }
                _subscriptions.value = SubscriptionsUiState(
                    channels = channels,
                    videos = videos,
                    isLoading = false,
                    isRefreshing = false,
                    error = if (videos.isEmpty() && channels.isEmpty() && !repository.isSignedIn()) "Sign in to view your subscriptions" else null
                )
            }.onFailure { err ->
                _subscriptions.value = _subscriptions.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    error = err.localizedMessage ?: "Unable to load subscriptions"
                )
            }
        }
    }

    fun loadMoreSubscriptions() {
        val group = subsGroup ?: return
        if (group.nextPageKey == null) return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { repository.continueGroup(group) }
            }.onSuccess { (more, next) ->
                subsGroup = next
                if (more.isNotEmpty()) {
                    _subscriptions.value = _subscriptions.value.copy(
                        videos = (_subscriptions.value.videos + more).distinctBy { it.videoId ?: it.id }
                    )
                }
            }
        }
    }

    fun loadLibrary(force: Boolean = false, refreshing: Boolean = false) {
        if (!force && (_library.value.history.isNotEmpty() || _library.value.playlists.isNotEmpty())) return
        viewModelScope.launch {
            _library.value = _library.value.copy(
                isLoading = !refreshing && _library.value.history.isEmpty() && _library.value.playlists.isEmpty(),
                isRefreshing = refreshing,
                error = null
            )
            runCatching {
                withContext(Dispatchers.IO) {
                    val historyPage = repository.loadHistory()
                    val playlists = repository.loadPlaylists()
                    val (ownId, ownHandle) = repository.resolveOwnChannelInfo()
                    Triple(historyPage, playlists, ownId to ownHandle)
                }
            }.onSuccess { (historyPage, playlists, ownInfo) ->
                historyGroup = historyPage.legacyGroup
                _library.value = LibraryUiState(
                    history = historyPage.items,
                    historySections = historyPage.sections,
                    historyContinuation = historyPage.tvContinuationToken,
                    ownChannelId = ownInfo.first,
                    ownHandle = ownInfo.second,
                    playlists = playlists,
                    isLoading = false,
                    isRefreshing = false,
                    error = if (historyPage.items.isEmpty() && playlists.isEmpty() && !repository.isSignedIn()) {
                        "Sign in to sync your History & Playlists"
                    } else null
                )
            }.onFailure { err ->
                _library.value = _library.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    error = err.localizedMessage ?: "Failed to load Library"
                )
            }
        }
    }

    fun loadMoreHistory() {
        val cont = _library.value.historyContinuation
        val grp = historyGroup
        if ((cont.isNullOrBlank() && grp?.nextPageKey == null) || isLoadingMoreHistory) return
        isLoadingMoreHistory = true
        viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    repository.loadMoreHistory(grp, cont)
                }
                historyGroup = page.legacyGroup
                if (page.items.isNotEmpty()) {
                    val existingSections = _library.value.historySections.toMutableList()
                    val seenIds = existingSections.flatMap { s -> s.items.mapNotNull { it.videoId ?: it.id } }.toMutableSet()
                    val incomingSecs = page.sections.ifEmpty { listOf(FeedShelf("Earlier", page.items, null)) }
                    for (sec in incomingSecs) {
                        val fresh = sec.items.filter { v -> seenIds.add(v.videoId ?: v.id) }
                        if (fresh.isEmpty()) continue
                        val idx = existingSections.indexOfFirst { it.title.equals(sec.title, ignoreCase = true) }
                        if (idx >= 0) {
                            existingSections[idx] = existingSections[idx].copy(items = existingSections[idx].items + fresh)
                        } else {
                            existingSections.add(sec.copy(items = fresh))
                        }
                    }
                    _library.value = _library.value.copy(
                        history = (_library.value.history + page.items).distinctBy { it.videoId ?: it.id },
                        historySections = existingSections,
                        historyContinuation = page.tvContinuationToken
                    )
                } else {
                    _library.value = _library.value.copy(historyContinuation = page.tvContinuationToken)
                }
            } finally {
                isLoadingMoreHistory = false
            }
        }
    }

    fun clearAllWatchHistory(clearRemoteAccount: Boolean = false, clearSearch: Boolean = false) {
        viewModelScope.launch {
            if (clearSearch) {
                prefs.clearSearchHistory()
            }
            repository.clearHistory(clearRemoteAccount = clearRemoteAccount)
            if (clearRemoteAccount) {
                _library.value = _library.value.copy(history = emptyList(), historySections = emptyList(), historyContinuation = null)
            } else {
                loadLibrary(force = true)
            }
        }
    }

    fun resolveAndOpenChannel(
        videoId: String?,
        fallbackTitle: String?,
        onResolved: (String, String?) -> Unit
    ) {
        val vid = videoId?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            val (cid, author) = withContext(Dispatchers.IO) { repository.resolveChannelForVideo(vid) }
            if (!cid.isNullOrBlank()) {
                onResolved(cid, author ?: fallbackTitle)
            }
        }
    }

    fun openChannel(channelId: String, titleHint: String? = null) {
        viewModelScope.launch {
            val isOwn = !channelId.isNullOrBlank() && channelId == _library.value.ownChannelId
            _channel.value = ChannelUiState(
                channelId = channelId,
                title = titleHint ?: "Channel",
                isOwnChannel = isOwn,
                isLoading = true
            )
            runCatching {
                withContext(Dispatchers.IO) {
                    val ownId = _library.value.ownChannelId ?: repository.resolveOwnChannelInfo().first
                    val official = repository.loadOfficialChannelPage(channelId)
                    if (official != null && official.tabs.isNotEmpty()) {
                        // Make sure tabs are deduped cleanly and ordered starting at Videos for own channel or Home for others
                        val legacyTabs = if (official.tabs.all { !it.isLoaded }) {
                            repository.loadChannel(channelId)
                        } else emptyList()
                        Triple(official, legacyTabs, channelId == ownId)
                    } else {
                        val tabs = repository.loadChannel(channelId)
                        val sort = repository.loadChannelSorting(channelId)
                        val synthesized = tabs.distinctBy { it.title.lowercase() }.map { s ->
                            ChannelTabData(
                                title = s.title,
                                params = null,
                                items = s.items,
                                shelves = listOf(s),
                                isLoaded = true
                            )
                        }
                        val fallbackPage = com.utube.mobile.engine.ChannelProfilePage(
                            channelId = channelId,
                            title = titleHint ?: "Channel",
                            handle = if (channelId == ownId) _library.value.ownHandle else null,
                            subscriberCount = null,
                            videoCount = null,
                            description = null,
                            avatarUrl = null,
                            bannerUrl = null,
                            isVerified = false,
                            tabs = synthesized
                        )
                        Triple(fallbackPage, tabs, channelId == ownId)
                    }
                }
            }.onSuccess { (page, legacyTabs, resolvedOwn) ->
                val defaultIdx = if (resolvedOwn) {
                    page.tabs.indexOfFirst { it.title.equals("Videos", ignoreCase = true) }.takeIf { it >= 0 } ?: 0
                } else {
                    page.tabs.indexOfFirst { it.isLoaded }.takeIf { it >= 0 } ?: 0
                }
                _channel.value = _channel.value.copy(
                    title = page.title.ifBlank { titleHint ?: "Channel" },
                    isOwnChannel = resolvedOwn,
                    handle = page.handle ?: if (resolvedOwn) _library.value.ownHandle else null,
                    subscriberCount = page.subscriberCount,
                    videoCount = page.videoCount,
                    description = page.description,
                    avatarUrl = page.avatarUrl,
                    bannerUrl = page.bannerUrl,
                    isVerified = page.isVerified,
                    officialTabs = page.tabs,
                    tabs = legacyTabs,
                    selectedTabIndex = defaultIdx,
                    isLoading = false,
                    error = if (page.tabs.isEmpty()) "Channel has no public content" else null
                )
                val activeTab = page.tabs.getOrNull(defaultIdx)
                if (activeTab != null && !activeTab.isLoaded) {
                    loadOfficialChannelTabAt(defaultIdx)
                }
            }.onFailure { err ->
                _channel.value = _channel.value.copy(
                    isLoading = false,
                    error = err.localizedMessage ?: "Failed to open channel"
                )
            }
        }
    }

    private fun loadOfficialChannelTabAt(index: Int) {
        val current = _channel.value
        val tab = current.officialTabs.getOrNull(index) ?: return
        val cid = current.channelId
        if (cid.isBlank()) return
        viewModelScope.launch {
            _channel.value = _channel.value.copy(isTabLoading = true)
            val loaded = withContext(Dispatchers.IO) { repository.loadOfficialChannelTab(cid, tab) }
            val latest = _channel.value
            if (latest.channelId != cid) return@launch
            val updated = latest.officialTabs.toMutableList()
            if (index in updated.indices) {
                updated[index] = loaded
                _channel.value = latest.copy(officialTabs = updated, isTabLoading = false)
            } else {
                _channel.value = latest.copy(isTabLoading = false)
            }
        }
    }

    fun selectChannelTab(index: Int) {
        val current = _channel.value
        if (index !in current.officialTabs.indices) return
        _channel.value = current.copy(selectedTabIndex = index)
        val tab = current.officialTabs[index]
        if (!tab.isLoaded) {
            loadOfficialChannelTabAt(index)
        }
    }

    fun selectChannelSortChip(tabIndex: Int, chip: ChannelSortChip) {
        val current = _channel.value
        val tab = current.officialTabs.getOrNull(tabIndex) ?: return
        val token = chip.continuationToken
        if (token == null) {
            // Client-side sort fallback when channel tab items came from TVHTML5 / FEmy_videos
            val baseItems = tab.shelves.firstOrNull()?.items?.takeIf { it.size == tab.items.size } ?: tab.items
            val sorted = when {
                chip.label.equals("Popular", ignoreCase = true) -> {
                    tab.items.sortedByDescending { parseCompactViewCount(it.subtitle) }
                }
                chip.label.equals("Oldest", ignoreCase = true) -> {
                    if (tab.selectedSortLabel.equals("Oldest", ignoreCase = true)) tab.items else baseItems.reversed()
                }
                else -> baseItems
            }
            val updated = current.officialTabs.toMutableList()
            updated[tabIndex] = tab.copy(
                items = sorted,
                shelves = tab.shelves.ifEmpty { listOf(FeedShelf("Base", baseItems, null)) },
                selectedSortLabel = chip.label
            )
            _channel.value = current.copy(officialTabs = updated)
            return
        }
        viewModelScope.launch {
            _channel.value = _channel.value.copy(isTabLoading = true)
            val isShorts = tab.title.equals("Shorts", ignoreCase = true)
            val (items, nextCont, _) = withContext(Dispatchers.IO) {
                repository.loadOfficialChannelContinuation(token, isShorts, replaceItems = true, selectedSortLabel = chip.label)
            }
            val latest = _channel.value
            val updated = latest.officialTabs.toMutableList()
            if (tabIndex in updated.indices) {
                updated[tabIndex] = updated[tabIndex].copy(
                    items = if (items.isNotEmpty()) items else updated[tabIndex].items,
                    selectedSortLabel = chip.label,
                    continuationToken = nextCont
                )
                _channel.value = latest.copy(officialTabs = updated, isTabLoading = false)
            } else {
                _channel.value = latest.copy(isTabLoading = false)
            }
        }
    }

    private fun parseCompactViewCount(subtitle: String): Long {
        val m = Regex("""(\d+(?:\.\d+)?)\s*(k|m|b|lakh|crore)?\s*view""", RegexOption.IGNORE_CASE).find(subtitle)
            ?: return 0L
        val num = m.groupValues[1].toDoubleOrNull() ?: return 0L
        val mult = when (m.groupValues[2].lowercase()) {
            "k" -> 1_000.0
            "lakh" -> 100_000.0
            "m" -> 1_000_000.0
            "crore" -> 10_000_000.0
            "b" -> 1_000_000_000.0
            else -> 1.0
        }
        return (num * mult).toLong()
    }

    fun loadMoreChannelTab() {
        val current = _channel.value
        val idx = current.selectedTabIndex
        val tab = current.officialTabs.getOrNull(idx) ?: return
        val token = tab.continuationToken ?: return
        if (current.isTabLoading) return
        viewModelScope.launch {
            _channel.value = _channel.value.copy(isTabLoading = true)
            val isShorts = tab.title.equals("Shorts", ignoreCase = true)
            val (more, nextCont, _) = withContext(Dispatchers.IO) {
                repository.loadOfficialChannelContinuation(token, isShorts)
            }
            val latest = _channel.value
            val updated = latest.officialTabs.toMutableList()
            if (idx in updated.indices) {
                updated[idx] = updated[idx].copy(
                    items = (updated[idx].items + more).distinctBy { it.videoId ?: it.id },
                    continuationToken = nextCont
                )
                _channel.value = latest.copy(officialTabs = updated, isTabLoading = false)
            } else {
                _channel.value = latest.copy(isTabLoading = false)
            }
        }
    }

    fun applyChannelSort(sortShelf: FeedShelf) {
        val current = _channel.value
        val updatedTabs = current.tabs.toMutableList()
        if (updatedTabs.isNotEmpty()) {
            updatedTabs[0] = sortShelf.copy(title = updatedTabs[0].title)
            _channel.value = current.copy(tabs = updatedTabs, selectedTabIndex = 0)
        }
    }

    fun searchInChannel(query: String) {
        val cid = _channel.value.channelId
        if (cid.isBlank() || query.isBlank()) return
        viewModelScope.launch {
            _channel.value = _channel.value.copy(isTabLoading = true)
            val shelf = withContext(Dispatchers.IO) { repository.searchChannel(cid, query) }
            val latest = _channel.value
            if (shelf != null) {
                val searchTab = ChannelTabData(
                    title = "Search: $query",
                    params = null,
                    items = shelf.items,
                    shelves = listOf(shelf),
                    isLoaded = true
                )
                val clean = latest.officialTabs.filterNot { it.title.startsWith("Search:") } + searchTab
                _channel.value = latest.copy(
                    officialTabs = clean,
                    selectedTabIndex = clean.lastIndex,
                    isTabLoading = false
                )
            } else {
                _channel.value = latest.copy(isTabLoading = false)
            }
        }
    }

    fun openPlaylistPicker(videoId: String) {
        _playlistPickerVideoId.value = videoId
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { repository.getPlaylistsForVideo(videoId) }
            _playlistChoices.value = list
        }
    }

    fun openPlaylistScreen(
        item: VideoCardItem,
        isMusicMode: Boolean = false,
        initialTracks: List<VideoCardItem> = emptyList()
    ) {
        _playlistScreen.value = PlaylistScreenUiState(
            sourceItem = item,
            playlistId = item.playlistId,
            title = item.title.ifBlank { "Playlist" },
            subtitle = item.subtitle.ifBlank { item.author.orEmpty() },
            author = item.author,
            thumbnailUrl = item.thumbnailUrl ?: initialTracks.firstOrNull()?.thumbnailUrl,
            tracks = initialTracks,
            isLoading = initialTracks.isEmpty(),
            isMusicMode = isMusicMode,
            error = null
        )
        if (initialTracks.isNotEmpty() && item.playlistId.isNullOrBlank()) return
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) { repository.loadPlaylistVideos(item) }
            val merged = (initialTracks + resolved).distinctBy { it.videoId ?: it.id }
            _playlistScreen.value = _playlistScreen.value.copy(
                tracks = merged,
                thumbnailUrl = _playlistScreen.value.thumbnailUrl ?: merged.firstOrNull()?.thumbnailUrl,
                isLoading = false,
                error = if (merged.isEmpty()) "No playable videos found in this playlist" else null
            )
        }
    }

    fun openShelfPlaylistScreen(
        title: String,
        subtitle: String,
        tracks: List<VideoCardItem>,
        isMusicMode: Boolean = false
    ) {
        _playlistScreen.value = PlaylistScreenUiState(
            sourceItem = tracks.firstOrNull(),
            playlistId = tracks.firstOrNull()?.playlistId,
            title = title,
            subtitle = subtitle,
            author = null,
            thumbnailUrl = tracks.firstOrNull()?.thumbnailUrl,
            tracks = tracks,
            isLoading = false,
            isMusicMode = isMusicMode,
            error = null
        )
    }

    fun playPlaylistTracks(
        title: String,
        playlistId: String?,
        tracks: List<VideoCardItem>,
        startIndex: Int = 0,
        shuffled: Boolean = false,
        isMusicMode: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffled) tracks.shuffled() else tracks
        val safeIdx = if (shuffled) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        playerController.playVideo(
            item = ordered[safeIdx],
            queue = ordered,
            isMusicMode = isMusicMode,
            playlistTitle = title.ifBlank { "Playlist" },
            playlistId = playlistId
        )
    }

    fun playPlaylistItem(item: VideoCardItem, isMusicMode: Boolean = false) {
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) { repository.loadPlaylistVideos(item) }
            if (tracks.isNotEmpty()) {
                playerController.playVideo(
                    item = tracks.first(),
                    queue = tracks,
                    isMusicMode = isMusicMode,
                    playlistTitle = item.title.ifBlank { "Playlist" },
                    playlistId = item.playlistId
                )
            } else {
                android.widget.Toast.makeText(
                    getApplication(),
                    "Unable to load tracks for this playlist",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun closePlaylistPicker() {
        _playlistPickerVideoId.value = null
    }

    fun togglePlaylistItem(playlist: PlaylistUi) {
        val vid = _playlistPickerVideoId.value ?: return
        val next = !playlist.isSelected
        _playlistChoices.value = _playlistChoices.value.map {
            if (it.id == playlist.id) it.copy(isSelected = next) else it
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.togglePlaylistMembership(playlist.id, vid, next)
        }
    }

    fun createPlaylistAndAdd(name: String) {
        val vid = _playlistPickerVideoId.value ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.createPlaylist(name.trim(), vid) }
            val refreshed = withContext(Dispatchers.IO) { repository.getPlaylistsForVideo(vid) }
            _playlistChoices.value = refreshed
        }
    }

    fun refreshAccounts() {
        _signIn.value = _signIn.value.copy(
            accounts = repository.getAccounts(),
            selectedAccount = repository.getSelectedAccount()
        )
    }

    fun startDeviceCodeSignIn() {
        signInDisposable?.dispose()
        _signIn.value = _signIn.value.copy(isSigningIn = true, activationCode = null, error = null)
        signInDisposable = repository.startSignInDeviceCodeObserve()
            .subscribeOn(Schedulers.io())
            .subscribe(
                { code ->
                    _signIn.value = _signIn.value.copy(activationCode = code)
                },
                { err ->
                    _signIn.value = _signIn.value.copy(
                        isSigningIn = false,
                        error = err.localizedMessage ?: "Sign-in failed"
                    )
                },
                {
                    _signIn.value = _signIn.value.copy(isSigningIn = false, activationCode = null)
                    refreshAccounts()
                    loadHome(HomeCategory.ALL, refreshing = true)
                    loadSubscriptions(force = true)
                    loadLibrary(force = true)
                }
            )
    }

    fun cancelSignIn() {
        signInDisposable?.dispose()
        _signIn.value = _signIn.value.copy(isSigningIn = false, activationCode = null)
    }

    fun selectAccount(accountId: Int) {
        repository.selectAccount(accountId)
        refreshAccounts()
        loadHome(HomeCategory.ALL, refreshing = true)
        loadSubscriptions(force = true)
        loadLibrary(force = true)
    }

    fun removeAccount(accountId: Int) {
        repository.removeAccount(accountId)
        refreshAccounts()
    }

    fun refreshNotifications(markRead: Boolean = false) {
        val ctx = getApplication<Application>()
        if (markRead) {
            UploadNotificationManager.markAllRead(ctx)
        }
        _notifications.value = UploadNotificationManager.getHistory(ctx)
        _unreadNotifications.value = UploadNotificationManager.unreadCount(ctx)
    }

    fun dismissNotification(videoId: String) {
        val ctx = getApplication<Application>()
        UploadNotificationManager.dismissNotification(ctx, videoId)
        refreshNotifications(markRead = false)
    }

    fun muteChannelFromNotification(item: UploadNotificationItem) {
        val ctx = getApplication<Application>()
        val cid = item.channelId?.takeIf { it.isNotBlank() } ?: item.channelTitle.lowercase()
        UploadNotificationManager.setChannelNotifications(ctx, cid, enabled = false, authorTitle = item.channelTitle)
        android.widget.Toast.makeText(
            ctx,
            "Notifications turned off for ${item.channelTitle}",
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    fun checkForNewUploadsNow(forceTest: Boolean = false) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                UploadNotificationManager.pollAndNotify(getApplication(), forceLatestForTest = forceTest)
            }
            refreshNotifications(markRead = false)
        }
    }

    fun quickLikeVideo(item: VideoCardItem) {
        viewModelScope.launch(Dispatchers.IO) {
            item.raw?.let { repository.setLike(it, true) }
        }
    }

    fun openVideoOptions(item: VideoCardItem) {
        _selectedOptionsVideo.value = item
    }

    fun closeVideoOptions() {
        _selectedOptionsVideo.value = null
    }

    fun playNextInQueue(item: VideoCardItem) {
        playerController.playNextInQueue(item)
    }

    fun addLastInQueue(item: VideoCardItem) {
        playerController.addLastInQueue(item)
    }

    fun saveToWatchLater(item: VideoCardItem) {
        val vid = item.videoId ?: return
        prefs.addWatchLater(item)
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveToWatchLater(vid)
        }
    }

    fun markNotInterested(item: VideoCardItem) {
        val vid = item.videoId ?: return
        prefs.hideVideo(vid)
        _home.value = _home.value.copy(items = _home.value.items.filterNot { it.videoId == vid })
        _subscriptions.value = _subscriptions.value.copy(videos = _subscriptions.value.videos.filterNot { it.videoId == vid })
        _shorts.value = _shorts.value.filterNot { it.videoId == vid }
    }

    fun dontRecommendChannel(item: VideoCardItem) {
        val key = item.channelId?.takeIf { it.isNotBlank() }
            ?: item.author?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: return
        prefs.blockChannel(key)
        item.author?.trim()?.lowercase()?.takeIf { it.isNotBlank() }?.let { prefs.blockChannel(it) }
        _home.value = _home.value.copy(items = filterVisibleVideos(_home.value.items))
        _subscriptions.value = _subscriptions.value.copy(videos = filterVisibleVideos(_subscriptions.value.videos))
        _shorts.value = filterVisibleVideos(_shorts.value)
        _activeShortsViewer.value?.let { (items, idx) ->
            val filtered = filterVisibleVideos(items)
            _activeShortsViewer.value = if (filtered.isEmpty()) null else filtered to idx.coerceIn(0, filtered.lastIndex)
        }
    }

    private fun filterVisibleVideos(items: List<VideoCardItem>): List<VideoCardItem> {
        val hidden = prefs.state.value.hiddenVideoIds
        val blocked = prefs.state.value.blockedChannelKeys
        if (hidden.isEmpty() && blocked.isEmpty()) return items
        return items.filter { v ->
            val vidOk = v.videoId == null || !hidden.contains(v.videoId)
            val cidBlocked = !v.channelId.isNullOrBlank() && blocked.contains(v.channelId.trim().lowercase())
            val authBlocked = !v.author.isNullOrBlank() && blocked.contains(v.author.trim().lowercase())
            vidOk && !cidBlocked && !authBlocked
        }
    }

    private fun deriveChannelsFromVideos(videos: List<VideoCardItem>): List<VideoCardItem> {
        return videos
            .filter { !it.channelId.isNullOrBlank() || !it.author.isNullOrBlank() }
            .distinctBy { it.channelId?.takeIf { c -> c.isNotBlank() } ?: it.author?.lowercase() }
            .take(120)
            .mapNotNull { v ->
                val title = v.author?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                VideoCardItem(
                    id = "sub_ch_${v.channelId ?: title.hashCode()}",
                    videoId = null,
                    title = title,
                    subtitle = "",
                    author = title,
                    channelId = v.channelId,
                    channelUrl = null,
                    thumbnailUrl = avatarRepo.getCached(v),
                    durationText = null,
                    durationMs = 0L,
                    percentWatched = 0,
                    isLive = false,
                    isUpcoming = false,
                    isShorts = false,
                    isChannel = true,
                    isPlaylist = false,
                    playlistId = null,
                    playlistIndex = 0,
                    clickTrackingParams = null,
                    reloadPageKey = null,
                    params = null,
                    raw = null
                )
            }
    }

    override fun onCleared() {
        signInDisposable?.dispose()
        playerController.release()
        super.onCleared()
    }
}
