package dev.frost819.newbv.app.ui.screen.detail

import kotlin.math.hypot
import kotlin.math.roundToInt

/** 封面背景处理的固定采样宽度，不按屏幕分辨率放大 CPU 工作量。 */
internal const val DETAIL_BACKDROP_WIDTH = 32

/** 与 TV 封面 16:9 比例对应的固定采样高度。 */
internal const val DETAIL_BACKDROP_HEIGHT = 18
private const val SAMPLE_COUNT = DETAIL_BACKDROP_WIDTH * DETAIL_BACKDROP_HEIGHT

/**
 * 固定 32×18 的普通封面背景像素，不使用系统模糊 API 或实时玻璃采样。
 *
 * 两遍可分离箱式滤波只处理 576 像素，保留封面的空间多色分布并移除标题细节。
 * 阴影烘焙到同一小位图，API 28 与新版本走同一结果；操作/选集高亮色不参与此变换。
 * 透明、近灰和近黑封面返回 null，由页面保留现有近黑回退。
 */
internal fun detailAmbientBackdrop(pixels: IntArray): IntArray? {
    if (pixels.size != SAMPLE_COUNT) return null
    var colorStrength = 0L
    var brightness = 0L
    val opaque =
        IntArray(SAMPLE_COUNT) { index ->
            val pixel = pixels[index]
            val alpha = (pixel ushr 24) and 255
            val red = ((pixel ushr 16) and 255) * alpha / 255
            val green = ((pixel ushr 8) and 255) * alpha / 255
            val blue = (pixel and 255) * alpha / 255
            val maximum = maxOf(red, green, blue)
            colorStrength += maximum - minOf(red, green, blue)
            brightness += maximum
            rgb(red, green, blue)
        }
    if (colorStrength < SAMPLE_COUNT * 12L || brightness < SAMPLE_COUNT * 12L) return null
    var blurred = opaque
    repeat(2) {
        blurred = blur(blur(blurred, horizontal = true), horizontal = false)
    }
    return IntArray(SAMPLE_COUNT) { index ->
        val pixel = blurred[index]
        val red = (pixel ushr 16) and 255
        val green = (pixel ushr 8) and 255
        val blue = pixel and 255
        val maximum = maxOf(red, green, blue)
        val x = (index % DETAIL_BACKDROP_WIDTH).toFloat() / (DETAIL_BACKDROP_WIDTH - 1)
        val y = (index / DETAIL_BACKDROP_WIDTH).toFloat() / (DETAIL_BACKDROP_HEIGHT - 1)
        val shade = 0.58f * (1f - detailAmbientVignette(x, y))

        // 适量向亮端去饱和，不将整张封面改成单一主色，也不抬亮本来近黑的像素。
        fun channel(value: Int) = ((maximum + (value - maximum) * 0.9f) * shade).roundToInt().coerceIn(0, 255)
        rgb(channel(red), channel(green), channel(blue))
    }
}

/** TV 16:9 场景的径向暗角；保留上部中央亮区，边缘与底部自然变暗。 */
internal fun detailAmbientVignette(
    x: Float,
    y: Float,
): Float {
    val distance = hypot((x - 0.5f).toDouble(), ((y - 0.40f) * 9f / 16f).toDouble()).toFloat() / 0.7f
    return ((distance - 0.25f) / 0.75f).coerceIn(0f, 1f) * 0.62f
}

private fun blur(
    source: IntArray,
    horizontal: Boolean,
): IntArray {
    val radius = if (horizontal) 5 else 3
    return IntArray(SAMPLE_COUNT) { index ->
        val x = index % DETAIL_BACKDROP_WIDTH
        val y = index / DETAIL_BACKDROP_WIDTH
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val sampleX = if (horizontal) (x + offset).coerceIn(0, DETAIL_BACKDROP_WIDTH - 1) else x
            val sampleY = if (horizontal) y else (y + offset).coerceIn(0, DETAIL_BACKDROP_HEIGHT - 1)
            val pixel = source[sampleY * DETAIL_BACKDROP_WIDTH + sampleX]
            red += (pixel ushr 16) and 255
            green += (pixel ushr 8) and 255
            blue += pixel and 255
        }
        val count = radius * 2 + 1
        rgb(red / count, green / count, blue / count)
    }
}

private fun rgb(
    red: Int,
    green: Int,
    blue: Int,
) = (255 shl 24) or (red shl 16) or (green shl 8) or blue
