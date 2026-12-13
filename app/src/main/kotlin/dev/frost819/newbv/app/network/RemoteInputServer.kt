package dev.frost819.newbv.app.network

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.ResponseSent
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.util.AttributeKey
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.net.BindException
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private val responseDoneKey = AttributeKey<CompletableDeferred<Unit>>("remote-request-response-done")
private const val INPUT_PORT = 8278
private const val PAIR_LIFETIME_MS = 5 * 60 * 1000L
private const val ACK_TIMEOUT_MS = 2000L
private const val MAX_TEXT_LENGTH = 200
private const val MAX_FORM_BYTES = 4096
private const val COOKIE_NAME = "BiliWaveInput"
private val ALLOWED_COMMANDS =
    setOf(
        "up",
        "down",
        "left",
        "right",
        "ok",
        "back",
        "playPause",
        "menu",
        "cancelInput",
        "volumeUp",
        "volumeDown",
        "mute",
    )
private typealias InputEngine = EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>

/**
 * 独立的局域网输入服务；固定端口方便手机收藏地址，不注册日志或应用管理路由。
 *
 * @param pairings 浏览器独立凭据的授权存储，支持电视端逐项移除与最多十台 FIFO。
 * @param assetProvider 仅用于 remote_input 下的页面与品牌资源白名单。
 * @param clock 单调毫秒时钟，测试可注入以验证二维码过期边界。
 */
