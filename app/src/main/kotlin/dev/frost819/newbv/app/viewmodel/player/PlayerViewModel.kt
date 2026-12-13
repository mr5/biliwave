package dev.frost819.newbv.app.viewmodel.player

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.VideoInfoRepository
import dev.frost819.newbv.app.data.favoriteSelection
import dev.frost819.newbv.app.entity.player.VideoAspectRatio
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.action.player.MediaProfileSettingAction
import dev.frost819.newbv.app.ui.component.settings.displayName
import dev.frost819.newbv.app.ui.state.VideoInteractionAction
import dev.frost819.newbv.app.ui.state.VideoInteractionProgress
import dev.frost819.newbv.app.ui.state.player.MediaProfileState
import dev.frost819.newbv.app.ui.state.player.PlaybackSource
import dev.frost819.newbv.app.ui.state.player.PlayerState
import dev.frost819.newbv.app.ui.state.player.PlayerUiEffect
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.ui.state.player.SeekerState
import dev.frost819.newbv.app.util.FrameRateFilter
import dev.frost819.newbv.app.util.PlaybackCandidate
import dev.frost819.newbv.app.util.PlayerConstants
import dev.frost819.newbv.app.util.VideoCapabilityProvider
import dev.frost819.newbv.app.util.VideoDecodeProfile
import dev.frost819.newbv.app.util.collectCodecs
import dev.frost819.newbv.app.util.findTrack
import dev.frost819.newbv.app.util.orderQualities
import dev.frost819.newbv.app.util.parseFrameRate
import dev.frost819.newbv.app.util.pickDecodableProfile
import dev.frost819.newbv.app.util.trackMatchesCodec
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CoursePermissionException
import dev.frost819.newbv.biliapi.entity.course.isPlayable
import dev.frost819.newbv.biliapi.entity.video.HeartbeatVideoType
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.CoinRepository
import dev.frost819.newbv.biliapi.repositories.CourseRepository
import dev.frost819.newbv.biliapi.repositories.FavoriteRepository
import dev.frost819.newbv.biliapi.repositories.LikeRepository
import dev.frost819.newbv.biliapi.repositories.OneClickTripleActionRepository
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.PlaybackSpeeds
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.Resolution
import dev.frost819.newbv.data.datastore.VideoCodec
import dev.frost819.newbv.player.AbstractVideoPlayer
import dev.frost819.newbv.player.CdnSelector
import dev.frost819.newbv.player.VideoPlayerListener
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.WidevinePlaybackException
import dev.frost819.newbv.player.WidevineTracks
import dev.frost819.newbv.player.impl.exo.ExoPlayerFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import javax.inject.Inject
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

private const val CDN_RANK_TIMEOUT_MS = 2_500L
private const val PLAYER_ACTION_TIMEOUT_MS = 10_000L

/** 同时观看人数刷新间隔（cid 就绪后周期轮询）。 */
private const val ONLINE_WATCH_REFRESH_MS = 60_000L

/**
 * 播放器主 ViewModel。
 *
 * 管理视频播放器生命周期、URL 解析与播放、进度同步、心跳上报、
 * 播放结束动作、上下集切换。
 *
 * 不管理弹幕播放器（由 [DanmakuViewModel] 管理）和字幕（由 [SubtitleViewModel] 管理），
 * 但会通过 UI 层协调与它们同步。
 *
 * @param videoPlayRepository 播放数据仓库（URL、弹幕、字幕、蒙版、心跳、缩略图）
 * @param videoInfoRepository 视频信息共享仓库（分集列表、详情）
 * @param authRepository 鉴权仓库（会话凭证）
 * @param likeRepository 视频点赞仓库
 * @param coinRepository 视频投币仓库
 * @param favoriteRepository 视频收藏仓库
 * @param oneClickTripleActionRepository 一键三连仓库
 * @param exoPlayerFactory ExoPlayer 工厂
 * @param videoCapabilityProvider 设备视频解码能力查询器（选流时过滤超能力组合）
 * @param cdnSelector CDN 测速选择器（开启自动选源时用于排序候选地址）
 */
