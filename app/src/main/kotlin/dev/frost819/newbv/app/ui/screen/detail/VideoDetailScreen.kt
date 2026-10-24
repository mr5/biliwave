package dev.frost819.newbv.app.ui.screen.detail

import android.graphics.Bitmap
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.SuggestionChip
import androidx.tv.material3.SuggestionChipDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.LoadingTip
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.comment.CommentDialogMode
import dev.frost819.newbv.app.ui.component.comment.CommentsDialog
import dev.frost819.newbv.app.ui.component.dialog.EpisodeListButton
import dev.frost819.newbv.app.ui.component.dialog.EpisodeListDialog
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.videocard.SmallVideoCard
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.navigation.SearchResultRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.VideoDetailRoute
import dev.frost819.newbv.app.ui.navigation.VideoPlayerRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.ui.state.VideoInteractionAction
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.comment.CommentUiState
import dev.frost819.newbv.app.viewmodel.comment.CommentViewModel
import dev.frost819.newbv.app.viewmodel.common.CollectWatchLaterEffects
import dev.frost819.newbv.app.viewmodel.common.WatchLaterViewModel
import dev.frost819.newbv.app.viewmodel.detail.VideoDetailUiEffect
import dev.frost819.newbv.app.viewmodel.detail.VideoDetailUiState
import dev.frost819.newbv.app.viewmodel.detail.VideoDetailViewModel
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.entity.video.Tag
import dev.frost819.newbv.biliapi.entity.video.VideoDetail
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import dev.frost819.newbv.biliapi.entity.video.season.Episode
import dev.frost819.newbv.core.focus.focusInvertedColors
import dev.frost819.newbv.core.focus.touchClickable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private const val PART_LIST_DIALOG_THRESHOLD = 5
private const val PART_LIST_DIALOG_PAGE_SIZE = 20

/**
 * 视频详情页路由注册。
 *
 * 从 [VideoDetailRoute] 读取 aid，通过 Hilt 注入 [VideoDetailViewModel]。
 */
fun NavGraphBuilder.videoDetailScreen(navController: NavController) {
    composable<VideoDetailRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<VideoDetailRoute>()
        VideoDetailScreen(
            navController = navController,
            aid = route.aid,
        )
    }
}

/**
 * 视频详情页。
 *
 * 布局自上而下：
 * 1. 左侧标题、UP、统计、简介及操作，右侧封面
 * 2. 标签
 * 3. 多分 P 的选集入口（弹窗含历史进度条）
 * 4. 合集列表（文字按钮 + 进度条）
 * 5. 相关视频（封面 + 标题 + UP + 播放量/弹幕/时长）
 */
@Composable
private fun VideoDetailScreen(
    navController: NavController,
    aid: Long,
) {
    val viewModel: VideoDetailViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is VideoDetailUiEffect.ShowToast -> {
                    ToastUtils.show(context, effect.message)
                }
                is VideoDetailUiEffect.NavigateToSeason -> {
                    // TODO(实现 PGC 番剧详情页跳转)
                }
            }
        }
    }

    when {
        state.loading && state.detail == null -> LoadingScreen()
        state.error && state.detail == null -> {
            ErrorScreen(
                message = state.errorTip,
                onRetry = { viewModel.loadVideoDetail() },
            )
        }
        state.detail != null ->
            state.detail?.let { detail ->
                val commentViewModel: CommentViewModel = hiltViewModel()
                VideoDetailContent(
                    detail = detail,
                    state = state,
                    viewModel = viewModel,
                    navController = navController,
                    lastPlayedCid = state.historyLastPlayedCid,
                    lastPlayedTime = state.historyLastPlayedTime,
                    commentViewModel = commentViewModel,
                )
            }
    }
}

@Composable
private fun LoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        LoadingTip()
    }
}

@Composable
private fun ErrorScreen(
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
            Surface(
                modifier =
                    Modifier
                        .focusRequester(focusRequester)
                        .touchClickable(onClick = onRetry),
                onClick = onRetry,
                shape = ClickableSurfaceDefaults.shape(shape = MaterialTheme.shapes.medium),
                border =
                    ClickableSurfaceDefaults.border(
                        focusedBorder =
                            Border(
                                border =
                                    androidx.compose.foundation.BorderStroke(
                                        2.dp,
                                        MaterialTheme.colorScheme.border,
                                    ),
                                shape = MaterialTheme.shapes.medium,
                            ),
                    ),
                colors =
                    focusInvertedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
            ) {
                Text(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    text = "重试",
                )
            }
        }
    }
}

/**
 * 从封面提取的详情环境色。
 * @property top 顶部较深色场。
 * @property middle 中部饱和色场。
 * @property bottom 底部暖色场。
 * @property accent 浅色主操作颜色。
 * @property selection 饱和选集高亮颜色。
 */
internal data class DetailAmbientPalette(
    val top: Color,
    val middle: Color,
    val bottom: Color,
    val accent: Color,
    val selection: Color,
)

/**
 * 从小尺寸封面的 ARGB 像素提取饱和主色，忽略白色标题和暗色留白。
 * 中性封面回退到近黑色场；操作色随主色轻微偏暖并提高明度。
 */