class RemoteInputServer(
    private val pairings: RemotePairingStore = RemotePairingStore(),
    private val assetProvider: (String) -> ByteArray? = { path ->
        if (path == "remote_input/index.html") INPUT_HTML.toByteArray(Charsets.UTF_8) else null
    },
    private val muteSupported: Boolean = true,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val lifecycle = Mutex()
    private var active: RemoteInputSession? = null

    /** 在本机地址的固定 8278 端口启动；端口冲突或重复启动明确失败，不切换随机端口。 */
    suspend fun open(host: String): RemoteInputSession = open(host, INPUT_PORT)

    internal suspend fun open(
        host: String,
        port: Int,
    ): RemoteInputSession {
        require(host.isNotBlank() && URI("http", null, host, port, null, null, null).host != null)
        var opened: RemoteInputSession? = null
        try {
            return lifecycle.withLock {
                check(active == null) { "手机输入服务已在运行，请先关闭已有会话" }
                withContext(Dispatchers.IO) {
                    val state = InputState(clock, muteSupported)
                    val server = createEngine(host, port, state)
                    try {
                        server.start(wait = false)
                        // 等待实际绑定完成；此处挂起被取消时也必须停止已经启动的引擎。
                        val boundPort =
                            withTimeoutOrNull(5000) {
                                server.engine
                                    .resolvedConnectors()
                                    .single()
                                    .port
                            }
                                ?: error("手机输入服务启动超时，请检查端口 $port")
                        check(port == 0 || boundPort == port)
                        val origin = inputOrigin(host, boundPort)
                        lateinit var session: RemoteInputSession
                        session =
                            RemoteInputSession(
                                url = "$origin/input",
                                state = state,
                                closeAction = { closeSession(session, state, server) },
                            )
                        active = session
                        opened = session
                        session
                    } catch (cancelled: CancellationException) {
                        server.stopAfterFailure()
                        val bindFailure =
                            generateSequence<Throwable>(cancelled) { it.cause }
                                .filterIsInstance<BindException>()
                                .firstOrNull() ?: throw cancelled
                        throw IllegalStateException("手机输入服务无法监听端口 $port，请检查地址或端口占用", bindFailure)
                    } catch (failure: Exception) {
                        server.stopAfterFailure()
                        throw IllegalStateException("手机输入服务无法监听端口 $port，请检查地址或端口占用", failure)
                    }
                }
            }
        } catch (failure: Throwable) {
            // 覆盖 withContext 返回交接时的取消：会话可能已创建但调用方还未取得。
            withContext(NonCancellable) { opened?.close() }
            throw failure
        }
    }

    private suspend fun InputEngine.stopAfterFailure() {
        withContext(NonCancellable) {
            runCatching { stop(gracePeriodMillis = 1000, timeoutMillis = 2000) }
        }
    }

    private fun createEngine(
        host: String,
        port: Int,
        state: InputState,
    ): InputEngine {
        // CIO 既通过 resolvedConnectors 报告绑定失败，又在独立服务协程中抛出同一异常。
        val handler =
            CoroutineExceptionHandler { _, error ->
                if (error !is BindException) {
                    val thread = Thread.currentThread()
                    thread.uncaughtExceptionHandler?.uncaughtException(thread, error)
                }
            }
        return CoroutineScope(Dispatchers.IO + handler).embeddedServer(CIO, host = host, port = port) {
            configureRemoteInput(state, host)
        }
    }

    private suspend fun closeSession(
        session: RemoteInputSession,
        state: InputState,
        server: InputEngine,
    ) {
        withContext(NonCancellable + Dispatchers.IO) {
            lifecycle.withLock {
                if (active !== session) return@withLock
                val inputResponse = state.pending.get()?.responseDone
                val controlResponse = state.pendingCommand.get()?.responseDone
                state.closed.set(true)
                state.setInputAvailable(false)
                state.setControlAvailable(false)
                state.requests.close()
                state.commands.close()
                try {
                    // 先让取消 ACK 的处理器把 503 写给手机，再停止 CIO；连接丢失时等待有界。
                    withTimeoutOrNull(1000) {
                        inputResponse?.await()
                        controlResponse?.await()
                    }
                    server.stop(gracePeriodMillis = 1000, timeoutMillis = 2000)
                } finally {
                    active = null
                }
            }
        }
    }

    private fun Application.configureRemoteInput(
        state: InputState,
        host: String,
    ) {
        install(
            createApplicationPlugin("RemoteInputHeaders") {
                onCall { call ->
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    call.response.header("Referrer-Policy", "no-referrer")
                    call.response.header("X-Content-Type-Options", "nosniff")
                    call.response.header(
                        "Content-Security-Policy",
                        "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; " +
                            "connect-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'",
                    )
                }
                on(ResponseSent) { call ->
                    call.attributes.getOrNull(responseDoneKey)?.complete(Unit)
                }
            },
        )
        routing {
            get("/pair/{token}") {
                val pairing = state.pairing.get()
                if (call.parameters["token"] != pairing.token) return@get call.inputError(HttpStatusCode.NotFound)
                if (state.closed.get() || clock() - pairing.startedAt >= PAIR_LIFETIME_MS) {
                    return@get call.inputError(HttpStatusCode.Gone)
                }
                call.rememberBrowserPairing()
            }
            post("/pair") {
                if (!call.hasAllowedOrigin(host)) return@post call.inputError(HttpStatusCode.Forbidden)
                if (!call.isFormContentType()) return@post call.inputError(HttpStatusCode.UnsupportedMediaType)
                val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                if (length != null && (length < 0 || length > MAX_FORM_BYTES)) {
                    return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                }
                val body =
                    try {
                        withTimeout(5000) { call.readBoundedForm() }
                    } catch (_: TimeoutCancellationException) {
                        return@post call.inputError(HttpStatusCode.RequestTimeout)
                    } ?: return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                val code =
                    runCatching { decodeField(body, "code") }.getOrNull()
                        ?: return@post call.inputError(HttpStatusCode.BadRequest)
                val pairing = state.pairing.get()
                val rejection =
                    synchronized(pairing) {
                        when {
                            state.closed.get() || clock() - pairing.startedAt >= PAIR_LIFETIME_MS -> HttpStatusCode.Gone
                            pairing.failures.get() >= 5 -> HttpStatusCode.TooManyRequests
                            !MessageDigest.isEqual(
                                code.toByteArray(Charsets.UTF_8),
                                pairing.code.toByteArray(Charsets.UTF_8),
                            ) -> {
                                pairing.failures.incrementAndGet()
                                HttpStatusCode.Forbidden
                            }
                            else -> null
                        }
                    }
                if (rejection != null) return@post call.inputError(rejection)
                call.rememberBrowserPairing()
            }
            get("/input") {
                if (!isPaired(call)) {
                    return@get call.respondText(PAIR_REQUIRED_HTML, ContentType.Text.Html.withCharset(Charsets.UTF_8))
                }
                call.inputAsset("remote_input/index.html", ContentType.Text.Html)
            }
            get("/input/app.js") {
                if (!isPaired(call)) return@get call.inputError(HttpStatusCode.Forbidden)
                call.inputAsset("remote_input/app.js", ContentType.parse("application/javascript"))
            }
            get("/input/style.css") {
                if (!isPaired(call)) return@get call.inputError(HttpStatusCode.Forbidden)
                call.inputAsset("remote_input/style.css", ContentType.Text.CSS)
            }
            // 仅公开固定的品牌资源，兼容 iOS 启动器不附带配对 Cookie 的图标请求。
            get("/input/manifest.webmanifest") {
                call.inputAsset("remote_input/manifest.webmanifest", ContentType.parse("application/manifest+json"))
            }
            listOf("icon-180.png", "icon-192.png", "icon-512.png").forEach { filename ->
                get("/input/$filename") {
                    call.inputAsset("remote_input/$filename", ContentType.Image.PNG, text = false)
                }
            }
            get("/api/pairing/device") {
                val token = pairingCookie(call) ?: return@get call.inputError(HttpStatusCode.Forbidden)
                val device = pairings.findDevice(token) ?: return@get call.inputError(HttpStatusCode.Forbidden)
                val body = buildJsonObject { put("name", device.name) }.toString()
                call.respondText(body, ContentType.Application.Json)
            }
            post("/api/pairing/name") {
                val token =
                    pairingCookie(call)
                        ?.takeIf(pairings::isAuthorized)
                        ?: return@post call.inputError(HttpStatusCode.Forbidden)
                if (!call.hasAllowedOrigin(host)) return@post call.inputError(HttpStatusCode.Forbidden)
                if (!call.isFormContentType()) return@post call.inputError(HttpStatusCode.UnsupportedMediaType)
                val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                if (length != null && (length < 0 || length > MAX_FORM_BYTES)) {
                    return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                }
                val body =
                    try {
                        withTimeout(5000) { call.readBoundedForm() }
                    } catch (_: TimeoutCancellationException) {
                        return@post call.inputError(HttpStatusCode.RequestTimeout)
                    } ?: return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                val name =
                    runCatching { decodeField(body, "name") }.getOrNull()
                        ?: return@post call.inputError(HttpStatusCode.BadRequest)
                if (name.length !in 1..64) return@post call.inputError(HttpStatusCode.BadRequest)
                if (!pairings.rename(token, name)) return@post call.inputError(HttpStatusCode.BadRequest)
                call.respondText("{\"ok\":true}", ContentType.Application.Json)
            }
            get("/api/input/status") {
                val browserToken =
                    pairingCookie(call)
                        ?.takeIf(pairings::isAuthorized)
                        ?: return@get call.inputError(HttpStatusCode.Forbidden)
                pairings.markUsed(browserToken)
                call.respondText(
                    state.statusJson(),
                    ContentType.Application.Json,
                )
            }
            post("/input") {
                val browserToken =
                    pairingCookie(call)
                        ?.takeIf(pairings::isAuthorized)
                        ?: return@post call.inputError(HttpStatusCode.Forbidden)
                if (!call.hasAllowedOrigin(host)) return@post call.inputError(HttpStatusCode.Forbidden)
                val generation = state.generation.get()
                if (!state.isReady(generation)) return@post call.inputError(HttpStatusCode.Conflict)
                if (!call.isFormContentType()) return@post call.inputError(HttpStatusCode.UnsupportedMediaType)
                val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                if (length != null && (length < 0 || length > MAX_FORM_BYTES)) {
                    return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                }
                val body =
                    try {
                        withTimeout(5000) { call.readBoundedForm() }
                    } catch (_: TimeoutCancellationException) {
                        return@post call.inputError(HttpStatusCode.RequestTimeout)
                    } ?: return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                val submission =
                    runCatching { decodeInput(body) }.getOrNull()
                        ?: return@post call.inputError(HttpStatusCode.BadRequest)
                val (text, revision, sessionId) = submission
                if (sessionId != null && sessionId != state.sessionId) return@post call.inputConflict(state)
                if (text.length > MAX_TEXT_LENGTH) return@post call.inputError(HttpStatusCode.BadRequest)
                if (!state.isReady(generation)) return@post call.inputError(HttpStatusCode.Conflict)
                if (!state.matchesRevision(revision)) return@post call.inputConflict(state)
                val request =
                    RemoteInputRequest(text, state.textLock, state::setInputState) {
                        state.isReady(generation) &&
                            state.matchesRevision(revision) &&
                            pairings.isAuthorized(browserToken)
                    }
                if (!state.pending.compareAndSet(null, request)) {
                    return@post call.inputError(HttpStatusCode.TooManyRequests)
                }
                call.attributes.put(responseDoneKey, request.responseDone)
                try {
                    if (!state.isReady(generation) || !state.requests.trySend(request).isSuccess) {
                        return@post call.inputError(HttpStatusCode.ServiceUnavailable)
                    }
                    val accepted = withTimeoutOrNull(ACK_TIMEOUT_MS) { request.acknowledgement.await() } == true
                    if (!accepted) {
                        if (!state.matchesRevision(revision)) return@post call.inputConflict(state)
                        return@post call.inputError(HttpStatusCode.ServiceUnavailable)
                    }
                    pairings.markUsed(browserToken)
                    if (call.wantsJson()) {
                        call.respondText(state.inputJson(ok = true), ContentType.Application.Json)
                    } else {
                        call.respondText(SUCCESS_HTML, ContentType.Text.Html.withCharset(Charsets.UTF_8))
                    }
                } finally {
                    request.cancel()
                    // pending 槽释放前队列只可能含本请求，移除超时但尚未被 UI 领取的项。
                    state.requests.tryReceive()
                    state.pending.compareAndSet(request, null)
                }
            }
            post("/api/control") {
                val browserToken =
                    pairingCookie(call)
                        ?.takeIf(pairings::isAuthorized)
                        ?: return@post call.inputError(HttpStatusCode.Forbidden)
                if (!call.hasAllowedOrigin(host)) return@post call.inputError(HttpStatusCode.Forbidden)
                val generation = state.controlGeneration.get()
                if (!state.isControlReady(generation)) return@post call.inputError(HttpStatusCode.Conflict)
                if (!call.isFormContentType()) return@post call.inputError(HttpStatusCode.UnsupportedMediaType)
                val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                if (length != null && (length < 0 || length > MAX_FORM_BYTES)) {
                    return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                }
                val body =
                    try {
                        withTimeout(5000) { call.readBoundedForm() }
                    } catch (_: TimeoutCancellationException) {
                        return@post call.inputError(HttpStatusCode.RequestTimeout)
                    } ?: return@post call.inputError(HttpStatusCode.PayloadTooLarge)
                val command =
                    runCatching { decodeField(body, "command") }.getOrNull()
                        ?: return@post call.inputError(HttpStatusCode.BadRequest)
                if (command == "mute" && !muteSupported) return@post call.inputError(HttpStatusCode.NotImplemented)
                if (command !in ALLOWED_COMMANDS) return@post call.inputError(HttpStatusCode.BadRequest)
                if (!state.isControlReady(generation)) return@post call.inputError(HttpStatusCode.Conflict)
                val request =
                    RemoteCommandRequest(command) {
                        state.isControlReady(generation) && pairings.isAuthorized(browserToken)
                    }
                if (!state.pendingCommand.compareAndSet(null, request)) {
                    return@post call.inputError(HttpStatusCode.TooManyRequests)
                }
                call.attributes.put(responseDoneKey, request.responseDone)
                try {
                    if (!state.isControlReady(generation) || !state.commands.trySend(request).isSuccess) {
                        return@post call.inputError(HttpStatusCode.ServiceUnavailable)
                    }
                    val accepted = withTimeoutOrNull(ACK_TIMEOUT_MS) { request.acknowledgement.await() } == true
                    if (!accepted) return@post call.inputError(HttpStatusCode.ServiceUnavailable)
                    pairings.markUsed(browserToken)
                    call.respondText("{\"ok\":true}", ContentType.Application.Json)
                } finally {
                    request.cancel()
                    // pending 槽释放前队列只可能含本请求，移除超时但尚未被 UI 领取的项。
                    state.commands.tryReceive()
                    state.pendingCommand.compareAndSet(request, null)
                }
            }
        }
    }

    private fun isPaired(call: ApplicationCall): Boolean = pairingCookie(call)?.let(pairings::isAuthorized) == true

    private fun pairingCookie(call: ApplicationCall): String? {
        val cookies =
            call.request.headers
                .getAll(HttpHeaders.Cookie)
                .orEmpty()
                .flatMap { it.split(';') }
                .map { it.trim() }
                .filter { it.substringBefore('=') == COOKIE_NAME }
        return cookies.singleOrNull()?.substringAfter('=', "")?.takeIf { it.isNotEmpty() }
    }

    private suspend fun ApplicationCall.rememberBrowserPairing() {
        val userAgent = request.headers[HttpHeaders.UserAgent].orEmpty()
        val browser =
            when {
                "CriOS" in userAgent || "Chrome" in userAgent -> "Chrome"
                "FxiOS" in userAgent || "Firefox" in userAgent -> "Firefox"
                "Safari" in userAgent -> "Safari"
                else -> "浏览器"
            }
        val label =
            when {
                "iPhone" in userAgent -> "iPhone · $browser"
                "iPad" in userAgent -> "iPad · $browser"
                "Android" in userAgent -> {
                    // Android 明确提供 Build 前的型号时才使用，缩减版 UA 没有型号则保留平台名。
                    val model =
                        userAgent
                            .substringAfter("Android", "")
                            .substringBefore(')')
                            .split(';')
                            .firstOrNull { "Build/" in it }
                            ?.substringBefore("Build/")
                            ?.filterNot { it.isISOControl() }
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?.take(40)
                    "${model ?: "Android"} · $browser"
                }
                else -> browser
            }
        val token = pairings.remember(pairingCookie(this), label)
        setPairingCookie(token)
    }

    private suspend fun ApplicationCall.inputAsset(
        path: String,
        type: ContentType,
        text: Boolean = true,
    ) {
        val asset = assetProvider(path) ?: return inputError(HttpStatusCode.NotFound)
        respondBytes(asset, if (text) type.withCharset(Charsets.UTF_8) else type)
    }
}

