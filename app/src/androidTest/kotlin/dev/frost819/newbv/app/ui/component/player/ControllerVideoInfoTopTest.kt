package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/**
 * [ControllerVideoInfoTop] 的插桩测试。
 *
 * 验证标题和真实视频元数据；独立调用仍支持原有时钟信息。
 */
@RunWith(AndroidJUnit4::class)
class ControllerVideoInfoTopTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(
        title: String,
        clock: Pair<Int, Int>,
        onlineWatching: String = "",
        authorName: String = "",
        playCount: String = "",
        commentCount: String = "",
        publishDate: String = "",
        showClock: Boolean = true,
    ) {
        composeRule.setContent {
            TvMaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    ControllerVideoInfoTop(
                        title = title,
                        clock = clock,
                        onlineWatching = onlineWatching,
                        authorName = authorName,
                        playCount = playCount,
                        commentCount = commentCount,
                        publishDate = publishDate,
                        showClock = showClock,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun displays_title() {
        setContent(title = "测试视频标题", clock = Pair(14, 30))

        composeRule.onNodeWithText("测试视频标题").assertIsDisplayed()
    }

    @Test
    fun displays_clock() {
        setContent(title = "标题", clock = Pair(9, 5))

        composeRule.onNodeWithText("09:05").assertIsDisplayed()
    }

    @Test
    fun displays_clock_midnight() {
        setContent(title = "标题", clock = Pair(0, 0))

        composeRule.onNodeWithText("00:00").assertIsDisplayed()
    }

    @Test
    fun displays_clock_max() {
        setContent(title = "标题", clock = Pair(23, 59))

        composeRule.onNodeWithText("23:59").assertIsDisplayed()
    }

    @Test
    fun displays_title_and_clock_together() {
        setContent(title = "我的视频", clock = Pair(15, 45))

        composeRule.onNodeWithText("我的视频").assertIsDisplayed()
        composeRule.onNodeWithText("15:45").assertIsDisplayed()
    }

    @Test
    fun displays_online_watching_count() {
        setContent(title = "标题", clock = Pair(14, 30), onlineWatching = "9.4万+")

        composeRule.onNodeWithText("9.4万+人正在看").assertIsDisplayed()
    }

    @Test
    fun displays_author_with_online_watching_metadata() {
        setContent(title = "标题", clock = Pair(14, 30), onlineWatching = "28", authorName = "测试 UP 主")

        composeRule.onNodeWithText("测试 UP 主").assertIsDisplayed()
        composeRule.onNodeWithText("28人正在看").assertIsDisplayed()
    }

    @Test
    fun hides_online_watching_when_blank() {
        setContent(title = "标题", clock = Pair(14, 30), onlineWatching = "")

        composeRule.onNodeWithText("人正在看", substring = true).assertDoesNotExist()
    }

    @Test
    fun displays_real_video_metadata_below_the_title() {
        setContent(
            title = "Python 零基础教程",
            clock = 14 to 30,
            authorName = "黑马程序员",
            playCount = "25,905,768",
            commentCount = "47,586",
            publishDate = "2022年8月8日",
            showClock = false,
        )
        val title = composeRule.onNodeWithText("Python 零基础教程").fetchSemanticsNode().boundsInRoot
        val metadata =
            listOf("黑马程序员", "25,905,768", "47,586", "2022年8月8日").map {
                composeRule
                    .onNodeWithText(it)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot
            }
        // 中英文的字体框高度不同；同一行按中心对齐，顶边无需重合。
        // 允许一物理像素的测量舍入，同时验证所有文字都处于标题下方。
        metadata.forEach { bounds ->
            assertThat(bounds.center.y).isWithin(1f).of(metadata.first().center.y)
            assertThat(bounds.top).isGreaterThan(title.bottom)
        }
        metadata.zipWithNext().forEach { (left, right) -> assertThat(right.left).isGreaterThan(left.right) }
        composeRule.onNodeWithText("14:30").assertDoesNotExist()
    }

    @Test
    fun long_title_is_limited_to_two_lines_without_pushing_metadata_into_a_third_line() {
        val title = "黑马程序员 python 零基础全套教程，8 天 python 从入门到精通，包含基础语法、案例和完整开发实践".repeat(2)
        setContent(title = title, clock = 14 to 30, authorName = "黑马程序员", showClock = false)
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(title).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            action(results)
        }
        assertThat(results).hasSize(1)
        assertThat(results.single().lineCount).isEqualTo(2)
        assertThat(results.single().isLineEllipsized(1)).isTrue()
        composeRule.onNodeWithText("黑马程序员").assertIsDisplayed()
    }

    @Test
    fun absent_metadata_is_not_replaced_with_placeholder_counts_or_dates() {
        setContent(title = "标题", clock = 14 to 30, authorName = "UP 主", showClock = false)
        composeRule.onNodeWithText("UP 主").assertIsDisplayed()
        composeRule.onNodeWithText("0").assertDoesNotExist()
        composeRule.onNodeWithText("│").assertDoesNotExist()
        composeRule.onNodeWithText("14:30").assertDoesNotExist()
    }
}
