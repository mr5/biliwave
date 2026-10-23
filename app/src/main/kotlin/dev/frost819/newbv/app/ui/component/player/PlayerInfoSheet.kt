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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.core.focus.touchClickable
import kotlinx.coroutines.flow.first

/**
 * 播放器内的底部简介卡；保持视频上下文，提供真实简介、从头播放及完整详情入口。
 *
 * 封面、时长、清晰度和字幕标记均由当前媒体状态传入，缺少的数据不编造占位值。
 */
@Composable
internal fun PlayerInfoSheet(
    show: Boolean,
    title: String,
    authorName: String,
    description: String,
    cover: String,
    durationMillis: Long,
    qualityBadge: String,
    hasSubtitles: Boolean,
    hasEpisodes: Boolean,
    onShowEpisodes: () -> Unit,
    onOpenFullDetail: () -> Unit,
    onFromStart: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onPlaybackKeyEvent: (KeyEvent) -> Boolean = { false },
) {
    val tabFocusRequester = remember { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }
    val windowInfo = LocalWindowInfo.current
    var dismissRequested by remember(show) { mutableStateOf(false) }

    // Android 系统返回和遥控按键共用关闭请求，避免退出动画期间重复回调。
    fun dismissSheet() {
        if (show && !dismissRequested) {
            dismissRequested = true
            onDismiss()
        }
    }
    BackHandler(enabled = show, onBack = ::dismissSheet)
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        while (true) {
            withFrameNanos { }
            if (windowInfo.isWindowFocused && runCatching { tabFocusRequester.requestFocus() }.getOrDefault(false)) {
                break
            }
        }
    }
    AnimatedVisibility(
        visible = show,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .testTag("player-info-sheet")
                    .onPreviewKeyEvent { event ->
                        when {
                            event.key == Key.Back -> {
                                if (event.type == KeyEventType.KeyDown) dismissSheet()
                                true
                            }
                            else -> onPlaybackKeyEvent(event)
                        }
                    },
        ) {
            PlayerSheetScrim()
            Column(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 40.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                PlayerSheetTabs(
                    selected = PlayerSheetTab.Info,
                    hasEpisodes = hasEpisodes,
                    onInfo = {},
                    onEpisodes = onShowEpisodes,
                    selectedFocusRequester = tabFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                )
                PlayerInfoCard(
                    title = title,
                    authorName = authorName,
                    description = description,
                    cover = cover,
                    durationMillis = durationMillis,
                    qualityBadge = qualityBadge,
                    hasSubtitles = hasSubtitles,
                    tabFocusRequester = tabFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onOpenFullDetail = onOpenFullDetail,
                    onFromStart = onFromStart,
                )
            }
        }
    }
}

/** 面板共享的底部渐暗层，保留上半部视频与弹幕。 */
@Composable
internal fun BoxScope.PlayerSheetScrim() {
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(250.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.70f)))),
    )
}

/** 简介和选集共用的玻璃表面边界与透明度。 */
internal fun Modifier.playerSheetGlass(): Modifier =
    clip(RoundedCornerShape(22.dp))
        .background(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.13f), Color(0xFF191A1D).copy(alpha = 0.72f)),
            ),
        ).border(0.7.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(22.dp))

@Composable
private fun PlayerInfoCard(
    title: String,
    authorName: String,
    description: String,
    cover: String,
    durationMillis: Long,
    qualityBadge: String,
    hasSubtitles: Boolean,
    tabFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    onOpenFullDetail: () -> Unit,
    onFromStart: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().playerSheetGlass().padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = cover,
            contentDescription = null,
            modifier = Modifier.width(180.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = authorName.ifBlank { title },
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = description.ifBlank { title },
                    modifier = Modifier.weight(1f),
                    color = Color.White.copy(alpha = 0.63f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                PlayerInfoAction(
                    text = "更多",
                    modifier =
                        Modifier
                            .focusRequester(contentFocusRequester)
                            .focusProperties { up = tabFocusRequester },
                    onClick = onOpenFullDetail,
                    compact = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                if (durationMillis > 0) {
                    val seconds = durationMillis / 1_000
                    Text(
                        text =
                            if (seconds >= 3_600) {
                                "${seconds / 3_600}小时${seconds / 60 % 60}分钟"
                            } else {
                                "${seconds / 60}分钟${seconds % 60}秒"
                            },
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = Color.White,
                    )
                }
                if (qualityBadge.isNotBlank()) PlayerInfoBadge(qualityBadge)
                if (hasSubtitles) PlayerInfoBadge("CC")
            }
        }
        Column(modifier = Modifier.width(180.dp)) {
            PlayerInfoAction(
                text = "从头开始",
                onClick = onFromStart,
                modifier = Modifier.fillMaxWidth().focusProperties { up = tabFocusRequester },
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun PlayerInfoBadge(text: String) {
    Text(
        text = text,
        modifier = Modifier.border(0.8.dp, Color.White, RoundedCornerShape(1.dp)).padding(horizontal = 2.dp),
        color = Color.White,
        fontWeight = FontWeight.SemiBold,
        fontSize = 9.sp,
        lineHeight = 11.sp,
    )
}

@Composable
private fun PlayerInfoAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Surface(
        modifier = modifier.testTag("player_info_action_$text").touchClickable(onClick = onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (compact) Color.Transparent else Color.White.copy(alpha = 0.22f),
                contentColor = Color.White,
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black,
            ),
    ) {
        Row(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = 6.dp)
                    .testTag("player_info_action_content_$text"),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) Icon(TvIcons.Play, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
        }
    }
}