/** 搜索页可控制输入可用状态，服务关闭时所有未确认请求失效。 */
class RemoteInputSession internal constructor(
    val url: String,
    private val state: InputState,
    private val closeAction: suspend () -> Unit,
) {
    /** 供主屏幕独立窗口等首次配对的六位码，与当前二维码同时过期。 */
    val pairingCode: String get() = state.pairing.get().code

    /** 当前短期配对地址；刷新不会改变可收藏的 url 或已配对浏览器。 */
    val pairingUrl: String get() = "${url.removeSuffix("/input")}/pair/${state.pairing.get().token}"

    /** 生成新的五分钟配对二维码，立即废弃旧二维码；服务关闭后不能刷新。 */
    fun refreshPairing(): String {
        check(!state.closed.get()) { "手机输入服务已关闭" }
        state.refreshPairing()
        return pairingUrl
    }

    /** 输入请求流保留连续相同文本与空串；由一个 Main 消费者更新搜索框后确认。 */
    val received: Flow<RemoteInputRequest> = state.requests.receiveAsFlow()

    /** 仅本应用的遥控请求；主线程完成按键派发后确认，不接受任意系统按键。 */
    val commands: Flow<RemoteCommandRequest> = state.commands.receiveAsFlow()

    /** 控制遥控器可用状态；退后台立即置 false，取消尚未派发的命令。 */
    fun setControlAvailable(available: Boolean) = state.setControlAvailable(available)

    /** 发布电视编辑框的完整文本；仅文本改变时增加版本，供手机检测陈旧更新。 */
    fun setInputState(text: String) = state.setInputState(text)

    /** 控制编辑框实际获得焦点时才可发送；失焦立即取消尚未确认的文字。 */
    fun setInputAvailable(available: Boolean) = state.setInputAvailable(available)

    /** 幂等停止服务，等待正在发送的响应完成，不注销浏览器配对；配对由电视管理页移除。 */
    suspend fun close() = closeAction()
}

