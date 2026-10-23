package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.viewmodel.home.HomeUiState
import dev.frost819.newbv.biliapi.entity.user.DynamicUpdatedAuthor
import dev.frost819.newbv.biliapi.entity.user.DynamicVideo
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Rule
import org.junit.Test

/** 真正的遥控焦点、横向末端返回与作者数据传递回归。 */
@OptIn(ExperimentalTestApi::class)
class DynamicUpdatedAuthorsTest {
    @get:Rule
    val compose = createComposeRule()

    private var windowInfo: WindowInfo? = null

    private fun waitForFocus(tag: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(tag).assertIsFocused()
    }

    private fun requestAuthorFocus() {
        compose.waitUntil(5_000) { windowInfo?.isWindowFocused == true }
        compose.onNodeWithTag("DynamicAuthor_1").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        waitForFocus("DynamicAuthor_1")
    }

    private val authors = (1L..12L).map { DynamicUpdatedAuthor(it, "作者$it", "https://example.com/$it.jpg", true) }

    @Test
    fun focusBoxContainsAvatarAndNameAndClickPassesCompleteAuthor() {
        val saver = FocusSaver(mutableStateOf(""))
        var selected: DynamicUpdatedAuthor? = null
        compose.setContent {
            windowInfo = LocalWindowInfo.current
            BVTheme(density = 2f) {
                DynamicUpdatedAuthorsRow(authors, saver, { selected = it }, Modifier.width(400.dp))
            }
        }
        requestAuthorFocus()
        val cell = compose.onNodeWithTag("DynamicAuthor_1").getUnclippedBoundsInRoot()
        val avatar = compose.onNodeWithTag("DynamicAuthorAvatar_1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val name = compose.onNodeWithText("作者1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertThat(avatar.top.value - cell.top.value).isAtLeast(8f)
        assertThat(name.left.value - cell.left.value).isAtLeast(10f)
        assertThat(cell.bottom.value - name.bottom.value).isAtLeast(8f)
        compose.onNodeWithTag("DynamicAuthor_1").performClick()
        compose.runOnIdle { assertThat(selected).isEqualTo(authors.first()) }
        compose.onNodeWithTag("DynamicAuthorUnread_1", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun dpadReachesLastAuthorAndRemountRestoresScrolledTarget() {
        val saver = FocusSaver(mutableStateOf(""))
        val visible = mutableStateOf(true)
        compose.setContent {
            windowInfo = LocalWindowInfo.current
            BVTheme(density = 2f) {
                if (visible.value) DynamicUpdatedAuthorsRow(authors, saver, {}, Modifier.width(400.dp))
            }
        }
        requestAuthorFocus()
        for (mid in 1L..11L) {
            compose.onNodeWithTag("DynamicAuthor_$mid").performKeyInput {
                keyDown(Key.DirectionRight)
                keyUp(Key.DirectionRight)
            }
            waitForFocus("DynamicAuthor_${mid + 1}")
            compose.waitForIdle()
        }
        compose.onNodeWithTag("DynamicAuthor_12").assertIsDisplayed().assertIsFocused()
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        compose.runOnIdle { visible.value = true }
        waitForFocus("DynamicAuthor_12")
        compose.onNodeWithTag("DynamicAuthor_12").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun authorsAndVideoExchangeDpadFocusAndRetryDoesNotHideVideo() {
        val saver = FocusSaver(mutableStateOf(""))
        var retries = 0
        val state =
            mutableStateOf(
                HomeUiState(
                    isLogin = true,
                    dynamicHasMore = false,
                    dynamicUpdatedAuthors = authors.take(1),
                    dynamicItems =
                        listOf(
                            DynamicVideo(
                                10,
                                cid = 20,
                                title = "动态视频",
                                cover = "",
                                author = "UP",
                                authorMid = 30,
                                duration = 1,
                                play = 1,
                                danmaku = 1,
                            ),
                        ),
                ),
            )
        compose.setContent {
            windowInfo = LocalWindowInfo.current
            BVTheme(density = 2f) {
                DynamicsContent(state.value, saver, {}, { retries++ }, {}, {}, {}, { _, _ -> }, {})
            }
        }
        requestAuthorFocus()
        compose.onNodeWithTag("DynamicAuthor_1").performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        compose.waitUntil(5_000) { saver.savedKeyValue() == "dynamics_10_0" }
        compose.runOnIdle { assertThat(saver.savedKeyValue()).isEqualTo("dynamics_10_0") }
        compose.onAllNodes(isFocused())[0].performKeyInput {
            keyDown(Key.DirectionUp)
            keyUp(Key.DirectionUp)
        }
        waitForFocus("DynamicAuthor_1")
        compose.runOnIdle { state.value = state.value.copy(dynamicAuthorsError = true) }
        compose.onNodeWithText("作者加载失败，重试").performTouchInput { click() }
        compose.waitUntil(5_000) { retries == 1 }
        compose.runOnIdle { assertThat(retries).isEqualTo(1) }
        compose.onNodeWithText("动态视频").assertIsDisplayed()
    }
}
