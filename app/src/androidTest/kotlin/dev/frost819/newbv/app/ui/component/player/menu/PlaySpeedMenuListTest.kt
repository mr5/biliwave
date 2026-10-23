package dev.frost819.newbv.app.ui.component.player.menu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.data.datastore.PlaybackSpeeds
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/**
 * [PlaySpeedMenuList] 的插桩测试。
 *
 * 验证六个预设、规范化常用列表及遥控器实际选择回调。
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class PlaySpeedMenuListTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(
        selectedSpeed: PlaySpeedItem,
        commonSpeeds: List<Float> = PlaybackSpeeds.defaults,
        onSelect: (Float) -> Unit = {},
    ) {
        composeRule.setContent {
            TvMaterialTheme {
                Box(modifier = Modifier.fillMaxSize().width(300.dp)) {
                    PlaySpeedMenuList(
                        currentSelectedPlaySpeedItem = selectedSpeed,
                        onPlaySpeedChange = onSelect,
                        onFocusStateChange = {},
                        commonSpeeds = commonSpeeds,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun displays_allSpeedOptions() {
        setContent(PlaySpeedItem.X1)

        composeRule.onNodeWithText("2.0x").assertIsDisplayed()
        composeRule.onNodeWithText("1.5x").assertIsDisplayed()
        composeRule.onNodeWithText("1.25x").assertIsDisplayed()
        composeRule.onNodeWithText("1.0x").assertIsDisplayed()
        composeRule.onNodeWithText("0.75x").assertIsDisplayed()
        composeRule.onNodeWithText("0.5x").assertIsDisplayed()
    }

    @Test
    fun displays_speeds_when_X2_selected() {
        setContent(PlaySpeedItem.X2)

        composeRule.onNodeWithText("2.0x").assertIsDisplayed()
        composeRule.onNodeWithText("0.5x").assertIsDisplayed()
    }

    @Test
    fun displays_speeds_when_X0_5_selected() {
        setContent(PlaySpeedItem.X0_5)

        composeRule.onNodeWithText("0.5x").assertIsDisplayed()
        composeRule.onNodeWithText("2.0x").assertIsDisplayed()
    }

    @Test
    fun reduced_common_list_keeps_normal_speed_and_can_select_point_seven_five() {
        var selected = 0f
        setContent(PlaySpeedItem.X0_75, listOf(0.75f, 0.75f, Float.NaN)) { selected = it }
        composeRule.onNodeWithText("1.0x").assertIsDisplayed()
        composeRule.onNodeWithText("2.0x").assertDoesNotExist()
        composeRule.onNodeWithText("0.75x").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.onNodeWithText("0.75x").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(selected).isEqualTo(0.75f) }
    }
}