/** 等待电视确认的文字请求；已过期或不可输入时不会执行 UI 更新回调。 */
class RemoteInputRequest internal constructor(
    val text: String,
    private val inputLock: Any = Any(),
    private val onApplied: (String) -> Unit = {},
    private val canApply: () -> Boolean,
) {
    internal val acknowledgement = CompletableDeferred<Boolean>()
    internal val responseDone = CompletableDeferred<Unit>()
    private val lock = Any()
    private val deadline = System.nanoTime() + ACK_TIMEOUT_MS * 1_000_000L
    private var pending = true

    /** 在 Main 调用；检查、更新输入和确认在同一个锁内完成，防止关闭后的陈旧请求写入。 */
    fun accept(applyText: (String) -> Unit): Boolean =
        synchronized(inputLock) {
            synchronized(lock) request@{
                if (!pending || !canApply() || System.nanoTime() - deadline >= 0) {
                    cancelLocked()
                    return@request false
                }
                try {
                    applyText(text)
                    onApplied(text)
                    pending = false
                    acknowledgement.complete(true)
                    true
                } catch (failure: Throwable) {
                    cancelLocked()
                    throw failure
                }
            }
        }

    internal fun cancel() = synchronized(lock) { cancelLocked() }

    private fun cancelLocked() {
        if (pending) {
            pending = false
            acknowledgement.complete(false)
        }
    }
}

