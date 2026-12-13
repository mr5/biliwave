package dev.frost819.newbv.app.util

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.video.VideoShot
import dev.frost819.newbv.player.PlaybackMemoryBudget
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** 使用真实 BitmapRegionDecoder 验证小堆设备的快进预览，不分配整张拼图。 */
@RunWith(AndroidJUnit4::class)
class VideoShotRegionTest {
    private fun sheet(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        bitmap.setPixel(44, 30, color)
        return ByteArrayOutputStream().use { bytes ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
            bitmap.recycle()
            bytes.toByteArray()
        }
    }

    @Test
    fun largeHeapIsScopedToAndroidFive() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val large = context.applicationInfo.flags and ApplicationInfo.FLAG_LARGE_HEAP != 0
        assertThat(large).isEqualTo(Build.VERSION.SDK_INT in 21..22)
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        PlaybackMemoryBudget.initializeLegacy(manager)
        if (large && manager.memoryClass == 48) {
            assertThat(PlaybackMemoryBudget.current?.bufferBytes).isEqualTo(6 * 1024 * 1024)
        }
    }

    @Test
    fun trimDropsCachedFramesWithoutRecyclingDisplayedBitmap() {
        runBlocking {
            val cache = VideoShotImageCache()
            val red = checkNotNull(cache.decodeFrame(3, sheet(Color.RED), 3, 2, 2)).spriteSheet.asAndroidBitmap()
            if (Build.VERSION.SDK_INT in 21..22) LegacyPlaybackCaches.trim() else cache.trim()
            val green = checkNotNull(cache.decodeFrame(3, sheet(Color.GREEN), 3, 2, 2)).spriteSheet.asAndroidBitmap()
            assertThat(red.getPixel(12, 6)).isEqualTo(Color.RED)
            assertThat(green.getPixel(12, 6)).isEqualTo(Color.GREEN)
        }
    }

    @Test
    fun decodeOnlyRequestedCellAndKeepSheetIdentity() {
        runBlocking {
            val cache = VideoShotImageCache()
            for ((index, color) in listOf(Color.RED, Color.GREEN).withIndex()) {
                val frame = checkNotNull(cache.decodeFrame(index * 4 + 3, sheet(color), 3, 2, 2))
                assertThat(frame.srcRect).isEqualTo(IntRect(0, 0, 32, 24))
                val bitmap = frame.spriteSheet.asAndroidBitmap()
                assertThat(bitmap.width).isEqualTo(32)
                assertThat(bitmap.height).isEqualTo(24)
                assertThat(bitmap.getPixel(12, 6)).isEqualTo(color)
            }
        }
    }

    @Test
    fun selectFrameForDeviceAndIgnoreUnavailablePreview() {
        runBlocking {
            val shot = VideoShot(listOf(0u, 1u, 2u, 3u), listOf(sheet(Color.RED)), 2, 2, 32, 24)
            val cache = VideoShotImageCache()
            val frame = checkNotNull(shot.getSpriteFrame(3, cache))
            assertThat(frame.spriteSheet.width).isEqualTo(32)
            assertThat(frame.srcRect.left).isEqualTo(0)
            for (invalid in listOf(byteArrayOf(), byteArrayOf(1, 2))) {
                val broken = shot.copy(images = listOf(invalid))
                assertThat(broken.getSpriteFrame(1, cache)).isNull()
            }
            assertThat(shot.getSpriteFrame(1, cache)).isNotNull()
            assertThat(shot.copy(imageCountX = 0).getSpriteFrame(1, cache)).isNull()
            assertThat(shot.copy(images = emptyList()).getSpriteFrame(1, cache)).isNull()
            assertThat(cache.decodeFrame(9, byteArrayOf(1, 2), 1, 2, 2)).isNull()
        }
    }
}
