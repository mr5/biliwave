package dev.frost819.newbv.biliapi.repositories

import dev.frost819.newbv.biliapi.entity.CodeType
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException
import dev.frost819.newbv.biliapi.grpc.utils.GrpcErrorKind
import dev.frost819.newbv.biliapi.grpc.utils.handleGrpcException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

private const val EXTRA_CODEC_WAIT_MS = 750L

/** 首个可播放结果到达后，给其余编码留出有限的合并时间。合并顺序不受网络返回顺序影响。 */
internal suspend fun collectCodecData(
    preferred: CodeType = CodeType.NoCode,
    fetch: suspend (CodeType) -> PlayData,
): PlayData =
    coroutineScope {
        val codecs = listOf(CodeType.Code264, CodeType.Code265, CodeType.CodeAv1).sortedByDescending { it == preferred }
        val pending =
            codecs
                .associateWith { codec ->
                    async {
                        try {
                            Result.success(fetch(codec))
                        } catch (error: Exception) {
                            try {
                                handleGrpcException(error)
                            } catch (failure: BiliGrpcException) {
                                Result.failure<PlayData>(failure)
                            }
                        }
                    }
                }.toMutableMap()
        val results = mutableMapOf<CodeType, Result<PlayData>>()

        suspend fun collectOne(): PlayData? {
            val (codec, result) =
                select<Pair<CodeType, Result<PlayData>>> {
                    pending.forEach { (codec, task) ->
                        task.onAwait { codec to it }
                    }
                }
            pending.remove(codec)
            results[codec] = result
            return result.getOrNull()
        }

        while (pending.isNotEmpty()) {
            if (collectOne()?.dashVideos?.isNotEmpty() == true) break
        }
        withTimeoutOrNull(EXTRA_CODEC_WAIT_MS) {
            while (pending.isNotEmpty()) collectOne()
        }
        pending.values.forEach { it.cancel() }
        val ordered = codecs.mapNotNull { results[it] }
        val successes = ordered.mapNotNull { it.getOrNull() }
        if (successes.isEmpty()) {
            val errors = ordered.mapNotNull { it.exceptionOrNull() as? BiliGrpcException }
            throw errors.firstOrNull {
                it.kind == GrpcErrorKind.Authentication || it.kind == GrpcErrorKind.RiskControl
            } ?: errors.first()
        }
        successes.reduce { combined, next -> combined + next }
    }
