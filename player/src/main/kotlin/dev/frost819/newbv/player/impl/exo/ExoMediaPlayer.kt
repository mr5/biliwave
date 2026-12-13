package dev.frost819.newbv.player.impl.exo

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.ParsingLoadable
import dev.frost819.newbv.biliapi.entity.WidevineInit
import dev.frost819.newbv.player.AbstractVideoPlayer
import dev.frost819.newbv.player.OutputFrameRateTracker
import dev.frost819.newbv.player.PlaybackMemoryBudget
import dev.frost819.newbv.player.PlaybackPlatform
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.WidevinePlaybackException
import dev.frost819.newbv.player.WidevineTracks
import dev.frost819.newbv.player.formatMinSec
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale

/**
 * 基于 Media3 (ExoPlayer) 的播放器实现。
 *
 * 支持：
 * - DASH 视频流（视频+音频分离，使用 [MergingMediaSource] 合并）
 * - HLS / FLV 直播流（使用 [ProgressiveMediaSource]）
 * - 软件解码 / 硬件解码切换
 * - Android 5 的 AAC 兼容解码和可选 FFmpeg 音频后备
 *
 * @param context Android Context
 * @param options 播放器配置
 * @param httpClient 复用的共享 OkHttpClient（由 `PlayerModule` 单例提供）。
 *   不要在播放器实例内自行创建：OkHttpClient 的 ConnectionPool 是「每个 client 一个」，
 *   按播放器实例创建会让每个播放会话都新增一个连接池，进程线程数随播放轮次上升。
 */