@HiltViewModel
class PlayerViewModel
    @Inject
    constructor(
        private val videoPlayRepository: VideoPlayRepository,
        private val videoInfoRepository: VideoInfoRepository,
        private val authRepository: AuthRepository,
        private val exoPlayerFactory: ExoPlayerFactory,
        private val videoCapabilityProvider: VideoCapabilityProvider,
        private val likeRepository: LikeRepository,
        private val coinRepository: CoinRepository,
        private val favoriteRepository: FavoriteRepository,
        private val oneClickTripleActionRepository: OneClickTripleActionRepository,
        private val cdnSelector: CdnSelector,
        private val courseRepository: CourseRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("PlayerViewModel")

        /** 视频播放器实例，供 Compose `AndroidView` 绑定。 */
        var videoPlayer: AbstractVideoPlayer? by mutableStateOf(null)
            private set

        private val playback = PlaybackIntent()
        private var playData: PlayData? = null
        private var favoriteFoldersGeneration = 0
        private var favoriteFoldersAid: Long? = null
        private var favoriteOwner: Long? = null

        /** 区分最高策略的加载占位与本资源已解析的实际画质，重试不能用占位覆盖策略。 */
        private var hasResolvedQuality = false
        private var courseDetailCache: CourseDetail? = null
        private var loadedCourseEpisodeId: Long = 0L
        private var courseSwitchJob: Job? = null

        /** 手动重试的毫秒级续播位置；历史接口的 lastPlayed 仍以秒保存。 */
        private var retryPositionMs: Long? = null

        /** 新资源交给播放器前，播放器当前进度仍属于旧分 P，不得用于新资源重试。 */
        private var isResourceSwitchPending = false
        private var sessionSpeedInitialized = false

        /** 本次播放已尝试过的「画质|编码」组合，用于解码回退去重与终止。 */
        private val attemptedDecodeProfiles = mutableSetOf<String>()

        private var currentMedia: MediaUrls? = null

        /** 运行时 CDN 回退已尝试到的候选下标。 */
        private var cdnFallbackIndex = 0
        private var audioFallbackIndex = 0
        private var selectionJob: Job? = null

        private val finalReports = SupervisorJob()
        private val detachedWorkScope = CoroutineScope(finalReports + Dispatchers.IO)
        private var detailJob: Job? = null
        private var detailBvid = ""
        private var allowHistoryResume = true

        private val _uiState = MutableStateFlow(PlayerUiState(debugInfoEnabled = Prefs.showPlayerDebugInfo))
        val uiState = _uiState.asStateFlow()

        private val _seekerState = MutableStateFlow(SeekerState())
        val seekerState = _seekerState.asStateFlow()

        /** 当前视频共享状态（交互 + 历史）。 */
        val videoSharedState = videoInfoRepository.videoSharedState

        private val _uiEffect = MutableSharedFlow<PlayerUiEffect>()
        val uiEffect = _uiEffect.asSharedFlow()

        /**
         * 切换视频时发出的事件流。
         *
         * UI 层（[VideoPlayerScreen]）收集此流，在切换视频时协调
         * [DanmakuViewModel] 和 [SubtitleViewModel] 的重载。
         */
        private val _videoSwitchEvent = MutableSharedFlow<VideoSwitchEvent>(extraBufferCapacity = 1)
        val videoSwitchEvent = _videoSwitchEvent.asSharedFlow()

        private var seekerUpdateJob: Job? = null
        private var debugInfoUpdateJob: Job? = null
        private var clockUpdateJob: Job? = null
        private var heartbeatJob: Job? = null
        private var loadVideoJob: Job? = null
        private var backToStartCountdownJob: Job? = null
        private var playNextCountdownJob: Job? = null
        private var automaticPlaybackGeneration = 0L
        private var automaticFinishJob: Job? = null
        private var shortcutTipJob: Job? = null
        private var previewTipCountdownJob: Job? = null
        private var onlineWatchJob: Job? = null

        /**
         * 切换视频事件。
         *
         * @param aid 新视频 AV 号
         * @param cid 新视频 CID
         */
        data class VideoSwitchEvent(
            val aid: Long,
            val cid: Long,
        )

        private val videoPlayerListener =
            object : VideoPlayerListener {
                override fun onError(error: Exception) {
                    logger.info { "onError: $error" }
                    // 自动选源模式下，优先尝试切换到下一个候选 CDN，避免单个节点故障导致播放中断
                    if (error !is WidevinePlaybackException && Prefs.autoSelectCdn && tryNextCdnFallback(error)) return
                    _uiState.update {
                        it.copy(
                            playerState = PlayerState.Error(error.message ?: "Unknown error"),
                            isBuffering = false,
                        )
                    }
                }

                override fun onVideoDecodeUnsupported() {
                    logger.info {
                        "onVideoDecodeUnsupported: qn=${_uiState.value.mediaProfileState.qualityId}, " +
                            "codec=${_uiState.value.mediaProfileState.videoCodec}"
                    }
                    cancelSelection()
                    selectionJob = viewModelScope.launch { handleDecodeUnsupported() }
                }

                override fun onVideoSizeChanged(
                    width: Int,
                    height: Int,
                    pixelWidthHeightRatio: Float,
                ) {
                    if (width <= 0 || height <= 0) return
                    _uiState.update {
                        it.copy(
                            videoWidth = width,
                            videoHeight = height,
                            videoPixelWidthHeightRatio =
                                pixelWidthHeightRatio.takeIf { ratio -> ratio.isFinite() && ratio > 0f } ?: 1f,
                        )
                    }
                }

                override fun onReady() {
                    logger.info { "onReady" }
                    _uiState.update {
                        val state = if (videoPlayer?.playWhenReady == true) PlayerState.Ready else PlayerState.Paused
                        it.copy(playerState = state, isBuffering = false)
                    }
                    updatePlaySpeed(forceUpdate = true)
                    startSeekerUpdater()
                    startDebugInfoUpdater()
                }

                override fun onPlay() {
                    logger.info { "onPlay" }
                    allowHistoryResume = false
                    _uiState.update { it.copy(playerState = PlayerState.Playing, isBuffering = false) }
                    if (_uiState.value.lastPlayed > 0 || retryPositionMs != null) {
                        seekToLastPlayed()
                        _uiState.update { it.copy(lastPlayed = 0) }
                    }
                }

                override fun onPause() {
                    logger.info { "onPause" }
                    _uiState.update { it.copy(playerState = PlayerState.Paused, isBuffering = false) }
                }

                override fun onBuffering() {
                    logger.info { "onBuffering" }
                    _uiState.update { it.copy(isBuffering = true) }
                }

                override fun onEnd() {
                    logger.info { "onEnd" }
                    stopSeekerUpdater()
                    stopDebugInfoUpdater()
                    _uiState.update { it.copy(playerState = PlayerState.Ended) }
                    viewModelScope.launch { _uiEffect.emit(PlayerUiEffect.PlayEnded) }
                }

                override fun onSeekBack(seekBackIncrementMs: Long) {}

                override fun onSeekForward(seekForwardIncrementMs: Long) {}
            }

        /**
         * 初始化播放器状态。
         *
         * @param aid 视频 AV 号
         * @param cid 视频 CID
         * @param epid 番剧分集 ID（UGC 为 null）
         * @param title 视频标题
         * @param lastPlayed 上次播放位置（秒）
         * @param authorMid UP 主 mid
         * @param authorName UP 主名称
         */
        fun init(
            aid: Long,
            cid: Long,
            epid: Int?,
            title: String,
            lastPlayed: Int,
            authorMid: Long = 0,
            authorName: String,
            courseSeasonId: Long = 0L,
            courseEpisodeId: Long = 0L,
            cover: String = "",
        ) {
            invalidateAutomaticPlayback()
            favoriteFoldersGeneration++
            favoriteFoldersAid = null
            courseSwitchJob?.cancel()
            cancelSelection()
            detailJob?.cancel()
            allowHistoryResume = true
            detailBvid = ""
            courseDetailCache = null
            loadedCourseEpisodeId = 0L
            retryPositionMs = null
            hasResolvedQuality = false
            if (courseSeasonId > 0L || courseEpisodeId > 0L) {
                videoInfoRepository.updateCourseVideoList(emptyList())
            } else if (videoInfoRepository.videoList.value.any { it.courseSeasonId > 0L }) {
                videoInfoRepository.updateVideoList(emptyList())
            }
            val episode =
                epid?.takeIf { it > 0 }?.let { id ->
                    videoInfoRepository.videoList.value.firstOrNull { it.epid == id && it.aid == aid && it.cid == cid }
                }
            isResourceSwitchPending = videoPlayer != null
            stopDebugInfoUpdater()
            _seekerState.update { it.copy(debugInfo = "") }
            _uiState.update {
                it.copy(
                    aid = aid,
                    favoriteFolders = emptyList(),
                    videoFavoriteFolderIds = emptySet(),
                    favoriteFoldersLoading = false,
                    favoriteFoldersError = null,
                    cid = cid,
                    epid = epid?.takeIf { it > 0 },
                    seasonId = episode?.seasonId ?: 0,
                    playbackSource =
                        when {
                            courseSeasonId > 0L || courseEpisodeId > 0L -> PlaybackSource.Course
                            (epid ?: 0) > 0 -> PlaybackSource.Pgc
                            else -> PlaybackSource.Ugc
                        },
                    courseSeasonId = courseSeasonId,
                    courseEpisodeId = courseEpisodeId,
                    description = "",
                    cover = cover,
                    durationMillis = 0L,
                    videoHeight = 0,
                    videoWidth = 0,
                    videoPixelWidthHeightRatio = 1f,
                    compatibleVideoOutput = false,
                    title = title,
                    lastPlayed = lastPlayed,
                    subType = episode?.pgcSubType ?: 0,
                    authorMid = authorMid,
                    authorName = authorName,
                    authorAvatar = "",
                    playCount = null,
                    commentCount = null,
                    publishTimeMillis = null,
                    debugInfoEnabled = Prefs.showPlayerDebugInfo,
                    // 按用户偏好重置媒体格式，避免沿用上一个视频的画质/编码
                    mediaProfileState =
                        MediaProfileState(
                            qualityId = initialQualityId(),
                            videoCodec = Prefs.defaultVideoCodec,
                            audio = Prefs.defaultAudio,
                        ),
                )
            }

            startClockUpdater()
            // 同时观看人数观察者：监听 cid 变化即时拉取，就绪后周期刷新
            startOnlineWatchingObserver()
        }

        /**
         * 加载视频详情（相关视频、历史进度等）。
         *
         * 视频列表由详情页在导航前通过 [VideoInfoRepository] 填充。
         * 若播放器直接打开（无详情页上下文），列表为空，仅加载详情用于相关视频和历史。
         *
         * 分 P 目标解析（与原版 BV 直进逻辑一致）：
         * - 进入时已指定分 P（cid != 0）→ 严格保留，避免把其它分 P 的进度套到所选分 P；
         * - 未指定分 P（cid == 0，如首页/推荐封面直进）→ 采用历史分 P，无历史时回退默认第一个分 P。
         * 当最终目标正是历史分 P 时才应用断点进度（[PlayerUiState.lastPlayed]）。
         *
         * @param aid 视频 AV 号
         * @param bvid 视频 BV 号（可选）
         */
        suspend fun loadVideoDetail(
            aid: Long,
            bvid: String = "",
        ): Boolean {
            val request = _uiState.value
            if (request.aid != aid || request.isCourse) return false
            detailBvid = bvid
            val failure =
                try {
                    videoInfoRepository.loadVideoDetail(aid, getApiType(), bvid)
                    null
                } catch (error: TimeoutCancellationException) {
                    error
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    error
                }
            currentCoroutineContext().ensureActive()
            if (failure != null) {
                if (_uiState.value.aid != aid || _uiState.value.isCourse) return false
                if (_uiState.value.cid > 0L) return true
                failPlayback(failure.message ?: "加载视频详情失败")
                return false
            }
            val detail = videoInfoRepository.videoDetail.value?.takeIf { it.aid == aid }
            // 仅采纳属于当前视频的历史，避免误用其它 aid 的进度
            val matched = videoInfoRepository.videoSharedState.value?.takeIf { it.aid == aid }
            val historyCid = matched?.lastPlayedCid ?: 0L
            val historyTime = matched?.lastPlayedTime ?: 0
            val resume = allowHistoryResume && historyTime > 0

            _uiState.update { state ->
                if (state.aid != aid || state.isCourse) return@update state
                val targetCid =
                    when {
                        // 已指定分 P：保留（点击指定分 P 进入时必须播放所选分 P）
                        state.cid > 0L -> state.cid
                        // 未指定且存在历史：恢复到上次看的分 P
                        historyCid > 0L -> historyCid
                        // 无历史：使用详情默认（第一个）分 P
                        else -> detail?.cid ?: state.cid
                    }
                state.copy(
                    cid = targetCid,
                    // 仅当目标就是历史分 P（且未看完）时才应用断点进度
                    lastPlayed =
                        if (resume && state.cid == request.cid && targetCid == historyCid) {
                            historyTime
                        } else {
                            state.lastPlayed
                        },
                    authorMid = detail?.author?.mid ?: state.authorMid,
                    authorName = detail?.author?.name ?: state.authorName,
                    authorAvatar = detail?.author?.face ?: state.authorAvatar,
                    playCount = detail?.stat?.view ?: state.playCount,
                    commentCount = detail?.stat?.reply ?: state.commentCount,
                    publishTimeMillis = detail?.publishDate?.time ?: state.publishTimeMillis,
                    description = detail?.description ?: state.description,
                    cover = detail?.cover ?: state.cover,
                    durationMillis =
                        detail
                            ?.pages
                            ?.firstOrNull { it.cid == targetCid }
                            ?.duration
                            ?.toLong()
                            ?.times(1_000L) ?: state.durationMillis,
                )
            }
            val current = _uiState.value
            if (current.aid != aid || current.isCourse) return false
            if (request.cid > 0L && current.cid != request.cid) return false
            if (current.cid > 0L) return true
            failPlayback("视频详情未提供可播放的分 P，请重试")
            return false
        }

        private fun resolveMissingPart() {
            val state = _uiState.value
            if (state.aid <= 0L || state.isCourse || detailJob?.isActive == true) return
            _uiState.update { it.copy(playerState = PlayerState.Ready, isBuffering = true) }
            detailJob =
                viewModelScope.launch {
                    if (!loadVideoDetail(state.aid, detailBvid)) return@launch
                    val resolved = _uiState.value
                    _videoSwitchEvent.emit(VideoSwitchEvent(resolved.aid, resolved.cid))
                    loadVideoWithResources()
                }
        }

        /**
         * 加载课程真实目录和权限，保持课程 EP 与番剧 ID 空间隔离。
         *
         * 当前分集不属于该课程、已锁定或数据与路由不匹配时，保留明确错误供重试。
         * 课程学习进度只应用于匹配的分集；手动重试不会再次覆盖当前播放进度。
         */
        suspend fun loadCourseDetail(): Boolean {
            val request = _uiState.value
            if (!request.isCourse) return false
            if (hasLoadedCourse(request)) return true
            return try {
                val detail =
                    courseDetailCache?.takeIf { it.seasonId == request.courseSeasonId }
                        ?: withTimeout(30_000L) { courseRepository.getCourseDetail(request.courseSeasonId) }
                currentCoroutineContext().ensureActive()
                val episode =
                    detail.episodes.firstOrNull { it.id == request.courseEpisodeId }
                        ?: throw IllegalStateException("课程中找不到当前分集")
                if (!episode.isPlayable) throw CoursePermissionException("当前账号不可观看此课程分集")
                check(episode.aid == request.aid && episode.cid == request.cid) { "课程播放参数与目录不匹配" }
                val current = _uiState.value
                if (!current.matchesCourseRequest(request)) return false
                courseDetailCache = detail
                loadedCourseEpisodeId = request.courseEpisodeId
                videoInfoRepository.updateCourseVideoList(
                    detail.episodes.filter { it.isPlayable }.map {
                        VideoListItem(
                            aid = it.aid,
                            cid = it.cid,
                            title = it.title,
                            courseSeasonId = detail.seasonId,
                            courseEpisodeId = it.id,
                            cover = it.cover.ifBlank { detail.cover },
                        )
                    },
                )
                val progress = courseRepository.localProgress.value[detail.seasonId] ?: detail.userStatus.progress
                val resumeTime = if (progress?.episodeId == episode.id) progress.time else episode.watchedHistory
                _uiState.update {
                    if (!it.matchesCourseRequest(request)) return@update it
                    it.copy(
                        title = episode.title,
                        description = detail.subtitle,
                        cover = detail.cover,
                        durationMillis = episode.duration.toLong() * 1_000L,
                        authorMid = detail.author.mid,
                        authorName = detail.author.uname,
                        authorAvatar = detail.author.avatar,
                        playCount = detail.stat.play,
                        commentCount = null,
                        publishTimeMillis = episode.releaseDate.takeIf { time -> time > 0L }?.times(1_000L),
                        lastPlayed = if (retryPositionMs != null) it.lastPlayed else resumeTime.coerceAtLeast(0),
                    )
                }
                true
            } catch (error: TimeoutCancellationException) {
                reportCourseFailure(request, error)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportCourseFailure(request, error)
            }
        }

        private fun hasLoadedCourse(request: PlayerUiState): Boolean {
            val detail = courseDetailCache ?: return false
            if (loadedCourseEpisodeId != request.courseEpisodeId || detail.seasonId != request.courseSeasonId) {
                return false
            }
            return detail.episodes.any {
                it.id == request.courseEpisodeId && it.aid == request.aid && it.cid == request.cid
            }
        }

        private fun PlayerUiState.matchesCourseRequest(request: PlayerUiState): Boolean =
            isCourse && request.isCourse && courseIdentity() == request.courseIdentity()

        private fun PlayerUiState.courseIdentity(): CoursePlaybackIdentity =
            CoursePlaybackIdentity(courseSeasonId, courseEpisodeId, aid, cid)

        private data class CoursePlaybackIdentity(
            val seasonId: Long,
            val episodeId: Long,
            val aid: Long,
            val cid: Long,
        )

        private fun reportCourseFailure(
            request: PlayerUiState,
            error: Exception,
        ): Boolean {
            _uiState.update {
                if (!it.matchesCourseRequest(request)) return@update it
                it.copy(playerState = PlayerState.Error(error.message ?: "课程加载失败"), isBuffering = false)
            }
            return false
        }

        /**
         * 启动同时观看人数观察者（[init] 时启动，随播放器会话存续）。
         *
         * 响应式监听 uiState 的 cid 变化：cid 就绪（直进时详情返回、
         * init 携带有效 cid、播放器内切集）时立即拉取，之后按
         * [ONLINE_WATCH_REFRESH_MS] 周期刷新。
         * [collectLatest] 保证切集瞬间取消旧 cid 的在途请求与等待。
         * 每轮循环读取实时 uiState，防御 cid 中途失效的边界情况。
         * 请求失败静默忽略（保留现有文案），绝不影响播放（参考 blbl 降级策略）。
         */
        private fun startOnlineWatchingObserver() {
            onlineWatchJob?.cancel()
            onlineWatchJob =
                viewModelScope.launch {
                    _uiState
                        .map { it.cid }
                        .filter { it > 0L }
                        .distinctUntilChanged()
                        .collectLatest {
                            while (isActive) {
                                val state = _uiState.value
                                if (!state.isCourse && state.cid > 0L && state.aid > 0L) {
                                    fetchOnlineWatching(state)
                                }
                                delay(ONLINE_WATCH_REFRESH_MS)
                            }
                        }
                }
        }

        /**
         * 拉取一次同时观看人数并更新 uiState。
         *
         * @param state 当前 UI 状态（提供 aid/cid）
         */
        private suspend fun fetchOnlineWatching(state: PlayerUiState) {
            runCatching {
                withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                    videoInfoRepository.getOnlineWatchingText(
                        aid = state.aid,
                        cid = state.cid,
                        preferApiType = getApiType(),
                    )
                }
            }.onSuccess { text ->
                if (text != null) _uiState.update { it.copy(onlineWatching = text) }
            }.onFailure { error ->
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                logger.error(error) { "Failed to fetch online watching count" }
            }
        }

        /** 停止同时观看人数观察者。 */
        private fun stopOnlineWatchingPolling() {
            onlineWatchJob?.cancel()
            onlineWatchJob = null
        }

        /**
         * 初始化视频播放器实例。
         *
         * 根据 Prefs 中的 API 类型设置 User-Agent 和 Referer，
         * 创建 ExoPlayer 并绑定事件监听器。
         */
        fun initVideoPlayer(context: Context) {
            val apiType = Prefs.apiType
            val options =
                VideoPlayerOptions(
                    userAgent =
                        PlayerConstants.getUserAgent(
                            if (apiType == DataApiType.App) ApiType.App else ApiType.Web,
                        ),
                    referer =
                        PlayerConstants.getReferer(
                            if (apiType == DataApiType.App) ApiType.App else ApiType.Web,
                        ),
                    enableFfmpegAudioRenderer = Prefs.enableFfmpegAudioRenderer,
                    enableSoftwareVideoDecoder = Prefs.enableSoftwareVideoDecoder,
                )

            val newPlayer = exoPlayerFactory.create(context.applicationContext, options)
            newPlayer.setPlayerEventListener(videoPlayerListener)
            videoPlayer = newPlayer

            val initialSpeed =
                if (sessionSpeedInitialized) {
                    _uiState.value.playSpeed
                } else if (Prefs.rememberPlaySpeed) {
                    PlaybackSpeeds.validLastSpeed(Prefs.lastPlaySpeed)
                } else {
                    Prefs.defaultPlaySpeed.speed
                }
            sessionSpeedInitialized = true
            _uiState.update { it.copy(playSpeed = initialSpeed) }
            newPlayer.speed = initialSpeed
        }

        /** 释放播放器资源，同步进度到 B 站。 */
        fun detachPlayer() {
            invalidateAutomaticPlayback()
            cancelSelection()
            courseSwitchJob?.cancel()
            detailJob?.cancel()
            syncProgress(scope = detachedWorkScope, isDetaching = true)
            videoPlayer?.release()
            videoPlayer = null
            stopSeekerUpdater()
            stopDebugInfoUpdater()
            stopOnlineWatchingPolling()
            clockUpdateJob?.cancel()
        }

        /** 播放/暂停切换。 */
        fun togglePlayPause() {
            invalidateAutomaticPlayback()
            videoPlayer?.let(playback::toggle)
        }

        fun onBackground() = playback.onBackground(videoPlayer)

        fun onForeground() = playback.onForeground(videoPlayer)

        /** 暂停视频，不改变其它播放器设置。 */
        fun pausePlayback() {
            invalidateAutomaticPlayback()
            playback.pause(videoPlayer)
        }

        /** 恢复视频播放。 */
        fun resumePlayback() {
            invalidateAutomaticPlayback()
            playback.play(videoPlayer)
        }

        /** 更新当前会话输出；关闭兼容时暂停并恢复到设备支持的轨道，保持当前位置。 */
        fun setCompatibleVideoOutput(enabled: Boolean) {
            if (_uiState.value.compatibleVideoOutput == enabled) return
            // 关闭兼容输出前停止手动放行的高档流，再按设备能力重新选流，避免继续送往 SurfaceView。
            if (!enabled) {
                videoPlayer?.let { player ->
                    retryPositionMs = player.currentPosition.coerceAtLeast(0L)
                    player.pause()
                }
            }
            _uiState.update { it.copy(compatibleVideoOutput = enabled) }
            if (!enabled) retryPlayback()
        }

        /** 持久化调试信息开关，并立即启动或停止采样；关闭时清除屏幕上的旧信息。 */
        fun setDebugInfoEnabled(enabled: Boolean) {
            Prefs.showPlayerDebugInfo = enabled
            _uiState.update { it.copy(debugInfoEnabled = enabled) }
            if (enabled) {
                startDebugInfoUpdater()
            } else {
                stopDebugInfoUpdater()
                _seekerState.update { it.copy(debugInfo = "") }
            }
        }

        private fun refreshInteractionStatistics(aid: Long) {
            viewModelScope.launch { videoInfoRepository.refreshVideoStatistics(aid) }
        }

        // 同一视频的互动串行处理；在启动协程前锁定，连按不能重复投币或覆盖结果。
        private fun launchInteraction(
            action: VideoInteractionAction,
            aid: Long,
            block: suspend () -> Unit,
        ) {
            if (_uiState.value.pendingInteraction?.aid == aid) return
            val progress = VideoInteractionProgress(aid, action)
            _uiState.update { it.copy(pendingInteraction = progress) }
            viewModelScope.launch {
                try {
                    block()
                } finally {
                    _uiState.update {
                        if (it.pendingInteraction === progress) it.copy(pendingInteraction = null) else it
                    }
                }
            }
        }

        /** 切换当前视频点赞状态，并同步详情页。 */
        fun toggleVideoLike() {
            if (_uiState.value.isCourse) return
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            val current =
                videoInfoRepository.videoSharedState.value
                    ?.takeIf { it.aid == aid }
                    ?.liked ?: false
            launchInteraction(VideoInteractionAction.Like, aid) {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        likeRepository.updateVideoLiked(aid = aid, like = !current, preferApiType = getApiType())
                    }
                }.onSuccess {
                    if (_uiState.value.aid != aid) return@launchInteraction
                    refreshInteractionStatistics(aid)
                    videoInfoRepository.updateVideoActionState(aid = aid, liked = !current)
                    _uiEffect.emit(PlayerUiEffect.ShowToast(if (!current) "已点赞" else "已取消点赞"))
                }.onFailure { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) throw error
                    if (_uiState.value.aid != aid) return@launchInteraction
                    logger.error(error) { "Failed to toggle video like: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("点赞失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 为当前视频投一枚硬币，并同步详情页。 */
        fun sendVideoCoin() {
            if (_uiState.value.isCourse) return
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            launchInteraction(VideoInteractionAction.Coin, aid) {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        coinRepository.sendVideoCoin(aid = aid, preferApiType = getApiType())
                    }
                }.onSuccess {
                    if (_uiState.value.aid != aid) return@launchInteraction
                    refreshInteractionStatistics(aid)
                    videoInfoRepository.updateVideoActionState(aid = aid, coined = true)
                    _uiEffect.emit(PlayerUiEffect.ShowToast("投币成功"))
                }.onFailure { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) throw error
                    if (_uiState.value.aid != aid) return@launchInteraction
                    logger.error(error) { "Failed to send video coin: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("投币失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 读取当前账号的全部收藏夹及当前视频归属，仅更新已确认状态。 */
        fun loadVideoFavoriteFolders() {
            if (_uiState.value.isCourse) return
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            if (_uiState.value.pendingInteraction?.aid == aid) return
            val generation = ++favoriteFoldersGeneration
            val owner = authRepository.mid
            favoriteFoldersAid = null
            _uiState.update {
                it.copy(
                    favoriteFolders = emptyList(),
                    videoFavoriteFolderIds = emptySet(),
                    favoriteFoldersLoading = true,
                    favoriteFoldersError = null,
                )
            }
            viewModelScope.launch {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        favoriteRepository.getAllFavoriteFolderMetadataList(
                            mid = owner ?: error("未登录"),
                            rid = aid,
                            preferApiType = getApiType(),
                        )
                    }
                }.onSuccess { folders ->
                    if (_uiState.value.aid != aid || generation != favoriteFoldersGeneration) return@launch
                    if (owner != authRepository.mid) {
                        _uiState.update { it.copy(favoriteFoldersLoading = false) }
                        return@launch
                    }
                    favoriteOwner = owner
                    favoriteFoldersAid = aid
                    _uiState.update {
                        it.copy(
                            favoriteFolders = folders,
                            videoFavoriteFolderIds =
                                folders
                                    .filter { folder ->
                                        folder.videoInThisFav
                                    }.map { folder -> folder.id }
                                    .toSet(),
                            favoriteFoldersLoading = false,
                        )
                    }
                }.onFailure { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) throw error
                    if (_uiState.value.aid != aid || generation != favoriteFoldersGeneration) return@launch
                    _uiState.update {
                        it.copy(
                            favoriteFoldersLoading = false,
                            favoriteFoldersError =
                                error.message ?: "加载收藏夹失败",
                        )
                    }
                }
            }
        }

        /** 按确认的收藏夹与初始归属之差提交；空列表移除全部收藏，失败保留已确认状态。 */
        fun updateVideoFavoriteFolders(folderIds: List<Long>) {
            val state = _uiState.value
            val aid = state.aid.takeIf { it > 0L } ?: return
            if (state.isCourse || favoriteFoldersAid != aid || state.favoriteFoldersLoading) return
            if (state.pendingInteraction?.aid == aid) return
            val generation = favoriteFoldersGeneration
            val owner = favoriteOwner ?: return
            if (owner != authRepository.mid) return
            val selection = favoriteSelection(state.favoriteFolders, state.videoFavoriteFolderIds, folderIds) ?: return
            val selected = selection.selected
            if (selection.unchanged) {
                _uiState.update { it.copy(favoriteSaveGeneration = it.favoriteSaveGeneration + 1) }
                return
            }
            _uiState.update { it.copy(favoriteFoldersError = null) }
            launchInteraction(VideoInteractionAction.Favorite, aid) {
                if (owner != authRepository.mid || generation != favoriteFoldersGeneration) return@launchInteraction
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        favoriteRepository.updateVideoToFavoriteFolder(
                            aid = aid,
                            addMediaIds = selection.added,
                            delMediaIds = selection.removed,
                            preferApiType = getApiType(),
                        )
                    }
                }.onSuccess {
                    if (owner != authRepository.mid) return@launchInteraction
                    if (_uiState.value.aid != aid || generation != favoriteFoldersGeneration) return@launchInteraction
                    _uiState.update {
                        it.copy(
                            videoFavoriteFolderIds = selected,
                            favoriteFolders = selection.applyTo(it.favoriteFolders),
                            favoriteSaveGeneration = it.favoriteSaveGeneration + 1,
                        )
                    }
                    refreshInteractionStatistics(aid)
                    videoInfoRepository.updateVideoActionState(aid = aid, favorited = selected.isNotEmpty())
                    _uiEffect.emit(PlayerUiEffect.ShowToast(if (selected.isNotEmpty()) "已收藏" else "已取消收藏"))
                }.onFailure { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) throw error
                    if (owner != authRepository.mid) return@launchInteraction
                    if (_uiState.value.aid != aid || generation != favoriteFoldersGeneration) return@launchInteraction
                    _uiEffect.emit(PlayerUiEffect.ShowToast("收藏失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 收藏当前视频到默认收藏夹，并同步详情页。 */
        fun toggleVideoFavorite() {
            if (_uiState.value.isCourse) return
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            val current =
                videoInfoRepository.videoSharedState.value
                    ?.takeIf { it.aid == aid }
                    ?.favorited ?: false
            launchInteraction(VideoInteractionAction.Favorite, aid) {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        val folders =
                            favoriteRepository.getAllFavoriteFolderMetadataList(
                                mid = authRepository.mid ?: error("未登录"),
                                rid = aid,
                                preferApiType = getApiType(),
                            )
                        val selected = folders.filter { it.videoInThisFav }.map { it.id }
                        val defaultFolder = folders.firstOrNull { it.title == "默认收藏夹" }?.id
                        if (current) {
                            favoriteRepository.updateVideoToFavoriteFolder(
                                aid = aid,
                                addMediaIds = emptyList(),
                                delMediaIds = selected,
                                preferApiType = getApiType(),
                            )
                        } else {
                            favoriteRepository.updateVideoToFavoriteFolder(
                                aid = aid,
                                addMediaIds = listOf(defaultFolder ?: error("未找到默认收藏夹")),
                                delMediaIds = emptyList(),
                                preferApiType = getApiType(),
                            )
                        }
                    }
                }.onSuccess {
                    if (_uiState.value.aid != aid) return@launchInteraction
                    refreshInteractionStatistics(aid)
                    videoInfoRepository.updateVideoActionState(aid = aid, favorited = !current)
                    _uiEffect.emit(PlayerUiEffect.ShowToast(if (!current) "已收藏" else "已取消收藏"))
                }.onFailure { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) throw error
                    if (_uiState.value.aid != aid) return@launchInteraction
                    logger.error(error) { "Failed to toggle video favorite: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("收藏失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 执行当前视频一键三连，并同步详情页。 */
        fun oneClickTripleAction() {
            if (_uiState.value.isCourse) return
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            val bvid = videoInfoRepository.videoDetail.value?.bvid
            launchInteraction(VideoInteractionAction.Triple, aid) {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        oneClickTripleActionRepository.sendVideoOneClickTripleAction(
                            aid = aid,
                            bvid = bvid,
                            preferApiType = getApiType(),
                        )
                    }
                }.onSuccess { result ->
                    if (_uiState.value.aid != aid) return@launchInteraction
                    refreshInteractionStatistics(aid)
                    if (result != null) {
                        videoInfoRepository.updateVideoActionState(
                            aid = aid,
                            liked = result.like,
                            coined = result.coin,
                            favorited = result.fav,
                        )
                    }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("一键三连"))
                }.onFailure { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) throw error
                    if (_uiState.value.aid != aid) return@launchInteraction
                    logger.error(error) { "Failed to send one-click triple action: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("一键三连失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 跳转到指定位置（毫秒）。 */
        fun seekToTime(time: Long) {
            invalidateAutomaticPlayback()
            allowHistoryResume = false
            retryPositionMs = null
            _uiState.update { it.copy(lastPlayed = 0) }
            videoPlayer?.seekTo(time)
            _seekerState.update { it.copy(currentTime = time) }
        }

        /** 回到开头。 */
        fun backToStart() {
            invalidateAutomaticPlayback()
            backToStartCountdownJob?.cancel()
            _uiState.update { it.copy(showBackToStart = false) }
            seekToTime(0)
        }

        /** 立即播放下一集。 */
        fun playNextNow() {
            invalidateAutomaticPlayback()
            val target = findNextPlayTarget()
            if (target != null) {
                playNextTarget(target)
            } else {
                showShortcutTip("没有下一集")
            }
        }

        /** 立即播放上一集。 */
        fun playPreviousNow() {
            invalidateAutomaticPlayback()
            val target = findPreviousPlayTarget()
            if (target != null) {
                playNextTarget(target)
            } else {
                showShortcutTip("没有上一集")
            }
        }

        /** 显示快捷键提示；新的提示会覆盖旧提示并重新计时。 */
        fun showShortcutTip(text: String) {
            shortcutTipJob?.cancel()
            _uiState.update { it.copy(shortcutTipText = text) }
            shortcutTipJob =
                viewModelScope.launch {
                    delay(PlayerConstants.PLAYER_TIP_DURATION_MS)
                    _uiState.update { it.copy(shortcutTipText = null) }
                }
        }

        /** 取消自动播放下一集。 */
        fun cancelPlayNext() {
            invalidateAutomaticPlayback()
        }

        /**
         * 播放结束后的统一入口。
         *
         * 循环模式回到开头，否则根据 [Prefs.actionAfterPlay] 决定后续动作。
         */
        fun onPlaybackEnded() {
            if (_uiState.value.isLooping) {
                backToStart()
            } else {
                checkAndPlayNext()
            }
        }

        /**
         * 播放结束后的检查逻辑。
         *
         * 根据 Prefs.actionAfterPlay 决定：暂停 / 播放下一集 / 退出 / 播放相关视频。
         */
        fun checkAndPlayNext() {
            invalidateAutomaticPlayback()
            when (Prefs.actionAfterPlay) {
                dev.frost819.newbv.data.datastore.ActionAfterPlay.Pause -> return
                dev.frost819.newbv.data.datastore.ActionAfterPlay.Exit -> {
                    finishAutomaticPlayback()
                    return
                }
                else -> Unit
            }
            val options = continuousPlaybackOptions()
            val sequence = findNextPlayTarget(automatic = true)?.takeIf { options.allows(it.kind) }
            val recommendation = currentRelatedCandidate()?.takeIf { options.recommendations }
            val preferRelated = Prefs.actionAfterPlay == dev.frost819.newbv.data.datastore.ActionAfterPlay.PlayRelated
            val candidate =
                if (preferRelated && recommendation != null) {
                    AutomaticCandidate.Related(recommendation)
                } else if (sequence != null) {
                    AutomaticCandidate.Sequence(sequence)
                } else {
                    recommendation?.let { AutomaticCandidate.Related(it) }
                }
            if (candidate != null) {
                startNextEpisodeCountdown(candidate)
            } else {
                finishAutomaticPlayback()
            }
        }

        /**
         * 切换播放视频。
         *
         * 同步旧视频进度，更新 UI 状态，重新加载资源。
         * 通过 [videoSwitchEvent] 通知 UI 层协调弹幕/字幕重载。
         */
        fun playNewVideo(newVideo: VideoListItem) {
            invalidateAutomaticPlayback()
            favoriteFoldersGeneration++
            favoriteFoldersAid = null
            videoPlayer?.pause()

            val state = _uiState.value
            val isCourse = newVideo.courseSeasonId > 0L || newVideo.courseEpisodeId > 0L
            val shouldUpdateDetail = state.aid != newVideo.aid || state.isCourse != isCourse
            courseSwitchJob?.cancel()
            cancelSelection()
            val shouldUpdateList =
                state.isCourse != isCourse ||
                    videoInfoRepository.videoList.value.none { it.aid == newVideo.aid }

            syncProgress(detachedWorkScope, isDetaching = true)
            allowHistoryResume = true
            if (shouldUpdateDetail) {
                detailJob?.cancel()
                detailBvid = ""
            }

            // 清空旧视频状态，防止新视频加载失败时残留旧数据
            playData = null
            hasResolvedQuality = false
            stopSeekerUpdater()
            stopDebugInfoUpdater()

            retryPositionMs = null
            isResourceSwitchPending = true
            _seekerState.update { SeekerState() }

            _uiState.update {
                it.copy(
                    aid = newVideo.aid,
                    favoriteFolders = emptyList(),
                    videoFavoriteFolderIds = emptySet(),
                    favoriteFoldersLoading = false,
                    favoriteFoldersError = null,
                    cid = newVideo.cid,
                    epid = newVideo.epid,
                    seasonId = newVideo.seasonId ?: 0,
                    subType = newVideo.pgcSubType,
                    title = newVideo.title,
                    playbackSource =
                        when {
                            isCourse -> PlaybackSource.Course
                            (newVideo.epid ?: 0) > 0 -> PlaybackSource.Pgc
                            else -> PlaybackSource.Ugc
                        },
                    courseSeasonId = newVideo.courseSeasonId,
                    courseEpisodeId = newVideo.courseEpisodeId,
                    description = if (shouldUpdateDetail) "" else it.description,
                    cover = if (shouldUpdateDetail) newVideo.cover else it.cover,
                    durationMillis = if (shouldUpdateDetail) 0L else it.durationMillis,
                    videoHeight = 0,
                    videoWidth = 0,
                    videoPixelWidthHeightRatio = 1f,
                    compatibleVideoOutput = false,
                    authorMid = if (shouldUpdateDetail) 0L else it.authorMid,
                    authorName = if (shouldUpdateDetail) "" else it.authorName,
                    authorAvatar = if (shouldUpdateDetail) "" else it.authorAvatar,
                    playCount = if (shouldUpdateDetail) null else it.playCount,
                    commentCount = if (shouldUpdateDetail) null else it.commentCount,
                    publishTimeMillis = if (shouldUpdateDetail) null else it.publishTimeMillis,
                    lastPlayed = 0,
                    isBuffering = true,
                    playerState = PlayerState.Ready,
                    videoShot = null,
                    danmakuMask = null,
                    subtitleList = emptyList(),
                    subtitleData = emptyList(),
                    subtitleId = -1L,
                    availableQuality = emptyMap(),
                    availableVideoCodec = emptyList(),
                    availableAudio = emptyList(),
                    onlineWatching = "",
                    showPreviewTip = false,
                    showSkipToNextEp = false,
                    playNextCountdownSeconds = null,
                    showBackToStart = false,
                    shortcutTipText = null,
                    mediaProfileState =
                        MediaProfileState(
                            qualityId = initialQualityId(),
                            videoCodec = Prefs.defaultVideoCodec,
                            audio = Prefs.defaultAudio,
                        ),
                )
            }
            resetDecodeFallbackState()

            if (!isCourse && newVideo.cid <= 0L) {
                detailJob?.cancel()
                if (shouldUpdateList) videoInfoRepository.updateVideoList(listOf(newVideo))
                resolveMissingPart()
                return
            }

            // 通知 UI 层重载弹幕/字幕（非阻塞，避免卡住 playNewVideo）
            viewModelScope.launch { _videoSwitchEvent.emit(VideoSwitchEvent(newVideo.aid, newVideo.cid)) }

            if (isCourse) {
                courseSwitchJob =
                    viewModelScope.launch {
                        if (loadCourseDetail()) loadVideoWithResources()
                    }
                return
            }

            if (shouldUpdateDetail) {
                detailJob = viewModelScope.launch { loadVideoDetail(newVideo.aid) }
            }
            if (shouldUpdateList) {
                videoInfoRepository.updateVideoList(listOf(newVideo))
            }

            loadVideoWithResources()
        }

        /** 发送心跳（进度上报）。 */
        fun trySendHeartbeat() {
            syncProgress(scope = viewModelScope, updateLocal = false)
        }

        /**
         * 重新解析并播放当前资源，保留分 P、当前媒体选择、倍速、弹幕状态和播放位置。
         *
         * 清除已耗尽的解码/CDN 回退候选，错误状态同样可以重试；资源加载失败时保留
         * 待续播位置供下一次重试。有效会话和播放器尚未就绪时忽略调用。
         */
        fun retryPlayback() {
            invalidateAutomaticPlayback()
            val player = videoPlayer ?: return
            val state = _uiState.value
            if (!state.isCourse && state.cid <= 0L) {
                resolveMissingPart()
                return
            }
            if (state.aid <= 0L && (state.epid ?: 0) <= 0) return
            val resumePosition =
                retryPositionMs
                    ?: state.lastPlayed
                        .takeIf { it > 0 }
                        ?.toLong()
                        ?.times(1_000L)
                    ?: player.currentPosition.takeIf { !isResourceSwitchPending && it > 0L }
                    ?: _seekerState.value.currentTime.coerceAtLeast(0L)
            courseSwitchJob?.cancel()
            cancelSelection()
            stopSeekerUpdater()
            stopDebugInfoUpdater()
            backToStartCountdownJob?.cancel()
            playNextCountdownJob?.cancel()
            previewTipCountdownJob?.cancel()
            player.pause()
            retryPositionMs = resumePosition.takeIf { it > 0L }
            playData = null
            resetDecodeFallbackState()
            _uiState.update {
                it.copy(
                    lastPlayed = (resumePosition / 1_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    playerState = PlayerState.Ready,
                    isBuffering = true,
                    showBackToStart = false,
                    showSkipToNextEp = false,
                    playNextCountdownSeconds = null,
                    showPreviewTip = false,
                )
            }
            // 最高模式首次取流失败时，1080P 只是加载占位；已有实际轨道时仍保留手选画质。
            val profile =
                state.mediaProfileState.takeUnless {
                    Prefs.defaultQuality == Resolution.HighestAvailable && !hasResolvedQuality
                }
            loadVideoWithResources(profile)
        }

        /**
         * 加载视频资源并开始播放。
         *
         * 并行加载：播放地址 + 弹幕 + 字幕 + 蒙版 + 缩略图 + 分 P。
         */
        fun loadVideoWithResources() = loadVideoWithResources(preferredProfile = null)

        private fun loadVideoWithResources(preferredProfile: MediaProfileState?) {
            val state = _uiState.value
            val aid = state.aid
            val cid = state.cid
            val epid = state.epid
            if (!state.isCourse && cid <= 0L) {
                resolveMissingPart()
                return
            }

            cancelSelection()
            loadVideoJob =
                viewModelScope.launch {
                    try {
                        if (state.isCourse && !loadCourseDetail()) return@launch
                        resolveUrlsAndPlay(aid, cid, epid ?: 0, preferredProfile)
                        launch(Dispatchers.IO) { updateVideoShot() }
                        if (!state.isCourse) launch(Dispatchers.IO) { updateVideoPages() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        logger.error(e) { "Loading video data error: $e" }
                        _uiState.update {
                            it.copy(
                                playerState = PlayerState.Error(e.message ?: "未知错误"),
                                isBuffering = false,
                            )
                        }
                    }
                }
        }

        /** 更新播放速度。 */
        fun updatePlaySpeed(
            speed: Float? = null,
            forceUpdate: Boolean = false,
        ) {
            val currentSpeed = _uiState.value.playSpeed
            val targetSpeed = speed ?: currentSpeed
            if (!PlaybackSpeeds.isValid(targetSpeed)) return
            if (speed != null) {
                Prefs.lastPlaySpeed = targetSpeed
                sessionSpeedInitialized = true
            }
            if (!forceUpdate && currentSpeed == targetSpeed) return
            _uiState.update { it.copy(playSpeed = targetSpeed) }
            videoPlayer?.speed = targetSpeed
        }

        /** 更新宽高比。 */
        fun updateVideoAspectRatio(ratio: VideoAspectRatio) {
            _uiState.update { it.copy(aspectRatio = ratio) }
        }

        /** 切换循环播放。 */
        fun toggleLoop() {
            invalidateAutomaticPlayback()
            _uiState.update { it.copy(isLooping = !it.isLooping) }
        }

        /**
         * 更新媒体格式（画质/编码/音轨）。
         *
         * 如果当前正在播放，会暂停、重新解析 URL、恢复进度后继续播放。
         */
        fun updateMediaProfile(action: MediaProfileSettingAction) {
            if (action is MediaProfileSettingAction.SetQuality && action.qualityId <= 0) return
            val old = _uiState.value.mediaProfileState
            val requested =
                when (action) {
                    is MediaProfileSettingAction.SetQuality -> old.copy(qualityId = action.qualityId)
                    is MediaProfileSettingAction.SetVideoCodec -> old.copy(videoCodec = action.codec)
                    is MediaProfileSettingAction.SetAudio -> old.copy(audio = action.audio)
                }
            val new =
                if (action is MediaProfileSettingAction.SetQuality &&
                    !(
                        _uiState.value.compatibleVideoOutput &&
                            trackFor(requested.qualityId, requested.videoCodec) != null
                    )
                ) {
                    // 画质选择可在同档改用可解码编码；不能把较低档候选冒充用户所选画质。
                    pickProfile(requested.qualityId, requested.videoCodec)
                        ?.takeIf { it.quality == requested.qualityId }
                        ?.let { requested.copy(videoCodec = it.codec) }
                        ?: requested
                } else {
                    requested
                }
            if (old == new) return
            if (action !is MediaProfileSettingAction.SetAudio) {
                val track = trackFor(new.qualityId, new.videoCodec)
                val supported =
                    track != null &&
                        (
                            _uiState.value.compatibleVideoOutput ||
                                videoCapabilityProvider.isDecodable(
                                    VideoDecodeProfile(
                                        codec = new.videoCodec,
                                        width = track.width,
                                        height = track.height,
                                        frameRate =
                                            parseFrameRate(
                                                track.frameRate,
                                            )?.toFloat()?.takeIf { it.isFinite() },
                                        codecs = track.codecs,
                                    ),
                                )
                        )
                if (!supported) {
                    viewModelScope.launch { _uiEffect.emit(PlayerUiEffect.ShowToast("设备不支持所选画质或编码")) }
                    return
                }
            }
            invalidateAutomaticPlayback()

            // 用户手动切换，重置回退状态，避免误判为「已尝试」
            resetDecodeFallbackState()

            // 同步刷新该画质下的可用编码列表（编码菜单随画质联动）
            _uiState.update {
                it.copy(
                    mediaProfileState = new,
                    availableVideoCodec = codecsFor(new.qualityId),
                )
            }

            videoPlayer?.let { player ->
                cancelSelection()
                selectionJob =
                    viewModelScope.launch {
                        player.pause()
                        val currentPosition = player.currentPosition
                        val mediaUrls = resolveMediaUrls(new.qualityId, new.videoCodec, new.audio)
                        if (mediaUrls != null) {
                            if (!mediaUrls.playOn(player)) return@launch
                            player.prepare()
                            if (currentPosition > 0 && !isResourceSwitchPending) player.seekTo(currentPosition)
                            isResourceSwitchPending = false
                            playback.startWhenReady(player)
                        }
                    }
            }
        }

        private fun cancelSelection() {
            selectionJob?.cancel()
            loadVideoJob?.cancel()
            currentMedia = null
            cdnFallbackIndex = 0
            audioFallbackIndex = 0
        }

        // ── 解码回退 ──────────────────────────────────────────────

        /** 清除解码回退状态（切集 / 手动切换媒体格式时调用）。 */
        private fun resetDecodeFallbackState() {
            attemptedDecodeProfiles.clear()
        }

        /**
         * 处理「当前编码本机解码不了」：按候选顺序回退到下一个未尝试的组合并重播。
         *
         * 每次回退 toast 提示用户；候选组合（画质 × 编码）被穷尽后上报播放错误。
         * 由于每个组合只会被尝试一次（[attemptedDecodeProfiles] 去重），
         * 而候选空间有限，循环必然终止，无需额外次数上限。
         */
        private suspend fun handleDecodeUnsupported() {
            val state = _uiState.value
            val current = state.mediaProfileState
            attemptedDecodeProfiles.add(profileKey(current.qualityId, current.videoCodec))

            val next = nextDecodeCandidate(current)
            if (next == null) {
                failPlayback("解码器不支持该视频")
                return
            }

            val qualityName = Resolution.fromCode(next.quality).displayName
            val codecName = next.codec.displayName
            _uiEffect.emit(PlayerUiEffect.ShowToast("当前编码不受支持，正在回退到 $qualityName · $codecName"))

            val urls = resolveMediaUrls(next.quality, next.codec, current.audio)
            val player =
                videoPlayer ?: run {
                    failPlayback("播放器未初始化")
                    return
                }
            if (urls == null) {
                failPlayback("视频源解析失败")
                return
            }

            val position = player.currentPosition
            _uiState.update {
                it.copy(
                    mediaProfileState =
                        it.mediaProfileState.copy(
                            qualityId = next.quality,
                            videoCodec = next.codec,
                        ),
                    availableVideoCodec = codecsFor(next.quality),
                    isBuffering = true,
                )
            }
            player.pause()
            if (!urls.playOn(player)) return
            player.prepare()
            if (position > 0) player.seekTo(position)
            playback.startWhenReady(player)
        }

        /**
         * 计算下一个可回退的「画质 + 编码」组合。
         *
         * 只返回本机判定可解码且未尝试过的组合；明确拒绝的轨道不参与自动回退。
         */
        private fun nextDecodeCandidate(current: MediaProfileState): PlaybackCandidate? {
            val data = playData ?: return null
            val qualities = orderQualities(data.dashVideos.map { it.quality }, Prefs.defaultQuality.code)
            val codecOrder =
                listOf(
                    Prefs.defaultVideoCodec,
                    VideoCodec.HEVC,
                    VideoCodec.AV1,
                    VideoCodec.AVC,
                    VideoCodec.DVH1,
                ).distinct()

            // 按画质序 × 编码序生成候选，排除当前项、已尝试项及本机明确不支持的项。
            fun filteredCandidates(): List<PlaybackCandidate> =
                qualities.flatMap { quality ->
                    val available = codecsFor(quality).toSet()
                    codecOrder
                        .filter { it in available }
                        .mapNotNull { codec ->
                            if (quality == current.qualityId && codec == current.videoCodec) return@mapNotNull null
                            if (profileKey(quality, codec) in attemptedDecodeProfiles) return@mapNotNull null
                            val track = trackFor(quality, codec) ?: return@mapNotNull null
                            val decodable =
                                videoCapabilityProvider.isDecodable(
                                    VideoDecodeProfile(
                                        codec = codec,
                                        width = track.width,
                                        height = track.height,
                                        frameRate =
                                            parseFrameRate(
                                                track.frameRate,
                                            )?.toFloat()?.takeIf { it.isFinite() },
                                        codecs = track.codecs,
                                    ),
                                )
                            if (!decodable) return@mapNotNull null
                            PlaybackCandidate(quality, codec)
                        }
                }

            return filteredCandidates().firstOrNull()
        }

        /** 置播放错误状态。 */
        private fun failPlayback(message: String) {
            _uiState.update {
                it.copy(
                    playerState = PlayerState.Error(message),
                    isBuffering = false,
                )
            }
        }

        /** 「画质|编码」组合键。 */
        private fun profileKey(
            quality: Int,
            codec: VideoCodec,
        ): String = "$quality|${codec.name}"

        // ── 私有方法 ──────────────────────────────────────────────

        private suspend fun resolveUrlsAndPlay(
            aid: Long,
            cid: Long,
            epid: Int = 0,
            preferredProfile: MediaProfileState? = null,
        ) {
            try {
                val mediaUrls = fetchMediaUrls(aid, cid, epid, preferredProfile)
                executePlayback(mediaUrls)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(e) { "Failed to load media: ${e.message}" }
                throw IllegalStateException(e.message, e)
            }
        }

        private suspend fun fetchMediaUrls(
            aid: Long,
            cid: Long,
            epid: Int,
            preferredProfile: MediaProfileState? = null,
        ): MediaUrls {
            val config = loadPlaybackConfig(aid, cid, epid, preferredProfile)
            return resolveMediaUrls(config.qn, config.codec, config.audio)
                ?: throw IllegalStateException("视频源解析失败")
        }

        private suspend fun loadPlaybackConfig(
            aid: Long,
            cid: Long,
            epid: Int = 0,
            preferredProfile: MediaProfileState? = null,
        ): PlaybackConfig {
            val apiType = getApiType()
            val frameRateFilter = FrameRateFilter(Prefs.filterAbove60Fps, Prefs.filterAbove30Fps)
            val originalData = withContext(Dispatchers.IO) { fetchPlayData(aid, cid, epid, apiType) }
            currentCoroutineContext().ensureActive()
            val playData = frameRateFilter.applyTo(originalData)
            // 菜单、默认选择、手切、解码回退与最终 URL 兜底共用已过滤数据，不能暗中绕过策略。
            this.playData = playData
            if (frameRateFilter.enabled && playData.dashVideos.isEmpty()) {
                _uiState.update {
                    it.copy(
                        availableQuality = emptyMap(),
                        availableVideoCodec = emptyList(),
                        availableAudio = emptyList(),
                    )
                }
                error(
                    if (originalData.dashVideos.isEmpty()) {
                        "当前资源没有可用视频流"
                    } else {
                        "帧率过滤后无可用视频流，请调整过滤设置后重试"
                    },
                )
            }

            val resolutionMap =
                playData.dashVideos.associate { video ->
                    video.quality to Resolution.fromCode(video.quality).name
                }

            val availableAudioList =
                buildList {
                    addAll(playData.dashAudios.map { Audio.fromCode(it.codecId) })
                    playData.dolby?.let { add(Audio.fromCode(it.codecId)) }
                    playData.flac?.let { add(Audio.fromCode(it.codecId)) }
                }.distinct()

            val requestedQualityId =
                calculateTargetQuality(
                    resolutionMap.keys,
                    preferredProfile?.qualityId ?: Prefs.defaultQuality.code,
                )
            val preferredCodec = preferredProfile?.videoCodec ?: Prefs.defaultVideoCodec
            // 能力感知选流：目标画质优先、逐档降级；同档按编码偏好，取第一个本机可解码的组合
            val candidate =
                pickProfile(requestedQualityId, preferredCodec)
                    ?: error("当前设备不支持可用的视频画质或编码")
            val targetQualityId = candidate.quality
            val availableCodecs = codecsFor(targetQualityId)
            val targetCodec = candidate.codec
            val targetAudio = calculateTargetAudio(availableAudioList, preferredProfile?.audio ?: Prefs.defaultAudio)

            hasResolvedQuality = resolutionMap.containsKey(targetQualityId)
            _uiState.update {
                it.copy(
                    availableQuality = resolutionMap,
                    availableVideoCodec = availableCodecs,
                    availableAudio = availableAudioList,
                    mediaProfileState =
                        it.mediaProfileState.copy(
                            qualityId = targetQualityId,
                            videoCodec = targetCodec,
                            audio = targetAudio,
                        ),
                )
            }

            if (playData.needPay) startShowPreviewTipCountdown()

            return PlaybackConfig(qn = targetQualityId, codec = targetCodec, audio = targetAudio)
        }

        private suspend fun fetchPlayData(
            aid: Long,
            cid: Long,
            epid: Int,
            apiType: ApiType,
        ): PlayData =
            if (_uiState.value.isCourse) {
                courseRepository.getPlayData(aid, cid, _uiState.value.courseEpisodeId)
            } else if (_uiState.value.isPgc) {
                videoPlayRepository.getPgcPlayData(
                    aid = aid,
                    cid = cid,
                    epid = epid,
                    preferCodec =
                        Prefs.defaultVideoCodec.let {
                            when (it) {
                                VideoCodec.AVC -> dev.frost819.newbv.biliapi.entity.CodeType.Code264
                                VideoCodec.HEVC -> dev.frost819.newbv.biliapi.entity.CodeType.Code265
                                VideoCodec.AV1 -> dev.frost819.newbv.biliapi.entity.CodeType.CodeAv1
                                else -> dev.frost819.newbv.biliapi.entity.CodeType.NoCode
                            }
                        },
                    preferApiType = apiType,
                )
            } else {
                videoPlayRepository.getPlayData(aid = aid, cid = cid, preferApiType = apiType)
            }

        /** 取流前只提供具体画质占位，最高策略须等真实轨道返回后解析。 */
        private fun initialQualityId(): Int = Prefs.defaultQuality.code.takeIf { it > 0 } ?: Resolution.R1080P.code

        private fun calculateTargetQuality(
            available: Set<Int>,
            default: Int,
        ): Int = orderQualities(available.toList(), default).firstOrNull() ?: Resolution.R1080P.code

        private fun calculateTargetAudio(
            available: List<Audio>,
            default: Audio,
        ): Audio {
            if (available.contains(default)) return default
            return when {
                default == Audio.ADolbyAtoms && available.contains(Audio.AHiRes) -> Audio.AHiRes
                default == Audio.AHiRes && available.contains(Audio.ADolbyAtoms) -> Audio.ADolbyAtoms
                available.contains(Audio.A192K) -> Audio.A192K
                available.contains(Audio.A132K) -> Audio.A132K
                available.contains(Audio.A64K) -> Audio.A64K
                else -> available.firstOrNull() ?: Audio.A132K
            }
        }

        /** 指定画质下的可用编码（对当前 [playData] 取，空播放数据返回空）。 */
        private fun codecsFor(qualityId: Int): List<VideoCodec> =
            playData?.let { collectCodecs(it, qualityId) } ?: emptyList()

        /** 查找指定画质 + 编码的 DASH 流（对当前 [playData] 取）。 */
        private fun trackFor(
            quality: Int,
            codec: VideoCodec,
        ): DashVideo? = playData?.let { findTrack(it, quality, codec) }

        /** 能力感知选流（对当前 [playData] 取）。 */
        private fun pickProfile(
            requestedQualityId: Int,
            preferredCodec: VideoCodec = Prefs.defaultVideoCodec,
        ): PlaybackCandidate? =
            playData?.let {
                pickDecodableProfile(
                    data = it,
                    requestedQualityId = requestedQualityId,
                    preferredCodec = preferredCodec,
                    capabilityProvider = videoCapabilityProvider,
                )
            }

        private suspend fun resolveMediaUrls(
            qn: Int? = null,
            codec: VideoCodec? = null,
            audio: Audio? = null,
        ): MediaUrls? {
            val data = playData ?: return null
            val state = _uiState.value
            val targetQn = qn ?: state.mediaProfileState.qualityId
            val targetCodec = codec ?: state.mediaProfileState.videoCodec
            val targetAudio = audio ?: state.mediaProfileState.audio

            // 优先按目标画质 + 目标编码匹配（Web 用 codecs 串，App 退用 codecId），
            // 再退到同画质任意流，最后才全局兜底。
            val foundVideo =
                data.dashVideos.firstOrNull { it.quality == targetQn && trackMatchesCodec(it, targetCodec) }
                    ?: data.dashVideos.firstOrNull { it.quality == targetQn }
                    ?: data.dashVideos.firstOrNull()
                    ?: return null

            val videoUrls = mutableListOf<String?>()
            videoUrls.add(foundVideo.baseUrl)
            videoUrls.addAll(foundVideo.backUrl)

            val audioItem =
                data.dashAudios.find { it.codecId == targetAudio.code }
                    ?: data.dolby.takeIf { it?.codecId == targetAudio.code }
                    ?: data.flac.takeIf { it?.codecId == targetAudio.code }
                    ?: data.dashAudios.minByOrNull { it.codecId }

            val audioUrls = mutableListOf<String>()
            audioItem?.baseUrl?.let { audioUrls.add(it) }
            audioUrls.addAll(audioItem?.backUrl ?: emptyList())

            val videoCandidates = officialCdnCandidates(videoUrls.filterNotNull())
            val audioCandidates = officialCdnCandidates(audioUrls)

            if (videoCandidates.isEmpty()) return null
            val candidates = videoCandidates + audioCandidates
            val ranked =
                if (Prefs.autoSelectCdn && (videoCandidates.size > 1 || audioCandidates.size > 1)) {
                    withTimeoutOrNull(CDN_RANK_TIMEOUT_MS) { cdnSelector.rank(candidates) }.orEmpty()
                } else {
                    emptyList()
                }
            currentCoroutineContext().ensureActive()
            cdnFallbackIndex = 0
            audioFallbackIndex = 0

            _uiState.update { it.copy(videoHeight = foundVideo.height, videoWidth = foundVideo.width) }
            return MediaUrls(
                ranked.filter { it in videoCandidates }.ifEmpty { videoCandidates }.distinct(),
                ranked.filter { it in audioCandidates }.ifEmpty { audioCandidates }.distinct(),
                WidevineTracks.from(foundVideo.widevine, audioItem?.widevine),
            ).also { currentMedia = it }
        }

        private fun executePlayback(mediaUrls: MediaUrls) {
            val player =
                videoPlayer ?: run {
                    logger.error { "VideoPlayer is not initialized!" }
                    return
                }
            if (!mediaUrls.playOn(player)) return
            player.prepare()
            playback.startWhenReady(player)
            isResourceSwitchPending = false
        }

        private suspend fun updateVideoShot() {
            val state = _uiState.value
            runCatching {
                val shot =
                    videoPlayRepository.getVideoShot(
                        aid = state.aid,
                        cid = state.cid,
                        preferApiType = getApiType(),
                    )
                currentCoroutineContext().ensureActive()
                _uiState.update { if (it.aid == state.aid && it.cid == state.cid) it.copy(videoShot = shot) else it }
            }.onFailure {
                if (it is CancellationException) throw it
                logger.warn { "Load video shot failed" }
            }
        }

        private suspend fun updateVideoPages() {
            videoInfoRepository.updateUgcPages(getApiType())
        }

        private fun syncProgress(
            scope: CoroutineScope,
            updateLocal: Boolean = true,
            isDetaching: Boolean = false,
        ) {
            // 新资源尚未成功交给播放器时，其进度仍属于旧分集，不得写入新分集的学习记录。
            if (isResourceSwitchPending) return
            val player = videoPlayer ?: return
            val state = _uiState.value
            if (state.cid <= 0L) return
            val currentTime = (player.currentPosition.coerceAtLeast(0) / 1000).toInt()
            val totalTime = (player.duration.coerceAtLeast(0) / 1000).toInt()
            val reportTime =
                if (totalTime > 0 && currentTime >= totalTime) {
                    -1
                } else {
                    currentTime
                }

            if (updateLocal) {
                if (state.isCourse) {
                    courseRepository.rememberProgress(state.courseSeasonId, state.courseEpisodeId, reportTime)
                } else {
                    videoInfoRepository.updateHistory(aid = state.aid, progress = reportTime, lastPlayedCid = state.cid)
                }
            }

            heartbeatJob?.cancel()
            if (!Prefs.incognitoMode) {
                val job =
                    scope.launch(Dispatchers.IO) {
                        if (isDetaching) {
                            withTimeoutOrNull(PlayerConstants.HEARTBEAT_DETACH_TIMEOUT_MS) {
                                uploadHistory(state, reportTime)
                            }
                        } else {
                            uploadHistory(state, reportTime)
                        }
                    }
                if (!isDetaching) heartbeatJob = job
            }
        }

        private suspend fun uploadHistory(
            state: PlayerUiState,
            time: Int,
        ) {
            try {
                val apiType = getApiType()
                if (state.isCourse) {
                    courseRepository.sendHeartbeat(
                        state.aid,
                        state.cid,
                        state.courseEpisodeId,
                        state.courseSeasonId,
                        time,
                    )
                } else if (!state.isPgc) {
                    videoPlayRepository.sendHeartbeat(
                        aid = state.aid,
                        cid = state.cid,
                        time = time,
                        preferApiType = apiType,
                    )
                } else {
                    videoPlayRepository.sendHeartbeat(
                        aid = state.aid,
                        cid = state.cid,
                        time = time,
                        type = HeartbeatVideoType.Season,
                        subType = state.subType.takeIf { it > 0 },
                        epid = state.epid,
                        seasonId = state.seasonId.takeIf { it > 0 },
                        preferApiType = apiType,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn { "Send heartbeat failed: $e" }
            }
        }

        private fun seekToLastPlayed() {
            // 历史接口和 UiState 以秒保存进度，播放器 seek API 使用毫秒。
            val time = retryPositionMs ?: (_uiState.value.lastPlayed.toLong() * 1000L)
            retryPositionMs = null
            videoPlayer?.seekTo(time)
            _uiState.update { it.copy(showBackToStart = true) }
            backToStartCountdownJob?.cancel()
            backToStartCountdownJob =
                viewModelScope.launch {
                    delay(PlayerConstants.COUNTDOWN_DURATION_MS)
                    _uiState.update { it.copy(showBackToStart = false) }
                }
        }

        private fun startSeekerUpdater() {
            if (seekerUpdateJob?.isActive == true) return
            seekerUpdateJob =
                viewModelScope.launch(Dispatchers.Main) {
                    while (isActive) {
                        updateSeekerState()
                        delay(PlayerConstants.SEEKER_UPDATE_INTERVAL_MS)
                    }
                }
        }

        private fun stopSeekerUpdater() {
            seekerUpdateJob?.cancel()
            seekerUpdateJob = null
        }

        /**
         * 启动调试信息轮询（仅当前会话的调试信息开关开启时）。
         *
         * 独立于 seekerUpdater，以 500ms 间隔运行，避免无谓开销。
         */
        private fun startDebugInfoUpdater() {
            if (!_uiState.value.debugInfoEnabled || videoPlayer == null) return
            if (debugInfoUpdateJob?.isActive == true) return
            debugInfoUpdateJob =
                viewModelScope.launch(Dispatchers.Main) {
                    while (isActive) {
                        val player = videoPlayer ?: break
                        _seekerState.update { it.copy(debugInfo = player.debugInfo) }
                        delay(500)
                    }
                }
        }

        private fun stopDebugInfoUpdater() {
            debugInfoUpdateJob?.cancel()
            debugInfoUpdateJob = null
        }

        private fun updateSeekerState() {
            val player = videoPlayer ?: return
            _seekerState.update {
                it.copy(
                    totalDuration = player.duration.coerceAtLeast(0L),
                    currentTime = player.currentPosition.coerceAtLeast(0L),
                    bufferedPercentage = player.bufferedPercentage,
                )
            }
        }

        private fun startClockUpdater() {
            clockUpdateJob?.cancel()
            clockUpdateJob =
                viewModelScope.launch(Dispatchers.Main) {
                    while (isActive) {
                        val cal = Calendar.getInstance()
                        _uiState.update {
                            it.copy(
                                clock = Pair(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)),
                            )
                        }
                        delay(PlayerConstants.CLOCK_UPDATE_INTERVAL_MS)
                    }
                }
        }

        /**
         * 过滤出官方 CDN 候选地址。
         *
         * 过滤掉 mcdn/szbdyd/IP 地址的 URL，优先使用官方 CDN；若全部被过滤则回退原列表。
         */
        private fun officialCdnCandidates(urls: List<String>): List<String> {
            val filtered =
                urls
                    .filter { !it.contains(".mcdn.bilivideo.") }
                    .filter { !it.contains(".szbdyd.com") }
                    .filter {
                        !Regex(
                            "^(https?://)?(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}(:\\d{1,5})?)(/.*)?(\\?.*)?$",
                        ).matches(it)
                    }
            return filtered.ifEmpty { urls }
        }

        /**
         * 尝试切换到下一个候选 CDN 地址重播。
         *
         * 仅在开启自动选源且仍有未尝试的候选时生效。保留当前播放位置，
         * 切换成功返回 `true`，无候选可用返回 `false`（由调用方上报错误）。
         */
        @OptIn(UnstableApi::class)
        private fun tryNextCdnFallback(error: Exception): Boolean {
            if (Build.VERSION.SDK_INT in 21..22) return false
            val player = videoPlayer ?: return false
            val failedUrl =
                generateSequence<Throwable>(error) { it.cause }
                    .filterIsInstance<HttpDataSource.HttpDataSourceException>()
                    .firstOrNull()
                    ?.dataSpec
                    ?.uri
                    ?.toString()
            val media = currentMedia ?: return false
            val videoCdnCandidates = media.video
            val audioCdnCandidates = media.audio
            val video = videoCdnCandidates.getOrNull(cdnFallbackIndex) ?: return false
            val audio = audioCdnCandidates.getOrNull(audioFallbackIndex)
            when {
                failedUrl != null && failedUrl == audio -> {
                    if (audioFallbackIndex >= audioCdnCandidates.lastIndex) return false
                    audioFallbackIndex++
                }
                cdnFallbackIndex < videoCdnCandidates.lastIndex -> cdnFallbackIndex++
                failedUrl != video && audioFallbackIndex < audioCdnCandidates.lastIndex -> audioFallbackIndex++
                else -> return false
            }
            val position = player.currentPosition
            _uiState.update { it.copy(isBuffering = true) }
            if (!media.playOn(player)) return true
            player.prepare()
            if (position > 0) player.seekTo(position)
            playback.startWhenReady(player)
            return true
        }

        private fun findNextPlayTarget(automatic: Boolean = false): ContinuousPlaybackTarget? =
            findNeighborPlayback(
                _uiState.value,
                videoInfoRepository.videoList.value,
                1,
                allowParentFallback = !automatic,
            )

        private fun findPreviousPlayTarget(): ContinuousPlaybackTarget? =
            findNeighborPlayback(_uiState.value, videoInfoRepository.videoList.value, -1)

        private fun continuousPlaybackOptions(): ContinuousPlaybackOptions =
            ContinuousPlaybackOptions(
                Prefs.continuousEpisodes,
                Prefs.continuousCollections,
                Prefs.continuousRecommendations,
            )

        private fun currentRelatedCandidate(): RelatedVideo? {
            val state = _uiState.value
            if (state.isCourse || state.isPgc || state.aid <= 0L) return null
            if (videoInfoRepository.videoDetail.value?.aid != state.aid) return null
            return videoInfoRepository.relatedVideos.value.firstOrNull { related ->
                if (related.jumpToSeason || (related.epid ?: 0) > 0) {
                    (related.epid ?: 0) > 0
                } else {
                    related.aid > 0L && related.aid != state.aid
                }
            }
        }

        private fun invalidateAutomaticPlayback() {
            automaticPlaybackGeneration++
            playNextCountdownJob?.cancel()
            playNextCountdownJob = null
            automaticFinishJob?.cancel()
            automaticFinishJob = null
            _uiState.update { it.copy(showSkipToNextEp = false, playNextCountdownSeconds = null) }
        }

        private fun finishAutomaticPlayback() {
            val generation = automaticPlaybackGeneration
            val identity = _uiState.value.resourceIdentity()
            val action = Prefs.actionAfterPlay
            automaticFinishJob =
                viewModelScope.launch {
                    if (automaticPlaybackIsCurrent(generation, identity, action)) {
                        _uiEffect.emit(PlayerUiEffect.FinishActivity)
                    }
                }
        }

        private fun automaticPlaybackIsCurrent(
            generation: Long,
            identity: PlaybackResourceIdentity,
            action: dev.frost819.newbv.data.datastore.ActionAfterPlay,
        ): Boolean {
            val state = _uiState.value
            return generation == automaticPlaybackGeneration &&
                state.resourceIdentity() == identity &&
                !state.isLooping &&
                Prefs.actionAfterPlay == action
        }

        private fun candidateStillMatches(candidate: AutomaticCandidate): Boolean =
            when (candidate) {
                is AutomaticCandidate.Sequence -> findNextPlayTarget(automatic = true) == candidate.target
                is AutomaticCandidate.Related ->
                    currentRelatedCandidate()?.let {
                        it.aid == candidate.video.aid &&
                            it.cid == candidate.video.cid &&
                            it.epid == candidate.video.epid
                    } == true
            }

        private fun startNextEpisodeCountdown(candidate: AutomaticCandidate) {
            val generation = automaticPlaybackGeneration
            val identity = _uiState.value.resourceIdentity()
            val action = Prefs.actionAfterPlay
            playNextCountdownJob =
                viewModelScope.launch {
                    val countdownSeconds = (PlayerConstants.COUNTDOWN_DURATION_MS / 1_000L).toInt()
                    _uiState.update { it.copy(showSkipToNextEp = true, playNextCountdownSeconds = countdownSeconds) }
                    try {
                        for (remaining in countdownSeconds downTo 1) {
                            _uiState.update { it.copy(playNextCountdownSeconds = remaining) }
                            delay(1_000L)
                        }
                        if (!automaticPlaybackIsCurrent(generation, identity, action)) return@launch
                        if (!continuousPlaybackOptions().allows(candidate.kind) ||
                            !candidateStillMatches(candidate)
                        ) {
                            return@launch
                        }
                        _uiState.update { it.copy(playNextCountdownSeconds = 0) }
                        val resolution =
                            if (candidate is AutomaticCandidate.Related) {
                                withTimeout(
                                    15_000L,
                                ) { videoInfoRepository.resolveRelatedPlayback(candidate.video, getApiType()) }
                            } else {
                                null
                            }
                        if (!automaticPlaybackIsCurrent(generation, identity, action)) return@launch
                        if (!continuousPlaybackOptions().allows(candidate.kind) ||
                            !candidateStillMatches(candidate)
                        ) {
                            return@launch
                        }
                        playNextCountdownJob = null
                        _uiState.update { it.copy(showSkipToNextEp = false, playNextCountdownSeconds = null) }
                        if (resolution != null) {
                            videoInfoRepository.updateVideoList(resolution.queue)
                            playNewVideo(resolution.target)
                        } else if (candidate is AutomaticCandidate.Sequence) {
                            playNextTarget(candidate.target)
                        }
                    } catch (error: TimeoutCancellationException) {
                        reportAutomaticFailure(error, generation, identity, action)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportAutomaticFailure(error, generation, identity, action)
                    } finally {
                        if (generation == automaticPlaybackGeneration) {
                            _uiState.update { it.copy(showSkipToNextEp = false, playNextCountdownSeconds = null) }
                        }
                    }
                }
        }

        private suspend fun reportAutomaticFailure(
            error: Exception,
            generation: Long,
            identity: PlaybackResourceIdentity,
            action: dev.frost819.newbv.data.datastore.ActionAfterPlay,
        ) {
            if (!automaticPlaybackIsCurrent(generation, identity, action)) return
            logger.error(error) { "Automatic playback target could not be resolved" }
            _uiEffect.emit(PlayerUiEffect.ShowToast("连播视频加载失败，请手动选择"))
        }

        private fun startShowPreviewTipCountdown() {
            previewTipCountdownJob?.cancel()
            previewTipCountdownJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(showPreviewTip = true) }
                    delay(PlayerConstants.COUNTDOWN_DURATION_MS)
                    _uiState.update { it.copy(showPreviewTip = false) }
                }
        }

        private fun playNextTarget(target: ContinuousPlaybackTarget) = playNewVideo(target.video)

        /** 将 DataApiType 映射为 bili-api 的 ApiType。 */
        private fun getApiType(): ApiType = if (Prefs.apiType == DataApiType.App) ApiType.App else ApiType.Web

        private sealed interface AutomaticCandidate {
            val kind: ContinuousPlaybackKind

            data class Sequence(
                val target: ContinuousPlaybackTarget,
            ) : AutomaticCandidate {
                override val kind = target.kind
            }

            data class Related(
                val video: RelatedVideo,
            ) : AutomaticCandidate {
                override val kind = ContinuousPlaybackKind.Recommendation
            }
        }

        private data class PlaybackConfig(
            val qn: Int,
            val codec: VideoCodec?,
            val audio: Audio,
        )

        internal data class MediaUrls(
            val video: List<String>,
            val audio: List<String>,
            val tracks: WidevineTracks? = null,
        )

        private fun MediaUrls.playOn(player: AbstractVideoPlayer): Boolean {
            val legacy = Build.VERSION.SDK_INT in Build.VERSION_CODES.LOLLIPOP until Build.VERSION_CODES.M
            if (tracks != null) {
                try {
                    player.playWidevine(video.drop(cdnFallbackIndex), audio.drop(audioFallbackIndex), tracks)
                } catch (error: WidevinePlaybackException) {
                    failPlayback(error.message ?: "Widevine 初始化失败")
                    return false
                }
            } else if (legacy) {
                player.playWithBackups(video, audio)
            } else {
                player.playUrl(video[cdnFallbackIndex], audio.getOrNull(audioFallbackIndex))
            }
            return true
        }

        override fun onCleared() {
            super.onCleared()
            if (videoPlayer != null) detachPlayer()
            finalReports.complete()
        }
    }
