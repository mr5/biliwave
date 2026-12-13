package dev.frost819.newbv.app.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.BindException
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicLong

/** 真实 loopback CIO 协议测试，不依赖 Android、外网、浏览器或日志服务器。 */
class RemoteInputServerTest {
    private val now = AtomicLong(0L)
    private lateinit var pairings: RemotePairingStore
    private lateinit var server: RemoteInputServer
    private lateinit var session: RemoteInputSession
    private var cookie = ""

    @BeforeEach
    fun open() =
        runBlocking {
            pairings = RemotePairingStore(clock = now::get)
            server = RemoteInputServer(pairings = pairings, clock = now::get)
            session = server.open("127.0.0.1", port = 0)
        }

    @AfterEach
    fun close() =
        runBlocking {
            session.close()
        }

    @Test
    fun `fixed bookmark address and short pairing URL are separate`() {
        runBlocking {
            session.close()
            session = server.open("127.0.0.1")
        }
        assertThat(session.url).isEqualTo("http://127.0.0.1:8278/input")
        assertThat(session.pairingUrl).startsWith("http://127.0.0.1:8278/pair/")
        assertThat(session.pairingUrl.substringAfterLast('/')).hasLength(64)
        val unpaired = http(session.url)
        assertThat(unpaired.status).isEqualTo(200)
        assertThat(unpaired.body).contains("请先与电视配对")
        assertThat(unpaired.body).doesNotContain("BiliWaveInput=")
    }

    @Test
    fun `pairing sets persistent httponly strict cookie and redirects to bookmark`() {
        val response = pair()
        assertThat(response.status).isEqualTo(303)
        assertThat(response.header("Location")).isEqualTo("/input")
        assertThat(response.header("Set-Cookie")).contains("HttpOnly")
        assertThat(response.header("Set-Cookie")).contains("SameSite=Strict")
        assertThat(response.header("Set-Cookie")).contains("Max-Age=315360000")
        val input = http(session.url, headers = pairedHeaders())
        assertThat(input.body).contains("maxlength=\"200\"")
        assertThat(input.body).contains("发送到电视")
        assertThat(input.body).doesNotContain(cookie.substringAfter('='))
        assertThat(input.header("Cache-Control")).isEqualTo("no-store")
        assertThat(input.header("Referrer-Policy")).isEqualTo("no-referrer")
        assertThat(input.header("Access-Control-Allow-Origin")).isNull()
    }

    @Test
    fun `a new service rejects old session edits even at the same revision and reports mute capability`() =
        runBlocking {
            pair()
            val old = Json.parseToJsonElement(http(statusUrl(), headers = pairedHeaders()).body).jsonObject
            val id = old.getValue("sessionId").jsonPrimitive.content
            session.close()
            server = RemoteInputServer(pairings = pairings, muteSupported = false)
            session = server.open("127.0.0.1", port = 0)
            session.setInputAvailable(true)
            session.setControlAvailable(true)
            val state = Json.parseToJsonElement(http(statusUrl(), headers = pairedHeaders()).body).jsonObject
            assertThat(state.getValue("sessionId").jsonPrimitive.content).isNotEqualTo(id)
            assertThat(state.getValue("muteSupported").jsonPrimitive.content).isEqualTo("false")
            assertThat(control("mute").status).isEqualTo(501)
            val jsonHeaders = pairedHeaders() + ("Accept" to "application/json")
            val conflict = post("text=late&revision=0&sessionId=$id", jsonHeaders)
            assertThat(conflict.status).isEqualTo(409)
            val body = Json.parseToJsonElement(conflict.body).jsonObject
            assertThat(body["sessionId"]).isEqualTo(state["sessionId"])
        }

    @Test
    fun `cookie and ready state protect status and submission`() {
        assertThat(http(statusUrl()).status).isEqualTo(403)
        assertThat(post("text=test").status).isEqualTo(403)
        pair()
        assertThat(
            http(statusUrl(), headers = pairedHeaders()).body,
        ).contains("\"ready\":false,\"controlReady\":false,\"text\":\"\",\"revision\":0,")
        assertThat(post("text=test", pairedHeaders()).status).isEqualTo(409)
        session.setInputAvailable(true)
        assertThat(
            http(statusUrl(), headers = pairedHeaders()).body,
        ).contains("\"ready\":true,\"controlReady\":false,\"text\":\"\",\"revision\":0,")
        session.setInputAvailable(false)
        assertThat(
            http(statusUrl(), headers = pairedHeaders()).body,
        ).contains("\"ready\":false,\"controlReady\":false,\"text\":\"\",\"revision\":0,")
    }

