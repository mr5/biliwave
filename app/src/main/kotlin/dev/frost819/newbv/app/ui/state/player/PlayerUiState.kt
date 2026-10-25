package dev.frost819.newbv.app.ui.state.player

import dev.frost819.newbv.app.entity.player.VideoAspectRatio
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.state.VideoInteractionProgress
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.biliapi.entity.danmaku.DanmakuMask
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.entity.video.VideoShot
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import dev.frost819.newbv.danmaku.config.DanmakuState
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.SubtitleStyle
import dev.frost819.newbv.data.datastore.VideoCodec

/**
 * 播放器主 UI 状态（低频更新）。
 *
 * 仅在播放状态发生实质性变化时更新，不包含高频的进度信息。
 * 高频进度信息使用独立的 [SeekerState]。
 *
 * @see SeekerState
 * @see PlayerState
 */
data class PlayerUiState(
    /** 当前互动请求；仅在 aid 与页面一致时显示进度。 */
    val pendingInteraction: VideoInteractionProgress? = null,
    /** 当前账号可选收藏夹。 */
    val favoriteFolders: List<FavoriteFolderMetadata> = emptyList(),
    /** 服务端已确认的归属，不包含面板草稿。 */
    val videoFavoriteFolderIds: Set<Long> = emptySet(),
    /** 收藏夹加载状态。 */
    val favoriteFoldersLoading: Boolean = false,
    /** 收藏夹加载或提交失败原因。 */
    val favoriteFoldersError: String? = null,
    /** 提交成功或确认无修改时递增，供面板关闭。 */
    val favoriteSaveGeneration: Int = 0,
    // 视频信息
    val aid: Long = 0,
    val cid: Long = 0,
    val epid: Int? = null,
    val seasonId: Int = 0,
    val playbackSource: PlaybackSource = PlaybackSource.Ugc,
    val courseSeasonId: Long = 0L,
    val courseEpisodeId: Long = 0L,
    val authorMid: Long = 0,
    val authorName: String = "",
    val authorAvatar: String = "",
    val playCount: Int? = null,
    val commentCount: Int? = null,
    val publishTimeMillis: Long? = null,
    val title: String = "",
    val description: String = "",
    val cover: String = "",
    val durationMillis: Long = 0L,
    val onlineWatching: String = "",
    val videoHeight: Int = 0,
    val videoWidth: Int = 0,
    val videoPixelWidthHeightRatio: Float = 1f,
    val lastPlayed: Int = 0,
    val fromSeason: Boolean = false,
    val subType: Int = 0,
    // 播放状态
    val playerState: PlayerState = PlayerState.Ready,
    val isBuffering: Boolean = false,
    /** 当前视频的兼容合成输出；默认保留电视原生 SurfaceView 输出。 */
    val compatibleVideoOutput: Boolean = false,
    val videoShot: VideoShot? = null,
    val clock: Pair<Int, Int> = Pair(0, 0),
    /** 是否显示并持续采样播放器调试信息。 */
    val debugInfoEnabled: Boolean = false,
    // 提示
    val showSkipToNextEp: Boolean = false,
    /** 自动连播剩余秒数；0 表示倒计时已结束、正在解析下一条，null 表示没有连播任务。 */
    val playNextCountdownSeconds: Int? = null,
    val showBackToStart: Boolean = false,
    val showPreviewTip: Boolean = false,
    val shortcutTipText: String? = null,
    // 可用资源
    val availableQuality: Map<Int, String> = emptyMap(),
    val availableVideoCodec: List<VideoCodec> = emptyList(),
    val availableAudio: List<Audio> = emptyList(),
    // 当前选中状态
    val mediaProfileState: MediaProfileState = MediaProfileState(),
    val playSpeed: Float = 1f,
    val aspectRatio: VideoAspectRatio = VideoAspectRatio.Default,
    val isLooping: Boolean = false,
    // 弹幕
    val danmakuState: DanmakuState = DanmakuState(),
    val danmakuMask: DanmakuMask? = null,
    // 字幕
    val subtitleState: SubtitleState = SubtitleState(),
    val subtitleId: Long = -1L,
    val subtitleData: List<SubtitleItem> = emptyList(),
    val subtitleList: List<Subtitle> = emptyList(),
    // 列表
    val videoList: List<VideoListItem> = emptyList(),
    val relatedVideos: List<VideoCardData> = emptyList(),
) {
    /**
     * 是否为番剧（PGC）播放内容。
     *
     * 由 [epid] 推导：有有效 EP ID 即视为番剧。UI 层据此隐藏
     * “视频信息 / up主页 / 相关视频”等仅 UGC 适用的入口。
     * 与播放侧 [fromSeason]（走 PGC 播放接口/心跳）相互独立。
     */
    val isPgc: Boolean get() = !isCourse && (playbackSource == PlaybackSource.Pgc || (epid ?: 0) != 0)

    /** 课程使用独立的 EP ID 与取流 API，不属于番剧。 */
    val isCourse: Boolean get() = playbackSource == PlaybackSource.Course
}

/**
 * 播放器进度条状态（高频更新，100ms 间隔）。
 *
 * 与 [PlayerUiState] 分离，避免高频进度更新触发不必要的 UI 重组。
 *
 * @property totalDuration 视频总时长（毫秒）
 * @property currentTime 当前播放位置（毫秒）
 * @property bufferedPercentage 缓冲百分比（0-100）
 * @property debugInfo 调试信息字符串
 */
data class SeekerState(
    val totalDuration: Long = 0L,
    val currentTime: Long = 0L,
    val bufferedPercentage: Int = 0,
    val debugInfo: String = "",
)

/**
 * 媒体格式状态。
 *
 * @property qualityId 画质 ID（B 站 qn 参数）
 * @property videoCodec 视频编码
 * @property audio 音频配置
 */
data class MediaProfileState(
    val qualityId: Int = 80,
    val videoCodec: VideoCodec = VideoCodec.AVC,
    val audio: Audio = Audio.A192K,
)

/**
 * 字幕显示状态。
 *
 * @property fontSize 字体大小（sp）
 * @property opacity 背景不透明度（0-1）
 * @property bottomPadding 底部间距（dp）
 * @property bold 是否使用粗体字形。
 * @property style 填充背景或真实文字描边的渲染样式。
 */
data class SubtitleState(
    val fontSize: Int = 24,
    val opacity: Float = 0.4f,
    val bottomPadding: Int = 12,
    val bold: Boolean = false,
    val style: SubtitleStyle = SubtitleStyle.BlackWhite,
)

/**
 * 播放器状态枚举。
 */
sealed class PlayerState {
    /** 准备就绪。 */
    data object Ready : PlayerState()

    /** 正在播放。 */
    data object Playing : PlayerState()

    /** 已暂停。 */
    data object Paused : PlayerState()

    /** 播放结束。 */
    data object Ended : PlayerState()

    /** 发生错误。
     * @param message 错误信息
     */
    data class Error(
        val message: String,
    ) : PlayerState()
}

/** 取流与心跳所使用的内容命名空间。 */
enum class PlaybackSource {
    Ugc,
    Pgc,
    Course,
}
