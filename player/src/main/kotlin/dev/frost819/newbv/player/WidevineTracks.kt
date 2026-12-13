package dev.frost819.newbv.player

import android.media.MediaDrm
import android.os.Build
import androidx.media3.common.C
import dev.frost819.newbv.biliapi.entity.WidevineInit

/** 切换清晰度、音轨和 CDN 时须与当前资源一起传递。 */
data class WidevineTracks(
    val video: WidevineInit?,
    val audio: WidevineInit?,
) {
    companion object {
        fun from(
            video: WidevineInit?,
            audio: WidevineInit?,
        ): WidevineTracks? = if (video == null && audio == null) null else WidevineTracks(video, audio)
    }
}

class WidevinePlaybackException(
    message: String,
) : IllegalStateException(message)

/** 仅在 App 影视取流的 IO 线程读取当前设备能力，不触发开会话或证书申请。 */
fun deviceWidevineLevel(): Int = readWidevineLevel { MediaDrm(C.WIDEVINE_UUID) }

internal fun readWidevineLevel(create: () -> MediaDrm): Int =
    try {
        withWidevine(create) { level() }
    } catch (_: android.media.UnsupportedSchemeException) {
        0
    } catch (_: RuntimeException) {
        0
    }

internal fun MediaDrm.level(): Int =
    when (getPropertyString("securityLevel")) {
        "L1" -> 1
        "L2" -> 2
        "L3" -> 3
        else -> 0
    }

@Suppress("DEPRECATION")
internal inline fun <T> withWidevine(
    create: () -> MediaDrm,
    action: MediaDrm.() -> T,
): T {
    val drm = create()
    return try {
        drm.action()
    } finally {
        if (Build.VERSION.SDK_INT >= 28) drm.close() else drm.release()
    }
}
