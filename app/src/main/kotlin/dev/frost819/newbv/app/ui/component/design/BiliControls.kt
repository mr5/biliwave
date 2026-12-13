package dev.frost819.newbv.app.ui.component.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.core.theme.LocalReduceMotion
import androidx.compose.material3.LocalContentColor as CommonContentColor
import androidx.compose.material3.LocalTextStyle as CommonTextStyle

/** 基础交互的唯一默认样式入口，兼容深浅主题与减少动画设置。 */
object BiliControlDefaults {
    /** 是否使用深色内容背景，以当前主题的前景亮度判断。 */
    @Composable
    fun isDark(): Boolean = MaterialTheme.colorScheme.onSurface.luminance() > 0.5f

    /** 中性色底与前景，焦点反色独立于持久选中状态，不绘制额外彩色焦点环。 */
    @Composable
    fun colors(
        selected: Boolean = false,
        outlined: Boolean = false,
    ): ClickableSurfaceColors {
        val dark = isDark()
        val foreground = if (dark) Color(0xFFF5F2EE) else Color(0xFF282421)
        return ClickableSurfaceDefaults.colors(
            containerColor =
                foreground.copy(
                    alpha =
                        if (selected) {
                            0.22f
                        } else if (outlined) {
                            0.06f
                        } else {
                            0.12f
                        },
                ),
            contentColor = foreground,
            focusedContainerColor = if (dark) Color.White else Color(0xFF282421),
            focusedContentColor = if (dark) Color.Black else Color.White,
            disabledContainerColor = foreground.copy(alpha = 0.06f),
            disabledContentColor = foreground.copy(alpha = BiliWaveDesign.DisabledAlpha),
        )
    }

    /** 控件焦点缩放；减少动画时保持原尺寸，不创建持续动画。 */
    @Composable
    fun focusScale(): ClickableSurfaceScale =
        ClickableSurfaceDefaults.scale(focusedScale = if (LocalReduceMotion.current) 1f else BiliWaveDesign.FocusScale)

    /**
     * 播放器透明胶囊：未聚焦不额外铺底，白色焦点独立于当前值的勾选标记。
     * selected 只供旧多列菜单的当前栏目保留轻量底色，普通浮层行不传入该值。
     */
    @Composable
    fun overlayColors(selected: Boolean = false): ClickableSurfaceColors =
        ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF171717),
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color.White.copy(alpha = BiliWaveDesign.DisabledAlpha),
        )

    /** 紧凑菜单使用更小的放大范围，减少动画时保持尺寸不变。 */
    @Composable
    fun overlayScale(): ClickableSurfaceScale =
        ClickableSurfaceDefaults.scale(
            focusedScale = if (LocalReduceMotion.current) 1f else BiliWaveDesign.OverlayFocusScale,
        )

    /** 深浅主题一致的面板底色。 */
    @Composable
    fun panelColor(): Color = if (isDark()) Color(0xFF373534) else Color(0xFFF4F1ED)
}

/** 标准胶囊操作按钮；统一内边距、反色焦点、触控与遥控回调。 */
@Composable
fun BiliButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues =
        PaddingValues(BiliWaveDesign.ControlHorizontalPadding, BiliWaveDesign.ControlVerticalPadding),
    content: @Composable RowScope.() -> Unit,
) {
    ControlButton(onClick, modifier, enabled, onLongClick, contentPadding, false, content)
}

/** 次要动作按钮，使用同一焦点和间距，常态底色更轻。 */
@Composable
fun BiliOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues =
        PaddingValues(BiliWaveDesign.ControlHorizontalPadding, BiliWaveDesign.ControlVerticalPadding),
    content: @Composable RowScope.() -> Unit,
) {
    ControlButton(onClick, modifier, enabled, onLongClick, contentPadding, true, content)
}

@Composable
private fun ControlButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    onLongClick: (() -> Unit)?,
    contentPadding: PaddingValues,
    outlined: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    val click = { if (enabled) onClick() }
    val longClick: (() -> Unit)? = onLongClick?.let { action -> { if (enabled) action() } }
    Surface(
        onClick = click,
        onLongClick = longClick,
        enabled = enabled,
        modifier =
            modifier
                .heightIn(min = BiliWaveDesign.ControlHeight)
                .semantics { role = Role.Button }
                .touchClickable(click, longClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = BiliControlDefaults.colors(outlined = outlined),
        scale = BiliControlDefaults.focusScale(),
    ) {
        ControlContent {
            Row(
                Modifier.padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap, Alignment.CenterHorizontally),
                content = content,
            )
        }
    }
}

