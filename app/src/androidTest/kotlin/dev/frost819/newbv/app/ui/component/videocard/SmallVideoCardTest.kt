package dev.frost819.newbv.app.ui.component.videocard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/**
 * [SmallVideoCard] 的插桩测试。
 *
 * 验证卡片显示内容（标题、UP 主名、播放数、时长）。
 * 点击与长按交互因 TV Material3 alpha 版本限制暂不纳入。
 */
@RunWith(AndroidJUnit4::class)
class SmallVideoCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val fakeData =
        VideoCardData(
            avid = 12345L,
            title = "测试视频标题",
            cover = "http://example.com/cover.jpg",
            upName = "测试UP主",
            upMid = 100L,
            playString = "1.0万",
            danmakuString = "500",
            timeString = "02:00",
            pubTime = "2024-01-01",
        )

    private fun setContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            TvMaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun displays_title() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }
        composeRule.onNodeWithText("测试视频标题").assertIsDisplayed()
    }

    @Test
    fun displays_upName() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }
        composeRule.onNodeWithText("测试UP主").assertIsDisplayed()
        assertPublicationDateAtTrailingEdge()
    }

    @Test
    fun displays_playCount() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }
        composeRule.onNodeWithText("1.0万观看", substring = true).assertIsDisplayed()
    }

    @Test
    fun displays_duration() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }
        composeRule.onNodeWithText("02:00").assertIsDisplayed()
    }

    @Test
    fun displays_allFieldsTogether() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }
        composeRule.onNodeWithText("测试视频标题").assertIsDisplayed()
        composeRule.onNodeWithText("测试UP主").assertIsDisplayed()
        composeRule.onNodeWithText("1.0万观看", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("02:00").assertIsDisplayed()
    }

    @Test
    fun cover_uses_reference_thumbnail_ratio() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }

        val bounds = composeRule.onNodeWithTag("video_cover_12345").fetchSemanticsNode().boundsInRoot
        assertThat(bounds.width / bounds.height).isWithin(0.02f).of(1.625f)
    }

    @Test
    fun title_and_creator_share_the_text_column_beside_the_identity_icon() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }

        val titleBounds = composeRule.onNodeWithText("测试视频标题").fetchSemanticsNode().boundsInRoot
        val creatorBounds = composeRule.onNodeWithText("测试UP主").fetchSemanticsNode().boundsInRoot
        assertThat(titleBounds.left).isEqualTo(creatorBounds.left)
        assertThat(titleBounds.bottom).isAtMost(creatorBounds.top)
    }

    @Test
    fun absent_creator_avatar_keeps_an_identity_fallback() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }

        composeRule.onNodeWithTag("video_creator_fallback").assertIsDisplayed()
        composeRule.onNodeWithTag("video_creator_avatar").assertDoesNotExist()
    }

    @Test
    fun long_title_stays_on_one_line() {
        val title = "很长的视频标题用于验证紧凑卡片不会挤占下一行内容很长的视频标题"
        setContent {
            Box(modifier = Modifier.width(180.dp)) {
                SmallVideoCard(data = fakeData.copy(title = title), onClick = {})
            }
        }

        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(title).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            action(layouts)
        }
        assertThat(layouts.single().lineCount).isEqualTo(1)
        assertThat(layouts.single().hasVisualOverflow).isTrue()
    }

    @Test
    fun publication_date_follows_creator_on_regular_card_without_overflow() {
        val creator = "这是一个很长很长的作者名称用来验证日期完整显示"
        setContent {
            Box(modifier = Modifier.width(180.dp)) {
                SmallVideoCard(data = fakeData.copy(upName = creator), onClick = {})
            }
        }

        val date = composeRule.onNodeWithTag("video_creator_date")
        date.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        date.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertThat(layouts.single().hasVisualOverflow).isFalse()
        assertThat(date.fetchSemanticsNode().boundsInRoot.left)
            .isAtLeast(
                composeRule
                    .onNodeWithText(creator)
                    .fetchSemanticsNode()
                    .boundsInRoot.right,
            )
    }

    @Test
    fun absent_publication_date_is_not_rendered() {
        setContent {
            SmallVideoCard(data = fakeData.copy(pubTime = null), onClick = {})
        }

        composeRule.onNodeWithTag("video_creator_date").assertDoesNotExist()
    }

    @Test
    fun publication_date_remains_visible_when_creator_avatar_is_hidden() {
        setContent {
            Box(modifier = Modifier.width(180.dp)) {
                SmallVideoCard(data = fakeData, onClick = {}, showCreatorAvatar = false)
            }
        }

        composeRule.onNodeWithTag("video_creator_date").assertIsDisplayed()
        assertPublicationDateAtTrailingEdge()
    }

    private fun assertPublicationDateAtTrailingEdge() {
        val dateRight =
            composeRule
                .onNodeWithTag("video_creator_date")
                .fetchSemanticsNode()
                .boundsInRoot.right
        val columnRight =
            composeRule
                .onNodeWithText("测试视频标题")
                .fetchSemanticsNode()
                .boundsInRoot.right
        assertThat(dateRight).isWithin(1f).of(columnRight)
    }

    private fun assertCoverStatisticsDoNotOverflow() {
        val bounds =
            listOf("video_cover_play", "video_cover_danmaku", "video_cover_duration").map { tag ->
                val layouts = mutableListOf<TextLayoutResult>()
                val node = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
                node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertThat(layouts.single().hasVisualOverflow).isFalse()
                assertThat(layouts.single().lineCount).isEqualTo(1)
                assertThat(layouts.single().isLineEllipsized(0)).isFalse()
                node.fetchSemanticsNode().boundsInRoot
            }
        val (play, danmaku, duration) = bounds
        assertThat(play.bottom).isAtMost(danmaku.top)
        assertThat(duration.left).isGreaterThan(maxOf(play.right, danmaku.right))
    }

    @Test
    fun narrow_card_keeps_both_large_statistics_and_long_duration_complete_on_separate_lines() {
        setContent {
            Box(modifier = Modifier.width(180.dp)) {
                SmallVideoCard(
                    data =
                        fakeData.copy(
                            playString = "999999.9万",
                            danmakuString = "999999.9万",
                            timeString = "51:38:30",
                        ),
                    onClick = {},
                )
            }
        }
        assertCoverStatisticsDoNotOverflow()
        composeRule.onNodeWithText("999999.9万观看").assertIsDisplayed()
        composeRule.onNodeWithText("999999.9万弹幕").assertIsDisplayed()
    }

    @Test
    fun wide_card_keeps_both_statistics_and_long_duration_visible() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(
                    data = fakeData.copy(playString = "1302.7万", danmakuString = "8.8万", timeString = "51:38:30"),
                    onClick = {},
                )
            }
        }
        assertCoverStatisticsDoNotOverflow()
        composeRule.onNodeWithText("1302.7万观看").assertIsDisplayed()
        composeRule.onNodeWithText("8.8万弹幕").assertIsDisplayed()
        composeRule.onNodeWithText("51:38:30").assertIsDisplayed()
    }

    @Test
    fun narrower_real_reference_counts_remain_complete_without_shortening_duration() {
        setContent {
            Box(modifier = Modifier.width(160.dp)) {
                SmallVideoCard(
                    data = fakeData.copy(playString = "1302.7万", danmakuString = "8.8万", timeString = "51:38:30"),
                    onClick = {},
                )
            }
        }
        assertCoverStatisticsDoNotOverflow()
    }

    @Test
    fun watch_progress_is_accessible_and_clamped() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData.copy(progress = 1.2f), onClick = {})
            }
        }

        composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(1f, 0f..1f))).assertIsDisplayed()
    }

    @Test
    fun absent_watch_progress_does_not_show_a_progress_bar() {
        setContent {
            Box(modifier = Modifier.width(300.dp)) {
                SmallVideoCard(data = fakeData, onClick = {})
            }
        }

        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertDoesNotExist()
    }
}
