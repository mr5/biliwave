package dev.frost819.newbv.danmaku.util

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.caverock.androidsvg.SVG
import dev.frost819.newbv.biliapi.entity.danmaku.DanmakuMaskFrame
import dev.frost819.newbv.biliapi.entity.danmaku.DanmakuMobMaskFrame
import dev.frost819.newbv.biliapi.entity.danmaku.DanmakuWebMaskFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 基础蒙版 Modifier：将 Bitmap 以 [BlendMode.DstIn] 方式叠加到内容上。
 *
 * 通过 saveLayer + DstIn 混合实现"挖空"效果，仅保留 Bitmap 中非透明区域的内容。
 *
 * @param bitmap      蒙版 Bitmap（ARGB_8888）
 * @param videoAspectRatio 视频宽高比（如 1920/1080 ≈ 1.777），用于将蒙版对齐到视频区域
 */
fun Modifier.bitmapMask(
    bitmap: Bitmap,
    videoAspectRatio: Float,
): Modifier =
    composed {
        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

        drawWithContent {
            drawIntoCanvas { canvas ->
                canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                drawContent()

                val screenWidth = size.width
                val screenHeight = size.height
                val screenAspectRatio = screenWidth / screenHeight

                val dstWidth: Float
                val dstHeight: Float
                val offsetX: Float
                val offsetY: Float

                if (videoAspectRatio > screenAspectRatio) {
                    dstWidth = screenWidth
                    dstHeight = dstWidth / videoAspectRatio
                    offsetX = 0f
                    offsetY = (screenHeight - dstHeight) / 2f
                } else {
                    dstHeight = screenHeight
                    dstWidth = dstHeight * videoAspectRatio
                    offsetY = 0f
                    offsetX = (screenWidth - dstWidth) / 2f
                }

                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(offsetX.toInt(), offsetY.toInt()),
                    dstSize = IntSize(dstWidth.toInt(), dstHeight.toInt()),
                    blendMode = BlendMode.DstIn,
                )

                canvas.restore()
            }
        }
    }

fun Modifier.danmakuWebMask(
    frame: DanmakuWebMaskFrame,
    aspectRatio: Float,
): Modifier = danmakuMask(frame, aspectRatio)

fun Modifier.danmakuMobMask(
    frame: DanmakuMobMaskFrame,
    aspectRatio: Float,
): Modifier = danmakuMask(frame, aspectRatio)

fun Modifier.danmakuMask(
    frame: DanmakuMaskFrame?,
    aspectRatio: Float,
): Modifier =
    composed {
        if (frame == null) return@composed this
        var bitmap by remember(frame) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(frame) {
            bitmap = withContext(Dispatchers.Default) { frame.renderMask() }
        }
        bitmap?.let { bitmapMask(it, aspectRatio) } ?: this
    }

private fun DanmakuMaskFrame.renderMask(): Bitmap? =
    try {
        when (this) {
            is DanmakuWebMaskFrame -> {
                val doc = SVG.getFromString(svg)
                val width = doc.documentWidth.toInt()
                val height = doc.documentHeight.toInt()
                val bitmap = maskBitmap(width, height)
                doc.renderToCanvas(Canvas(bitmap))
                bitmap
            }

            is DanmakuMobMaskFrame -> {
                val bitmap = maskBitmap(width, height)
                val row = IntArray(width)
                for (y in 0 until height) {
                    for (x in row.indices) {
                        val pixel = y * width + x
                        val bit = (image[pixel / 8].toInt() shr (7 - pixel % 8)) and 1
                        row[x] = if (bit == 1) android.graphics.Color.TRANSPARENT else android.graphics.Color.BLACK
                    }
                    bitmap.setPixels(row, 0, width, 0, y, width, 1)
                }
                bitmap
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

private fun maskBitmap(
    width: Int,
    height: Int,
): Bitmap {
    require(width in 1..4096 && height in 1..4096 && width * height <= 1920 * 1080)
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
}