    @Test
    fun `only authenticated status and acknowledged input or control update browser last use`() =
        runBlocking {
            pair()
            assertThat(
                pairings.devices.value
                    .single()
                    .lastUsedAt,
            ).isEqualTo(0L)
            now.set(60_000L)
            assertThat(http(statusUrl()).status).isEqualTo(403)
            assertThat(post("text=unfocused", pairedHeaders()).status).isEqualTo(409)
            assertThat(control("up").status).isEqualTo(409)
            assertThat(
                pairings.devices.value
                    .single()
                    .lastUsedAt,
            ).isEqualTo(0L)
            assertThat(http(statusUrl(), headers = pairedHeaders()).status).isEqualTo(200)
            assertThat(
                pairings.devices.value
                    .single()
                    .lastUsedAt,
            ).isEqualTo(60_000L)
            now.set(120_000L)
            session.setInputAvailable(true)
            val input =
                async(Dispatchers.Default) {
                    withTimeout(5000) { session.received.first() }.accept { }
                }
            assertThat(post("text=used", pairedHeaders()).status).isEqualTo(200)
            assertThat(input.await()).isTrue()
            assertThat(
                pairings.devices.value
                    .single()
                    .lastUsedAt,
            ).isEqualTo(120_000L)
            now.set(180_000L)
            session.setControlAvailable(true)
            assertThat(control("invalid").status).isEqualTo(400)
            assertThat(
                pairings.devices.value
                    .single()
                    .lastUsedAt,
            ).isEqualTo(120_000L)
            val command =
                async(Dispatchers.Default) {
                    withTimeout(5000) { session.commands.first() }.accept { }
                }
            assertThat(control("ok").status).isEqualTo(200)
            assertThat(command.await()).isTrue()
            assertThat(
                pairings.devices.value
                    .single()
                    .lastUsedAt,
            ).isEqualTo(180_000L)
        }