@OptIn(UnstableApi::class)
class ExoMediaPlayer(
    private val context: Context,
    private val options: VideoPlayerOptions,
    /** 复用的共享 OkHttpClient；`internal` 便于插桩测试断言同实例。 */
    internal val httpClient: OkHttpClient,
) : AbstractVideoPlayer(),
    Player.Listener {
    companion object {
        private const val BEHIND_LIVE_WINDOW_RECOVER_WINDOW_MS = 15_000L
        private const val BEHIND_LIVE_WINDOW_RECOVER_MIN_INTERVAL_MS = 1_200L
        private const val BEHIND_LIVE_WINDOW_MAX_RECOVERS = 2
    }

    /** ExoPlayer 实例，在 [initPlayer] 中创建 */
    var mPlayer: ExoPlayer? = null
        private set

    /** 当前 MediaSource，在 [playUrl] 中创建 */
    protected var mMediaSource: MediaSource? = null

    /** 当前播放的流协议（"FLV" / "HLS" / "DASH" / "Unknown"），在 [playUrl] 中赋值 */
    var streamProtocol: String = "Unknown"
        private set

    // --- BEHIND_LIVE_WINDOW 恢复状态（参考 blbl tryRecoverBehindLiveWindow） ---

    private var videoDecoderName = "UnknownDecoder"
    private val outputFrameRate = OutputFrameRateTracker()

    @Volatile
    private var collectOutputFrames = false

    private var behindLiveWindowWindowStartAtMs = 0L
    private var behindLiveWindowRecoverCount = 0
    private var behindLiveWindowLastRecoverAtMs = 0L

    private var mediaHeaders =
        buildMap {
            options.userAgent?.let { put("User-Agent", it) }
            options.referer?.let { put("Referer", it) }
        }

    private fun mediaDataSource(client: OkHttpClient): DefaultDataSource.Factory {
        val factory =
            OkHttpDataSource.Factory(client).apply {
                mediaHeaders["User-Agent"]?.let { setUserAgent(it) }
                mediaHeaders["Referer"]?.let { setDefaultRequestProperties(mapOf("referer" to it)) }
            }
        return DefaultDataSource.Factory(context, factory)
    }

    private var dataSourceFactory = mediaDataSource(httpClient)

    init {
        initPlayer()
    }

    override fun initPlayer() {
        val renderersFactory =
            PlaybackPlatform.renderers(context, options.enableFfmpegAudioRenderer).apply {
                if (options.enableSoftwareVideoDecoder) {
                    // 强制软件解码：只选择 OMX.google.* / c2.android.* 开头的解码器
                    setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                        val allDecoders =
                            MediaCodecUtil.getDecoderInfos(
                                mimeType,
                                requiresSecureDecoder,
                                requiresTunnelingDecoder,
                            )
                        val softwareDecoders =
                            allDecoders.filter {
                                it.name.startsWith("OMX.google.") || it.name.startsWith("c2.android.")
                            }
                        // 兜底回退到硬解
                        softwareDecoders.ifEmpty { allDecoders }
                    }
                } else {
                    setMediaCodecSelector(MediaCodecSelector.DEFAULT)
                }
            }
        mPlayer =
            ExoPlayer
                .Builder(context)
                .setRenderersFactory(renderersFactory)
                .apply {
                    PlaybackMemoryBudget.current?.bufferBytes?.let { bytes ->
                        setLoadControl(
                            DefaultLoadControl
                                .Builder()
                                .setTargetBufferBytes(bytes)
                                .setPrioritizeTimeOverSizeThresholds(false)
                                .build(),
                        )
                    }
                }.setSeekForwardIncrementMs(1000 * 10)
                .setSeekBackIncrementMs(1000 * 5)
                .build()

        // 已检查项目无其他帧元数据监听器；此回调只接收交给视频输出的帧，非 UI 绘制帧。
        mPlayer?.setVideoFrameMetadataListener { _, releaseTimeNs, _, _ ->
            if (collectOutputFrames && releaseTimeNs != C.TIME_UNSET && releaseTimeNs != Long.MAX_VALUE) {
                outputFrameRate.onFrame(releaseTimeNs)
            }
        }
        mPlayer?.addListener(this)
        mPlayer?.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    outputFrameRate.reset()
                    videoDecoderName = decoderName
                    Log.i("BiliWaveVideo", "decoder=$decoderName")
                }

                override fun onDroppedVideoFrames(
                    eventTime: AnalyticsListener.EventTime,
                    droppedFrames: Int,
                    elapsedMs: Long,
                ) {
                    Log.i("BiliWaveVideo", "decoder=$videoDecoderName dropped=$droppedFrames elapsedMs=$elapsedMs")
                }

                override fun onVideoDisabled(
                    eventTime: AnalyticsListener.EventTime,
                    decoderCounters: DecoderCounters,
                ) {
                    outputFrameRate.reset()
                    decoderCounters.ensureUpdated()
                    Log.i(
                        "BiliWaveVideo",
                        "decoder=$videoDecoderName rendered=${decoderCounters.renderedOutputBufferCount} " +
                            "dropped=${decoderCounters.droppedBufferCount}",
                    )
                }
            },
        )
    }

    override fun setHeader(headers: Map<String, String>) {
        if (mediaHeaders == headers) return
        mediaHeaders = headers.toMap()
        dataSourceFactory = mediaDataSource(httpClient)
    }

    override fun playUrl(
        videoUrl: String?,
        audioUrl: String?,
    ) = setSources(videoUrl, audioUrl)

    override fun playWithBackups(
        videoUrls: List<String>,
        audioUrls: List<String>,
    ) = setSources(videoUrls.firstOrNull(), audioUrls.firstOrNull(), videoUrls, audioUrls)

    override fun playWidevine(
        videoUrls: List<String>,
        audioUrls: List<String>,
        tracks: WidevineTracks,
    ) = setSources(videoUrls.first(), audioUrls.firstOrNull(), videoUrls, audioUrls, tracks)

    private fun setSources(
        videoUrl: String?,
        audioUrl: String?,
        videoUrls: List<String> = emptyList(),
        audioUrls: List<String> = emptyList(),
        tracks: WidevineTracks? = null,
    ) {
        outputFrameRate.reset()
        streamProtocol = resolveStreamProtocol(videoUrl, audioUrl)
        val videoMediaSource = videoUrl?.let { createMediaSource(it, videoUrls, tracks?.video) }
        val audioMediaSource = audioUrl?.let { createMediaSource(it, audioUrls, tracks?.audio) }

        val mediaSources = listOfNotNull(videoMediaSource, audioMediaSource)
        mMediaSource =
            if (mediaSources.size > 1) {
                @Suppress("SpreadOperator")
                MergingMediaSource(*mediaSources.toTypedArray())
            } else {
                mediaSources.firstOrNull()
            }
    }

    /**
     * 从 URL 推断流协议类型。
     *
     * - 双 URL（video + audio）→ DASH
     * - `.m3u8` → HLS
     * - 其余（`.flv` / progressive）→ FLV
     */
    private fun resolveStreamProtocol(
        videoUrl: String?,
        audioUrl: String?,
    ): String {
        if (videoUrl != null && audioUrl != null) return "DASH"
        val url = videoUrl ?: return "Unknown"
        val isHls =
            url
                .substringBefore('?')
                .trim()
                .lowercase(Locale.US)
                .endsWith(".m3u8")
        return if (isHls) "HLS" else "FLV"
    }

    /**
     * 根据 URL 创建对应的 [MediaSource]。
     *
     * B 站直播 HLS 流的 playlist 包含 `#EXT-X-START` 标签，
     * 会导致 ExoPlayer 错误计算直播窗口位置，触发 `ERROR_CODE_BEHIND_LIVE_WINDOW`。
     * 因此对 `.m3u8` URL 使用 [HlsMediaSource] 并通过自定义 [HlsPlaylistParserFactory]
     * 剥离该标签；其余格式（DASH / FLV / progressive）走 [DefaultMediaSourceFactory]。
     */
    private fun createMediaSource(
        url: String,
        candidates: List<String>,
        init: WidevineInit?,
    ): MediaSource {
        val isHls =
            url
                .substringBefore('?')
                .trim()
                .lowercase(Locale.US)
                .endsWith(".m3u8")
        return if (isHls && init == null) {
            HlsMediaSource
                .Factory(dataSourceFactory)
                .setPlaylistParserFactory(ExtXStartStrippingHlsPlaylistParserFactory())
                .createMediaSource(MediaItem.fromUri(url))
        } else {
            val factory =
                if (candidates.size > 1 && Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                    // newBuilder 共享连接池和调度器，不在全局客户端中保存播放地址。
                    mediaDataSource(PlaybackPlatform.trackClient(httpClient, candidates))
                } else {
                    dataSourceFactory
                }
            if (init != null) return widevineSource(url, init, factory, httpClient, options.widevine)
            DefaultMediaSourceFactory(factory)
                .createMediaSource(MediaItem.fromUri(url))
        }
    }

    override fun prepare() {
        mMediaSource?.let {
            mPlayer?.setMediaSource(it)
            mPlayer?.prepare()
        }
    }

    override fun start() {
        mPlayer?.play()
    }

    override fun pause() {
        collectOutputFrames = false
        outputFrameRate.reset()
        mPlayer?.pause()
    }

    override fun stop() {
        collectOutputFrames = false
        outputFrameRate.reset()
        mPlayer?.stop()
    }

    override val playWhenReady: Boolean
        get() = mPlayer?.playWhenReady == true

    override val isPlaying: Boolean
        get() = mPlayer?.isPlaying == true

    override fun seekTo(time: Long) {
        outputFrameRate.reset()
        mPlayer?.seekTo(time)
    }

    override fun release() {
        collectOutputFrames = false
        outputFrameRate.reset()
        mPlayer?.release()
    }

    override val currentPosition: Long
        get() = mPlayer?.currentPosition ?: 0
    override val duration: Long
        get() = mPlayer?.duration ?: 0
    override val bufferedPercentage: Int
        get() = mPlayer?.bufferedPercentage ?: 0

    override fun setOptions() {
        mPlayer?.playWhenReady = true
    }

    override var speed: Float
        get() = mPlayer?.playbackParameters?.speed ?: 1f
        set(value) {
            outputFrameRate.reset()
            mPlayer?.setPlaybackSpeed(value)
        }

    override val tcpSpeed: Long
        get() = 0L

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (android.os.Build.VERSION.SDK_INT < 23) {
            Log.i("BiliWaveVideo", "state=$playbackState positionMs=$currentPosition")
        }
        when (playbackState) {
            Player.STATE_IDLE -> {}
            Player.STATE_BUFFERING -> mPlayerEventListener?.onBuffering()
            Player.STATE_READY -> mPlayerEventListener?.onReady()
            Player.STATE_ENDED -> mPlayerEventListener?.onEnd()
        }
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        outputFrameRate.reset()
    }

    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        if (!playWhenReady) {
            collectOutputFrames = false
            outputFrameRate.reset()
            mPlayerEventListener?.onPause()
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        // BUFFERING 同样会暂时变成 false；保留样本，恢复输出后的间隔才能反映卡顿。
        collectOutputFrames = isPlaying
        if (isPlaying) mPlayerEventListener?.onPlay()
    }

    override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) {
        mPlayerEventListener?.onSeekBack(seekBackIncrementMs)
    }

    override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) {
        mPlayerEventListener?.onSeekForward(seekForwardIncrementMs)
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        Log.i("BiliWaveVideo", "size=${videoSize.width}x${videoSize.height} sar=${videoSize.pixelWidthHeightRatio}")
        mPlayerEventListener?.onVideoSizeChanged(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio)
    }

    /** 同一视频输出采样供点播与直播诊断复用，不代表面板最终显示帧率。 */
    val outputFrameRateInfo: String
        get() {
            val frameRate = outputFrameRate.snapshot(System.nanoTime())
            val average = frameRate?.let { String.format(Locale.ROOT, "%.1f", it.averageFps) } ?: "--"
            val low = frameRate?.let { String.format(Locale.ROOT, "%.1f", it.lowOnePercentFps) } ?: "--"
            return "输出帧率 (近10s): Avg=$average FPS / 1% Low=$low FPS"
        }

    override val debugInfo: String
        get() {
            val counters = mPlayer?.videoDecoderCounters
            counters?.ensureUpdated()
            return """
                player: ${androidx.media3.common.MediaLibraryInfo.VERSION_SLASHY}
                time: ${currentPosition.formatMinSec()} / ${duration.formatMinSec()}
                speed: ${speed}x
                buffered: $bufferedPercentage%
                resolution: ${mPlayer?.videoSize?.width} x ${mPlayer?.videoSize?.height}
                audio: ${mPlayer?.audioFormat?.bitrate ?: 0} kbps
                video codec: ${mPlayer?.videoFormat?.sampleMimeType ?: "null"}
                video decoder: $videoDecoderName
                sample aspect: ${mPlayer?.videoSize?.pixelWidthHeightRatio ?: 1f}
                $outputFrameRateInfo
                frames: rendered=${counters?.renderedOutputBufferCount ?: 0}, dropped=${counters?.droppedBufferCount ?: 0}
                audio codec: ${mPlayer?.audioFormat?.sampleMimeType ?: "null"} ($audioRendererName)
                """.trimIndent()
        }

    /** 当前活跃的音频渲染器名称（如 "OMX.google.aac.decoder"）。 */
    val audioRendererName: String
        get() = findAudioRendererName()

    private fun findAudioRendererName(): String {
        val rendererCount = mPlayer?.rendererCount ?: return "UnknownRenderer"
        for (i in 0 until rendererCount) {
            val renderer = mPlayer!!.getRenderer(i)
            if (renderer.trackType == C.TRACK_TYPE_AUDIO && renderer.state == Renderer.STATE_STARTED) {
                return renderer.name
            }
        }
        return "UnknownRenderer"
    }

    override val videoWidth: Int
        get() = mPlayer?.videoSize?.width ?: 0
    override val videoHeight: Int
        get() = mPlayer?.videoSize?.height ?: 0

    override fun onPlayerError(error: PlaybackException) {
        drmErrorMessage(error.errorCode)?.let {
            mPlayerEventListener?.onError(WidevinePlaybackException(it))
            return
        }
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            tryRecoverBehindLiveWindow(error)
            return
        }
        // 解码器无法处理当前格式：上报专用信号，交由上层尝试回退编码/画质
        if (isVideoDecodeError(error.errorCode)) {
            mPlayerEventListener?.onVideoDecodeUnsupported()
            return
        }
        mPlayerEventListener?.onError(error)
    }

    /**
     * BEHIND_LIVE_WINDOW 两级恢复 + 频率限制（参考 blbl `tryRecoverBehindLiveWindow`）。
     *
     * - 第 1 次：`seekToDefaultPosition()` + `prepare()`（轻量恢复）
     * - 第 2 次：`stop()` + 重新 `setMediaSource()` + `prepare()`（重建 MediaSource）
     * - 超过 2 次（15 秒窗口内）：上报 error，不再自行恢复
     *
     * 频率限制：15 秒滑动窗口内最多 2 次，最小间隔 1.2 秒。
     */
    private fun tryRecoverBehindLiveWindow(error: PlaybackException) {
        val player =
            mPlayer ?: run {
                mPlayerEventListener?.onError(error)
                return
            }
        val nowMs = android.os.SystemClock.elapsedRealtime()

        // 重置窗口（超过 15 秒或首次）
        if (behindLiveWindowWindowStartAtMs <= 0L ||
            nowMs - behindLiveWindowWindowStartAtMs > BEHIND_LIVE_WINDOW_RECOVER_WINDOW_MS
        ) {
            behindLiveWindowWindowStartAtMs = nowMs
            behindLiveWindowRecoverCount = 0
        }

        // 最小间隔检查（防紧密循环）
        if (nowMs - behindLiveWindowLastRecoverAtMs < BEHIND_LIVE_WINDOW_RECOVER_MIN_INTERVAL_MS) {
            return
        }

        // 超过最大恢复次数，上报 error
        if (behindLiveWindowRecoverCount >= BEHIND_LIVE_WINDOW_MAX_RECOVERS) {
            mPlayerEventListener?.onError(error)
            return
        }

        behindLiveWindowRecoverCount++
        behindLiveWindowLastRecoverAtMs = nowMs

        if (behindLiveWindowRecoverCount == 1) {
            // 第 1 次：轻量恢复 — seekToDefaultPosition + prepare
            player.seekToDefaultPosition()
            player.prepare()
        } else {
            // 第 2 次：重建 MediaSource — stop + setMediaSource + prepare
            mMediaSource?.let { source ->
                player.stop()
                player.setMediaSource(source)
                player.prepare()
            } ?: run {
                // 无 MediaSource 可重建，直接上报
                mPlayerEventListener?.onError(error)
            }
        }
    }
}

