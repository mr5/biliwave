package dev.frost819.newbv.app.ui.screen.pgc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.LoadingTip
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliChoiceChip
import dev.frost819.newbv.app.ui.component.design.BiliOutlinedButton
import dev.frost819.newbv.app.ui.component.dialog.EpisodeListDialog
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.navigation.PgcFeatureRoute
import dev.frost819.newbv.app.ui.navigation.VideoPlayerRoute
import dev.frost819.newbv.app.ui.screen.detail.DetailScrollColumn
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.app.viewmodel.pgc.SeasonDetailUiEffect
import dev.frost819.newbv.app.viewmodel.pgc.SeasonDetailUiState
import dev.frost819.newbv.app.viewmodel.pgc.SeasonDetailViewModel
import dev.frost819.newbv.app.viewmodel.pgc.followLabel
import dev.frost819.newbv.biliapi.entity.video.season.Episode
import dev.frost819.newbv.biliapi.entity.video.season.SeasonDetail
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.core.theme.LocalReduceMotion

/** 集数超过该值时显示网格快速选集按钮。 */
private const val SEASON_EPISODE_DIALOG_THRESHOLD = 20

/** 快速选集弹窗每页集数。 */
private const val SEASON_EPISODE_DIALOG_PAGE_SIZE = 50

/**
 * 番剧详情页路由注册。
 *
 * [SeasonDetailViewModel] 通过 SavedStateHandle 读取 [PgcFeatureRoute.seasonId]/[PgcFeatureRoute.epid]。
 */
fun NavGraphBuilder.pgcFeatureScreen(navController: NavController) {
    composable<PgcFeatureRoute> {
        SeasonDetailScreen(navController = navController)
    }
}

/**
 * 影视详情页。播放与选集操作置顶，下方按需展示系列、正片和附加分集。
 */
