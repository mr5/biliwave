package dev.frost819.newbv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import okhttp3.OkHttpClient
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager

/** 主版保持原有的系统 TLS 和 Media3 配置，不依赖 Android 5 兼容库。 */
@OptIn(UnstableApi::class)
internal object PlaybackPlatform {
    fun tlsContext(managers: Array<TrustManager>): SSLContext =
        SSLContext.getInstance("TLS").apply { init(null, managers, null) }

    fun renderers(
        context: Context,
        enableExtensions: Boolean,
    ): DefaultRenderersFactory =
        DefaultRenderersFactory(context).apply {
            if (enableExtensions) setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        }

    fun trackClient(
        client: OkHttpClient,
        candidates: List<String>,
    ): OkHttpClient = client
}
