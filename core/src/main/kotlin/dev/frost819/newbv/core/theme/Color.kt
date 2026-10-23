package dev.frost819.newbv.core.theme

import androidx.compose.ui.graphics.Color

/**
 * 面向电视界面的中性色板。
 *
 * 以暖灰背景、柔和白色操作和低对比层次突出封面内容。
 * 所有颜色以 `Color` 表示，供 [BVTheme] 构建 colorScheme。
 */
object BVColors {
    /** 深色背景上的主要操作与进度色。 */
    val Primary = Color(0xFFF5F2EE)

    /** 浅色主题的主要操作底色，以及深色主题的选中容器色。 */
    val PrimaryStrong = Color(0xFF514B46)

    /** 浅色主题的选中容器色。 */
    val PrimaryLight = Color(0xFFE1DDD7)

    /** 深色主题的次要操作色。 */
    val Secondary = Color(0xFFCEC8C1)

    /** 辅助信息的浅色变体。 */
    val SecondaryLight = Color(0xFFE6E0D9)

    /** 浅色背景上的次要操作文字与图标色。 */
    val SecondaryStrong = Color(0xFF665D55)

    /** 黄色，用于投币/警告。 */
    val Yellow = Color(0xFFC49B5C)

    /** 绿色，用于成功状态。 */
    val Green = Color(0xFF70A684)

    /** 红色，用于错误/直播。 */
    val Red = Color(0xFFC87878)

    /** 深色主题中性色。 */
    val DarkBackground = Color(0xFF242221)
    val DarkSurface = Color(0xFF2C2927)
    val DarkSurfaceVariant = Color(0xFF403C38)
    val DarkOnBackground = Color(0xFFF5F2EE)
    val DarkOnSurface = Color(0xFFF5F2EE)
    val DarkOnSurfaceVariant = Color(0xFFC9C3BC)
    val DarkBorder = Primary

    /** 浅色主题中性色。 */
    val LightBackground = Color(0xFFF5F3EF)
    val LightSurface = Color(0xFFFFFDFA)
    val LightSurfaceVariant = Color(0xFFE8E3DC)
    val LightOnBackground = Color(0xFF282421)
    val LightOnSurface = Color(0xFF282421)
    val LightOnSurfaceVariant = Color(0xFF6B625A)
    val LightBorder = PrimaryStrong
}
