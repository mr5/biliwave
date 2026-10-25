package dev.frost819.newbv.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 电视控件的共享尺寸与状态标记；页面布局可以专用，基础交互使用相同尺度。 */
object BiliWaveDesign {
    /** 按钮与选项的最小高度。 */
    val ControlHeight = 36.dp

    /** 控件文字与边缘的横向距离。 */
    val ControlHorizontalPadding = 16.dp

    /** 控件文字与边缘的纵向距离。 */
    val ControlVerticalPadding = 8.dp

    /** 设置行与胶囊的圆角。 */
    val RowRadius = 18.dp

    /** 弹层圆角。 */
    val PanelRadius = 24.dp

    /** 弹层内边距。 */
    val PanelPadding = 24.dp

    /** 相邻控件间距。 */
    val ControlGap = 8.dp

    /** 分类选中标记的固定大小。 */
    val ChoiceMarkerSize = 16.dp

    /** 分类文字两侧对称留白，容纳独立定位的状态标记。 */
    val ChoiceHorizontalPadding = 32.dp

    /** 为外扩焦点保留的容器边距。 */
    val FocusInset = 6.dp

    /** 圆形操作按钮大小。 */
    val IconControlSize = 40.dp

    /** 标准操作文字大小。 */
    val ControlTextSize = 14.sp

    /** 标准操作文字行高。 */
    val ControlLineHeight = 20.sp

    /** 获得焦点时的轻微放大。 */
    const val FocusScale = 1.025f

    /** 播放器锚定浮层的固定宽度。 */
    val OverlayPanelWidth = 220.dp

    /** 播放器浮层外壳与选项行之间的留白。 */
    val OverlayPanelPadding = 7.dp

    /** 播放器选项主行高度；辅助说明另占空间。 */
    val OverlayRowHeight = 34.dp

    /** 播放器行内容距左右边缘的距离。 */
    val OverlayRowPadding = 12.dp

    /** 播放器行内固定槽之间的间距。 */
    val OverlayRowGap = 6.dp

    /** 播放器行左侧勾选槽宽度。 */
    val OverlayMarkerSize = 13.dp

    /** 播放器行右侧导航箭头槽宽度。 */
    val OverlayArrowSize = 12.dp

    /** 播放器行尾值的最大宽度，保留标签空间。 */
    val OverlayValueMaxWidth = 64.dp

    /** 播放器标签、值与辅助说明的紧凑文字尺寸。 */
    val OverlayLabelTextSize = 12.sp

    /** 播放器主标签行高。 */
    val OverlayLabelLineHeight = 16.sp

    /** 播放器行尾值及辅助说明字号。 */
    val OverlayDetailTextSize = 10.sp

    /** 播放器行尾值及辅助说明行高。 */
    val OverlayDetailLineHeight = 14.sp

    /** 播放器面板标题字号。 */
    val OverlayHeaderTextSize = 10.5.sp

    /** 播放器面板标题的纵向留白。 */
    val OverlayHeaderVerticalPadding = 6.dp

    /** 播放器辅助说明与行底的距离。 */
    val OverlayDescriptionBottomPadding = 8.dp

    /** 播放器标签列的统一起点，包含勾选槽及间隔。 */
    val OverlayLabelStart = OverlayRowPadding + OverlayMarkerSize + OverlayRowGap

    /** 紧凑播放器浮层的焦点放大，避免影响相邻选项。 */
    const val OverlayFocusScale = 1.015f

    /** 禁用文字与图标透明度。 */
    const val DisabledAlpha = 0.38f

    /** 已选状态标记；焦点仍使用明暗反色。 */
    val Accent = Color(0xFFFF5E9B)
}
