package dev.frost819.newbv.app.ui.screen.detail

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.viewmodel.comment.CommentListState
import dev.frost819.newbv.app.viewmodel.comment.CommentSort
import dev.frost819.newbv.app.viewmodel.comment.CommentUiState
import dev.frost819.newbv.biliapi.entity.comment.Comment
import dev.frost819.newbv.biliapi.entity.video.Tag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

/** 使用真实详情滚动容器验证页底入口、横排末端与返回焦点恢复。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class VideoDetailCommunityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val focusSaver = FocusSaver(mutableStateOf(""))
    private val scrollState = ScrollState(0)
    private var selectedTag = ""
    private var openedComments = 0
    private var retriedComments = 0

    private fun comment(index: Int): Comment =
        Comment(
            rpid = index.toLong(),
            oid = 1L,
            type = 1,
            mid = index.toLong(),
            rootRpid = 0L,
            parentRpid = 0L,
            userName = "用户$index",
            avatar = "",
            level = 5,
            message = "第${index}条评论内容",
            pictures = emptyList(),
            ctime = 0L,
            likeCount = 0L,
            replyCount = 0,
            isLiked = false,
            isUp = false,
        )

    private fun commentState(count: Int = 5): CommentUiState =
        CommentUiState(
            aid = 1L,
            commentLists =
                mapOf(
                    CommentSort.Hot to
                        CommentListState(
                            comments = (1..count).map(::comment),
                            loaded = true,
                            hasMore = false,
                        ),
                ),
        )

    private fun setContent(
        state: CommentUiState = commentState(),
        tags: List<Tag> = (1..6).map { Tag(it, "标签$it") },
    ) {
        composeRule.setContent {
            MaterialTheme {
                VideoDetailScrollLayout(cover = "", scrollState = scrollState) {
                    focusSaver.RestoreFocus()
                    Spacer(Modifier.height(600.dp))
                    VideoDetailTagsRow(
                        tags = tags,
                        onClickTag = { selectedTag = it.name },
                        focusSaver = focusSaver,
                        nextSectionFocusRequester = focusSaver.focusRequesterFor("comments_bottom_entry"),
                    )
                    VideoDetailCommentsRow(
                        state = state,
                        onShowComments = { openedComments++ },
                        onRetry = { retriedComments++ },
                        focusSaver = focusSaver,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun focusText(text: String) {
        composeRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text).assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun remote_moves_from_tag_to_comment_entry_then_cards_and_opens_full_comments() {
        setContent()
        focusText("标签2")
        composeRule.onNodeWithText("标签2").performKeyInput { pressKey(Key.DirectionCenter) }
        assertThat(selectedTag).isEqualTo("标签2")

        composeRule.onNodeWithText("标签2").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule
            .onNodeWithContentDescription("查看全部评论")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertThat(openedComments).isEqualTo(1)
        composeRule
            .onNodeWithContentDescription("查看全部评论")
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule
            .onNodeWithText("用户1")
            .assertIsFocused()
            .assertIsDisplayed()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertThat(openedComments).isEqualTo(2)
        composeRule.onNodeWithText("用户1").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule
            .onNodeWithText("用户2")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("查看全部评论").assertIsFocused()
        assertThat(scrollState.value).isGreaterThan(0)
    }

    @Test
    fun first_and_last_focused_comment_keep_reference_paint_margin_at_the_real_scroll_end() {
        setContent(state = commentState(20))
        focusText("标签2")
        composeRule.onNodeWithText("标签2").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("查看全部评论").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("用户1").assertIsFocused()
        assertCommentPaintBottomMargin("用户1")

        composeRule.onNodeWithTag("detail_comments_row").performScrollToNode(hasText("用户20"))
        focusText("用户20")
        assertCommentPaintBottomMargin("用户20")
        composeRule.onNodeWithText("用户20").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(openedComments).isEqualTo(1) }
    }

    private fun assertCommentPaintBottomMargin(userName: String) {
        composeRule.waitForIdle()
        val viewport = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val focusedCard = composeRule.onNodeWithText(userName).fetchSemanticsNode().boundsInRoot
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val x = (focusedCard.center.x - viewport.left).roundToInt().coerceIn(0, pixels.width - 1)
        val background = pixels[x, pixels.height - 1]
        val scanHeight = with(composeRule.density) { 100.dp.roundToPx() }.coerceAtMost(pixels.height)
        // Use the actual focused fill/border paint, including scale, rather than unscaled layout bounds.
        val lastPaintedY =
            (pixels.height - 2 downTo pixels.height - scanHeight).first { y ->
                val color = pixels[x, y]
                abs(color.red - background.red) +
                    abs(color.green - background.green) +
                    abs(color.blue - background.blue) > 0.2f
            }
        val paintMargin = pixels.height - lastPaintedY - 1
        // Both measured Cheers viewports give approximately 46.5 px at 1080p / density 2.
        val expectedMargin = with(composeRule.density) { 23.25.dp.toPx() }
        val tolerance = with(composeRule.density) { 1.5.dp.toPx() }
        assertThat(paintMargin.toFloat()).isWithin(tolerance).of(expectedMargin)
        composeRule.runOnIdle {
            assertThat(scrollState.maxValue).isGreaterThan(0)
            assertThat(scrollState.value).isEqualTo(scrollState.maxValue)
        }
    }

    @Test
    fun all_preview_comments_are_reachable_and_last_card_stops_at_row_end() {
        setContent(state = commentState(20))
        composeRule.onNodeWithTag("detail_comments_row").performScrollToNode(hasText("用户20"))
        focusText("用户20")
        val scrollBefore = scrollState.value

        composeRule.onNodeWithText("用户20").performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionDown)
        }

        composeRule.onNodeWithText("用户20").assertIsFocused()
        assertThat(focusSaver.savedKeyValue()).isEqualTo("comment_preview_20")
        assertThat(scrollState.value).isEqualTo(scrollBefore)
    }

    @Test
    fun returning_to_last_preview_restores_focus_and_scrolls_bottom_into_view() {
        focusSaver.saveFocusedKey("comment_preview_20")
        setContent(state = commentState(20))

        composeRule.waitUntil(3_000) {
            composeRule.onNodeWithText("用户20").fetchSemanticsNode().config[SemanticsProperties.Focused]
        }

        composeRule.onNodeWithText("用户20").assertIsFocused().assertIsDisplayed()
        composeRule.runOnIdle {
            assertThat(scrollState.value).isGreaterThan(0)
            assertThat(scrollState.value).isEqualTo(scrollState.maxValue)
        }
    }

    @Test
    fun returning_to_last_tag_keeps_the_complete_horizontal_tag_list() {
        focusSaver.saveFocusedKey("detail_tag_40")
        setContent(tags = (1..40).map { Tag(it, "标签$it") })

        composeRule.waitUntil(3_000) {
            composeRule.onNodeWithText("标签40").fetchSemanticsNode().config[SemanticsProperties.Focused]
        }

        composeRule
            .onNodeWithText("标签40")
            .assertIsFocused()
            .assertIsDisplayed()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertThat(selectedTag).isEqualTo("标签40")
    }

    @Test
    fun failed_preview_can_retry_and_still_open_full_comments() {
        val errorState =
            CommentUiState(
                aid = 1L,
                commentLists = mapOf(CommentSort.Hot to CommentListState(initialError = true)),
            )
        setContent(state = errorState)
        focusText("评论加载失败，重试")
        composeRule.runOnIdle { assertThat(scrollState.value).isEqualTo(scrollState.maxValue) }
        composeRule.onNodeWithText("评论加载失败，重试").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithContentDescription("查看全部评论").performClick()

        assertThat(retriedComments).isEqualTo(1)
        assertThat(openedComments).isEqualTo(1)
    }

    @Test
    fun empty_loaded_comments_show_empty_state_with_full_list_entry() {
        setContent(state = commentState(0))
        composeRule
            .onNodeWithContentDescription("查看全部评论")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("暂无评论").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("查看全部评论").assertIsFocused()
        composeRule.runOnIdle { assertThat(scrollState.value).isEqualTo(scrollState.maxValue) }
    }
}