/**
 * 剥离 `#EXT-X-START` 标签的 HLS Playlist 解析器工厂。
 *
 * B 站直播 HLS playlist 包含 `#EXT-X-START` 标签，ExoPlayer 解析后
 * 会错误计算直播窗口的起始位置，导致播放几秒后触发
 * [PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW]。
 * 此工厂创建的解析器会在交给 ExoPlayer 默认解析器之前将该标签过滤掉。
 */
@OptIn(UnstableApi::class)
private class ExtXStartStrippingHlsPlaylistParserFactory(
    private val delegate: HlsPlaylistParserFactory = DefaultHlsPlaylistParserFactory(),
) : HlsPlaylistParserFactory {
    override fun createPlaylistParser(): ParsingLoadable.Parser<HlsPlaylist> =
        ExtXStartStrippingParser(delegate.createPlaylistParser())

    override fun createPlaylistParser(
        multivariantPlaylist: HlsMultivariantPlaylist,
        previousMediaPlaylist: HlsMediaPlaylist?,
    ): ParsingLoadable.Parser<HlsPlaylist> =
        ExtXStartStrippingParser(
            delegate.createPlaylistParser(multivariantPlaylist, previousMediaPlaylist),
        )
}

/**
 * 解析 HLS playlist 时剥离 `#EXT-X-START` 行。
 */
