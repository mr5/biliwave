package dev.frost819.newbv.player

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import dev.frost819.newbv.player.impl.exo.AudioRenderersFactory
import dev.frost819.newbv.player.impl.exo.TrackCdnInterceptor
import okhttp3.OkHttpClient
import org.conscrypt.Conscrypt
import java.security.GeneralSecurityException
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager

/** 兼容版装在新版设备上时仍优先使用平台实现。 */
@OptIn(UnstableApi::class)
internal object PlaybackPlatform {
    // 不注册全局 Provider，其他 HTTP 客户端仍由系统管理。原生库不可用时保留平台 TLS。
    fun tlsContext(managers: Array<TrustManager>): SSLContext {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            try {
                if (Conscrypt.isAvailable()) {
                    return SSLContext.getInstance("TLS", Conscrypt.newProvider()).apply { init(null, managers, null) }
                }
            } catch (error: GeneralSecurityException) {
                Log.w("BiliWaveNetwork", "Using platform TLS", error)
            } catch (error: LinkageError) {
                Log.w("BiliWaveNetwork", "Using platform TLS", error)
            }
        }
        return SSLContext.getInstance("TLS").apply { init(null, managers, null) }
    }

    fun renderers(
        context: Context,
        enableExtensions: Boolean,
    ): DefaultRenderersFactory =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || enableExtensions) {
            AudioRenderersFactory(context, enableExtensions)
        } else {
            DefaultRenderersFactory(context)
        }

    fun trackClient(
        client: OkHttpClient,
        candidates: List<String>,
    ): OkHttpClient = client.newBuilder().addInterceptor(TrackCdnInterceptor(candidates)).build()
}
