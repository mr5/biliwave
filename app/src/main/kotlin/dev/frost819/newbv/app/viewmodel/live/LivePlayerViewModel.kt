package dev.frost819.newbv.app.viewmodel.live

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.kuaishou.akdanmaku.data.DanmakuItemData
import com.kuaishou.akdanmaku.ui.DanmakuPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.ui.component.livecard.formatOnlineCount
import dev.frost819.newbv.app.viewmodel.player.PlaybackIntent
import dev.frost819.newbv.biliapi.http.entity.live.DanmakuEvent
import dev.frost819.newbv.biliapi.http.entity.live.OnlineRankCountEvent
import dev.frost819.newbv.biliapi.repositories.LivePlayInfo
import dev.frost819.newbv.biliapi.repositories.LivePlayLine
import dev.frost819.newbv.biliapi.repositories.LiveRepository
import dev.frost819.newbv.biliapi.websocket.LiveDataWebSocket
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.player.AbstractVideoPlayer
import dev.frost819.newbv.player.VideoPlayerListener
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.impl.exo.ExoMediaPlayer
import dev.frost819.newbv.player.impl.exo.ExoPlayerFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 直播播放器状态。
 */
enum class LivePlayerState {
    Idle,
    Loading,
    Playing,
    Paused,
    Buffering,
    Error,
    Ended,
}

/**
 * 直播播放器 UI 状态。
 */
data class LivePlayerUiState(
    val title: String = "",
    val cover: String = "",
    val roomId: Long = 0,
    val realRoomId: Int = 0,
    val liveStatus: Int = 0,
    val areaName: String = "",
    val onlineCount: String = "0",
    val playerState: LivePlayerState = LivePlayerState.Idle,
    val isBuffering: Boolean = false,
    val errorMessage: String? = null,
    val availableQualities: List<Pair<Int, String>> = emptyList(),
    val currentQuality: Int = 0,
    val availableLines: List<LivePlayLine> = emptyList(),
    val currentLine: Int = 0,
)

/**
 * 直播播放器 ViewModel。
 *
 * 管理直播流加载、播放控制、WebSocket 弹幕连接。
 * 弹幕播放器实例由 [DanmakuViewModel] 创建并传入，本类仅负责发送直播弹幕数据。
 *
 * @see dev.frost819.newbv.app.viewmodel.player.DanmakuViewModel
 */
