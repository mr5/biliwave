package dev.frost819.newbv.biliapi.repositories

import bilibili.app.interfaces.v1.HistoryGrpcKt
import bilibili.app.interfaces.v1.cursor
import bilibili.app.interfaces.v1.cursorV2Req
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.HistoryData
import dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException
import dev.frost819.newbv.biliapi.grpc.utils.GrpcErrorKind
import dev.frost819.newbv.biliapi.grpc.utils.handleGrpcException
import dev.frost819.newbv.biliapi.http.BiliHttpApi

class HistoryRepository(
    private val authRepository: AuthRepository,
    private val channelRepository: ChannelRepository,
) {
    suspend fun getHistories(
        cursor: Long,
        preferApiType: ApiType,
    ): HistoryData =
        when (preferApiType) {
            ApiType.Web -> {
                val data =
                    BiliHttpApi
                        .getHistories(
                            viewAt = cursor,
                        ).getResponseData()
                HistoryData.fromHistoryResponse(data)
            }

            ApiType.App -> {
                if (authRepository.accessToken.isNullOrBlank()) {
                    throw BiliGrpcException(GrpcErrorKind.Authentication, "请先登录 App 账号")
                }
                val stub = HistoryGrpcKt.HistoryCoroutineStub(channelRepository.requireDefaultChannel())
                val request =
                    cursorV2Req {
                        this.cursor = cursor { max = cursor }
                        business = "archive"
                    }
                val reply = runCatching { stub.cursorV2(request) }.getOrElse { handleGrpcException(it) }
                HistoryData.fromHistoryResponse(reply)
            }
        }
}
