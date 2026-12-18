package com.utube.mobile.engine

import com.liskovsoft.mediaserviceinterfaces.data.ChapterItem
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard
import com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment

data class VideoCardItem(
    val id: String,
    val videoId: String?,
    val title: String,
    val subtitle: String,
    val author: String?,
    val channelId: String?,
    val channelUrl: String?,
    val thumbnailUrl: String?,
    val durationText: String?,
    val durationMs: Long,
    val percentWatched: Int,
    val isLive: Boolean,
    val isUpcoming: Boolean,
    val isShorts: Boolean,
    val isChannel: Boolean,
    val isPlaylist: Boolean,
    val playlistId: String?,
    val playlistIndex: Int,
    val clickTrackingParams: String?,
    val reloadPageKey: String?,
    val params: String?,
    val raw: MediaItem? = null
) {
    fun withoutRaw(): VideoCardItem = if (raw == null) this else copy(raw = null)

    companion object {
        fun from(item: MediaItem, overrideTitle: String? = null, overrideThumb: String? = null): VideoCardItem {
            val stableId = buildString {
                append(item.videoId ?: "")
                append('|')
                append(item.channelId ?: "")
                append('|')
                append(item.playlistId ?: "")
                append('|')
                append(item.id)
                append('|')
                append(item.title ?: "")
            }
            val rawThumb = overrideThumb?.takeIf { it.isNotBlank() } ?: item.cardImageUrl
            val normalizedThumb = rawThumb?.let { if (it.startsWith("//")) "https:$it" else it }
            val pidStr = item.playlistId
            return VideoCardItem(
                id = stableId,
                videoId = item.videoId,
                title = overrideTitle?.takeIf { it.isNotBlank() } ?: item.title.orEmpty(),
                subtitle = item.secondTitle?.toString().orEmpty(),
                author = item.author,
                channelId = item.channelId,
                channelUrl = null,
                thumbnailUrl = normalizedThumb,
                durationText = item.badgeText,
                durationMs = item.durationMs,
                percentWatched = item.percentWatched,
                isLive = item.isLive,
                isUpcoming = item.isUpcoming,
                isShorts = item.isShorts,
                isChannel = item.type == MediaItem.TYPE_CHANNEL ||
                    (item.videoId.isNullOrBlank() && item.playlistId.isNullOrBlank() && !item.channelId.isNullOrBlank()),
                isPlaylist = item.type == MediaItem.TYPE_PLAYLIST ||
                    (!pidStr.isNullOrBlank() && (
                        item.videoId.isNullOrBlank() ||
                            (item.title ?: "").startsWith("Mix ", ignoreCase = true) ||
                            (item.title ?: "").startsWith("Mix–", ignoreCase = true) ||
                            (item.title ?: "").startsWith("Mix-", ignoreCase = true) ||
                            pidStr.startsWith("PL") ||
                            pidStr.startsWith("OLAK") ||
                            pidStr.startsWith("VL")
                        )),
                playlistId = item.playlistId,
                playlistIndex = item.playlistIndex,
                clickTrackingParams = item.clickTrackingParams,
                reloadPageKey = item.reloadPageKey,
                params = item.params,
                raw = item
            )
        }
    }
}

data class FeedShelf(
    val title: String,
    val items: List<VideoCardItem>,
    val rawGroup: MediaGroup?
)

data class HomeFeedPage(
    val items: List<VideoCardItem>,
    val shelves: List<FeedShelf>,
    val tvContinuationToken: String?,
    val isNativePersonalized: Boolean
)

data class ShortsFeedPage(
    val items: List<VideoCardItem>,
    val reelContinuation: String?,
    val legacyGroup: MediaGroup?,
    val isNativePersonalized: Boolean
)

enum class HomeCategory(val label: String) {
    ALL("All"),
    MUSIC("Music"),
    GAMING("Gaming"),
    SPORTS("Sports"),
    LIVE("Live"),
    PODCASTS("Podcasts"),
    NEWS("News"),
    KIDS("Kids")
}

enum class ShortsFeedFilter(val label: String) {
    ALL("Shorts"),
    SUBSCRIPTIONS("Subscriptions"),
    LIVE("Live"),
    TRENDING("Trends")
}

data class ShortsTrendsSection(
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val isHero: Boolean = false,
    val shorts: List<VideoCardItem>
)

data class VideoDetailsUi(
    val videoId: String,
    val title: String,
    val author: String?,
    val authorAvatarUrl: String?,
    val channelId: String?,
    val subscriberCount: String?,
    val viewCount: String?,
    val publishedDate: String?,
    val description: String?,
    val likeCount: String?,
    val dislikeCount: String?,
    val likeStatus: Int,
    val isSubscribed: Boolean,
    val isLive: Boolean,
    val commentsKey: String?,
    val newestCommentsKey: String? = null,
    val liveChatKey: String?,
    val suggestions: List<VideoCardItem>,
    val chapters: List<ChapterItem>
)

