package dev.frost819.newbv.app.branding

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.core.content.res.ResourcesCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.R
import dev.frost819.newbv.app.MainActivity
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** 将系统启动 drawable 的实际渲染与完整横幅参考图比较，防止图案或文字被遮罩裁切。 */
@RunWith(AndroidJUnit4::class)
class SplashBannerResourceTest {
    @Test
    fun splashRendersCompleteBannerInsideSystemIconMask() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val drawable =
            requireNotNull(ResourcesCompat.getDrawable(context.resources, R.drawable.ic_splash_icon, context.theme))
        val size = 1280
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        var left = size
        var top = size
        var right = 0
        var bottom = 0
        val safeRadius = size * 66.0 / 108.0 / 2
        var maxRadiusSquared = 0.0
        pixels.forEachIndexed { index, color ->
            if (color ushr 24 > 240) {
                val x = index % size
                val y = index / size
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x)
                bottom = maxOf(bottom, y)
                val dx = x + 0.5 - size / 2.0
                val dy = y + 0.5 - size / 2.0
                maxRadiusSquared = maxOf(maxRadiusSquared, dx * dx + dy * dy)
            }
        }
        assertThat(maxRadiusSquared).isAtMost(safeRadius * safeRadius)
        assertThat(right).isGreaterThan(left)
        assertThat(bottom).isGreaterThan(top)
        // Transparent source margins must stay transparent on the dark splash background.
        assertThat(bitmap.getPixel(308, 454) ushr 24).isEqualTo(0)
        val actual = Bitmap.createScaledBitmap(Bitmap.createBitmap(bitmap, 307, 453, 666, 374), 160, 90, true)
        val source =
            InstrumentationRegistry.getInstrumentation().context.assets.open("branding/banner-inverse.png").use {
                BitmapFactory.decodeStream(it)
            }
        val expected = Bitmap.createScaledBitmap(source, 160, 90, true)
        var difference = 0L
        for (y in 0 until 90) {
            for (x in 0 until 160) {
                val a = actual.getPixel(x, y)
                val b = expected.getPixel(x, y)
                val alphaA = a ushr 24
                val alphaB = b ushr 24
                difference += abs(alphaA - alphaB)
                for (shift in listOf(0, 8, 16)) {
                    difference += abs((a shr shift and 255) * alphaA / 255 - (b shr shift and 255) * alphaB / 255)
                }
            }
        }
        assertThat(difference.toDouble() / (160 * 90 * 4)).isLessThan(4.0)
    }

    @Test
    fun launcherResolvesBannerWithTvIntrinsicSize() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val density = context.resources.displayMetrics.density
        val banners =
            listOf(
                context.packageManager.getApplicationBanner(context.packageName),
                context.packageManager.getActivityBanner(ComponentName(context, MainActivity::class.java)),
            )
        for (banner in banners) {
            requireNotNull(banner)
            assertThat(banner.intrinsicWidth / density).isWithin(1f).of(160f)
            assertThat(banner.intrinsicHeight / density).isWithin(1f).of(90f)
        }
    }

    @Test
    fun launcherLogoDoesNotAddAnOpaqueBackgroundPlate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = context.packageManager.getApplicationIcon(context.packageName)
        val size = 320
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(bitmap))
        assertThat(bitmap.getPixel(size / 20, size / 2) ushr 24).isEqualTo(0)
        assertThat(bitmap.getPixel(size / 2, size / 2) ushr 24).isGreaterThan(0)
    }
}
