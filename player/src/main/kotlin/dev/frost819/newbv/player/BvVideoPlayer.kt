package dev.frost819.newbv.player

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.frost819.newbv.player.impl.exo.ExoMediaPlayer

/**
 * B 站视频播放器 Composable。
 *
 * 封装 Media3 [PlayerView]，将 [ExoMediaPlayer] 的 ExoPlayer 实例绑定到 UI。
 *
 * @param modifier Compose 修饰符
 * @param videoPlayer 播放器实例，为 null 时不渲染
 * @param stretchToFill 仅用户显式指定宽高比时拉伸；默认保留实际解码画面的比例与像素宽高比。
 */
@OptIn(UnstableApi::class)
@Composable
fun BvVideoPlayer(
    modifier: Modifier = Modifier,
    videoPlayer: AbstractVideoPlayer?,
    stretchToFill: Boolean = false,
) {
    if (videoPlayer is ExoMediaPlayer) {
        AndroidView(
            modifier = modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = videoPlayer.mPlayer
                    resizeMode =
                        if (stretchToFill) {
                            AspectRatioFrameLayout.RESIZE_MODE_FILL
                        } else {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    useController = false
                }
            },
            update = { playerView ->
                playerView.player = videoPlayer.mPlayer
                playerView.resizeMode =
                    if (stretchToFill) {
                        AspectRatioFrameLayout.RESIZE_MODE_FILL
                    } else {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
            },
            onRelease = { playerView ->
                playerView.player = null
            },
        )
    }
}
