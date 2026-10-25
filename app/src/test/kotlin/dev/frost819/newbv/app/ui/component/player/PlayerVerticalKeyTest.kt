package dev.frost819.newbv.app.ui.component.player

import androidx.compose.ui.input.key.Key
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 默认上下键契约；其它遥控和媒体按键交还原处理路径。 */
class PlayerVerticalKeyTest {
    @Test
    fun `up opens controls and down opens details for both player controllers`() {
        val actions = mutableListOf<String>()
        listOf(Key.DirectionUp, Key.DirectionDown).forEach { key ->
            assertThat(
                handlePlayerVerticalKey(key, { actions += "controls" }, { actions += "details" }),
            ).isTrue()
        }
        assertThat(actions).containsExactly("controls", "details").inOrder()
    }

    @Test
    fun `other navigation and media keys retain their existing handling`() {
        var calls = 0
        listOf(
            Key.DirectionLeft,
            Key.DirectionRight,
            Key.DirectionCenter,
            Key.Back,
            Key.Menu,
            Key.MediaPlayPause,
            Key.MediaPlay,
            Key.MediaPause,
            Key.MediaRewind,
            Key.MediaFastForward,
        ).forEach { key ->
            assertThat(handlePlayerVerticalKey(key, { calls++ }, { calls++ })).isFalse()
        }
        assertThat(calls).isEqualTo(0)
    }
}
