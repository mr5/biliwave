package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.biliapi.entity.video.Dimension
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 播放器选集的远端定位、默认焦点和 UGC 子分 P 切换测试。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class VideoListControllerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var played: VideoListItem? = null

    private fun setContent(
        videos: List<VideoListItem>,
        currentCid: Long,
        show: Boolean = true,
        onShowInfo: (() -> Unit)? = null,
        onDismiss: (() -> Unit)? = null,
        onPlaybackKeyEvent: ((KeyEvent) -> Boolean)? = null,
        focusTabOnOpen: Boolean = false,
        relatedVideos: List<VideoCardData> = emptyList(),
        onRelatedVideoClicked: ((VideoCardData) -> Unit)? = null,
    ) {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    VideoListController(
                        show = show,
                        currentCid = currentCid,
                        videoList = videos,
                        onPlayNewVideo = { played = it },
                        onShowInfo = onShowInfo,
                        onDismiss = onDismiss,
                        onPlaybackKeyEvent = onPlaybackKeyEvent,
                        focusTabOnOpen = focusTabOnOpen,
                        relatedVideos = relatedVideos,
                        onRelatedVideoClicked = onRelatedVideoClicked,
                    )
                }
            }
        }
    }

    private fun awaitFocused(title: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(title, substring = true).fetchSemanticsNodes().any { node ->
                SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
            }
        }
        composeRule.onNodeWithText(title, substring = true).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun opens_at_current_part_in_164_part_video_and_switches_with_remote() {
        val videos =
            (1..164).map { index ->
                VideoListItem(aid = 42, cid = 1_000L + index, title = "第${index}集")
            }
        setContent(videos = videos, currentCid = videos.last().cid)

        awaitFocused("第164集")
        composeRule.onNodeWithText("第164集", substring = true).performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithText("第163集", substring = true).assertIsFocused().performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.runOnIdle { assertThat(played).isEqualTo(videos[162]) }
    }

    @Test
    fun unknown_current_cid_falls_back_to_first_part_with_usable_focus() {
        val first = VideoListItem(aid = 42, cid = 100, title = "第一集")
        setContent(videos = listOf(first, first.copy(cid = 101, title = "第二集")), currentCid = -1)

        awaitFocused("第一集")
        composeRule.onNodeWithText("第一集", substring = true).performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithText("第一集", substring = true).assertIsFocused()
        composeRule.onNodeWithText("第一集", substring = true).performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(played).isEqualTo(first) }
    }

    @Test
    fun current_ugc_child_is_expanded_and_switch_preserves_parent_identity() {
        val pages =
            listOf(
                VideoPage(cid = 11, index = 1, title = "上半节", duration = 60, dimension = Dimension(1920, 1080)),
                VideoPage(cid = 12, index = 2, title = "下半节", duration = 60, dimension = Dimension(1920, 1080)),
            )
        val parent = VideoListItem(aid = 42, cid = 10, title = "合集课程", ugcPages = pages)
        setContent(videos = listOf(parent), currentCid = 12)

        awaitFocused("下半节")
        composeRule
            .onNodeWithText("上半节", substring = true)
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(played).isEqualTo(parent.copy(cid = 11)) }
    }

    @Test
    fun selecting_current_part_does_not_reload_the_same_video() {
        val current = VideoListItem(aid = 42, cid = 100, title = "正在播放")
        setContent(videos = listOf(current), currentCid = 100)

        awaitFocused("正在播放")
        composeRule.onNodeWithText("正在播放", substring = true).performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(played).isNull() }
    }

    @Test
    fun hidden_and_empty_lists_do_not_request_unbound_focus() {
        setContent(videos = emptyList(), currentCid = 0, show = false)

        composeRule.waitForIdle()
        composeRule.onNodeWithText("正在播放", substring = true).assertDoesNotExist()
        composeRule.runOnIdle { assertThat(played).isNull() }
    }

    @Test
    fun visible_empty_list_does_not_request_unbound_focus() {
        setContent(videos = emptyList(), currentCid = 0)

        composeRule.waitForIdle()
        composeRule.runOnIdle { assertThat(played).isNull() }
    }

    @Test
    fun contentUpToTabAndTabDownReturnsToTheCurrentPartAfterBrowsingAway() {
        val videos = (1..40).map { VideoListItem(aid = 42, cid = 1_000L + it, title = "课程 $it") }
        setContent(videos, videos[20].cid, onShowInfo = {})
        awaitFocused("课程 21")
        composeRule
            .onNodeWithText(
                "课程 21",
                substring = true,
            ).performKeyInput { repeat(5) { pressKey(Key.DirectionRight) } }
        awaitFocused("课程 26")
        composeRule.onNodeWithText("课程 26", substring = true).performKeyInput { pressKey(Key.DirectionUp) }
        awaitFocused("选集")
        composeRule.onNodeWithText("选集").performKeyInput { pressKey(Key.DirectionDown) }
        awaitFocused("课程 21")
        composeRule.runOnIdle { assertThat(played).isNull() }
    }

    @Test
    fun crossingFromInfoStartsOnEpisodesTabAndLeftCallsTheRealInfoAction() {
        var infoOpened = 0
        setContent(
            videos = listOf(VideoListItem(aid = 42, cid = 100, title = "当前分集")),
            currentCid = 100,
            onShowInfo = { infoOpened++ },
            focusTabOnOpen = true,
        )
        awaitFocused("选集")
        composeRule.onNodeWithText("选集").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.runOnIdle { assertThat(infoOpened).isEqualTo(1) }
        composeRule.runOnIdle { assertThat(played).isNull() }
    }

    @Test
    fun systemBackDismissesTheSheetOnceWithoutPlaying() {
        var dismissed = 0
        setContent(listOf(VideoListItem(aid = 42, cid = 100, title = "当前分集")), 100, onDismiss = { dismissed++ })
        awaitFocused("当前分集")
        pressBack()
        composeRule.runOnIdle {
            assertThat(dismissed).isEqualTo(1)
            assertThat(played).isNull()
        }
    }

    @Test
    fun recommendationsFollowPart164AndKeepTheOriginalPlaybackTarget() {
        val videos = (1..164).map { VideoListItem(aid = 42, cid = 1_000L + it, title = "课程 $it") }
        val target =
            VideoCardData(
                avid = 88,
                bvid = "BV-related",
                cid = null,
                epid = 77,
                title = "相关推荐",
                cover = "",
                upName = "UP",
            )
        val duplicateCurrent = target.copy(avid = 42, epid = null, title = "同一教程重复推荐")
        var chosen: VideoCardData? = null
        setContent(
            videos,
            videos.last().cid,
            relatedVideos = listOf(duplicateCurrent, target, target),
            onRelatedVideoClicked = { chosen = it },
        )
        awaitFocused("课程 164")
        composeRule.onNodeWithText("P164 课程 164").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocused("相关推荐")
        composeRule.onNodeWithText("同一教程重复推荐").assertDoesNotExist()
        composeRule.onNodeWithText("相关推荐").performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionCenter)
        }
        composeRule.runOnIdle {
            assertThat(chosen).isSameInstanceAs(target)
            assertThat(played).isNull()
        }
    }

    @Test
    fun browsingRecommendationsThenTabDownRestoresTheCurrentPart() {
        val current = VideoListItem(aid = 42, cid = 100, title = "当前分集")
        val related = VideoCardData(avid = 88, cid = 200, title = "另一条视频", cover = "", upName = "UP")
        setContent(listOf(current), current.cid, relatedVideos = listOf(related), onRelatedVideoClicked = {})
        awaitFocused("当前分集")
        composeRule.onNodeWithText("当前分集").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocused("另一条视频")
        composeRule.onNodeWithText("另一条视频").performKeyInput { pressKey(Key.DirectionUp) }
        awaitFocused("选集")
        composeRule.onNodeWithText("选集").performKeyInput { pressKey(Key.DirectionDown) }
        awaitFocused("当前分集")
        composeRule.runOnIdle { assertThat(played).isNull() }
    }

    @Test
    fun recommendationsWithoutAnActualHostActionAreNotShown() {
        val current = VideoListItem(aid = 42, cid = 100, title = "当前分集")
        val related = VideoCardData(avid = 88, title = "相关推荐", cover = "", upName = "UP")
        setContent(listOf(current), current.cid, relatedVideos = listOf(related))
        awaitFocused("当前分集")
        composeRule.onNodeWithText("当前分集").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocused("当前分集")
        composeRule.onNodeWithText("相关推荐").assertDoesNotExist()
    }

    @Test
    fun mediaKeysReachTheHostWhileACardOwnsFocus() {
        var mediaActions = 0
        setContent(
            listOf(VideoListItem(aid = 42, cid = 100, title = "当前分集")),
            100,
            onPlaybackKeyEvent = {
                if (it.type == KeyEventType.KeyDown) mediaActions++
                true
            },
        )
        awaitFocused("当前分集")
        composeRule.onNodeWithText("当前分集").performKeyInput { pressKey(Key.MediaPlayPause) }
        composeRule.runOnIdle { assertThat(mediaActions).isEqualTo(1) }
    }

    @Test
    fun currentUgcGroupCanCollapseAndExpandWithoutReloadingOrLosingTheChildRoute() {
        val pages =
            listOf(
                VideoPage(cid = 11, index = 1, title = "上半节", duration = 60, dimension = Dimension(1920, 1080)),
                VideoPage(cid = 12, index = 2, title = "下半节", duration = 60, dimension = Dimension(1920, 1080)),
            )
        val parent = VideoListItem(aid = 42, cid = 10, title = "分组课程", ugcPages = pages)
        setContent(listOf(parent), 12)
        awaitFocused("下半节")
        composeRule
            .onNodeWithText(
                "下半节",
                substring = true,
            ).performKeyInput { repeat(2) { pressKey(Key.DirectionLeft) } }
        awaitFocused("分组课程")
        composeRule.onNodeWithText("分组课程").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("上半节", substring = true).assertDoesNotExist()
        composeRule.runOnIdle { assertThat(played).isNull() }
        composeRule.onNodeWithText("分组课程").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("分组课程").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocused("上半节")
        composeRule.onNodeWithText("上半节", substring = true).performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(played).isEqualTo(parent.copy(cid = 11)) }
    }

    @Test
    fun finalEpisodeKeepsFocusAtTheRealHorizontalBoundary() {
        val videos = (1..164).map { VideoListItem(aid = 42, cid = 1_000L + it, title = "第${it}集") }
        setContent(videos, videos.last().cid)
        awaitFocused("第164集")
        composeRule.onNodeWithText("第164集", substring = true).performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithText("第164集", substring = true).assertIsFocused()
        composeRule.onNodeWithTag("player_episode_cards").assertIsDisplayed()
    }
}
