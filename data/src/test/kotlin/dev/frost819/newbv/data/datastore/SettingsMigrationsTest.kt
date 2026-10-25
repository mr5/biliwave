package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
import org.junit.jupiter.api.assertThrows
import java.io.File
import java.io.IOException

class SettingsMigrationsTest {
    private lateinit var directory: File
    private lateinit var job: kotlinx.coroutines.CompletableJob
    private lateinit var store: DataStore<Preferences>
    private val file get() = File(directory, "settings.preferences_pb")

    @BeforeEach
    fun setUp() {
        directory =
            kotlin.io.path
                .createTempDirectory("settings-migration")
                .toFile()
        openStore()
        resetPrefsAfterWrites()
    }

    private fun openStore() {
        job = SupervisorJob()
        store =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job),
                produceFile = { file },
            )
    }

    @AfterEach
    fun tearDown() =
        runBlocking<Unit> {
            resetPrefsAfterWrites()
            job.cancelAndJoin()
            directory.deleteRecursively()
        }

    @Test
    fun `legacy upgrade preserves credentials styles and unknown keys across disk reopen`() =
        runBlocking {
            val unknown = stringPreferencesKey("future_display_option")
            store.edit {
                it[PrefKeys.uid] = 123L
                it[PrefKeys.sessData] = "test-session"
                it[PrefKeys.defaultDanmakuTypes] = ""
                it[PrefKeys.defaultDanmakuScale] = 1.63f
                it[unknown] = "retain"
            }
            val migrated = SettingsMigrations.migrate(store)
            assertThat(migrated[PrefKeys.storageVersion]).isEqualTo(1)
            assertThat(migrated[PrefKeys.defaultDanmakuEnabled]).isFalse()
            assertThat(migrated[PrefKeys.defaultDanmakuTypes]).isEqualTo("0,1,2,3")
            job.cancelAndJoin()
            openStore()
            val reopened = SettingsMigrations.migrate(store)
            assertThat(reopened).isEqualTo(migrated)
            assertThat(reopened[PrefKeys.uid]).isEqualTo(123L)
            assertThat(reopened[PrefKeys.sessData]).isEqualTo("test-session")
            assertThat(reopened[PrefKeys.defaultDanmakuScale]).isEqualTo(1.63f)
            assertThat(reopened[unknown]).isEqualTo("retain")
        }

    @Test
    fun `unversioned explicit master and empty filters stay unchanged and migration is idempotent`() =
        runBlocking {
            store.edit {
                it[PrefKeys.defaultDanmakuEnabled] = true
                it[PrefKeys.defaultDanmakuTypes] = ""
            }
            val first = SettingsMigrations.migrate(store)
            val bytes = file.readBytes()
            assertThat(SettingsMigrations.migrate(store)).isEqualTo(first)
            assertThat(file.readBytes()).isEqualTo(bytes)
            assertThat(first[PrefKeys.defaultDanmakuEnabled]).isTrue()
            assertThat(first[PrefKeys.defaultDanmakuTypes]).isEmpty()
        }

    @Test
    fun `current released settings gain only a version marker without changing any existing value`() =
        runBlocking {
            store.edit {
                it[PrefKeys.uid] = 123L
                it[PrefKeys.sessData] = "test-session"
                it[PrefKeys.accessToken] = "test-access"
                it[PrefKeys.defaultDanmakuEnabled] = false
                it[PrefKeys.defaultDanmakuTypes] = "1,3"
                it[PrefKeys.defaultQuality] = 80
                it[PrefKeys.defaultVideoCodec] = 7
                it[PrefKeys.density] = 2.15f
                it[PrefKeys.themeMode] = 0
                it[PrefKeys.navigationStyle] = 1
                it[PrefKeys.reduceMotion] = true
                it[stringPreferencesKey("unknown_setting")] = "keep"
            }
            val before = store.data.first()
            val after = SettingsMigrations.migrate(store)
            assertThat(after.asMap().filterKeys { it != PrefKeys.storageVersion }).isEqualTo(before.asMap())
            assertThat(after[PrefKeys.storageVersion]).isEqualTo(SettingsMigrations.CURRENT_VERSION)
            job.cancelAndJoin()
            openStore()
            assertThat(SettingsMigrations.migrate(store)).isEqualTo(after)
        }

    @Test
    fun `new installations start with current format and original defaults`() =
        runBlocking {
            val migrated = SettingsMigrations.migrate(store)
            assertThat(migrated[PrefKeys.storageVersion]).isEqualTo(SettingsMigrations.CURRENT_VERSION)
            assertThat(migrated[PrefKeys.defaultDanmakuEnabled]).isTrue()
            assertThat(migrated[PrefKeys.defaultDanmakuTypes]).isEqualTo("0,1,2,3")
        }

    @Test
    fun `future settings format is rejected without modifying file`() =
        runBlocking {
            store.edit {
                it[PrefKeys.storageVersion] = SettingsMigrations.CURRENT_VERSION + 1
                it[PrefKeys.sessData] = "test-new-format-session"
            }
            val bytes = file.readBytes()
            assertThrows<IllegalStateException> { SettingsMigrations.migrate(store) }
            assertThat(file.readBytes()).isEqualTo(bytes)
            assertThat(store.data.first()[PrefKeys.sessData]).isEqualTo("test-new-format-session")
        }

    @Test
    fun `failed startup migration leaves original data and allows initialization retry`() =
        runBlocking {
            store.edit {
                it[PrefKeys.buvid] = "test-buvid"
                it[PrefKeys.buvid3] = "test-buvid3"
                it[PrefKeys.defaultDanmakuTypes] = "1,3"
            }
            val bytes = file.readBytes()
            val failing =
                object : DataStore<Preferences> {
                    override val data = store.data

                    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                        throw IOException("Test disk write failure")
                }
            assertThrows<IOException> { Prefs.init(failing) }
            assertThat(file.readBytes()).isEqualTo(bytes)
            assertThat(store.data.first()[PrefKeys.storageVersion]).isNull()
            Prefs.init(store)
            assertThat(Prefs.defaultDanmakuTypes).containsExactly(DanmakuType.Top, DanmakuType.Bottom).inOrder()
            assertThat(store.data.first()[PrefKeys.storageVersion]).isEqualTo(SettingsMigrations.CURRENT_VERSION)
        }
}
