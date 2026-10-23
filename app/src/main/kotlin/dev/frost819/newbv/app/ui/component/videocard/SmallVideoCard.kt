package dev.frost819.newbv.app.ui.component.videocard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.interaction.InputMethod
import dev.frost819.newbv.core.interaction.currentInputMethod
import dev.frost819.newbv.core.theme.BVTypography
import dev.frost819.newbv.core.theme.LocalReduceMotion

/**
 * 小型视频卡片。
 *
 * 展示约 1.625:1 封面、统计信息、单行标题与紧凑的创作者信息。
 * 支持长按显示快捷操作（稍后再看/详情/UP 页）。
 *
 * 长按行为（与原版 BV 一致）：
 * - 长按后 [showActions] 切为 true，封面替换为操作按钮行
 * - 自动将焦点移至第一个操作按钮
 * - D-Pad center 释放不会误触发按钮点击（[releaseLongPress] 守卫）
 * - 失焦或返回键自动关闭操作面板
 *
 * @param data 卡片数据。
 * @param onClick 点击卡片回调。
 * @param onAddWatchLater 稍后再看回调（null 时不显示按钮）。
 * @param onGoToDetailPage 详情页回调（null 时不显示按钮）。
 * @param onGoToUpPage UP 主页回调（null 时不显示按钮）。
 * @param onRemoveWatchLater 移除稍后再看回调（null 时不显示按钮）。
 * @param showCreatorAvatar 是否显示创作者头像；作者空间关闭头像，并在名字旁显示真实发布时间。
 * @param showDanmakuCount 是否显示封面弹幕计数；作者空间按参考仅显示观看数和时长。
 */
