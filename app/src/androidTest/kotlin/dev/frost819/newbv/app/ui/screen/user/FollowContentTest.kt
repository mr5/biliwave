package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.viewmodel.user.FollowUiState
import dev.frost819.newbv.biliapi.entity.user.FollowedUser
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实关注页展示的加载、空列表、可重试错误及窗口就绪后的初始焦点。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FollowContentTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun loadingDisplaysProgressAndPreservesHeaderBackAction() {
        var backs = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                FollowContent(FollowUiState(mid = 20, loading = true), rememberFocusSaver(), { backs++ }, {}, {})
            }
        }

        rule.onNodeWithTag("follow_loading").assertIsDisplayed()
        rule.onNodeWithText("关注列表").assertIsDisplayed()
        rule.onNodeWithText("还没有关注任何 UP 主").assertDoesNotExist()
        rule
            .onNodeWithTag("follow_back")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(backs).isEqualTo(1) }
    }

    @Test
    fun emptyListExplainsTheStateAndFocusesAnAvailableBackAction() {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                FollowContent(FollowUiState(mid = 20), rememberFocusSaver(), {}, {}, {})
            }
        }

        rule.onNodeWithText("还没有关注任何 UP 主").assertIsDisplayed()
        waitForFocus("follow_back")
        rule.onNodeWithTag("follow_loading").assertDoesNotExist()
    }

    @Test
    fun failureHasARealRetryActionAndSuccessfulReloadFocusesTheUserCard() {
        var retries = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                var state by remember { mutableStateOf(FollowUiState(mid = 20, error = true)) }
                FollowContent(
                    state,
                    rememberFocusSaver(),
                    onBack = {},
                    onRetry = {
                        retries++
                        state = FollowUiState(mid = 20, users = listOf(FollowedUser(88, "真实UP", "", "")))
                    },
                    onUserClick = {},
                )
            }
        }
        rule.onNodeWithText("关注列表加载失败").assertIsDisplayed()
        waitForFocus("follow_retry")
        rule.onNodeWithTag("follow_retry").performKeyInput { pressKey(Key.DirectionCenter) }
        waitForFocus("follow_user_88")
        rule.onNodeWithText("真实UP").assertIsDisplayed()
        rule.runOnIdle { assertThat(retries).isEqualTo(1) }
    }

    private fun waitForFocus(tag: String) {
        rule.waitUntil(5_000L) {
            runCatching {
                rule
                    .onNodeWithTag(
                        tag,
                    ).fetchSemanticsNode()
                    .config[SemanticsProperties.Focused]
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(tag).assertIsFocused().assertIsDisplayed()
    }
}
