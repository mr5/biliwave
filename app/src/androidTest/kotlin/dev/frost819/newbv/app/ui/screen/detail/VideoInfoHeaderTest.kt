package dev.frost819.newbv.app.ui.screen.detail

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.state.VideoInteractionAction
import dev.frost819.newbv.biliapi.entity.user.Author
import dev.frost819.newbv.biliapi.entity.video.Dimension
import dev.frost819.newbv.biliapi.entity.video.Tag
import dev.frost819.newbv.biliapi.entity.video.UserActions
import dev.frost819.newbv.biliapi.entity.video.VideoDetail
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Date

/**
 * 详情首屏的遥控器与导航入口测试。
 *
 * 使用本地假数据验证左右布局、主播放焦点、交互回调和返回焦点恢复，
 * 不访问账号或执行真实点赞、投币、收藏请求。
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class VideoInfoHeaderTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val focusSaver = FocusSaver(mutableStateOf(""))
    private val scrollState = ScrollState(0)
    private var playCount = 0
    private var likeCount = 0
    private var tripleCount = 0
    private var watchLaterCount = 0
    private var selectedTag = ""
    private var playedPageCid = 0L
    private var authorCount = 0
    private var commentCount = 0

    private val detail =
        VideoDetail(
            bvid = "BV1test",
            aid = 1L,
            cid = 2L,
            cover = "",
            title = "测试视频标题",
            publishDate = Date(0),
            description = "测试视频简介",
            stat = VideoDetail.Stat(1200, 50, 8, 21, 18, 0, 66, 0),
            author = Author(10L, "测试 UP 主", ""),
            pages = emptyList(),
            ugcSeason = null,
            relatedVideos = emptyList(),
            redirectToEp = false,
            epid = null,
            argueTip = null,
            tags = listOf(Tag(1, "测试标签")),
            userActions = UserActions(),
            history = VideoDetail.History(0, 0),
        )

    private fun setContent(
        videoDetail: VideoDetail = detail,
        onShowPartList: (() -> Unit)? = null,
        lastPlayedCid: Long = 0L,
        lastPlayedTime: Int = 0,
        withLowerFocusTarget: Boolean = false,
        actionFlags: State<Triple<Boolean, Boolean, Boolean>>? = null,
        pendingAction: VideoInteractionAction? = null,
        watchLaterState: State<Boolean>? = null,
        pendingWatchLater: Boolean = false,
        statistics: State<VideoDetail.Stat>? = null,
    ) {
        composeRule.setContent {
            MaterialTheme {
                VideoDetailScrollLayout(cover = "", scrollState = scrollState) {
                    focusSaver.RestoreFocus()
                    VideoInfoHeader(
                        detail = statistics?.value?.let { videoDetail.copy(stat = it) } ?: videoDetail,
                        isWatchLater = watchLaterState?.value ?: false,
                        pendingWatchLater = pendingWatchLater,
                        isLiked = actionFlags?.value?.first ?: false,
                        isCoined = actionFlags?.value?.second ?: false,
                        isFavorite = actionFlags?.value?.third ?: false,
                        pendingAction = pendingAction,
                        isFollowing = false,
                        onToggleLike = { likeCount++ },
                        onSendCoin = {},
                        onOneClickTriple = { tripleCount++ },
                        onToggleFavorite = {},
                        onToggleFollow = {},
                        onShowComments = { commentCount++ },
                        onAddWatchLater = { watchLaterCount++ },
                        onClickTag = { selectedTag = it.name },
                        onPlayVideo = { playCount++ },
                        onClickUp = { authorCount++ },
                        focusSaver = focusSaver,
                        lastPlayedCid = lastPlayedCid,
                        lastPlayedTime = lastPlayedTime,
                    )
                    if (videoDetail.pages.size > 1) {
                        VideoDetailPartRow(
                            pages = videoDetail.pages,
                            currentCid = videoDetail.cid,
                            lastPlayedCid = 0L,
                            lastPlayedTime = 0,
                            onClick = { playedPageCid = it.cid },
                            onShowList = onShowPartList ?: {},
                            focusSaver = focusSaver,
                        )
                    }
                    Spacer(Modifier.height(1_000.dp))
                    if (withLowerFocusTarget) {
                        Text("页底内容", Modifier.testTag("detail_lower_focus").focusable())
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun watchLaterButtonReflectsMembershipAndCanToggleAgain() {
        val added = mutableStateOf(false)
        setContent(watchLaterState = added)
        val button = composeRule.onNodeWithTag("detail_action_稍后再看")
        button.assertIsNotSelected().performClick()
        assertThat(watchLaterCount).isEqualTo(1)
        composeRule.runOnIdle { added.value = true }
        button.assertIsSelected().performClick()
        assertThat(watchLaterCount).isEqualTo(2)
        composeRule.runOnIdle { added.value = false }
        button.assertIsNotSelected()
    }

    @Test
    fun pendingWatchLaterPreventsRepeatedSubmission() {
        setContent(pendingWatchLater = true)
        composeRule.onNodeWithTag("detail_action_progress_稍后再看", true).assertIsDisplayed()
        composeRule.onNodeWithTag("detail_action_稍后再看").performClick()
        assertThat(watchLaterCount).isEqualTo(0)
    }

    @Test
    fun updatedServiceStatisticsAppearInActionButtons() {
        val stats = mutableStateOf(detail.stat)
        setContent(statistics = stats)
        val coin = composeRule.onNodeWithTag("detail_action_投币")
        coin.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.runOnIdle { stats.value = detail.stat.copy(like = 123, coin = 456, favorite = 789) }
        for ((label, count) in listOf("点赞" to "123", "投币" to "456", "收藏" to "789")) {
            composeRule.onNodeWithTag("detail_action_$label").assertTextContains(count).assertIsDisplayed()
        }
        coin.assertIsFocused()
    }

    @Test
    fun activeActionIconsReallyChangePixelsWithoutLosingFocus() {
        val flags = mutableStateOf(Triple(false, false, false))
        setContent(actionFlags = flags)
        for (label in listOf("点赞", "投币", "收藏")) {
            composeRule.runOnIdle { flags.value = Triple(false, false, false) }
            val button = composeRule.onNodeWithTag("detail_action_$label")
            button.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            button.assertIsFocused().assertIsNotSelected()
            val before =
                composeRule
                    .onNodeWithTag(
                        "detail_action_icon_$label",
                        useUnmergedTree = true,
                    ).captureToImage()
                    .toPixelMap()
            composeRule.runOnIdle { flags.value = Triple(true, true, true) }
            button.assertIsSelected().assertIsFocused()
            val after =
                composeRule
                    .onNodeWithTag(
                        "detail_action_icon_$label",
                        useUnmergedTree = true,
                    ).captureToImage()
                    .toPixelMap()
            assertThat(after.width).isEqualTo(before.width)
            assertThat(
                (0 until after.width).any { x ->
                    (0 until after.height).any { y -> after[x, y] != before[x, y] }
                },
            ).isTrue()
        }
    }

    @Test
    fun pendingCoinShowsFeedbackAndBlocksFurtherMutations() {
        setContent(pendingAction = VideoInteractionAction.Coin)
        composeRule.onNodeWithTag("detail_action_progress_投币", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("处理中…").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_action_点赞").performClick()
        assertThat(likeCount).isEqualTo(0)
    }

    @Test
    fun places_cover_to_the_right_of_video_information() {
        setContent()

        composeRule.onNodeWithText(detail.title).assertIsDisplayed()
        composeRule.onNodeWithText(detail.author.name).assertIsDisplayed()
        composeRule.onNodeWithText(detail.description).assertIsDisplayed()
        val titleBounds = composeRule.onNodeWithText(detail.title).fetchSemanticsNode().boundsInRoot
        val coverBounds = composeRule.onNodeWithContentDescription("视频封面，播放").fetchSemanticsNode().boundsInRoot
        assertThat(coverBounds.left).isGreaterThan(titleBounds.right)
    }

    @Test
    fun default_play_focus_supports_remote_and_cover_playback() {
        setContent()

        composeRule.onNodeWithText("播放").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithContentDescription("视频封面，播放").performClick()
        composeRule.runOnIdle { assertThat(playCount).isEqualTo(2) }
    }

    @Test
    fun preserves_like_long_press_and_watch_later_actions() {
        setContent()

        composeRule.onNodeWithContentDescription("点赞").performClick()
        composeRule.onNodeWithContentDescription("点赞").performSemanticsAction(SemanticsActions.OnLongClick) { it() }
        composeRule.onNodeWithContentDescription("稍后再看").performClick()
        composeRule.runOnIdle {
            assertThat(likeCount).isEqualTo(1)
            assertThat(tripleCount).isEqualTo(1)
            assertThat(watchLaterCount).isEqualTo(1)
        }
    }

    @Test
    fun returns_focus_to_cover_and_keeps_tag_navigation() {
        focusSaver.saveFocusedKey("cover")
        setContent()

        // Compose idle 不包含 FocusSaver 内的真实协程延迟，等待实际的焦点恢复结果。
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule
                .onNodeWithContentDescription("视频封面，播放")
                .fetchSemanticsNode()
                .config[SemanticsProperties.Focused]
        }
        composeRule
            .onNodeWithContentDescription("视频封面，播放")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertThat(focusSaver.savedKeyValue()).isEqualTo("cover")
            assertThat(playCount).isEqualTo(1)
        }
        composeRule.onNodeWithContentDescription("标签").performClick()
        composeRule.onNodeWithText("测试标签").performClick()
        composeRule.runOnIdle { assertThat(selectedTag).isEqualTo("测试标签") }
    }

    @Test
    fun returns_focus_to_author_instead_of_default_play_button() {
        focusSaver.saveFocusedKey("up")
        setContent()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule
                .onNodeWithText(detail.author.name)
                .fetchSemanticsNode()
                .config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText(detail.author.name).assertIsFocused()
        composeRule.runOnIdle { assertThat(focusSaver.savedKeyValue()).isEqualTo("up") }
    }

    @Test
    fun keeps_title_play_and_cover_visible_without_scrolling_the_first_screen() {
        setContent()

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onNodeWithText("播放").fetchSemanticsNode().config[SemanticsProperties.Focused]
        }
        composeRule.onNodeWithText(detail.title).assertIsDisplayed()
        composeRule.onNodeWithText("播放").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithContentDescription("视频封面，播放").assertIsDisplayed()
        val viewport = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        listOf(
            composeRule.onNodeWithText(detail.title).fetchSemanticsNode().boundsInRoot,
            composeRule.onNodeWithText("播放").fetchSemanticsNode().boundsInRoot,
            composeRule.onNodeWithContentDescription("视频封面，播放").fetchSemanticsNode().boundsInRoot,
        ).forEach { bounds ->
            assertThat(bounds.top).isAtLeast(viewport.top)
            assertThat(bounds.bottom).isAtMost(viewport.bottom)
        }
        composeRule.runOnIdle {
            assertThat(scrollState.maxValue).isGreaterThan(0)
            assertThat(scrollState.value).isEqualTo(0)
        }
    }

    /** 反复遥控返回首行必须恢复绝对页首和最初标题位置，不能只让标题可见。 */
    @Test
    fun returning_from_lower_content_restores_title_on_every_remote_round_trip() {
        setContent(withLowerFocusTarget = true)
        val initialTitleTop =
            composeRule
                .onNodeWithText(detail.title)
                .getUnclippedBoundsInRoot()
                .top.value

        repeat(2) {
            repeat(8) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
            composeRule.onNodeWithTag("detail_lower_focus").assertIsFocused().assertIsDisplayed()
            composeRule.onNodeWithText(detail.title).assertIsNotDisplayed()
            composeRule.runOnIdle { assertThat(scrollState.value).isGreaterThan(0) }

            repeat(8) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) } }
            assertHeaderIsAtOriginalTop(initialTitleTop)
        }
    }

    /** 手动滚动不改变焦点，首行已经聚焦时仍需支持上键恢复标题。 */
    @Test
    fun up_from_existing_top_focus_restores_title_after_manual_scroll() {
        setContent(withLowerFocusTarget = true)
        val initialTitleTop =
            composeRule
                .onNodeWithText(detail.title)
                .getUnclippedBoundsInRoot()
                .top.value
        composeRule.onNodeWithText(detail.author.name).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("detail_lower_focus"))
        composeRule.onNodeWithText(detail.title).assertIsNotDisplayed()
        composeRule.onNodeWithText(detail.author.name).assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }

        composeRule.onNodeWithText(detail.author.name).assertIsFocused()
        assertHeaderIsAtOriginalTop(initialTitleTop)
    }

    @Test
    fun moving_between_top_controls_does_not_reposition_the_restored_header() {
        setContent(withLowerFocusTarget = true)
        val initialTitleTop =
            composeRule
                .onNodeWithText(detail.title)
                .getUnclippedBoundsInRoot()
                .top.value
        composeRule.onNodeWithTag("detail_lower_focus").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithText(detail.author.name).performSemanticsAction(SemanticsActions.RequestFocus)
        assertHeaderIsAtOriginalTop(initialTitleTop)
        val restoredPosition = scrollState.value

        listOf("关注", "视频封面，播放", "关注").forEach { description ->
            composeRule.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.RequestFocus)
            assertHeaderIsAtOriginalTop(initialTitleTop)
            composeRule.runOnIdle { assertThat(scrollState.value).isEqualTo(restoredPosition) }
        }
    }

    private fun assertHeaderIsAtOriginalTop(initialTitleTop: Float) {
        composeRule.waitUntil(3_000) { scrollState.value == 0 }
        val viewport = composeRule.onRoot().getUnclippedBoundsInRoot()
        val title = composeRule.onNodeWithText(detail.title).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertThat(title.top.value).isWithin(0.5f).of(initialTitleTop)
        assertThat(title.top.value - viewport.top.value).isAtLeast(25.5f)
        assertThat(title.bottom.value).isAtMost(viewport.bottom.value)
        composeRule.runOnIdle { assertThat(scrollState.value).isEqualTo(0) }
    }

    @Test
    fun description_and_lower_focus_keep_their_own_scroll_position() {
        setContent(withLowerFocusTarget = true)
        composeRule.onNodeWithTag("detail_lower_focus").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithTag("detail_lower_focus").assertIsFocused().assertIsDisplayed()
        composeRule.runOnIdle { assertThat(scrollState.value).isGreaterThan(0) }

        composeRule.onNodeWithTag("detail_description").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithTag("detail_description").assertIsFocused().assertIsDisplayed()
        composeRule.runOnIdle { assertThat(scrollState.value).isGreaterThan(0) }
        val descriptionPosition = scrollState.value
        composeRule.mainClock.advanceTimeBy(160)
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertThat(scrollState.value).isEqualTo(descriptionPosition) }
        composeRule.onNodeWithTag("detail_description").assertIsFocused()
    }

    @Test
    fun keeps_tags_collapsed_until_requested() {
        setContent()

        composeRule.onNodeWithText("测试标签").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("标签").performClick()
        composeRule.onNodeWithText("测试标签").assertIsDisplayed()
    }

    @Test
    fun multi_part_entry_is_visible_and_works_with_remote_confirmation() {
        var opened = 0
        val pages =
            listOf(
                VideoPage(2L, 1, "第一集", 60, Dimension(1920, 1080)),
                VideoPage(3L, 2, "第二集", 90, Dimension(1920, 1080)),
            )
        setContent(videoDetail = detail.copy(pages = pages), onShowPartList = { opened++ })

        composeRule
            .onNodeWithContentDescription("全部分集 2")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText(detail.title).assertIsDisplayed()
        composeRule.onNodeWithText("播放").assertIsDisplayed()
        composeRule.runOnIdle {
            assertThat(opened).isEqualTo(1)
            assertThat(scrollState.value).isEqualTo(0)
        }
    }

    @Test
    fun horizontal_part_chip_plays_its_cid_and_preserves_focus_key() {
        val pages =
            listOf(
                VideoPage(2L, 1, "第一集", 60, Dimension(1920, 1080)),
                VideoPage(3L, 2, "第二集", 90, Dimension(1920, 1080)),
            )
        setContent(videoDetail = detail.copy(pages = pages))

        composeRule.onNodeWithText("P1 第一集").assertIsDisplayed().assertIsSelected()
        composeRule
            .onNodeWithText("P2 第二集")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle {
            assertThat(playedPageCid).isEqualTo(3L)
            assertThat(focusSaver.savedKeyValue()).isEqualTo("part_3")
        }
    }

    @Test
    fun single_part_history_is_visible_below_cover_without_adding_an_episode_entry() {
        val singlePart = detail.copy(pages = listOf(VideoPage(2L, 1, "完整视频", 600, Dimension(1920, 1080))))
        setContent(videoDetail = singlePart, lastPlayedCid = 2L, lastPlayedTime = 125)

        val history =
            composeRule
                .onNodeWithText("上次看到 02:05")
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        val cover = composeRule.onNodeWithContentDescription("视频封面，播放").fetchSemanticsNode().boundsInRoot
        assertThat(history.top).isAtLeast(cover.bottom)
        composeRule.onNodeWithContentDescription("全部分集 1").assertDoesNotExist()
        composeRule.onNodeWithText("播放").assertIsFocused()
    }

    @Test
    fun single_part_without_history_has_no_placeholder_progress() {
        val singlePart = detail.copy(pages = listOf(VideoPage(2L, 1, "完整视频", 600, Dimension(1920, 1080))))
        setContent(videoDetail = singlePart, lastPlayedCid = 2L, lastPlayedTime = 0)

        composeRule.onNodeWithText("上次看到", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("已看完").assertDoesNotExist()
        composeRule.onNodeWithText("播放").assertIsDisplayed()
    }

    @Test
    fun single_part_completed_history_shows_finished_marker() {
        val singlePart = detail.copy(pages = listOf(VideoPage(2L, 1, "完整视频", 600, Dimension(1920, 1080))))
        setContent(videoDetail = singlePart, lastPlayedCid = 2L, lastPlayedTime = -1)

        composeRule.onNodeWithText("已看完").assertIsDisplayed()
        composeRule.onNodeWithText("上次看到", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("播放").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(playCount).isEqualTo(1) }
    }

    @Test
    fun realFollowerCountReplacesTheGenericIdentitySubtitle() {
        setContent(videoDetail = detail.copy(authorFollowerCount = 5_026_000L))
        composeRule.onNodeWithText("502.6万粉丝").assertIsDisplayed()
        composeRule.onNodeWithText("UP 主").assertDoesNotExist()
        composeRule.onNodeWithText("播放").assertIsFocused()
    }

    @Test
    fun zeroFollowersRemainDistinctFromUnknownAuthorInformation() {
        setContent(videoDetail = detail.copy(authorFollowerCount = 0L))
        composeRule.onNodeWithText("0粉丝").assertIsDisplayed()
        composeRule.onNodeWithText("UP 主").assertDoesNotExist()
    }

    @Test
    fun authorMetadataAndCompactActionsHaveRealInsetsAndCenteredContents() {
        focusSaver.saveFocusedKey("up")
        setContent()
        composeRule.waitUntil(3_000) {
            composeRule.onNodeWithTag("detail_author").fetchSemanticsNode().config[SemanticsProperties.Focused]
        }
        val density = composeRule.density.density
        val author = composeRule.onNodeWithTag("detail_author")
        val target = author.fetchSemanticsNode().boundsInRoot
        val avatar =
            composeRule
                .onNodeWithTag("detail_author_avatar", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val name =
            composeRule
                .onNodeWithText(detail.author.name, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        assertThat((avatar.left - target.left) / density).isAtLeast(8f)
        assertThat((avatar.top - target.top) / density).isAtLeast(6f)
        assertThat((target.bottom - avatar.bottom) / density).isAtLeast(6f)
        assertThat((target.right - name.right) / density).isAtLeast(8f)
        author.performTouchInput { click(Offset(4f * density, center.y)) }
        author.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(authorCount).isEqualTo(2) }

        val comments = composeRule.onNodeWithTag("detail_comments")
        val commentsTarget = comments.fetchSemanticsNode().boundsInRoot
        val commentsContent =
            composeRule
                .onNodeWithTag("detail_comments_content", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        assertThat((commentsContent.left - commentsTarget.left) / density).isAtLeast(6f)
        assertThat((commentsContent.top - commentsTarget.top) / density).isAtLeast(4f)
        assertThat((commentsTarget.bottom - commentsContent.bottom) / density).isAtLeast(4f)
        comments.performTouchInput { click(Offset(3f * density, center.y)) }
        composeRule.runOnIdle { assertThat(commentCount).isEqualTo(1) }

        val later = composeRule.onNodeWithTag("detail_action_稍后再看").fetchSemanticsNode().boundsInRoot
        val laterIcon =
            composeRule
                .onNodeWithTag("detail_action_icon_稍后再看", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        assertThat(laterIcon.center.x).isWithin(density).of(later.center.x)
        assertThat(laterIcon.center.y).isWithin(density).of(later.center.y)
    }

    @Test
    fun expandableDescriptionHasRealPaddingAndPaddingClickStillExpandsIt() {
        val description = (1..100).joinToString { "简介的真实长内容$it。" }
        focusSaver.saveFocusedKey("description")
        setContent(videoDetail = detail.copy(description = description))
        val target = composeRule.onNodeWithTag("detail_description")
        val text = composeRule.onNodeWithTag("detail_description_text", useUnmergedTree = true)
        val targetBounds = target.fetchSemanticsNode().boundsInRoot
        val textBounds = text.fetchSemanticsNode().boundsInRoot
        val density = composeRule.density.density
        assertThat((textBounds.left - targetBounds.left) / density).isAtLeast(8f)
        assertThat((textBounds.top - targetBounds.top) / density).isAtLeast(6f)
        assertThat((targetBounds.bottom - textBounds.bottom) / density).isAtLeast(6f)
        val collapsed = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(collapsed) }
        assertThat(collapsed.single().lineCount).isEqualTo(4)
        target.performTouchInput { click(Offset(4f * density, center.y)) }
        val expanded = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(expanded) }
        assertThat(expanded.single().lineCount).isGreaterThan(4)
        target.performKeyInput { pressKey(Key.DirectionCenter) }
        val collapsedAgain = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(collapsedAgain) }
        assertThat(collapsedAgain.single().lineCount).isEqualTo(4)
    }
}