@Composable
fun SmallVideoCard(
    modifier: Modifier = Modifier,
    data: VideoCardData,
    onClick: () -> Unit,
    onAddWatchLater: (() -> Unit)? = null,
    onGoToDetailPage: (() -> Unit)? = null,
    onGoToUpPage: (() -> Unit)? = null,
    onRemoveWatchLater: (() -> Unit)? = null,
    showCreatorAvatar: Boolean = true,
    showDanmakuCount: Boolean = true,
) {
    var showActions by remember { mutableStateOf(false) }
    var releaseLongPress by remember { mutableStateOf(false) }
    var coverHasFocus by remember { mutableStateOf(false) }
    val firstButtonRequester = remember { FocusRequester() }
    val isTouchMode = currentInputMethod() == InputMethod.Touch
    val coverShape = RoundedCornerShape(6.dp)

    val hasAnyAction =
        onAddWatchLater != null ||
            onGoToDetailPage != null ||
            onGoToUpPage != null ||
            onRemoveWatchLater != null

    BackHandler(enabled = showActions) {
        showActions = false
    }

    LaunchedEffect(showActions) {
        if (showActions && hasAnyAction) {
            firstButtonRequester.requestFocus()
        } else if (!showActions) {
            releaseLongPress = false
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Card(
            onClick = { if (!showActions) onClick() },
            onLongClick = {
                if (hasAnyAction) showActions = true
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.625f)
                    .testTag("video_cover_${data.avid}")
                    .touchClickable(
                        onClick = { if (!showActions) onClick() },
                        onLongClick = { if (hasAnyAction) showActions = true },
                    ).onFocusChanged { focusState ->
                        coverHasFocus = focusState.hasFocus
                        if (!focusState.hasFocus) showActions = false
                    },
            shape = CardDefaults.shape(coverShape),
            scale = CardDefaults.scale(focusedScale = if (isTouchMode || LocalReduceMotion.current) 1f else 1.15f),
            border = CardDefaults.border(focusedBorder = Border.None),
        ) {
            if (showActions) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    onRemoveWatchLater?.let { action ->
                        IconButton(
                            onClick = {
                                if (!isTouchMode && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                Modifier
                                    .focusRequester(firstButtonRequester)
                                    .touchClickable(onClick = {
                                        if (!isTouchMode && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    }),
                        ) {
                            Icon(
                                imageVector = TvIcons.Trash,
                                contentDescription = "移除稍后再看",
                            )
                        }
                    }

                    onAddWatchLater?.let { action ->
                        val addIsFirst = onRemoveWatchLater == null
                        IconButton(
                            onClick = {
                                if (!isTouchMode && addIsFirst && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                if (addIsFirst) {
                                    Modifier
                                        .focusRequester(firstButtonRequester)
                                        .touchClickable(onClick = {
                                            if (!isTouchMode && addIsFirst && !releaseLongPress) {
                                                releaseLongPress = true
                                            } else {
                                                action()
                                            }
                                        })
                                } else {
                                    Modifier.touchClickable(onClick = {
                                        if (!isTouchMode && addIsFirst && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    })
                                },
                        ) {
                            Icon(
                                imageVector = TvIcons.WatchLater,
                                contentDescription = "稍后再看",
                            )
                        }
                    }

                    onGoToDetailPage?.let { action ->
                        val detailIsFirst = onRemoveWatchLater == null && onAddWatchLater == null
                        IconButton(
                            onClick = {
                                if (!isTouchMode && detailIsFirst && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                if (detailIsFirst) {
                                    Modifier
                                        .focusRequester(firstButtonRequester)
                                        .touchClickable(onClick = {
                                            if (!isTouchMode && detailIsFirst && !releaseLongPress) {
                                                releaseLongPress = true
                                            } else {
                                                action()
                                            }
                                        })
                                } else {
                                    Modifier.touchClickable(onClick = {
                                        if (!isTouchMode && detailIsFirst && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    })
                                },
                        ) {
                            Icon(
                                imageVector = TvIcons.Info,
                                contentDescription = "详情",
                            )
                        }
                    }

                    onGoToUpPage?.let { action ->
                        val upIsFirst =
                            onRemoveWatchLater == null &&
                                onAddWatchLater == null &&
                                onGoToDetailPage == null
                        IconButton(
                            onClick = {
                                if (!isTouchMode && upIsFirst && !releaseLongPress) {
                                    releaseLongPress = true
                                    return@IconButton
                                }
                                action()
                            },
                            modifier =
                                if (upIsFirst) {
                                    Modifier
                                        .focusRequester(firstButtonRequester)
                                        .touchClickable(onClick = {
                                            if (!isTouchMode && upIsFirst && !releaseLongPress) {
                                                releaseLongPress = true
                                            } else {
                                                action()
                                            }
                                        })
                                } else {
                                    Modifier.touchClickable(onClick = {
                                        if (!isTouchMode && upIsFirst && !releaseLongPress) {
                                            releaseLongPress = true
                                        } else {
                                            action()
                                        }
                                    })
                                },
                        ) {
                            Icon(
                                imageVector = TvIcons.Up,
                                contentDescription = "UP主主页",
                            )
                        }
                    }
                }
            } else {
                CardCover(
                    cover = data.cover,
                    play = data.playString,
                    danmaku = data.danmakuString,
                    time = data.timeString,
                    progress = data.progress,
                    showDanmakuCount = showDanmakuCount,
                )
            }
        }

        CardInfo(
            modifier = Modifier.fillMaxWidth().offset(y = if (coverHasFocus && !isTouchMode) 10.dp else 0.dp),
            title = data.title,
            upName = data.upName,
            upAvatar = data.upAvatar,
            pubTime = data.pubTime,
            showCreatorAvatar = showCreatorAvatar,
        )
    }
}

/**
 * 卡片封面区域。
 *
 * 封面图片 + 底部渐变遮罩 + 播放数/弹幕数/时长统计。
 */
@Composable
private fun CardCover(
    modifier: Modifier = Modifier,
    cover: String,
    play: String,
    danmaku: String,
    time: String,
    progress: Float? = null,
    showDanmakuCount: Boolean = true,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AsyncImage(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp)),
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
        )

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.72f),
                                ),
                        ),
                    ),
        )

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).testTag("video_cover_stats")) {
                if (play.isNotBlank()) {
                    Text(
                        modifier = Modifier.testTag("video_cover_play"),
                        text = "${play}观看",
                        style = BVTypography.videoStats,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showDanmakuCount) {
                    Text(
                        modifier = Modifier.testTag("video_cover_danmaku"),
                        text = "${danmaku.ifBlank { "-" }}弹幕",
                        style = BVTypography.videoStats,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // 时长始终保留完整宽度；需要显示弹幕的页面使用独立第二行，避免窄卡挤成省略号。
            Spacer(Modifier.width(6.dp))
            Text(
                modifier = Modifier.testTag("video_cover_duration"),
                text = time,
                style = BVTypography.videoStats,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }

        if (progress != null && progress > 0f) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                        }.background(Color.White.copy(alpha = 0.3f)),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.secondary),
                )
            }
        }
    }
}