/** 持久选中使用勾选标记，获得焦点使用反色；二者同时可辨，文字两侧保留完整内边距。 */
@Composable
fun BiliChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val click = { if (enabled) onClick() }
    Surface(
        onClick = click,
        enabled = enabled,
        modifier =
            modifier
                .heightIn(min = BiliWaveDesign.ControlHeight)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    this.selected = selected
                    role = Role.Checkbox
                }.touchClickable(click),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = BiliControlDefaults.colors(selected = selected),
        scale = BiliControlDefaults.focusScale(),
    ) {
        ControlContent {
            // 标记不参与文字测量；左右对称留白让文字在所有选择状态下保持居中。
            Box(contentAlignment = Alignment.Center) {
                Row(
                    Modifier.padding(
                        horizontal = BiliWaveDesign.ChoiceHorizontalPadding,
                        vertical = BiliWaveDesign.ControlVerticalPadding,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement =
                        Arrangement.spacedBy(
                            BiliWaveDesign.ControlGap,
                            Alignment.CenterHorizontally,
                        ),
                    content = content,
                )
                if (selected) {
                    Icon(
                        TvIcons.WatchLaterAdded,
                        contentDescription = null,
                        modifier =
                            Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = BiliWaveDesign.ControlGap)
                                .size(BiliWaveDesign.ChoiceMarkerSize),
                        tint =
                            if (focused) {
                                LocalContentColor.current
                            } else if (BiliControlDefaults.isDark()) {
                                BiliWaveDesign.Accent
                            } else {
                                Color(0xFFB52D63)
                            },
                    )
                }
            }
        }
    }
}

/** 无持久选中状态的标签入口。 */
@Composable
fun BiliSuggestionChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    BiliButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
}

/** 圆形图标操作。紧凑模式用于行内触控，继承所在行的焦点反色。 */
@Composable
fun BiliIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    val size = if (compact) BiliWaveDesign.ControlHeight / 2 else BiliWaveDesign.IconControlSize
    val inset = if (compact) 1.dp else 10.dp
    val color = LocalContentColor.current
    val click = { if (enabled) onClick() }
    val longClick: (() -> Unit)? = onLongClick?.let { action -> { if (enabled) action() } }
    Surface(
        onClick = click,
        onLongClick = longClick,
        enabled = enabled,
        modifier =
            modifier
                .sizeIn(minWidth = size, minHeight = size)
                .size(size)
                .semantics { role = Role.Button }
                .touchClickable(click, longClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors =
            if (compact) {
                ClickableSurfaceDefaults.colors(
                    containerColor = color.copy(alpha = 0.10f),
                    contentColor = color,
                    disabledContainerColor = Color.Transparent,
                    disabledContentColor = color.copy(alpha = BiliWaveDesign.DisabledAlpha),
                )
            } else {
                BiliControlDefaults.colors()
            },
        scale = BiliControlDefaults.focusScale(),
    ) {
        ControlContent { Box(Modifier.fillMaxSize().padding(inset), contentAlignment = Alignment.Center) { content() } }
    }
}

@Composable
private fun ControlContent(content: @Composable () -> Unit) {
    val color = LocalContentColor.current
    val style =
        MaterialTheme.typography.labelLarge.copy(
            fontSize = BiliWaveDesign.ControlTextSize,
            lineHeight = BiliWaveDesign.ControlLineHeight,
            fontWeight = FontWeight.Medium,
        )
    CompositionLocalProvider(
        CommonContentColor provides color,
        LocalTextStyle provides style,
        CommonTextStyle provides style,
        content = content,
    )
}

/** 统一面板底色、圆角与文字；padding 交由布局或 [BiliModalDialog] 设置。 */
@Composable
fun BiliDialogSurface(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    dev.frost819.newbv.app.remote
        .RegisterAppRemoteWindow(onBack)
    val foreground = if (BiliControlDefaults.isDark()) Color(0xFFF5F2EE) else Color(0xFF282421)
    CompositionLocalProvider(LocalContentColor provides foreground, CommonContentColor provides foreground) {
        Box(
            modifier.clip(RoundedCornerShape(BiliWaveDesign.PanelRadius)).background(BiliControlDefaults.panelColor()),
        ) {
            content()
        }
    }
}

/** 普通确认/选择面板的统一窗口；特殊菜单可保留平台窗口壳并复用 [BiliDialogSurface]。 */
@Composable
fun BiliModalDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 480.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BiliDialogSurface(modifier.width(width), onBack = onDismissRequest) {
            Column(
                Modifier.padding(BiliWaveDesign.PanelPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content,
            )
        }
    }
}
