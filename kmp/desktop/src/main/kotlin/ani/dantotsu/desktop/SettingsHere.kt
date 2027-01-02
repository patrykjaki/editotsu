package ani.dantotsu.desktop

import ani.dantotsu.desktop.player.MPV_PLACE
import ani.dantotsu.desktop.player.PLAY_WITH
import ani.dantotsu.settings.rows.Row

/** Settings that do something on a computer. A new one of the Android app's isn't shown before it is in one of these lists. */
internal val WORK_HERE = setOf(
    // the video
    "DefaultSpeed", "CursedSpeeds", "Resize", "PlayerBufferSize", "VideoDebandMode", "AudioNightMode", "color_profile", "AudioDelayMs", "SubtitleDelayMs", "SubtitleSpeed", "VolumeBoostCap",
    "AnimeThemesPreferredResolution", "AnimeThemesPreferredSource", "AnimeThemesPreferredCredits", "AnimeThemesPreferredSubtitles",
    // subtitles
    "sub_preview", "SubtitleStylingMode", "CustomStreamSourceStyling", "CustomLocalSourceStyling", "PrimaryColor", "SecondaryColor", "Font", "FontSize", "SubLanguage", "SubBackground", "SourceSubScale",
    "SubStroke", "SubBottomMargin",
    // what can be skipped, and the next episode
    "TimeStampsEnabled", "ShowTimeStampButton", "AutoHideTimeStamps", "AutoSkipOPED", "AutoSkipRecap", "AutoPlay", "UpNextButton", "AutoSkipFiller", "UseProxyForTimeStamps",
    "OnlineSubtitlesEnabled", "OnlineSubtitleProviders", "OnlineSubtitleLanguages", "Pip", "PlayerButtons",
    PLAY_WITH, MPV_PLACE, "WatchPercentage", "FocusPause", "FastForward", "HoldSpeed", "SeekTime", "SkipTime", "SettingsPreferDub", "IncludeAnimeList",
    // the pages of a manga
    "LayoutReader", "Direction", "DualPageModeReader", "ReaderTapZones", "AutoDetectWebtoon", "CropBorders", "Padding", "WrapImages", "KeepScreenOn", "HideScrollBar", "HidePageNumbers", "ShowSource",
    "MangaDefaultView", "IncludeMangaList",
    // the words of a novel
    "LayoutNovel", "DualPageModeNovel", "UseDarkThemeNovel", "UseOledThemeNovel", "LineHeight", "Margin", "MaxInlineSize", "MaxBlockSize", "KeepScreenOnNovel",
    // how things look
    "CoverShape", "CoverSize", "CoverTitles", "CoverScore", "CoverEpisodeCount", HOVER_CARDS, "NewestFirst", "HideSpoilerTags", "HideEpisodeSpoilers", "BannerAnimations", "LayoutAnimations", "AnimationSpeed",
    // what is saved
    "backup_now", "restore_backup", "AutoBackupInterval", "AutoBackupMaxCopies", "clear_cache",
    // where things come from
    "NSFWExtension", "SkipExtensionIcons", "TorrentEnabled", OWN_REPOSITORIES, PLAY_OWN, "TorrentEncryption", "TorrentDownloadSpeedLimit", "TorrentUploadSpeedLimit", "TorrentMaxConnections", "TorrentPort",
    "TorrentDisableUtp", "DohProvider", USER_AGENT, "EnableSocks5Proxy", PROXY,
    // accounts & tracking
    "MalFollowsAniList", LIST_SYNC, "AskIndividualPlayer", "ChapterZeroPlayer", "UpdateForHPlayer", "AskIndividualReader", "ChapterZeroReader", "UpdateForHReader",
)

/** Only a phone has what these are about: fingers on the picture, a screen that turns, its own way to cast, a graphics card that draws the video. */
internal val ONLY_ON_PHONES = setOf(
    "upscaler", "Gestures", "PlayerSwipes", "DoubleTap", "RotationPlayer", "PlayerButtonBackgrounds", "Cast", "UseInternalCast",
    "VolumeButtonsReader", "VolumeButtonsNovel", "ShowSystemBars", "Rotation", "OverScrollMode", "TrueColors", "LongClickImage", "HorizontalScrollBar", "TorrentWifiOnly", "TorrentBatterySaving",
)

/** Not built here yet. */
internal val STILL_MISSING = setOf(
    "PlayerLook", "AnimeDefaultView", "ShowYtButton",
)

/** Numbers that are typed. */
internal val TYPED = setOf("TorrentDownloadSpeedLimit", "TorrentUploadSpeedLimit", "TorrentMaxConnections", "TorrentPort")

val Row.isHere get() = id in WORK_HERE
