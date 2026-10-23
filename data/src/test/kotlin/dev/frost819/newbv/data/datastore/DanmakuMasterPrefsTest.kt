package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/** Real disk migration must distinguish a legacy master from new, independently empty filters. */
class DanmakuMasterPrefsTest {
    private lateinit var directory: File
    private lateinit var store: DataStore<Preferences>
    private val storeJob = SupervisorJob()

    @BeforeEach
    fun setUp() {
        directory =
            kotlin.io.path
                .createTempDirectory("danmaku-master")
                .toFile()
        store =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + storeJob),
                produceFile = { File(directory, "danmaku.preferences_pb") },
            )
        resetPrefsAfterWrites()
    }

    @AfterEach
    fun tearDown() =
        runBlocking<Unit> {
            try {
                resetPrefsAfterWrites()
            } finally {
                storeJob.cancelAndJoin()
                directory.deleteRecursively()
            }
        }

    private fun initialize(values: MutablePreferences.() -> Unit = {}) =
        runBlocking {
            store.edit {
                it[PrefKeys.buvid] = "danmaku-test-buvid"
                it[PrefKeys.buvid3] = "danmaku-test-buvid3"
                values.invoke(it)
            }
            Prefs.init(store)
        }

    @Test
    fun `fresh installation is enabled with all original types`() {
        initialize()
        assertThat(Prefs.defaultDanmakuEnabled).isTrue()
        assertThat(Prefs.defaultDanmakuTypes).containsExactlyElementsIn(DanmakuType.entries)
    }

    @Test
    fun `legacy disabled master migrates atomically without overwriting styles`() =
        runBlocking {
            initialize {
                this[PrefKeys.defaultDanmakuTypes] = ""
                this[PrefKeys.defaultDanmakuScale] = 1.63f
                this[PrefKeys.defaultDanmakuOpacity] = 0.4f
                this[PrefKeys.defaultDanmakuBold] = true
            }
            val disk = store.data.first()
            assertThat(disk[PrefKeys.defaultDanmakuEnabled]).isFalse()
            assertThat(disk[PrefKeys.defaultDanmakuTypes]).isNotEmpty()
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.defaultDanmakuEnabled).isFalse()
            assertThat(Prefs.defaultDanmakuTypes).containsExactlyElementsIn(DanmakuType.entries)
            assertThat(Prefs.defaultDanmakuScale).isEqualTo(1.63f)
            assertThat(Prefs.defaultDanmakuOpacity).isEqualTo(0.4f)
            assertThat(Prefs.defaultDanmakuBold).isTrue()
        }

    @Test
    fun `legacy specific filters survive master off on and real restart`() =
        runBlocking {
            initialize { this[PrefKeys.defaultDanmakuTypes] = "1,3" }
            assertThat(Prefs.defaultDanmakuEnabled).isTrue()
            assertThat(Prefs.defaultDanmakuTypes).containsExactly(DanmakuType.Top, DanmakuType.Bottom).inOrder()
            Prefs.defaultDanmakuEnabled = false
            awaitDanmakuMasterStored(store, false)
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.defaultDanmakuEnabled).isFalse()
            assertThat(Prefs.defaultDanmakuTypes).containsExactly(DanmakuType.Top, DanmakuType.Bottom).inOrder()
            Prefs.defaultDanmakuEnabled = true
            awaitDanmakuMasterStored(store, true)
            assertThat(Prefs.defaultDanmakuTypes).containsExactly(DanmakuType.Top, DanmakuType.Bottom).inOrder()
        }

    @Test
    fun `same store restart retains acknowledged master writes across repeated off on cycles`() =
        runBlocking<Unit> {
            initialize {
                this[PrefKeys.defaultDanmakuEnabled] = true
                this[PrefKeys.defaultDanmakuTypes] = "1,3"
            }
            repeat(16) {
                Prefs.defaultDanmakuEnabled = false
                awaitDanmakuMasterStored(store, false)
                resetPrefsAfterWrites()
                Prefs.init(store)
                assertThat(Prefs.defaultDanmakuEnabled).isFalse()
                assertThat(Prefs.defaultDanmakuTypes).containsExactly(DanmakuType.Top, DanmakuType.Bottom).inOrder()
                Prefs.defaultDanmakuEnabled = true
                awaitDanmakuMasterStored(store, true)
                awaitPrefsWrites()
                assertThat(store.data.first()[PrefKeys.defaultDanmakuEnabled]).isTrue()
            }
        }

    @Test
    fun `new explicit master with empty filters never runs legacy recovery`() {
        initialize {
            this[PrefKeys.defaultDanmakuEnabled] = true
            this[PrefKeys.defaultDanmakuTypes] = ""
        }
        assertThat(Prefs.defaultDanmakuEnabled).isTrue()
        assertThat(Prefs.defaultDanmakuTypes).isEmpty()
        resetPrefsAfterWrites()
        Prefs.init(store)
        assertThat(Prefs.defaultDanmakuTypes).isEmpty()
    }
}
