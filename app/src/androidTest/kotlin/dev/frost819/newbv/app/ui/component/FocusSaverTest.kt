package dev.frost819.newbv.app.ui.component

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.settings.SettingsFocusGroup
import dev.frost819.newbv.app.ui.component.settings.settingsFocusItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证页面返回时恢复目标，以及正常方向移动不会被恢复协程抢走。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FocusSaverTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun leavingCompositionReleasesRequestersAndPreservesTheKey() {
        val saver = FocusSaver(mutableStateOf("second"))
        val visible = mutableStateOf(true)
        composeRule.setContent {
            if (visible.value) FocusRow(saver)
        }
        composeRule.runOnIdle {
            assertThat(saver.requesterCount).isEqualTo(2)
            visible.value = false
        }
        composeRule.runOnIdle {
            assertThat(saver.requesterCount).isEqualTo(0)
            assertThat(saver.savedKeyValue()).isEqualTo("second")
        }
    }

    @Test
    fun inaccessibleSettingFallsBackOnceToNeighbor() {
        var completed = 0
        composeRule.setContent {
            SettingsFocusGroup(initialFocusKey = "disabled", onFocusRestored = { completed++ }) {
                Row {
                    BasicText("不可选", Modifier.settingsFocusItem("disabled"))
                    BasicText("邻项", Modifier.settingsFocusItem("neighbor").focusable())
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("邻项").assertIsFocused()
        composeRule.runOnIdle { assertThat(completed).isEqualTo(1) }
    }

    @Test
    fun restoresSavedTargetAfterAutomaticEntryFocus() {
        val focusSaver = FocusSaver(mutableStateOf("second"))
        composeRule.setContent {
            val firstRequester = remember { FocusRequester() }
            focusSaver.RestoreFocus()
            // 模拟页面挂载时系统先选择第一个可聚焦元素。
            LaunchedEffect(Unit) { firstRequester.requestFocus() }
            FocusRow(focusSaver = focusSaver, firstRequester = firstRequester)
        }

        composeRule.waitUntil(2_000) {
            composeRule.onNodeWithText("第二项").fetchSemanticsNode().config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText("第二项").assertIsFocused()
        composeRule.runOnIdle { assertThat(focusSaver.savedKeyValue()).isEqualTo("second") }
    }

    @Test
    fun directionKeysCanMoveFromTrackedNavigationToUntrackedContent() {
        val focusSaver = FocusSaver(mutableStateOf("first"))
        composeRule.setContent {
            focusSaver.RestoreFocus()
            FocusRow(focusSaver = focusSaver)
        }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule
            .onNodeWithText("第一项")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .assertIsFocused()
        // Send each step separately so pending focus invalidation settles before the next key.
        composeRule.onNodeWithText("第一项").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithText("第二项").assertIsFocused()
        composeRule.onNodeWithText("第二项").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithText("内容入口").assertIsFocused()
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onNodeWithText("内容入口").assertIsFocused()
        composeRule.runOnIdle { assertThat(focusSaver.savedKeyValue()).isEqualTo("second") }
    }

    @Test
    fun remountRestoresLatestRecordedTarget() {
        val focusSaver = FocusSaver(mutableStateOf("first"))
        val visible = mutableStateOf(true)
        composeRule.setContent {
            if (visible.value) {
                focusSaver.RestoreFocus()
                FocusRow(focusSaver = focusSaver)
            }
        }
        composeRule.onNodeWithText("第二项").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.runOnIdle { visible.value = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { visible.value = true }
        composeRule.waitUntil(2_000) {
            composeRule.onNodeWithText("第二项").fetchSemanticsNode().config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText("第二项").assertIsFocused()
    }
}

@Composable
private fun FocusRow(
    focusSaver: FocusSaver,
    firstRequester: FocusRequester? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        BasicText(
            "第一项",
            Modifier
                .then(if (firstRequester != null) Modifier.focusRequester(firstRequester) else Modifier)
                .focusSaverItem(focusSaver, "first")
                .padding(12.dp)
                .focusable(),
        )
        BasicText("第二项", Modifier.focusSaverItem(focusSaver, "second").padding(12.dp).focusable())
        BasicText("内容入口", Modifier.padding(12.dp).focusable())
    }
}
