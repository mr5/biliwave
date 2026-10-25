package dev.frost819.newbv.app.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Collections
import java.util.UUID

/** 可展示的已配对设备；不包含浏览器凭据或凭据摘要。 */
data class RemotePairedDevice(
    val id: String,
    val name: String,
    val pairedAt: Long,
    /** 最近成功使用的墙上时钟毫秒；旧版配对记录尚未使用时为 null。 */
    val lastUsedAt: Long? = null,
)

/**
 * 永久保存最多十台浏览器的配对资格，新增设备按插入顺序淘汰最早的一台。
 *
 * [persist] 必须同步保存并在失败时抛出异常；只有持久化成功后才更新授权与设备列表。
 * 使用时间写入失败由 [markUsed] 忽略，不影响已有授权。
 * 同版本新增字段在读写时保留；缺省字段通过明确的版本迁移入口补全。
 * 损坏或未来版本的 [initialState] 不授权任何浏览器，并禁止写入以保留原始数据供恢复。
 * [clock] 为展示用的墙上时钟，记录配对与使用时间，不参与授权有效性判断。
 */
class RemotePairingStore(
    initialState: String? = null,
    private val persist: (String) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val random = SecureRandom()
    private val loadedState = load(initialState)
    private var records = loadedState.records
    private var persistedDocument = loadedState.document
    private val usageWriteAttempts =
        records
            .mapNotNull { record -> record.lastUsedAt?.let { record.id to it } }
            .toMap()
            .toMutableMap()
    private val mutableDevices = MutableStateFlow(metadata(records))

    /** 当前设备按最早配对到最新配对排序，仅公开显示信息。 */
    val devices: StateFlow<List<RemotePairedDevice>> = mutableDevices.asStateFlow()

    /**
     * 已授权的 [existingToken] 原样复用；否则保存新设备并返回独立随机凭据。
     * [label] 过滤为最多64个可显示字符；持久化失败抛出异常且不会授权新设备。
     * 原始数据损坏或版本较新时抛出 [IllegalStateException]，禁止覆盖尚不可读取的授权。
     */
    fun remember(
        existingToken: String?,
        label: String,
    ): String =
        synchronized(lock) {
            if (existingToken != null && authorized(existingToken)) return@synchronized existingToken
            val token = ByteArray(TOKEN_BYTES).also(random::nextBytes).toHex()
            val now = clock().coerceAtLeast(0L)
            val next =
                (
                    records +
                        PairingRecord(
                            id = UUID.randomUUID().toString(),
                            name = safeName(label),
                            pairedAt = now,
                            tokenHash = hash(token),
                            lastUsedAt = now,
                        )
                ).takeLast(MAX_DEVICES)
            replace(next)
            token
        }

    /** 验证此浏览器仍在配对列表中；不根据时间自动过期。 */
    fun isAuthorized(token: String): Boolean = synchronized(lock) { authorized(token) }

    /**
     * 记录已授权浏览器的使用时间；未知或撤销凭据无效，不改变配对顺序或授权有效期。
     * 每台设备最多每60秒尝试一次同步保存，失败保留原元数据并忽略异常，避免状态轮询反复写盘。
     * 墙上时钟回拨时保留较新的时间，等待时钟追上后再更新；旧记录首次使用时补全未知时间。
     */
    fun markUsed(token: String) {
        synchronized(lock) {
            val record = findRecord(token) ?: return
            val now = clock().coerceAtLeast(0L)
            val previousAttempt = usageWriteAttempts[record.id]
            if (previousAttempt != null && now - previousAttempt < USAGE_WRITE_INTERVAL_MS) return
            if (record.lastUsedAt != null && now <= record.lastUsedAt) return
            usageWriteAttempts[record.id] = now
            try {
                replace(records.map { if (it.id == record.id) it.copy(lastUsedAt = now) else it })
            } catch (_: Exception) {
                // 使用时间只是显示信息；存储暂时失败不能让已配对的遥控器失去授权。
            }
        }
    }

    /** 返回此凭据对应设备的公开显示信息；未知或已撤销凭据返回 null。 */
    fun findDevice(token: String): RemotePairedDevice? =
        synchronized(lock) {
            findRecord(token)?.let { RemotePairedDevice(it.id, it.name, it.pairedAt, it.lastUsedAt) }
        }

    /**
     * 为当前浏览器修改设备显示名，保留配对时间与淘汰顺序。
     * 清理后名称必须为1至64字符；无效名称或凭据返回 false，持久化失败抛出异常。
     */
    fun rename(
        token: String,
        label: String,
    ): Boolean =
        synchronized(lock) {
            val record = findRecord(token) ?: return@synchronized false
            val name = cleanName(label)
            if (name.length !in 1..64) return@synchronized false
            if (name == record.name) return@synchronized true
            replace(records.map { if (it.id == record.id) it.copy(name = name) else it })
            true
        }

    /** 删除指定显示设备并立即撤销授权；持久化失败时保留原状态并抛出异常。 */
    fun remove(id: String) {
        synchronized(lock) {
            val next = records.filterNot { it.id == id }
            if (next.size != records.size) replace(next)
        }
    }

    private fun authorized(token: String): Boolean = findRecord(token) != null

    private fun findRecord(token: String): PairingRecord? {
        if (!HEX_TOKEN.matches(token)) return null
        val digest = hash(token).toByteArray(Charsets.US_ASCII)
        return records.firstOrNull {
            MessageDigest.isEqual(it.tokenHash.toByteArray(Charsets.US_ASCII), digest)
        }
    }

    private fun replace(next: List<PairingRecord>) {
        check(loadedState.writable) { "配对数据版本不受支持或已损坏，已保留原始数据，禁止覆盖" }
        // Merge known fields into their original objects so older apps preserve additive v1 fields.
        val encoded = codec.encodeToJsonElement(PairingState(version = FORMAT_VERSION, devices = next)).jsonObject
        val oldDevices =
            persistedDocument?.get("devices")?.jsonArray.orEmpty().associateBy {
                it.jsonObject
                    .getValue("id")
                    .jsonPrimitive.content
            }
        val devices =
            encoded.getValue("devices").jsonArray.map { device ->
                val fields = device.jsonObject
                val original = oldDevices[fields.getValue("id").jsonPrimitive.content]?.jsonObject.orEmpty()
                JsonObject(original + fields)
            }
        val document = JsonObject(persistedDocument.orEmpty() + encoded + ("devices" to JsonArray(devices)))
        val serialized = document.toString()
        check(serialized.length <= MAX_STATE_LENGTH) { "配对数据超过存储上限，已保留原始数据" }
        // A failed disk write must not leave the UI or authorization ahead of durable state.
        persist(serialized)
        persistedDocument = document
        records = next
        usageWriteAttempts.keys.retainAll(next.map { it.id }.toSet())
        next.forEach { record -> record.lastUsedAt?.let { usageWriteAttempts.putIfAbsent(record.id, it) } }
        mutableDevices.value = metadata(next)
    }

    private companion object {
        const val MAX_DEVICES = 10
        const val USAGE_WRITE_INTERVAL_MS = 60_000L
        const val TOKEN_BYTES = 32
        const val FORMAT_VERSION = 1
        const val MAX_STATE_LENGTH = 32_768
        val HEX_TOKEN = Regex("[0-9a-f]{64}")

        val codec = Json { ignoreUnknownKeys = true }

        fun load(raw: String?): LoadedPairingState {
            if (raw == null) return LoadedPairingState(emptyList(), null, writable = true)
            return try {
                require(raw.length <= MAX_STATE_LENGTH)
                val document = codec.parseToJsonElement(raw).jsonObject
                val state = migrate(document)
                require(state.devices.size <= MAX_DEVICES)
                require(
                    state.devices
                        .map { it.id }
                        .distinct()
                        .size == state.devices.size,
                )
                require(
                    state.devices
                        .map { it.tokenHash }
                        .distinct()
                        .size == state.devices.size,
                )
                state.devices.forEach {
                    require(UUID.fromString(it.id).toString() == it.id)
                    require(it.name.isNotBlank() && safeName(it.name) == it.name)
                    require(it.pairedAt >= 0L)
                    require(it.lastUsedAt == null || it.lastUsedAt >= 0L)
                    require(HEX_TOKEN.matches(it.tokenHash))
                }
                LoadedPairingState(state.devices, document, writable = true)
            } catch (_: IllegalArgumentException) {
                LoadedPairingState(emptyList(), null, writable = false)
            }
        }

        /** v1 的 lastUsedAt 缺省为 null；将来的破坏性格式变更必须在此逐版本迁移。 */
        fun migrate(document: JsonObject): PairingState {
            val version = requireNotNull(document["version"]).jsonPrimitive
            require(!version.isString)
            return when (version.intOrNull) {
                FORMAT_VERSION -> codec.decodeFromJsonElement<PairingState>(document)
                else -> throw IllegalArgumentException("Unsupported pairing state version")
            }
        }

        fun metadata(records: List<PairingRecord>): List<RemotePairedDevice> =
            Collections.unmodifiableList(records.map { RemotePairedDevice(it.id, it.name, it.pairedAt, it.lastUsedAt) })

        fun safeName(label: String): String {
            val clean = cleanName(label)
            val end = if (clean.length > 64 && clean[63].isHighSurrogate() && clean[64].isLowSurrogate()) 63 else 64
            return clean.take(end).trim().ifBlank { "网页设备" }
        }

        fun cleanName(label: String): String =
            label
                .filterNot {
                    Character.isISOControl(it) ||
                        it in '\u202a'..'\u202e' ||
                        it in '\u2066'..'\u2069' ||
                        it == '<' ||
                        it == '>'
                }.trim()

        fun hash(token: String): String =
            MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).toHex()

        fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}

private data class LoadedPairingState(
    val records: List<PairingRecord>,
    val document: JsonObject?,
    val writable: Boolean,
)

@Serializable
private data class PairingState(
    val version: Int,
    val devices: List<PairingRecord>,
)

@Serializable
private data class PairingRecord(
    val id: String,
    val name: String,
    val pairedAt: Long,
    val tokenHash: String,
    val lastUsedAt: Long? = null,
)
