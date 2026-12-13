package dev.frost819.newbv.app.network

import dev.frost819.newbv.core.log.Loggers
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import kotlin.time.TimeSource

/** 仅在收集期间提供单个诊断摘要的只读快照，每次生成独立的临时访问凭证。 */
class HttpServer(
    private val lifetimeMs: Long = 120_000L,
    private val address: () -> String,
) {
    private val mutex = Mutex()

    fun share(file: File): Flow<String> =
        flow {
            mutex.withLock {
                val host = address()
                val token = UUID.randomUUID().toString()
                val snapshot = file.readBytes()
                val owner = currentCoroutineContext().job
                val started = TimeSource.Monotonic.markNow()
                val handler =
                    CoroutineExceptionHandler { _, error ->
                        Loggers.get("HttpServer").warn { "Share failed: ${error.javaClass.name}" }
                    }
                val server =
                    CoroutineScope(Dispatchers.IO + handler).embeddedServer(CIO, host = host, port = 0) {
                        routing {
                            get("/$token") {
                                if (!owner.isActive || started.elapsedNow().inWholeMilliseconds >= lifetimeMs) {
                                    return@get call.respond(HttpStatusCode.NotFound)
                                }
                                call.response.header(HttpHeaders.CacheControl, "no-store")
                                call.response.header(
                                    HttpHeaders.ContentDisposition,
                                    "attachment; filename=diagnostics.log",
                                )
                                call.respondBytes(snapshot, ContentType.Application.OctetStream)
                            }
                        }
                    }
                try {
                    server.start(wait = false)
                    val port =
                        withTimeoutOrNull(5_000) {
                            server.engine
                                .resolvedConnectors()
                                .single()
                                .port
                        } ?: error("Timed out starting log share")
                    emit("http://$host:$port/$token")
                    delay(lifetimeMs - started.elapsedNow().inWholeMilliseconds)
                } finally {
                    server.stop(gracePeriodMillis = 0, timeoutMillis = 1000)
                }
            }
        }.flowOn(Dispatchers.IO)
}
