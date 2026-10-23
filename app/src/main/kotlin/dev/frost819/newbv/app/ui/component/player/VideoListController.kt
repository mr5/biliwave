package dev.frost819.newbv.app.ui.component.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BVTheme
import kotlinx.coroutines.flow.first

/**
 * 底部横向封面选集板，保留 UGC 父条目的展开/折叠与真实子分 P 播放。
 *
 * 直接打开时定位当前播放项；跨标签打开时先聚焦“选集”，Down 再定位当前项。
 * 卡片 Up 返回标签，首末卡片不越界进入被覆盖的播放器控件。
 *
 * @param currentCid 当前播放 CID。
 * @param videoList 完整播放列表，不按可见封面数量裁剪。
 * @param onPlayNewVideo 播放不同条目；子分 P 保留父条目的 aid/epid/课程等身份。
 * @param fallbackCover 单项没有封面时使用的当前视频封面。
 * @param onShowInfo 切换简介；为空时隐藏不可用的简介标签。
 * @param onDismiss 返回或关闭此板；为空时保留宿主的返回处理。
 * @param relatedVideos 接在分集 / 合集之后的真实相关推荐，不参与分 P 编号。
 * @param onRelatedVideoClicked 推荐项的实际导航或播放动作；为空时不显示推荐项。
 * @param onPlaybackKeyEvent 可选媒体键转发，仅接收播放/暂停三种媒体键。
 * @param focusTabOnOpen 跨标签切页时聚焦标签，直接打开默认聚焦当前分集。
 */
