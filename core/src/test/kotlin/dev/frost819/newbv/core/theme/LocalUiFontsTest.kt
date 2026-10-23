package dev.frost819.newbv.core.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 本地私有字体必须由完整 debug 资产集启用，主题文字不能绕过所选字体。 */
class LocalUiFontsTest {
    private val files = setOf("pingfang_sc_400.otf", "pingfang_sc_500.otf", "pingfang_sc_600.otf", "sfns.ttf")

    @Test
    fun `same resource owner loads once and returns the identical family`() {
        val cache = UiFontResourceCache<Any>()
        val owner = Any()
        var loads = 0
        repeat(40) {
            val family =
                cache.getOrLoad(owner) {
                    loads++
                    FontFamily.Serif
                }
            assertThat(family).isSameInstanceAs(FontFamily.Serif)
        }
        assertThat(loads).isEqualTo(1)
    }

    @Test
    fun `system fallback is cached too while different resource owners remain isolated`() {
        val cache = UiFontResourceCache<Any>()
        val missingAssets = Any()
        val otherAssets = Any()
        var loads = 0
        repeat(20) {
            cache.getOrLoad(missingAssets) {
                loads++
                FontFamily.SansSerif
            }
        }
        assertThat(
            cache.getOrLoad(otherAssets) {
                loads++
                FontFamily.Monospace
            },
        ).isSameInstanceAs(FontFamily.Monospace)
        assertThat(cache.getOrLoad(missingAssets) { error("cached fallback must not reload") })
            .isSameInstanceAs(FontFamily.SansSerif)
        assertThat(loads).isEqualTo(2)
    }

    @Test
    fun `concurrent first requests cannot create duplicate native font families`() {
        val cache = UiFontResourceCache<Any>()
        val owner = Any()
        val loads = AtomicInteger()
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(8)
        try {
            val requests =
                List(8) {
                    executor.submit<FontFamily> {
                        check(start.await(2, TimeUnit.SECONDS))
                        cache.getOrLoad(owner) {
                            loads.incrementAndGet()
                            FontFamily.Serif
                        }
                    }
                }
            start.countDown()
            requests.forEach { assertThat(it.get(2, TimeUnit.SECONDS)).isSameInstanceAs(FontFamily.Serif) }
            assertThat(loads.get()).isEqualTo(1)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `release never enables private assets even if names are present`() {
        assertThat(privateUiFontFiles(false, files)).isEmpty()
    }

    @Test
    fun `missing private assets or a missing real weight uses system fallback`() {
        assertThat(privateUiFontFiles(true, emptySet())).isEmpty()
        assertThat(privateUiFontFiles(true, files - "pingfang_sc_500.otf")).isEmpty()
    }

    @Test
    fun `complete debug set keeps actual 400 500 600 weights and does not require variable fonts`() {
        assertThat(privateUiFontFiles(true, files - "sfns.ttf"))
            .containsExactly("pingfang_sc_400.otf", "pingfang_sc_500.otf", "pingfang_sc_600.otf")
            .inOrder()
        assertThat(PrivateUiFontWeights).containsExactly(400, 500, 600).inOrder()
    }

    @Test
    fun `card roles inherit the theme instead of forcing generic sans serif`() {
        listOf(BVTypography.navigation, BVTypography.videoTitle, BVTypography.videoCreator, BVTypography.videoStats)
            .forEach { assertThat(it.fontFamily).isNull() }
    }

    @Test
    fun `all tv and common roles receive the selected family without changing their size`() {
        val family = FontFamily.Cursive
        val tv = BVTypography.tvWithFontFamily(family)
        val common = BVTypography.commonWithFontFamily(family)
        val styles =
            listOf(
                tv.displaySmall,
                tv.displayMedium,
                tv.displayLarge,
                tv.headlineSmall,
                tv.headlineMedium,
                tv.headlineLarge,
                tv.titleSmall,
                tv.titleMedium,
                tv.titleLarge,
                tv.bodySmall,
                tv.bodyMedium,
                tv.bodyLarge,
                tv.labelSmall,
                tv.labelMedium,
                tv.labelLarge,
                common.displaySmall,
                common.displayMedium,
                common.displayLarge,
                common.headlineSmall,
                common.headlineMedium,
                common.headlineLarge,
                common.titleSmall,
                common.titleMedium,
                common.titleLarge,
                common.bodySmall,
                common.bodyMedium,
                common.bodyLarge,
                common.labelSmall,
                common.labelMedium,
                common.labelLarge,
            )
        styles.forEach {
            assertThat(it.fontFamily).isEqualTo(family)
            assertThat(it.fontSynthesis).isEqualTo(FontSynthesis.None)
        }
        assertThat(tv.titleLarge.fontSize).isEqualTo(BVTypography.tv.titleLarge.fontSize)
        assertThat(common.bodyLarge.lineHeight).isEqualTo(BVTypography.common.bodyLarge.lineHeight)
    }
}
