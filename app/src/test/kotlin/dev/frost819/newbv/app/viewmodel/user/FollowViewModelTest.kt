package dev.frost819.newbv.app.viewmodel.user

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.user.FollowedUser
import dev.frost819.newbv.biliapi.entity.user.FollowedUserPage
import dev.frost819.newbv.biliapi.repositories.UserRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * [FollowViewModel] 的单元测试。
 *
 * 验证关注列表加载、刷新、幂等性、错误与超时处理。
 * 使用 MockK mock [UserRepository]。
 */
class FollowViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var userRepository: UserRepository
    private lateinit var viewModel: FollowViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        userRepository = mockk()
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): FollowViewModel = FollowViewModel(userRepository = userRepository)

    private fun fakeFollowedUser(mid: Long) =
        FollowedUser(
            mid = mid,
            name = "用户$mid",
            avatar = "https://example.com/avatar$mid.jpg",
            sign = "签名$mid",
        )

    private fun fakeUsers(count: Int): List<FollowedUser> = (1..count).map { fakeFollowedUser(it.toLong()) }

    // ------------------------------------------------------------------
    // init
    // ------------------------------------------------------------------

    @Test
    fun `init loads followed users successfully`() =
        runTest(testDispatcher) {
            val users = fakeUsers(3)
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns FollowedUserPage(users)

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.mid).isEqualTo(1L)
            assertThat(state.users).hasSize(3)
            assertThat(state.users[0].name).isEqualTo("用户1")
            assertThat(state.loading).isFalse()
            assertThat(state.error).isFalse()
        }

    @Test
    fun `init loads empty list successfully`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns FollowedUserPage(emptyList())

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.users).isEmpty()
            assertThat(state.loading).isFalse()
            assertThat(state.error).isFalse()
        }

    @Test
    fun `init is idempotent when same mid and users already loaded`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns FollowedUserPage(fakeUsers(2))

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            viewModel.init(1L)
            advanceUntilIdle()

            coVerify(exactly = 1) { userRepository.getFollowedUsers(1L, any()) }
        }

    @Test
    fun `init reloads when mid changes`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns FollowedUserPage(fakeUsers(2))
            coEvery { userRepository.getFollowedUsers(2L, any()) } returns FollowedUserPage(fakeUsers(3))

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            viewModel.init(2L)
            advanceUntilIdle()

            coVerify(exactly = 1) { userRepository.getFollowedUsers(1L, any()) }
            coVerify(exactly = 1) { userRepository.getFollowedUsers(2L, any()) }
            assertThat(viewModel.uiState.value.users).hasSize(3)
        }

    @Test
    fun `init is not idempotent when users list is empty`() =
        runTest(testDispatcher) {
            // When users is empty, init should reload even for the same mid
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns FollowedUserPage(emptyList())

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            viewModel.init(1L)
            advanceUntilIdle()

            coVerify(exactly = 2) { userRepository.getFollowedUsers(1L, any()) }
        }

    // ------------------------------------------------------------------
    // refresh
    // ------------------------------------------------------------------

    @Test
    fun `refresh clears and reloads`() =
        runTest(testDispatcher) {
            val firstLoad = fakeUsers(2)
            val secondLoad = fakeUsers(4)
            coEvery { userRepository.getFollowedUsers(1L, any()) } returnsMany
                listOf(FollowedUserPage(firstLoad), FollowedUserPage(secondLoad))

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.users).hasSize(2)

            viewModel.refresh(1L)
            advanceUntilIdle()

            coVerify(exactly = 2) { userRepository.getFollowedUsers(1L, any()) }
            assertThat(viewModel.uiState.value.users).hasSize(4)
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.error).isFalse()
        }

    @Test
    fun `refresh sets mid even when different from current`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns FollowedUserPage(fakeUsers(2))
            coEvery { userRepository.getFollowedUsers(2L, any()) } returns FollowedUserPage(fakeUsers(3))

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            viewModel.refresh(2L)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.mid).isEqualTo(2L)
            assertThat(viewModel.uiState.value.users).hasSize(3)
        }

    // ------------------------------------------------------------------
    // error handling
    // ------------------------------------------------------------------

    @Test
    fun `init sets error on network failure`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } throws IOException("network error")

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.error).isTrue()
            assertThat(state.loading).isFalse()
            assertThat(state.users).isEmpty()
        }

    @Test
    fun `refresh sets error on network failure`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns
                FollowedUserPage(fakeUsers(2)) andThenThrows IOException("network error")

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.error).isFalse()

            viewModel.refresh(1L)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(viewModel.uiState.value.loading).isFalse()
        }

    @Test
    fun `repeated init while loading shares the same backend request`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } coAnswers {
                delay(100)
                FollowedUserPage(fakeUsers(2))
            }
            viewModel = createViewModel()

            viewModel.init(1L)
            viewModel.init(1L)
            advanceUntilIdle()

            coVerify(exactly = 1) { userRepository.getFollowedUsers(1L, any()) }
            assertThat(viewModel.uiState.value.users).hasSize(2)
        }

    @Test
    fun `slow old account response cannot replace current account users`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } coAnswers {
                withContext(NonCancellable) {
                    delay(1_000)
                    FollowedUserPage(listOf(fakeFollowedUser(101L)))
                }
            }
            coEvery { userRepository.getFollowedUsers(2L, any()) } returns
                FollowedUserPage(listOf(fakeFollowedUser(202L)))
            viewModel = createViewModel()
            viewModel.init(1L)
            runCurrent()

            viewModel.init(2L)
            runCurrent()
            advanceTimeBy(1_001)
            runCurrent()

            assertThat(viewModel.uiState.value.mid).isEqualTo(2L)
            assertThat(
                viewModel.uiState.value.users
                    .map { it.mid },
            ).containsExactly(202L)
            assertThat(viewModel.uiState.value.loading).isFalse()
            assertThat(viewModel.uiState.value.error).isFalse()
        }

    @Test
    fun `overlapping backend pages do not create duplicate user keys`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any()) } returns
                FollowedUserPage(listOf(0L, 10L, 10L, 20L).map { fakeFollowedUser(it) })
            viewModel = createViewModel()

            viewModel.init(1L)
            advanceUntilIdle()

            assertThat(
                viewModel.uiState.value.users
                    .map { it.mid },
            ).containsExactly(10L, 20L).inOrder()
        }

    // ------------------------------------------------------------------
    // timeout handling
    // ------------------------------------------------------------------

    @Test
    fun `a failed page can be retried without losing or reloading the first page`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(1L, any(), 1) } returns FollowedUserPage(fakeUsers(2), true)
            coEvery { userRepository.getFollowedUsers(1L, any(), 2) } throws IOException("page two")
            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.users).hasSize(2)
            coVerify(exactly = 0) { userRepository.getFollowedUsers(1L, any(), 2) }
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(viewModel.uiState.value.users).hasSize(2)
            coEvery { userRepository.getFollowedUsers(1L, any(), 2) } returns FollowedUserPage(fakeUsers(3))
            viewModel.loadMore()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.users).hasSize(3)
            assertThat(viewModel.uiState.value.hasMore).isFalse()
            coVerify(exactly = 1) { userRepository.getFollowedUsers(1L, any(), 1) }
        }

    @Test
    fun `init sets error on timeout`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getFollowedUsers(any(), any()) } coAnswers {
                delay(31_000)
                FollowedUserPage(fakeUsers(2))
            }

            viewModel = createViewModel()
            viewModel.init(1L)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.error).isTrue()
            assertThat(state.loading).isFalse()
        }
}
