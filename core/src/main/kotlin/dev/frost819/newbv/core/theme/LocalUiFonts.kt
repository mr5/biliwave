package dev.frost819.newbv.core.theme

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight

/** 应用主题默认使用系统无衬线字体。 */
val LocalUiFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.SansSerif }

/**
 * 当前主题用于原生 Canvas 测量与绘制的字形。
 *
 * @property regular 正文字形。
 * @property semibold 粗体弹幕字形。
 */
@Immutable
data class UiNativeTypefaces(
    val regular: Typeface,
    val semibold: Typeface,
)

/**
 * 从 Compose 的同一字体解析器取得原生字形，供 Canvas 同时用于测量与绘制。
 *
 * 系统主题沿用 Android 的默认常规和粗体字形。
 */
@Composable
fun rememberUiNativeTypefaces(): UiNativeTypefaces {
    val family = LocalUiFontFamily.current
    if (family == FontFamily.SansSerif) {
        return remember { UiNativeTypefaces(Typeface.DEFAULT, Typeface.DEFAULT_BOLD) }
    }
    val resolver = LocalFontFamilyResolver.current
    val regular =
        resolver.resolve(family, FontWeight.Normal, fontSynthesis = FontSynthesis.None).value as Typeface
    val semibold =
        resolver.resolve(family, FontWeight.SemiBold, fontSynthesis = FontSynthesis.None).value as Typeface
    return remember(regular, semibold) { UiNativeTypefaces(regular, semibold) }
}
