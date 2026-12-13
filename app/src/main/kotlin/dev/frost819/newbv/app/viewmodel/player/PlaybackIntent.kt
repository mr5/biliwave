package dev.frost819.newbv.app.viewmodel.player

import dev.frost819.newbv.player.AbstractVideoPlayer

/** 换源和缓冲都可能暂时停止输出，不能据此改变用户的播放意图。 */
internal class PlaybackIntent {
    private var foreground = true
    private var userPaused = false
    private var resumePending = false

    fun onBackground(player: AbstractVideoPlayer?) {
        if (!foreground) return
        foreground = false
        resumePending = player?.let { it.playWhenReady || it.isPlaying } == true && !userPaused
        player?.pause()
    }

    fun onForeground(player: AbstractVideoPlayer?) {
        foreground = true
        if (resumePending) startWhenReady(player)
        resumePending = false
    }

    fun pause(player: AbstractVideoPlayer?) {
        userPaused = true
        resumePending = false
        player?.pause()
    }

    fun play(player: AbstractVideoPlayer?) {
        userPaused = false
        startWhenReady(player)
    }

    fun startWhenReady(player: AbstractVideoPlayer?) {
        if (userPaused) return
        if (foreground) player?.start() else resumePending = true
    }

    fun toggle(player: AbstractVideoPlayer) {
        if (player.isPlaying || player.playWhenReady) pause(player) else play(player)
    }
}
