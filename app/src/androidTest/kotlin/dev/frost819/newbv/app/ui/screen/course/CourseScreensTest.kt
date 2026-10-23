package dev.frost819.newbv.app.ui.screen.course

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.viewmodel.course.CourseDetailUiState
import dev.frost819.newbv.app.viewmodel.course.MyCoursesUiState
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CourseEpisode
import dev.frost819.newbv.biliapi.entity.course.CourseProgress
import dev.frost819.newbv.biliapi.entity.course.CourseUserStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实课程状态分离、完整详情目录和遥控器返回焦点。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CourseScreensTest {
    @get:Rule
    val rule = createComposeRule()
    private val focusSaver = FocusSaver(mutableStateOf(""))

    private fun detail(lockedSecond: Boolean = false): CourseDetail =
        CourseDetail(
            61L,
            "课程详情测试",
            episodes =
                (1..8).map {
                    CourseEpisode(
                        it.toLong(),
                        it + 100L,
                        it + 200L,
                        "第${it}课",
                        index = it,
                        duration = 60,
                        status = if (lockedSecond && it == 2) 2 else 1,
                    )
                },
        )

    @Test
    fun emptyStateRequiresSuccessfulLoadAndErrorRetries() {
        val state = mutableStateOf(MyCoursesUiState(loading = true))
        var retried = 0
        rule.setContent {
            MaterialTheme {
                MyCoursesContent(state.value, focusSaver, { retried++ }, {}, {}, {})
            }
        }
        rule.onNodeWithText("没有相关记录").assertDoesNotExist()
        rule.runOnIdle { state.value = MyCoursesUiState(error = "接口失败") }
        rule.onNodeWithText("接口失败").assertIsDisplayed()
        rule.onNodeWithText("没有相关记录").assertDoesNotExist()
        rule.onNodeWithText("重试").performClick()
        rule.runOnIdle { assertThat(retried).isEqualTo(1) }
        rule.runOnIdle { state.value = MyCoursesUiState(loaded = true) }
        rule.onNodeWithText("没有相关记录").assertIsDisplayed()
    }

    @Test
    fun anonymousStateOffersLoginInsteadOfEmptyCourses() {
        var login = 0
        rule.setContent {
            MaterialTheme {
                MyCoursesContent(MyCoursesUiState(loginRequired = true), focusSaver, {}, {}, { login++ }, {})
            }
        }
        rule.onNodeWithText("没有相关记录").assertDoesNotExist()
        rule.onNodeWithText("登录").performClick()
        rule.runOnIdle { assertThat(login).isEqualTo(1) }
    }

    @Test
    fun remoteCanReachLastEpisodeAndInvokeItsRealCallback() {
        var played = 0L
        rule.setContent {
            MaterialTheme {
                CourseDetailContent(
                    CourseDetailUiState(detail = detail(), loading = false),
                    focusSaver,
                    {},
                    {},
                    { _, episode -> played = episode.id },
                    {},
                )
            }
        }
        rule.onNodeWithTag("course_title").assertIsDisplayed()
        rule.onNodeWithText("开始学习").assertIsDisplayed()
        rule.onNodeWithTag("course_play").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("course_play").performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithTag("course_episode_1").assertIsFocused()
        rule.onNodeWithTag("course_episode_1").performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionRight)
        }
        rule
            .onNodeWithTag("course_episode_8")
            .assertIsFocused()
            .assertIsDisplayed()
            .performClick()
        rule.runOnIdle { assertThat(played).isEqualTo(8L) }
    }

    @Test
    fun completedLessonOffersReplayOfTheSameLesson() {
        var played = 0L
        val completed = detail().copy(userStatus = CourseUserStatus(progress = CourseProgress(3, -1)))
        rule.setContent {
            MaterialTheme {
                CourseDetailContent(
                    CourseDetailUiState(detail = completed, loading = false),
                    focusSaver,
                    {},
                    {},
                    { _, episode -> played = episode.id },
                    {},
                )
            }
        }
        rule.onNodeWithText("上次课时已学完").assertIsDisplayed()
        rule.onNodeWithText("重新学习").assertIsDisplayed()
        rule.onNodeWithText("开始学习").assertDoesNotExist()
        rule.onNodeWithText("继续学习").assertDoesNotExist()
        rule.onNodeWithTag("course_play").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("course_play").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(played).isEqualTo(3L) }
    }

    @Test
    fun incompleteHistoryOffersContinueAndClearingItRestoresStart() {
        var played = 0L
        val detailState =
            mutableStateOf(detail().copy(userStatus = CourseUserStatus(progress = CourseProgress(3, 42))))
        rule.setContent {
            MaterialTheme {
                CourseDetailContent(
                    CourseDetailUiState(detail = detailState.value, loading = false),
                    focusSaver,
                    {},
                    {},
                    { _, episode -> played = episode.id },
                    {},
                )
            }
        }
        rule.onNodeWithText("继续学习").assertIsDisplayed()
        rule.onNodeWithText("上次课时已学完").assertDoesNotExist()
        rule.onNodeWithTag("course_play").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("course_play").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle {
            assertThat(played).isEqualTo(3L)
            detailState.value = detailState.value.copy(userStatus = CourseUserStatus())
        }
        rule.onNodeWithText("开始学习").assertIsDisplayed()
        rule.onNodeWithText("继续学习").assertDoesNotExist()
        rule.onNodeWithTag("course_play").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(played).isEqualTo(1L) }
    }

    @Test
    fun lockedEpisodeKeepsPermissionExplanationAndDoesNotInvokePlayback() {
        var played = 0
        var unavailable = 0
        rule.setContent {
            MaterialTheme {
                CourseDetailContent(
                    CourseDetailUiState(detail = detail(lockedSecond = true), loading = false),
                    focusSaver,
                    {},
                    {},
                    { _, _ -> played++ },
                    { unavailable++ },
                )
            }
        }
        rule.onNodeWithTag("course_episode_2").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("course_episode_2").performClick()
        rule.runOnIdle {
            assertThat(played).isEqualTo(0)
            assertThat(unavailable).isEqualTo(1)
        }
    }

    @Test
    fun returningToDetailRestoresLastEpisodeFocusAndScroll() {
        val visible = mutableStateOf(true)
        rule.setContent {
            MaterialTheme {
                if (visible.value) {
                    CourseDetailContent(
                        CourseDetailUiState(detail = detail(), loading = false),
                        focusSaver,
                        {},
                        {},
                        { _, _ -> visible.value = false },
                        {},
                    )
                } else {
                    Text("播放器")
                }
            }
        }
        rule.onNodeWithTag("course_episode_8").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("course_episode_8").performClick()
        rule.onNodeWithText("播放器").assertIsDisplayed()
        rule.runOnIdle { visible.value = true }
        rule.waitUntil(2_000L) {
            rule.onNodeWithTag("course_episode_8").fetchSemanticsNode().config[SemanticsProperties.Focused]
        }
        rule.onNodeWithTag("course_episode_8").assertIsFocused().assertIsDisplayed()
    }
}
