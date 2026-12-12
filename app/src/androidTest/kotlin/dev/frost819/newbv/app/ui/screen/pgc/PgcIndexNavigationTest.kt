package dev.frost819.newbv.app.ui.screen.pgc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.navigation.HomeRoute
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.app.ui.navigation.PgcIndexRoute
import dev.frost819.newbv.app.viewmodel.pgc.PgcIndexFilters
import dev.frost819.newbv.app.viewmodel.pgc.PgcIndexUiState
import dev.frost819.newbv.biliapi.entity.pgc.PgcItem
import dev.frost819.newbv.biliapi.entity.pgc.index.IndexOrder
import dev.frost819.newbv.biliapi.entity.pgc.index.PgcIndexData
import dev.frost819.newbv.biliapi.http.SeasonIndexType
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** 真实 NavHost 验证切区路由替换与详情返回，不依赖 Hilt / 网络请求。 */
@OptIn(ExperimentalTestApi::class)
class PgcIndexNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun switchingRegionThenReturningFromDetailsRetainsRegionFilterAndSingleIndexBackEntry() {
        lateinit var navigation: NavHostController
        compose.setContent {
            BVTheme {
                navigation = rememberNavController()
                NavHost(navigation, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        Button(onClick = { navigation.navigate(PgcIndexRoute("Anime")) }) { Text("打开索引") }
                    }
                    composable<PgcIndexRoute> { entry ->
                        val type = pgcTypeFromRoute(entry.toRoute<PgcIndexRoute>().type)
                        var orderName by rememberSaveable { mutableStateOf(PgcIndexFilters.defaults(type).order.name) }
                        PgcIndexContent(
                            state =
                                PgcIndexUiState(
                                    type = type,
                                    filters =
                                        PgcIndexFilters
                                            .defaults(
                                                type,
                                            ).copy(order = IndexOrder.valueOf(orderName)),
                                    loaded = true,
                                    page = PgcIndexData.PgcIndexPage(hasNext = false),
                                    items = listOf(PgcItem("", "实际卡片", "", 123, 1, SeasonIndexType.Movie, "0")),
                                ),
                            onBack = { navigation.popBackStack() },
                            onTypeChange = { navigation.navigatePgcIndexType(it) },
                            onFilterChange = { if (it is IndexOrder) orderName = it.name },
                            onRefresh = {},
                            onLoadMore = {},
                            onItemClick = { navigation.navigate(PgcFeatureRoute(it.seasonId.toLong())) },
                        )
                    }
                    composable<PgcFeatureRoute> { Text("详情内容") }
                }
            }
        }
        // Fixture 使用裸 TV Button，只接受遥控 / 语义点击；触摸注入不会打开索引。
        compose.onNodeWithText("打开索引").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        compose.onNodeWithText("打开索引").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        waitForDestinationText("找影片 · 番剧")
        compose.onNodeWithText("电影").performClick()
        waitForDestinationText("找影片 · 电影")
        compose.runOnIdle { assertEquals("Movie", navigation.currentBackStackEntry?.toRoute<PgcIndexRoute>()?.type) }
        compose.onNodeWithText("排序：播放数量").performClick()
        compose.onNodeWithText("最高评分").performClick()
        waitForDestinationText("排序：最高评分")
        compose.onNodeWithText("实际卡片").performClick()
        waitForDestinationText("详情内容")
        compose.runOnIdle { assertEquals(123L, navigation.currentBackStackEntry?.toRoute<PgcFeatureRoute>()?.seasonId) }
        compose.runOnIdle { navigation.popBackStack() }
        waitForDestinationText("找影片 · 电影")
        compose.onNodeWithText("排序：最高评分").assertIsDisplayed()
        compose.runOnIdle { assertEquals("Movie", navigation.currentBackStackEntry?.toRoute<PgcIndexRoute>()?.type) }
        compose.runOnIdle { navigation.popBackStack() }
        waitForDestinationText("打开索引")
    }

    private fun waitForDestinationText(text: String) {
        compose.waitUntil(5_000L) { compose.onAllNodesWithText(text).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText(text).assertIsDisplayed()
    }
}
