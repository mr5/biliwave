package dev.frost819.newbv.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.PgcCarousel
import dev.frost819.newbv.biliapi.entity.CarouselData
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真轮播组件经遥控确认进入真实 NavHost，验证 EP / Season / UGC 与无效目标。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CarouselNavigationTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var navController: NavHostController
    private val banner = CarouselData.CarouselItem(cover = "", title = "实际轮播项")

    private fun openCarousel(item: CarouselData.CarouselItem) {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                navController = rememberNavController()
                NavHost(navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        PgcCarousel(
                            data = listOf(item),
                            onClick = { navController.navigateFromCarousel(it) },
                            modifier = Modifier.fillMaxWidth().testTag("actual_carousel"),
                        )
                    }
                    composable<PgcFeatureRoute> {
                        Box(Modifier.fillMaxSize().testTag("pgc_destination"))
                    }
                    composable<VideoDetailRoute> {
                        Box(Modifier.fillMaxSize().testTag("ugc_destination"))
                    }
                }
            }
        }
        rule.onNodeWithTag("actual_carousel").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("actual_carousel").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    @Test
    fun episodeOnlyMovieBannerNavigatesToItsRealEpisodeAndBackReturnsToTheCarousel() {
        openCarousel(banner.copy(seasonId = -1, episodeId = 800003))
        rule.onNodeWithTag("pgc_destination").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(navController.currentBackStackEntry?.toRoute<PgcFeatureRoute>())
                .isEqualTo(PgcFeatureRoute(epid = 800003))
            assertThat(navController.popBackStack()).isTrue()
        }
        rule.onNodeWithTag("actual_carousel").assertIsDisplayed()
    }

    @Test
    fun specificEpisodeIsKeptWhenAValidSeasonIsAlsoPresent() {
        openCarousel(banner.copy(seasonId = 40002, episodeId = 800003))
        rule.onNodeWithTag("pgc_destination").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(navController.currentBackStackEntry?.toRoute<PgcFeatureRoute>())
                .isEqualTo(PgcFeatureRoute(epid = 800003))
        }
    }

    @Test
    fun seasonOnlyBannerUsesThePositiveSeasonRatherThanAnInvalidEpisode() {
        openCarousel(banner.copy(seasonId = 40002, episodeId = -1))
        rule.onNodeWithTag("pgc_destination").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(navController.currentBackStackEntry?.toRoute<PgcFeatureRoute>())
                .isEqualTo(PgcFeatureRoute(seasonId = 40002))
        }
    }

    @Test
    fun ordinaryVideoBannerKeepsBothAVAndBVAtTheRealDetailRoute() {
        openCarousel(banner.copy(avid = 170001, bvid = "BV17x411w7KC"))
        rule.onNodeWithTag("ugc_destination").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(navController.currentBackStackEntry?.toRoute<VideoDetailRoute>())
                .isEqualTo(VideoDetailRoute(aid = 170001, bvid = "BV17x411w7KC"))
        }
    }

    @Test
    fun BVOnlyBannerUsesDetailResolutionAndNormalizesAnInvalidAV() {
        openCarousel(banner.copy(avid = -1, bvid = "BV17x411w7KC", seasonId = -1, episodeId = 0))
        rule.onNodeWithTag("ugc_destination").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(navController.currentBackStackEntry?.toRoute<VideoDetailRoute>())
                .isEqualTo(VideoDetailRoute(aid = 0, bvid = "BV17x411w7KC"))
        }
    }

    @Test
    fun invalidIdentifiersDoNotPushAPageOrInferAnIDFromTheTitle() {
        openCarousel(banner.copy(title = "ep800003 ss40002", seasonId = -1, episodeId = 0, avid = -1))
        rule.onNodeWithTag("actual_carousel").assertIsDisplayed().assertIsFocused()
        rule.onNodeWithTag("pgc_destination").assertDoesNotExist()
        rule.onNodeWithTag("ugc_destination").assertDoesNotExist()
        rule.runOnIdle { assertThat(navController.currentBackStackEntry?.destination?.hasRoute<HomeRoute>()).isTrue() }
    }
}
