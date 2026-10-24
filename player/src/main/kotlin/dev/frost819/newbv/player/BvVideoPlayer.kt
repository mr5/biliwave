package dev.frost819.newbv.player

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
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
 * @param useTextureView 是否使用经 UI 层合成的兼容输出；默认使用 SurfaceView 保留电视原生分辨率输出。
 */
@OptIn(UnstableApi::class)
@Composable
fun BvVideoPlayer(
    modifier: Modifier = Modifier,
    videoPlayer: AbstractVideoPlayer?,
    stretchToFill: Boolean = false,
    useTextureView: Boolean = false,
) {
    if (videoPlayer is ExoMediaPlayer) {
        // surface_type 仅在 PlayerView 构造时读取，切换输出类型必须重建 View。
        key(useTextureView) {
            AndroidView(
                modifier = modifier.fillMaxSize(),
                factory = { ctx ->
                    val playerView =
                        if (useTextureView) {
                            LayoutInflater.from(ctx).inflate(R.layout.bv_player_texture_view, null, false) as PlayerView
                        } else {
                            PlayerView(ctx)
                        }
                    playerView.apply {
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
}
