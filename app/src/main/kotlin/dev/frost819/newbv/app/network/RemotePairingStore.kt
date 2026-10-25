package dev.frost819.newbv.app.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
 * 损坏或不受支持的 [initialState] 整体视为空，下一次成功配对可覆盖恢复。
 * [clock] 为展示用的墙上时钟，记录配对与使用时间，不参与授权有效性判断。
 */
class RemotePairingStore(
    initialState: String? = null,
    private val persist: (String) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val random = SecureRandom()
    private var records = load(initialState)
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
        // A failed disk write must not leave the UI or authorization ahead of durable state.
        persist(Json.encodeToString(PairingState(version = FORMAT_VERSION, devices = next)))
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

        fun load(raw: String?): List<PairingRecord> {
            if (raw.isNullOrBlank() || raw.length > MAX_STATE_LENGTH) return emptyList()
            return try {
                val state = Json.decodeFromString<PairingState>(raw)
                require(state.version == FORMAT_VERSION)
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
                state.devices
            } catch (_: IllegalArgumentException) {
                emptyList()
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
