# Category: Online Music (Otube), Online Video (Vitube) & Recommendations

## 1. Purpose & Folders Covered
Implements YouTube Music and YouTube Video browsing, search, ranking, NewPipeExtractor stream resolution, signed-in YouTube Music account integration, local watch/listen interest profiling, recommendation mixing, watch-later/queues, and channel detail pages.
Folders: `online/`, `online/model/`, `online/music/`, `online/recommend/`, `online/search/`, `online/ui/`, `online/video/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `online/OnlineWatchLaterAndQueueStore.kt` | Watch-later, watch queue, and split `KIND_AUDIO`/`KIND_VIDEO` channel blocks | `OnlineMediaLibrary`, `OnlineVideoQueue` | 199 |
| `online/SubscribedChannelStore.kt` | Local channel subscriptions store (never sent to YouTube) | `SubscribedChannel`, `SubscribedChannelsManager` | 68 |
| `online/model/OnlineChannelResultModel.kt` | Channel/artist search result model | `OnlineChannelResult` | 13 |
| `online/music/ChannelInfoCache.kt` | Caches channel avatar and subscriber count for resume/feed cards | `ChannelInfoCache` | 68 |
| `online/music/NextTrackSequencer.kt` | Orders upcoming tracks for Online Audio & Online Video | `OnlineTrackSequencer` | 94 |
| `online/music/OnlineMusicModels.kt` | Online track, stream-with-related, channel playlist/section models | `OnlineTrackResult`, `StreamInfoWithRelated`, `OnlineChannelTrackPage` | 104 |
| `online/music/OnlineTrackMetaDiskCache.kt` | Disk cache for online track titles, artists, thumbnails, durations | `OnlineTrackMetadataCache` | 139 |
| `online/music/OnlineTrackVideoIdMap.kt` | Maps online track IDs to YouTube video IDs | `OnlineTrackVideoIds` | 6 |
| `online/music/YouTubeMusicChannelAndPlaylistClient.kt` | YouTube channel/posts browsing, playlist & Spotify track resolution & thumbnail helpers | `OnlineMusicService.fetchChannelDetailImpl`, `fetchPlaylistDetailsImpl`, `extractBestThumbnailUrlImpl` | 782 |
| `online/music/YouTubeMusicSearchService.kt` | NewPipeExtractor search, `music_songs` queries, stream URL resolution & channel models | `OnlineMusicService`, `OnlineChannelPost`, `OnlineHomePlaylist` | 954 |
| `online/music/YtmAccountClient.kt` | Signed-in YouTube Music InnerTube client (home shelves, chips, library) | `YtmItem`, `YtmShelf`, `YtmChip`, `YtmHome` | 415 |
| `online/music/YtmSession.kt` | Stores YouTube Music login cookies and ignore flag | `YtmSession` | 55 |
| `online/recommend/MusicRecommendationBlender.kt` | Recommendation mixer, metadata genre/era/mood resolver, cache & `MusicTaste` store | `OnlineRecommendationMixer`, `MusicMeta`, `MusicMetadataResolver`, `MusicTaste` | 732 |
| `online/recommend/MusicRecommendationEngineAndSources.kt` | Playback taste listener & Deezer/iTunes/YouTube personalized music ranker engine | `MusicListeningTracker`, `MusicSources`, `MusicRecoEngine` | 722 |
| `online/recommend/VideoFeedRecommender.kt` | Personalized Vitube home feed & endless player batch recommendations | `OnlineVideoRecommender`, `VideoRecoEngine` | 903 |
| `online/recommend/ViewerInterestProfile.kt` | Local interest profile split by `KIND_AUDIO` vs `KIND_VIDEO` | `OnlineInterestProfile` | 274 |
| `online/search/OnlineSearchResultRanker.kt` | Ranks/deduplicates music (`audioTrackScore >= 30`) and video search results | `OnlineSearchRanker` | 334 |
| `online/ui/ChannelDetailPage.kt` | Creator/artist channel page screen, track/album playback & sort/settings sheets | `ChannelDetailScreen` | 968 |
| `online/ui/ChannelProfileAndTabWidgets.kt` | Channel profile card, tab strip, posts tab, playlist expanded list & swipe overlay | `ChannelProfileCard`, `ChannelTabsRow`, `ChannelPostsTab`, `ChannelQuickActionOverlay` | 671 |
| `online/ui/ChannelSearchResultCard.kt` | Channel result card shown in search feeds | `OnlineChannelResultCard` | 214 |
| `online/ui/OnlineAudioFeedHolder.kt` | Process-wide Online Audio state & `ONLINE_TRACK_PATH_PREFIX` bridge | `ONLINE_TRACK_PATH_PREFIX`, `toAudioTrackItem`, `OnlineAudioFeedState` | 171 |
| `online/ui/OnlineCardSwipeToolbar.kt` | Long-press multi-select & left-swipe quick actions bar | `swipeLeftForActions`, `OnlineQuickActionBar` | 375 |
| `online/ui/OnlineVideoAgentDownload.kt` | AI agent on-screen download driver for the Online Video list | `AgentOnlineVideoDownloads` | 60 |
| `online/ui/OnlineMusicActionSheet.kt` | Track action bottom sheet for online music rows | `OmSheetActions`, `OmTrackActionSheet` | 116 |
| `online/ui/OnlineMusicBrowseAndSearchContent.kt` | Online Music feed tabs, search results grid/list, inline quick actions & playlist picker | `OnlineMusicBrowseAndSearchContent` | 457 |
| `online/ui/OnlineMusicHomeComponents.kt` | Otube home feed rows, Speed Dial tiles, mood chip row & loading skeletons | `OmHomeFeed`, `OmSpeedDialTile`, `OtubeFeedSkeletonContent`, `OtubeSearchSkeleton` | 628 |
| `online/ui/OnlineMusicHomePanel.kt` | Otube browsing/search coordinator orchestrating feed loading, playback & YTM sync | `OnlineMusicPanel` | 731 |
| `online/ui/OnlineMusicHomeStateAndBuilder.kt` | Otube home state/tile models, local play stats & personalized section builder | `OnlineMusicHomeState`, `OnlineMusicHomeStats`, `OmHomeBuilder`, `OmHomeSection` | 507 |
| `online/ui/OnlinePlaylistFolderCard.kt` | Layered folder playlist card with peeking next track & umbrella touch-and-hold preview | `FolderPreviewItem`, `OnlinePlaylistFolderCard` | 544 |
| `online/ui/OnlineVideoPlaylistCreateSheet.kt` | Liquid glass bottom sheet for creating Vitube playlists via URL or multi-video selection | `OnlineVideoPlaylistCreateSheet` | 350 |
| `online/ui/OnlineSearchSuggestionList.kt` | Live type-ahead search suggestions dropdown | `OnlineSearchSuggestions` | 210 |
| `online/ui/OnlineVideoFeedHolder.kt` | Process-wide Vitube state surviving player navigation | `OnlineVideoFeedState`, `SubsChannelGroup` | 172 |
| `online/ui/OnlineVideoHomeCardsAndSkeletons.kt` | Vitube video card, channel logo, subscription group loader & feed shimmer skeleton | `OnlineYouTubeVideoCard`, `SubsChannelHeader`, `VitubeFeedSkeleton`, `rememberSkeletonShimmerBrush` | 391 |
| `online/ui/OnlineVideoHomePanel.kt` | Vitube browsing UI coordinator: recommendations, Subs tab, Playlists tab & search | `OnlineVideoPanel` | 955 |
| `online/ui/OnlineVideoPlaylistsTab.kt` | Online Video saved/watch-later playlists tab | `OnlineVideoPlaylistsTab` | 197 |
| `online/ui/YtmConnectUi.kt` | YouTube Music WebView sign-in sheet, connect card, More tab | `YtmLogin`, `YtmConnectCard`, `YtmMoreTab` | 201 |
| `online/video/OnlineVideoModels.kt` | Quality, audio stream, chapter, playback, and comment models | `OnlineVideoQuality`, `OnlineAudioStreamInfo`, `OnlineVideoPlayback` | 74 |
| `online/video/YouTubeVideoStreamService.kt` | Resolves YouTube watch URLs to qualities, audio streams, and comments | `OnlineVideoService`, `cachedBestLabel` | 288 |

## 3. Quick Answers ("If you want to change…")
- **Otube home layout, "Your orbit" speed dial, mood chips, or browse/search**: open `online/ui/OnlineMusicHomePanel.kt`, `OnlineMusicBrowseAndSearchContent.kt`, `OnlineMusicHomeStateAndBuilder.kt`, `OnlineMusicHomeComponents.kt`, `online/recommend/MusicRecommendationBlender.kt`, and `MusicRecommendationEngineAndSources.kt`.
- **Vitube home layout, Subs strip, or resume/video cards**: open `online/ui/OnlineVideoHomePanel.kt`, `OnlineVideoHomeCardsAndSkeletons.kt`, and `online/ui/OnlineVideoFeedHolder.kt`.
- **Endless next-video recommendations inside the player**: open `online/recommend/VideoFeedRecommender.kt` (`fetchMorePlayerRecommendations`).
- **YouTube Music signed-in account home/library**: open `online/music/YtmAccountClient.kt`, `YtmSession.kt`, `online/ui/YtmConnectUi.kt`.
- **Music or video search ranking / filtering / deduplication**: open `online/search/OnlineSearchResultRanker.kt`.
- **NewPipeExtractor YouTube/Music queries, channels, or Spotify/YouTube playlists**: open `online/music/YouTubeMusicSearchService.kt`, `YouTubeMusicChannelAndPlaylistClient.kt`, and `online/video/YouTubeVideoStreamService.kt`.
- **Channel/artist detail page or profile/posts widgets**: open `online/ui/ChannelDetailPage.kt` and `ChannelProfileAndTabWidgets.kt`.
- **Swipe action bar (Play next, Queue, Download, Watch later)**: open `online/ui/OnlineCardSwipeToolbar.kt`.
- **Interest learning or blocked channels separation**: open `online/recommend/ViewerInterestProfile.kt` and `online/OnlineWatchLaterAndQueueStore.kt`.
- **Online Video playlists tab**: open `online/ui/OnlineVideoPlaylistsTab.kt`.

## 4. Data Flow
`HomeLibraryScreen.kt` embeds `OnlineVideoPanel` (Vitube) and `AudioMusicTabContent` embeds `OnlineMusicPanel` (Otube). Both panels retain feed state outside composition (`OnlineVideoFeedState`, `OnlineAudioFeedState`), query `OnlineMusicService` / `YtmAccountClient` / `OnlineVideoRecommender` / `OnlineRecommendationMixer`, rank results via `OnlineSearchRanker`, and dispatch playback to `AudioPlaybackManager` or `AppViewModel.openPlayer(...)` (which resolves streams via `OnlineVideoService`).

## 5. Related Categories & Files
- `categories/audio.md`: `audio/AudioQueuePlaybackCore.kt`, `audio/DisabledOnlineAudioCacheStub.kt`, `audio/library/AudioMusicTab.kt`.
- `categories/player-video.md`: `player/screen/VideoPlayerScreenHost.kt` (`ChannelPlayerSection`).
- `categories/download-and-torrent.md`: `download/probe/OnlineMediaProber.kt`, `download/ui/OnlineDownloadOptionsSheet.kt`.
- `categories/network-and-media-server.md`: `network/SharedOkHttpClient.kt`.

## 6. Hazards
- **Reflection**: `online/video/YouTubeVideoStreamService.kt` uses `getMethod("getCommentCount")` on NewPipe `StreamInfo`.
- Otube (`KIND_AUDIO`) and Vitube (`KIND_VIDEO`) interest profiles and channel block lists MUST stay strictly separated.
- Unit tests in `unit-tests-src.zip` cover `MusicRecommendationBlender`, `NextTrackSequencer`, `OnlineSearchResultRanker`, and `ViewerInterestProfile`.

## 7. Zipped Parts
- Unit tests in `app/src/packed/unit-tests-src.zip`: `online/MusicRecommendationBlendTest.kt`, `online/NextTrackOrderTest.kt`, `online/SearchResultOrderingTest.kt`, `online/ViewerInterestLearningTest.kt`.
