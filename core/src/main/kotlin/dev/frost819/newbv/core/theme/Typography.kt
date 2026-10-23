package dev.frost819.newbv.core.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography as CommonTypography
import androidx.tv.material3.Typography as TvTypography

/**
 * 字体排版定义。
 *
 * 提供 TV Material3 与普通 Material3 两套 Typography。
 * TV 版本针对 10 英尺观看距离增大字号。
 */
object BVTypography {
    /** 胶囊导航文字；1080p、2 倍密度下约 25px，保持较紧凑的半粗体。 */
    val navigation =
        TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
        )

    /** 视频标题；单行半粗体，与创作者信息共用一个紧凑的文本块。 */
    val videoTitle =
        TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 15.sp,
        )

    /** 创作者名；字号低于标题，行高保持遥控器浏览时的可读性。 */
    val videoCreator =
        TextStyle(
            fontWeight = FontWeight.Normal,
            fontSize = 9.5.sp,
            lineHeight = 13.sp,
        )

    /** 封面内的观看数、弹幕数与时长，采用白色半粗体。 */
    val videoStats =
        TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
        )

    /** TV Material3 Typography（使用 Material3 默认字号，与原版 BV 一致）。 */
    val tv: TvTypography =
        TvTypography(
            displaySmall = TextStyle(fontSize = 36.sp),
            displayMedium = TextStyle(fontSize = 45.sp),
            displayLarge = TextStyle(fontSize = 57.sp),
            headlineSmall = TextStyle(fontSize = 24.sp),
            headlineMedium = TextStyle(fontSize = 28.sp),
            headlineLarge = TextStyle(fontSize = 32.sp),
            titleSmall = TextStyle(fontSize = 14.sp),
            titleMedium = TextStyle(fontSize = 16.sp),
            titleLarge = TextStyle(fontSize = 22.sp),
            bodySmall = TextStyle(fontSize = 12.sp),
            bodyMedium = TextStyle(fontSize = 14.sp),
            bodyLarge = TextStyle(fontSize = 16.sp),
            labelSmall = TextStyle(fontSize = 11.sp),
            labelMedium = TextStyle(fontSize = 12.sp),
            labelLarge = TextStyle(fontSize = 14.sp),
        )

    /** 普通 Material3 Typography（用于非 TV 组件，使用 Material3 默认字号）。 */
    val common: CommonTypography =
        CommonTypography(
            displaySmall = TextStyle(fontSize = 36.sp),
            displayMedium = TextStyle(fontSize = 45.sp),
            displayLarge = TextStyle(fontSize = 57.sp),
            headlineSmall = TextStyle(fontSize = 24.sp),
            headlineMedium = TextStyle(fontSize = 28.sp),
            headlineLarge = TextStyle(fontSize = 32.sp),
            titleSmall = TextStyle(fontSize = 14.sp),
            titleMedium = TextStyle(fontSize = 16.sp),
            titleLarge = TextStyle(fontSize = 22.sp),
            bodySmall = TextStyle(fontSize = 12.sp),
            bodyMedium = TextStyle(fontSize = 14.sp),
            bodyLarge = TextStyle(fontSize = 16.sp),
            labelSmall = TextStyle(fontSize = 11.sp),
            labelMedium = TextStyle(fontSize = 12.sp),
            labelLarge = TextStyle(fontSize = 14.sp),
        )

    /** 将本次主题选用的字体应用到全部 TV 文字角色，保留已有字号与布局参数。 */
    fun tvWithFontFamily(fontFamily: FontFamily): TvTypography =
        tv.copy(
            displaySmall = tv.displaySmall.withFamily(fontFamily),
            displayMedium = tv.displayMedium.withFamily(fontFamily),
            displayLarge = tv.displayLarge.withFamily(fontFamily),
            headlineSmall = tv.headlineSmall.withFamily(fontFamily),
            headlineMedium = tv.headlineMedium.withFamily(fontFamily),
            headlineLarge = tv.headlineLarge.withFamily(fontFamily),
            titleSmall = tv.titleSmall.withFamily(fontFamily),
            titleMedium = tv.titleMedium.withFamily(fontFamily),
            titleLarge = tv.titleLarge.withFamily(fontFamily),
            bodySmall = tv.bodySmall.withFamily(fontFamily),
            bodyMedium = tv.bodyMedium.withFamily(fontFamily),
            bodyLarge = tv.bodyLarge.withFamily(fontFamily),
            labelSmall = tv.labelSmall.withFamily(fontFamily),
            labelMedium = tv.labelMedium.withFamily(fontFamily),
            labelLarge = tv.labelLarge.withFamily(fontFamily),
        )

    /** 普通 Material 组件使用与 TV 组件相同的字体族，避免搜索框与弹窗回退。 */
    fun commonWithFontFamily(fontFamily: FontFamily): CommonTypography =
        common.copy(
            displaySmall = common.displaySmall.withFamily(fontFamily),
            displayMedium = common.displayMedium.withFamily(fontFamily),
            displayLarge = common.displayLarge.withFamily(fontFamily),
            headlineSmall = common.headlineSmall.withFamily(fontFamily),
            headlineMedium = common.headlineMedium.withFamily(fontFamily),
            headlineLarge = common.headlineLarge.withFamily(fontFamily),
            titleSmall = common.titleSmall.withFamily(fontFamily),
            titleMedium = common.titleMedium.withFamily(fontFamily),
            titleLarge = common.titleLarge.withFamily(fontFamily),
            bodySmall = common.bodySmall.withFamily(fontFamily),
            bodyMedium = common.bodyMedium.withFamily(fontFamily),
            bodyLarge = common.bodyLarge.withFamily(fontFamily),
            labelSmall = common.labelSmall.withFamily(fontFamily),
            labelMedium = common.labelMedium.withFamily(fontFamily),
            labelLarge = common.labelLarge.withFamily(fontFamily),
        )

    private fun TextStyle.withFamily(fontFamily: FontFamily): TextStyle =
        copy(
            fontFamily = fontFamily,
            fontSynthesis = if (fontFamily == FontFamily.SansSerif) fontSynthesis else FontSynthesis.None,
        )
}
