package dev.frost819.newbv.app.testutil

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.UUID

/**
 * UI 测试专用的真实 DataStore；保留调用前的 Prefs 初始化状态与内存，不写用户存储。
 *
 * 反射只用于还原 data 模块的私有全局引用，不修改生产 API。关闭前等待本测试产生的
 * Prefs 写入完成，然后取消并等待临时 DataStore 作用域退出，最后删除测试包缓存文件。
 */
class IsolatedPrefsFixture : AutoCloseable {
    private val storeField = prefsField("dataStoreRef")
    private val initializedField = prefsField("initialized")
    private val originalStore = storeField.get(Prefs)
    private val originalInitialized = initializedField.getBoolean(Prefs)
    private val originalCache = snapshotCache()
    private val prefsJob = (prefsField("scope").get(Prefs) as CoroutineScope).coroutineContext[Job]!!
    private val previousJobs = prefsJob.children.toSet()
    private val directory =
        File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "prefs-ui-${UUID.randomUUID()}")
            .apply { check(mkdirs() || isDirectory) { "无法创建独立测试目录：$absolutePath" } }
    private val storeJob = SupervisorJob()
    private val dataStore =
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + storeJob),
            produceFile = { File(directory, "isolated.preferences_pb") },
        )
    private var closed = false

    init {
        Prefs.resetForTesting()
        Prefs.init(dataStore)
    }

    /** 等待并检查真实磁盘快照，避免只验证 Prefs 的同步内存缓存。 */
    fun <T> assertStored(
        key: Preferences.Key<T>,
        expected: T,
    ) {
        val stored =
            runBlocking {
                withTimeout(5_000) { dataStore.data.first { it[key] == expected }[key] }
            }
        assertThat(stored).isEqualTo(expected)
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            runBlocking {
                withTimeout(10_000) {
                    prefsJob.children
                        .filter { it !in previousJobs }
                        .toList()
                        .forEach { it.join() }
                }
            }
        } finally {
            Prefs.resetForTesting()
            storeField.set(Prefs, originalStore)
            initializedField.setBoolean(Prefs, originalInitialized)
            originalCache.forEach { (flow, value) -> flow.value = value }
            runBlocking { storeJob.cancelAndJoin() }
            check(directory.deleteRecursively())
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun snapshotCache(): Map<MutableStateFlow<Any?>, Any?> {
        val delegates = prefsField("delegateMap").get(Prefs) as Map<Preferences.Key<*>, *>
        return delegates.keys
            .mapNotNull { key -> Prefs.flowOf(key as Preferences.Key<Any>) }
            .associateWith { it.value }
    }

    private fun prefsField(name: String) = Prefs::class.java.getDeclaredField(name).apply { isAccessible = true }
}
