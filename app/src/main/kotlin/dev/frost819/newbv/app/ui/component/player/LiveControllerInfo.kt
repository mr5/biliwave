package dev.frost819.newbv.app.ui.component.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.player.menu.LivePlayerMenuNavItem
import dev.frost819.newbv.core.focus.touchClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * 参照真实直播样本的三圆入口、标题上方元数据及底部简介。
 *
 * @param show 是否显示控件
 * @param title 直播间真实标题
 * @param areaName 真实分区，未取得主播名时不添加虚构作者
 * @param danmakuEnabled 弹幕开关状态
 * @param onDanmakuSwitchChange 切换弹幕
 * @param onShowSettings 未提供分类直达时的兼容设置入口
 * @param onShowPlayerMenu 清晰度、线路和简介直达
 * @param focusControls 是否允许控件获取焦点；设置浮层打开时保持可见但交出焦点
 */
@Composable
fun LiveControllerInfo(
    modifier: Modifier = Modifier,
    show: Boolean,
    title: String,
    areaName: String,
    danmakuEnabled: Boolean,
    onDanmakuSwitchChange: () -> Unit,
    onShowSettings: () -> Unit,
    onShowPlayerMenu: ((LivePlayerMenuNavItem) -> Unit)? = null,
    focusControls: Boolean = true,
) {
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    var lastFocused by remember { mutableStateOf("直播简介") }
    val windowInfo = LocalWindowInfo.current

    fun controlFocus(description: String): Modifier =
        Modifier
            .focusRequester(requesters.getOrPut(description) { FocusRequester() })
            .onFocusChanged { if (it.hasFocus) lastFocused = description }

    fun open(category: LivePlayerMenuNavItem) {
        onShowPlayerMenu?.invoke(category) ?: onShowSettings()
    }
    LaunchedEffect(show, focusControls) {
        if (show && focusControls) {
            val target = lastFocused
            delay(50)
            while (true) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                withFrameNanos { }
                if (runCatching { requesters[target]?.requestFocus() }.getOrDefault(false) == true) break
            }
        }
    }
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            modifier = Modifier.align(Alignment.BottomCenter),
            visible = show,
            enter = expandVertically(expandFrom = Alignment.Bottom),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom),
            label = "LiveControllerBottom",
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = .54f),
                                    Color.Black.copy(alpha = .68f),
                                ),
                            ),
                        ).padding(start = 40.dp, end = 40.dp, top = 56.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            if (areaName.isNotBlank()) {
                                Text(
                                    areaName,
                                    color = Color.White.copy(alpha = .85f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text(
                                "LIVE",
                                Modifier
                                    .background(
                                        Color(0xFFFF4056),
                                        RoundedCornerShape(50),
                                    ).padding(horizontal = 5.dp, vertical = 2.dp),
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            title,
                            Modifier.widthIn(max = 400.dp),
                            color = Color.White,
                            style =
                                MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 25.sp,
                                    lineHeight = 32.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    shadow = Shadow(color = Color.Black, blurRadius = 2f),
                                ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier =
                            Modifier.onPreviewKeyEvent {
                                if (it.key == Key.DirectionDown) {
                                    if (it.type == KeyEventType.KeyDown) requesters["直播简介"]?.requestFocus()
                                    true
                                } else {
                                    false
                                }
                            },
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        LiveControlCircle(
                            PlayerControlIcons.Quality,
                            "画质设置",
                            { open(LivePlayerMenuNavItem.Picture) },
                            controlFocus("画质设置"),
                        )
                        LiveControlCircle(
                            LiveLineIcon,
                            "线路设置",
                            { open(LivePlayerMenuNavItem.Line) },
                            controlFocus("线路设置"),
                        )
                        LiveControlCircle(
                            PlayerControlIcons.Danmaku,
                            "弹幕开关",
                            onDanmakuSwitchChange,
                            controlFocus("弹幕开关").semantics {
                                stateDescription = if (danmakuEnabled) "已开启" else "已关闭"
                            },
                        )
                    }
                }
                // 只是视觉分隔，直播没有可回看的时移数据，不注册进度或 seek 语义。
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(
                            1.dp,
                        ).background(Color.White.copy(alpha = .2f), RoundedCornerShape(50)),
                )
                val showInfo = { open(LivePlayerMenuNavItem.Information) }
                Surface(
                    onClick = showInfo,
                    modifier =
                        controlFocus("直播简介")
                            .semantics { contentDescription = "直播简介" }
                            .onPreviewKeyEvent {
                                if (it.key == Key.DirectionUp) {
                                    if (it.type == KeyEventType.KeyDown) requesters["画质设置"]?.requestFocus()
                                    true
                                } else {
                                    false
                                }
                            }.touchClickable(showInfo),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = Color.White.copy(alpha = .12f),
                            contentColor = Color.White.copy(alpha = .85f),
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color.Black,
                        ),
                ) {
                    Text(
                        "简介",
                        Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveControlCircle(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(32.dp).touchClickable(onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = .14f),
                contentColor = Color.White.copy(alpha = .92f),
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black,
            ),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.padding(7.dp))
    }
}

/** 参考直播的分叉线路图标，独立于播放器的媒体/音频状态。 */
private val LiveLineIcon: ImageVector by lazy {
    ImageVector
        .Builder("LiveLine", 24.dp, 24.dp, 24f, 24f)
        .apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 21f)
                verticalLineTo(13f)
                lineTo(5f, 5f)
                moveTo(12f, 13f)
                lineTo(19f, 5f)
                moveTo(3f, 8f)
                lineTo(5f, 4f)
                lineTo(9f, 5f)
                moveTo(15f, 5f)
                lineTo(19f, 4f)
                lineTo(21f, 8f)
            }
        }.build()
}