internal fun detailAmbientPalette(pixels: IntArray): DetailAmbientPalette {
    val weights = FloatArray(36)
    pixels.forEach { pixel ->
        val red = ((pixel ushr 16) and 255) / 255f
        val green = ((pixel ushr 8) and 255) / 255f
        val blue = (pixel and 255) / 255f
        val max = maxOf(red, green, blue)
        val min = minOf(red, green, blue)
        val delta = max - min
        val saturation = if (max == 0f) 0f else delta / max
        if ((pixel ushr 24) > 25 && max > 0.08f && saturation > 0.2f) {
            val hue =
                when (max) {
                    red -> 60f * ((green - blue) / delta)
                    green -> 60f * ((blue - red) / delta + 2f)
                    else -> 60f * ((red - green) / delta + 4f)
                }.let { (it + 360f) % 360f }
            weights[(hue / 10f).toInt().coerceIn(0, 35)] += saturation * max
        }
    }
    val dominantBucket = weights.indices.maxByOrNull { weights[it] } ?: 0
    if (weights[dominantBucket] == 0f) {
        return DetailAmbientPalette(
            Color(0xFF080A0B),
            Color(0xFF161B1C),
            Color(0xFF080A0B),
            Color(0xFFD0D2D4),
            Color(0xFFCCD0D4),
        )
    }
    val hue = dominantBucket * 10f + 5f
    val strength = (weights.sum() / pixels.size.coerceAtLeast(1) / 0.35f).coerceIn(0.1f, 1f)
    return DetailAmbientPalette(
        top = Color.hsv(hue, 0.72f, 0.28f * strength),
        middle = Color.hsv((hue + 5f) % 360f, 0.65f, 0.42f * strength),
        bottom = Color.hsv((hue + 35f) % 360f, 0.66f, 0.34f * strength),
        accent = Color.hsv((hue + 35f) % 360f, 0.22f * strength, 0.94f),
        selection = Color.hsv((hue + 35f) % 360f, 0.55f, 0.93f),
    )
}

/** 详情页及页底社区内容共用从封面提取的环境色。 */
internal val detailAmbientPaletteLocal = staticCompositionLocalOf { detailAmbientPalette(intArrayOf()) }

// 首屏恢复需要真实父滚动状态；标题的最小 bringIntoView 不包含其上方页面留白。
private val detailScrollStateLocal = staticCompositionLocalOf<ScrollState?> { null }

