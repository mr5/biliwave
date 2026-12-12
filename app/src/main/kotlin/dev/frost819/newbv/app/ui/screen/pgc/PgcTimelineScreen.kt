package dev.frost819.newbv.app.ui.screen.pgc

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.LoadingTip
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.videocard.SeasonCard
import dev.frost819.newbv.app.ui.component.videocard.SeasonCardData
import dev.frost819.newbv.app.ui.navigation.LoginRoute
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.app.ui.navigation.PgcTimelineRoute
import dev.frost819.newbv.app.viewmodel.pgc.PgcTimelineUiState
import dev.frost819.newbv.app.viewmodel.pgc.PgcTimelineViewModel
import dev.frost819.newbv.biliapi.entity.season.Timeline
import dev.frost819.newbv.biliapi.entity.season.TimelineEp
import dev.frost819.newbv.biliapi.entity.season.TimelineFilter

/** 时间表独立路由；返回或登录后重新核对 API 偏好与账户，不输出或持有 UI 凭证。 */
fun NavGraphBuilder.pgcTimelineScreen(navController: NavController) {
    composable<PgcTimelineRoute> { entry ->
        val requested = timelineFilterFromRoute(entry.toRoute<PgcTimelineRoute>().filter)
        val viewModel: PgcTimelineViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        LifecycleResumeEffect(requested) {
            viewModel.load(requested)
            onPauseOrDispose {}
        }
        PgcTimelineContent(
            state = state,
            onBack = { navController.popBackStack() },
            onRefresh = viewModel::refresh,
            onFilter = viewModel::select,
            onLogin = { navController.navigate(LoginRoute) },
            onEpisode = { navController.navigate(PgcFeatureRoute(seasonId = it.seasonId.toLong())) },
        )
    }
}

internal fun timelineFilterFromRoute(value: String): TimelineFilter =
    TimelineFilter.entries.firstOrNull { it.name == value } ?: TimelineFilter.Anime

/** 真实日期排期与卡片；当前 API 不支持的筛选不显示，错误与成功无排期分别呈现。 */
@Composable
internal fun PgcTimelineContent(
    state: PgcTimelineUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onFilter: (TimelineFilter) -> Unit,
    onLogin: () -> Unit,
    onEpisode: (TimelineEp) -> Unit,
) {
    val focusSaver = rememberFocusSaver()
    var selectedDate by rememberSaveable(state.filter) { mutableStateOf("") }
    val selectedDay =
        state.days.firstOrNull { it.dateString == selectedDate }
            ?: state.days.firstOrNull { it.isToday } ?: state.days.firstOrNull()
    val episodes =
        remember(selectedDay) {
            selectedDay?.episodes.orEmpty().distinct()
        }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(28.dp)) {
        PgcBrowseHeader("放送时间表", focusSaver, onBack, onRefresh)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            items(state.availableFilters, key = { it.name }) { filter ->
                PgcBrowseAction(
                    title = timelineFilterName(filter),
                    focusSaver = focusSaver,
                    focusKey = "pgc_timeline_filter_${filter.name}",
                    onClick = { onFilter(filter) },
                    selected = filter == state.filter,
                )
            }
        }
        when {
            state.loading -> Box(Modifier.fillMaxSize()) { LoadingTip() }
            state.loginRequired ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("登录状态已失效，请重新登录")
                    PgcBrowseAction("登录", focusSaver, "pgc_timeline_login", onLogin)
                }
            state.error -> PgcBrowseStatus(false, true, false, false, focusSaver, onRefresh)
            state.loaded && state.days.isEmpty() ->
                PgcBrowseStatus(false, false, true, false, focusSaver, onRefresh, "暂无放送排期")
            selectedDay != null -> {
                val initialDay = (state.days.indexOf(selectedDay) - 2).coerceAtLeast(0)
                LazyRow(
                    state = rememberLazyListState(initialFirstVisibleItemIndex = initialDay),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                ) {
                    items(state.days, key = { it.dateString }) { day ->
                        PgcBrowseAction(
                            title = timelineDayTitle(day),
                            focusSaver = focusSaver,
                            focusKey = "pgc_timeline_day_${day.dateString}",
                            onClick = { selectedDate = day.dateString },
                            selected = day == selectedDay,
                        )
                    }
                }
                key(state.filter, selectedDay.dateString) {
                    val focusPrefix = "pgc_timeline_episode_${selectedDay.dateString}_"
                    val savedIndex = focusSaver.savedKeyValue().removePrefix(focusPrefix).toIntOrNull() ?: 0
                    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = savedIndex.coerceAtLeast(0))
                    TvLazyVerticalGrid(
                        columns = GridCells.Fixed(5),
                        state = gridState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        itemsIndexed(episodes, key = {
                            index,
                            episode,
                            ->
                            "${episode.seasonId}_$index"
                        }) { index, episode ->
                            SeasonCard(
                                data =
                                    SeasonCardData(
                                        seasonId = episode.seasonId,
                                        title = episode.title,
                                        subTitle =
                                            listOf(
                                                episode.publishTime,
                                                episode.publishIndex,
                                            ).filter { it.isNotBlank() }.joinToString(" · "),
                                        cover = episode.cover,
                                    ),
                                modifier =
                                    Modifier.focusSaverItem(
                                        focusSaver,
                                        "pgc_timeline_episode_${selectedDay.dateString}_$index",
                                    ),
                                onClick = { if (episode.seasonId > 0) onEpisode(episode) },
                            )
                        }
                        if (episodes.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                PgcBrowseStatus(false, false, true, false, focusSaver, onRefresh, "当天暂无更新")
                            }
                        }
                    }
                }
            }
        }
    }
    val validKeys =
        buildSet {
            add("pgc_back")
            add("pgc_refresh")
            state.availableFilters.forEach { add("pgc_timeline_filter_${it.name}") }
            state.days.forEach { add("pgc_timeline_day_${it.dateString}") }
            selectedDay?.let { day ->
                episodes.indices.forEach { add("pgc_timeline_episode_${day.dateString}_$it") }
            }
            if (state.loginRequired) add("pgc_timeline_login")
            if (state.error) add("pgc_load_more")
        }
    PgcRestoreFocus(focusSaver, validKeys)
}

internal fun timelineFilterName(filter: TimelineFilter): String =
    when (filter) {
        TimelineFilter.All -> "全部"
        TimelineFilter.Anime -> "番剧"
        TimelineFilter.GuoChuang -> "国创"
        TimelineFilter.Following -> "我的追番"
    }

internal fun timelineDayTitle(day: Timeline): String {
    val weekDay = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日").getOrNull(day.dayOfWeek - 1).orEmpty()
    return listOf(if (day.isToday) "今日" else "", day.dateString, weekDay).filter { it.isNotEmpty() }.joinToString(" ")
}
