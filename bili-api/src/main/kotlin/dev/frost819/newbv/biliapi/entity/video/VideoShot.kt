package dev.frost819.newbv.biliapi.entity.video

import dev.frost819.newbv.biliapi.http.BiliHttpApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

data class VideoShot(
    val times: List<UShort>,
    val images: List<ByteArray?>,
    val imageCountX: Int,
    val imageCountY: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    /** 延迟预览时仅保留拼图地址，拖动到对应位置时再下载。 */
    val imageUrls: List<String> = emptyList(),
) {
    companion object {
        private const val MAX_INDEX_BYTES = 256 * 1024

        /** 验证索引后仅保留拼图地址，实际拖动时再加载对应拼图。 */
        suspend fun fromVideoShot(videoShot: dev.frost819.newbv.biliapi.http.entity.video.VideoShot): VideoShot? =
            withContext(Dispatchers.IO) {
                val url = videoShot.pvData ?: return@withContext null
                if (videoShot.image.isEmpty() || videoShot.imgXLen <= 0 || videoShot.imgYLen <= 0) {
                    return@withContext null
                }
                val bytes =
                    try {
                        BiliHttpApi.downloadPreview(url, MAX_INDEX_BYTES) ?: return@withContext null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        return@withContext null
                    }
                if (bytes.size < 4 || bytes.size % 2 != 0) return@withContext null
                val input = ByteBuffer.wrap(bytes)
                input.short // 文件头
                val times = ArrayList<UShort>(bytes.size / 2 - 1)
                while (input.hasRemaining()) {
                    val time = input.short.toUShort()
                    if (times.isNotEmpty() && time < times.last()) return@withContext null
                    times.add(time)
                }
                VideoShot(
                    times = times,
                    images = emptyList(),
                    imageUrls = videoShot.image,
                    imageCountX = videoShot.imgXLen,
                    imageCountY = videoShot.imgYLen,
                    imageWidth = videoShot.imgXSize,
                    imageHeight = videoShot.imgYSize,
                )
            }
    }
}