/**
 * 详情页共用滚动容器。
 *
 * TV 的默认焦点滚动会将播放按钮移动到屏幕中部，导致标题离开首屏。
 * 此处仅在目标超出视口时滚动，保留首屏信息的相对位置。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoDetailScrollLayout(
    cover: String,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val bringIntoViewSpec =
        remember {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float =
                    when {
                        offset < 0f -> offset
                        offset + size > containerSize -> offset + size - containerSize
                        else -> 0f
                    }
            }
        }
    var ambientPalette by remember(cover) { mutableStateOf(detailAmbientPalette(intArrayOf())) }
    var ambientBackdrop by remember(cover) { mutableStateOf<ImageBitmap?>(null) }
    val requestKey = remember(cover) { Any() }
    val activeRequestKey by rememberUpdatedState(requestKey)
    val context = LocalContext.current
    val ambientRequest =
        remember(cover, context) {
            ImageRequest
                .Builder(context)
                .data(cover)
                .size(32, 18)
                .allowHardware(false)
                .build()
        }
    Box(
        modifier =
            modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(ambientPalette.top, ambientPalette.middle, ambientPalette.bottom)),
            ),
    ) {
        ambientBackdrop?.let { backdrop ->
            Image(
                bitmap = backdrop,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.Medium,
            )
        }
        // 独立 key 会取消旧 Coil 请求；代际检查额外挡住取消前已排队的成功/失败回调。
        key(requestKey) {
            AsyncImage(
                model = ambientRequest,
                contentDescription = null,
                modifier = Modifier.size(1.dp).alpha(0f),
                onSuccess = { success ->
                    if (activeRequestKey === requestKey) {
                        val assets =
                            runCatching {
                                val decoded =
                                    success.result.image.toBitmap(
                                        DETAIL_BACKDROP_WIDTH,
                                        DETAIL_BACKDROP_HEIGHT,
                                    )
                                val bitmap =
                                    Bitmap.createScaledBitmap(
                                        decoded,
                                        DETAIL_BACKDROP_WIDTH,
                                        DETAIL_BACKDROP_HEIGHT,
                                        true,
                                    )
                                val pixels = IntArray(DETAIL_BACKDROP_WIDTH * DETAIL_BACKDROP_HEIGHT)
                                bitmap.getPixels(
                                    pixels,
                                    0,
                                    DETAIL_BACKDROP_WIDTH,
                                    0,
                                    0,
                                    DETAIL_BACKDROP_WIDTH,
                                    DETAIL_BACKDROP_HEIGHT,
                                )
                                val backdrop =
                                    detailAmbientBackdrop(pixels)?.let { colors ->
                                        Bitmap
                                            .createBitmap(
                                                colors,
                                                DETAIL_BACKDROP_WIDTH,
                                                DETAIL_BACKDROP_HEIGHT,
                                                Bitmap.Config.ARGB_8888,
                                            ).asImageBitmap()
                                    }
                                detailAmbientPalette(pixels) to backdrop
                            }.getOrNull()
                        ambientPalette = assets?.first ?: detailAmbientPalette(intArrayOf())
                        ambientBackdrop = assets?.second
                    }
                },
                onError = {
                    if (activeRequestKey === requestKey) {
                        ambientPalette = detailAmbientPalette(intArrayOf())
                        ambientBackdrop = null
                    }
                },
            )
        }
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides bringIntoViewSpec,
            detailAmbientPaletteLocal provides ambientPalette,
            detailScrollStateLocal provides scrollState,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun VideoDetailContent(
    detail: VideoDetail,
    state: VideoDetailUiState,
    viewModel: VideoDetailViewModel,
    navController: NavController,
    lastPlayedCid: Long,
    lastPlayedTime: Int,
    commentViewModel: CommentViewModel,
) {
    val playbackCid = resolveDetailPlaybackCid(detail, lastPlayedCid)
    val validHistoryCid = lastPlayedCid.takeIf { it == playbackCid } ?: 0L
    val focusSaver = rememberFocusSaver()
    focusSaver.RestoreFocus()
    val commentState by commentViewModel.uiState.collectAsStateWithLifecycle()
    val watchLaterViewModel: WatchLaterViewModel = hiltViewModel()
    CollectWatchLaterEffects(watchLaterViewModel)
    val watchLaterAids by watchLaterViewModel.addedAids.collectAsStateWithLifecycle()
    val pendingWatchLaterAids by watchLaterViewModel.pendingAids.collectAsStateWithLifecycle()
    LaunchedEffect(detail.aid) { watchLaterViewModel.loadMembership() }

    LaunchedEffect(detail.aid) {
        commentViewModel.load(detail.aid)
    }

    var showPartListDialog by remember { mutableStateOf(false) }
    var showSeasonListDialog by remember { mutableStateOf(false) }
    var showFavoriteDialog by remember { mutableStateOf(false) }
    var seasonDialogSectionIndex by remember { mutableStateOf(0) }
    var seasonDialogEpisodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var seasonDialogTitle by remember { mutableStateOf("") }
    var showCommentsDialog by remember { mutableStateOf(false) }

    VideoDetailScrollLayout(cover = detail.cover) {
        VideoInfoHeader(
            detail = detail,
            isLiked = state.isLiked,
            isCoined = state.isCoined,
            pendingAction = state.pendingInteraction?.takeIf { it.aid == detail.aid }?.action,
            isFavorite = state.isFavorite,
            isFollowing = state.isFollowing,
            onToggleLike = { viewModel.toggleLike(!state.isLiked) },
            onSendCoin = { viewModel.sendCoin() },
            onOneClickTriple = { viewModel.oneClickTripleAction() },
            onToggleFavorite = {
                if (state.isFavorite) {
                    showFavoriteDialog = true
                } else {
                    viewModel.toggleFavorite()
                }
            },
            onToggleFollow = { viewModel.toggleFollow() },
            onShowComments = { showCommentsDialog = true },
            onAddWatchLater = { watchLaterViewModel.toggle(aid = detail.aid, bvid = detail.bvid) },
            isWatchLater = detail.aid in watchLaterAids,
            pendingWatchLater = detail.aid in pendingWatchLaterAids,
            onClickTag = { tag ->
                navController.navigate(SearchResultRoute(keyword = tag.name))
            },
            onPlayVideo = {
                val playCid = playbackCid
                viewModel.updateVideoList(detail.aid, playCid, detail.title)
                navController.navigate(
                    VideoPlayerRoute(
                        aid = detail.aid,
                        cid = playCid,
                        bvid = detail.bvid,
                        title = detail.title,
                        cover = detail.cover,
                    ),
                ) {
                    popUpTo<VideoPlayerRoute> { inclusive = true }
                    launchSingleTop = true
                }
            },
            onClickUp = {
                navController.navigate(
                    UserSpaceRoute(mid = detail.author.mid, name = detail.author.name, face = detail.author.face),
                )
            },
            focusSaver = focusSaver,
            lastPlayedCid = validHistoryCid,
            lastPlayedTime = lastPlayedTime,
        )

        if (detail.pages.size > 1) {
            VideoDetailPartRow(
                pages = detail.pages,
                currentCid = playbackCid,
                lastPlayedCid = validHistoryCid,
                lastPlayedTime = lastPlayedTime,
                onClick = { page ->
                    viewModel.updateVideoList(detail.aid, page.cid, detail.title)
                    navController.navigate(
                        VideoPlayerRoute(
                            aid = detail.aid,
                            cid = page.cid,
                            bvid = detail.bvid,
                            title = detail.title,
                            cover = detail.cover,
                        ),
                    ) {
                        popUpTo<VideoPlayerRoute> { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onShowList = { showPartListDialog = true },
                focusSaver = focusSaver,
            )
        }

        if (detail.relatedVideos.isNotEmpty()) {
            RelatedVideoRow(
                videos = detail.relatedVideos,
                onClick = { cardData -> navController.navigateFromVideoCard(cardData) },
                navController = navController,
                focusSaver = focusSaver,
                onAddWatchLater = { watchLaterViewModel.addToView(aid = it) },
            )
        }

        detail.ugcSeason?.let { season ->
            season.sections.forEachIndexed { sectionIndex, section ->
                VideoUgcSeasonRow(
                    title = if (season.sections.size == 1) season.title else section.title,
                    episodes = section.episodes,
                    lastPlayedCid = validHistoryCid,
                    lastPlayedTime = lastPlayedTime,
                    onClick = { episode ->
                        viewModel.updateVideoList(sectionIndex)
                        navController.navigate(
                            VideoPlayerRoute(
                                aid = episode.aid,
                                cid = episode.cid,
                                title = episode.title,
                                cover = episode.cover,
                            ),
                        ) {
                            popUpTo<VideoPlayerRoute> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onShowListDialog = {
                        seasonDialogSectionIndex = sectionIndex
                        seasonDialogEpisodes = section.episodes
                        seasonDialogTitle = if (season.sections.size == 1) season.title else section.title
                        showSeasonListDialog = true
                    },
                    focusSaver = focusSaver,
                )
            }
        }

        VideoDetailTagsRow(
            tags = detail.tags,
            onClickTag = { tag -> navController.navigate(SearchResultRoute(keyword = tag.name)) },
            focusSaver = focusSaver,
            nextSectionFocusRequester = focusSaver.focusRequesterFor("comments_bottom_entry"),
        )
        VideoDetailCommentsRow(
            state = commentState.takeIf { it.aid == detail.aid } ?: CommentUiState(aid = detail.aid),
            onShowComments = { showCommentsDialog = true },
            onRetry = commentViewModel::refresh,
            focusSaver = focusSaver,
        )
    }

    if (showPartListDialog) {
        VideoPartListDialog(
            pages = detail.pages,
            currentCid = playbackCid,
            lastPlayedCid = validHistoryCid,
            lastPlayedTime = lastPlayedTime,
            onDismiss = { showPartListDialog = false },
            onSelect = { page ->
                showPartListDialog = false
                viewModel.updateVideoList(detail.aid, page.cid, detail.title)
                navController.navigate(
                    VideoPlayerRoute(
                        aid = detail.aid,
                        cid = page.cid,
                        title = detail.title,
                        cover = detail.cover,
                    ),
                ) {
                    popUpTo<VideoPlayerRoute> { inclusive = true }
                    launchSingleTop = true
                }
            },
        )
    }

    if (showSeasonListDialog) {
        VideoEpisodeListDialog(
            title = seasonDialogTitle,
            episodes = seasonDialogEpisodes,
            lastPlayedCid = validHistoryCid,
            lastPlayedTime = lastPlayedTime,
            onDismiss = { showSeasonListDialog = false },
            onSelect = { episode ->
                showSeasonListDialog = false
                viewModel.updateVideoList(seasonDialogSectionIndex)
                navController.navigate(
                    VideoPlayerRoute(
                        aid = episode.aid,
                        cid = episode.cid,
                        title = episode.title,
                        cover = episode.cover,
                    ),
                ) {
                    popUpTo<VideoPlayerRoute> { inclusive = true }
                    launchSingleTop = true
                }
            },
        )
    }

    if (showFavoriteDialog) {
        FavoriteFolderDialog(
            folders = state.favoriteFolders,
            selectedFolderIds = state.videoFavoriteFolderIds,
            onDismiss = { showFavoriteDialog = false },
            onUpdate = { folderIds ->
                viewModel.updateFavorite(folderIds)
            },
        )
    }

    if (showCommentsDialog) {
        CommentsDialog(
            aid = detail.aid,
            mode = CommentDialogMode.Detail,
            viewModel = commentViewModel,
            onDismiss = { showCommentsDialog = false },
            backgroundCover = detail.cover,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FavoriteFolderDialog(
    folders: List<FavoriteFolderMetadata>,
    selectedFolderIds: Set<Long>,
    onDismiss: () -> Unit,
    onUpdate: (List<Long>) -> Unit,
) {
    val selectedIds = remember { androidx.compose.runtime.mutableStateListOf<Long>() }
    val defaultFocusRequester = remember { FocusRequester() }

    LaunchedEffect(selectedFolderIds) {
        selectedIds.clear()
        selectedIds.addAll(selectedFolderIds)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier =
                Modifier
                    .focusRequester(defaultFocusRequester)
                    .onGloballyPositioned {
                        runCatching { defaultFocusRequester.requestFocus() }
                    }.width(500.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(20.dp),
        ) {
            Column {
                Text(
                    text = "选择收藏夹",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 16.dp),
                )

                androidx.compose.foundation.layout.FlowRow(
                    modifier =
                        Modifier
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    folders.forEachIndexed { index, folder ->
                        val selected = selectedIds.contains(folder.id)
                        androidx.tv.material3.FilterChip(
                            selected = selected,
                            onClick = {
                                if (selectedIds.contains(folder.id)) {
                                    selectedIds.remove(folder.id)
                                } else {
                                    selectedIds.add(folder.id)
                                }
                                onUpdate(selectedIds.toList())
                            },
                            modifier =
                                Modifier.touchClickable(
                                    onClick = {
                                        if (selectedIds.contains(folder.id)) {
                                            selectedIds.remove(folder.id)
                                        } else {
                                            selectedIds.add(folder.id)
                                        }
                                        onUpdate(selectedIds.toList())
                                    },
                                ),
                        ) {
                            Text(
                                text = folder.title,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 视频详情的首屏信息与操作区。
 *
 * 文案和主操作置于左侧，封面置于右侧；默认焦点落到播放按钮，
 * 所有导航入口共用详情页的 [focusSaver]，以便从播放器和 UP 空间返回。
 * [lastPlayedCid] 与 [lastPlayedTime] 用于在单 P 封面下保留真实观看历史。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun VideoInfoHeader(
    detail: VideoDetail,
    isLiked: Boolean,
    isCoined: Boolean,
    isFavorite: Boolean,
    isFollowing: Boolean,
    onToggleLike: () -> Unit,
    onSendCoin: () -> Unit,
    onOneClickTriple: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleFollow: () -> Unit,
    onShowComments: () -> Unit,
    onAddWatchLater: () -> Unit,
    onClickTag: (Tag) -> Unit,
    onPlayVideo: () -> Unit,
    onClickUp: () -> Unit,
    focusSaver: FocusSaver,
    lastPlayedCid: Long = 0L,
    lastPlayedTime: Int = 0,
    pendingAction: VideoInteractionAction? = null,
    isWatchLater: Boolean = false,
    pendingWatchLater: Boolean = false,
) {
    val dateFormat = remember { SimpleDateFormat("yyyy/M/d HH:mm", Locale.getDefault()) }
    val initialFocusKey = remember { focusSaver.savedKeyValue() }
    var showTags by rememberSaveable { mutableStateOf(initialFocusKey.startsWith("tag_")) }
    var isUpFocused by remember { mutableStateOf(false) }
    var isFollowFocused by remember { mutableStateOf(false) }
    var isCoverFocused by remember { mutableStateOf(false) }
    val detailScrollState = detailScrollStateLocal.current
    val scope = rememberCoroutineScope()
    val isTitleAnchorFocused = isUpFocused || isFollowFocused || isCoverFocused

    LaunchedEffect(isTitleAnchorFocused) {
        if (isTitleAnchorFocused) {
            // 等按钮自己的最小焦点滚动启动后，恢复真正页首及原始 top padding。
            // 焦点离开首行时本 effect 会取消，不影响简介和社区的正常滚动。
            withFrameNanos { }
            detailScrollState?.scrollTo(0)
        }
    }

    LaunchedEffect(Unit) {
        if (initialFocusKey.isEmpty()) {
            runCatching { focusSaver.focusRequesterFor("play").requestFocus() }
        }
    }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 40.dp, end = 40.dp, top = 26.dp, bottom = 28.dp)
                .onPreviewKeyEvent {
                    if (isTitleAnchorFocused && it.key == Key.DirectionUp) {
                        // 手动滚动不会改变焦点；首行上键也必须回绝对起点，而非仅露出标题。
                        if (it.type == KeyEventType.KeyDown) scope.launch { detailScrollState?.scrollTo(0) }
                        true
                    } else {
                        false
                    }
                },
    ) {
        Text(
            modifier = Modifier.widthIn(max = 600.dp),
            text = detail.title,
            style =
                MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = Color.White,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(50.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = onClickUp,
                        modifier =
                            Modifier
                                .weight(1f, fill = false)
                                .offset(x = (-10).dp)
                                .testTag("detail_author")
                                .onFocusChanged { isUpFocused = it.isFocused }
                                .focusSaverItem(focusSaver, "up")
                                .touchClickable(onClick = onClickUp),
                        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                        colors = focusInvertedColors(Color.Transparent, Color.White),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AsyncImage(
                                model = detail.author.face,
                                contentDescription = null,
                                modifier =
                                    Modifier
                                        .size(
                                            44.dp,
                                        ).clip(RoundedCornerShape(50))
                                        .testTag("detail_author_avatar"),
                                contentScale = ContentScale.Crop,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = detail.author.name,
                                    style =
                                        MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = detailAuthorSubtitle(detail.authorFollowerCount),
                                    fontSize = 14.sp,
                                    color =
                                        if (isUpFocused) {
                                            Color.Black.copy(alpha = 0.7f)
                                        } else {
                                            Color.White.copy(alpha = 0.55f)
                                        },
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = onToggleFollow,
                        modifier =
                            Modifier
                                .size(32.dp)
                                .onFocusChanged { isFollowFocused = it.isFocused }
                                .focusSaverItem(focusSaver, "follow")
                                .touchClickable(onClick = onToggleFollow),
                        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
                        colors = focusInvertedColors(Color.Transparent, Color(0xFF969A9C)),
                    ) {
                        Icon(
                            imageVector = if (isFollowing) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isFollowing) "已关注" else "关注",
                            modifier = Modifier.padding(5.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    DetailMetadata(TvIcons.Calendar, dateFormat.format(detail.publishDate))
                    DetailMetadata(TvIcons.Live, detail.stat.view.toWanString())
                    Surface(
                        onClick = onShowComments,
                        modifier =
                            Modifier
                                .offset(x = (-8).dp)
                                .testTag("detail_comments")
                                .focusSaverItem(focusSaver, "comments")
                                .touchClickable(onClick = onShowComments),
                        colors = focusInvertedColors(Color.Transparent, Color.White.copy(alpha = 0.55f)),
                    ) {
                        DetailMetadata(
                            TvIcons.Comments,
                            detail.stat.reply.toWanString(),
                            "评论",
                            color = LocalContentColor.current,
                            modifier =
                                Modifier
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("detail_comments_content"),
                        )
                    }
                    DetailMetadata(TvIcons.Coin, detail.stat.coin.toWanString())
                    if (detail.tags.isNotEmpty()) {
                        Surface(
                            onClick = { showTags = !showTags },
                            modifier =
                                Modifier
                                    .size(22.dp)
                                    .focusSaverItem(focusSaver, "tags_toggle")
                                    .touchClickable(onClick = { showTags = !showTags }),
                            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
                            colors = focusInvertedColors(Color.Transparent, Color(0xFF969A9C)),
                        ) {
                            Icon(
                                imageVector = TvIcons.More,
                                contentDescription = "标签",
                                modifier = Modifier.padding(2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(if (detail.description.isNotBlank()) 6.dp else 14.dp))
                if (detail.description.isNotBlank()) {
                    VideoDescription(description = detail.description, focusSaver = focusSaver)
                } else {
                    Spacer(Modifier.height(20.dp))
                }
                Spacer(
                    Modifier.height(
                        when {
                            detail.description.isBlank() -> 24.dp
                            detail.description.length > 100 -> 40.dp
                            else -> 16.dp
                        },
                    ),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayButton(onClick = onPlayVideo, modifier = Modifier.focusSaverItem(focusSaver, "play"))
                    ActionButton(
                        text = "稍后再看",
                        icon = if (isWatchLater) TvIcons.WatchLaterAdded else TvIcons.WatchLater,
                        highlighted = isWatchLater,
                        pending = pendingWatchLater,
                        blocked = pendingWatchLater,
                        onClick = onAddWatchLater,
                        modifier = Modifier.focusSaverItem(focusSaver, "watch_later"),
                        iconOnly = true,
                    )
                    ActionButton(
                        text = detail.stat.like.toWanString(),
                        icon = if (isLiked) TvIcons.LikeFilled else TvIcons.Like,
                        highlighted = isLiked,
                        pending =
                            pendingAction == VideoInteractionAction.Like ||
                                pendingAction == VideoInteractionAction.Triple,
                        blocked = pendingAction != null,
                        onClick = onToggleLike,
                        onLongClick = onOneClickTriple,
                        modifier = Modifier.focusSaverItem(focusSaver, "like"),
                        accessibilityLabel = "点赞",
                    )
                    ActionButton(
                        text = detail.stat.coin.toWanString(),
                        icon = if (isCoined) TvIcons.CoinFilled else TvIcons.Coin,
                        highlighted = isCoined,
                        pending =
                            pendingAction == VideoInteractionAction.Coin ||
                                pendingAction == VideoInteractionAction.Triple,
                        blocked = pendingAction != null,
                        onClick = onSendCoin,
                        modifier = Modifier.focusSaverItem(focusSaver, "coin"),
                        accessibilityLabel = "投币",
                    )
                    ActionButton(
                        text = detail.stat.favorite.toWanString(),
                        icon = if (isFavorite) TvIcons.FavoriteFilled else TvIcons.Favorite,
                        highlighted = isFavorite,
                        pending =
                            pendingAction == VideoInteractionAction.Favorite ||
                                pendingAction == VideoInteractionAction.Triple,
                        blocked = pendingAction != null,
                        onClick = onToggleFavorite,
                        modifier = Modifier.focusSaverItem(focusSaver, "favorite"),
                        accessibilityLabel = "收藏",
                    )
                }
            }
            Column(
                modifier = Modifier.width(250.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Card(
                    modifier =
                        Modifier
                            .padding(top = 22.dp)
                            .width(250.dp)
                            .aspectRatio(16f / 9f)
                            .onFocusChanged { isCoverFocused = it.isFocused }
                            .focusSaverItem(focusSaver, "cover")
                            .touchClickable(onClick = onPlayVideo),
                    onClick = onPlayVideo,
                    shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = CardDefaults.scale(focusedScale = 1.025f),
                    border =
                        CardDefaults.border(
                            focusedBorder =
                                Border(
                                    border =
                                        androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            Color.White.copy(alpha = 0.7f),
                                        ),
                                    shape = RoundedCornerShape(10.dp),
                                ),
                        ),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(
                            modifier = Modifier.fillMaxSize(),
                            model = detail.cover,
                            contentDescription = "视频封面，播放",
                            contentScale = ContentScale.Crop,
                        )
                        val totalDuration = detail.pages.sumOf { it.duration.toLong() } * 1_000L
                        if (totalDuration > 0) {
                            Text(
                                text = totalDuration.formatHourMinSec(),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(12.dp)
                                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50))
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                singlePartHistoryLabel(detail.pages, lastPlayedCid, lastPlayedTime)?.let { history ->
                    Text(
                        text = history,
                        fontSize = 12.sp,
                        color = detailAmbientPaletteLocal.current.accent.copy(alpha = 0.65f),
                    )
                }
            }
        }
        if (showTags) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(detail.tags, key = { it.id }) { tag ->
                    SuggestionChip(
                        onClick = { onClickTag(tag) },
                        modifier =
                            Modifier
                                .focusSaverItem(focusSaver, "tag_${tag.id}")
                                .touchClickable(onClick = { onClickTag(tag) }),
                        scale = SuggestionChipDefaults.scale(focusedScale = 1f),
                        shape = SuggestionChipDefaults.shape(shape = RoundedCornerShape(50)),
                    ) {
                        Text(text = tag.name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/**
 * 详情页分 P 横向列表，标题右侧入口打开分页弹窗。
 * 每个 chip 保留独立 CID 焦点 key、当前高亮和历史进度。
 */
