package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.navigation.FollowRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.VideoDetailRoute
import dev.frost819.newbv.app.viewmodel.user.FollowUiState
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 作者页跨真实类型路由进入视频 / 关注列表后的独立焦点与 owner mid。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class UserSpaceNavigationTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun videoDetailReceivesAidAndReturningRestoresTheSameOffscreenVideo() {
        var openedAid: Long? = null
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                val nav = rememberNavController()
                NavHost(nav, startDestination = UserSpaceRoute(32)) {
                    composable<UserSpaceRoute> {
                        AuthorTestFixture(
                            authorTestState().copy(videos = (1L..28L).map(::authorTestVideo)),
                            onVideoClick = { nav.navigate(VideoDetailRoute(it.avid, it.bvid)) },
                        )
                    }
                    composable<VideoDetailRoute> { entry ->
                        openedAid = entry.toRoute<VideoDetailRoute>().aid
                        Text("视频详情：$openedAid")
                    }
                }
            }
        }
        waitForFocus("user_space_category_0")
        rule.onNodeWithTag("user_space_grid").performScrollToIndex(21)
        activate("video_cover_21")
        rule.onNodeWithText("视频详情：21").assertIsDisplayed()
        rule.runOnIdle { assertThat(openedAid).isEqualTo(21L) }
        pressBack()
        waitForFocus("video_cover_21")
    }

    @Test
    fun followingStatisticOpensThisAuthorsExistingRouteAndBackRestoresTheStatistic() {
        var followedOwner: Long? = null
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                val nav = rememberNavController()
                NavHost(nav, startDestination = UserSpaceRoute(32)) {
                    composable<UserSpaceRoute> { entry ->
                        val owner = entry.toRoute<UserSpaceRoute>().mid
                        AuthorTestFixture(authorTestState(), onFollowingClick = { nav.navigate(FollowRoute(owner)) })
                    }
                    composable<FollowRoute> { entry ->
                        val owner = entry.toRoute<FollowRoute>().mid
                        followedOwner = owner
                        FollowContent(FollowUiState(mid = owner), rememberFocusSaver(), { nav.popBackStack() }, {}, {})
                    }
                }
            }
        }
        waitForFocus("user_space_category_0")
        activate("user_space_following")
        rule.onNodeWithText("关注列表").assertIsDisplayed()
        rule.runOnIdle { assertThat(followedOwner).isEqualTo(32L) }
        pressBack()
        waitForFocus("user_space_following")
    }

    private fun activate(tag: String) {
        rule
            .onNodeWithTag(tag)
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun waitForFocus(tag: String) {
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNodeWithTag(
                        tag,
                    ).fetchSemanticsNode()
                    .config[SemanticsProperties.Focused]
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(tag).assertIsFocused().assertIsDisplayed()
    }
}
