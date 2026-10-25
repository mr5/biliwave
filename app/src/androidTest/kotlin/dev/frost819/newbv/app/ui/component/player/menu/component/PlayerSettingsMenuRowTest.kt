package dev.frost819.newbv.app.ui.component.player.menu.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证活动播放器设置行的固定列与长文案布局，防止不同选项类型再次错位。 */
@RunWith(AndroidJUnit4::class)
class PlayerSettingsMenuRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setRows(content: @Composable () -> Unit) {
        composeRule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.width(220.dp).padding(7.dp), content = { content() })
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun part(
        row: String,
        part: String,
    ): SemanticsNodeInteraction =
        composeRule.onNode(
            hasTestTag("player_settings_row_$part") and hasAnyAncestor(hasTestTag(row)),
            useUnmergedTree = true,
        )

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun textStart(node: SemanticsNodeInteraction): Float =
        node.fetchSemanticsNode().boundsInRoot.left + textLayout(node).getLineLeft(0)

    @Test
    fun plain_checked_and_unchecked_labels_share_the_same_left_column() {
        setRows {
            PlayerSettingsMenuRow("普通链接", onClick = {}, modifier = Modifier.testTag("plain"))
            PlayerSettingsMenuRow("已选择", onClick = {}, modifier = Modifier.testTag("checked"), checked = true)
            PlayerSettingsMenuRow("未选择", onClick = {}, modifier = Modifier.testTag("unchecked"), checked = false)
        }

        val expectedStart = textStart(part("plain", "label"))
        for (row in listOf("checked", "unchecked")) {
            assertThat(textStart(part(row, "label"))).isWithin(0.5f).of(expectedStart)
        }
        val markerWidths =
            listOf("plain", "checked", "unchecked").map {
                part(it, "marker").fetchSemanticsNode().boundsInRoot.width
            }
        assertThat(markerWidths.first()).isGreaterThan(0f)
        markerWidths.drop(1).forEach { assertThat(it).isWithin(0.5f).of(markerWidths.first()) }
    }

    @Test
    fun values_keep_the_same_right_edge_with_or_without_submenu_arrow() {
        setRows {
            PlayerSettingsMenuRow(
                "普通值",
                onClick = {},
                modifier = Modifier.testTag("plain"),
                value = "短值",
            )
            PlayerSettingsMenuRow(
                "子菜单值",
                onClick = {},
                modifier = Modifier.testTag("submenu"),
                value = "较长的值",
                submenu = true,
            )
        }

        val plainValue = part("plain", "value").fetchSemanticsNode().boundsInRoot
        val submenuValue = part("submenu", "value").fetchSemanticsNode().boundsInRoot
        assertThat(plainValue.right).isWithin(0.5f).of(submenuValue.right)
        val plainArrow = part("plain", "arrow").fetchSemanticsNode().boundsInRoot
        val submenuArrow = part("submenu", "arrow").fetchSemanticsNode().boundsInRoot
        assertThat(plainArrow.left).isWithin(0.5f).of(submenuArrow.left)
        assertThat(plainArrow.width).isWithin(0.5f).of(submenuArrow.width)
        assertThat(plainArrow.width).isGreaterThan(0f)
    }

    @Test
    fun long_value_is_ellipsized_without_overlapping_label_arrow_or_row_edge() {
        setRows {
            PlayerSettingsMenuRow(
                "防遮挡选项",
                onClick = {},
                modifier = Modifier.testTag("long"),
                value = "非常长的值用于验证它不会挤掉标签或者遮挡右侧箭头也不会超出面板",
                submenu = true,
            )
        }

        val label = part("long", "label")
        val value = part("long", "value")
        value.assertIsDisplayed()
        val labelBounds = label.fetchSemanticsNode().boundsInRoot
        val valueBounds = value.fetchSemanticsNode().boundsInRoot
        val arrowBounds = part("long", "arrow").fetchSemanticsNode().boundsInRoot
        val rowBounds = composeRule.onNodeWithTag("long").fetchSemanticsNode().boundsInRoot
        assertThat(labelBounds.width).isGreaterThan(0f)
        assertThat(labelBounds.right).isAtMost(valueBounds.left)
        assertThat(valueBounds.right).isAtMost(arrowBounds.left)
        assertThat(arrowBounds.right).isAtMost(rowBounds.right)
        val layout = textLayout(value)
        assertThat(layout.lineCount).isEqualTo(1)
        assertThat(layout.isLineEllipsized(0)).isTrue()
    }

    @Test
    fun description_text_starts_at_the_same_column_as_the_main_label() {
        setRows {
            PlayerSettingsMenuRow(
                "兼容画面输出",
                onClick = {},
                modifier = Modifier.testTag("described"),
                checked = true,
                description = "部分电视竖屏画面变形时使用，这是可以换行的辅助说明",
            )
        }

        val label = part("described", "label")
        val description = part("described", "description")
        description.assertIsDisplayed()
        // 子节点 tag 在 padding 内，结合实际文字布局比较起点，不比较外层含留白的边界。
        assertThat(textStart(description)).isWithin(0.5f).of(textStart(label))
        assertThat(description.fetchSemanticsNode().boundsInRoot.top)
            .isAtLeast(label.fetchSemanticsNode().boundsInRoot.bottom)
    }
}
