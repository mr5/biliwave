package dev.frost819.newbv.app.viewmodel.player

import androidx.compose.runtime.compositionLocalOf
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.player.PlayerControlIcons

/** 设置菜单导航 Tab。 */
enum class VideoPlayerMenuNavItem(
    val displayName: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    PlaySpeed("倍速", PlayerControlIcons.Speed),
    Picture("画质", PlayerControlIcons.Quality),
    Danmaku("弹幕", TvIcons.Danmaku),
    ClosedCaption("字幕", TvIcons.Subtitle),
}

/** 画质设置子项。 */
enum class VideoPlayerPictureMenuItem(
    val displayName: String,
) {
    Resolution("分辨率"),
    Codec("编码"),
    AspectRatio("宽高比"),
    Audio("音轨"),
}

/**
 * 菜单焦点状态。
 *
 * 三态焦点模型：
 * - [MenuNav] — 焦点在右侧导航列表
 * - [Menu] — 焦点在中间子项列表
 * - [Items] — 焦点在最左侧选项值面板
 */
enum class MenuFocusState {
    MenuNav,
    Menu,
    Items,
}

/**
 * 菜单焦点状态数据，通过 CompositionLocal 传递给子组件。
 */
data class MenuFocusStateData(
    val focusState: MenuFocusState = MenuFocusState.MenuNav,
)

/**
 * 菜单焦点状态 CompositionLocal。
 */
val LocalMenuFocusStateData = compositionLocalOf { MenuFocusStateData() }
