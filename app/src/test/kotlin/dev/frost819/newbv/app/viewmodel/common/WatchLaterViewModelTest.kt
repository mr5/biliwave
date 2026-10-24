package dev.frost819.newbv.app.viewmodel.common

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.user.ToViewData
import dev.frost819.newbv.biliapi.entity.user.ToViewItem
import dev.frost819.newbv.biliapi.repositories.ToViewRepository
import dev.frost819.newbv.data.datastore.Prefs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import dev.frost819.newbv.biliapi.entity.ApiType as BiliApiType
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/**
 * [WatchLaterViewModel] 的单元测试。
 *
 * 验证真实成员加载、添加/取消、失败处理、超时与连续点击。
 * 使用 MockK mock [ToViewRepository]，mockkObject mock [Prefs]。
 */
class WatchLaterViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var toViewRepository: ToViewRepository
    private lateinit var viewModel: WatchLaterViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        toViewRepository = mockk()

        mockkObject(Prefs)
        every { Prefs.apiType } returns DataApiType.Web
        every { Prefs.isLogin } returns true
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(Prefs)
        Dispatchers.resetMain()
    }

    private fun createViewModel(): WatchLaterViewModel = WatchLaterViewModel(toViewRepository = toViewRepository)

    @Test
    fun `addToView success emits ShowToast`() =
        runTest(testDispatcher) {
            coEvery {
                toViewRepository.addToView(aid = 1L, bvid = null, preferApiType = BiliApiType.Web)
            } returns Unit

            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.addToView(aid = 1L)
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isInstanceOf(WatchLaterEffect.ShowToast::class.java)
                assertThat((effect as WatchLaterEffect.ShowToast).message).isEqualTo("已添加到稍后再看")
            }

            coVerify(exactly = 1) {
                toViewRepository.addToView(aid = 1L, bvid = null, preferApiType = BiliApiType.Web)
            }
        }

    @Test
    fun `addToView success with bvid emits ShowToast`() =
        runTest(testDispatcher) {
            coEvery {
                toViewRepository.addToView(aid = 1L, bvid = "BV1xxx", preferApiType = BiliApiType.Web)
            } returns Unit

            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.addToView(aid = 1L, bvid = "BV1xxx")
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isInstanceOf(WatchLaterEffect.ShowToast::class.java)
                assertThat((effect as WatchLaterEffect.ShowToast).message).isEqualTo("已添加到稍后再看")
            }
        }

    @Test
    fun `addToView failure emits ShowToast with error message`() =
        runTest(testDispatcher) {
            coEvery {
                toViewRepository.addToView(any(), any(), any())
            } throws IOException("network error")

            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.addToView(aid = 1L)
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isInstanceOf(WatchLaterEffect.ShowToast::class.java)
                assertThat((effect as WatchLaterEffect.ShowToast).message).contains("添加失败")
                assertThat((effect as WatchLaterEffect.ShowToast).message).contains("network error")
            }
        }

    @Test
    fun `addToView failure with null message emits ShowToast with unknown error`() =
        runTest(testDispatcher) {
            coEvery {
                toViewRepository.addToView(any(), any(), any())
            } throws Exception()

            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.addToView(aid = 1L)
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isInstanceOf(WatchLaterEffect.ShowToast::class.java)
                assertThat((effect as WatchLaterEffect.ShowToast).message).contains("未知错误")
            }
        }

    @Test
    fun `addToView uses App implementation when Prefs apiType is App`() =
        runTest(testDispatcher) {
            every { Prefs.apiType } returns DataApiType.App

            coEvery {
                toViewRepository.addToView(aid = 1L, bvid = null, preferApiType = BiliApiType.App)
            } returns Unit

            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.addToView(aid = 1L)
                advanceUntilIdle()

                awaitItem()
            }

            coVerify {
                toViewRepository.addToView(aid = 1L, bvid = null, preferApiType = BiliApiType.App)
            }
        }

    @Test
    fun `loadMembership reads complete server list and caches it`() =
        runTest(testDispatcher) {
            coEvery { toViewRepository.getToView(0, BiliApiType.Web) } returns membership(1, 2, 300)
            viewModel = createViewModel()

            viewModel.loadMembership()
            viewModel.loadMembership()
            advanceUntilIdle()

            assertThat(viewModel.addedAids.value).containsExactly(1L, 2L, 300L)
            coVerify(exactly = 1) { toViewRepository.getToView(0, BiliApiType.Web) }
        }

    @Test
    fun `logged out membership loading and toggle do not query or write`() =
        runTest(testDispatcher) {
            every { Prefs.isLogin } returns false
            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.loadMembership()
                viewModel.toggle(1)
                advanceUntilIdle()
                assertThat((awaitItem() as WatchLaterEffect.ShowToast).message).isEqualTo("请先登录")
            }

            assertThat(viewModel.addedAids.value).isEmpty()
            assertThat(viewModel.pendingAids.value).isEmpty()
            coVerify(exactly = 0) { toViewRepository.getToView(any(), any()) }
            coVerify(exactly = 0) { toViewRepository.addToView(any(), any(), any()) }
            coVerify(exactly = 0) { toViewRepository.delToView(any(), any(), any()) }
        }

    @Test
    fun `toggle removes existing member and adds it on next click`() =
        runTest(testDispatcher) {
            coEvery { toViewRepository.getToView(0, BiliApiType.Web) } returns membership(1)
            coEvery { toViewRepository.delToView(1, false, BiliApiType.Web) } returns Unit
            coEvery { toViewRepository.addToView(1, "BV1xxx", BiliApiType.Web) } returns Unit
            viewModel = createViewModel()

            viewModel.toggle(1, "BV1xxx")
            advanceUntilIdle()
            assertThat(viewModel.addedAids.value).isEmpty()
            viewModel.toggle(1, "BV1xxx")
            advanceUntilIdle()

            assertThat(viewModel.addedAids.value).containsExactly(1L)
            coVerify(exactly = 1) { toViewRepository.delToView(1, false, BiliApiType.Web) }
            coVerify(exactly = 1) { toViewRepository.addToView(1, "BV1xxx", BiliApiType.Web) }
        }

    @Test
    fun `toggle adds missing member and ignores repeated clicks while pending`() =
        runTest(testDispatcher) {
            val response = CompletableDeferred<Unit>()
            coEvery { toViewRepository.getToView(0, BiliApiType.Web) } returns membership()
            coEvery { toViewRepository.addToView(1, null, BiliApiType.Web) } coAnswers { response.await() }
            viewModel = createViewModel()

            viewModel.toggle(1)
            viewModel.toggle(1)
            runCurrent()
            viewModel.toggle(1)
            assertThat(viewModel.pendingAids.value).containsExactly(1L)
            assertThat(viewModel.addedAids.value).isEmpty()
            response.complete(Unit)
            advanceUntilIdle()

            assertThat(viewModel.pendingAids.value).isEmpty()
            assertThat(viewModel.addedAids.value).containsExactly(1L)
            coVerify(exactly = 1) { toViewRepository.addToView(1, null, BiliApiType.Web) }
        }

    @Test
    fun `failed deletion preserves existing membership and permits retry`() =
        runTest(testDispatcher) {
            coEvery { toViewRepository.getToView(0, BiliApiType.Web) } returns membership(1)
            coEvery { toViewRepository.delToView(1, false, BiliApiType.Web) } throws IOException("network error")
            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.toggle(1)
                advanceUntilIdle()
                assertThat((awaitItem() as WatchLaterEffect.ShowToast).message).contains("移除失败")
            }
            assertThat(viewModel.addedAids.value).containsExactly(1L)
            assertThat(viewModel.pendingAids.value).isEmpty()

            coEvery { toViewRepository.delToView(1, false, BiliApiType.Web) } returns Unit
            viewModel.delToView(1)
            advanceUntilIdle()
            assertThat(viewModel.addedAids.value).isEmpty()
        }

    @Test
    fun `failed initial lookup does not write and can be retried`() =
        runTest(testDispatcher) {
            coEvery { toViewRepository.getToView(0, BiliApiType.Web) } throws IOException("network error")
            viewModel = createViewModel()

            viewModel.toggle(1)
            advanceUntilIdle()
            assertThat(viewModel.addedAids.value).isEmpty()
            assertThat(viewModel.pendingAids.value).isEmpty()
            coVerify(exactly = 0) { toViewRepository.addToView(any(), any(), any()) }
            coVerify(exactly = 0) { toViewRepository.delToView(any(), any(), any()) }

            coEvery { toViewRepository.getToView(0, BiliApiType.Web) } returns membership(2)
            viewModel.loadMembership()
            advanceUntilIdle()
            assertThat(viewModel.addedAids.value).containsExactly(2L)
        }

    @Test
    fun `failed addition preserves absent membership`() =
        runTest(testDispatcher) {
            coEvery { toViewRepository.addToView(any(), any(), any()) } throws IOException("network error")
            viewModel = createViewModel()

            viewModel.addToView(1)
            advanceUntilIdle()

            assertThat(viewModel.addedAids.value).isEmpty()
            assertThat(viewModel.pendingAids.value).isEmpty()
        }

    @Test
    fun `network timeout releases pending state and emits failure`() =
        runTest(testDispatcher) {
            coEvery { toViewRepository.addToView(any(), any(), any()) } coAnswers { awaitCancellation() }
            viewModel = createViewModel()

            viewModel.effect.test {
                viewModel.addToView(1)
                advanceUntilIdle()
                assertThat((awaitItem() as WatchLaterEffect.ShowToast).message).contains("请求超时")
            }

            assertThat(viewModel.pendingAids.value).isEmpty()
            assertThat(viewModel.addedAids.value).isEmpty()
        }

    @Test
    fun `initial list does not overwrite successful concurrent addition`() =
        runTest(testDispatcher) {
            val response = CompletableDeferred<ToViewData>()
            coEvery { toViewRepository.getToView(0, BiliApiType.Web) } coAnswers { response.await() }
            coEvery { toViewRepository.addToView(any(), any(), any()) } returns Unit
            viewModel = createViewModel()

            viewModel.loadMembership()
            runCurrent()
            viewModel.addToView(1)
            runCurrent()
            response.complete(membership(2))
            advanceUntilIdle()

            assertThat(viewModel.addedAids.value).containsExactly(1L, 2L)
        }

    private fun membership(vararg aids: Long): ToViewData =
        ToViewData(
            cursor = 0,
            data = aids.map { aid -> mockk<ToViewItem> { every { oid } returns aid } },
        )
}
