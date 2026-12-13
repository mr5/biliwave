package dev.frost819.newbv.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.user.LevelInfo
import dev.frost819.newbv.biliapi.http.entity.user.MyInfoData
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.ChannelRepository
import dev.frost819.newbv.biliapi.repositories.UserRepository
import dev.frost819.newbv.data.datastore.AuthData
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.db.dao.SearchHistoryDao
import dev.frost819.newbv.data.db.dao.UserDao
import dev.frost819.newbv.data.db.entity.UserEntity
import dev.frost819.newbv.data.repository.SearchHistoryRepositoryImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.io.IOException

/**
 * [AccountRepositoryImpl] 的单元测试。
 *
 * 验证多账户管理、登录态持久化、凭证同步逻辑。
 * 使用 MockK mock [UserDao] 和 [BiliHttpApi]（静态 mock）。
 * Prefs 初始化一次，每个测试前 clear 重置。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AccountRepositoryImplTest {
    private lateinit var userDao: UserDao
    private lateinit var authRepository: AuthRepository
    private lateinit var repository: AccountRepositoryImpl
    private lateinit var userRepository: UserRepository

    companion object {
        private lateinit var testDataStore: DataStore<Preferences>

        @JvmStatic
        @BeforeAll
        fun initPrefs() {
            Prefs.resetForTesting()
            val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
            val file = File.createTempFile("test_account_repo", ".preferences_pb")
            file.deleteOnExit()
            testDataStore =
                PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { file },
                )
            Prefs.init(testDataStore)
        }

        @JvmStatic
        @AfterAll
        fun cleanup() {
            // Leave Prefs initialized to avoid async write exceptions
        }
    }

    @BeforeEach
    fun setUp() {
        runBlocking {
            Prefs.awaitPendingWrites()
            Prefs.clear()
        }

        userDao = mockk(relaxed = true)
        coEvery { userDao.changeAccount(any()) } coAnswers { firstArg<suspend () -> Unit>().invoke() }
        coEvery { userDao.updateProfile(any(), any(), any()) } returns 1
        authRepository = AuthRepository()
        userRepository = mockk(relaxed = true)
        coEvery { userRepository.getUserInfo(any()) } throws IllegalStateException("Banner unavailable")

        mockkObject(BiliHttpApi)
        val myInfoData = mockk<MyInfoData>(relaxed = true)
        every { myInfoData.name } returns "testuser"
        every { myInfoData.face } returns "http://example.com/avatar.png"
        every { myInfoData.coins } returns 1828f
        every { myInfoData.following } returns 130
        every { myInfoData.follower } returns 1
        every { myInfoData.vip.status } returns 1
        every { myInfoData.vip.label.text } returns "大会员"
        every { myInfoData.levelExp } returns
            LevelInfo(
                currentLevel = 6,
                currentMin = 50,
                currentExp = 100,
                nextExp = 200,
            )
        val mockResponse =
            BiliResponse<MyInfoData>(
                code = 0,
                message = "ok",
                data = myInfoData,
            )
        coEvery { BiliHttpApi.getUserSelfInfo() } returns mockResponse

        repository = AccountRepositoryImpl(userDao, authRepository, ChannelRepository(), userRepository)
    }

    @AfterEach
    fun tearDown() {
        io.mockk.unmockkAll()
    }

    @Test
    fun `getAllUsers delegates to userDao`() =
        runTest {
            val users =
                listOf(
                    UserEntity(uid = 1L, username = "user1", avatar = "", auth = "{}"),
                    UserEntity(uid = 2L, username = "user2", avatar = "", auth = "{}"),
                )
            coEvery { userDao.getAll() } returns users

            val result = repository.getAllUsers()

            assertThat(result).hasSize(2)
            assertThat(result[0].username).isEqualTo("user1")
        }

    @Test
    fun `findUserByUid delegates to userDao`() =
        runTest {
            val user = UserEntity(uid = 100L, username = "test", avatar = "url", auth = "{}")
            coEvery { userDao.findUserByUid(100L) } returns user

            val result = repository.findUserByUid(100L)

            assertThat(result?.username).isEqualTo("test")
        }

    @Test
    fun `findUserByUid returns null when not found`() =
        runTest {
            coEvery { userDao.findUserByUid(any()) } returns null

            val result = repository.findUserByUid(999L)

            assertThat(result).isNull()
        }

    @Test
    fun `upsertUser updates auth when user exists`() =
        runTest {
            val existing = UserEntity(id = 1, uid = 100L, username = "old", avatar = "old_url", auth = "{}")
            val updated = UserEntity(id = null, uid = 100L, username = "", avatar = "", auth = "new_auth")
            coEvery { userDao.findUserByUid(100L) } returns existing

            repository.upsertUser(updated)

            coVerify { userDao.update(existing) }
            assertThat(existing.auth).isEqualTo("new_auth")
        }

    @Test
    fun `upsertUser inserts when user does not exist`() =
        runTest {
            val newUser = UserEntity(uid = 200L, username = "fresh", avatar = "", auth = "{}")
            coEvery { userDao.findUserByUid(200L) } returns null

            repository.upsertUser(newUser)

            coVerify { userDao.insert(newUser) }
        }

    @Test
    fun `deleting a different account keeps the current one and removing it signs out`() =
        runTest {
            restoreAccount(2L)
            val other = UserEntity(id = 1, uid = 1L, username = "other", avatar = "", auth = "{}")
            val current = other.copy(id = 2, uid = 2L)
            repository.deleteUser(other)
            assertThat(repository.currentUid()).isEqualTo(2L)
            assertThat(BiliHttpApi.mid).isEqualTo(2L)

            repository.deleteUser(current)
            assertThat(repository.currentUid()).isEqualTo(0L)
            assertThat(repository.uiState.value.isLogin).isFalse()
            assertThat(BiliHttpApi.mid).isNull()
            coVerify(exactly = 1) { userDao.delete(other) }
            coVerify(exactly = 1) { userDao.delete(current) }
        }

    @Test
    fun `deleteUser delegates to userDao`() =
        runTest {
            val user = UserEntity(uid = 100L, username = "test", avatar = "", auth = "{}")

            repository.deleteUser(user)

            coVerify { userDao.delete(user) }
        }

    @Test
    fun `isLogin reads from Prefs`() {
        Prefs.isLogin = false
        assertThat(repository.isLogin()).isFalse()

        Prefs.isLogin = true
        assertThat(repository.isLogin()).isTrue()
    }

    @Test
    fun `currentUid reads from Prefs`() {
        Prefs.uid = 42L
        assertThat(repository.currentUid()).isEqualTo(42L)
    }

    @Test
    fun `setCurrentUser saves auth to prefs and syncs to AuthRepository`() =
        runTest {
            val authData =
                AuthData(
                    uid = 100L,
                    uidCkMd5 = "ckmd5",
                    sid = "sid-123",
                    biliJct = "jct-token",
                    sessData = "sess-data",
                    tokenExpiredDate = System.currentTimeMillis() + 86400000,
                    accessToken = "access-token",
                    refreshToken = "refresh-token",
                )
            val user =
                UserEntity(
                    uid = 100L,
                    username = "testuser",
                    avatar = "http://example.com/avatar.png",
                    auth = authData.toJson(),
                )
            coEvery { userDao.findUserByUid(100L) } returns user

            repository.setCurrentUser(user)

            assertThat(Prefs.isLogin).isTrue()
            assertThat(Prefs.uid).isEqualTo(100L)
            assertThat(Prefs.sessData).isEqualTo("sess-data")
            assertThat(Prefs.biliJct).isEqualTo("jct-token")
            assertThat(Prefs.accessToken).isEqualTo("access-token")

            assertThat(authRepository.mid).isEqualTo(100L)
            assertThat(authRepository.sessionData).isEqualTo("sess-data")
            assertThat(authRepository.biliJct).isEqualTo("jct-token")
            assertThat(authRepository.accessToken).isEqualTo("access-token")
        }

    @Test
    fun `addUser persists to DB and sets current user`() =
        runTest {
            val authData =
                AuthData(
                    uid = 200L,
                    uidCkMd5 = "md5",
                    sid = "sid",
                    biliJct = "jct",
                    sessData = "sess",
                    tokenExpiredDate = System.currentTimeMillis() + 86400000,
                )
            coEvery { userDao.findUserByUid(200L) } returns null

            repository.addUser(authData)

            coVerify { userDao.insert(any()) }
            assertThat(Prefs.isLogin).isTrue()
            assertThat(Prefs.uid).isEqualTo(200L)
            assertThat(authRepository.mid).isEqualTo(200L)
        }

    @Test
    fun `logout clears Prefs and AuthRepository`() =
        runTest {
            coEvery { userDao.findUserByUid(100L) } returns null
            repository.addUser(AuthData(100L, "md5", "sid", "jct", "sess", 0L, "token"))
            assertThat(BiliHttpApi.mid).isEqualTo(100L)
            assertThat(BiliHttpApi.sessData).isEqualTo("sess")
            assertThat(BiliHttpApi.biliJct).isEqualTo("jct")
            assertThat(BiliHttpApi.accessToken).isEqualTo("token")

            repository.logout()

            assertThat(Prefs.isLogin).isFalse()
            assertThat(Prefs.uid).isEqualTo(0L)
            assertThat(Prefs.sessData).isEmpty()
            assertThat(authRepository.mid).isNull()
            assertThat(authRepository.sessionData).isNull()
            assertThat(authRepository.biliJct).isNull()
            assertThat(authRepository.accessToken).isNull()
            assertThat(BiliHttpApi.mid).isNull()
            assertThat(BiliHttpApi.sessData).isEmpty()
            assertThat(BiliHttpApi.biliJct).isEmpty()
            assertThat(BiliHttpApi.accessToken).isEmpty()
        }

    @Test
    fun `failed account writes preserve the prior session across restart and allow retry`() =
        runTest {
            val original = AuthData(1L, "a", "a", "a", "a", 10L, "a", "a")
            val next = AuthData(2L, "b", "b", "b", "b", 20L, "b", "b")
            coEvery { userDao.findUserByUid(any()) } returns null
            repository.addUser(original)
            Prefs.resetForTesting()
            val controlled =
                object : DataStore<Preferences> by testDataStore {
                    var reject = false
                    var writes = 0

                    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                        if (reject) throw IOException("disk")
                        writes++
                        return testDataStore.updateData(transform)
                    }
                }
            Prefs.init(controlled)
            Prefs.awaitPendingWrites()
            controlled.reject = true
            try {
                val failedLogin = runCatching { repository.addUser(next) }
                assertThat(failedLogin.exceptionOrNull()).isInstanceOf(IOException::class.java)
                assertThat(runCatching { repository.logout() }.exceptionOrNull()).isInstanceOf(IOException::class.java)
                assertThat(AuthData.fromPrefs()).isEqualTo(original)
                assertThat(BiliHttpApi.mid).isEqualTo(1L)
                assertThat(repository.uiState.value.uid).isEqualTo(1L)
                Prefs.resetForTesting()
                Prefs.init(controlled)
                assertThat(AuthData.fromPrefs()).isEqualTo(original)

                controlled.reject = false
                val before = controlled.writes
                repository.addUser(next)
                assertThat(controlled.writes).isEqualTo(before + 1)
                assertThat(AuthData.fromPrefs()).isEqualTo(next)
                repository.logout()
                repository.logout()
                assertThat(controlled.writes).isEqualTo(before + 3)
                assertThat(Prefs.isLogin).isFalse()
            } finally {
                Prefs.resetForTesting()
                Prefs.init(testDataStore)
            }
            assertThat(Prefs.isLogin).isFalse()
            assertThat(AuthData.fromPrefs()).isEqualTo(AuthData(0L, "", "", "", "", 0L))
        }

    @Test
    fun `database insert and update failures never activate the new identity`() =
        runTest {
            val auth = AuthData(2L, "md5", "sid", "jct", "sess", 0L)
            coEvery { userDao.findUserByUid(2L) } returns null
            coEvery { userDao.insert(any()) } throws IOException("insert")
            assertThat(runCatching { repository.addUser(auth) }.isFailure).isTrue()
            coEvery { userDao.findUserByUid(2L) } returns UserEntity(uid = 2L, username = "", avatar = "", auth = "{}")
            coEvery { userDao.update(any()) } throws IOException("update")
            assertThat(runCatching { repository.addUser(auth) }.isFailure).isTrue()
            assertThat(Prefs.isLogin).isFalse()
            assertThat(repository.uiState.value.isLogin).isFalse()
            assertThat(BiliHttpApi.mid).isNull()
        }

    @Test
    fun `logout stays anonymous when preferences are loaded again`() =
        runTest {
            coEvery { userDao.findUserByUid(any()) } returns null
            repository.addUser(AuthData(1L, "md5", "sid", "jct", "sess", 0L, "token"))
            repository.logout()
            Prefs.awaitPendingWrites()

            Prefs.resetForTesting()
            Prefs.init(testDataStore)
            val restored = AccountRepositoryImpl(userDao, authRepository, ChannelRepository(), userRepository)

            assertThat(restored.uiState.value.isLogin).isFalse()
            assertThat(authRepository.mid).isNull()
            assertThat(BiliHttpApi.mid).isNull()
            assertThat(BiliHttpApi.sessData).isEmpty()
            assertThat(BiliHttpApi.accessToken).isEmpty()
        }

    @Test
    fun `signed out startup ignores leftover account fields`() {
        Prefs.uid = 100L
        Prefs.sessData = "old"
        Prefs.accessToken = "old"
        Prefs.isLogin = false
        BiliHttpApi.sessData = "old"
        val channels = mockk<ChannelRepository>(relaxed = true)

        AccountRepositoryImpl(userDao, authRepository, channels, userRepository)

        assertThat(authRepository.mid).isNull()
        assertThat(BiliHttpApi.mid).isNull()
        assertThat(BiliHttpApi.sessData).isEmpty()
        assertThat(BiliHttpApi.accessToken).isEmpty()
        verify { channels.close() }
    }

    @Test
    fun `logout deletes user from DB if exists`() =
        runTest {
            val user = UserEntity(uid = 100L, username = "test", avatar = "", auth = "{}")
            Prefs.isLogin = true
            Prefs.uid = 100L
            coEvery { userDao.findUserByUid(100L) } returns user

            repository.logout()

            coVerify { userDao.delete(user) }
        }

    @Test
    fun `updateUserLock updates lock field in DB`() =
        runTest {
            val user = UserEntity(uid = 100L, username = "test", avatar = "", auth = "{}")
            coEvery { userDao.findUserByUid(100L) } returns user

            repository.updateUserLock(100L, "udlr")

            coVerify { userDao.update(match { it.lock == "udlr" }) }
        }

    @Test
    fun `incognito survives account changes and agrees with history writes`() =
        runTest {
            val dao = mockk<SearchHistoryDao>(relaxed = true)
            coEvery { dao.findHistory(any()) } returns null
            val history = SearchHistoryRepositoryImpl(dao)
            Prefs.incognitoMode = true
            Prefs.awaitPendingWrites()
            Prefs.resetForTesting()
            Prefs.init(testDataStore)
            val restored = AccountRepositoryImpl(userDao, authRepository, ChannelRepository(), userRepository)
            assertThat(restored.uiState.value.incognitoMode).isTrue()
            val auth = AuthData(1L, "md5", "sid", "jct", "sess", 0L)
            coEvery { userDao.findUserByUid(any()) } returns null
            restored.addUser(auth)
            restored.logout()
            assertThat(restored.uiState.value.incognitoMode).isTrue()
            restored.addUser(auth)
            val second = UserEntity(uid = 2L, username = "", avatar = "", auth = auth.copy(uid = 2L).toJson())
            restored.setCurrentUser(second)
            assertThat(restored.uiState.value.incognitoMode).isTrue()
            history.addHistory("private")
            coVerify(exactly = 0) { dao.findHistory(any()) }

            restored.toggleIncognitoMode()
            assertThat(restored.uiState.value.incognitoMode).isFalse()
            assertThat(Prefs.incognitoMode).isFalse()
            history.addHistory("visible")
            coVerify(exactly = 1) { dao.insert(any()) }
        }

    @Test
    fun `toggleIncognitoMode toggles Prefs`() {
        val initial = Prefs.incognitoMode
        repository.toggleIncognitoMode()
        assertThat(Prefs.incognitoMode).isEqualTo(!initial)
        repository.toggleIncognitoMode()
        assertThat(Prefs.incognitoMode).isEqualTo(initial)
    }

    @Test
    fun `initFromPrefs syncs when already logged in`() {
        Prefs.isLogin = true
        Prefs.uid = 300L
        Prefs.sessData = "test-sess"
        Prefs.biliJct = "test-jct"
        Prefs.accessToken = "test-token"

        val newRepo = AccountRepositoryImpl(userDao, authRepository, ChannelRepository(), userRepository)

        assertThat(authRepository.mid).isEqualTo(300L)
        assertThat(authRepository.sessionData).isEqualTo("test-sess")
        assertThat(authRepository.biliJct).isEqualTo("test-jct")
        assertThat(authRepository.accessToken).isEqualTo("test-token")
        assertThat(newRepo.uiState.value.isLogin).isTrue()
        assertThat(newRepo.uiState.value.uid).isEqualTo(300L)
    }

    @Test
    fun `initFromPrefs does nothing when not logged in`() {
        Prefs.isLogin = false

        val newRepo = AccountRepositoryImpl(userDao, authRepository, ChannelRepository(), userRepository)

        assertThat(authRepository.mid).isNull()
        assertThat(newRepo.uiState.value.isLogin).isFalse()
    }

    private fun restoreAccount(uid: Long) {
        Prefs.uid = uid
        Prefs.isLogin = true
        repository = AccountRepositoryImpl(userDao, authRepository, ChannelRepository(), userRepository)
    }

    @Test
    fun `an inconsistent account row cannot mix two profiles`() =
        runTest {
            restoreAccount(1L)
            val auth = AuthData(2L, "md5", "sid", "jct", "sess", 0L)
            repository.setCurrentUser(UserEntity(uid = 3L, username = "other", avatar = "", auth = auth.toJson()))

            assertThat(repository.uiState.value.uid).isEqualTo(1L)
            assertThat(Prefs.uid).isEqualTo(1L)
            assertThat(BiliHttpApi.mid).isEqualTo(1L)
        }

    @Test
    fun `late profile and cached avatar cannot replace a new account after its first request fails`() =
        runTest {
            restoreAccount(1L)
            repository.refreshUserInfo()
            assertThat(repository.uiState.value.level).isEqualTo(6)
            val writing = CompletableDeferred<Unit>()
            val reading = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            coEvery { userDao.updateProfile(1L, any(), any()) } coAnswers {
                writing.complete(Unit)
                resume.await()
                1
            }
            coEvery { userDao.findUserByUid(1L) } coAnswers {
                reading.complete(Unit)
                resume.await()
                UserEntity(uid = 1L, username = "old", avatar = "old", auth = "{}")
            }
            val refresh = launch { repository.refreshUserInfo() }
            val reload = launch { repository.reloadAvatar() }
            writing.await()
            reading.await()
            coEvery { userDao.findUserByUid(2L) } returns null
            coEvery { BiliHttpApi.getUserSelfInfo() } throws IllegalStateException("unavailable")
            repository.addUser(AuthData(2L, "md5", "sid", "jct", "sess", 0L))
            val expected = AccountUiState(isLogin = true, uid = 2L)
            assertThat(repository.uiState.value).isEqualTo(expected)
            resume.complete(Unit)
            refresh.join()
            reload.join()
            assertThat(repository.uiState.value).isEqualTo(expected)
        }

    // ── refreshUserInfo ──────────────────────────────────────────────

    @Test
    fun `refreshUserInfo updates username avatar and level from API`() =
        runTest {
            restoreAccount(100L)

            repository.refreshUserInfo()

            assertThat(repository.uiState.value.username).isEqualTo("testuser")
            assertThat(repository.uiState.value.avatar).isEqualTo("http://example.com/avatar.png")
            assertThat(repository.uiState.value.level).isEqualTo(6)
            assertThat(repository.uiState.value.currentMin).isEqualTo(50)
            assertThat(repository.uiState.value.exp).isEqualTo(100)
            assertThat(repository.uiState.value.nextExp).isEqualTo(200)
            assertThat(repository.uiState.value.coins).isEqualTo(1828f)
            assertThat(repository.uiState.value.following).isEqualTo(130)
            assertThat(repository.uiState.value.follower).isEqualTo(1)
            assertThat(repository.uiState.value.vipLabel).isEqualTo("大会员")
        }

    @Test
    fun `refreshUserInfo does nothing when not logged in`() =
        runTest {
            Prefs.isLogin = false

            repository.refreshUserInfo()

            coVerify(exactly = 0) { userDao.updateProfile(any(), any(), any()) }
        }

    @Test
    fun `refreshUserInfo returns when user not found in DB`() =
        runTest {
            restoreAccount(999L)
            coEvery { userDao.updateProfile(999L, any(), any()) } returns 0

            repository.refreshUserInfo()

            assertThat(repository.uiState.value.username).isEmpty()
            assertThat(repository.uiState.value.coins).isNull()
            assertThat(repository.uiState.value.following).isNull()
            assertThat(repository.uiState.value.follower).isNull()
        }

    @Test
    fun `refreshUserInfo loads current account banner from existing user repository`() =
        runTest {
            restoreAccount(100L)
            val spaceInfo = mockk<dev.frost819.newbv.biliapi.entity.user.UserSpaceInfo>()
            every { spaceInfo.topPhoto } returns "https://example.com/real-banner.png"
            coEvery { userRepository.getUserInfo(100L) } returns spaceInfo

            repository.refreshUserInfo()

            assertThat(repository.uiState.value.topPhoto).isEqualTo("https://example.com/real-banner.png")
            assertThat(repository.uiState.value.coins).isEqualTo(1828f)
            coVerify(exactly = 1) { userRepository.getUserInfo(100L) }
        }

    @Test
    fun `banner failure preserves real account statistics and has no image`() =
        runTest {
            restoreAccount(100L)

            repository.refreshUserInfo()

            assertThat(repository.uiState.value.topPhoto).isNull()
            assertThat(repository.uiState.value.coins).isEqualTo(1828f)
            assertThat(repository.uiState.value.following).isEqualTo(130)
            assertThat(repository.uiState.value.follower).isEqualTo(1)
        }

    @Test
    fun `empty space banner is absent instead of an invented image`() =
        runTest {
            restoreAccount(100L)
            val spaceInfo = mockk<dev.frost819.newbv.biliapi.entity.user.UserSpaceInfo>()
            every { spaceInfo.topPhoto } returns ""
            coEvery { userRepository.getUserInfo(100L) } returns spaceInfo

            repository.refreshUserInfo()

            assertThat(repository.uiState.value.topPhoto).isNull()
        }

    @Test
    fun `refreshUserInfo persists updated username and avatar to DB`() =
        runTest {
            restoreAccount(100L)

            repository.refreshUserInfo()

            coVerify { userDao.updateProfile(100L, "testuser", "http://example.com/avatar.png") }
        }

    @Test
    fun `refreshUserInfo catches exception without crashing`() =
        runTest {
            restoreAccount(100L)
            coEvery { BiliHttpApi.getUserSelfInfo() } throws RuntimeException("network error")

            repository.refreshUserInfo()

            assertThat(repository.uiState.value.username).isEmpty()
            assertThat(repository.uiState.value.coins).isNull()
            assertThat(repository.uiState.value.following).isNull()
            assertThat(repository.uiState.value.follower).isNull()
        }

    // ── reloadAvatar ────────────────────────────────────────────────

    @Test
    fun `reloadAvatar updates username and avatar from DB`() =
        runTest {
            restoreAccount(100L)
            val user = UserEntity(uid = 100L, username = "db_user", avatar = "db_avatar", auth = "{}")
            coEvery { userDao.findUserByUid(100L) } returns user

            repository.reloadAvatar()

            assertThat(repository.uiState.value.username).isEqualTo("db_user")
            assertThat(repository.uiState.value.avatar).isEqualTo("db_avatar")
        }

    @Test
    fun `reloadAvatar does nothing when not logged in`() =
        runTest {
            Prefs.isLogin = false

            repository.reloadAvatar()

            coVerify(exactly = 0) { userDao.findUserByUid(any()) }
        }

    @Test
    fun `reloadAvatar returns when user not found in DB`() =
        runTest {
            restoreAccount(999L)
            coEvery { userDao.findUserByUid(999L) } returns null

            repository.reloadAvatar()

            assertThat(repository.uiState.value.username).isEmpty()
        }

    // ── uiState ─────────────────────────────────────────────────────

    @Test
    fun `uiState reflects level info after setCurrentUser`() =
        runTest {
            val authData =
                AuthData(
                    uid = 100L,
                    uidCkMd5 = "ckmd5",
                    sid = "sid",
                    biliJct = "jct",
                    sessData = "sess",
                    tokenExpiredDate = System.currentTimeMillis() + 86400000,
                )
            val user =
                UserEntity(
                    uid = 100L,
                    username = "testuser",
                    avatar = "http://example.com/avatar.png",
                    auth = authData.toJson(),
                )
            coEvery { userDao.findUserByUid(100L) } returns user

            repository.setCurrentUser(user)

            assertThat(repository.uiState.value.isLogin).isTrue()
            assertThat(repository.uiState.value.uid).isEqualTo(100L)
            assertThat(repository.uiState.value.level).isEqualTo(6)
            assertThat(repository.uiState.value.exp).isEqualTo(100)
        }

    @Test
    fun `uiState shows login state after addUser`() =
        runTest {
            val authData =
                AuthData(
                    uid = 200L,
                    uidCkMd5 = "md5",
                    sid = "sid",
                    biliJct = "jct",
                    sessData = "sess",
                    tokenExpiredDate = System.currentTimeMillis() + 86400000,
                )
            coEvery { userDao.findUserByUid(200L) } returns null

            repository.addUser(authData)

            assertThat(repository.uiState.value.isLogin).isTrue()
            assertThat(repository.uiState.value.uid).isEqualTo(200L)
        }

    @Test
    fun `uiState resets to default after logout`() =
        runTest {
            Prefs.isLogin = true
            Prefs.uid = 100L
            coEvery { userDao.findUserByUid(100L) } returns null

            repository.logout()

            val state = repository.uiState.value
            assertThat(state.isLogin).isFalse()
            assertThat(state.uid).isEqualTo(0L)
            assertThat(state.username).isEmpty()
        }

    @Test
    fun `toggleIncognitoMode updates uiState`() {
        val initial = repository.uiState.value.incognitoMode

        repository.toggleIncognitoMode()
        assertThat(repository.uiState.value.incognitoMode).isEqualTo(!initial)

        repository.toggleIncognitoMode()
        assertThat(repository.uiState.value.incognitoMode).isEqualTo(initial)
    }

    @Test
    fun `updateUserLock does nothing when user not found`() =
        runTest {
            coEvery { userDao.findUserByUid(999L) } returns null

            repository.updateUserLock(999L, "udlr")

            coVerify(exactly = 0) { userDao.update(any()) }
        }
}