@Composable
fun VideoListController(
    modifier: Modifier = Modifier,
    show: Boolean,
    currentCid: Long,
    videoList: List<VideoListItem>,
    onPlayNewVideo: (VideoListItem) -> Unit,
    fallbackCover: String = "",
    onShowInfo: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    onPlaybackKeyEvent: ((KeyEvent) -> Boolean)? = null,
    focusTabOnOpen: Boolean = false,
    relatedVideos: List<VideoCardData> = emptyList(),
    onRelatedVideoClicked: ((VideoCardData) -> Unit)? = null,
) {
    val currentGroups =
        videoList
            .filter {
                it.ugcPages?.any { page ->
                    page.cid == currentCid
                } == true
            }.map { it.episodeKey() }
            .toSet()
    var expandedGroups by remember(show, currentCid, videoList) { mutableStateOf(currentGroups) }
    var contentFocusRequest by remember(show, currentCid, videoList) { mutableIntStateOf(0) }
    val entries =
        episodeEntries(
            videoList,
            expandedGroups,
            if (onRelatedVideoClicked !=
                null
            ) {
                relatedVideos
            } else {
                emptyList()
            },
        )
    val currentIndex =
        entries.indexOfFirst { !it.expandable && it.video?.cid == currentCid }.takeIf { it >= 0 }
            ?: entries
                .indexOfFirst {
                    it.video?.cid == currentCid ||
                        it.video?.ugcPages?.any { page -> page.cid == currentCid } == true
                }.coerceAtLeast(0)
    val listState = rememberLazyListState()
    val tabRequester = remember { FocusRequester() }
    val currentRequester = remember { FocusRequester() }
    val windowInfo = LocalWindowInfo.current
    var currentCardFocused by remember { mutableStateOf(false) }
    var initialFocusSettled by remember(show, currentCid, videoList, focusTabOnOpen) { mutableStateOf(false) }
    var dismissRequested by remember(show) { mutableStateOf(false) }

    // 系统返回与遥控按键可能同时到达；同一次展示只向宿主发出一次关闭请求。
    fun dismissSheet() {
        if (show && onDismiss != null && !dismissRequested) {
            dismissRequested = true
            onDismiss()
        }
    }
    BackHandler(enabled = show && onDismiss != null, onBack = ::dismissSheet)

    LaunchedEffect(show, currentCid, videoList, contentFocusRequest, focusTabOnOpen) {
        if (!show) return@LaunchedEffect
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        if (entries.isNotEmpty()) {
            listState.scrollToItem(currentIndex)
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.index == currentIndex } }.first { it }
        }
        val focusTab = entries.isEmpty() || focusTabOnOpen && contentFocusRequest == 0
        while (true) {
            withFrameNanos { }
            if (!windowInfo.isWindowFocused) continue
            val accepted =
                runCatching { (if (focusTab) tabRequester else currentRequester).requestFocus() }
                    .getOrDefault(
                        false,
                    )
            if (accepted && (focusTab || currentCardFocused)) {
                initialFocusSettled = true
                break
            }
        }
    }

    AnimatedVisibility(
        visible = show,
        modifier = modifier.fillMaxSize(),
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
    ) {
        Box(
            modifier =
                Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                    when (event.key) {
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> onPlaybackKeyEvent?.invoke(event) ?: false
                        Key.Back ->
                            if (onDismiss != null) {
                                if (event.type == KeyEventType.KeyDown) dismissSheet()
                                true
                            } else {
                                false
                            }
                        else -> false
                    }
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp).padding(bottom = 20.dp)) {
                PlayerSheetTabs(
                    selected = PlayerSheetTab.Episodes,
                    hasEpisodes = true,
                    hasInfo = onShowInfo != null,
                    onInfo = { if (initialFocusSettled) onShowInfo?.invoke() },
                    onEpisodes = {},
                    selectedFocusRequester = tabRequester,
                    contentFocusRequester = currentRequester,
                    modifier =
                        Modifier.onPreviewKeyEvent { event ->
                            when (event.key) {
                                Key.DirectionDown -> {
                                    if (event.type == KeyEventType.KeyDown && entries.isNotEmpty()) {
                                        expandedGroups = expandedGroups + currentGroups
                                        contentFocusRequest++
                                    }
                                    true
                                }
                                Key.DirectionUp -> true
                                else -> false
                            }
                        },
                )
                Spacer(Modifier.height(20.dp))
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.32f))
                            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp)),
                ) {
                    if (entries.isEmpty()) {
                        Text("暂无可播放分集", modifier = Modifier.padding(20.dp), color = Color.White.copy(alpha = 0.65f))
                    } else {
                        LazyRow(
                            state = listState,
                            modifier = Modifier.fillMaxWidth().testTag("player_episode_cards"),
                            contentPadding = PaddingValues(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                                val selected = !entry.expandable && entry.video?.cid == currentCid
                                EpisodeCard(
                                    entry = entry,
                                    selected = selected,
                                    cover =
                                        entry.relatedVideo?.cover
                                            ?: entry.video
                                                ?.cover
                                                ?.ifBlank { fallbackCover }
                                                .orEmpty(),
                                    modifier =
                                        (
                                            if (index ==
                                                currentIndex
                                            ) {
                                                Modifier.focusRequester(currentRequester)
                                            } else {
                                                Modifier
                                            }
                                        ).onFocusChanged {
                                            if (index == currentIndex) currentCardFocused = it.isFocused
                                        }.onPreviewKeyEvent { event ->
                                            when (event.key) {
                                                Key.DirectionUp -> {
                                                    if (event.type ==
                                                        KeyEventType.KeyDown
                                                    ) {
                                                        tabRequester.requestFocus()
                                                    }
                                                    true
                                                }
                                                Key.DirectionDown -> true
                                                Key.DirectionLeft -> index == 0
                                                Key.DirectionRight -> index == entries.lastIndex
                                                else -> false
                                            }
                                        },
                                    onClick = {
                                        if (entry.expandable) {
                                            expandedGroups =
                                                if (entry.expanded) {
                                                    expandedGroups - entry.key
                                                } else {
                                                    expandedGroups +
                                                        entry.key
                                                }
                                        } else if (entry.relatedVideo != null) {
                                            onRelatedVideoClicked?.invoke(entry.relatedVideo)
                                        } else if (!selected) {
                                            entry.video?.let(onPlayNewVideo)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class EpisodeCardEntry(
    val video: VideoListItem?,
    val label: String,
    val key: String,
    val expandable: Boolean = false,
    val expanded: Boolean = false,
    val relatedVideo: VideoCardData? = null,
)

private fun VideoListItem.episodeKey(): String = "${aid}_${cid}_${epid ?: 0}_$courseEpisodeId"

private fun episodeEntries(
    videos: List<VideoListItem>,
    expanded: Set<String>,
    relatedVideos: List<VideoCardData>,
): List<EpisodeCardEntry> {
    val numberedParts =
        videos.size > 1 &&
            videos.map { it.aid }.distinct().size == 1 &&
            videos.all { it.ugcPages.isNullOrEmpty() && it.epid == null && it.courseSeasonId == 0L }
    return buildList {
        videos.forEachIndexed { index, video ->
            val key = video.episodeKey()
            val hasChildren = !video.ugcPages.isNullOrEmpty()
            val hasPartPrefix =
                video.title.startsWith("P", ignoreCase = true) && video.title.getOrNull(1)?.isDigit() == true
            val label = if (numberedParts && !hasPartPrefix) "P${index + 1} ${video.title}" else video.title
            add(EpisodeCardEntry(video, label, key, hasChildren, key in expanded))
            if (hasChildren && key in expanded) {
                video.ugcPages.orEmpty().forEach { page ->
                    add(
                        EpisodeCardEntry(
                            video.copy(cid = page.cid),
                            "P${page.index} ${page.title}",
                            "${key}_page_${page.cid}",
                        ),
                    )
                }
            }
        }
        // 推荐保留原始卡片目标，不能把未知 cid、PGC EP 或 BV 路由压成普通分 P。
        relatedVideos
            .distinctBy { it.avid to it.epid }
            .filter { related -> videos.none { it.aid == related.avid } }
            .forEach { related ->
                add(
                    EpisodeCardEntry(
                        video = null,
                        label = related.title,
                        key = "related_${related.avid}_${related.epid ?: 0}",
                        relatedVideo = related,
                    ),
                )
            }
    }
}

@Composable
private fun EpisodeCard(
    entry: EpisodeCardEntry,
    selected: Boolean,
    cover: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .width(140.dp)
                .testTag("episode_${entry.key}")
                .semantics {
                    this.selected = selected
                    contentDescription =
                        if (entry.expandable) "${entry.label}，${if (entry.expanded) "收起" else "展开"}子分集" else entry.label
                }.touchClickable(onClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.055f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = Color.White,
                focusedContainerColor = Color.Transparent,
                focusedContentColor = Color.White,
            ),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp))) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (entry.expandable) {
                    Icon(
                        if (entry.expanded) TvIcons.ChevronUp else TvIcons.ChevronDown,
                        contentDescription = null,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(16.dp),
                        tint = Color.White,
                    )
                }
            }
            Text(
                text = entry.label,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selected) Color(0xFFEA7DA8) else Color.White.copy(alpha = 0.92f),
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 2.dp),
            )
        }
    }
}

