package dev.frost819.newbv.app.ui.screen.player

import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.player.BvVideoPlayer
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.impl.exo.ExoMediaPlayer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 验证实际 Android PlayerView 视口与手动/自动比例切换，避免视频被默认拉伸。 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerViewportTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var player: ExoMediaPlayer

    @Before
    fun setUp() {
        rule.runOnUiThread {
            player = ExoMediaPlayer(rule.activity, VideoPlayerOptions(), OkHttpClient())
        }
    }

    @After
    fun tearDown() {
        rule.runOnUiThread { player.release() }
    }

    private fun findPlayer(view: View): PlayerView? {
        if (view is PlayerView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) findPlayer(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    @Test
    fun defaultViewportUsesNativeFitInsideWholeContainer() {
        rule.setContent {
            Box(Modifier.size(360.dp, 240.dp)) { BvVideoPlayer(videoPlayer = player) }
        }
        rule.runOnIdle {
            val view = requireNotNull(findPlayer(rule.activity.window.decorView))
            val density = rule.activity.resources.displayMetrics.density
            assertThat(view.resizeMode).isEqualTo(AspectRatioFrameLayout.RESIZE_MODE_FIT)
            assertThat(view.width / density).isWithin(1f).of(360f)
            assertThat(view.height / density).isWithin(1f).of(240f)
        }
    }

    @Test
    fun textureViewportUsesTextureViewAndPreservesNativeFit() {
        rule.setContent { BvVideoPlayer(videoPlayer = player, useTextureView = true) }

        rule.runOnIdle {
            val view = requireNotNull(findPlayer(rule.activity.window.decorView))
            assertThat(view.videoSurfaceView).isInstanceOf(TextureView::class.java)
            assertThat(view.resizeMode).isEqualTo(AspectRatioFrameLayout.RESIZE_MODE_FIT)
            assertThat(view.player).isSameInstanceAs(player.mPlayer)
            assertThat(view.useController).isFalse()
        }
    }

    @Test
    fun changingSurfaceTypeRecreatesViewsAndDetachesPreviousPlayerBindings() {
        val useTextureView = mutableStateOf(false)
        lateinit var originalSurfaceView: PlayerView
        lateinit var textureView: PlayerView
        rule.setContent { BvVideoPlayer(videoPlayer = player, useTextureView = useTextureView.value) }

        rule.runOnIdle {
            originalSurfaceView = requireNotNull(findPlayer(rule.activity.window.decorView))
            assertThat(originalSurfaceView.videoSurfaceView).isInstanceOf(SurfaceView::class.java)
            assertThat(originalSurfaceView.player).isSameInstanceAs(player.mPlayer)
            useTextureView.value = true
        }
        rule.runOnIdle {
            textureView = requireNotNull(findPlayer(rule.activity.window.decorView))
            assertThat(textureView).isNotSameInstanceAs(originalSurfaceView)
            assertThat(textureView.videoSurfaceView).isInstanceOf(TextureView::class.java)
            assertThat(textureView.player).isSameInstanceAs(player.mPlayer)
            assertThat(textureView.resizeMode).isEqualTo(AspectRatioFrameLayout.RESIZE_MODE_FIT)
            assertThat(originalSurfaceView.player).isNull()
            assertThat(originalSurfaceView.isAttachedToWindow).isFalse()
            useTextureView.value = false
        }
        rule.runOnIdle {
            val restored = requireNotNull(findPlayer(rule.activity.window.decorView))
            assertThat(restored).isNotSameInstanceAs(originalSurfaceView)
            assertThat(restored).isNotSameInstanceAs(textureView)
            assertThat(restored.videoSurfaceView).isInstanceOf(SurfaceView::class.java)
            assertThat(restored.player).isSameInstanceAs(player.mPlayer)
            assertThat(restored.resizeMode).isEqualTo(AspectRatioFrameLayout.RESIZE_MODE_FIT)
            assertThat(textureView.player).isNull()
            assertThat(textureView.isAttachedToWindow).isFalse()
            assertThat(originalSurfaceView.player).isNull()
        }
    }

    @Test
    fun returningFromManualRatioRestoresFitOnExistingPlayerView() {
        val stretch = mutableStateOf(false)
        rule.setContent { BvVideoPlayer(videoPlayer = player, stretchToFill = stretch.value) }
        rule.runOnIdle { stretch.value = true }
        rule.runOnIdle {
            assertThat(requireNotNull(findPlayer(rule.activity.window.decorView)).resizeMode)
                .isEqualTo(AspectRatioFrameLayout.RESIZE_MODE_FILL)
            stretch.value = false
        }
        rule.runOnIdle {
            assertThat(requireNotNull(findPlayer(rule.activity.window.decorView)).resizeMode)
                .isEqualTo(AspectRatioFrameLayout.RESIZE_MODE_FIT)
        }
    }
}
