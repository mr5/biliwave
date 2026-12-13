package dev.frost819.newbv.data.datastore

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * DataStore 偏好设置键定义。
 *
 * 集中管理所有偏好项的 [Preferences.Key]，键名沿用原版 BV 的缩写以保持兼容。
 * 键名规则：基本类型用语义缩写，历史遗留键名不变。
 *
 * 已删除（相对原版）：
 * - 代理相关：`enable_proxy`、`proxy_http_server`、`proxy_grpc_server`、`prefer_official_cdn`
 * - 播放器类型：`pt`（仅 Media3，无需选择）
 * - FPS 显示：`sf`（调试用，非用户功能）
 */
internal object PrefKeys {
    /** Persistent storage format; unrelated to APK versionCode or Room version. */
    val storageVersion = intPreferencesKey("settings_storage_version")

    // ===== 账号 & 认证 =====
    val isLogin = booleanPreferencesKey("il")
    val uid = longPreferencesKey("uid")
    val sid = stringPreferencesKey("sid")
    val sessData = stringPreferencesKey("sd")
    val biliJct = stringPreferencesKey("bj")
    val uidCkMd5 = stringPreferencesKey("ucm")
    val tokenExpiredDate = longPreferencesKey("ted")
    val accessToken = stringPreferencesKey("access_token")
    val refreshToken = stringPreferencesKey("refresh_token")
    val buvid = stringPreferencesKey("random_buvid")
    val buvid3 = stringPreferencesKey("random_buvid3")
    val buvid3FromSpi = booleanPreferencesKey("buvid3_from_spi")
    val deviceCookies = stringPreferencesKey("device_cookies")
    val incognitoMode = booleanPreferencesKey("im")

    // ===== 网络 & API =====
    val apiType = intPreferencesKey("api_type")
    val crashReportEnabled = booleanPreferencesKey("crash_report_enabled")
    val widevineProvisioning = stringPreferencesKey("widevine_provisioning")
    val lastWidevineProvision = stringPreferencesKey("last_widevine_provision")
    val autoSelectCdn = booleanPreferencesKey("auto_select_cdn")

    // ===== 播放器 - 视频 =====
    val defaultQuality = intPreferencesKey("dq")
    val defaultVideoCodec = intPreferencesKey("dvc")

    /** 排除已知实际帧率大于 60fps 的视频流。 */
    val filterAbove60Fps = booleanPreferencesKey("filter_above_60_fps")

    /** 排除已知实际帧率大于 30fps 的视频流。 */
    val filterAbove30Fps = booleanPreferencesKey("filter_above_30_fps")
    val enableSoftwareVideoDecoder = booleanPreferencesKey("enable_software_video_decoder")
    val actionAfterPlay = intPreferencesKey("action_after_play")

    /** 自动连播同视频分 P、番剧及课程分集。 */
    val continuousEpisodes = booleanPreferencesKey("continuous_episodes")

    /** 自动连播 UGC 合集下一个不同 AV 条目。 */
    val continuousCollections = booleanPreferencesKey("continuous_collections")

    /** 自动连播当前 UGC 视频的真实相关推荐。 */
    val continuousRecommendations = booleanPreferencesKey("continuous_recommendations")
    val playerCustomShortcuts = stringPreferencesKey("player_custom_shortcuts")

    // ===== 播放器 - 音频 =====
    val defaultAudio = intPreferencesKey("da")
    val enableFfmpegAudioRenderer = booleanPreferencesKey("enable_ffmpeg_audio_renderer")

    // ===== 播放器 - 弹幕 =====
    val defaultDanmakuEnabled = booleanPreferencesKey("danmaku_enabled")
    val defaultDanmakuTypes = stringPreferencesKey("ddts")
    val defaultDanmakuScale = floatPreferencesKey("dds2")
    val defaultDanmakuOpacity = floatPreferencesKey("ddo")
    val defaultDanmakuSpeedFactor = floatPreferencesKey("ddsf")
    val defaultDanmakuArea = floatPreferencesKey("dda")
    val defaultDanmakuMask = booleanPreferencesKey("prefer_enable_webmark")
    val defaultDanmakuBold = booleanPreferencesKey("danmaku_bold")
    val defaultDanmakuAllowOverlap = booleanPreferencesKey("danmaku_allow_overlap")

    // ===== 播放器 - 字幕 =====

    /** 新视频自动选择字幕的真实持久键。 */
    val autoLoadSubtitles = booleanPreferencesKey("auto_load_subtitles")

    /** 自动选择允许 AI 回退的真实持久键。 */
    val autoLoadAiSubtitles = booleanPreferencesKey("auto_load_ai_subtitles")

    /** 播放器与全局预览共用字幕粗体的真实持久键。 */
    val defaultSubtitleBold = booleanPreferencesKey("subtitle_bold")

    /** 稳定字符串编码的字幕样式。 */
    val defaultSubtitleStyle = stringPreferencesKey("subtitle_style")
    val defaultSubtitleFontSize = intPreferencesKey("dsfs")
    val defaultSubtitleBackgroundOpacity = floatPreferencesKey("dsbo")
    val defaultSubtitleBottomPadding = intPreferencesKey("dsbp")

    // ===== 播放器 - 界面 =====
    val defaultPlaySpeed = intPreferencesKey("dps")
    val commonPlaySpeeds = stringPreferencesKey("common_play_speeds")
    val rememberPlaySpeed = booleanPreferencesKey("remember_play_speed")
    val lastPlaySpeed = floatPreferencesKey("last_play_speed")
    val showVideoInfo = booleanPreferencesKey("show_video_info")
    val showPersistentSeek = booleanPreferencesKey("show_persistent_seek")
    val showPlayerDebugInfo = booleanPreferencesKey("show_player_debug_info")

    // ===== 应用界面 =====
    val density = floatPreferencesKey("density")

    /** 全局顶部 / 侧边导航位置。 */
    val navigationStyle = intPreferencesKey("navigation_style")

    /** 全局导航项图标；账号 / 设置操作图标不受影响。 */
    val showTabIcons = booleanPreferencesKey("show_tab_icons")

    /** 降低页面转场、导航与卡片缩放等界面运动。 */
    val reduceMotion = booleanPreferencesKey("reduce_motion")

    /** 十五个全局入口的显示与组内排序，独立于旧首页和个人页置顶键。 */
    val tabConfiguration = stringPreferencesKey("tab_configuration")

    val homeLeftNavItem = intPreferencesKey("home_left_nav")
    val firstHomeTopNavItem = intPreferencesKey("first_home_top_nav")
    val firstPersonalTopNavItem = intPreferencesKey("first_personal_top_nav")
    val showHotword = booleanPreferencesKey("shw")
    val themeMode = intPreferencesKey("theme_mode")

    // ===== 存储设置 =====
    val cacheThreshold = intPreferencesKey("cache_threshold")
    val cacheAutoClean = booleanPreferencesKey("cache_auto_clean")

    /** 首页自动检查稳定版及最近一次成功检查的时间。 */
    val autoCheckUpdate = booleanPreferencesKey("auto_check_update")
    val lastUpdateCheck = longPreferencesKey("last_update_check")
}
