package dev.frost819.newbv.biliapi.grpc

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcCode
import dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException
import dev.frost819.newbv.biliapi.grpc.utils.GrpcErrorKind
import dev.frost819.newbv.biliapi.grpc.utils.handleGrpcException
import dev.frost819.newbv.biliapi.repositories.ChannelRepository
import io.grpc.ManagedChannel
import io.grpc.Metadata
import io.grpc.Status
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** App gRPC channel 生命周期与错误分类测试。 */
class GrpcInfrastructureTest {
    @Test
    fun `caller cancellation is preserved and remote cancellation retains grpc status`() {
        val cancellation = CancellationException("caller")
        val error = assertThrows<CancellationException> { handleGrpcException(cancellation) }
        assertThat(error).isSameInstanceAs(cancellation)
        val remote = Status.CANCELLED.asException()
        val converted = assertThrows<BiliGrpcException> { handleGrpcException(remote) }
        assertThat(converted.kind).isEqualTo(GrpcErrorKind.RemoteCancellation)
        assertThat(converted.cause).isSameInstanceAs(remote)
    }

    @Test
    fun `channel requires initialization before use`() {
        val repository = ChannelRepository()

        val exception =
            assertThrows<IllegalStateException> {
                repository.requireDefaultChannel()
            }

        assertThat(exception.message).isEqualTo("App gRPC channel is not initialized")
    }

    @Test
    fun `warmup uses only the current account and releases a used channel once`() {
        val created = mutableListOf<String>()
        val first = mockk<ManagedChannel>(relaxed = true)
        val second = mockk<ManagedChannel>(relaxed = true)
        val repository =
            ChannelRepository { key, _ ->
                created.add(key)
                if (key == "first") first else second
            }

        repository.initDefaultChannel("stale", "device")
        repository.initDefaultChannel("first", "device")
        repository.warmUp()
        assertThat(repository.requireDefaultChannel()).isSameInstanceAs(first)
        repository.initDefaultChannel("second", "device")
        verify(exactly = 1) { first.shutdownNow() }
        assertThat(repository.requireDefaultChannel()).isSameInstanceAs(second)
        repository.close()
        repository.warmUp()
        verify(exactly = 1) { second.shutdownNow() }
        assertThat(repository.defaultChannel).isNull()
        assertThat(created).containsExactly("first", "second").inOrder()
    }

    @Test
    fun `channel rejects empty credentials`() {
        val repository = ChannelRepository()

        assertThrows<IllegalArgumentException> {
            repository.initDefaultChannel("", "buvid")
        }
        assertThrows<IllegalArgumentException> {
            repository.initDefaultChannel("access-token", "")
        }
    }

    @Test
    fun `grpc authentication error is classified without fallback`() {
        val exception =
            assertThrows<RuntimeException> {
                handleGrpcException(Status.UNAUTHENTICATED.withDescription("login required").asException())
            }

        assertThat(exception).isInstanceOf(dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException::class.java)
        assertThat((exception as dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException).kind)
            .isEqualTo(GrpcErrorKind.Authentication)
    }

    @Test
    fun `grpc network error is classified as Network`() {
        val exception =
            assertThrows<RuntimeException> {
                handleGrpcException(Status.UNAVAILABLE.withDescription("connection refused").asRuntimeException())
            }

        assertThat(exception).isInstanceOf(dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException::class.java)
        assertThat((exception as dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException).kind)
            .isEqualTo(GrpcErrorKind.Network)
    }

    @Test
    fun `grpc server error is classified as Server`() {
        val exception =
            assertThrows<RuntimeException> {
                handleGrpcException(Status.INTERNAL.withDescription("boom").asRuntimeException())
            }

        assertThat(exception).isInstanceOf(dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException::class.java)
        assertThat((exception as dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException).kind)
            .isEqualTo(GrpcErrorKind.Server)
    }

    @Test
    fun `grpc business risk control code is classified as RiskControl`() {
        // 构造带 grpc-status-details-bin trailer 的异常，携带 bilibili.rpc.Status{ code=-352, message=... }
        val trailers = Metadata()
        val statusBytes =
            bilibili.rpc.Status
                .newBuilder()
                .setCode(BiliGrpcCode.RISK_CONTROL)
                .setMessage("风控触发")
                .build()
                .toByteArray()
        trailers.put(
            Metadata.Key.of("grpc-status-details-bin", Metadata.BINARY_BYTE_MARSHALLER),
            statusBytes,
        )
        val error = Status.UNKNOWN.asRuntimeException(trailers)

        val exception =
            assertThrows<RuntimeException> {
                handleGrpcException(error)
            }

        assertThat(exception).isInstanceOf(dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException::class.java)
        val biliException = exception as dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException
        assertThat(biliException.kind).isEqualTo(GrpcErrorKind.RiskControl)
        assertThat(biliException.message).isEqualTo("风控触发")
    }

    @Test
    fun `grpc unknown status without business code falls back to Unknown`() {
        val exception =
            assertThrows<RuntimeException> {
                handleGrpcException(Status.DATA_LOSS.withDescription("loss").asRuntimeException())
            }

        assertThat(exception).isInstanceOf(dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException::class.java)
        assertThat((exception as dev.frost819.newbv.biliapi.grpc.utils.BiliGrpcException).kind)
            .isEqualTo(GrpcErrorKind.Unknown)
    }
}
