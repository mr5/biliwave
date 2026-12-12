package dev.frost819.newbv.app.ui.screen.pgc

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.frost819.newbv.app.viewmodel.pgc.PgcTimelineUiState
import dev.frost819.newbv.biliapi.entity.season.Timeline
import dev.frost819.newbv.biliapi.entity.season.TimelineEp
import dev.frost819.newbv.biliapi.entity.season.TimelineFilter
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.Date

/** 时间表真实空态、错误 / 登录入口和日期切换卡片回归。 */
class PgcTimelineContentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun errorKeepsActualFiltersAndRetryAvailable() {
        var retries = 0
        var selected: TimelineFilter? = null
        compose.setContent {
            BVTheme {
                PgcTimelineContent(PgcTimelineUiState(error = true), {}, { retries++ }, { selected = it }, {}, {})
            }
        }
        compose.onNodeWithText("加载失败，请重试").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithText("国创").assertHasClickAction().performClick()
        compose.onNodeWithText("我的追番").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, retries)
            assertEquals(TimelineFilter.GuoChuang, selected)
        }
    }

    @Test
    fun successfulEmptyTimelineIsVisibleWithoutHidingFilters() {
        compose.setContent {
            BVTheme {
                PgcTimelineContent(PgcTimelineUiState(loaded = true), {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("暂无放送排期").assertIsDisplayed()
        compose.onNodeWithText("番剧").assertHasClickAction()
        compose.onNodeWithText("国创").assertHasClickAction()
    }

    @Test
    fun selectingDateShowsOnlyItsActualEpisodesAndPassesSeasonId() {
        val episode = TimelineEp("", "实际排期卡片", 301, "第2话", "12:00", Date(1))
        val today = Timeline("10-23", Date(0), 5, true, emptyList())
        val tomorrow = Timeline("10-24", Date(1), 6, false, listOf(episode, episode.copy()))
        var opened: TimelineEp? = null
        compose.setContent {
            BVTheme {
                PgcTimelineContent(PgcTimelineUiState(loaded = true, days = listOf(today, tomorrow)), {}, {}, {}, {}, {
                    opened =
                        it
                })
            }
        }
        compose.onNodeWithText("当天暂无更新").assertIsDisplayed()
        compose.onNodeWithText(timelineDayTitle(tomorrow)).performClick()
        compose.onNodeWithText("实际排期卡片").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(301, opened?.seasonId) }
    }

    @Test
    fun expiredSessionHasExplicitLoginActionInsteadOfEmptySchedule() {
        var logins = 0
        compose.setContent {
            BVTheme {
                PgcTimelineContent(PgcTimelineUiState(loginRequired = true), {}, {}, {}, { logins++ }, {})
            }
        }
        compose.onNodeWithText("登录状态已失效，请重新登录").assertIsDisplayed()
        compose.onNodeWithText("登录").performClick()
        compose.runOnIdle { assertEquals(1, logins) }
        compose.onNodeWithText("暂无放送排期").assertDoesNotExist()
    }
}
