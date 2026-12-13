package dev.frost819.newbv.player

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