/** 等待本应用主线程派发的白名单遥控命令；取消后不会执行派发回调。 */
class RemoteCommandRequest internal constructor(
    val command: String,
    canApply: () -> Boolean,
) {
    private val request = RemoteInputRequest(command, canApply = canApply)
    internal val acknowledgement: CompletableDeferred<Boolean> get() = request.acknowledgement
    internal val responseDone: CompletableDeferred<Unit> get() = request.responseDone

    /** 在主线程实际派发本应用的按键事件，成功返回后才向手机确认。 */
    fun accept(dispatch: (String) -> Unit): Boolean = request.accept(dispatch)

    internal fun cancel() = request.cancel()
}

internal data class InputPairing(
    val startedAt: Long,
    val token: String,
    val code: String = SecureRandom().nextInt(1_000_000).toString().padStart(6, '0'),
    val failures: AtomicInteger = AtomicInteger(0),
)

internal class InputState(
    private val clock: () -> Long,
    private val muteSupported: Boolean,
) {
    val sessionId = UUID.randomUUID().toString()
    val pairing = AtomicReference(InputPairing(clock(), secureRandomKey()))
    val closed = AtomicBoolean(false)
    val requests = Channel<RemoteInputRequest>(capacity = 1)
    val pending = AtomicReference<RemoteInputRequest?>()
    private val available = AtomicBoolean(false)
    val generation = AtomicLong(0L)
    val commands = Channel<RemoteCommandRequest>(capacity = 1)
    val pendingCommand = AtomicReference<RemoteCommandRequest?>()
    private val controlAvailable = AtomicBoolean(false)
    val controlGeneration = AtomicLong(0L)
    val textLock = Any()
    private var text = ""
    private var revision = 0L

    fun setInputState(value: String) =
        synchronized(textLock) {
            if (text != value) {
                text = value
                revision++
            }
        }

    fun matchesRevision(expected: Long?): Boolean =
        synchronized(textLock) {
            expected == null || expected == revision
        }

    fun statusJson(): String =
        synchronized(textLock) {
            buildJsonObject {
                put("muteSupported", muteSupported)
                put("ready", isReady())
                put("controlReady", isControlReady())
                put("text", text)
                put("revision", revision)
                put("sessionId", sessionId)
            }.toString()
        }

    fun inputJson(ok: Boolean): String =
        synchronized(textLock) {
            buildJsonObject {
                put("ok", ok)
                put("text", text)
                put("revision", revision)
                put("sessionId", sessionId)
            }.toString()
        }

    fun isControlReady(): Boolean = controlAvailable.get() && !closed.get()

    fun isControlReady(expectedGeneration: Long): Boolean =
        isControlReady() && controlGeneration.get() == expectedGeneration

    fun setControlAvailable(value: Boolean) {
        val next = value && !closed.get()
        if (controlAvailable.getAndSet(next) != next) controlGeneration.incrementAndGet()
        if (!next) pendingCommand.get()?.cancel()
    }

    fun isReady(): Boolean = available.get() && !closed.get()

    fun isReady(expectedGeneration: Long): Boolean = isReady() && generation.get() == expectedGeneration

    fun refreshPairing() {
        val previous = pairing.get()
        var next = InputPairing(clock(), secureRandomKey())
        while (next.code == previous.code) next = InputPairing(clock(), secureRandomKey())
        pairing.set(next)
    }

    fun setInputAvailable(value: Boolean) {
        val next = value && !closed.get()
        if (available.getAndSet(next) != next) generation.incrementAndGet()
        if (!next) pending.get()?.cancel()
    }
}