/**
 * 卡片信息区域。
 *
 * 圆形创作者头像旁展示标题与 UP 主名，缺失头像时使用身份图标。
 * 普通卡片的发布时间保留在无障碍描述中；作者空间关闭头像时将真实日期显示在名字旁。
 */
@Composable
private fun CardInfo(
    modifier: Modifier = Modifier,
    title: String,
    upName: String,
    pubTime: String?,
    upAvatar: String? = null,
    showCreatorAvatar: Boolean = true,
) {
    var avatarLoaded by remember(upAvatar) { mutableStateOf(false) }
    Row(
        modifier = modifier.padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showCreatorAvatar) {
            Box(modifier = Modifier.size(24.dp).clip(CircleShape)) {
                if (!avatarLoaded) {
                    Icon(
                        imageVector = TvIcons.Account,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                        modifier = Modifier.fillMaxSize().testTag("video_creator_fallback"),
                    )
                }
                if (!upAvatar.isNullOrBlank()) {
                    AsyncImage(
                        model = upAvatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onSuccess = { avatarLoaded = true },
                        onError = { avatarLoaded = false },
                        modifier = Modifier.fillMaxSize().testTag("video_creator_avatar"),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = BVTypography.videoTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            if (showCreatorAvatar) {
                Text(
                    modifier =
                        Modifier.semantics {
                            if (!pubTime.isNullOrBlank()) stateDescription = pubTime
                        },
                    text = upName,
                    style = BVTypography.videoCreator,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = upName,
                        modifier = Modifier.weight(1f, fill = false),
                        style = BVTypography.videoCreator,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                    )
                    if (!pubTime.isNullOrBlank()) {
                        Text(
                            text = pubTime,
                            modifier = Modifier.testTag("video_creator_date"),
                            style = BVTypography.videoCreator,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f),
                        )
                    }
                }
            }
        }
    }
}

// region Previews

@Preview(showBackground = true)
@Composable
private fun SmallVideoCardPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        SmallVideoCard(
            modifier = Modifier.width(380.dp),
            data =
                VideoCardData(
                    avid = 1L,
                    cid = 10L,
                    title = "这是一个测试视频标题，可能会很长很长很长很长很长",
                    cover = "",
                    upName = "测试UP主名称",
                    upMid = 100L,
                    playString = "12.3万",
                    danmakuString = "9999",
                    timeString = "10:42",
                    pubTime = "7月29日",
                ),
            onClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CardCoverPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        Box(modifier = Modifier.width(380.dp)) {
            Box(modifier = Modifier.aspectRatio(1.625f)) {
                CardCover(
                    cover = "",
                    play = "12.3万",
                    danmaku = "9999",
                    time = "10:42",
                    progress = 0.6f,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CardInfoPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        Box(modifier = Modifier.width(380.dp)) {
            CardInfo(
                title = "这是一个测试视频标题，可能会很长很长很长很长很长",
                upName = "测试UP主名称",
                pubTime = "7月29日",
            )
        }
    }
}

// endregion
