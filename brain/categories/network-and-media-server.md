# Category: Network, AntiDPI Bypass, Remote Shares (SMB/SFTP/FTP) & Media Servers

## 1. Purpose & Folders Covered
Provides shared OkHttp networking, DNS-over-HTTPS (`ViauraDns`), AntiDPI loopback bypass proxy, web stream loopback proxy, Network tab paste-link playback, SMB/SFTP/FTP remote share browsing/streaming, and Jellyfin/Emby/Plex media server integration.
Folders: `network/`, `network/bypass/`, `network/settings/`, `network/shares/`, `network/stream/`, `network/ui/`, `mediaserver/`.

## 2. File Table
| File | Responsibility | Main Symbols | Lines |
|---|---|---|---:|
| `mediaserver/MediaServerApiClient.kt` | Jellyfin, Emby, and Plex REST client | `MediaServerApiClient` | 969 |
| `mediaserver/MediaServerBrowserTab.kt` | Media Servers bottom tab UI (libraries, resume, search, items) | `MediaServerBrowserTab` | 929 |
| `mediaserver/MediaServerConnectBottomSheet.kt` | Glass modal sheet to add/authenticate/edit media server accounts | `MediaServerConnectBottomSheet` | 832 |
| `mediaserver/MediaServerModels.kt` | Server account, library, and media item models | `MediaServerType`, `MediaServerAccount`, `MediaServerLibrary` | 164 |
| `mediaserver/MediaServerStore.kt` | Persists configured Jellyfin/Emby/Plex accounts | `MediaServerStore` | 136 |
| `mediaserver/MediaServerSyncBridge.kt` | Tracks active media-server stream URLs and syncs playback progress | `MediaServerSyncBridge` | 49 |
| `network/ConnectivityMonitor.kt` | Observes Wi-Fi vs cellular network connectivity state | `NetworkMonitor` | 109 |
| `network/DohDnsResolver.kt` | DNS-over-HTTPS resolver (Cloudflare/Google/Quad9/AdGuard) | `ViauraDns` | 226 |
| `network/SharedOkHttpClient.kt` | App-wide OkHttpClient wired with `ViauraDns` and bypass hooks | `ViauraHttpClient` | 102 |
| `network/bypass/LoopbackBypassProxyServer.kt` | Local `127.0.0.1` HTTP CONNECT/tunnel proxy splitting TLS ClientHello | `LocalBypassProxy` | 379 |
| `network/bypass/ProviderNetworkBypassSettings.kt` | Persists DoH, bypass proxy, and User-Agent network settings | `NetworkBypass` | 112 |
| `network/bypass/WebStreamLoopbackProxy.kt` | Loopback `/s/<token>` proxy streaming web URLs with cookies/headers to mpv | `WebStreamProxy` | 183 |
| `network/settings/NetworkStreamPrefs.kt` | Network tab prefs (HLS handling, subtitle load, AAC download transcode) | `NetworkSettings` | 71 |
| `network/shares/LanSharesSection.kt` | LAN & Remote Shares UI section inside Network tab | `LanSharesSection` | 755 |
| `network/shares/RemoteShareClients.kt` | SMB2/3 (`smbj`), SFTP (`jsch`), and FTP/FTPS (`commons-net`) clients | `RemoteShareEngine` | 461 |
| `network/shares/RemoteShareLoopbackServer.kt` | Local HTTP loopback range server for SMB/SFTP/FTP playback in mpv | `RemoteShareLoopbackServer` | 179 |
| `network/shares/RemoteShareModels.kt` | Share protocol, config, directory entry, and LAN host models | `ShareProtocol`, `RemoteShareConfig`, `RemoteFileEntry` | 160 |
| `network/stream/DirectStreamModels.kt` | Direct network stream and web playback metadata models | `NetworkStream`, `WebPlayback` | 27 |
| `network/stream/DirectStreamUrlResolver.kt` | Resolves pasted URLs (direct media vs yt-dlp website extraction) | `NetworkStreamResolver` | 157 |
| `network/stream/RecentStreamHistory.kt` | Persists Network tab Recent Streams list | `RecentStreamEntry`, `RecentStreamStore` | 112 |
| `network/stream/RecentStreamThumbnailFrames.kt` | Extracts preview thumbnails for Recent Streams rows | `RecentThumbnails` | 55 |
| `network/stream/StreamEntryRecordStore.kt` | Stores metadata for imported IPTV/M3U stream entries | `StreamEntryMeta`, `StreamEntryStore` | 131 |
| `network/stream/StreamRequestHeaderOptions.kt` | Per-stream HTTP headers/User-Agent/Referer passed to mpv | `StreamRequestOptions` | 35 |
| `network/ui/NetworkBypassSettingsCard.kt` | Settings UI card for DoH & AntiDPI bypass inside Network > Media | `NetworkBypassCard` | 274 |
| `network/ui/NetworkTab.kt` | Network bottom tab (paste link, Recent Streams, LAN Shares, Media plugins) | `NetworkTabContent` | 546 |
| `network/ui/RecentStreamRows.kt` | Composable rows and action buttons for Recent Streams | `RecentStreamRow` | 191 |