private fun secureRandomKey(): String =
    ByteArray(32)
        .also { SecureRandom().nextBytes(it) }
        .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

private fun inputOrigin(
    host: String,
    port: Int,
): String = URI("http", null, host, port, null, null, null).toASCIIString()

private fun ApplicationCall.hasAllowedOrigin(host: String): Boolean {
    val origins = request.headers.getAll(HttpHeaders.Origin)
    return origins == null || (origins.size == 1 && origins.single() == inputOrigin(host, request.local.localPort))
}

private fun ApplicationCall.isFormContentType(): Boolean {
    val type =
        runCatching { ContentType.parse(request.headers[HttpHeaders.ContentType].orEmpty()) }.getOrNull()
            ?: return false
    return type.contentType == "application" &&
        type.contentSubtype == "x-www-form-urlencoded" &&
        type.parameter("charset")?.equals("UTF-8", ignoreCase = true) != false
}

private suspend fun ApplicationCall.setPairingCookie(key: String) {
    response.header(HttpHeaders.SetCookie, "$COOKIE_NAME=$key; Path=/; HttpOnly; SameSite=Strict; Max-Age=315360000")
    response.header(HttpHeaders.Location, "/input")
    respondText("", status = HttpStatusCode.SeeOther)
}

private fun ApplicationCall.wantsJson(): Boolean =
    request.headers[HttpHeaders.Accept].orEmpty().split(',').any {
        it.substringBefore(';').trim().equals("application/json", ignoreCase = true)
    }

