package dev.frost819.newbv.biliapi.entity.video

import dev.frost819.newbv.biliapi.http.BiliHttpApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.DataInputStream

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
        /** 根据时间索引创建预览，开启 [deferImages] 时跳过拼图预下载。 */
        suspend fun fromVideoShot(
            videoShot: dev.frost819.newbv.biliapi.http.entity.video.VideoShot,
            deferImages: Boolean = false,
        ): VideoShot? =
            withContext(Dispatchers.IO) {
                val images =
                    videoShot.image
                        .takeUnless { deferImages }
                        .orEmpty()
                        .map { imageUrl ->
                            async {
                                runCatching {
                                    BiliHttpApi.download(imageUrl)
                                }.getOrNull()
                            }
                        }.awaitAll()
                if (images.contains(null)) {
                    println("download video shot images failed")
                    return@withContext null
                }

                val timeBinary =
                    runCatching {
                        BiliHttpApi.download(
                            videoShot.pvData ?: throw IllegalStateException("pvData is null"),
                        )
                    }.onFailure {
                        println("download video shot times binary failed: ${it.stackTraceToString()}")
                        return@withContext null
                    }.getOrNull()

                val times = mutableListOf<UShort>()
                runCatching {
                    DataInputStream(ByteArrayInputStream(timeBinary)).use {
                        // if has next
                        while (it.available() > 0) {
                            times.add(it.readUnsignedShort().toUShort())
                        }
                    }
                }.onFailure {
                    println("parse video shot times binary failed: ${it.stackTraceToString()}")
                    return@withContext null
                }

                return@withContext VideoShot(
                    times = times.drop(1),
                    images = images,
                    imageUrls = if (deferImages) videoShot.image else emptyList(),
                    imageCountX = videoShot.imgXLen,
                    imageCountY = videoShot.imgYLen,
                    imageWidth = videoShot.imgXSize,
                    imageHeight = videoShot.imgYSize,
                )
            }
    }
}
