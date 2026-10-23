package dev.frost819.newbv.app.ui.screen.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.app.ui.navigation.VideoDetailRoute
import dev.frost819.newbv.app.ui.navigation.VideoPlayerRoute
import dev.frost819.newbv.data.datastore.Prefs
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 通过真实类型安全 NavHost 验证播放器推荐的未知 CID、BV 与 PGC 路由边界。 */
@RunWith(AndroidJUnit4::class)
class RelatedVideoPlaybackNavigationTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var navController: NavHostController
    private var played: VideoListItem? = null
    private var prefsFixture: IsolatedPrefsFixture? = null
    private val originalRoute = VideoPlayerRoute(aid = 10, cid = 100, title = "当前视频")

    @Before
    fun initializeIsolatedPreferences() {
        prefsFixture = IsolatedPrefsFixture()
    }

    @After
    fun restoreNavigationPreference() {
        prefsFixture?.close()
    }

    private fun setShowVideoInfo(show: Boolean) {
        Prefs.showVideoInfo = show
    }

    private fun openPlayer(showVideoInfo: Boolean = false) {
        setShowVideoInfo(showVideoInfo)
        rule.setContent {
            navController = rememberNavController()
            NavHost(navController, startDestination = originalRoute) {
                composable<VideoPlayerRoute> {
                    Box(Modifier.fillMaxSize().testTag("destination_player"))
                }
                composable<VideoDetailRoute> {
                    Box(Modifier.fillMaxSize().testTag("destination_detail"))
                }
                composable<PgcFeatureRoute> {
                    Box(Modifier.fillMaxSize().testTag("destination_pgc"))
                }
            }
        }
        rule.onNodeWithTag("destination_player").assertIsDisplayed()
    }

    private fun openRelated(video: VideoCardData) {
        rule.runOnIdle { navController.playRelatedVideo(video) { played = it } }
        rule.waitForIdle()
    }

    private fun relatedVideo(cid: Long? = null) =
        VideoCardData(
            avid = 88,
            bvid = "BV-related-target",
            cid = cid,
            title = "推荐视频",
            cover = "https://example.test/related-cover.jpg",
            upName = "测试 UP",
        )

    @Test
    fun unknownCidNavigatesToPlayerInitializationWithoutDirectPlayback() {
        openPlayer()
        val video = relatedVideo()
        openRelated(video)
        rule.onNodeWithTag("destination_player").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(played).isNull()
            assertThat(navController.currentBackStackEntry?.toRoute<VideoPlayerRoute>()).isEqualTo(
                VideoPlayerRoute(
                    aid = video.avid,
                    cid = 0,
                    bvid = video.bvid,
                    title = video.title,
                    cover = video.cover,
                ),
            )
        }
    }

    @Test
    fun zeroCidRespectsDetailPreferenceAndKeepsBvid() {
        openPlayer(showVideoInfo = true)
        val video = relatedVideo(cid = 0)
        openRelated(video)
        rule.onNodeWithTag("destination_detail").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(played).isNull()
            assertThat(navController.currentBackStackEntry?.toRoute<VideoDetailRoute>()).isEqualTo(
                VideoDetailRoute(aid = video.avid, bvid = video.bvid),
            )
        }
    }

    @Test
    fun negativeCidIsNormalizedBeforePlayerInitialization() {
        openPlayer()
        openRelated(relatedVideo(cid = -7))
        rule.onNodeWithTag("destination_player").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(played).isNull()
            assertThat(navController.currentBackStackEntry?.toRoute<VideoPlayerRoute>()?.cid).isEqualTo(0L)
        }
    }

    @Test
    fun bvidOnlyAlwaysOpensRealDetailBeforeResolvingAid() {
        openPlayer()
        val video = relatedVideo().copy(avid = 0)
        openRelated(video)
        rule.onNodeWithTag("destination_detail").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(played).isNull()
            assertThat(navController.currentBackStackEntry?.toRoute<VideoDetailRoute>()).isEqualTo(
                VideoDetailRoute(aid = 0, bvid = video.bvid),
            )
        }
    }

    @Test
    fun knownCidWithoutAidStillOpensDetailRatherThanRequestingInvalidStream() {
        openPlayer()
        val video = relatedVideo(cid = 222).copy(avid = 0)
        openRelated(video)
        rule.onNodeWithTag("destination_detail").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(played).isNull()
            assertThat(navController.currentBackStackEntry?.toRoute<VideoDetailRoute>()).isEqualTo(
                VideoDetailRoute(aid = 0, bvid = video.bvid),
            )
        }
    }

    @Test
    fun pgcKeepsItsEpisodeRouteEvenWithKnownCidAndMissingAid() {
        openPlayer()
        openRelated(relatedVideo(cid = 222).copy(avid = 0, epid = 77))
        rule.onNodeWithTag("destination_pgc").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(played).isNull()
            assertThat(navController.currentBackStackEntry?.toRoute<PgcFeatureRoute>()).isEqualTo(
                PgcFeatureRoute(epid = 77),
            )
        }
    }

    @Test
    fun validUgcSwitchesPlaybackWithoutNavigationEvenWhenDetailPreferenceIsEnabled() {
        openPlayer(showVideoInfo = true)
        val video = relatedVideo(cid = 222)
        openRelated(video)
        rule.onNodeWithTag("destination_player").assertIsDisplayed()
        rule.runOnIdle {
            assertThat(played).isEqualTo(
                VideoListItem(aid = video.avid, cid = 222, title = video.title, cover = video.cover),
            )
            assertThat(navController.currentBackStackEntry?.toRoute<VideoPlayerRoute>()).isEqualTo(originalRoute)
        }
    }
}