@Composable
private fun SeasonDetailScreen(navController: NavController) {
    val viewModel: SeasonDetailViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is SeasonDetailUiEffect.ShowToast -> {
                    ToastUtils.show(context, effect.message)
                }
                is SeasonDetailUiEffect.NavigateToPlayer -> {
                    navController.navigate(
                        VideoPlayerRoute(
                            aid = effect.aid,
                            cid = effect.cid,
                            epid = effect.epid?.toLong(),
                            title = effect.title,
                            cover = effect.cover,
                        ),
                    ) {
                        popUpTo<VideoPlayerRoute> { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    val detail = state.seasonDetail
    when {
        state.loading && detail == null -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                LoadingTip()
            }
        }
        state.error && detail == null -> {
            SeasonErrorScreen(
                message = state.errorTip,
                onRetry = { viewModel.loadSeasonDetail() },
            )
        }
        detail != null -> key(detail.seasonId) { SeasonDetailContent(detail, state, viewModel) }
    }
}

@Composable
private fun SeasonDetailContent(
    detail: SeasonDetail,
    state: SeasonDetailUiState,
    viewModel: SeasonDetailViewModel,
) {
    val focusSaver = rememberFocusSaver()
    focusSaver.RestoreFocus()
    val scrollState = rememberScrollState()

    // 快速选集弹窗状态：当前打开的是哪一行的剧集
    var showEpisodeDialog by remember { mutableStateOf(false) }
    var dialogTitle by remember { mutableStateOf("") }
    var dialogEpisodes by remember { mutableStateOf<List<Episode>>(emptyList()) }

    var headerFocused by remember { mutableStateOf(false) }
    LaunchedEffect(headerFocused) {
        if (headerFocused && scrollState.value != 0) scrollState.scrollTo(0)
    }
    DetailScrollColumn(scrollState, Modifier.background(MaterialTheme.colorScheme.background)) {
        SeasonInfoHeader(
            modifier = Modifier.onFocusChanged { headerFocused = it.hasFocus },
            detail = detail,
            state = state,
            onSelectEpisode = {
                dialogTitle = "正片"
                dialogEpisodes = detail.episodes
                showEpisodeDialog = true
            },
            onPlay = { viewModel.onPlay() },
            onToggleFollow = { viewModel.toggleFollow() },
            focusSaver = focusSaver,
        )

        if (detail.seasons.size > 1) {
            SeasonSwitcherRow(
                seasons = detail.seasons,
                currentSeasonId = detail.seasonId,
                switchTargetId = state.switchTargetId,
                failed = state.error,
                onClick = { seasonId -> viewModel.onSwitchSeason(seasonId) },
                focusSaver = focusSaver,
            )
        }

        if (detail.episodes.isNotEmpty()) {
            SeasonEpisodeRow(
                title = "正片",
                episodes = detail.episodes,
                lastPlayedCid = state.historyLastPlayedCid,
                onClick = { episode -> viewModel.onPlayEpisode(episode) },
                onShowListDialog = {
                    dialogTitle = "正片"
                    dialogEpisodes = detail.episodes
                    showEpisodeDialog = true
                },
                focusSaver = focusSaver,
                rowKey = "episodes",
            )
        }

        detail.sections.forEach { section ->
            SeasonEpisodeRow(
                title = section.title,
                episodes = section.episodes,
                lastPlayedCid = state.historyLastPlayedCid,
                onClick = { episode -> viewModel.onPlayEpisode(episode) },
                onShowListDialog = {
                    dialogTitle = section.title
                    dialogEpisodes = section.episodes
                    showEpisodeDialog = true
                },
                focusSaver = focusSaver,
                rowKey = "section_${section.id}",
            )
        }
        Spacer(Modifier.height(52.dp))
    }

    if (showEpisodeDialog) {
        val lastPlayedCid = state.historyLastPlayedCid
        val lastPlayedTime = state.historyLastPlayedTime
        EpisodeListDialog(
            title = dialogTitle,
            entries = dialogEpisodes,
            pageSize = SEASON_EPISODE_DIALOG_PAGE_SIZE,
            keyOf = { it.id },
            titleOf = { it.title },
            durationOf = { it.duration },
            playedOf = { episode ->
                // 仅记录最近一次观看的分集进度，其余分集无单集进度
                if (lastPlayedCid != 0L && episode.cid == lastPlayedCid) lastPlayedTime else 0
            },
            isCurrentOf = { episode -> lastPlayedCid != 0L && episode.cid == lastPlayedCid },
            tabLabelOf = { start, end -> "$start-$end" },
            onDismiss = { showEpisodeDialog = false },
            onSelect = { episode ->
                showEpisodeDialog = false
                viewModel.onPlayEpisode(episode)
            },
        )
    }
}

/** 与视频详情页共享首屏操作顺序。海报可触摸播放，不重复占用遥控器焦点。 */
@Composable
internal fun SeasonInfoHeader(
    detail: SeasonDetail,
    state: SeasonDetailUiState,
    onPlay: () -> Unit,
    onToggleFollow: () -> Unit,
    onSelectEpisode: () -> Unit,
    focusSaver: FocusSaver,
    modifier: Modifier = Modifier,
) {
    val hasHistory = state.historyLastPlayedCid > 0 && state.historyLastPlayedTime > 0
    val canPlay = detail.episodes.isNotEmpty()
    LaunchedEffect(Unit) {
        if (focusSaver.savedKeyValue().isEmpty()) {
            val target = if (canPlay) "play" else "follow"
            runCatching { focusSaver.focusRequesterFor(target).requestFocus() }
        }
    }
    Box(modifier.fillMaxWidth().focusGroup()) {
        SeasonArtwork(
            detail,
            modifier = Modifier.matchParentSize(),
            onPlay = onPlay.takeIf { canPlay },
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth(0.54f)
                    .heightIn(min = 272.dp)
                    .padding(start = 40.dp, top = 24.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = detail.title,
                fontSize = 34.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = (detail.styles + detail.newEpDesc).filter { it.isNotBlank() }.joinToString("  ·  ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (detail.description.isNotBlank()) {
                Text(
                    text = detail.description.trim(),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap)) {
                BiliButton(
                    onClick = onPlay,
                    enabled = canPlay,
                    contentPadding = PaddingValues(horizontal = 26.dp, vertical = 10.dp),
                    modifier = Modifier.focusSaverItem(focusSaver, "play"),
                ) {
                    Icon(TvIcons.Play, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        when {
                            !canPlay -> "暂无正片"
                            hasHistory -> "继续播放"
                            else -> "播放"
                        },
                    )
                }
                if (detail.episodes.size > 1) {
                    BiliOutlinedButton(
                        onClick = onSelectEpisode,
                        modifier = Modifier.focusSaverItem(focusSaver, "pick"),
                    ) {
                        Text("选集")
                    }
                }
                BiliChoiceChip(
                    selected = state.isFollowing,
                    enabled = !state.followPending,
                    onClick = onToggleFollow,
                    modifier = Modifier.focusSaverItem(focusSaver, "follow"),
                ) {
                    val action = detail.followLabel()
                    Text(if (state.isFollowing) "已$action" else action)
                }
            }
        }
    }
}

/** 使用首集横版剧照，缺失时保留竖版海报。渐变跟随主题底色，不做实时模糊。 */
@Composable
private fun SeasonArtwork(
    detail: SeasonDetail,
    modifier: Modifier,
    onPlay: (() -> Unit)?,
) {
    val still =
        detail.episodes
            .firstOrNull()
            ?.cover
            ?.takeIf { it.isNotBlank() && it != detail.cover }
    var stillFailed by remember(still) { mutableStateOf(false) }
    val background = MaterialTheme.colorScheme.background
    val action = if (onPlay != null) Modifier.touchClickable(onClick = onPlay) else Modifier
    Box(modifier) {
        if (still == null || stillFailed) {
            AsyncImage(
                model = detail.cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 56.dp)
                        .height(232.dp)
                        .aspectRatio(0.72f)
                        .clip(MaterialTheme.shapes.large)
                        .then(action),
            )
        } else {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.6f)
                    .fillMaxHeight()
                    .then(action),
            ) {
                AsyncImage(
                    model = still,
                    onError = { stillFailed = true },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to background,
                                0.22f to background.copy(alpha = 0.9f),
                                0.62f to Color.Transparent,
                            ),
                        ).background(
                            Brush.verticalGradient(0.62f to Color.Transparent, 1f to background),
                        ),
                )
            }
        }
    }
}

