package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.core.theme.BVTheme
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 只用虚构 fixture 名称验证分类组件的真实遥控/触摸，不声明实际热门分类或像素验收。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PopularCategorySidebarTest {
    @get:Rule val rule = createComposeRule()
    private val initialItems =
        listOf(
            PopularCategoryItem("a", "分类甲"),
            PopularCategoryItem("b", "分类乙"),
            PopularCategoryItem("c", "分类丙"),
        )
    private val selections = mutableListOf<String>()
    private var entries = 0
    private var leftExits = 0

    private fun focus(label: String) {
        rule.waitUntil(5_000) {
            runCatching { rule.onNode(hasText(label) and isFocused()).isDisplayed() }.getOrDefault(false)
        }
        rule.onNode(hasText(label) and isFocused()).assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        label: String,
        key: Key,
        count: Int = 1,
    ) {
        rule.onNode(hasText(label) and isFocused()).performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    private fun setSidebar(
        items: MutableState<List<PopularCategoryItem>> = mutableStateOf(initialItems),
        width: Int = 210,
        height: Int = 220,
    ) {
        rule.setContent {
            val topRequester = remember { FocusRequester() }
            val entryRequester = remember { FocusRequester() }
            val contentRequester = remember { FocusRequester() }
            val window = LocalWindowInfo.current
            var topLaidOut by remember { mutableStateOf(false) }
            var selected by remember { mutableStateOf("a") }
            BVTheme(density = 2f, reduceMotion = true) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Button(
                        modifier =
                            Modifier
                                .focusRequester(topRequester)
                                .onGloballyPositioned { topLaidOut = true }
                                .onPreviewKeyEvent { event ->
                                    event.key == Key.DirectionDown &&
                                        event.type == KeyEventType.KeyDown &&
                                        entryRequester.requestFocus()
                                },
                        onClick = {},
                    ) { Text("顶部导航") }
                    Row(
                        Modifier.height(height.dp).onKeyEvent { event ->
                            if (event.key == Key.DirectionLeft && event.type == KeyEventType.KeyDown) {
                                leftExits++
                                true
                            } else {
                                false
                            }
                        },
                    ) {
                        PopularCategorySidebar(
                            modifier = Modifier.width(width.dp),
                            items = items.value,
                            selectedId = selected,
                            navFocusRequester = topRequester,
                            entryFocusRequester = entryRequester,
                            focusSaver = rememberFocusSaver(),
                            onSelect = {
                                selections += it
                                selected = it
                            },
                            onEnterContent = {
                                entries++
                                contentRequester.requestFocus()
                            },
                        )
                        Button(
                            modifier =
                                Modifier
                                    .padding(start = 24.dp)
                                    .focusRequester(contentRequester)
                                    .onPreviewKeyEvent { event ->
                                        event.key == Key.DirectionLeft &&
                                            event.type == KeyEventType.KeyDown &&
                                            entryRequester.requestFocus()
                                    },
                            onClick = {},
                        ) { Text("右侧内容") }
                    }
                }
            }
            LaunchedEffect(Unit) {
                snapshotFlow { window.isWindowFocused && topLaidOut }.first { it }
                var accepted = false
                while (!accepted) {
                    withFrameNanos { }
                    accepted = topRequester.requestFocus()
                }
            }
        }
        focus("顶部导航")
    }

    @Test
    fun downSelectsImmediatelyConfirmDoesNotReloadAndRightEntersThenRestoresTheSameCategory() {
        setSidebar()
        press("顶部导航", Key.DirectionDown)
        focus("分类甲")
        press("分类甲", Key.DirectionDown)
        focus("分类乙")
        rule.onNodeWithText("分类乙").assertIsSelected()
        rule.runOnIdle { assertThat(selections).containsExactly("b") }
        press("分类乙", Key.DirectionCenter)
        rule.onNodeWithText("分类乙").assertIsSelected()
        rule.runOnIdle { assertThat(selections).containsExactly("b") }
        press("分类乙", Key.DirectionRight)
        focus("右侧内容")
        rule.runOnIdle { assertThat(entries).isEqualTo(1) }
        press("右侧内容", Key.DirectionLeft)
        focus("分类乙")
        rule.runOnIdle { assertThat(selections).containsExactly("b") }
    }

    @Test
    fun downReachesTheScrollableLastCategoryExtraDownStaysAndFirstUpReturnsToTopNavigation() {
        val many = (0 until 18).map { PopularCategoryItem(if (it == 0) "a" else "id_$it", "分类 $it") }
        setSidebar(items = mutableStateOf(many), height = 160)
        press("顶部导航", Key.DirectionDown)
        focus("分类 0")
        press("分类 0", Key.DirectionDown, 17)
        focus("分类 17")
        press("分类 17", Key.DirectionDown, 2)
        focus("分类 17")
        rule.runOnIdle {
            assertThat(entries).isEqualTo(0)
            assertThat(selections).containsExactlyElementsIn((1..17).map { "id_$it" }).inOrder()
        }
        press("分类 17", Key.DirectionUp, 17)
        focus("分类 0")
        press("分类 0", Key.DirectionUp)
        focus("顶部导航")
    }

    @Test
    fun stableIdKeepsFocusAfterReorderingWidthCanBeOverriddenAndLeftReachesTheOuterBoundary() {
        val items = mutableStateOf(initialItems)
        setSidebar(items, width = 180)
        press("顶部导航", Key.DirectionDown)
        focus("分类甲")
        press("分类甲", Key.DirectionDown)
        focus("分类乙")
        press("分类乙", Key.DirectionCenter)
        val before = rule.onNodeWithText("分类乙").fetchSemanticsNode().boundsInRoot
        rule.runOnIdle { items.value = listOf(initialItems[2], initialItems[0], initialItems[1]) }
        focus("分类乙")
        rule.onNodeWithText("分类乙").assertIsSelected()
        val after = rule.onNodeWithText("分类乙").fetchSemanticsNode().boundsInRoot
        assertThat(after.width).isEqualTo(before.width)
        assertThat(after.top).isGreaterThan(before.top)
        // 180dp 外宽减32dp左、2dp右内边距，主题密度2；外部宽度约束仍优先。
        assertThat(after.width).isWithin(0.1f).of((180f - 34f) * 2f)
        press("分类乙", Key.DirectionLeft)
        focus("分类乙")
        rule.runOnIdle {
            assertThat(leftExits).isEqualTo(1)
            assertThat(selections).containsExactly("b")
        }
    }

    @Test
    fun onePointerTapSelectsAndFocusesTheActualClickedCategoryWithoutAnExtraConfirm() {
        setSidebar()
        rule.onNodeWithText("分类丙").performTouchInput { click() }
        focus("分类丙")
        rule.onNodeWithText("分类丙").assertIsSelected()
        rule.runOnIdle {
            assertThat(selections).containsExactly("c")
            assertThat(entries).isEqualTo(0)
        }
    }
}
