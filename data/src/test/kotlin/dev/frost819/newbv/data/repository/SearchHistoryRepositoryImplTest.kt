package dev.frost819.newbv.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.resetPrefsAfterWrites
import dev.frost819.newbv.data.db.dao.SearchHistoryDao
import dev.frost819.newbv.data.db.entity.SearchHistoryEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * [SearchHistoryRepositoryImpl] 的单元测试。
 *
 * 使用 MockK 模拟 [SearchHistoryDao]，验证搜索历史的增删查逻辑，
 * 包括无痕模式（incognitoMode）下不记录历史的行为。
 */
class SearchHistoryRepositoryImplTest {
    private lateinit var repository: SearchHistoryRepositoryImpl
    private lateinit var searchHistoryDao: SearchHistoryDao
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var tempDir: File
    private val storeJob = SupervisorJob()

    @BeforeEach
    fun setUp() {
        tempDir =
            kotlin.io.path
                .createTempDirectory(prefix = "repo_test")
                .toFile()
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + storeJob),
                produceFile = { File(tempDir, "Test.preferences_pb") },
            )
        resetPrefsAfterWrites()
        Prefs.init(dataStore)

        searchHistoryDao = mockk(relaxed = true)
        repository = SearchHistoryRepositoryImpl(searchHistoryDao)
    }

    @AfterEach
    fun tearDown() =
        runBlocking<Unit> {
            try {
                resetPrefsAfterWrites()
            } finally {
                storeJob.cancelAndJoin()
                tempDir.deleteRecursively()
            }
        }

    // ===== getHistories =====

    @Test
    fun `getHistories delegates to dao with count`() =
        runTest {
            val histories =
                listOf(
                    SearchHistoryEntity(id = 1, keyword = "test1"),
                    SearchHistoryEntity(id = 2, keyword = "test2"),
                )
            coEvery { searchHistoryDao.getHistories(10) } returns histories

            val result = repository.getHistories(10)

            assertThat(result).hasSize(2)
            assertThat(result[0].keyword).isEqualTo("test1")
            assertThat(result[1].keyword).isEqualTo("test2")
        }

    @Test
    fun `getHistories returns empty list when dao returns empty`() =
        runTest {
            coEvery { searchHistoryDao.getHistories(5) } returns emptyList()

            val result = repository.getHistories(5)

            assertThat(result).isEmpty()
        }

    @Test
    fun `getHistories with zero count returns empty list`() =
        runTest {
            coEvery { searchHistoryDao.getHistories(0) } returns emptyList()

            val result = repository.getHistories(0)

            assertThat(result).isEmpty()
        }

    @Test
    fun `only records nonblank keywords outside incognito mode`() =
        runTest {
            repository.addHistory("new keyword")
            repository.addHistory(" ")
            Prefs.incognitoMode = true
            repository.addHistory("private")
            coVerify(exactly = 1) { searchHistoryDao.record("new keyword") }
            coVerify(exactly = 1) { searchHistoryDao.record(any()) }
        }

    @Test
    fun `deleteHistory deletes by keyword`() =
        runTest {
            repository.deleteHistory("test")
            coVerify(exactly = 1) { searchHistoryDao.deleteKeyword("test") }
        }

    // ===== clearAll =====

    @Test
    fun `clearAll delegates to dao`() =
        runTest {
            repository.clearAll()

            coVerify(exactly = 1) { searchHistoryDao.deleteAll() }
        }
}
