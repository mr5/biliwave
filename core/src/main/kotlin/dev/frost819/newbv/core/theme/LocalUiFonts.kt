package dev.frost819.newbv.core.theme

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import dev.frost819.newbv.core.BuildConfig
import java.util.WeakHashMap
import android.graphics.fonts.Font as PlatformFont
import android.graphics.fonts.FontFamily as PlatformFontFamily
import android.graphics.fonts.FontStyle as PlatformFontStyle

/** 当前 UI 字体族；私有字体缺失或未启用时为 Android 系统无衬线字体。 */
val LocalUiFontFamily = staticCompositionLocalOf<FontFamily> { FontFamily.SansSerif }

/**
 * 当前主题用于原生 Canvas 测量与绘制的字形。
 *
 * @property regular 正文字重；私有字体为真实 400。
 * @property semibold 粗体弹幕字重；私有字体为真实 600，系统回退保留 Android 默认粗体。
 */
@Immutable
data class UiNativeTypefaces(
    val regular: Typeface,
    val semibold: Typeface,
)

/**
 * 从 Compose 的同一字体解析器取得原生字形，供 Canvas 同时用于测量与绘制。
 *
 * 只复用主题已选择的资产，不单独加载私有文件；系统主题保持既有 DEFAULT / DEFAULT_BOLD。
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

private const val FONT_DIRECTORY = "private_fonts"

/**
 * 按资源所有者复用字体族（含缺文件 / 禁用回退），不持有 Activity 或参与业务 DI。
 *
 * 同一资源的并发首次请求也只能执行一次加载，防止 Compose 全局解析缓存留存重复 native 字形。
 */
internal class UiFontResourceCache<Key : Any> {
    private val families = WeakHashMap<Key, FontFamily>()

    @Synchronized
    fun getOrLoad(
        key: Key,
        load: () -> FontFamily,
    ): FontFamily = families.getOrPut(key, load)
}

private val uiFontsByAssets = UiFontResourceCache<AssetManager>()

/** 已从本机 SC 字体表核对的真实字重，不把文件标成不存在的 700。 */
internal val PrivateUiFontWeights = listOf(400, 500, 600)

/** 按实际字重解析完整的本地 SC 字体集，未启用或缺少任一字重时不启用。 */
internal fun privateUiFontFiles(
    isDebug: Boolean,
    assetNames: Set<String>,
): List<String> =
    PrivateUiFontWeights
        .map { "pingfang_sc_$it.otf" }
        .takeIf { isDebug && assetNames.containsAll(it) }
        .orEmpty()

/** 只读取当前 APK 显式启用的本地资产；不请求网络、系统字体路径或外部存储。 */
@Composable
internal fun rememberUiFontFamily(): FontFamily {
    val inherited = LocalUiFontFamily.current
    if (inherited != FontFamily.SansSerif) return inherited
    val context = LocalContext.current
    // 应用资源跨 Activity / 弹层 / 主题重建保持同一个 owner，不能只在每个主题中 remember。
    val assets = context.applicationContext?.assets ?: context.assets
    return remember(assets) { uiFontFamilyForAssets(assets) }
}

/** 同一个 AssetManager 的选择与字体构建在应用进程内复用，系统回退也不会反复查资产。 */
internal fun uiFontFamilyForAssets(assets: AssetManager): FontFamily =
    uiFontsByAssets.getOrLoad(assets) {
        val names =
            if (BuildConfig.PRIVATE_UI_FONTS) {
                runCatching { assets.list(FONT_DIRECTORY).orEmpty().toSet() }.getOrDefault(emptySet())
            } else {
                emptySet()
            }
        val files = privateUiFontFiles(BuildConfig.PRIVATE_UI_FONTS, names)
        if (files.isEmpty()) {
            FontFamily.SansSerif
        } else {
            val platformFamily =
                if (Build.VERSION.SDK_INT >= 29 && "sfns.ttf" in names) {
                    runCatching { Api29PrivateFonts.create(assets, files) }.getOrNull()
                } else {
                    null
                }
            platformFamily ?: runCatching {
                // API21–28 不依赖可变字体或自定义 fallback，中文与西文均使用静态 SC。
                files.forEach { Typeface.createFromAsset(assets, "$FONT_DIRECTORY/$it") }
                FontFamily(
                    files.mapIndexed { index, file ->
                        Font("$FONT_DIRECTORY/$file", assets, FontWeight(PrivateUiFontWeights[index]))
                    },
                )
            }.getOrDefault(FontFamily.SansSerif)
        }
    }

@RequiresApi(29)
private object Api29PrivateFonts {
    @OptIn(ExperimentalTextApi::class)
    fun create(
        assets: AssetManager,
        files: List<String>,
    ): FontFamily {
        val chinese =
            platformFamily(
                files.mapIndexed { index, file ->
                    PlatformFont
                        .Builder(assets, "$FONT_DIRECTORY/$file")
                        .setWeight(PrivateUiFontWeights[index])
                        .build()
                },
            )
        val latin =
            platformFamily(
                PrivateUiFontWeights.map { weight ->
                    PlatformFont
                        .Builder(assets, "$FONT_DIRECTORY/sfns.ttf")
                        .setFontVariationSettings("'wght' $weight")
                        .setWeight(weight)
                        .build()
                },
            )
        return FontFamily(
            PrivateUiFontWeights.map { weight ->
                val typeface =
                    Typeface
                        .CustomFallbackBuilder(latin)
                        .addCustomFallback(chinese)
                        .setSystemFallback("sans-serif")
                        .setStyle(PlatformFontStyle(weight, PlatformFontStyle.FONT_SLANT_UPRIGHT))
                        .build()
                PrivateTypefaceFont(FontWeight(weight), typeface)
            },
        )
    }

    private fun platformFamily(fonts: List<PlatformFont>): PlatformFontFamily {
        val builder = PlatformFontFamily.Builder(fonts.first())
        fonts.drop(1).forEach(builder::addFont)
        return builder.build()
    }
}

@OptIn(ExperimentalTextApi::class)
private class PrivateTypefaceFont(
    override val weight: FontWeight,
    val typeface: Typeface,
) : AndroidFont(FontLoadingStrategy.Blocking, PrivateTypefaceLoader) {
    override val style: FontStyle = FontStyle.Normal
}

@OptIn(ExperimentalTextApi::class)
private object PrivateTypefaceLoader : AndroidFont.TypefaceLoader {
    override fun loadBlocking(
        context: Context,
        font: AndroidFont,
    ): Typeface = (font as PrivateTypefaceFont).typeface

    override suspend fun awaitLoad(
        context: Context,
        font: AndroidFont,
    ): Typeface = loadBlocking(context, font)
}