@OptIn(UnstableApi::class)
private class ExtXStartStrippingParser(
    private val delegate: ParsingLoadable.Parser<HlsPlaylist>,
) : ParsingLoadable.Parser<HlsPlaylist> {
    override fun parse(
        uri: android.net.Uri,
        inputStream: InputStream,
    ): HlsPlaylist {
        val bytes = inputStream.readBytes()
        val text = String(bytes, Charsets.UTF_8)
        if (!text.contains("#EXT-X-START", ignoreCase = true)) {
            return delegate.parse(uri, ByteArrayInputStream(bytes))
        }
        val filtered =
            text
                .lineSequence()
                .filterNot { it.trimStart().startsWith("#EXT-X-START", ignoreCase = true) }
                .joinToString("\n")
        return delegate.parse(uri, ByteArrayInputStream(filtered.toByteArray(Charsets.UTF_8)))
    }
}

/**
 * 是否为视频解码能力相关错误（可尝试换编码 / 降画质重试）。
 *
 * 覆盖解码器初始化失败、查询失败、解码失败、格式超出能力、格式不支持；
 * 其余错误（网络、解析容器等）交由普通 [VideoPlayerListener.onError] 处理。
 */
internal fun isVideoDecodeError(errorCode: Int): Boolean =
    when (errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> true

        else -> false
    }
