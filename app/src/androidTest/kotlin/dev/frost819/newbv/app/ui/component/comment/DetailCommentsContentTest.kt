package dev.frost819.newbv.app.ui.component.comment

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.viewmodel.comment.CommentListState
import dev.frost819.newbv.app.viewmodel.comment.CommentSort
import dev.frost819.newbv.app.viewmodel.comment.CommentUiState
import dev.frost819.newbv.app.viewmodel.comment.ReplyListState
import dev.frost819.newbv.biliapi.entity.comment.Comment
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 详情全屏评论的真实焦点、业务回调、图片与展开/错误路径测试。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DetailCommentsContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var selectedSort: CommentSort? = null
    private var likedId = 0L
    private var replyId = 0L
    private var retriedReplyId = 0L
    private var refreshed = 0
    private var selectedPictures = emptyList<String>()
    private var selectedPictureIndex = -1

    private fun comment(
        id: Long = 1L,
        replyCount: Int = 0,
        message: String = "第${id}条评论正文",
        pictures: List<String> = emptyList(),
    ) = Comment(
        rpid = id,
        oid = 1L,
        type = 1,
        mid = id,
        rootRpid = 0L,
        parentRpid = 0L,
        userName = "作者$id",
        avatar = "",
        level = 5,
        message = message,
        pictures = pictures,
        ctime = System.currentTimeMillis() / 1_000L - 150L * 86_400L,
        likeCount = id * 10,
        replyCount = replyCount,
        isLiked = false,
        isUp = id == 1L,
    )

    private fun state(
        comments: List<Comment> = listOf(comment(), comment(id = 2L)),
        replies: Map<Long, ReplyListState> = emptyMap(),
        error: Boolean = false,
    ) = CommentUiState(
        aid = 1L,
        commentLists =
            mapOf(
                CommentSort.Hot to
                    CommentListState(
                        comments = comments,
                        total = comments.size,
                        loaded = !error,
                        initialError = error,
                        hasMore = false,
                        replyLists = replies,
                    ),
            ),
    )

    private fun setContent(state: CommentUiState = state()) {
        composeRule.setContent {
            MaterialTheme {
                CommentsContent(
                    state = state,
                    mode = CommentDialogMode.Detail,
                    onRefresh = { refreshed++ },
                    onSortChange = { selectedSort = it },
                    onLoadMoreComments = {},
                    onToggleReplies = { replyId = it },
                    onRetryReplies = { retriedReplyId = it },
                    onLoadMoreReplies = {},
                    onToggleLike = { likedId = it },
                    onImageClick = { pictures, index ->
                        selectedPictures = pictures
                        selectedPictureIndex = index
                    },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun full_screen_heading_is_centered_and_first_comment_receives_remote_focus() {
        setContent()

        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val heading = composeRule.onNodeWithText("评论").fetchSemanticsNode().boundsInRoot
        assertThat(kotlin.math.abs(heading.center.x - root.center.x)).isLessThan(2f)
        composeRule.onNodeWithText("作者1").assertIsDisplayed()
        composeRule.onNodeWithText("第1条评论正文").assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription("点赞 10")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("点赞 20").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun lightweight_like_reply_and_sort_controls_keep_real_callbacks() {
        setContent(state(comments = listOf(comment(replyCount = 2))))
        composeRule
            .onNodeWithContentDescription("点赞 10")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule
            .onNodeWithContentDescription("展开回复 2")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule
            .onNodeWithContentDescription("展开回复 2")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("最新").performClick()

        assertThat(likedId).isEqualTo(1L)
        assertThat(replyId).isEqualTo(1L)
        assertThat(selectedSort).isEqualTo(CommentSort.Latest)
    }

    @Test
    fun expanded_reply_and_reply_retry_remain_in_flat_paged_list() {
        val root = comment(replyCount = 2)
        val replyList =
            ReplyListState(
                rootRpid = 1L,
                replies = listOf(comment(id = 2L)),
                expanded = true,
                loaded = true,
                loadMoreError = true,
            )
        setContent(state(comments = listOf(root), replies = mapOf(1L to replyList)))

        composeRule.onNodeWithText("第2条评论正文").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("点赞 20").performClick()
        composeRule.onNodeWithContentDescription("收起回复").performClick()

        assertThat(likedId).isEqualTo(2L)
        assertThat(replyId).isEqualTo(1L)
    }

    @Test
    fun initial_reply_failure_exposes_original_retry_callback() {
        val replyList = ReplyListState(rootRpid = 1L, expanded = true, initialError = true)
        setContent(state(comments = listOf(comment(replyCount = 2)), replies = mapOf(1L to replyList)))

        composeRule.onNodeWithText("回复加载失败").assertIsDisplayed()
        composeRule.onNodeWithText("重试").performClick()

        assertThat(retriedReplyId).isEqualTo(1L)
    }

    @Test
    fun large_comment_pictures_open_gallery_with_the_complete_list_and_selected_index() {
        val pictures = listOf("first-picture", "second-picture")
        setContent(state(comments = listOf(comment(pictures = pictures))))
        val image = composeRule.onNodeWithContentDescription("评论图片 1").fetchSemanticsNode().boundsInRoot
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertThat(image.width).isGreaterThan(root.width * 0.4f)

        composeRule
            .onNodeWithTag("detail_comment_pictures_1")
            .performScrollToNode(hasContentDescription("评论图片 2"))
        composeRule.onNodeWithContentDescription("评论图片 2").performClick()

        assertThat(selectedPictures).containsExactlyElementsIn(pictures).inOrder()
        assertThat(selectedPictureIndex).isEqualTo(1)
    }

    @Test
    fun long_comment_keeps_expand_and_collapse_actions() {
        setContent(state(comments = listOf(comment(message = "这是一条很长的评论正文，".repeat(300)))))
        composeRule.onNodeWithContentDescription("展开评论正文").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("收起评论正文").performScrollTo().performClick()

        composeRule.onNodeWithContentDescription("展开评论正文").assertExists()
    }

    @Test
    fun initial_failure_keeps_refresh_action_in_full_screen_layout() {
        setContent(state(comments = emptyList(), error = true))
        composeRule.onNodeWithText("评论加载失败").assertIsDisplayed()
        composeRule
            .onNodeWithText("重试")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }

        assertThat(refreshed).isEqualTo(1)
    }
}