/**
 * 播放器列表项。
 *
 * 通用可聚焦列表项，支持选中状态、尾部图标和自定义对齐。
 *
 * @param modifier 修饰符
 * @param text 文本内容
 * @param selected 是否选中
 * @param textAlign 文本对齐方式
 * @param trailingContent 尾部内容（如展开/折叠图标）
 * @param onFocus 获得焦点回调
 * @param onClick 点击回调
 */
@Composable
fun PlayerListItem(
    modifier: Modifier = Modifier,
    text: String,
    selected: Boolean,
    textAlign: TextAlign = TextAlign.Center,
    trailingContent: (@Composable () -> Unit)? = null,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .onFocusChanged { if (it.hasFocus) onFocus() }
                .touchClickable(onClick = onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = MaterialTheme.shapes.small),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor =
                    if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                    } else {
                        Color.Transparent
                    },
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = text,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            trailingContent?.invoke()
        }
    }
}

// region Previews

@Preview(showBackground = true)
@Composable
private fun VideoListControllerPreview() {
    val sampleList =
        listOf(
            VideoListItem(
                aid = 1,
                cid = 101,
                title = "第一集",
                ugcPages =
                    listOf(
                        VideoPage(
                            cid = 201,
                            index = 1,
                            title = "P1 上半",
                            duration = 600,
                            dimension =
                                dev.frost819.newbv.biliapi.entity.video
                                    .Dimension(1920, 1080),
                        ),
                        VideoPage(
                            cid = 202,
                            index = 2,
                            title = "P1 下半",
                            duration = 600,
                            dimension =
                                dev.frost819.newbv.biliapi.entity.video
                                    .Dimension(1920, 1080),
                        ),
                    ),
            ),
            VideoListItem(aid = 2, cid = 102, title = "第二集"),
        )

    BVTheme {
        VideoListController(
            show = true,
            currentCid = 201L,
            videoList = sampleList,
            onPlayNewVideo = {},
        )
    }
}

// endregion
