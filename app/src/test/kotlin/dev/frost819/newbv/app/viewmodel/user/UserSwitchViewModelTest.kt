package dev.frost819.newbv.app.viewmodel.user

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.data.db.entity.UserEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * [UserSwitchViewModel] 的单元测试。
 *
 * 验证账户列表加载、切换账户、删除账户逻辑。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class UserSwitchViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var accountRepository: AccountRepositoryImpl
    private lateinit var viewModel: UserSwitchViewModel

    private val user1 = UserEntity(id = 1, uid = 100L, username = "user1", avatar = "url1", auth = "{}")
    private val user2 = UserEntity(id = 2, uid = 200L, username = "user2", avatar = "url2", auth = "{}")

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        accountRepository = mockk(relaxed = true)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init loads users and current uid`() =
        runTest(testDispatcher) {
            coEvery { accountRepository.getAllUsers() } returns listOf(user1, user2)
            coEvery { accountRepository.currentUid() } returns 100L

            viewModel = UserSwitchViewModel(accountRepository)

            viewModel.uiState.test {
                val state = awaitItem()
                assertThat(state.loading).isFalse()
                assertThat(state.users).hasSize(2)
                assertThat(state.currentUid).isEqualTo(100L)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `switchUser calls setCurrentUser and refreshes`() =
        runTest(testDispatcher) {
            coEvery { accountRepository.getAllUsers() } returns listOf(user1, user2)
            coEvery { accountRepository.currentUid() } returns 100L
            viewModel = UserSwitchViewModel(accountRepository)

            viewModel.switchUser(user2)

            coVerify { accountRepository.setCurrentUser(user2) }
        }

    @Test
    fun `cancelling removal leaves the list and active account alone`() =
        runTest(testDispatcher) {
            coEvery { accountRepository.getAllUsers() } returns listOf(user1, user2)
            coEvery { accountRepository.currentUid() } returns user2.uid
            viewModel = UserSwitchViewModel(accountRepository)
            viewModel.requestDelete(user1)
            assertThat(viewModel.uiState.value.deleting).isEqualTo(user1)
            viewModel.cancelDelete()
            viewModel.confirmDelete()

            coVerify(exactly = 0) { accountRepository.deleteUser(any()) }
            assertThat(viewModel.uiState.value.currentUid).isEqualTo(user2.uid)
        }

    @Test
    fun `repeated confirmation removes only the selected account and never selects another`() =
        runTest(testDispatcher) {
            val pending = CompletableDeferred<Unit>()
            coEvery { accountRepository.getAllUsers() } returnsMany listOf(listOf(user1, user2), listOf(user2))
            coEvery { accountRepository.currentUid() } returns user2.uid
            coEvery { accountRepository.deleteUser(user1) } coAnswers { pending.await() }
            viewModel = UserSwitchViewModel(accountRepository)
            viewModel.requestDelete(user1)
            viewModel.confirmDelete()
            viewModel.confirmDelete()
            viewModel.cancelDelete()
            assertThat(viewModel.uiState.value.saving).isTrue()
            pending.complete(Unit)

            coVerify(exactly = 1) { accountRepository.deleteUser(user1) }
            coVerify(exactly = 0) { accountRepository.setCurrentUser(any()) }
            assertThat(viewModel.uiState.value.users).containsExactly(user2)
            assertThat(viewModel.uiState.value.currentUid).isEqualTo(user2.uid)
            assertThat(viewModel.uiState.value.deleting).isNull()
        }

    @Test
    fun `failed removal can be retried for the last account`() =
        runTest(testDispatcher) {
            coEvery { accountRepository.getAllUsers() } returnsMany listOf(listOf(user1), emptyList())
            coEvery { accountRepository.currentUid() } returns user1.uid
            coEvery { accountRepository.deleteUser(user1) } throws java.io.IOException("disk")
            viewModel = UserSwitchViewModel(accountRepository)
            viewModel.requestDelete(user1)
            viewModel.confirmDelete()

            assertThat(viewModel.uiState.value.saving).isFalse()
            assertThat(viewModel.uiState.value.deleting).isEqualTo(user1)
            assertThat(viewModel.uiState.value.errorMessage).isNotNull()
            assertThat(viewModel.uiState.value.users).containsExactly(user1)
            coEvery { accountRepository.deleteUser(user1) } returns Unit
            coEvery { accountRepository.currentUid() } returns 0L
            viewModel.confirmDelete()
            assertThat(viewModel.uiState.value.users).isEmpty()
            assertThat(viewModel.uiState.value.currentUid).isEqualTo(0L)
            assertThat(viewModel.uiState.value.errorMessage).isNull()
        }
}