    @Test
    fun `Chinese emoji whitespace empty input and repeated same input survive acknowledgement`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            val inputs = listOf("  中文 空格\n粘贴😀 + & =  ", "", "相同文字", "相同文字")
            val applied = mutableListOf<String>()
            for (input in inputs) {
                val receiver =
                    async(Dispatchers.Default) {
                        withTimeout(5000) { session.received.first() }.accept { applied.add(it) }
                    }
                val response = post(form(input), pairedHeaders() + ("Accept" to "application/json"))
                assertThat(receiver.await()).isTrue()
                assertThat(response.status).isEqualTo(200)
                val result = Json.parseToJsonElement(response.body).jsonObject
                assertThat(result.getValue("ok").jsonPrimitive.content).isEqualTo("true")
                assertThat(result.getValue("text").jsonPrimitive.content).isEqualTo(input)
            }
            assertThat(applied).containsExactlyElementsIn(inputs).inOrder()
        }

    @Test
    fun `TV text changes publish escaped canonical state with stable unchanged revisions`() {
        pair()
        val text = "中文\n\"quoted\" \\ 😀"
        session.setInputState(text)
        session.setInputState(text)
        val state = Json.parseToJsonElement(http(statusUrl(), headers = pairedHeaders()).body).jsonObject
        assertThat(state.getValue("ready").jsonPrimitive.content).isEqualTo("false")
        assertThat(state.getValue("text").jsonPrimitive.content).isEqualTo(text)
        assertThat(state.getValue("revision").jsonPrimitive.content).isEqualTo("1")
        session.setInputState("")
        val cleared = Json.parseToJsonElement(http(statusUrl(), headers = pairedHeaders()).body).jsonObject
        assertThat(cleared.getValue("revision").jsonPrimitive.content).isEqualTo("2")
        assertThat(post("text=unfocused&revision=2", pairedHeaders()).status).isEqualTo(409)
    }

    @Test
    fun `revisioned updates return canonical acknowledgement and reject stale browser edits`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            session.setInputState("TV")
            val headers = pairedHeaders() + ("Accept" to "application/json")
            val stale = post("text=stale&revision=0", headers)
            assertThat(stale.status).isEqualTo(409)
            assertThat(stale.body).contains("\"ok\":false,\"text\":\"TV\",\"revision\":1,")
            val receiver =
                async(Dispatchers.Default) {
                    withTimeout(5000) { session.received.first() }.accept { session.setInputState(it) }
                }
            val accepted = post("text=phone&revision=1", headers)
            assertThat(receiver.await()).isTrue()
            assertThat(accepted.status).isEqualTo(200)
            assertThat(accepted.body).contains("\"ok\":true,\"text\":\"phone\",\"revision\":2,")
        }

    @Test
    fun `TV edit after queueing rejects stale request at acceptance`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            val headers = pairedHeaders() + ("Accept" to "application/json")
            val response = async(Dispatchers.IO) { post("text=phone&revision=0", headers) }
            val request = withTimeout(5000) { session.received.first() }
            session.setInputState("TV wins")
            var applied = false
            assertThat(request.accept { applied = true }).isFalse()
            assertThat(applied).isFalse()
            val conflict = response.await()
            assertThat(conflict.status).isEqualTo(409)
            assertThat(conflict.body).contains("\"ok\":false,\"text\":\"TV wins\",\"revision\":1,")
        }

    @Test
    fun `revision parsing rejects negative overflow duplicate and unknown fields`() {
        pair()
        session.setInputAvailable(true)
        val invalid =
            listOf(
                "text=a&revision=-1",
                "text=a&revision=9223372036854775808",
                "text=a&revision=",
                "text=a&revision=1.0",
                "text=a&revision=%2B1",
                "text=a&revision=1e0",
                "text=a&revision=0&revision=0",
                "text=a&other=0",
                "revision=0",
                "text=a&text=b",
            )
        invalid.forEach { assertThat(post(it, pairedHeaders()).status).isEqualTo(400) }
    }

    @Test
    fun `plain form success confirms TV update without reflecting input`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            var applied = ""
            val receiver =
                async(Dispatchers.Default) {
                    withTimeout(5000) { session.received.first() }.accept { applied = it }
                }
            val response = post(form("<script>alert(1)</script>"), pairedHeaders())
            assertThat(receiver.await()).isTrue()
            assertThat(applied).isEqualTo("<script>alert(1)</script>")
            assertThat(response.status).isEqualTo(200)
            assertThat(response.body).contains("电视已更新输入")
            assertThat(response.body).doesNotContain("<script>")
        }

    @Test
    fun `invalid token and expired QR cannot pair but existing browser keeps working`() =
        runBlocking {
            pair()
            assertThat(http("${session.url.removeSuffix("/input")}/pair/wrong").status).isEqualTo(404)
            now.set(5 * 60 * 1000L)
            assertThat(http(session.pairingUrl).status).isEqualTo(410)
            session.setInputAvailable(true)
            val receiver =
                async(Dispatchers.Default) {
                    withTimeout(5000) { session.received.first() }.accept { }
                }
            assertThat(post(form("仍可输入"), pairedHeaders()).status).isEqualTo(200)
            assertThat(receiver.await()).isTrue()
        }

    @Test
    fun `refresh invalidates old QR while preserving bookmark and paired cookie`() {
        pair()
        val bookmark = session.url
        val oldPairing = session.pairingUrl
        now.set(6 * 60 * 1000L)
        val newPairing = session.refreshPairing()
        assertThat(newPairing).isNotEqualTo(oldPairing)
        assertThat(newPairing).isEqualTo(session.pairingUrl)
        assertThat(session.url).isEqualTo(bookmark)
        assertThat(http(oldPairing).status).isEqualTo(404)
        assertThat(http(newPairing).status).isEqualTo(303)
        assertThat(http(statusUrl(), headers = pairedHeaders()).status).isEqualTo(200)
    }

    @Test
    fun `cross origin null origin and wrong cookies are rejected without consuming input`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            assertThat(
                post("text=test", pairedHeaders() + ("Origin" to "https://example.invalid")).status,
            ).isEqualTo(403)
            assertThat(post("text=test", pairedHeaders() + ("Origin" to "null")).status).isEqualTo(403)
            assertThat(post("text=test", mapOf("Cookie" to "BiliWaveInput=wrong")).status).isEqualTo(403)
            val receiver =
                async(Dispatchers.Default) {
                    withTimeout(5000) { session.received.first() }.accept { }
                }
            val origin = URI(session.url).let { "${it.scheme}://${it.authority}" }
            assertThat(post("text=test", pairedHeaders() + ("Origin" to origin)).status).isEqualTo(200)
            assertThat(receiver.await()).isTrue()
        }

    @Test
    fun `length content type malformed encoding and oversized chunked body are bounded`() {
        pair()
        session.setInputAvailable(true)
        assertThat(post(form("中".repeat(201)), pairedHeaders()).status).isEqualTo(400)
        assertThat(post("text=%FF", pairedHeaders()).status).isEqualTo(400)
        assertThat(post("text=%ZZ", pairedHeaders()).status).isEqualTo(400)
        assertThat(post("other=x", pairedHeaders()).status).isEqualTo(400)
        assertThat(post("text=a&text=b", pairedHeaders()).status).isEqualTo(400)
        assertThat(post("text=test", pairedHeaders(), type = "text/plain").status).isEqualTo(415)
        assertThat(post("text=" + "a".repeat(4097), pairedHeaders()).status).isEqualTo(413)
        assertThat(post("text=" + "a".repeat(4097), pairedHeaders(), chunked = true).status).isEqualTo(413)
    }

    @Test
    fun `missing UI acknowledgement returns 503 and late accept never modifies TV`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            val pendingPost = async(Dispatchers.IO) { post("text=late", pairedHeaders()) }
            val request = withTimeout(5000) { session.received.first() }
            assertThat(pendingPost.await().status).isEqualTo(503)
            var applied = false
            assertThat(request.accept { applied = true }).isFalse()
            assertThat(applied).isFalse()
        }

    @Test
    fun `queued timeout does not block a later acknowledged submission`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            assertThat(post("text=uncollected", pairedHeaders()).status).isEqualTo(503)
            var applied = ""
            val receiver =
                async(Dispatchers.Default) {
                    withTimeout(5000) { session.received.first() }.accept { applied = it }
                }
            assertThat(post("text=next", pairedHeaders()).status).isEqualTo(200)
            assertThat(receiver.await()).isTrue()
            assertThat(applied).isEqualTo("next")
        }

    @Test
    fun `concurrent submission returns 429 and leaving search cancels pending request`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            val pendingPost = async(Dispatchers.IO) { post("text=first", pairedHeaders()) }
            val request = withTimeout(5000) { session.received.first() }
            assertThat(post("text=second", pairedHeaders()).status).isEqualTo(429)
            session.setInputAvailable(false)
            assertThat(pendingPost.await().status).isEqualTo(503)
            var applied = false
            assertThat(request.accept { applied = true }).isFalse()
            assertThat(applied).isFalse()
        }

    @Test
    fun `close cancels pending ack and can reopen same fixed port with existing cookie`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            val pendingPost = async(Dispatchers.IO) { post("text=first", pairedHeaders()) }
            val request = withTimeout(5000) { session.received.first() }
            val port = URI(session.url).port
            session.close()
            assertThat(pendingPost.await().status).isEqualTo(503)
            assertThat(request.accept { error("closed request must not apply") }).isFalse()
            session.close()
            server = RemoteInputServer(pairings = pairings)
            session = server.open("127.0.0.1", port = port)
            assertThat(http(statusUrl(), headers = pairedHeaders()).status).isEqualTo(200)
        }

    @Test
    fun `one active instance and fixed port conflict fail clearly`() =
        runTest {
            assertThat(runCatching { server.open("127.0.0.1", port = 0) }.exceptionOrNull())
                .isInstanceOf(IllegalStateException::class.java)
            val port = URI(session.url).port
            val other = RemoteInputServer(pairings = pairings)
            val conflict = runCatching { other.open("127.0.0.1", port) }.exceptionOrNull()
            assertThat(conflict).isInstanceOf(IllegalStateException::class.java)
            assertThat(generateSequence(conflict) { it.cause }.last()).isInstanceOf(BindException::class.java)
            assertThat(http(session.url).status).isEqualTo(200)
        }

    @Test
    fun `public brand assets use exact whitelist while app scripts and log paths remain protected`() =
        runBlocking {
            session.close()
            server =
                RemoteInputServer(
                    pairings = pairings,
                    assetProvider = { path ->
                        when (path) {
                            "remote_input/index.html" -> "paired form".toByteArray()
                            "remote_input/app.js" -> "compiled script".toByteArray()
                            "remote_input/style.css" -> "body{}".toByteArray()
                            "remote_input/manifest.webmanifest" -> "{}".toByteArray()
                            "remote_input/icon-180.png", "remote_input/icon-192.png", "remote_input/icon-512.png" ->
                                byteArrayOf(
                                    1,
                                    2,
                                    3,
                                )
                            else -> error("unlisted asset provider access: $path")
                        }
                    },
                )
            session = server.open("127.0.0.1", port = 0)
            val base = session.url.removeSuffix("/input")
            assertThat(http("${session.url}/app.js").status).isEqualTo(403)
            assertThat(http("${session.url}/style.css").status).isEqualTo(403)
            assertThat(
                http("${session.url}/manifest.webmanifest").header("Content-Type"),
            ).startsWith("application/manifest+json")
            for (size in listOf(180, 192, 512)) {
                val icon = http("${session.url}/icon-$size.png")
                assertThat(icon.status).isEqualTo(200)
                assertThat(icon.header("Content-Type")).isEqualTo("image/png")
            }
            assertThat(http("$base/api/logs/list").status).isEqualTo(404)
            assertThat(http("${session.url}/unknown.png").status).isEqualTo(404)
            pair()
            assertThat(http("${session.url}/app.js", headers = pairedHeaders()).body).isEqualTo("compiled script")
            assertThat(http("${session.url}/style.css", headers = pairedHeaders()).body).isEqualTo("body{}")
        }

    @Test
    fun `home screen fallback pairs with six digit code without exposing secrets in HTML`() {
        assertThat(session.pairingCode).matches("[0-9]{6}")
        val page = http(session.url)
        assertThat(page.body).contains("name=\"code\"")
        assertThat(page.body).contains("若刚添加到主屏幕")
        assertThat(page.body).doesNotContain(session.pairingCode)
        assertThat(page.body).doesNotContain(session.pairingUrl.substringAfterLast('/'))
        val paired = pairCode(session.pairingCode)
        assertThat(paired.status).isEqualTo(303)
        assertThat(paired.header("Location")).isEqualTo("/input")
        cookie = requireNotNull(paired.header("Set-Cookie")).substringBefore(';')
        assertThat(http(statusUrl(), headers = pairedHeaders()).status).isEqualTo(200)
    }

    @Test
    fun `five wrong code attempts require TV refresh before correct code can pair`() {
        val wrong = if (session.pairingCode == "000000") "111111" else "000000"
        repeat(5) { assertThat(pairCode(wrong).status).isEqualTo(403) }
        assertThat(pairCode(session.pairingCode).status).isEqualTo(429)
        val oldPairing = session.pairingUrl
        session.refreshPairing()
        assertThat(session.pairingUrl).isNotEqualTo(oldPairing)
        assertThat(pairCode(session.pairingCode).status).isEqualTo(303)
    }

    @Test
    fun `pairing code expires and refreshed code succeeds without revoking existing cookie`() {
        pair()
        now.set(5 * 60 * 1000L)
        assertThat(pairCode(session.pairingCode).status).isEqualTo(410)
        assertThat(http(statusUrl(), headers = pairedHeaders()).status).isEqualTo(200)
        session.refreshPairing()
        assertThat(pairCode(session.pairingCode).status).isEqualTo(303)
    }

    @Test
    fun `code form rejects cross origin and oversized bodies before pairing`() {
        assertThat(pairCode(session.pairingCode, mapOf("Origin" to "https://example.invalid")).status).isEqualTo(403)
        val oversized =
            http(
                session.url.removeSuffix("/input") + "/pair",
                "POST",
                "code=" + "1".repeat(4097),
                mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            )
        assertThat(oversized.status).isEqualTo(413)
        assertThat(pairCode(session.pairingCode).status).isEqualTo(303)
    }

    @Test
    fun `control defaults unavailable and status reports independent input and control readiness`() {
        pair()
        assertThat(control("up").status).isEqualTo(409)
        session.setControlAvailable(true)
        assertThat(http(statusUrl(), headers = pairedHeaders()).body)
            .contains("\"ready\":false,\"controlReady\":true,\"text\":\"\",\"revision\":0,")
        session.setControlAvailable(false)
        assertThat(control("up").status).isEqualTo(409)
    }

    @Test
    fun `application commands and input cancel dispatch and are acknowledged`() =
        runBlocking {
            pair()
            session.setControlAvailable(true)
            val commands =
                listOf(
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
            val dispatched = mutableListOf<String>()
            for (command in commands) {
                val receiver =
                    async(Dispatchers.Default) {
                        withTimeout(5000) { session.commands.first() }.accept { dispatched.add(it) }
                    }
                val response = control(command)
                assertThat(receiver.await()).isTrue()
                assertThat(response.status).isEqualTo(200)
                assertThat(response.body).isEqualTo("{\"ok\":true}")
            }
            assertThat(dispatched).containsExactlyElementsIn(commands).inOrder()
        }

    @Test
    fun `control rejects system arbitrary and extra fields`() {
        pair()
        session.setControlAvailable(true)
        for (command in listOf("home", "power", "launch", "KEYCODE_HOME", "19", "任意文本", "", "UP")) {
            assertThat(control(command).status).isEqualTo(400)
        }
        assertThat(controlBody("command=up&text=arbitrary").status).isEqualTo(400)
        assertThat(controlBody("keycode=19").status).isEqualTo(400)
        assertThat(controlBody("command=" + "a".repeat(4097)).status).isEqualTo(413)
    }

    @Test
    fun `control uses paired cookie origin and form encoding protections`() {
        session.setControlAvailable(true)
        assertThat(control("up").status).isEqualTo(403)
        pair()
        assertThat(control("up", pairedHeaders() + ("Origin" to "https://example.invalid")).status).isEqualTo(403)
        assertThat(control("up", pairedHeaders() + ("Origin" to "null")).status).isEqualTo(403)
        assertThat(controlBody("command=up", pairedHeaders() + ("Content-Type" to "text/plain")).status).isEqualTo(415)
    }

    @Test
    fun `control timeout refuses late dispatch and does not report success`() =
        runBlocking {
            pair()
            session.setControlAvailable(true)
            val response = async(Dispatchers.IO) { control("ok") }
            val request = withTimeout(5000) { session.commands.first() }
            assertThat(request.command).isEqualTo("ok")
            assertThat(response.await().status).isEqualTo(503)
            var dispatched = false
            assertThat(request.accept { dispatched = true }).isFalse()
            assertThat(dispatched).isFalse()
        }

    @Test
    fun `pending control rejects concurrency and unavailable transition cancels dispatch`() =
        runBlocking {
            pair()
            session.setControlAvailable(true)
            val response = async(Dispatchers.IO) { control("left") }
            val request = withTimeout(5000) { session.commands.first() }
            assertThat(control("right").status).isEqualTo(429)
            session.setControlAvailable(false)
            session.setControlAvailable(true)
            assertThat(response.await().status).isEqualTo(503)
            assertThat(request.accept { error("cancelled command must not dispatch") }).isFalse()
        }

    @Test
    fun `close cancels pending control and prevents dispatch`() =
        runBlocking {
            pair()
            session.setControlAvailable(true)
            val response = async(Dispatchers.IO) { control("menu") }
            val request = withTimeout(5000) { session.commands.first() }
            session.close()
            assertThat(response.await().status).isEqualTo(503)
            assertThat(request.accept { error("closed command must not dispatch") }).isFalse()
        }

    @Test
    fun `browsers receive distinct tokens and removing one leaves the other authorized`() {
        pair()
        val firstCookie = cookie
        val firstId =
            pairings.devices.value
                .single()
                .id
        pair()
        val secondCookie = cookie
        assertThat(secondCookie).isNotEqualTo(firstCookie)
        assertThat(pairings.devices.value).hasSize(2)
        pairings.remove(firstId)
        assertThat(http(statusUrl(), headers = mapOf("Cookie" to firstCookie)).status).isEqualTo(403)
        assertThat(http(statusUrl(), headers = mapOf("Cookie" to secondCookie)).status).isEqualTo(200)
        assertThat(http(session.url, headers = mapOf("Cookie" to firstCookie)).body).contains("请先与电视配对")
    }

    @Test
    fun `revisiting pairing with authorized cookie reuses the same browser device`() {
        pair()
        val original = cookie
        val response = http(session.pairingUrl, headers = pairedHeaders())
        assertThat(response.header("Set-Cookie")?.substringBefore(';')).isEqualTo(original)
        assertThat(pairings.devices.value).hasSize(1)
    }

    @Test
    fun `removing a paired browser blocks pending input before UI update`() =
        runBlocking {
            pair()
            session.setInputAvailable(true)
            val response = async(Dispatchers.IO) { post("text=pending", pairedHeaders()) }
            val request = withTimeout(5000) { session.received.first() }
            pairings.remove(
                pairings.devices.value
                    .single()
                    .id,
            )
            assertThat(request.accept { error("removed browser must not update text") }).isFalse()
            assertThat(response.await().status).isEqualTo(503)
        }

    @Test
    fun `removing a paired browser blocks pending control before dispatch`() =
        runBlocking {
            pair()
            session.setControlAvailable(true)
            val response = async(Dispatchers.IO) { control("ok") }
            val request = withTimeout(5000) { session.commands.first() }
            pairings.remove(
                pairings.devices.value
                    .single()
                    .id,
            )
            assertThat(request.accept { error("removed browser must not dispatch") }).isFalse()
            assertThat(response.await().status).isEqualTo(503)
        }

    @Test
    fun `device rename returns escaped JSON and only updates the authenticated browser`() {
        pair()
        val firstCookie = cookie
        val firstId =
            pairings.devices.value
                .single()
                .id
        pair()
        val secondId =
            pairings.devices.value
                .last()
                .id
        val originalSecond =
            pairings.devices.value
                .last()
                .name
        val name = "我的手机 \"小白\" \\ 😀"
        val response = rename(name, mapOf("Cookie" to firstCookie))
        assertThat(response.status).isEqualTo(200)
        assertThat(response.body).isEqualTo("{\"ok\":true}")
        val device = http(pairingUrl("device"), headers = mapOf("Cookie" to firstCookie))
        assertThat(device.status).isEqualTo(200)
        assertThat(
            Json
                .parseToJsonElement(device.body)
                .jsonObject["name"]
                ?.jsonPrimitive
                ?.content,
        ).isEqualTo(name)
        assertThat(pairings.devices.value.map { it.id }).containsExactly(firstId, secondId).inOrder()
        assertThat(
            pairings.devices.value
                .last()
                .name,
        ).isEqualTo(originalSecond)
        assertThat(device.body).doesNotContain(firstCookie.substringAfter('='))
    }

    @Test
    fun `device profile and rename reject unknown cookie bad length and foreign origin`() {
        assertThat(http(pairingUrl("device")).status).isEqualTo(403)
        assertThat(rename("手机", mapOf("Cookie" to "BiliWaveInput=unknown")).status).isEqualTo(403)
        pair()
        assertThat(rename("").status).isEqualTo(400)
        assertThat(rename("x".repeat(65)).status).isEqualTo(400)
        assertThat(rename("x".repeat(4097)).status).isEqualTo(413)
        assertThat(rename("手机", pairedHeaders() + ("Origin" to "https://example.invalid")).status).isEqualTo(403)
        assertThat(rename("手机", pairedHeaders() + ("Origin" to "null")).status).isEqualTo(403)
        assertThat(rename("😀".repeat(32)).status).isEqualTo(200)
        assertThat(rename("😀".repeat(33)).status).isEqualTo(400)
    }

    @Test
    fun `Android model comes only from explicit UA while iPhone stays platform only`() {
        val android =
            http(
                session.pairingUrl,
                headers =
                    mapOf(
                        "User-Agent" to
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro Build/AP1A) Chrome/123 Safari/537.36",
                    ),
            )
        assertThat(android.status).isEqualTo(303)
        assertThat(
            pairings.devices.value
                .last()
                .name,
        ).isEqualTo("Pixel 8 Pro · Chrome")
        http(
            session.pairingUrl,
            headers =
                mapOf(
                    "User-Agent" to "Mozilla/5.0 (Linux; Android 10; K) Chrome/123 Safari/537.36",
                ),
        )
        assertThat(
            pairings.devices.value
                .last()
                .name,
        ).isEqualTo("Android · Chrome")
        http(
            session.pairingUrl,
            headers =
                mapOf(
                    "User-Agent" to "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Version/18 Safari/604.1",
                ),
        )
        assertThat(
            pairings.devices.value
                .last()
                .name,
        ).isEqualTo("iPhone · Safari")
    }

    private fun pairingUrl(path: String): String = session.url.removeSuffix("/input") + "/api/pairing/$path"

    private fun rename(
        name: String,
        headers: Map<String, String> = pairedHeaders(),
    ): Response =
        http(
            pairingUrl("name"),
            "POST",
            "name=" + URLEncoder.encode(name, Charsets.UTF_8.name()),
            mapOf(
                "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                "Accept" to "application/json",
            ) +
                headers,
        )

    private fun control(
        command: String,
        headers: Map<String, String> = pairedHeaders(),
    ): Response = controlBody("command=" + URLEncoder.encode(command, Charsets.UTF_8.name()), headers)

    private fun controlBody(
        body: String,
        headers: Map<String, String> = pairedHeaders(),
    ): Response =
        http(
            session.url.removeSuffix("/input") + "/api/control",
            "POST",
            body,
            mapOf(
                "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                "Accept" to "application/json",
            ) +
                headers,
        )

    private fun pairCode(
        code: String,
        headers: Map<String, String> = emptyMap(),
    ): Response =
        http(
            session.url.removeSuffix("/input") + "/pair",
            "POST",
            "code=" + URLEncoder.encode(code, Charsets.UTF_8.name()),
            headers + ("Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8"),
        )

    private fun pair(): Response =
        http(session.pairingUrl).also {
            cookie = requireNotNull(it.header("Set-Cookie")).substringBefore(';')
        }

    private fun pairedHeaders(): Map<String, String> = mapOf("Cookie" to cookie)

    private fun statusUrl(): String = session.url.removeSuffix("/input") + "/api/input/status"

    private fun form(text: String): String = "text=" + URLEncoder.encode(text, Charsets.UTF_8.name())

    private fun post(
        body: String,
        headers: Map<String, String> = emptyMap(),
        type: String = "application/x-www-form-urlencoded; charset=UTF-8",
        chunked: Boolean = false,
    ): Response = http(session.url, "POST", body, headers + ("Content-Type" to type), chunked)

    private fun http(
        url: String,
        method: String = "GET",
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        chunked: Boolean = false,
    ): Response {
        // JDK HttpURLConnection 可能静默丢弃受限的 Origin 头，使用原始 loopback HTTP 验证真实来源。
        if (headers.keys.any { it.equals("Origin", ignoreCase = true) }) {
            return httpWithOrigin(url, method, body, headers)
        }
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = 2000
            connection.readTimeout = 6000
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                if (chunked) {
                    connection.setChunkedStreamingMode(
                        64,
                    )
                } else {
                    connection.setFixedLengthStreamingMode(bytes.size)
                }
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return Response(status, text, connection.headerFields.filterKeys { it != null })
        } finally {
            connection.disconnect()
        }
    }

    private fun httpWithOrigin(
        url: String,
        method: String,
        body: String?,
        headers: Map<String, String>,
    ): Response {
        val uri = URI(url)
        val bytes = body?.toByteArray(Charsets.UTF_8) ?: byteArrayOf()
        Socket(uri.host, uri.port).use { socket ->
            socket.soTimeout = 6000
            val request =
                buildString {
                    append("$method ${uri.rawPath} HTTP/1.1\r\n")
                    append("Host: ${uri.authority}\r\nConnection: close\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    headers.forEach { (name, value) -> append("$name: $value\r\n") }
                    append("\r\n")
                }
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
            val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
            val status = requireNotNull(reader.readLine()).split(' ')[1].toInt()
            val responseHeaders = mutableMapOf<String, List<String>>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val name = line.substringBefore(':')
                responseHeaders[name] = responseHeaders[name].orEmpty() + line.substringAfter(':').trim()
            }
            // Origin 用例只断言状态/响应头；响应正文可能带 HTTP chunk framing。
            return Response(status, reader.readText(), responseHeaders)
        }
    }

    private data class Response(
        val status: Int,
        val body: String,
        val headers: Map<String, List<String>>,
    ) {
        fun header(name: String): String? =
            headers.entries
                .firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value
                ?.firstOrNull()
    }
}