## 3. Quick Answers ("If you want to change…")
- **Network bottom tab layout (Link, LAN Shares, Media plugins)**: open `network/ui/NetworkTab.kt`.
- **Pasted URL resolution (direct vs yt-dlp)**: open `network/stream/DirectStreamUrlResolver.kt`.
- **DoH DNS servers or custom DoH**: open `network/DohDnsResolver.kt`.
- **AntiDPI / TLS split bypass proxy**: open `network/bypass/LoopbackBypassProxyServer.kt` and `ProviderNetworkBypassSettings.kt`.
- **Web stream loopback proxy (`/s/<token>`)**: open `network/bypass/WebStreamLoopbackProxy.kt`.
- **SMB / SFTP / FTP client connections or loopback streaming**: open `network/shares/RemoteShareClients.kt` and `RemoteShareLoopbackServer.kt`.
- **Jellyfin / Emby / Plex API calls or playback reporting**: open `mediaserver/MediaServerApiClient.kt` and `MediaServerSyncBridge.kt`.
- **Media Servers tab UI or server login sheet**: open `mediaserver/MediaServerBrowserTab.kt` and `MediaServerConnectBottomSheet.kt`.
- **TV-compatible AAC download toggle (`NetworkSettings`)**: open `network/settings/NetworkStreamPrefs.kt`.

## 4. Data Flow
`NetworkTabContent` coordinates direct link playback (`NetworkStreamResolver` → `RecentStreamStore`), `LanSharesSection` (`RemoteShareEngine` → `RemoteShareLoopbackServer` → ExoPlayer), and `MediaPluginManager`. `ViauraHttpClient` and `cloudstream-lib` `RequestsHelper` share `ViauraDns` and `LocalBypassProxy` via `NetworkBypass`. `MediaServerBrowserTab` queries `MediaServerApiClient` and syncs watch progress through `MediaServerSyncBridge`.

## 5. Related Categories & Files
- `categories/providers-and-cloudstream.md`: `providers/browser/InAppBrowserRequestState.kt`, `providers/ProviderApiRepository.kt`.
- `categories/player-xe-engine.md`: `player/xe/XePlayerEngineController.kt` (`setDirectStream`, `setNetworkRequestHeaders`).
- `categories/ytdlp-and-background.md`: `ytdlp/YtdlpRuntimeInstaller.kt`.
- `categories/download-and-torrent.md`: `download/DownloadQueueManager.kt`.

## 6. Hazards
- **ProGuard**: `com.hierynomus.**` (SMB), `com.jcraft.jsch.**` (SFTP), `org.apache.commons.net.**` (FTP), and `okhttp3.**` are kept in `app/proguard-rules.pro`.
- `ViauraDns` and `LocalBypassProxy` are wired dynamically into `:cloudstream-lib`'s `ViauraNetworkHooks` — preserve hook signatures.

## 7. Zipped Parts
- Uses `viaura_*.xml` icons (`app/src/packed/viaura-icons.zip`) including `ic_server_emby.xml`, `ic_server_jellyfin.xml`, `ic_server_plex.xml` (loose in `res/drawable/`).
