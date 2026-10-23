package dev.frost819.newbv.app.ui.screen.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaChild
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntrance
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaParent
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 分类保持服务端ID与文字导航，验证横排末项及真实筛选回调。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LiveAreaSelectorTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun finalParentCategoryRemainsReachableWithDpadSelection() {
        var selection: Pair<Int, Int>? = null
        rule.setContent {
            BVTheme {
                LiveAreaSelector(
                    (1..20).map { LiveAreaParent(it, "分类$it") },
                    0,
                    0,
                    rememberFocusSaver(),
                    { parent, area -> selection = parent to area },
                )
            }
        }
        rule.onNodeWithTag("live_parent_categories").performScrollToNode(hasText("分类20"))
        rule.onNodeWithText("分类20").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithText("分类20").performKeyInput { pressKey(Key.DirectionCenter) }
        assertThat(selection).isEqualTo(20 to 0)
    }

    @Test
    fun recommendedChildRetainsRecommendedCategoryAndUsesServerChildId() {
        var selection: Pair<Int, Int>? = null
        rule.setContent {
            BVTheme {
                LiveAreaSelector(
                    listOf(
                        LiveAreaParent(
                            10,
                            "游戏",
                            listOf(
                                LiveAreaChild("9", "策略", pic = "https://example.com/server-icon.png", hotStatus = 0),
                            ),
                        ),
                    ),
                    0,
                    0,
                    rememberFocusSaver(),
                    { parent, area -> selection = parent to area },
                    recommendedAreas = listOf(LiveAreaEntrance(1, "颜值", 145, 1), LiveAreaEntrance(2, "策略", 9, 10)),
                )
            }
        }
        rule.onNodeWithText("颜值").assertIsDisplayed()
        rule.onNodeWithTag("live_child_0_0").assertDoesNotExist()
        rule.onNodeWithText("策略").assertIsDisplayed().performClick()
        assertThat(selection).isEqualTo(0 to 9)
    }

    @Test
    fun focusedChildUsesOnlyRedUnderlineAndDpadCanSelectFirstRecommendedEntry() {
        val background = Color(0xFF223344)
        var selection: Pair<Int, Int>? = null
        rule.setContent {
            var child by remember { mutableIntStateOf(145) }
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                Box(Modifier.fillMaxSize().background(background)) {
                    LiveAreaSelector(
                        areas = listOf(LiveAreaParent(10, "游戏", listOf(LiveAreaChild("9", "策略", hotStatus = 0)))),
                        selectedParentId = 0,
                        selectedAreaId = child,
                        focusSaver = rememberFocusSaver(),
                        onSelectArea = { parent, area ->
                            selection = parent to area
                            child = area
                        },
                        recommendedAreas = listOf(LiveAreaEntrance(1, "颜值", 145, 1), LiveAreaEntrance(2, "策略", 9, 10)),
                    )
                }
            }
        }
        rule
            .onNodeWithTag("live_child_0_9")
            .performClick()
            .assertIsFocused()
            .assertIsSelected()
        val focused = rule.onNodeWithTag("live_child_0_9").captureToImage().toPixelMap()
        // Top-center is inside any pill, clear of glyphs and the underline.
        assertThat(focused[focused.width / 2, 3]).isEqualTo(background)
        val underlineNode = rule.onNodeWithTag("live_child_0_9_underline", useUnmergedTree = true)
        underlineNode.assertIsDisplayed()
        val lineBounds = underlineNode.fetchSemanticsNode().boundsInRoot
        val childBounds = rule.onNodeWithTag("live_child_0_9").fetchSemanticsNode().boundsInRoot
        assertThat(lineBounds.width).isGreaterThan(0f)
        assertThat(lineBounds.height).isGreaterThan(0f)
        assertThat(lineBounds.top).isAtLeast(childBounds.top)
        assertThat(lineBounds.bottom).isAtMost(childBounds.bottom)
        val underline = underlineNode.captureToImage().toPixelMap()
        assertThat(underline[underline.width / 2, underline.height / 2]).isEqualTo(Color(0xFFFF6BA8))
        rule.onNodeWithTag("live_child_0_9").performKeyInput { pressKey(Key.DirectionLeft) }
        rule.onNodeWithTag("live_child_0_145").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithTag("live_child_0_145").assertIsSelected()
        assertThat(selection).isEqualTo(0 to 145)
    }

    @Test
    fun missingRecommendedEntrancesNeverDisplayCatalogChildrenAndRetryRemainsReal() {
        var retries = 0
        rule.setContent {
            BVTheme {
                LiveAreaSelector(
                    areas = listOf(LiveAreaParent(10, "游戏", listOf(LiveAreaChild("9", "不属于推荐的目录子区")))),
                    selectedParentId = 0,
                    selectedAreaId = 0,
                    focusSaver = rememberFocusSaver(),
                    onSelectArea = { _, _ -> },
                    recommendedAreasError = true,
                    onRetryRecommended = { retries++ },
                )
            }
        }
        rule.onNodeWithText("不属于推荐的目录子区").assertDoesNotExist()
        rule.onNodeWithTag("live_child_0_0").assertDoesNotExist()
        rule.onNodeWithTag("live_recommended_retry").assertIsDisplayed().performClick()
        rule.runOnIdle { assertThat(retries).isEqualTo(1) }
    }

    @Test
    fun lastChildCategoryIsReachableAndAllCategoryCanBeRestored() {
        var selection: Pair<Int, Int>? = null
        rule.setContent {
            BVTheme {
                LiveAreaSelector(
                    listOf(
                        LiveAreaParent(
                            10,
                            "游戏",
                            (1..30).map { LiveAreaChild(it.toString(), "子分类$it") },
                        ),
                    ),
                    10,
                    0,
                    rememberFocusSaver(),
                    { parent, area -> selection = parent to area },
                )
            }
        }
        rule.onNodeWithTag("live_child_categories").performScrollToNode(hasText("子分类30"))
        rule.onNodeWithText("子分类30").performClick()
        assertThat(selection).isEqualTo(10 to 30)
        rule.onNodeWithTag("live_child_categories").performScrollToNode(hasText("全部"))
        rule.onNodeWithText("全部").performClick()
        assertThat(selection).isEqualTo(10 to 0)
    }
}