@Composable
internal fun VideoDetailPartRow(
    pages: List<VideoPage>,
    currentCid: Long,
    lastPlayedCid: Long,
    lastPlayedTime: Int,
    onClick: (VideoPage) -> Unit,
    onShowList: () -> Unit,
    focusSaver: FocusSaver,
) {
    val palette = detailAmbientPaletteLocal.current
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = pages.indexOfFirst { it.cid == currentCid }.coerceAtLeast(0),
        )
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "分集 (${pages.size})",
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Surface(
                onClick = onShowList,
                modifier =
                    Modifier
                        .size(32.dp)
                        .focusSaverItem(focusSaver, "parts_entry")
                        .touchClickable(onClick = onShowList),
                shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                colors =
                    ClickableSurfaceDefaults.colors(
                        containerColor = palette.selection.copy(alpha = 0.2f),
                        contentColor = Color.White.copy(alpha = 0.7f),
                        focusedContainerColor = palette.accent,
                        focusedContentColor = Color.Black,
                    ),
                border =
                    ClickableSurfaceDefaults.border(
                        border =
                            Border(
                                border = BorderStroke(0.7.dp, palette.selection.copy(alpha = 0.6f)),
                                shape = CircleShape,
                            ),
                    ),
            ) {
                Icon(
                    imageVector = TvIcons.ChevronRight,
                    contentDescription = "全部分集 ${pages.size}",
                    modifier = Modifier.padding(6.dp),
                )
            }
        }
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(30.dp),
        ) {
            items(pages, key = { it.cid }) { page ->
                val isCurrent = page.cid == currentCid
                val played = if (page.cid == lastPlayedCid) lastPlayedTime else 0
                Surface(
                    onClick = { onClick(page) },
                    modifier =
                        Modifier
                            .height(34.dp)
                            .widthIn(max = 400.dp)
                            .focusSaverItem(focusSaver, "part_${page.cid}")
                            .semantics { selected = isCurrent }
                            .touchClickable(onClick = { onClick(page) }),
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.025f),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor = if (isCurrent) palette.selection else Color.White.copy(alpha = 0.55f),
                            focusedContainerColor = palette.accent,
                            focusedContentColor = Color.Black,
                        ),
                    border =
                        ClickableSurfaceDefaults.border(
                            border =
                                Border(
                                    border =
                                        BorderStroke(
                                            1.dp,
                                            if (isCurrent) palette.selection else palette.accent.copy(alpha = 0.45f),
                                        ),
                                    shape = RoundedCornerShape(50),
                                ),
                        ),
                ) {
                    Box {
                        if (played != 0 && page.duration > 0) {
                            val ratio = if (played < 0) 1f else (played.toFloat() / page.duration).coerceIn(0f, 1f)
                            Box(Modifier.matchParentSize()) {
                                Box(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth(ratio)
                                        .height(2.dp)
                                        .background(palette.selection.copy(alpha = 0.5f)),
                                )
                            }
                        }
                        Text(
                            text = "P${page.index} ${page.title}",
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetadata(
    icon: ImageVector,
    text: String,
    description: String? = null,
    color: Color = Color.White.copy(alpha = 0.55f),
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(16.dp),
            tint = color,
        )
        Text(text = text, fontSize = 14.sp, lineHeight = 20.sp, color = color)
    }
}

@Composable
private fun PlayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = detailAmbientPaletteLocal.current.accent
    Surface(
        onClick = onClick,
        modifier = modifier.width(114.dp).height(48.dp).touchClickable(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.025f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = accent.copy(alpha = 0.84f),
                contentColor = Color.Black,
                focusedContainerColor = accent,
                focusedContentColor = Color.Black,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(text = "播放", fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ActionButton(
    text: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    accessibilityLabel: String = text,
    pending: Boolean = false,
    blocked: Boolean = false,
) {
    val accent = detailAmbientPaletteLocal.current.accent
    var isFocused by remember { mutableStateOf(false) }
    val click = { if (!blocked) onClick() }
    val longClick: (() -> Unit)? = onLongClick?.let { action -> { if (!blocked) action() } }
    Surface(
        modifier =
            modifier
                .onFocusChanged { isFocused = it.isFocused }
                .semantics {
                    selected = highlighted
                    stateDescription =
                        if (pending) {
                            "处理中"
                        } else if (highlighted) {
                            "已$accessibilityLabel"
                        } else {
                            "未$accessibilityLabel"
                        }
                }.testTag("detail_action_$accessibilityLabel")
                .height(32.dp)
                .widthIn(min = if (iconOnly) 46.dp else 64.dp)
                .touchClickable(onClick = click, onLongClick = longClick),
        onClick = click,
        onLongClick = longClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        border =
            ClickableSurfaceDefaults.border(
                border =
                    Border(
                        border = BorderStroke(0.8.dp, accent.copy(alpha = if (highlighted) 0.7f else 0.22f)),
                        shape = RoundedCornerShape(50),
                    ),
            ),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Black.copy(alpha = if (highlighted) 0.1f else 0.035f),
                contentColor = if (highlighted) accent.copy(alpha = 0.95f) else Color.White,
                focusedContainerColor = accent,
                focusedContentColor = Color.Black,
            ),
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp).height(32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = accessibilityLabel,
                modifier = Modifier.size(18.dp).testTag("detail_action_icon_$accessibilityLabel"),
            )
            if (pending) {
                CircularProgressIndicator(
                    Modifier.size(14.dp).testTag("detail_action_progress_$accessibilityLabel"),
                    color = LocalContentColor.current,
                    strokeWidth = 2.dp,
                )
            }
            if (!iconOnly) {
                Text(
                    text = if (pending) "处理中…" else text,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color =
                        if (isFocused || highlighted) {
                            LocalContentColor.current
                        } else {
                            Color.White.copy(alpha = 0.65f)
                        },
                )
            }
        }
    }
}

@Composable
private fun VideoDescription(
    description: String,
    focusSaver: FocusSaver,
) {
    var expanded by remember { mutableStateOf(false) }
    val focusRequester = focusSaver.focusRequesterFor("description")

    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .offset(x = (-10).dp)
                .testTag("detail_description")
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.hasFocus) focusSaver.saveFocusedKey("description") }
                .touchClickable(onClick = { expanded = !expanded }),
        colors =
            focusInvertedColors(
                containerColor = Color.Transparent,
                contentColor = Color.White.copy(alpha = 0.55f),
            ),
        shape = ClickableSurfaceDefaults.shape(shape = MaterialTheme.shapes.medium),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        border =
            ClickableSurfaceDefaults.border(
                focusedBorder =
                    Border(
                        border =
                            androidx.compose.foundation.BorderStroke(
                                2.dp,
                                MaterialTheme.colorScheme.border,
                            ),
                        shape = MaterialTheme.shapes.medium,
                    ),
            ),
        onClick = { expanded = !expanded },
    ) {
        Text(
            modifier =
                Modifier
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("detail_description_text")
                    .animateContentSize(),
            text = description,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * UGC 合集分集列表行。
 *
 * 文字按钮样式（无封面），带历史进度条。
 * 超过 [PART_LIST_DIALOG_THRESHOLD] 个分集时显示网格按钮，点击弹出分页弹窗。
 * 有历史记录且分集数 > 1 时显示历史跳转按钮。
 *
 * @param title 行标题。
 * @param episodes 分集列表。
 * @param lastPlayedCid 上次播放的 CID。
 * @param lastPlayedTime 上次播放进度（秒）。
 * @param onClick 点击分集回调。
 * @param onShowListDialog 点击网格按钮回调。
 */
@Composable
private fun VideoUgcSeasonRow(
    title: String,
    episodes: List<Episode>,
    lastPlayedCid: Long,
    lastPlayedTime: Int,
    onClick: (Episode) -> Unit,
    onShowListDialog: () -> Unit,
    focusSaver: FocusSaver,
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
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (episodes.size > PART_LIST_DIALOG_THRESHOLD) {
                Surface(
                    onClick = onShowListDialog,
                    modifier = Modifier.touchClickable(onClick = onShowListDialog),
                    shape = ClickableSurfaceDefaults.shape(shape = MaterialTheme.shapes.small),
                    colors =
                        focusInvertedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Apps,
                        contentDescription = "网格列表",
                        modifier =
                            Modifier
                                .padding(4.dp)
                                .size(20.dp),
                    )
                }
            }
        }
        val focusRequester = focusSaver.focusRequesterFor("seasons")
        LazyRow(
            modifier =
                Modifier
                    .onFocusChanged { if (it.hasFocus) focusSaver.saveFocusedKey("seasons") }
                    .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(horizontal = 40.dp),
        ) {
            items(episodes) { episode ->
                val played = if (episode.cid == lastPlayedCid) lastPlayedTime else 0
                EpisodeListButton(
                    title = episode.title,
                    duration = episode.duration,
                    played = played,
                    isCurrent = false,
                    onClick = { onClick(episode) },
                    modifier =
                        if (episode == episodes.first()) {
                            Modifier.focusRequester(focusRequester).focusSaverItem(focusSaver, "episode_${episode.cid}")
                        } else {
                            Modifier.focusSaverItem(focusSaver, "episode_${episode.cid}")
                        },
                )
            }
        }
    }
}

