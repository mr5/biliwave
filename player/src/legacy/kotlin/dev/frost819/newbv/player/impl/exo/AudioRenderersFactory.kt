package dev.frost819.newbv.player.impl.exo

import android.content.Context
import android.os.Build
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil

/**
 * Android 5 的部分系统 AAC 软解码器会一直占用 CPU 且不输出 PCM，也不会报错触发重试。
 * 只对首选该解码器的设备提前接管普通 AAC，保留厂商解码器、加密音轨和视频的原有路径。
 */
@OptIn(UnstableApi::class)
internal class AudioRenderersFactory(
    context: Context,
    private val enableFfmpegAudioRenderer: Boolean,
) : DefaultRenderersFactory(context) {
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M && mediaCodecSelector.prefersGoogleAac()) {
            out.add(AacOnlyRenderer(FfmpegAudioRenderer(eventHandler, eventListener, audioSink)))
        }
        // 仅对音频启用用户选择的后备扩展，避免 Media3 自动注册 FFmpeg 的实验性视频渲染器。
        super.buildAudioRenderers(
            context,
            if (enableFfmpegAudioRenderer) EXTENSION_RENDERER_MODE_ON else EXTENSION_RENDERER_MODE_OFF,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
    }

    private fun MediaCodecSelector.prefersGoogleAac(): Boolean =
        try {
            getDecoderInfos(MimeTypes.AUDIO_AAC, false, false).firstOrNull()?.name == "OMX.google.aac.decoder"
        } catch (_: MediaCodecUtil.DecoderQueryException) {
            false
        }
}

@OptIn(UnstableApi::class)
private class AacOnlyRenderer(
    renderer: Renderer,
) : ForwardingRenderer(renderer) {
    private val aacCapabilities =
        object : RendererCapabilities by renderer.capabilities {
            override fun supportsFormat(format: Format): Int =
                if (format.sampleMimeType == MimeTypes.AUDIO_AAC && format.cryptoType == C.CRYPTO_TYPE_NONE) {
                    renderer.capabilities.supportsFormat(format)
                } else {
                    RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
                }
        }

    override fun getCapabilities(): RendererCapabilities = aacCapabilities
}
