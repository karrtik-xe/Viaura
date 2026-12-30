# 07 — Zip Contents Catalog

Full file listings inside every packed zip so tools can locate files without unzipping.

## `app/src/packed/cloudstream-lib.zip` (163 files → `app/src/cloudstream-lib/`)

| Entry Path | Purpose |
|---|---|
| `cloudstream-lib/build.gradle.kts` | Gradle build config for `:cloudstream-lib` module |
| `cloudstream-lib/src/main/AndroidManifest.xml` | Manifest for `:cloudstream-lib` module |
| `cloudstream-lib/src/main/kotlin/com/lagradost/api/BuildConfig.kt` | CloudStream base API types (`BuildConfig`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/api/ContextHelper.kt` | CloudStream base API types (`contextRef, getContext, setContext`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/api/Log.kt` | CloudStream base API types (`Log`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/AcraApplication.kt` | CloudStream runtime source (`AcraApplication`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/CloudStreamApp.kt` | CloudStream runtime source (`CloudStreamApp`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/CommonActivity.kt` | CloudStream runtime source (`CommonActivity`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/MainAPI.kt` | CloudStream runtime source (`Prerelease, InternalAPI, UnsafeSSL`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/MainActivity.kt` | CloudStream runtime source (`jsonResponseParser, app, insecureApp`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/ParCollections.kt` | CloudStream runtime source (`amap, apmap, amap`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/actions/VideoClickAction.kt` | CloudStream action / video click models (`VideoClickAction, VideoClickActionHolder`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Acefile.kt` | CloudStream host video extractor (`Acefile`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Blogger.kt` | CloudStream host video extractor (`Blogger`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/ByseSX.kt` | CloudStream host video extractor (`Bysezejataos, ByseBuho, ByseVepoin`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Cda.kt` | CloudStream host video extractor (`Cda`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/CineMMRedirect.kt` | CloudStream host video extractor (`mirrors, Habetar, Yuguaab`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/CloudMailRuExtractor.kt` | CloudStream host video extractor (`CloudMailRu`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/ContentXExtractor.kt` | CloudStream host video extractor (`ContentX`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Dailymotion.kt` | CloudStream host video extractor (`Geodailymotion, Dailymotion`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/DoodExtractor.kt` | CloudStream host video extractor (`Doodspro, Dsvplay, D0000d`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Embedgram.kt` | CloudStream host video extractor (`Embedgram`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/EmturbovidExtractor.kt` | CloudStream host video extractor (`EmturbovidExtractor`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Evolaod.kt` | CloudStream host video extractor (`Evoload1, Evoload`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Fastream.kt` | CloudStream host video extractor (`Fastream`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Filegram.kt` | CloudStream host video extractor (`Filegram`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Filemoon.kt` | CloudStream host video extractor (`FileMoon, FileMoonIn, FileMoonSx`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Filesim.kt` | CloudStream host video extractor (`Multimoviesshg, Guccihide, Ahvsh`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Firestream.kt` | CloudStream host video extractor (`FirestreamSite, Firestream`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Flyfile.kt` | CloudStream host video extractor (`Flyfile`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/GDMirrorbot.kt` | CloudStream host video extractor (`Techinmind, GDMirrorbot`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/GUpload.kt` | CloudStream host video extractor (`GUpload`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/GamoVideo.kt` | CloudStream host video extractor (`GamoVideo`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Gdriveplayer.kt` | CloudStream host video extractor (`DatabaseGdrive2, DatabaseGdrive, Gdriveplayerapi`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/GenericM3U8.kt` | CloudStream host video extractor (`GenericM3U8`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Gofile.kt` | CloudStream host video extractor (`Gofile`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/GoodstreamExtractor.kt` | CloudStream host video extractor (`GoodstreamExtractor`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/HDMomPlayerExtractor.kt` | CloudStream host video extractor (`HDMomPlayer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/HDPlayerSystemExtractor.kt` | CloudStream host video extractor (`HDPlayerSystem`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/HDStreamAbleExtractor.kt` | CloudStream host video extractor (`HDStreamAble`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Hexload.kt` | CloudStream host video extractor (`Hexload`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/HotlingerExtractor.kt` | CloudStream host video extractor (`Hotlinger, FourCX, PlayRu`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/HubCloud.kt` | CloudStream host video extractor (`HubCloud`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/HubuCloud.kt` | CloudStream host video extractor (`HubuCloud`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Hxfile.kt` | CloudStream host video extractor (`Neonime7n, Neonime8n, KotakAnimeid`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/InternetArchive.kt` | CloudStream host video extractor (`InternetArchive`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/JWPlayer.kt` | CloudStream host video extractor (`Meownime, DesuOdchan, DesuArcg`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Jeniusplay.kt` | CloudStream host video extractor (`Jeniusplay`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Krakenfiles.kt` | CloudStream host video extractor (`Krakenfiles`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Linkbox.kt` | CloudStream host video extractor (`Linkbox`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/LuluStream.kt` | CloudStream host video extractor (`Luluvdoo, Lulustream1, Lulustream2`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/M3u8Manifest.kt` | CloudStream host video extractor (`M3u8Manifest`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/MailRuExtractor.kt` | CloudStream host video extractor (`MailRu`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Maxstream.kt` | CloudStream host video extractor (`Maxstream`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Mediafire.kt` | CloudStream host video extractor (`Mediafire`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/MixDrop.kt` | CloudStream host video extractor (`MixDropPs, Mdy, MxDropTo`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Moviehab.kt` | CloudStream host video extractor (`MoviehabNet, Moviehab`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Mp4Upload.kt` | CloudStream host video extractor (`Mp4Upload`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Mvidoo.kt` | CloudStream host video extractor (`Mvidoo`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/OdnoklassnikiExtractor.kt` | CloudStream host video extractor (`Odnoklassniki`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/OkRuExtractor.kt` | CloudStream host video extractor (`OkRuSSL, OkRuHTTP, OkRuSSLMobile`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/PeaceMakerstExtractor.kt` | CloudStream host video extractor (`PeaceMakerst`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/PixelDrainExtractor.kt` | CloudStream host video extractor (`PixelDrainDev, PixelDrain`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/PlayLtXyz.kt` | CloudStream host video extractor (`PlayLtXyz`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/PlayerVoxzer.kt` | CloudStream host video extractor (`PlayerVoxzer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Playmate.kt` | CloudStream host video extractor (`Playmate`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Rabbitstream.kt` | CloudStream host video extractor (`Megacloud, Dokicloud, Rabbitstream`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/RapidVidExtractor.kt` | CloudStream host video extractor (`RapidVid`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/SBPlay.kt` | CloudStream host video extractor (`SBPlay`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/SecvideoOnline.kt` | CloudStream host video extractor (`SecvideoOnline, FsstOnline, CsstOnline`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Sendvid.kt` | CloudStream host video extractor (`Sendvid`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/SibNetExtractor.kt` | CloudStream host video extractor (`SibNet`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/SobreatsesuypExtractor.kt` | CloudStream host video extractor (`Sobreatsesuyp`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/StreamEmbed.kt` | CloudStream host video extractor (`StreamEmbed`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/StreamSB.kt` | CloudStream host video extractor (`Sblona, Lvturbo, Sbrapid`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/StreamSilk.kt` | CloudStream host video extractor (`StreamSilk`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/StreamTape.kt` | CloudStream host video extractor (`Watchadsontape, StreamTapeNet, StreamTapeXyz`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/StreamWishExtractor.kt` | CloudStream host video extractor (`Mwish, Dwish, Ewish`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Streamcash.kt` | CloudStream host video extractor (`Streamcash`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Streamhub.kt` | CloudStream host video extractor (`Streamhub`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Streamlare.kt` | CloudStream host video extractor (`Streamlare, Slmaxed`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/StreamoUpload.kt` | CloudStream host video extractor (`StreamoUpload`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Streamplay.kt` | CloudStream host video extractor (`Streamplay`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Supervideo.kt` | CloudStream host video extractor (`Supervideo`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/TRsTXExtractor.kt` | CloudStream host video extractor (`TRsTX`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Tantifilm.kt` | CloudStream host video extractor (`Tantifilm`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/TauVideoExtractor.kt` | CloudStream host video extractor (`TauVideo`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Up4Stream.kt` | CloudStream host video extractor (`Up4FunTop, Up4Stream`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/UpstreamExtractor.kt` | CloudStream host video extractor (`UpstreamExtractor`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Uqload.kt` | CloudStream host video extractor (`Uqload1, Uqload2, Uqloadcx`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Userload.kt` | CloudStream host video extractor (`Userload`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Userscloud.kt` | CloudStream host video extractor (`Userscloud`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Uservideo.kt` | CloudStream host video extractor (`Uservideo`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vicloud.kt` | CloudStream host video extractor (`Vicloud`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/VidHidePro.kt` | CloudStream host video extractor (`Ryderjet, VidHideHub, VidHidePro1`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/VidMoxyExtractor.kt` | CloudStream host video extractor (`VidMoxy`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/VidStack.kt` | CloudStream host video extractor (`Server1uns, VidStack, AesHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vidara.kt` | CloudStream host video extractor (`Vidavaca, VidaaraxNet, VidaaraxCom`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Videa.kt` | CloudStream host video extractor (`Videa`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/VideoSeyredExtractor.kt` | CloudStream host video extractor (`VideoSeyred`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/VidhideExtractor.kt` | CloudStream host video extractor (`VidhideExtractor`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vidmoly.kt` | CloudStream host video extractor (`Vidmolyme, Vidmolyto, Vidmolybiz`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vido.kt` | CloudStream host video extractor (`Vido`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vidoza.kt` | CloudStream host video extractor (`Videzz, Vidoza`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vids.kt` | CloudStream host video extractor (`Vids`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vidsonic.kt` | CloudStream host video extractor (`Vixeo, Vidsonic`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vinovo.kt` | CloudStream host video extractor (`VinovoSi, VinovoTo`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/VkExtractor.kt` | CloudStream host video extractor (`VkExtractor`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Voe.kt` | CloudStream host video extractor (`Tubeless, Simpulumlamerop, Urochsunloath`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Vtbe.kt` | CloudStream host video extractor (`Vtbe`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/WatchSB.kt` | CloudStream host video extractor (`WatchSB`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Wibufile.kt` | CloudStream host video extractor (`Wibufile`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/XStreamCdn.kt` | CloudStream host video extractor (`StreamM4u, Fembed9hd, Cdnplayer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/YourUpload.kt` | CloudStream host video extractor (`YourUpload`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/YoutubeExtractor.kt` | CloudStream host video extractor (`YoutubeExtractor, YoutubeShortLinkExtractor, YoutubeMobileExtractor`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/Zplayer.kt` | CloudStream host video extractor (`Zplayer, Upstream, Streamhub2`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/AesHelper.kt` | CloudStream extractor helper (`AesHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/AsianEmbedHelper.kt` | CloudStream extractor helper (`AsianEmbedHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/CryptoJSHelper.kt` | CloudStream extractor helper (`CryptoJS`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/GogoHelper.kt` | CloudStream extractor helper (`GogoHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/JWPlayerHelper.kt` | CloudStream extractor helper (`JwPlayerHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/NineAnimeHelper.kt` | CloudStream extractor helper (`NineAnimeHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/VstreamhubHelper.kt` | CloudStream extractor helper (`VstreamhubHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/extractors/helper/WcoHelper.kt` | CloudStream extractor helper (`WcoHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/metaproviders/CrossTmdbProvider.kt` | CloudStream meta-provider integration (`CrossTmdbProvider`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/metaproviders/MyDramaList.kt` | CloudStream meta-provider integration (`MyDramaListAPI`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/metaproviders/SyncRedirector.kt` | CloudStream meta-provider integration (`SyncRedirector`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/metaproviders/TmdbProvider.kt` | CloudStream meta-provider integration (`TmdbLink, TmdbProvider`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/metaproviders/TraktProvider.kt` | CloudStream meta-provider integration (`TraktProvider`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/mvvm/ArchComponentExt.jvmCommon.kt` | CloudStream coroutine / safe-call helpers (`platformThrowAbleToResource`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/mvvm/ArchComponentExt.kt` | CloudStream coroutine / safe-call helpers (`DEBUG_EXCEPTION, DEBUG_PRINT, DebugException`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/network/BrowserChallenge.kt` | CloudStream networking / Cloudflare / WebView resolver (`InAppBrowserGate, BrowserChallenge, BrowserChallengeInterceptor`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/network/CloudflareKiller.kt` | CloudStream networking / Cloudflare / WebView resolver (`CloudflareKiller`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/network/DdosGuardKiller.kt` | CloudStream networking / Cloudflare / WebView resolver (`DdosGuardKiller`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/network/RequestsHelper.kt` | CloudStream networking / Cloudflare / WebView resolver (`ViauraNetworkHooks, DynamicViauraDns, DynamicBypassProxySelector`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/network/WebViewResolver.kt` | CloudStream networking / Cloudflare / WebView resolver (`WebViewResolver, toRequest, toWebResourceResponse`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/plugins/BasePlugin.kt` | CloudStream plugin loader / repository / manifest models (`PLUGIN_TAG, BasePlugin`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/plugins/CloudstreamPlugin.kt` | CloudStream plugin loader / repository / manifest models (`CloudstreamPlugin`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/plugins/Plugin.kt` | CloudStream plugin loader / repository / manifest models (`Plugin`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/syncproviders/SyncAPI.kt` | CloudStream AniList / MAL / sync provider models (`SyncIdName`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/AppDebug.kt` | CloudStream stream / playlist / JS unpacking utility (`AppDebug`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/AppUtils.kt` | CloudStream stream / playlist / JS unpacking utility (`AppUtils`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/AtomicList.kt` | CloudStream stream / playlist / JS unpacking utility (`AtomicList, AtomicMutableList`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/Coroutines.kt` | CloudStream stream / playlist / JS unpacking utility (`runOnMainThreadNative, workerDispatcher, WorkerThread`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/DataStore.kt` | CloudStream stream / playlist / JS unpacking utility (`DataStore`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/ExtractorApi.kt` | CloudStream stream / playlist / JS unpacking utility (`PlayListItem, toUs, ExtractorLinkPlayList`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/HlsPlaylistParser.kt` | CloudStream stream / playlist / JS unpacking utility (`HlsPlaylistParser`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/JsHunter.kt` | CloudStream stream / playlist / JS unpacking utility (`JsHunter`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/JsInterpreter.kt` | CloudStream stream / playlist / JS unpacking utility (`JS_DEFAULT_MAX_EXECUTION_TIME, JS_DEFAULT_MAX_INSTRUCTIONS, jsValueToString`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/JsUnpacker.kt` | CloudStream stream / playlist / JS unpacking utility (`JsUnpacker`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/Levenshtein.kt` | CloudStream stream / playlist / JS unpacking utility (`Levenshtein, EditType, EditOp`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/M3u8Helper.kt` | CloudStream stream / playlist / JS unpacking utility (`M3u8Helper, M3u8Helper2`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/StringUtils.kt` | CloudStream stream / playlist / JS unpacking utility (`StringUtils`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/SubtitleHelper.kt` | CloudStream stream / playlist / JS unpacking utility (`SubtitleHelper`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/SubtitleHelperPlatform.kt` | CloudStream stream / playlist / JS unpacking utility (`getCurrentLocale`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/UnshortenUrl.kt` | CloudStream stream / playlist / JS unpacking utility (`ShortLink`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/serializers/FloatAsIntSerializer.kt` | CloudStream stream / playlist / JS unpacking utility (`FloatAsIntSerializer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/serializers/FloatAsLongSerializer.kt` | CloudStream stream / playlist / JS unpacking utility (`FloatAsLongSerializer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/serializers/JsonTransformSerializer.kt` | CloudStream stream / playlist / JS unpacking utility (`JsonTransformSerializer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/serializers/NonEmptySerializer.kt` | CloudStream stream / playlist / JS unpacking utility (`NonEmptySerializer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/serializers/NullableStringSerializer.kt` | CloudStream stream / playlist / JS unpacking utility (`NullableStringSerializer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/cloudstream3/utils/serializers/WriteOnlySerializer.kt` | CloudStream stream / playlist / JS unpacking utility (`WriteOnlySerializer`) |
| `cloudstream-lib/src/main/kotlin/com/lagradost/viaura/CloudStreamEngine.kt` | Viaura bridge loading `.cs3` plugins and returning JSON catalog/streams (`CloudStreamEngine`) |

## `app/src/packed/lyrics-providers-src.zip` (23 files → `app/src/main/java/com/example/lyrics/providers/`)

| Entry Path | Purpose |
|---|---|
| `main/java/com/example/lyrics/providers/BetterLyricsSource.kt` | `com.example.data.lyrics.providers` (47 lines) — BetterLyricsProvider |
| `main/java/com/example/lyrics/providers/BiniLyricsSource.kt` | `com.example.data.lyrics.providers` (98 lines) — BiniLyricsProvider |
| `main/java/com/example/lyrics/providers/GeniusLyricsScraper.kt` | `com.example.data.lyrics.providers` (226 lines) — GeniusProvider |
| `main/java/com/example/lyrics/providers/JioSaavnLyricsSource.kt` | `com.example.data.lyrics.providers` (91 lines) — JioSaavnProvider |
| `main/java/com/example/lyrics/providers/KuGouLyricsSource.kt` | `com.example.data.lyrics.providers` (189 lines) — KuGouProvider |
| `main/java/com/example/lyrics/providers/LrcLibLyricsSource.kt` | `com.example.data.lyrics.providers` (123 lines) — LrcLibProvider |
| `main/java/com/example/lyrics/providers/LrcRedLyricsSource.kt` | `com.example.data.lyrics.providers` (143 lines) — LrcRedProvider |
| `main/java/com/example/lyrics/providers/LyricsHttpClients.kt` | `com.example.data.lyrics.providers` (174 lines) — lyricsJson, LYRICS_AGENT, TIMEOUT_SECONDS, PATIENT_TIMEOUT_SECONDS, ... |
| `main/java/com/example/lyrics/providers/LyricsPlusSource.kt` | `com.example.data.lyrics.providers` (194 lines) — LyricsPlusProvider |
| `main/java/com/example/lyrics/providers/LyricsSourceContract.kt` | `com.example.data.lyrics.providers` (74 lines) — TrackRef, LyricsFetchQuery, LyricsProviderClient |
| `main/java/com/example/lyrics/providers/LyricsSourceRegistry.kt` | `com.example.data.lyrics.providers` (111 lines) — ProviderOutcome, LyricsProviderRegistry |
| `main/java/com/example/lyrics/providers/LyricsTextParsers.kt` | `com.example.data.lyrics.providers` (353 lines) — MIN_GAP_MS, TimedLine, lyricsFromSynced, lyricsFromPlain, ... |
| `main/java/com/example/lyrics/providers/LyricsTrackMatching.kt` | `com.example.data.lyrics.providers` (70 lines) — LyricsTrackMatcher |
| `main/java/com/example/lyrics/providers/MegalobizLyricsScraper.kt` | `com.example.data.lyrics.providers` (42 lines) — MegalobizProvider |
| `main/java/com/example/lyrics/providers/MusixmatchLyricsSource.kt` | `com.example.data.lyrics.providers` (427 lines) — MusixmatchProvider |
| `main/java/com/example/lyrics/providers/NetEaseLyricsSource.kt` | `com.example.data.lyrics.providers` (93 lines) — NetEaseProvider |
| `main/java/com/example/lyrics/providers/PaxSenixLyricsApi.kt` | `com.example.data.lyrics.providers` (362 lines) — PaxSenixApi |
| `main/java/com/example/lyrics/providers/PaxSenixLyricsSource.kt` | `com.example.data.lyrics.providers` (45 lines) — normalizeApiKey, PaxSenixRoute, PaxSenixProvider |
| `main/java/com/example/lyrics/providers/SimpMusicLyricsSource.kt` | `com.example.data.lyrics.providers` (72 lines) — SimpMusicProvider |
| `main/java/com/example/lyrics/providers/TtmlLyricsParser.kt` | `com.example.data.lyrics.providers` (310 lines) — TtmlLyrics |
| `main/java/com/example/lyrics/providers/UnisonLyricsSource.kt` | `com.example.data.lyrics.providers` (81 lines) — UnisonProvider |
| `main/java/com/example/lyrics/providers/YouTubeCaptionLyricsSource.kt` | `com.example.data.lyrics.providers` (97 lines) — YouTubeTranscriptProvider, CaptionTrack |
| `main/java/com/example/lyrics/providers/YouTubeMusicLyricsSource.kt` | `com.example.data.lyrics.providers` (111 lines) — YouTubeMusicLyricsProvider |

## `app/src/packed/widgets-src.zip` (16 files → `app/src/main/java/com/example/widgets/`)

| Entry Path | Purpose |
|---|---|
| `main/java/com/example/widgets/BottomNavigationTabs.kt` | `com.example.ui.components` (612 lines) — NavigationTab, DEFAULT_BOTTOM_TAB_ORDER_IDS, DynamicBottomNavigation |
| `main/java/com/example/widgets/DeleteConfirmationSheet.kt` | `com.example.ui.components` (214 lines) — DeleteConfirmSheet |
| `main/java/com/example/widgets/DeleteItemAnimation.kt` | `com.example.ui.components` (90 lines) — DeleteAnimState, DeleteRed, deleteAnimation, DeleteAnimatedBox |
| `main/java/com/example/widgets/FullWidthHdImage.kt` | `com.example.ui.components` (163 lines) — HighResImageLoader, HighResImage |
| `main/java/com/example/widgets/GradientPlayLogoIcon.kt` | `com.example.ui.components` (75 lines) — SVG_PATH_DATA, PlayGradientLogoIcon |
| `main/java/com/example/widgets/LinkThumbnailImage.kt` | `com.example.ui.components` (71 lines) — LinkThumbnail |
| `main/java/com/example/widgets/ListGlideScroll.kt` | `com.example.ui.components` (73 lines) — GLIDE_LEAD_ITEMS, GLIDE_DURATION_MS, GlideEasing, glideToItem, ... |
| `main/java/com/example/widgets/LongTextInputField.kt` | `com.example.ui.components` (188 lines) — FollowCursorTextField, FollowCursorTextField |
| `main/java/com/example/widgets/MarqueeTitleText.kt` | `com.example.ui.components` (116 lines) — AutoScrollingText |
| `main/java/com/example/widgets/PlayedProgressWash.kt` | `com.example.ui.components` (34 lines) — playedProgressFill |
| `main/java/com/example/widgets/PressBounceModifiers.kt` | `com.example.ui.components` (198 lines) — CLICK_DEBOUNCE_MS, rememberDebouncedClick, tvFocusGlow, bounceClick, ... |
| `main/java/com/example/widgets/ShineAppLogoIcon.kt` | `com.example.ui.components` (91 lines) — ShineLogoIcon |
| `main/java/com/example/widgets/SkipSeekAnimatedIcon.kt` | `com.example.ui.components` (157 lines) — SeekIcon, drawSeekGlyph |
| `main/java/com/example/widgets/TabSwipeNavigation.kt` | `com.example.ui.components` (109 lines) — swipeBetweenTabs |
| `main/java/com/example/widgets/TopHeaderBar.kt` | `com.example.ui.components` (326 lines) — HeaderBar |
| `main/java/com/example/widgets/ViauraStyledIcon.kt` | `com.example.ui.components` (182 lines) — StyledIcon, StyledIcon |

## `app/src/packed/unit-tests-src.zip` (12 files → `app/src/test/java/`)

| Entry Path | Purpose |
|---|---|
| `test/java/com/example/app/AppNameResourceTest.kt` | `com.example` (21 lines) — AppNameResourceTest |
| `test/java/com/example/library/EpisodeNumberParsingTest.kt` | `com.example.util` (42 lines) — EpisodeNumberParsingTest |
| `test/java/com/example/library/MkvExtractedTrackFileNameTest.kt` | `com.example.ui.screens` (170 lines) — MkvExtractedTrackFileNameTest |
| `test/java/com/example/library/archive/ArchiveTocScanTest.kt` | `com.example.util.archive` (114 lines) — ArchiveTocScanTest |
| `test/java/com/example/library/m3u/M3uPlaylistTextParsingTest.kt` | `com.example.util` (76 lines) — M3uPlaylistTextParsingTest |
| `test/java/com/example/online/MusicRecommendationBlendTest.kt` | `com.example.util` (162 lines) — MusicRecommendationBlendTest |
| `test/java/com/example/online/NextTrackOrderTest.kt` | `com.example.util` (52 lines) — NextTrackOrderTest |
| `test/java/com/example/online/SearchResultOrderingTest.kt` | `com.example.util` (118 lines) — SearchResultOrderingTest |
| `test/java/com/example/online/ViewerInterestLearningTest.kt` | `com.example.util` (71 lines) — ViewerInterestLearningTest |
| `test/java/com/example/providers/HlsMasterPlaylistParsingTest.kt` | `com.example.util` (71 lines) — HlsMasterPlaylistParsingTest |
| `test/java/com/example/settings/SettingsXmlAndAssFontSanitizeTest.kt` | `com.example` (128 lines) — SettingsXmlAndAssFontSanitizeTest |
| `test/java/com/example/subtitles/AssCueDurationResolveTest.kt` | `com.example.util` (69 lines) — AssCueDurationResolveTest |

## `app/src/packed/viaura-icons.zip` (168 files → `app/src/main/res/drawable/`)

| Entry Path | Purpose |
|---|---|
| `drawable/viaura_ab_loop.xml` | Vector drawable icon `R.drawable.viaura_ab_loop` |
| `drawable/viaura_call_end.xml` | Vector drawable icon `R.drawable.viaura_call_end` |
| `drawable/viaura_screen_share.xml` | Vector drawable icon `R.drawable.viaura_screen_share` |
| `drawable/viaura_add_circle.xml` | Vector drawable icon `R.drawable.viaura_add_circle` |
| `drawable/viaura_add_folder.xml` | Vector drawable icon `R.drawable.viaura_add_folder` |
| `drawable/viaura_add_square.xml` | Vector drawable icon `R.drawable.viaura_add_square` |
| `drawable/viaura_aitranslate.xml` | Vector drawable icon `R.drawable.viaura_aitranslate` |
| `drawable/viaura_album.xml` | Vector drawable icon `R.drawable.viaura_album` |
| `drawable/viaura_align_horizontal_center.xml` | Vector drawable icon `R.drawable.viaura_align_horizontal_center` |
| `drawable/viaura_align_left.xml` | Vector drawable icon `R.drawable.viaura_align_left` |
| `drawable/viaura_align_right.xml` | Vector drawable icon `R.drawable.viaura_align_right` |
| `drawable/viaura_ambience.xml` | Vector drawable icon `R.drawable.viaura_ambience` |
| `drawable/viaura_arrow_back.xml` | Vector drawable icon `R.drawable.viaura_arrow_back` |
| `drawable/viaura_arrow_left_solid.xml` | Vector drawable icon `R.drawable.viaura_arrow_left_solid` |
| `drawable/viaura_arrow_right_solid.xml` | Vector drawable icon `R.drawable.viaura_arrow_right_solid` |
| `drawable/viaura_audio_circle.xml` | Vector drawable icon `R.drawable.viaura_audio_circle` |
| `drawable/viaura_audio_track.xml` | Vector drawable icon `R.drawable.viaura_audio_track` |
| `drawable/viaura_battery.xml` | Vector drawable icon `R.drawable.viaura_battery` |
| `drawable/viaura_block.xml` | Vector drawable icon `R.drawable.viaura_block` |
| `drawable/viaura_bookmark.xml` | Vector drawable icon `R.drawable.viaura_bookmark` |
| `drawable/viaura_broom.xml` | Vector drawable icon `R.drawable.viaura_broom` |
| `drawable/viaura_bug.xml` | Vector drawable icon `R.drawable.viaura_bug` |
| `drawable/viaura_calendar.xml` | Vector drawable icon `R.drawable.viaura_calendar` |
| `drawable/viaura_capture.xml` | Vector drawable icon `R.drawable.viaura_capture` |
| `drawable/viaura_check_circle.xml` | Vector drawable icon `R.drawable.viaura_check_circle` |
| `drawable/viaura_checklist.xml` | Vector drawable icon `R.drawable.viaura_checklist` |
| `drawable/viaura_clock_circle.xml` | Vector drawable icon `R.drawable.viaura_clock_circle` |
| `drawable/viaura_close_circle.xml` | Vector drawable icon `R.drawable.viaura_close_circle` |
| `drawable/viaura_cloud.xml` | Vector drawable icon `R.drawable.viaura_cloud` |
| `drawable/viaura_copy.xml` | Vector drawable icon `R.drawable.viaura_copy` |
| `drawable/viaura_count.xml` | Vector drawable icon `R.drawable.viaura_count` |
| `drawable/viaura_cpu.xml` | Vector drawable icon `R.drawable.viaura_cpu` |
| `drawable/viaura_device.xml` | Vector drawable icon `R.drawable.viaura_device` |
| `drawable/viaura_dislike.xml` | Vector drawable icon `R.drawable.viaura_dislike` |
| `drawable/viaura_document.xml` | Vector drawable icon `R.drawable.viaura_document` |
| `drawable/viaura_document_text.xml` | Vector drawable icon `R.drawable.viaura_document_text` |
| `drawable/viaura_download_minimalistic.xml` | Vector drawable icon `R.drawable.viaura_download_minimalistic` |
| `drawable/viaura_download_square.xml` | Vector drawable icon `R.drawable.viaura_download_square` |
| `drawable/viaura_downloads.xml` | Vector drawable icon `R.drawable.viaura_downloads` |
| `drawable/viaura_equalizer.xml` | Vector drawable icon `R.drawable.viaura_equalizer` |
| `drawable/viaura_eraser.xml` | Vector drawable icon `R.drawable.viaura_eraser` |
| `drawable/viaura_eye.xml` | Vector drawable icon `R.drawable.viaura_eye` |
| `drawable/viaura_eye_closed.xml` | Vector drawable icon `R.drawable.viaura_eye_closed` |
| `drawable/viaura_favourite_heart.xml` | Vector drawable icon `R.drawable.viaura_favourite_heart` |
| `drawable/viaura_feed_layout.xml` | Vector drawable icon `R.drawable.viaura_feed_layout` |
| `drawable/viaura_flip_vertical.xml` | Vector drawable icon `R.drawable.viaura_flip_vertical` |
| `drawable/viaura_folder.xml` | Vector drawable icon `R.drawable.viaura_folder` |
| `drawable/viaura_folder_error.xml` | Vector drawable icon `R.drawable.viaura_folder_error` |
| `drawable/viaura_folder_favourite_star.xml` | Vector drawable icon `R.drawable.viaura_folder_favourite_star` |
| `drawable/viaura_folder_heart.xml` | Vector drawable icon `R.drawable.viaura_folder_heart` |
| `drawable/viaura_folder_open.xml` | Vector drawable icon `R.drawable.viaura_folder_open` |
| `drawable/viaura_folder_play.xml` | Vector drawable icon `R.drawable.viaura_folder_play` |
| `drawable/viaura_folder_playlist_audio.xml` | Vector drawable icon `R.drawable.viaura_folder_playlist_audio` |
| `drawable/viaura_folder_playlist_video.xml` | Vector drawable icon `R.drawable.viaura_folder_playlist_video` |
| `drawable/viaura_folder_song.xml` | Vector drawable icon `R.drawable.viaura_folder_song` |
| `drawable/viaura_folder_with_files.xml` | Vector drawable icon `R.drawable.viaura_folder_with_files` |
| `drawable/viaura_full_screen_square.xml` | Vector drawable icon `R.drawable.viaura_full_screen_square` |
| `drawable/viaura_gallery.xml` | Vector drawable icon `R.drawable.viaura_gallery` |
| `drawable/viaura_gesture.xml` | Vector drawable icon `R.drawable.viaura_gesture` |
| `drawable/viaura_github.xml` | Vector drawable icon `R.drawable.viaura_github` |
| `drawable/viaura_headphones_round.xml` | Vector drawable icon `R.drawable.viaura_headphones_round` |
| `drawable/viaura_heart.xml` | Vector drawable icon `R.drawable.viaura_heart` |
| `drawable/viaura_high_quality.xml` | Vector drawable icon `R.drawable.viaura_high_quality` |
| `drawable/viaura_info_circle.xml` | Vector drawable icon `R.drawable.viaura_info_circle` |
| `drawable/viaura_key.xml` | Vector drawable icon `R.drawable.viaura_key` |
| `drawable/viaura_lan.xml` | Vector drawable icon `R.drawable.viaura_lan` |
| `drawable/viaura_last_in_queue.xml` | Vector drawable icon `R.drawable.viaura_last_in_queue` |
| `drawable/viaura_leave.xml` | Vector drawable icon `R.drawable.viaura_leave` |
| `drawable/viaura_library.xml` | Vector drawable icon `R.drawable.viaura_library` |
| `drawable/viaura_like.xml` | Vector drawable icon `R.drawable.viaura_like` |
| `drawable/viaura_link.xml` | Vector drawable icon `R.drawable.viaura_link` |
| `drawable/viaura_liquid_glass.xml` | Vector drawable icon `R.drawable.viaura_liquid_glass` |
| `drawable/viaura_list.xml` | Vector drawable icon `R.drawable.viaura_list` |
| `drawable/viaura_list_arrow_down.xml` | Vector drawable icon `R.drawable.viaura_list_arrow_down` |
| `drawable/viaura_list_arrow_up.xml` | Vector drawable icon `R.drawable.viaura_list_arrow_up` |
| `drawable/viaura_lock.xml` | Vector drawable icon `R.drawable.viaura_lock` |
| `drawable/viaura_lock_unlocked.xml` | Vector drawable icon `R.drawable.viaura_lock_unlocked` |
| `drawable/viaura_lyrice.xml` | Vector drawable icon `R.drawable.viaura_lyrice` |
| `drawable/viaura_magnifer.xml` | Vector drawable icon `R.drawable.viaura_magnifer` |
| `drawable/viaura_magnifer_zoom_in.xml` | Vector drawable icon `R.drawable.viaura_magnifer_zoom_in` |
| `drawable/viaura_maximize_square.xml` | Vector drawable icon `R.drawable.viaura_maximize_square` |
| `drawable/viaura_maximize_square_2.xml` | Vector drawable icon `R.drawable.viaura_maximize_square_2` |
| `drawable/viaura_menu_dots.xml` | Vector drawable icon `R.drawable.viaura_menu_dots` |
| `drawable/viaura_microphone.xml` | Vector drawable icon `R.drawable.viaura_microphone` |
| `drawable/viaura_minimize_square_2.xml` | Vector drawable icon `R.drawable.viaura_minimize_square_2` |
| `drawable/viaura_minus_circle.xml` | Vector drawable icon `R.drawable.viaura_minus_circle` |
| `drawable/viaura_mirror_left.xml` | Vector drawable icon `R.drawable.viaura_mirror_left` |
| `drawable/viaura_mirror_right.xml` | Vector drawable icon `R.drawable.viaura_mirror_right` |
| `drawable/viaura_moon.xml` | Vector drawable icon `R.drawable.viaura_moon` |
| `drawable/viaura_move_to_folder.xml` | Vector drawable icon `R.drawable.viaura_move_to_folder` |
| `drawable/viaura_music_library.xml` | Vector drawable icon `R.drawable.viaura_music_library` |
| `drawable/viaura_network.xml` | Vector drawable icon `R.drawable.viaura_network` |
| `drawable/viaura_next_in_queue.xml` | Vector drawable icon `R.drawable.viaura_next_in_queue` |
| `drawable/viaura_notification_unread.xml` | Vector drawable icon `R.drawable.viaura_notification_unread` |
| `drawable/viaura_open_external.xml` | Vector drawable icon `R.drawable.viaura_open_external` |
| `drawable/viaura_pallete_2.xml` | Vector drawable icon `R.drawable.viaura_pallete_2` |
| `drawable/viaura_paste.xml` | Vector drawable icon `R.drawable.viaura_paste` |
| `drawable/viaura_pasted.xml` | Vector drawable icon `R.drawable.viaura_pasted` |
| `drawable/viaura_pause_solid.xml` | Vector drawable icon `R.drawable.viaura_pause_solid` |
| `drawable/viaura_pen.xml` | Vector drawable icon `R.drawable.viaura_pen` |
| `drawable/viaura_pen_2.xml` | Vector drawable icon `R.drawable.viaura_pen_2` |
| `drawable/viaura_pip.xml` | Vector drawable icon `R.drawable.viaura_pip` |
| `drawable/viaura_play_circle.xml` | Vector drawable icon `R.drawable.viaura_play_circle` |
| `drawable/viaura_play_solid.xml` | Vector drawable icon `R.drawable.viaura_play_solid` |
| `drawable/viaura_playback_share.xml` | Vector drawable icon `R.drawable.viaura_playback_share` |
| `drawable/viaura_playlist_audio.xml` | Vector drawable icon `R.drawable.viaura_playlist_audio` |
| `drawable/viaura_playlist_video.xml` | Vector drawable icon `R.drawable.viaura_playlist_video` |
| `drawable/viaura_qr_code.xml` | Vector drawable icon `R.drawable.viaura_qr_code` |
| `drawable/viaura_recent.xml` | Vector drawable icon `R.drawable.viaura_recent` |
| `drawable/viaura_refresh.xml` | Vector drawable icon `R.drawable.viaura_refresh` |
| `drawable/viaura_reorder.xml` | Vector drawable icon `R.drawable.viaura_reorder` |
| `drawable/viaura_repeat.xml` | Vector drawable icon `R.drawable.viaura_repeat` |
| `drawable/viaura_repeat_one.xml` | Vector drawable icon `R.drawable.viaura_repeat_one` |
| `drawable/viaura_restart.xml` | Vector drawable icon `R.drawable.viaura_restart` |
| `drawable/viaura_rewind_back.xml` | Vector drawable icon `R.drawable.viaura_rewind_back` |
| `drawable/viaura_rewind_forward.xml` | Vector drawable icon `R.drawable.viaura_rewind_forward` |
| `drawable/viaura_saved_bookmark.xml` | Vector drawable icon `R.drawable.viaura_saved_bookmark` |
| `drawable/viaura_screencast.xml` | Vector drawable icon `R.drawable.viaura_screencast` |
| `drawable/viaura_screenshot.xml` | Vector drawable icon `R.drawable.viaura_screenshot` |
| `drawable/viaura_server.xml` | Vector drawable icon `R.drawable.viaura_server` |
| `drawable/viaura_settings.xml` | Vector drawable icon `R.drawable.viaura_settings` |
| `drawable/viaura_settings_minimalistic.xml` | Vector drawable icon `R.drawable.viaura_settings_minimalistic` |
| `drawable/viaura_share.xml` | Vector drawable icon `R.drawable.viaura_share` |
| `drawable/viaura_shield_check.xml` | Vector drawable icon `R.drawable.viaura_shield_check` |
| `drawable/viaura_shield_minimalistic.xml` | Vector drawable icon `R.drawable.viaura_shield_minimalistic` |
| `drawable/viaura_shuffle.xml` | Vector drawable icon `R.drawable.viaura_shuffle` |
| `drawable/viaura_size.xml` | Vector drawable icon `R.drawable.viaura_size` |
| `drawable/viaura_sleep.xml` | Vector drawable icon `R.drawable.viaura_sleep` |
| `drawable/viaura_smartphone.xml` | Vector drawable icon `R.drawable.viaura_smartphone` |
| `drawable/viaura_smartphone_rotate_orientation.xml` | Vector drawable icon `R.drawable.viaura_smartphone_rotate_orientation` |
| `drawable/viaura_song.xml` | Vector drawable icon `R.drawable.viaura_song` |
| `drawable/viaura_sort.xml` | Vector drawable icon `R.drawable.viaura_sort` |
| `drawable/viaura_sort_by_alphabet.xml` | Vector drawable icon `R.drawable.viaura_sort_by_alphabet` |
| `drawable/viaura_sort_horizontal.xml` | Vector drawable icon `R.drawable.viaura_sort_horizontal` |
| `drawable/viaura_sort_vertical.xml` | Vector drawable icon `R.drawable.viaura_sort_vertical` |
| `drawable/viaura_speed.xml` | Vector drawable icon `R.drawable.viaura_speed` |
| `drawable/viaura_star.xml` | Vector drawable icon `R.drawable.viaura_star` |
| `drawable/viaura_subtitles.xml` | Vector drawable icon `R.drawable.viaura_subtitles` |
| `drawable/viaura_sun.xml` | Vector drawable icon `R.drawable.viaura_sun` |
| `drawable/viaura_sun_2.xml` | Vector drawable icon `R.drawable.viaura_sun_2` |
| `drawable/viaura_swap.xml` | Vector drawable icon `R.drawable.viaura_swap` |
| `drawable/viaura_tablet.xml` | Vector drawable icon `R.drawable.viaura_tablet` |
| `drawable/viaura_telegram.xml` | Vector drawable icon `R.drawable.viaura_telegram` |
| `drawable/viaura_text.xml` | Vector drawable icon `R.drawable.viaura_text` |
| `drawable/viaura_text_bold.xml` | Vector drawable icon `R.drawable.viaura_text_bold` |
| `drawable/viaura_text_field.xml` | Vector drawable icon `R.drawable.viaura_text_field` |
| `drawable/viaura_text_italic.xml` | Vector drawable icon `R.drawable.viaura_text_italic` |
| `drawable/viaura_text_underline.xml` | Vector drawable icon `R.drawable.viaura_text_underline` |
| `drawable/viaura_translation.xml` | Vector drawable icon `R.drawable.viaura_translation` |
| `drawable/viaura_trash_bin_2.xml` | Vector drawable icon `R.drawable.viaura_trash_bin_2` |
| `drawable/viaura_tuning.xml` | Vector drawable icon `R.drawable.viaura_tuning` |
| `drawable/viaura_updates.xml` | Vector drawable icon `R.drawable.viaura_updates` |
| `drawable/viaura_upi.xml` | Vector drawable icon `R.drawable.viaura_upi` |
| `drawable/viaura_upi_qr.xml` | Vector drawable icon `R.drawable.viaura_upi_qr` |
| `drawable/viaura_upload_minimalistic.xml` | Vector drawable icon `R.drawable.viaura_upload_minimalistic` |
| `drawable/viaura_user.xml` | Vector drawable icon `R.drawable.viaura_user` |
| `drawable/viaura_video.xml` | Vector drawable icon `R.drawable.viaura_video` |
| `drawable/viaura_video_library.xml` | Vector drawable icon `R.drawable.viaura_video_library` |
| `drawable/viaura_video_setting.xml` | Vector drawable icon `R.drawable.viaura_video_setting` |
| `drawable/viaura_volume.xml` | Vector drawable icon `R.drawable.viaura_volume` |
| `drawable/viaura_volume_cross.xml` | Vector drawable icon `R.drawable.viaura_volume_cross` |
| `drawable/viaura_volume_loud.xml` | Vector drawable icon `R.drawable.viaura_volume_loud` |
| `drawable/viaura_volume_small.xml` | Vector drawable icon `R.drawable.viaura_volume_small` |
| `drawable/viaura_watch_later.xml` | Vector drawable icon `R.drawable.viaura_watch_later` |
| `drawable/viaura_widget_5.xml` | Vector drawable icon `R.drawable.viaura_widget_5` |
| `drawable/viaura_wifi.xml` | Vector drawable icon `R.drawable.viaura_wifi` |
| `drawable/viaura_winrar.xml` | Vector drawable icon `R.drawable.viaura_winrar` |
| `drawable/viaura_ytmusic.xml` | Vector drawable icon `R.drawable.viaura_ytmusic` |