@HiltViewModel
class LivePlayerViewModel
    @Inject
    constructor(
        private val liveRepository: LiveRepository,
        private val exoPlayerFactory: ExoPlayerFactory,
    ) : ViewModel() {
        private val logger = Loggers.get("LivePlayerViewModel")

        var videoPlayer: AbstractVideoPlayer? by mutableStateOf(null)
            private set

        private val playback = PlaybackIntent()
        private var danmakuPlayer: DanmakuPlayer? = null

        private val _uiState = MutableStateFlow(LivePlayerUiState())
        val uiState: StateFlow<LivePlayerUiState> = _uiState.asStateFlow()

        private var streamJob: Job? = null
        private var wsJob: Job? = null
        private var debugInfoJob: Job? = null
        private var danmakuIdCounter = 0L

        private val _debugInfo = MutableStateFlow("")

        /** 调试信息，仅在 [Prefs.showPlayerDebugInfo] 开启时更新。 */
        val debugInfo: StateFlow<String> = _debugInfo.asStateFlow()

        /**
         * 初始化直播间信息。
         */
        fun init(
            roomId: Long,
            title: String,
            cover: String,
        ) {
            streamJob?.cancel()
            wsJob?.cancel()
            stopDebugInfoUpdater()
            _uiState.value =
                LivePlayerUiState(
                    roomId = roomId,
                    title = title,
                    cover = cover,
                    playerState = LivePlayerState.Loading,
                )
        }

        /**
         * 初始化播放器。
         *
         * 不创建弹幕播放器，弹幕播放器由 [DanmakuViewModel] 管理，
         * 在 [loadLive] 时传入。
         */
        fun initVideoPlayer(context: Context) {
            val options =
                VideoPlayerOptions(
                    userAgent = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36",
                    referer = "https://live.bilibili.com",
                )
            videoPlayer = exoPlayerFactory.create(context, options)
            videoPlayer?.setPlayerEventListener(
                object : VideoPlayerListener {
                    override fun onError(error: Exception) {
                        logger.error(error) { "Live player error" }

                        _uiState.update {
                            it.copy(
                                playerState = LivePlayerState.Error,
                                isBuffering = false,
                                errorMessage = error.message,
                            )
                        }
                    }

                    override fun onReady() {
                        _uiState.update {
                            val playing = videoPlayer?.playWhenReady == true
                            val state = if (playing) LivePlayerState.Playing else LivePlayerState.Paused
                            it.copy(playerState = state, isBuffering = false)
                        }
                    }

                    override fun onPlay() {
                        _uiState.update { it.copy(playerState = LivePlayerState.Playing, isBuffering = false) }
                    }

                    override fun onPause() {
                        _uiState.update { it.copy(playerState = LivePlayerState.Paused, isBuffering = false) }
                    }

                    override fun onBuffering() {
                        _uiState.update { it.copy(isBuffering = true) }
                    }

                    override fun onEnd() {
                        _uiState.update { it.copy(playerState = LivePlayerState.Ended) }
                    }

                    override fun onSeekBack(seekBackIncrementMs: Long) {}

                    override fun onSeekForward(seekForwardIncrementMs: Long) {}
                },
            )
            videoPlayer?.initPlayer()
        }

        /**
         * 加载直播间。
         *
         * @param roomId 房间号
         * @param danmakuPlayer 弹幕播放器实例（由 DanmakuViewModel 提供）
         */
        fun loadLive(
            roomId: Long,
            danmakuPlayer: DanmakuPlayer? = null,
        ) {
            this.danmakuPlayer = danmakuPlayer
            requestStream(roomId)
        }

        fun refresh() {
            val roomId = _uiState.value.roomId
            if (roomId != 0L) requestStream(roomId)
        }

        /** 首次加载、刷新和切换线路共享一个任务，晚到的成功和失败都不能覆盖新选择。 */
        private fun requestStream(refreshRoom: Long? = null) {
            val selection = _uiState.value
            if (refreshRoom == null && selection.realRoomId == 0) return
            streamJob?.cancel()
            if (refreshRoom != null) {
                wsJob?.cancel()
                stopDebugInfoUpdater()
            }
            _uiState.update { it.copy(playerState = LivePlayerState.Loading, errorMessage = null) }
            streamJob =
                viewModelScope.launch {
                    try {
                        val realRoomId = refreshRoom?.let { loadRoom(it) } ?: selection.realRoomId
                        val playInfo = liveRepository.getLivePlayInfo(realRoomId, selection.currentQuality)
                        ensureActive()
                        val line = resolveLine(playInfo, selection.currentLine) ?: error("获取直播流地址失败")
                        _uiState.update {
                            it.copy(
                                availableQualities = playInfo.qualities.ifEmpty { it.availableQualities },
                                currentQuality = playInfo.currentQn.takeIf { qn -> qn > 0 } ?: selection.currentQuality,
                                availableLines = playInfo.lines,
                                currentLine = line.order,
                            )
                        }
                        videoPlayer?.playUrl(line.url)
                        videoPlayer?.prepare()
                        playback.startWhenReady(videoPlayer)
                        if (_uiState.value.roomId != 0L && wsJob?.isActive != true) {
                            danmakuPlayer?.start(null)
                            startDebugInfoUpdater()
                            connectDanmaku(realRoomId)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        ensureActive()
                        _uiState.update {
                            it.copy(
                                playerState = LivePlayerState.Error,
                                isBuffering = false,
                                errorMessage = error.message,
                            )
                        }
                    }
                }
        }

        private suspend fun loadRoom(roomId: Long): Int {
            val room = liveRepository.getRoomInit(roomId.toInt())
            currentCoroutineContext().ensureActive()
            val info = liveRepository.getRoomInfo(room.roomId)
            currentCoroutineContext().ensureActive()
            _uiState.update {
                it.copy(
                    roomId = roomId,
                    realRoomId = room.roomId,
                    liveStatus = room.liveStatus,
                    title = info.title.ifBlank { it.title },
                    cover = info.cover.ifBlank { info.keyframe },
                    areaName = info.areaV2Name,
                    onlineCount = formatOnlineCount(info.online),
                )
            }
            return room.roomId
        }

        private fun connectDanmaku(realRoomId: Int) {
            wsJob?.cancel()
            wsJob =
                viewModelScope.launch {
                    launch {
                        try {
                            val history =
                                dev.frost819.newbv.biliapi.http.BiliLiveHttpApi
                                    .getLiveDanmuHistory(realRoomId)
                                    .data
                            ensureActive()
                            history?.room?.forEach { sendDanmaku(it.text, it.uid) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            logger.warn { "Live danmaku history unavailable" }
                        }
                    }
                    LiveDataWebSocket
                        .connectLiveEvent(realRoomId)
                        .flowOn(Dispatchers.IO)
                        .collect { event ->
                            when (event) {
                                is DanmakuEvent -> sendDanmaku(event.content, event.mid)
                                is OnlineRankCountEvent ->
                                    _uiState.update { it.copy(onlineCount = formatOnlineCount(event.count)) }
                                else -> Unit
                            }
                        }
                }
        }

        /**
         * 启动调试信息轮询（仅 [Prefs.showPlayerDebugInfo] 开启时）。
         *
         * 以 500ms 间隔从播放器读取属性，组合成 debug 字符串。
         * 设置关闭时不启动，避免无谓开销。
         */
        @OptIn(UnstableApi::class)
        private fun startDebugInfoUpdater() {
            if (!Prefs.showPlayerDebugInfo) return
            if (debugInfoJob?.isActive == true) return
            debugInfoJob =
                viewModelScope.launch(Dispatchers.Main) {
                    while (isActive) {
                        val player = videoPlayer as? ExoMediaPlayer ?: break
                        val state = _uiState.value
                        _debugInfo.value =
                            buildString {
                                appendLine("player: ${androidx.media3.common.MediaLibraryInfo.VERSION_SLASHY}")
                                appendLine("state: ${state.playerState}")
                                appendLine("stream: ${player.streamProtocol}")
                                val qnDesc =
                                    state.availableQualities
                                        .firstOrNull { it.first == state.currentQuality }
                                        ?.second
                                appendLine("quality: ${qnDesc ?: "?"}(${state.currentQuality})")
                                appendLine("line: ${state.currentLine}/${state.availableLines.size}")
                                appendLine("roomId: ${state.realRoomId}")
                                appendLine("resolution: ${player.videoWidth} x ${player.videoHeight}")
                                appendLine("buffered: ${player.bufferedPercentage}%")
                                appendLine(player.outputFrameRateInfo)
                                appendLine("video: ${player.mPlayer?.videoFormat?.sampleMimeType ?: "null"}")
                                val audioCodec = player.mPlayer?.audioFormat?.sampleMimeType ?: "null"
                                appendLine("audio: $audioCodec (${player.audioRendererName})")
                            }.trimEnd()
                        delay(500)
                    }
                }
        }

        private fun stopDebugInfoUpdater() {
            debugInfoJob?.cancel()
            debugInfoJob = null
        }

        private fun sendDanmaku(
            content: String,
            mid: Long,
        ) {
            val danmakuId = danmakuIdCounter++
            val data =
                DanmakuItemData(
                    danmakuId = danmakuId,
                    position = danmakuPlayer?.getCurrentTimeMs() ?: 0,
                    content = content,
                    mode = DanmakuItemData.DANMAKU_MODE_ROLLING,
                    textSize = 25,
                    textColor = 0xFFFFFF,
                    score = 0,
                    danmakuStyle = 0,
                    rank = 0,
                    userId = mid,
                    mergedType = DanmakuItemData.MERGED_TYPE_NORMAL,
                )
            danmakuPlayer?.sendLive(data)
        }

        /**
         * 播放/暂停切换。
         */
        fun togglePlayPause() {
            videoPlayer?.let(playback::toggle)
        }

        fun onBackground() = playback.onBackground(videoPlayer)

        fun onForeground() = playback.onForeground(videoPlayer)

        /**
         * 切换画质。
         *
         * 切换后线路重置为第一条（qn 变化会导致可用线路集合变化）。
         */
        fun changeQuality(qn: Int) {
            _uiState.update { it.copy(currentQuality = qn, currentLine = 0) }
            requestStream()
        }

        /**
         * 手动切换线路。
         *
         * 重新请求直播流信息以刷新签名 URL（signed URL 会过期），再按 [order] 播放。
         * 若服务端返回的线路数变化导致 [order] 越界，则回退到第一条线路。
         *
         * @param order 目标线路序号（从 1 开始）
         */
        fun changeLine(order: Int) {
            _uiState.update { it.copy(currentLine = order) }
            requestStream()
        }

        /**
         * 按线路序号解析目标线路；序号越界时回退到第一条。
         *
         * @param playInfo 直播流信息
         * @param preferredOrder 期望的线路序号（从 1 开始），0 表示默认第一条
         */
        private fun resolveLine(
            playInfo: LivePlayInfo,
            preferredOrder: Int,
        ): LivePlayLine? =
            if (playInfo.lines.isEmpty()) {
                null
            } else {
                playInfo.lines.firstOrNull { it.order == preferredOrder } ?: playInfo.lines.first()
            }

        /**
         * 释放播放器资源。
         *
         * 弹幕播放器由 [DanmakuViewModel] 管理释放，此处不释放。
         */
        fun detachPlayer() {
            streamJob?.cancel()
            wsJob?.cancel()
            stopDebugInfoUpdater()
            videoPlayer?.release()
            videoPlayer = null
            danmakuPlayer = null
        }

        override fun onCleared() {
            super.onCleared()
            detachPlayer()
        }
    }
