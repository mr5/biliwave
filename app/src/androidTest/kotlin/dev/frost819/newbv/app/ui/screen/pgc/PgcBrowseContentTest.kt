package dev.frost819.newbv.app.ui.screen.pgc

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.frost819.newbv.app.ui.component.TopNav
import dev.frost819.newbv.app.ui.component.dialog.EpisodeListDialog
import dev.frost819.newbv.app.viewmodel.pgc.PgcIndexFilters
import dev.frost819.newbv.app.viewmodel.pgc.PgcIndexUiState
import dev.frost819.newbv.app.viewmodel.pgc.PgcUiState
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.entity.pgc.index.PgcIndexData
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** 索引空态筛选、错误重试与真实榜单空态的遥控可达回归。 */
class PgcBrowseContentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun enteringCinemaFocusesSelectedMovieTab() {
        val focus = FocusRequester()
        compose.setContent {
            BVTheme {
                TopNav(
                    items = PgcTabItem.entries,
                    selectedIndex = PgcTabItem.Movie.ordinal,
                    isLargePadding = true,
                    entryFocusRequester = focus,
                    animateTransitions = false,
                )
            }
        }
        compose.runOnIdle { focus.requestFocus() }
        compose.onNodeWithText("电影").assertIsFocused()
    }

    @Test
    fun episodeDialogFocusesCurrentEpisodeAcrossPages() {
        compose.setContent {
            BVTheme {
                EpisodeListDialog(
                    title = "正片",
                    entries = (1..120).toList(),
                    pageSize = 50,
                    keyOf = { it },
                    titleOf = { "第${it}集" },
                    durationOf = { 100 },
                    playedOf = { 0 },
                    isCurrentOf = { it == 87 },
                    tabLabelOf = { a, b -> "$a-$b" },
                    onDismiss = {},
                    onSelect = {},
                )
            }
        }
        compose.waitUntil(5000) {
            compose.onAllNodes(hasText("第87集") and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("第87集").assertIsDisplayed()
    }

    @Test
    fun emptyIndexKeepsFilterAvailableAndOpensFocusableOptions() {
        compose.setContent {
            BVTheme {
                PgcIndexContent(
                    state = PgcIndexUiState(loaded = true, page = PgcIndexData.PgcIndexPage(hasNext = false)),
                    onBack = {},
                    onTypeChange = {},
                    onFilterChange = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onItemClick = {},
                )
            }
        }
        compose.onNodeWithText("没有符合筛选条件的内容").assertIsDisplayed()
        compose
            .onNodeWithText("风格：全部")
            .performScrollTo()
            .assertHasClickAction()
            .performClick()
        compose.waitUntil {
            compose.onAllNodes(hasText("全部") and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("全部").assertIsFocused()
    }

    @Test
    fun indexErrorHasExplicitRetryAndMovieDoesNotOfferDubbing() {
        var retries = 0
        compose.setContent {
            BVTheme {
                PgcIndexContent(
                    state =
                        PgcIndexUiState(
                            type = PgcType.Movie,
                            filters = PgcIndexFilters.defaults(PgcType.Movie),
                            error = true,
                        ),
                    onBack = {},
                    onTypeChange = {},
                    onFilterChange = {},
                    onRefresh = {},
                    onLoadMore = { retries++ },
                    onItemClick = {},
                )
            }
        }
        compose.onNodeWithText("加载失败，请重试").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
        compose.onNodeWithText("配音：全部").assertDoesNotExist()
    }

    @Test
    fun missingFeedRanksAreAnExplicitEmptyStateAndCanRefresh() {
        var retries = 0
        compose.setContent {
            BVTheme {
                PgcRankContent(PgcUiState(hasMore = false), {}, { retries++ }, {}, {})
            }
        }
        compose.onNodeWithText("当前分区未返回排行榜").assertIsDisplayed()
        compose.onNodeWithText("刷新").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }
}