@Composable
private fun SeasonEpisodeRow(
    title: String,
    episodes: List<Episode>,
    lastPlayedCid: Long,
    onClick: (Episode) -> Unit,
    onShowListDialog: () -> Unit,
    focusSaver: FocusSaver,
    rowKey: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (rowKey != "episodes" && episodes.size > SEASON_EPISODE_DIALOG_THRESHOLD) {
                BiliOutlinedButton(
                    onClick = onShowListDialog,
                    modifier = Modifier.focusSaverItem(focusSaver, "${rowKey}_pick"),
                ) { Text("选集") }
            }
            // 与 UGC 详情页一致：显示「上次播放到」按钮，一键回到断点分集
            if (episodes.size > 1 && lastPlayedCid != 0L) {
                val lastEpisode = episodes.find { it.cid == lastPlayedCid }
                if (lastEpisode != null) {
                    BiliOutlinedButton(
                        onClick = { onClick(lastEpisode) },
                        modifier = Modifier.focusSaverItem(focusSaver, "${rowKey}_resume"),
                    ) {
                        Icon(TvIcons.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("上次播放到：${lastEpisode.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        val focusRequester = focusSaver.focusRequesterFor(rowKey)
        LazyRow(
            modifier =
                Modifier
                    .focusRestorer(focusRequester)
                    .onFocusChanged { if (it.hasFocus) focusSaver.saveFocusedKey(rowKey) }
                    .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = BiliWaveDesign.FocusInset),
        ) {
            items(episodes) { episode ->
                val epKey = "${rowKey}_${episode.id}"
                EpisodeCard(
                    episode = episode,
                    isLastWatched = lastPlayedCid != 0L && episode.cid == lastPlayedCid,
                    onClick = { onClick(episode) },
                    modifier =
                        if (episode == episodes.first()) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        },
                    focusSaver = focusSaver,
                    epKey = epKey,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeCard(
    episode: Episode,
    isLastWatched: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusSaver: FocusSaver,
    epKey: String,
) {
    val bounds = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) bounds.bringIntoView()
    }
    Column(
        modifier =
            modifier
                .width(176.dp)
                .bringIntoViewRequester(bounds)
                .padding(bottom = BiliWaveDesign.FocusInset)
                .focusSaverItem(focusSaver, epKey)
                .onFocusChanged { focused = it.hasFocus },
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.6f)
                    .touchClickable(onClick = onClick),
            onClick = onClick,
            shape = CardDefaults.shape(MaterialTheme.shapes.large),
            scale = CardDefaults.scale(focusedScale = if (LocalReduceMotion.current) 1f else BiliWaveDesign.FocusScale),
            border =
                CardDefaults.border(
                    focusedBorder =
                        Border(
                            border =
                                androidx.compose.foundation.BorderStroke(
                                    3.dp,
                                    MaterialTheme.colorScheme.border,
                                ),
                            shape = MaterialTheme.shapes.large,
                        ),
                ),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    modifier = Modifier.fillMaxSize(),
                    model = episode.cover,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                )
                if (isLastWatched) {
                    Text(
                        text = "上次观看",
                        modifier =
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(7.dp)
                                .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        color = Color.White,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = episode.title,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SeasonSwitcherRow(
    seasons: List<dev.frost819.newbv.biliapi.entity.video.season.PgcSeason>,
    currentSeasonId: Int,
    switchTargetId: Int?,
    failed: Boolean,
    onClick: (Int) -> Unit,
    focusSaver: FocusSaver,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val target = seasons.firstOrNull { it.seasonId == switchTargetId }
        Text(
            text =
                when {
                    target == null -> "系列"
                    failed -> "${target.shortTitle} 加载失败，再次选择可重试"
                    else -> "正在加载 ${target.shortTitle}…"
                },
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 40.dp),
        )
        val focusRequester = focusSaver.focusRequesterFor("seasons")
        LazyRow(
            modifier =
                Modifier
                    .focusRestorer(focusRequester)
                    .onFocusChanged { if (it.hasFocus) focusSaver.saveFocusedKey("seasons") }
                    .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = BiliWaveDesign.FocusInset),
        ) {
            items(seasons) { season ->
                val seasonKey = "season_${season.seasonId}"
                SeasonChip(
                    title = if (failed && season == target) "重试 ${season.shortTitle}" else season.shortTitle,
                    isCurrent = season.seasonId == currentSeasonId,
                    onClick = { onClick(season.seasonId) },
                    modifier =
                        if (season == seasons.first()) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        },
                    focusSaver = focusSaver,
                    chipKey = seasonKey,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeasonChip(
    title: String,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusSaver: FocusSaver,
    chipKey: String,
) {
    BiliChoiceChip(
        selected = isCurrent,
        onClick = onClick,
        modifier = modifier.focusSaverItem(focusSaver, chipKey),
    ) {
        Text(title)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeasonErrorScreen(
    message: String,
    onRetry: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = message.ifBlank { "加载失败" },
                color = MaterialTheme.colorScheme.onSurface,
            )
            BiliButton(onClick = onRetry, modifier = Modifier.focusRequester(focusRequester)) {
                Text("重试")
            }
        }
    }
}