@Composable
private fun RelatedVideoRow(
    videos: List<RelatedVideo>,
    onClick: (VideoCardData) -> Unit,
    navController: NavController,
    focusSaver: FocusSaver,
    onAddWatchLater: (Long) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "推荐",
            style =
                MaterialTheme.typography.titleMedium.copy(
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            color = Color(0xFFF5F5F7),
            modifier = Modifier.padding(horizontal = 40.dp),
        )
        val focusRequester = focusSaver.focusRequesterFor("related")
        LazyRow(
            modifier =
                Modifier
                    .onFocusChanged { if (it.hasFocus) focusSaver.saveFocusedKey("related") }
                    .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(30.dp),
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(horizontal = 40.dp),
        ) {
            items(videos) { video ->
                val cardData = VideoCardData.fromRelatedVideo(video)
                SmallVideoCard(
                    modifier =
                        if (video == videos.first()) {
                            Modifier
                                .width(180.dp)
                                .focusRequester(focusRequester)
                                .focusSaverItem(focusSaver, "related_${video.aid}")
                        } else {
                            Modifier
                                .width(180.dp)
                                .focusSaverItem(focusSaver, "related_${video.aid}")
                        },
                    data = cardData,
                    onClick = { onClick(cardData) },
                    onGoToDetailPage = { onClick(cardData) },
                    onGoToUpPage =
                        video.author?.mid?.let { mid ->
                            {
                                navController.navigate(
                                    UserSpaceRoute(
                                        mid = mid,
                                        name = video.author?.name ?: "",
                                        face = video.author?.face,
                                    ),
                                )
                            }
                        },
                    onAddWatchLater = { onAddWatchLater(video.aid) },
                )
            }
        }
    }
}

