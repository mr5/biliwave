package dev.frost819.newbv.core.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Debug
import android.util.Log
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 在 Android 实际字体加载器上验证私有字体、真实字重和中文 / SF fallback。 */
@RunWith(AndroidJUnit4::class)
class LocalUiFontsDeviceTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun repeatedSiblingThemesAndRecreationReuseTheSameFamilyAndNativeFaces() {
        var generation by mutableIntStateOf(0)
        val observed = mutableListOf<Pair<FontFamily, UiNativeTypefaces>>()
        composeRule.setContent {
            repeat(2) { sibling ->
                key(generation, sibling) {
                    BVTheme {
                        val family = LocalUiFontFamily.current
                        val faces = rememberUiNativeTypefaces()
                        SideEffect { observed.add(family to faces) }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val javaBefore = usedJavaHeap()
        val nativeBefore = Debug.getNativeHeapAllocatedSize()
        repeat(20) {
            composeRule.runOnIdle { generation++ }
            composeRule.waitForIdle()
        }
        composeRule.runOnIdle {
            assertThat(observed.size).isAtLeast(42)
            val (family, faces) = observed.first()
            observed.forEach { (nextFamily, nextFaces) ->
                assertThat(nextFamily).isSameInstanceAs(family)
                assertThat(nextFaces.regular).isSameInstanceAs(faces.regular)
                assertThat(nextFaces.semibold).isSameInstanceAs(faces.semibold)
            }
            Log.i(
                "BVFontReuse",
                "42 sibling/recreated themes reuse one family/face pair; " +
                    "javaHeap=$javaBefore->${usedJavaHeap()}, " +
                    "nativeHeap=$nativeBefore->${Debug.getNativeHeapAllocatedSize()}",
            )
        }
    }

    @Test
    fun themeUsesTheSelectedFamilyForBothMaterialLibraries() {
        var selected: FontFamily = FontFamily.SansSerif
        var tvFamily: FontFamily? = null
        var commonFamily: FontFamily? = null
        composeRule.setContent {
            BVTheme {
                selected = LocalUiFontFamily.current
                tvFamily = androidx.tv.material3.MaterialTheme.typography.bodyLarge.fontFamily
                commonFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily
            }
        }
        composeRule.runOnIdle {
            assertThat(tvFamily).isEqualTo(selected)
            assertThat(commonFamily).isEqualTo(selected)
        }
    }

    @Test
    fun optionalLocalFacesRenderDistinctRegularAndSemiboldChinese() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(
            privateUiFontFiles(
                true,
                context.assets
                    .list("private_fonts")
                    .orEmpty()
                    .toSet(),
            ).isNotEmpty(),
        )
        val family = selectedFamily()
        val resolver = createFontFamilyResolver(context)
        val normal = resolver.resolve(family, FontWeight.Normal, fontSynthesis = FontSynthesis.None).value as Typeface
        val semibold =
            resolver
                .resolve(
                    family,
                    FontWeight.SemiBold,
                    fontSynthesis = FontSynthesis.None,
                ).value as Typeface
        val regularImage = render("推荐动态我的", normal)
        val semiboldImage = render("推荐动态我的", semibold)
        assertThat(regularImage.sameAs(semiboldImage)).isFalse()
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun api29LocalMixedFamilyUsesActualPingFangForChineseAndSfForLatin() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val names =
            context.assets
                .list("private_fonts")
                .orEmpty()
                .toSet()
        assumeTrue(privateUiFontFiles(true, names).isNotEmpty() && "sfns.ttf" in names)
        val family = selectedFamily()
        val actual =
            createFontFamilyResolver(context)
                .resolve(family, FontWeight.Normal, fontSynthesis = FontSynthesis.None)
                .value as Typeface
        val chinese = Typeface.createFromAsset(context.assets, "private_fonts/pingfang_sc_400.otf")
        val latin =
            Typeface
                .Builder(context.assets, "private_fonts/sfns.ttf")
                .setFontVariationSettings("'wght' 400")
                .setWeight(400)
                .build()
        assertThat(render("推荐动态我的", actual).sameAs(render("推荐动态我的", chinese))).isTrue()
        assertThat(render("BV1qW4y1a7fU 31:40:20", actual).sameAs(render("BV1qW4y1a7fU 31:40:20", latin))).isTrue()
    }

    private fun selectedFamily(): FontFamily {
        var selected: FontFamily = FontFamily.SansSerif
        composeRule.setContent { selected = rememberUiFontFamily() }
        composeRule.waitForIdle()
        assertThat(selected).isNotEqualTo(FontFamily.SansSerif)
        return selected
    }

    private fun usedJavaHeap(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }

    private fun render(
        text: String,
        typeface: Typeface,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(800, 100, Bitmap.Config.ARGB_8888)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = 36f
                color = Color.WHITE
            }
        Canvas(bitmap).drawText(text, 8f, 65f, paint)
        return bitmap
    }
}
