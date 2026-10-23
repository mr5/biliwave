package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.state.player.SeekerState
import dev.frost819.newbv.app.util.VideoShotImageCache
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerPictureMenuItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/** 验证六个设置入口、进度和标签的真实遥控链路，以及更多操作保留旧业务。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ControllerVideoInfoBottomTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val categories = listOf("弹幕设置", "倍速设置", "画质设置", "字幕设置", "调试设置", "音轨设置")

    private fun setContent(
        isPgc: Boolean = false,
        onAction: (String) -> Unit = {},
        withEpisodeEntry: Boolean = false,
        directMenu: Boolean = true,
        isSeeking: Boolean = false,
        autoHide: Boolean = false,
        onOverlayVisibilityChange: (Boolean) -> Unit = {},
        externalVisibility: MutableState<Boolean>? = null,
        withRelatedOverlay: Boolean = false,
        onPlaybackKeyEvent: (KeyEvent) -> Boolean = { false },
        isCourse: Boolean = false,
    ) {
        composeRule.setContent {
            var contentVisible by remember { mutableStateOf(true) }
            var overlayVisible by remember { mutableStateOf(false) }
            var showRelated by remember { mutableStateOf(false) }
            val onInteraction =
                rememberControllerAutoHide(
                    visible = autoHide && contentVisible && !overlayVisible,
                    onHide = { contentVisible = false },
                )
            TvMaterialTheme {
                Box(
                    modifier =
                        Modifier.fillMaxSize().onPreviewKeyEvent {
                            onInteraction()
                            false
                        },
                ) {
                    if (!contentVisible || externalVisibility?.value == false) return@Box
                    if (withRelatedOverlay) {
                        RelatedVideosController(
                            show = showRelated,
                            relatedVideos = listOf(VideoCardData(1L, title = "独立相关视频", cover = "", upName = "UP")),
                            onVideoClicked = { onAction("related_play") },
                        )
                    }
                    ControllerVideoInfoBottom(
                        isSeeking = isSeeking,
                        goTime = 240_000L,
                        seekerState = SeekerState(totalDuration = 600_000L, currentTime = 120_000L),
                        videoShot = null,
                        videoShotCache = VideoShotImageCache(),
                        isPgc = isPgc,
                        isCourse = isCourse,
                        danmakuEnabled = true,
                        isLooping = false,
                        onDirectionLeft = { onAction("left") },
                        onDirectionRight = { onAction("right") },
                        onSeekGoTime = { onAction("seek") },
                        onSeekToPosition = {},
                        onPlayPause = { onAction("play") },
                        onDanmakuSwitchChange = { onAction("danmaku") },
                        onShowSettings = { onAction("settings") },
                        onShowRelatedVideos = {
                            showRelated = true
                            onAction("related")
                        },
                        onGoToVideoInfo = { onAction("info") },
                        onToggleLoop = { onAction("loop") },
                        onGoToUpPage = { onAction("up") },
                        onShowInteraction = { onAction("interaction") },
                        onShowComments = { onAction("comments") },
                        onShowVideoList = if (withEpisodeEntry) ({ onAction("episodes") }) else null,
                        onShowPlayerMenu = if (directMenu) ({ onAction("menu:$it") }) else null,
                        onShowPictureSetting = if (directMenu) ({ onAction("picture:$it") }) else null,
                        onShowDebugSettings = if (directMenu) ({ onAction("debug") }) else null,
                        onOverlayVisibilityChange = {
                            overlayVisible = it
                            onOverlayVisibilityChange(it)
                        },
                        onPlaybackKeyEvent = onPlaybackKeyEvent,
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()
    }

    private fun focusSeek() =
        composeRule
            .onNodeWithContentDescription("播放进度")
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .assertIsFocused()

    private fun openMore() {
        composeRule
            .onNodeWithContentDescription("更多操作")
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("播放/暂停")
        composeRule.onNodeWithContentDescription("播放/暂停").assertIsFocused()
    }

    private fun awaitFocus(description: String) {
        // Android 窗口焦点事件不属于 Compose idle；等待真实语义，保持固定超时的失败边界。
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().any { node ->
                SemanticsProperties.Focused in node.config && node.config[SemanticsProperties.Focused]
            }
        }
    }

    @Test
    fun six_circular_entries_open_the_matching_settings_in_reference_order() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) })

        focusSeek().performKeyInput { pressKey(Key.DirectionUp) }
        categories.forEachIndexed { index, description ->
            composeRule
                .onNodeWithContentDescription(description)
                .assertIsFocused()
                .assertWidthIsEqualTo(32.dp)
                .assertHeightIsEqualTo(32.dp)
                .performKeyInput { pressKey(Key.DirectionCenter) }
            if (index < categories.lastIndex) {
                composeRule.onNodeWithContentDescription(description).performKeyInput { pressKey(Key.DirectionRight) }
            }
        }
        composeRule.runOnIdle {
            assertThat(actions)
                .containsExactly(
                    "menu:${VideoPlayerMenuNavItem.Danmaku}",
                    "menu:${VideoPlayerMenuNavItem.PlaySpeed}",
                    "menu:${VideoPlayerMenuNavItem.Picture}",
                    "menu:${VideoPlayerMenuNavItem.ClosedCaption}",
                    "debug",
                    "picture:${VideoPlayerPictureMenuItem.Audio}",
                ).inOrder()
        }
    }

    @Test
    fun pgc_hides_ugc_actions_but_retains_playback_settings_and_more_actions() {
        setContent(isPgc = true)
        composeRule.onNodeWithContentDescription("视频信息").assertDoesNotExist()
        categories.forEach { composeRule.onNodeWithContentDescription(it).assertIsDisplayed() }
        openMore()
        composeRule.onNodeWithContentDescription("up主页").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("相关视频").assertDoesNotExist()
        listOf("播放/暂停", "弹幕开关", "循环播放", "交互", "评论", "打开设置").forEach {
            composeRule.onNodeWithContentDescription(it).assertIsDisplayed()
        }
    }

    @Test
    fun all_existing_actions_remain_reachable_through_description_and_more() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) })
        focusSeek().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule
            .onNodeWithContentDescription("视频信息")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        val extraActions =
            listOf(
                "播放/暂停" to "play",
                "弹幕开关" to "danmaku",
                "up主页" to "up",
                "相关视频" to "related",
                "循环播放" to "loop",
                "交互" to "interaction",
                "评论" to "comments",
                "打开设置" to "settings",
            )
        extraActions.forEachIndexed { index, (description, _) ->
            openMore()
            repeat(index) { step ->
                composeRule
                    .onNodeWithContentDescription(extraActions[step].first)
                    .performKeyInput { pressKey(Key.DirectionDown) }
                composeRule.onNodeWithContentDescription(extraActions[step + 1].first).assertIsFocused()
            }
            composeRule
                .onNodeWithContentDescription(description)
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionCenter) }
        }
        composeRule.runOnIdle {
            assertThat(actions).containsExactlyElementsIn(listOf("info") + extraActions.map { it.second }).inOrder()
        }
    }

    /** 聚焦只增粗轨道，进度触摸区域上下边缘保持无外框。 */
    @Test
    fun seek_focus_highlights_track_without_outlining_touch_target() {
        setContent()
        focusSeek().performKeyInput { pressKey(Key.DirectionUp) }
        val seek = composeRule.onNodeWithContentDescription("播放进度")
        val unfocused = seek.captureToImage().toPixelMap()

        focusSeek().assertIsFocused()
        val focused = seek.captureToImage().toPixelMap()
        val x = focused.width / 2
        assertThat(focused[x, 0]).isEqualTo(unfocused[x, 0])
        assertThat(focused[x, focused.height - 1]).isEqualTo(unfocused[x, unfocused.height - 1])
        // 轨道中心色保持一致，外围新增的轨道像素提供遥控焦点反馈。
        assertThat(focused[x, focused.height / 2]).isEqualTo(unfocused[x, unfocused.height / 2])
        assertThat((1 until focused.height - 1).count { y -> focused[x, y] != unfocused[x, y] }).isGreaterThan(0)
    }

    @Test
    fun seek_focus_keeps_remote_navigation_and_play_pause() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) })
        focusSeek().performKeyInput {
            pressKey(Key.DirectionLeft)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionCenter)
        }
        composeRule.runOnIdle { assertThat(actions).containsExactly("left", "right", "play").inOrder() }
    }

    @Test
    fun seek_preview_confirmation_commits_seek_instead_of_toggling_playback() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) }, isSeeking = true)
        focusSeek().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(actions).containsExactly("seek") }
        composeRule.onNodeWithText("-06:00").assertIsDisplayed()
    }

    @Test
    fun remote_moves_from_seek_to_description_and_episodes_then_returns_to_seek() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) }, withEpisodeEntry = true)
        focusSeek().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("简介").assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithText("选集").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(actions).containsExactly("episodes") }
        composeRule.onNodeWithText("选集").performKeyInput { pressKey(Key.DirectionUp) }
        composeRule
            .onNodeWithContentDescription("播放进度")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.runOnIdle { assertThat(actions).containsExactly("episodes", "right").inOrder() }
    }

    @Test
    fun pgc_episodes_are_the_first_bottom_entry() {
        setContent(isPgc = true, withEpisodeEntry = true)
        focusSeek().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("选集").assertIsFocused()
    }

    @Test
    fun back_closes_more_without_running_an_action_and_restores_its_focus() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) })
        focusSeek().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("简介").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule
            .onNodeWithContentDescription("更多操作")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        awaitFocus("播放/暂停")
        composeRule
            .onNodeWithContentDescription("播放/暂停")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Back) }
        composeRule.onNodeWithContentDescription("播放/暂停").assertDoesNotExist()
        awaitFocus("更多操作")
        composeRule
            .onNodeWithContentDescription("更多操作")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("播放进度").assertIsFocused()
        composeRule.runOnIdle { assertThat(actions).isEmpty() }
    }

    @Test
    fun unconfigured_direct_entries_fall_back_to_the_existing_settings_callback() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) }, directMenu = false)
        categories.forEach { composeRule.onNodeWithContentDescription(it).performClick() }
        composeRule.runOnIdle { assertThat(actions).containsExactlyElementsIn(List(6) { "settings" }) }
    }

    @Test
    fun more_overlay_pauses_auto_hide_and_dismissal_restarts_the_timer() {
        val visibility = mutableListOf<Boolean>()
        setContent(autoHide = true, onOverlayVisibilityChange = { visibility.add(it) })
        openMore()
        composeRule.runOnIdle { assertThat(visibility.last()).isTrue() }

        composeRule.mainClock.advanceTimeBy(CONTROLLER_AUTO_HIDE_TIMEOUT_MS * 2)
        composeRule
            .onNodeWithContentDescription("播放/暂停")
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule
            .onNodeWithContentDescription("弹幕开关")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Back) }
        awaitFocus("更多操作")
        composeRule.onNodeWithContentDescription("更多操作").assertIsFocused()
        composeRule.runOnIdle { assertThat(visibility.last()).isFalse() }

        composeRule.mainClock.advanceTimeBy(CONTROLLER_AUTO_HIDE_TIMEOUT_MS + 100)
        composeRule.onNodeWithContentDescription("更多操作").assertDoesNotExist()
    }

    @Test
    fun removing_the_controller_while_more_is_open_clears_overlay_visibility() {
        val visibility = mutableListOf<Boolean>()
        val show = mutableStateOf(true)
        setContent(onOverlayVisibilityChange = { visibility.add(it) }, externalVisibility = show)
        openMore()
        composeRule.runOnIdle {
            assertThat(visibility.last()).isTrue()
            show.value = false
        }
        composeRule.onNodeWithContentDescription("播放/暂停").assertDoesNotExist()
        composeRule.runOnIdle { assertThat(visibility.last()).isFalse() }
    }

    @Test
    fun opening_related_videos_does_not_restore_focus_back_to_more() {
        val actions = mutableListOf<String>()
        setContent(onAction = { actions.add(it) }, withRelatedOverlay = true)
        openMore()
        listOf("播放/暂停", "弹幕开关", "up主页").forEach { current ->
            composeRule.onNodeWithContentDescription(current).performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule
            .onNodeWithContentDescription("相关视频")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("独立相关视频").assertIsDisplayed()
        // SmallVideoCard 的标题是封面卡片的兄弟节点，实际可聚焦并处理确认的是封面。
        composeRule.onNodeWithTag("video_cover_1").assertIsFocused()
        composeRule.mainClock.advanceTimeBy(150)
        composeRule
            .onNodeWithTag("video_cover_1")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(actions).containsExactly("related", "related_play").inOrder() }
    }

    @Test
    fun focused_more_forwards_only_playback_media_keys_without_running_menu_actions() {
        val events = mutableListOf<Pair<Key, KeyEventType>>()
        val actions = mutableListOf<String>()
        setContent(
            onAction = { actions.add(it) },
            onPlaybackKeyEvent = {
                events.add(it.key to it.type)
                true
            },
        )
        openMore()
        composeRule.onNodeWithContentDescription("播放/暂停").assertIsFocused().performKeyInput {
            pressKey(Key.MediaPlayPause)
            pressKey(Key.MediaPlay)
            pressKey(Key.MediaPause)
        }
        composeRule
            .onNodeWithContentDescription("播放/暂停")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule
            .onNodeWithContentDescription("弹幕开关")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Back) }
        awaitFocus("更多操作")
        composeRule.onNodeWithContentDescription("更多操作").assertIsFocused()
        composeRule.runOnIdle {
            assertThat(events)
                .containsExactly(
                    Key.MediaPlayPause to KeyEventType.KeyDown,
                    Key.MediaPlayPause to KeyEventType.KeyUp,
                    Key.MediaPlay to KeyEventType.KeyDown,
                    Key.MediaPlay to KeyEventType.KeyUp,
                    Key.MediaPause to KeyEventType.KeyDown,
                    Key.MediaPause to KeyEventType.KeyUp,
                ).inOrder()
            assertThat(actions).isEmpty()
        }
    }

    @Test
    fun repeated_more_windows_focus_first_action_once_and_allow_navigation_to_continue() {
        setContent()
        repeat(4) {
            openMore()
            composeRule
                .onNodeWithContentDescription("播放/暂停")
                .performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.onNodeWithContentDescription("弹幕开关").assertIsFocused()
            composeRule.mainClock.advanceTimeBy(150)
            composeRule
                .onNodeWithContentDescription("弹幕开关")
                .assertIsFocused()
                .performKeyInput { pressKey(Key.Back) }
            awaitFocus("更多操作")
            composeRule.onNodeWithContentDescription("更多操作").assertIsFocused()
        }
    }

    @Test
    fun course_keeps_info_and_episodes_but_excludes_ugc_only_actions() {
        setContent(isCourse = true, withEpisodeEntry = true)
        composeRule.onNodeWithContentDescription("视频信息").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("选集").assertIsDisplayed()
        openMore()
        composeRule.onNodeWithContentDescription("播放/暂停").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("up主页").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("相关视频").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("交互").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("评论").assertDoesNotExist()
    }
}