/**
 * 详情页分 P 全屏网格弹窗。
 *
 * 五列文本格保留所有分 P，打开时定位当前分 P；使用独立 Dialog 隔离遥控器焦点。
 * 历史进度在格子底部显示，选择时仍由外层执行原有播放器导航。
 */
@Composable
internal fun VideoPartListDialog(
    pages: List<VideoPage>,
    currentCid: Long,
    lastPlayedCid: Long,
    lastPlayedTime: Int,
    onDismiss: () -> Unit,
    onSelect: (VideoPage) -> Unit,
) {
    val palette = detailAmbientPaletteLocal.current
    val focusSaver = rememberFocusSaver()
    val targetIndex = pages.indexOfFirst { it.cid == currentCid }.coerceAtLeast(0)
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = targetIndex)
    focusSaver.RestoreFocus()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(pages, currentCid) {
            if (pages.isEmpty()) return@LaunchedEffect
            gridState.scrollToItem(targetIndex)
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex } }.first { it }
            repeat(3) {
                withFrameNanos { }
                val requester = focusSaver.focusRequesterFor("dialog_part_${pages[targetIndex].cid}")
                if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
        Box(
            modifier =
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(palette.top.copy(alpha = 0.92f), Color.Black.copy(alpha = 0.96f))),
                ),
        ) {
            TvLazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                pivotFraction = 0.12f,
            ) {
                items(pages, key = { it.cid }) { page ->
                    val played = if (page.cid == lastPlayedCid) lastPlayedTime else 0
                    Box(modifier = Modifier.height(88.dp), contentAlignment = Alignment.Center) {
                        Surface(
                            onClick = { onSelect(page) },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .focusSaverItem(focusSaver, "dialog_part_${page.cid}")
                                    .semantics { selected = page.cid == currentCid }
                                    .touchClickable(onClick = { onSelect(page) }),
                            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            colors =
                                ClickableSurfaceDefaults.colors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color.White,
                                    focusedContainerColor = Color(0xFFC9C5D1).copy(alpha = 0.7f),
                                    focusedContentColor = Color.White,
                                ),
                        ) {
                            Box {
                                Text(
                                    text = "P${page.index} ${page.title}",
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                                if (played != 0 && page.duration > 0) {
                                    val ratio =
                                        if (played < 0) {
                                            1f
                                        } else {
                                            (played.toFloat() / page.duration).coerceIn(0f, 1f)
                                        }
                                    Box(Modifier.matchParentSize()) {
                                        Box(
                                            Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth(ratio)
                                                .height(2.dp)
                                                .background(palette.selection.copy(alpha = 0.6f)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * UGC 合集分集列表弹窗。
 *
 * 当分集数量超过 [PART_LIST_DIALOG_THRESHOLD] 时显示。
 * 委托给通用 [EpisodeListDialog]，每页 [PART_LIST_DIALOG_PAGE_SIZE] 个。
 *
 * @param title 弹窗标题。
 * @param episodes 全部分集列表。
 * @param lastPlayedCid 上次播放 CID。
 * @param lastPlayedTime 上次播放进度（秒）。
 * @param onDismiss 关闭弹窗回调。
 * @param onSelect 选择分集回调。
 */
@Composable
private fun VideoEpisodeListDialog(
    title: String,
    episodes: List<Episode>,
    lastPlayedCid: Long,
    lastPlayedTime: Int,
    onDismiss: () -> Unit,
    onSelect: (Episode) -> Unit,
) {
    EpisodeListDialog(
        title = title,
        entries = episodes,
        pageSize = PART_LIST_DIALOG_PAGE_SIZE,
        keyOf = { it.cid },
        titleOf = { it.title },
        durationOf = { it.duration },
        playedOf = { if (it.cid == lastPlayedCid) lastPlayedTime else 0 },
        isCurrentOf = { false },
        tabLabelOf = { start, end -> "$start-$end" },
        onDismiss = onDismiss,
        onSelect = onSelect,
    )
}

/** 续播 CID 必须属于当前详情；旧共享状态残留时恢复到当前有效默认分 P。 */
internal fun resolveDetailPlaybackCid(
    detail: VideoDetail,
    historyCid: Long,
): Long {
    val pages = detail.pages.filter { it.cid > 0L }
    if (pages.any { it.cid == historyCid }) return historyCid
    if (detail.cid > 0L && (pages.isEmpty() || pages.any { it.cid == detail.cid })) return detail.cid
    return pages.firstOrNull()?.cid ?: 0L
}