private suspend fun ApplicationCall.inputConflict(state: InputState) {
    if (wantsJson()) {
        respondText(state.inputJson(ok = false), ContentType.Application.Json, HttpStatusCode.Conflict)
    } else {
        inputError(HttpStatusCode.Conflict)
    }
}

private suspend fun ApplicationCall.inputError(status: HttpStatusCode) {
    if (wantsJson()) {
        respondText("{\"ok\":false}", ContentType.Application.Json, status)
    } else {
        respondText(ERROR_HTML, ContentType.Text.Html.withCharset(Charsets.UTF_8), status)
    }
}

/** 最多读取上限加一个探测字节，Content-Length 缺失或 chunked 也不能绕过限制。 */
private suspend fun ApplicationCall.readBoundedForm(): ByteArray? {
    val channel = receiveChannel()
    val bytes = ByteArray(MAX_FORM_BYTES + 1)
    var count = 0
    while (count <= MAX_FORM_BYTES) {
        val read = channel.readAvailable(bytes, count, bytes.size - count)
        if (read == -1) return bytes.copyOf(count)
        count += read
    }
    return null
}

/** 保留单字段旧表单，同时拒绝重复、未知字段及非十进制版本号。 */
private data class InputSubmission(
    val text: String,
    val revision: Long?,
    val sessionId: String?,
)

private fun decodeInput(body: ByteArray): InputSubmission {
    val fields =
        body.decodeToString(throwOnInvalidSequence = true).split('&').map { field ->
            require('=' in field)
            decodeFormComponent(field.substringBefore('=')) to decodeFormComponent(field.substringAfter('='))
        }
    require(fields.size in 1..3 && fields.map { it.first }.distinct().size == fields.size)
    require(fields.all { it.first == "text" || it.first == "revision" || it.first == "sessionId" })
    val text = requireNotNull(fields.singleOrNull { it.first == "text" }?.second)
    val revision =
        fields.singleOrNull { it.first == "revision" }?.second?.let {
            require(it.isNotEmpty() && it.all { digit -> digit in '0'..'9' })
            requireNotNull(it.toLongOrNull())
        }
    val sessionId = fields.singleOrNull { it.first == "sessionId" }?.second
    require(sessionId == null || revision != null)
    return InputSubmission(text, revision, sessionId)
}

private fun decodeField(
    body: ByteArray,
    name: String,
): String {
    val form = body.decodeToString(throwOnInvalidSequence = true)
    val fields = form.split('&')
    require(fields.size == 1 && '=' in fields.single())
    val field = fields.single()
    require(decodeFormComponent(field.substringBefore('=')) == name)
    return decodeFormComponent(field.substringAfter('='))
}

