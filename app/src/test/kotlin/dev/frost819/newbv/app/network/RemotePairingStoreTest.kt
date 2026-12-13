package dev.frost819.newbv.app.network

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 配对持久化及撤销测试，不访问 Android、账号或实际网络。 */
class RemotePairingStoreTest {
    @Test
    fun `authorization checks never wait for a pending durable revocation`() {
        val writing = CountDownLatch(1)
        val release = CountDownLatch(1)
        var block = false
        val store =
            RemotePairingStore(
                persist = {
                    if (block) {
                        writing.countDown()
                        check(release.await(10, TimeUnit.SECONDS))
                    }
                },
            )
        val token = store.remember(null, "phone")
        val id = requireNotNull(store.findDevice(token)).id
        val executor = Executors.newFixedThreadPool(2)
        try {
            block = true
            val removal = executor.submit { store.remove(id) }
            check(writing.await(3, TimeUnit.SECONDS))
            val read = executor.submit(Callable { store.isAuthorized(token) && store.findDevice(token)?.id == id })
            assertThat(read.get(2, TimeUnit.SECONDS)).isTrue()
            release.countDown()
            removal.get(3, TimeUnit.SECONDS)
            assertThat(store.isAuthorized(token)).isFalse()
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `independent devices have different credentials and safe public metadata`() {
        var saved = ""
        val store = RemotePairingStore(persist = { saved = it }, clock = { 42L })
        val first = store.remember(null, "手机\n\u202E<script>" + "A".repeat(80))
        val second = store.remember(null, "\n\u202E")
        assertThat(first).matches("[0-9a-f]{64}")
        assertThat(second).isNotEqualTo(first)
        assertThat(store.isAuthorized(first)).isTrue()
        assertThat(store.isAuthorized(second)).isTrue()
        assertThat(
            store.devices.value
                .map { it.id }
                .distinct(),
        ).hasSize(2)
        assertThat(
            store.devices.value
                .first()
                .id,
        ).isNotEqualTo(first)
        assertThat(
            store.devices.value
                .first()
                .name,
        ).hasLength(64)
        assertThat(
            store.devices.value
                .first()
                .name,
        ).doesNotContain("\u202E")
        assertThat(
            store.devices.value
                .first()
                .name,
        ).doesNotContain("<")
        assertThat(
            store.devices.value
                .last()
                .name,
        ).isEqualTo("网页设备")
        assertThat(store.devices.value.map { it.pairedAt }).containsExactly(42L, 42L)
        assertThat(store.devices.value.map { it.lastUsedAt }).containsExactly(42L, 42L)
        assertThat(saved).doesNotContain(first)
        assertThat(saved).doesNotContain(second)
        assertThat(store.devices.value.toString()).doesNotContain("tokenHash")
    }

    @Test
    fun `pairing an authorized browser again retains its slot position and original metadata`() {
        var saves = 0
        val store = RemotePairingStore(persist = { saves++ })
        val first = store.remember(null, "最早设备")
        repeat(9) { store.remember(null, "设备 $it") }
        val original = store.devices.value
        assertThat(store.remember(first, "重新访问")).isEqualTo(first)
        assertThat(store.devices.value).isEqualTo(original)
        assertThat(saves).isEqualTo(10)
        store.remember(null, "第十一台")
        assertThat(store.devices.value).hasSize(10)
        assertThat(store.isAuthorized(first)).isFalse()
    }

    @Test
    fun `eleventh device evicts first insertion even if timestamps run backwards`() {
        var now = 100L
        val store = RemotePairingStore(clock = { now-- })
        val tokens = (1..11).map { store.remember(null, "设备 $it") }
        assertThat(store.devices.value.map { it.name }).containsExactlyElementsIn((2..11).map { "设备 $it" }).inOrder()
        assertThat(store.isAuthorized(tokens.first())).isFalse()
        tokens.drop(1).forEach { assertThat(store.isAuthorized(it)).isTrue() }
    }

    @Test
    fun `saved state reloads without expiry and removal revokes only selected browser across reloads`() {
        var saved = ""
        val store = RemotePairingStore(persist = { saved = it }, clock = { 1L })
        val first = store.remember(null, "手机")
        val second = store.remember(null, "平板")
        val reloaded = RemotePairingStore(saved, persist = { saved = it }, clock = { Long.MAX_VALUE })
        assertThat(reloaded.devices.value).isEqualTo(store.devices.value)
        assertThat(reloaded.isAuthorized(first)).isTrue()
        assertThat(reloaded.isAuthorized(second)).isTrue()
        reloaded.remove(
            reloaded.devices.value
                .first()
                .id,
        )
        assertThat(reloaded.isAuthorized(first)).isFalse()
        assertThat(reloaded.isAuthorized(second)).isTrue()
        val afterRemoval = RemotePairingStore(saved)
        assertThat(afterRemoval.isAuthorized(first)).isFalse()
        assertThat(afterRemoval.isAuthorized(second)).isTrue()
        val replacement = afterRemoval.remember(first, "重新配对手机")
        assertThat(replacement).isNotEqualTo(first)
        assertThat(afterRemoval.devices.value).hasSize(2)
    }

    @Test
    fun `failed persistence does not publish pairing removal or FIFO eviction`() {
        var saved = ""
        var fail = false
        val store =
            RemotePairingStore(persist = {
                if (fail) error("disk unavailable")
                saved = it
            })
        fail = true
        assertThrows(IllegalStateException::class.java) { store.remember(null, "不能保存") }
        assertThat(store.devices.value).isEmpty()
        assertThat(RemotePairingStore(saved).devices.value).isEmpty()
        fail = false
        val first = store.remember(null, "保留设备")
        repeat(9) { store.remember(null, "设备 $it") }
        val before = store.devices.value
        val durableBefore = saved
        fail = true
        assertThrows(IllegalStateException::class.java) { store.remove(before.first().id) }
        assertThrows(IllegalStateException::class.java) { store.remember(null, "第十一台") }
        assertThat(store.devices.value).isEqualTo(before)
        assertThat(store.isAuthorized(first)).isTrue()
        assertThat(saved).isEqualTo(durableBefore)
    }

    @Test
    fun `malformed or future state fails closed and cannot be silently overwritten`() {
        var saved = ""
        val valid = RemotePairingStore(persist = { saved = it })
        val token = valid.remember(null, "手机")
        val state = Json.parseToJsonElement(saved).jsonObject
        val record =
            state
                .getValue("devices")
                .jsonArray
                .single()
                .jsonObject

        fun withRecords(records: List<JsonObject>): String =
            JsonObject(state + ("devices" to JsonArray(records))).toString()

        fun alteredRecord(
            key: String,
            value: JsonPrimitive,
        ): String = withRecords(listOf(JsonObject(record + (key to value))))
        val corruptions =
            listOf(
                "not json",
                "",
                " ",
                "{}",
                "x".repeat(32_769),
                JsonObject(state + ("version" to JsonPrimitive("1"))).toString(),
                JsonObject(state + ("version" to JsonPrimitive(2))).toString(),
                withRecords(listOf(record, record)),
                withRecords(List(11) { record }),
                alteredRecord("tokenHash", JsonPrimitive("invalid digest")),
                alteredRecord("id", JsonPrimitive("invalid id")),
                alteredRecord("pairedAt", JsonPrimitive(-1)),
                alteredRecord("lastUsedAt", JsonPrimitive(-1)),
                alteredRecord("name", JsonPrimitive("手机\u202E")),
                withRecords(listOf(JsonObject(record - "tokenHash"))),
            )
        corruptions.forEach { raw ->
            var durable = raw
            var saves = 0
            val store =
                RemotePairingStore(raw, persist = {
                    durable = it
                    saves++
                })
            assertThat(store.isAuthorized(token)).isFalse()
            assertThat(store.devices.value).isEmpty()
            assertThrows(IllegalStateException::class.java) { store.remember(null, "恢复") }
            assertThrows(IllegalStateException::class.java) { store.remember(token, "已有设备") }
            store.markUsed(token)
            store.remove("unknown")
            assertThat(store.rename(token, "重命名")).isFalse()
            assertThat(store.devices.value).isEmpty()
            assertThat(durable).isEqualTo(raw)
            assertThat(saves).isEqualTo(0)
        }
    }

    @Test
    fun `additive version one fields survive usage rename pairing removal and reload`() {
        var saved = ""
        var now = 0L
        val original = RemotePairingStore(persist = { saved = it }, clock = { now })
        val token = original.remember(null, "手机")
        val state = Json.parseToJsonElement(saved).jsonObject
        val extension = JsonObject(mapOf("nested" to JsonArray(listOf(JsonPrimitive("保留"), JsonPrimitive(42)))))
        val record =
            state
                .getValue("devices")
                .jsonArray
                .single()
                .jsonObject
        val extendedRecord = JsonObject(record + ("futureDeviceMetadata" to extension))
        val extendedState =
            JsonObject(
                state +
                    mapOf(
                        "futureRootMetadata" to extension,
                        "devices" to JsonArray(listOf(extendedRecord)),
                    ),
            )
        val store = RemotePairingStore(extendedState.toString(), persist = { saved = it }, clock = { now })
        assertThat(store.isAuthorized(token)).isTrue()
        assertThat(store.devices.value).isEqualTo(original.devices.value)
        now = 60_000L
        store.markUsed(token)
        assertThat(store.rename(token, "客厅手机")).isTrue()
        val second = store.remember(null, "平板")
        store.remove(requireNotNull(store.findDevice(second)).id)
        val after = Json.parseToJsonElement(saved).jsonObject
        assertThat(after["futureRootMetadata"]).isEqualTo(extension)
        assertThat(
            after
                .getValue("devices")
                .jsonArray
                .single()
                .jsonObject["futureDeviceMetadata"],
        ).isEqualTo(extension)
        val reloaded = RemotePairingStore(saved)
        assertThat(reloaded.isAuthorized(token)).isTrue()
        assertThat(reloaded.isAuthorized(second)).isFalse()
        assertThat(reloaded.findDevice(token)?.name).isEqualTo("客厅手机")
        assertThat(reloaded.findDevice(token)?.lastUsedAt).isEqualTo(60_000L)
    }

    @Test
    fun `preserved extension data cannot grow a persisted state beyond the readable limit`() {
        var saved = ""
        val original = RemotePairingStore(persist = { saved = it })
        val token = original.remember(null, "手机")
        val state = Json.parseToJsonElement(saved).jsonObject
        val envelope = JsonObject(state + ("extension" to JsonPrimitive(""))).toString()
        val extended =
            JsonObject(
                state + ("extension" to JsonPrimitive("x".repeat(32_767 - envelope.length))),
            ).toString()
        var saves = 0
        val store = RemotePairingStore(extended, persist = { saves++ })
        assertThat(store.isAuthorized(token)).isTrue()
        assertThrows(IllegalStateException::class.java) { store.remember(null, "新设备") }
        assertThat(saves).isEqualTo(0)
        assertThat(store.devices.value).isEqualTo(original.devices.value)
        assertThat(store.isAuthorized(token)).isTrue()
    }

    @Test
    fun `failed write retains unknown fields for a later successful mutation`() {
        var saved = ""
        var fail = true
        val original = RemotePairingStore(persist = { saved = it })
        val token = original.remember(null, "手机")
        val state = Json.parseToJsonElement(saved).jsonObject
        val extended = JsonObject(state + ("futureField" to JsonPrimitive("preserve"))).toString()
        val store =
            RemotePairingStore(extended, persist = {
                if (fail) error("disk unavailable")
                saved = it
            })
        assertThrows(IllegalStateException::class.java) { store.rename(token, "失败") }
        assertThat(store.findDevice(token)?.name).isEqualTo("手机")
        fail = false
        assertThat(store.rename(token, "成功")).isTrue()
        assertThat(Json.parseToJsonElement(saved).jsonObject["futureField"]).isEqualTo(JsonPrimitive("preserve"))
    }

    @Test
    fun `unknown removal and malformed credentials do not change state or write storage`() {
        var saves = 0
        val store = RemotePairingStore(persist = { saves++ })
        val token = store.remember(null, "手机")
        store.remove("unknown")
        listOf("", "home", token.uppercase(), " ", "0".repeat(65)).forEach {
            assertThat(store.isAuthorized(it)).isFalse()
        }
        assertThat(saves).isEqualTo(1)
        assertThat(store.isAuthorized(token)).isTrue()
    }

    @Test
    fun `renaming current browser preserves identity pairing time and FIFO position across reloads`() {
        var saved = ""
        val store = RemotePairingStore(persist = { saved = it }, clock = { 42L })
        val first = store.remember(null, "iPhone")
        repeat(9) { store.remember(null, "设备 $it") }
        val before = store.devices.value
        assertThat(store.rename(first, "  客厅 iPhone 16 Pro\n\u202E  ")).isTrue()
        assertThat(store.findDevice(first)).isEqualTo(before.first().copy(name = "客厅 iPhone 16 Pro"))
        assertThat(store.devices.value.drop(1)).isEqualTo(before.drop(1))
        val reloaded = RemotePairingStore(saved)
        assertThat(reloaded.findDevice(first)).isEqualTo(store.findDevice(first))
        store.remember(null, "新设备")
        assertThat(store.findDevice(first)).isNull()
        assertThat(store.isAuthorized(first)).isFalse()
    }

    @Test
    fun `invalid credential or name cannot rename any device and failed persistence retains metadata`() {
        var fail = false
        var saves = 0
        val store =
            RemotePairingStore(persist = {
                if (fail) error("disk unavailable")
                saves++
            })
        val token = store.remember(null, "iPad")
        val before = store.devices.value
        assertThat(store.findDevice("unknown")).isNull()
        assertThat(store.rename("unknown", "改名")).isFalse()
        listOf("", " \n\u202E", "A".repeat(65)).forEach {
            assertThat(store.rename(token, it)).isFalse()
        }
        assertThat(saves).isEqualTo(1)
        assertThat(store.devices.value).isEqualTo(before)
        fail = true
        assertThrows(IllegalStateException::class.java) { store.rename(token, "卧室平板") }
        assertThat(store.devices.value).isEqualTo(before)
        assertThat(store.findDevice(token)).isEqualTo(before.single())
        assertThat(store.isAuthorized(token)).isTrue()
        fail = false
        store.remove(before.single().id)
        assertThat(store.rename(token, "撤销后不能改名")).isFalse()
        assertThat(store.findDevice(token)).isNull()
    }

    @Test
    fun `version one records missing use time keep credentials and fill time on first use`() {
        var saved = ""
        val original = RemotePairingStore(persist = { saved = it }, clock = { 42L })
        val token = original.remember(null, "旧手机")
        val state = Json.parseToJsonElement(saved).jsonObject
        val oldRecords = state.getValue("devices").jsonArray.map { JsonObject(it.jsonObject - "lastUsedAt") }
        val oldState = JsonObject(state + ("devices" to JsonArray(oldRecords))).toString()
        val migrated = RemotePairingStore(oldState, persist = { saved = it }, clock = { 100L })
        assertThat(migrated.isAuthorized(token)).isTrue()
        assertThat(migrated.findDevice(token)?.lastUsedAt).isNull()
        assertThat(migrated.findDevice(token)?.pairedAt).isEqualTo(42L)
        migrated.markUsed(token)
        assertThat(migrated.findDevice(token)?.lastUsedAt).isEqualTo(100L)
        val reloaded = RemotePairingStore(saved)
        assertThat(reloaded.isAuthorized(token)).isTrue()
        assertThat(reloaded.devices.value).isEqualTo(migrated.devices.value)
    }

    @Test
    fun `frequent status uses persist once per minute per device and reload last use`() {
        var now = 1_000L
        var saves = 0
        var saved = ""
        val store =
            RemotePairingStore(persist = {
                saved = it
                saves++
            }, clock = { now })
        val first = store.remember(null, "手机")
        val second = store.remember(null, "平板")
        repeat(120) {
            store.markUsed(first)
            now += 500L
        }
        assertThat(saves).isEqualTo(2)
        assertThat(store.findDevice(first)?.lastUsedAt).isEqualTo(1_000L)
        store.markUsed(first)
        store.markUsed(first)
        store.markUsed(second)
        assertThat(saves).isEqualTo(4)
        assertThat(store.devices.value.map { it.lastUsedAt }).containsExactly(61_000L, 61_000L)
        val reloaded = RemotePairingStore(saved, persist = { saves++ }, clock = { now })
        reloaded.markUsed(first)
        assertThat(saves).isEqualTo(4)
        assertThat(reloaded.devices.value).isEqualTo(store.devices.value)
        now += 60_000L
        reloaded.markUsed(first)
        assertThat(reloaded.findDevice(first)?.lastUsedAt).isEqualTo(121_000L)
        assertThat(saves).isEqualTo(5)
    }

    @Test
    fun `usage keeps FIFO order original pairing time and monotonic display during wall clock rollback`() {
        var now = 100_000L
        val store = RemotePairingStore(clock = { now })
        val first = store.remember(null, "最早设备")
        repeat(9) { store.remember(null, "设备 $it") }
        val before = store.devices.value
        now = 160_000L
        store.markUsed(first)
        assertThat(store.devices.value.map { it.id }).containsExactlyElementsIn(before.map { it.id }).inOrder()
        assertThat(store.findDevice(first)?.pairedAt).isEqualTo(100_000L)
        assertThat(store.findDevice(first)?.lastUsedAt).isEqualTo(160_000L)
        now = 1L
        store.markUsed(first)
        assertThat(store.findDevice(first)?.lastUsedAt).isEqualTo(160_000L)
        assertThat(store.isAuthorized(first)).isTrue()
        now = 220_000L
        store.markUsed(first)
        assertThat(store.findDevice(first)?.lastUsedAt).isEqualTo(220_000L)
        store.remember(null, "新设备")
        assertThat(store.isAuthorized(first)).isFalse()
        assertThat(
            store.devices.value
                .map { it.id }
                .take(9),
        ).containsExactlyElementsIn(before.drop(1).map { it.id }).inOrder()
    }

    @Test
    fun `failed use bookkeeping is throttled preserves durable metadata and never breaks authorization`() {
        var now = 0L
        var fail = false
        var attempts = 0
        var saved = ""
        val store =
            RemotePairingStore(persist = {
                attempts++
                if (fail) error("disk unavailable")
                saved = it
            }, clock = { now })
        val token = store.remember(null, "手机")
        val before = store.devices.value
        val durableBefore = saved
        now = 60_000L
        fail = true
        store.markUsed(token)
        repeat(120) { store.markUsed(token) }
        assertThat(attempts).isEqualTo(2)
        assertThat(store.devices.value).isEqualTo(before)
        assertThat(saved).isEqualTo(durableBefore)
        assertThat(store.isAuthorized(token)).isTrue()
        fail = false
        now = 120_000L
        store.markUsed(token)
        assertThat(attempts).isEqualTo(3)
        assertThat(store.findDevice(token)?.lastUsedAt).isEqualTo(120_000L)
        assertThat(RemotePairingStore(saved).findDevice(token)?.lastUsedAt).isEqualTo(120_000L)
    }

    @Test
    fun `unknown malformed and revoked tokens cannot record usage or write storage`() {
        var now = 0L
        var saves = 0
        val store = RemotePairingStore(persist = { saves++ }, clock = { now })
        val token = store.remember(null, "手机")
        now = 60_000L
        listOf("unknown", "", "0".repeat(64), token.uppercase()).forEach(store::markUsed)
        assertThat(saves).isEqualTo(1)
        assertThat(store.findDevice(token)?.lastUsedAt).isEqualTo(0L)
        store.remove(
            store.devices.value
                .single()
                .id,
        )
        store.markUsed(token)
        assertThat(saves).isEqualTo(2)
        assertThat(store.devices.value).isEmpty()
    }

    @Test
    fun `concurrent pairing mutations keep ten consistent persisted authorizations`() {
        var saved = ""
        val store = RemotePairingStore(persist = { saved = it })
        val executor = Executors.newFixedThreadPool(4)
        try {
            val tokens =
                executor
                    .invokeAll(
                        (1..20).map { Callable { store.remember(null, "设备 $it") } },
                    ).map { it.get() }
            assertThat(tokens.distinct()).hasSize(20)
            assertThat(store.devices.value).hasSize(10)
            assertThat(tokens.count(store::isAuthorized)).isEqualTo(10)
            val reloaded = RemotePairingStore(saved)
            assertThat(reloaded.devices.value).isEqualTo(store.devices.value)
            tokens.forEach { assertThat(reloaded.isAuthorized(it)).isEqualTo(store.isAuthorized(it)) }
        } finally {
            executor.shutdownNow()
        }
    }
}