data class CommentPostResult(
    val success: Boolean,
    val message: String,
    val requiresSignIn: Boolean = false
)

data class CommentUi(
    val id: String,
    val author: String,
    val avatarUrl: String?,
    val message: String,
    val publishedDate: String?,
    val likeCount: String?,
    val replyCount: String?,
    val nestedKey: String?,
    val isLiked: Boolean,
    val isDisliked: Boolean = false
) {
    companion object {
        fun from(c: CommentItem, index: Int): CommentUi = CommentUi(
            id = c.id ?: "c_$index",
            author = c.authorName.orEmpty(),
            avatarUrl = c.authorPhoto,
            message = c.message.orEmpty(),
            publishedDate = c.publishedDate,
            likeCount = c.likeCount,
            replyCount = c.replyCount,
            nestedKey = c.nestedCommentsKey,
            isLiked = c.isLiked
        )
    }
}

data class VideoTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val width: Int,
    val height: Int,
    val fps: Float,
    val codecs: String?,
    val bitrate: Int,
    val label: String
)

data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String?,
    val label: String,
    val codecs: String?,
    val bitrate: Int,
    val trackKey: String? = null,
    val isOriginal: Boolean = false,
    val isDubbed: Boolean = false
)

data class SubtitleTrackOption(
    val id: String,
    val label: String,
    val languageCode: String?,
    val isAutoGenerated: Boolean,
    val groupIndex: Int = -1,
    val trackIndex: Int = -1
)

data class SponsorSegmentUi(
    val startMs: Long,
    val endMs: Long,
    val category: String,
    val action: String
) {
    companion object {
        fun from(s: SponsorSegment) = SponsorSegmentUi(
            startMs = s.startMs,
            endMs = s.endMs,
            category = s.category.orEmpty(),
            action = s.action.orEmpty()
        )
    }
}

data class PlaylistUi(
    val id: String,
    val title: String,
    val isSelected: Boolean,
    val size: Int
)

data class AccountUi(
    val id: Int,
    val name: String,
    val email: String,
    val avatarUrl: String?,
    val isSelected: Boolean
)

data class HistoryFeedPage(
    val items: List<VideoCardItem>,
    val legacyGroup: MediaGroup?,
    val tvContinuationToken: String?,
    val sections: List<FeedShelf> = emptyList()
)

data class ChannelSortChip(
    val label: String,
    val continuationToken: String?
)

data class ChannelTabData(
    val title: String,
    val params: String?,
    val items: List<VideoCardItem> = emptyList(),
    val shelves: List<FeedShelf> = emptyList(),
    val sortChips: List<ChannelSortChip> = emptyList(),
    val selectedSortLabel: String? = null,
    val continuationToken: String? = null,
    val isLoaded: Boolean = false
)

data class ChannelProfilePage(
    val channelId: String,
    val title: String,
    val handle: String?,
    val subscriberCount: String?,
    val videoCount: String?,
    val description: String?,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val isVerified: Boolean,
    val tabs: List<ChannelTabData>
)

data class PlayerUiState(
    val currentVideo: VideoCardItem? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isLoadingSource: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val hasFirstFrame: Boolean = false,
    val details: VideoDetailsUi? = null,
    val sponsorSegments: List<SponsorSegmentUi> = emptyList(),
    val activeSponsorSkipHint: String? = null,
    val storyboard: MediaItemStoryboard? = null,
    val videoTracks: List<VideoTrackOption> = emptyList(),
    val selectedVideoLabel: String = "Auto",
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val selectedAudioLabel: String = "Default",
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val selectedSubtitleLabel: String = "Off",
    val activeCueText: String? = null,
    val comments: List<CommentUi> = emptyList(),
    val nextCommentsKey: String? = null,
    val commentsLoading: Boolean = false,
    val errorMessage: String? = null,
    val isMiniPlayer: Boolean = false,
    val isFullscreen: Boolean = false,
    val isInPip: Boolean = false,
    val autoplayEnabled: Boolean = true,
    val loopVideo: Boolean = false,
    val queueVideos: List<VideoCardItem> = emptyList(),
    val currentQueueIndex: Int = 0,
    val isMusicMode: Boolean = false,
    val activePlaylistTitle: String? = null,
    val activePlaylistId: String? = null,
    val playerGeneration: Int = 0
)

data class PlaylistScreenUiState(
    val sourceItem: VideoCardItem? = null,
    val playlistId: String? = null,
    val title: String = "",
    val subtitle: String = "",
    val author: String? = null,
    val thumbnailUrl: String? = null,
    val tracks: List<VideoCardItem> = emptyList(),
    val isLoading: Boolean = false,
    val isMusicMode: Boolean = false,
    val error: String? = null
)