/** 百分号解码后严格校验 UTF-8，保留中文、空格、换行与 emoji。 */
private fun decodeFormComponent(encoded: String): String {
    val source = encoded.toByteArray(Charsets.UTF_8)
    val output = ByteArrayOutputStream(source.size)
    var index = 0
    while (index < source.size) {
        when (val byte = source[index].toInt() and 0xff) {
            '+'.code -> output.write(' '.code)
            '%'.code -> {
                require(index + 2 < source.size)
                val high = source[++index].toInt().toChar().digitToIntOrNull(16)
                val low = source[++index].toInt().toChar().digitToIntOrNull(16)
                require(high != null && low != null)
                output.write(high * 16 + low)
            }
            else -> output.write(byte)
        }
        index++
    }
    return output.toByteArray().decodeToString(throwOnInvalidSequence = true)
}

private val INPUT_HTML =
    """
    <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
    <meta name="color-scheme" content="dark"><title>BiliWave 手机输入</title>
    <style>body{margin:0;background:#151516;color:#f4f4f5;font:17px -apple-system,BlinkMacSystemFont,sans-serif}
    main{max-width:32rem;margin:auto;padding:32px 22px}h1{font-size:26px}p{color:#bdbdc4;line-height:1.7}
    textarea{box-sizing:border-box;width:100%;min-height:180px;border:1px solid #58585f;border-radius:16px;
    background:#242427;color:#fff;font:inherit;padding:16px}button{width:100%;margin-top:18px;padding:16px;
    border:0;border-radius:16px;background:#02a1d6;color:#171717;font:inherit;font-weight:600}</style></head>
    <body><main><h1>在手机输入搜索文字</h1><p>手机与电视需连接同一局域网，并在电视上打开搜索页。</p>
    <form method="post" accept-charset="UTF-8" enctype="application/x-www-form-urlencoded">
    <label for="text">搜索文字（最多 200 字）</label>
    <textarea id="text" name="text" maxlength="200" placeholder="输入或粘贴文字" autofocus></textarea>
    <button type="submit">发送到电视</button></form><p>发送后，请在电视上搜索。发送空内容可清空电视输入。</p>
    </main></body></html>
    """.trimIndent()

private val SUCCESS_HTML = resultHtml("电视已更新输入", "请回到电视确认文字并搜索。可通过收藏的输入地址继续发送。")
private val ERROR_HTML = resultHtml("暂时无法发送", "请确认电视已打开搜索页、链接有效且输入不超过 200 字，然后重试。")
private val PAIR_REQUIRED_HTML =
    """
    <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
    <meta name="color-scheme" content="dark"><title>BiliWave 配对</title>
    <style>body{margin:0;background:#151516;color:#f4f4f5;font:18px -apple-system,BlinkMacSystemFont,sans-serif}
    main{max-width:32rem;margin:auto;padding:36px 24px}p{color:#bdbdc4;line-height:1.7}
    input,button{box-sizing:border-box;width:100%;padding:16px;border-radius:14px;font:inherit;margin-top:16px}
    input{background:#242427;color:white;border:1px solid #58585f}button{border:0;background:#02a1d6;color:#171717}</style>
    </head><body><main><h1>请先与电视配对</h1><p>手机与电视需连接同一局域网，首次可扫描电视上的二维码。</p>
    <p>若刚添加到主屏幕，请在电视打开“手机输入”，填写电视显示的六位配对码。配对码五分钟有效。</p>
    <form method="post" action="/pair" accept-charset="UTF-8" enctype="application/x-www-form-urlencoded">
    <label for="code">电视配对码</label><input id="code" name="code" inputmode="numeric" pattern="[0-9]{6}"
    maxlength="6" autocomplete="one-time-code" placeholder="六位数字" required>
    <button type="submit">与电视配对</button></form></main></body></html>
    """.trimIndent()

private fun resultHtml(
    title: String,
    message: String,
): String =
    """
    <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
    <meta name="color-scheme" content="dark"><title>BiliWave 手机输入</title>
    <style>body{background:#151516;color:#f4f4f5;font:18px -apple-system,BlinkMacSystemFont,sans-serif;
    margin:0;padding:40px 24px}main{max-width:32rem;margin:auto}p{color:#bdbdc4;line-height:1.7}</style></head>
    <body><main><h1>$title</h1><p>$message</p></main></body></html>
    """.trimIndent()
