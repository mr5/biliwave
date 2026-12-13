package dev.frost819.newbv.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.data.datastore.AuthData
import dev.frost819.newbv.data.db.dao.saveAccount
import dev.frost819.newbv.data.db.entity.SearchHistoryEntity
import dev.frost819.newbv.data.db.entity.UserEntity
import dev.frost819.newbv.data.di.DatabaseModule
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

/** 验证生产 Room 构建入口保留磁盘账号、凭证与搜索历史，并拒绝破坏不支持的未来格式。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppDatabasePersistenceTest {
    private lateinit var context: Context
    private var database: AppDatabase? = null

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
    }

    @After
    fun teardown() {
        database?.close()
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
    }

    @Test
    fun productionDatabase_preservesAccountsAndSearchHistoryAcrossReopen() =
        runBlocking {
            val opened = openProductionDatabase()
            val auth = """{"sessdata":"test-session","bili_jct":"test-csrf","access_token":"test-token"}"""
            opened.userDao().insert(
                UserEntity(id = 7, uid = 12345L, username = "保留账户", avatar = "avatar", auth = auth, lock = "1234"),
                UserEntity(id = 8, uid = 67890L, username = "第二账户", avatar = "other-avatar", auth = "other-auth"),
            )
            opened.searchHistoryDao().insert(
                SearchHistoryEntity(id = 11, keyword = "旧搜索", searchDate = Date(1000)),
                SearchHistoryEntity(id = 12, keyword = "中文电视", searchDate = Date(2000)),
            )
            reopenProductionDatabase()

            val restored = checkNotNull(database)
            assertThat(restored.userDao().getAll()).containsExactly(
                UserEntity(id = 7, uid = 12345L, username = "保留账户", avatar = "avatar", auth = auth, lock = "1234"),
                UserEntity(id = 8, uid = 67890L, username = "第二账户", avatar = "other-avatar", auth = "other-auth"),
            )
            assertThat(restored.searchHistoryDao().getHistories(10))
                .containsExactly(
                    SearchHistoryEntity(id = 12, keyword = "中文电视", searchDate = Date(2000)),
                    SearchHistoryEntity(id = 11, keyword = "旧搜索", searchDate = Date(1000)),
                ).inOrder()
            restored.userDao().insert(UserEntity(uid = 99999L, username = "新账户", avatar = "", auth = "new-auth"))
            restored.searchHistoryDao().insert(SearchHistoryEntity(keyword = "新搜索", searchDate = Date(3000)))
            assertThat(checkNotNull(restored.userDao().findUserByUid(99999L)).id).isGreaterThan(8)
            assertThat(checkNotNull(restored.searchHistoryDao().findHistory("新搜索")).id).isGreaterThan(12)
        }

    @Test
    fun committedVersion4Baseline_opensWithCurrentProductionBuilderAndPreservesData() =
        runBlocking {
            val resource = "dev.frost819.newbv.data.db.AppDatabase/4.json"
            val schema =
                checkNotNull(javaClass.classLoader?.getResourceAsStream(resource)).use {
                    JSONObject(it.bufferedReader().readText()).getJSONObject("database")
                }
            val session = AuthData(12345L, "", "", "test", "test-only", Long.MAX_VALUE)
            val auth = session.toJson()
            val unknownExpiry = session.copy(uid = 45678L, tokenExpiredDate = 0L)
            openRawDatabase().use { raw ->
                val entities = schema.getJSONArray("entities")
                for (index in 0 until entities.length()) {
                    val entity = entities.getJSONObject(index)
                    raw.execSQL(
                        entity.getString("createSql").replace("${'$'}{TABLE_NAME}", entity.getString("tableName")),
                    )
                }
                val setupQueries = schema.getJSONArray("setupQueries")
                for (index in 0 until setupQueries.length()) raw.execSQL(setupQueries.getString(index))
                raw.version = schema.getInt("version")
                raw.execSQL(
                    "INSERT INTO user (id, uid, username, avatar, auth, lock) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(21, 12345L, "基线账户", "", auth, "5678"),
                )
                raw.execSQL(
                    "INSERT INTO user (id, uid, username, avatar, auth, lock) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(22, 12345L, "", "avatar", "{}", ""),
                )
                val insert = "INSERT INTO user (id, uid, username, avatar, auth, lock) VALUES (?, ?, '', '', ?, '')"
                val expired = session.copy(tokenExpiredDate = 1000L)
                raw.execSQL(insert, arrayOf<Any>(23, session.uid, expired.toJson()))
                raw.execSQL(insert, arrayOf<Any>(24, unknownExpiry.uid, unknownExpiry.toJson()))
                raw.execSQL(insert, arrayOf<Any>(25, unknownExpiry.uid, expired.copy(uid = unknownExpiry.uid).toJson()))
                raw.execSQL(
                    "INSERT INTO search_history (id, keyword, search_date) VALUES (?, ?, ?)",
                    arrayOf<Any>(32, "基线中文搜索", 1600000000000L),
                )
                raw.execSQL(
                    "INSERT INTO search_history (id, keyword, search_date) VALUES (?, ?, ?)",
                    arrayOf<Any>(33, "独立记录", 1500000000000L),
                )
                raw.execSQL(
                    "INSERT INTO search_history (id, keyword, search_date) VALUES (?, ?, ?)",
                    arrayOf<Any>(31, "基线中文搜索", 1700000000123L),
                )
            }

            val upgradedApp = openProductionDatabase()
            assertThat(upgradedApp.userDao().findUserByUid(12345L)).isEqualTo(
                UserEntity(id = 21, uid = 12345L, username = "基线账户", avatar = "avatar", auth = auth, lock = "5678"),
            )
            assertThat(upgradedApp.searchHistoryDao().findHistory("基线中文搜索")).isEqualTo(
                SearchHistoryEntity(id = 31, keyword = "基线中文搜索", searchDate = Date(1700000000123L)),
            )
            reopenProductionDatabase()
            assertThat(checkNotNull(database).userDao().findUserByUid(12345L)?.auth).isEqualTo(auth)
            val reopened = checkNotNull(database)
            assertThat(reopened.userDao().getAll()).hasSize(2)
            val undated = reopened.userDao().findUserByUid(unknownExpiry.uid)
            assertThat(undated?.auth).isEqualTo(unknownExpiry.toJson())
            assertThat(reopened.searchHistoryDao().getAll()).hasSize(2)
            reopened.userDao().insert(UserEntity(uid = 2L, username = "", avatar = "", auth = ""))
            val inserted = reopened.userDao().findUserByUid(2L)
            assertThat(inserted?.id).isGreaterThan(25)
            reopened.searchHistoryDao().record("新搜索")
            val history = reopened.searchHistoryDao().findHistory("新搜索")
            assertThat(history?.id).isGreaterThan(33)
        }

    @Test
    fun concurrentWritesKeepOneRowPerBusinessKeyAndTwentyRecentSearches() =
        runBlocking {
            val db = openProductionDatabase()
            val accounts = db.userDao()
            val history = db.searchHistoryDao()
            val user = UserEntity(uid = 33, username = "资料", avatar = "", auth = "", lock = "旧值")
            repeat(24) { history.record("搜索$it") }
            coroutineScope {
                repeat(10) { index ->
                    launch { history.record("重复") }
                    launch { accounts.saveAccount(user.copy(auth = "sample-$index")) }
                }
            }
            val saved = accounts.getAll().single()
            assertThat(saved.username).isEqualTo(user.username)
            assertThat(saved.lock).isEqualTo(user.lock)
            val keywords = history.getHistories(30).map { it.keyword }
            assertThat(keywords).containsExactlyElementsIn(listOf("重复") + (23 downTo 5).map { "搜索$it" }).inOrder()
            history.deleteKeyword("重复")
            assertThat(history.findHistory("重复")).isNull()
        }

    @Test
    fun unsupportedFutureVersion_isRejectedWithoutDeletingItsPayload() {
        // A newer app may have written a format this build cannot safely read or downgrade.
        openRawDatabase().use { raw ->
            raw.execSQL("CREATE TABLE unsupported_payload (value TEXT NOT NULL)")
            raw.execSQL("INSERT INTO unsupported_payload (value) VALUES (?)", arrayOf("preserve-existing-data"))
            raw.version = 99
        }
        val failure = runCatching { openProductionDatabase().openHelper.writableDatabase }.exceptionOrNull()
        assertThat(failure).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure).hasMessageThat().contains("99 to 5")
        database?.close()
        database = null

        openRawDatabase().use { raw ->
            assertThat(raw.version).isEqualTo(99)
            raw.rawQuery("SELECT value FROM unsupported_payload", null).use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("preserve-existing-data")
                assertThat(cursor.moveToNext()).isFalse()
            }
        }
    }

    private fun openProductionDatabase(): AppDatabase =
        DatabaseModule.provideAppDatabase(context).also { database = it }

    private fun reopenProductionDatabase() {
        database?.close()
        database = null
        openProductionDatabase()
    }

    private fun openRawDatabase(): SQLiteDatabase {
        val path = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        checkNotNull(path.parentFile).mkdirs()
        return SQLiteDatabase.openOrCreateDatabase(path, null)
    }
}
