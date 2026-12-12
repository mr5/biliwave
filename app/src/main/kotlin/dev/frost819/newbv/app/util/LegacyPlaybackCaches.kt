package dev.frost819.newbv.app.util

import android.util.Log
import coil3.memory.MemoryCache
import com.kuaishou.akdanmaku.ui.DanmakuPlayer
import java.util.WeakHashMap

/** 仅 Android 5 注册。弱引用避免应用进程延长播放器和单个视频预览的生命周期。 */
internal object LegacyPlaybackCaches {
    private val previews = WeakHashMap<VideoShotImageCache, Unit>()
    private val players = WeakHashMap<DanmakuPlayer, Unit>()

    @Volatile
    var covers: MemoryCache? = null

    @Synchronized
    fun track(cache: VideoShotImageCache) {
        previews[cache] = Unit
    }

    @Synchronized
    fun track(player: DanmakuPlayer) {
        players[player] = Unit
    }

    @Synchronized
    fun trim() {
        val bytes = covers?.size
        covers?.clear()
        previews.keys.toList().forEach { it.trim() }
        players.keys.toList().forEach { it.trimIdleCaches() }
        Log.i("BiliWaveMemory", "trim covers=$bytes->${covers?.size} previews=${previews.size} players=${players.size}")
    }
}
