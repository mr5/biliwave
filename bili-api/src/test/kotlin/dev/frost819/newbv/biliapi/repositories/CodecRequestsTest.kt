package dev.frost819.newbv.biliapi.repositories

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.CodeType
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException
import dev.frost819.newbv.biliapi.grpc.utils.GrpcErrorKind
import io.grpc.Status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class CodecRequestsTest {
    @Test
    fun `one playable codec bounds the wait for slow siblings`() =
        runTest {
            val video = DashVideo(80, "url", 1, 7, 1920, 1080, "30", emptyList())
            val playable = PlayData(listOf(video), emptyList())
            val result =
                collectCodecData { codec ->
                    when (codec) {
                        CodeType.Code264 -> playable
                        CodeType.Code265 -> throw Status.UNAVAILABLE.asException()
                        else -> awaitCancellation()
                    }
                }
            assertThat(result).isEqualTo(playable)
            assertThat(testScheduler.currentTime).isAtMost(1000L)
        }

    @Test
    fun `all failures retain authentication and caller cancellation escapes unchanged`() =
        runTest {
            val error =
                assertThrows<BiliGrpcException> {
                    collectCodecData { codec ->
                        if (codec == CodeType.CodeAv1) throw Status.UNAUTHENTICATED.asException()
                        throw Status.UNAVAILABLE.asException()
                    }
                }
            assertThat(error.kind).isEqualTo(GrpcErrorKind.Authentication)
            assertThrows<CancellationException> { collectCodecData { throw CancellationException("caller") } }
            Unit
        }
}
