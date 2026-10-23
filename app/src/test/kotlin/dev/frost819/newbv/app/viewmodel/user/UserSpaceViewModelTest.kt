package dev.frost819.newbv.app.viewmodel.user

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.user.SpaceCategory
import dev.frost819.newbv.biliapi.entity.user.SpaceCollection
import dev.frost819.newbv.biliapi.entity.user.SpaceCollectionData
import dev.frost819.newbv.biliapi.entity.user.SpaceCollectionKind
import dev.frost819.newbv.biliapi.entity.user.SpaceVideo
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoData
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoPage
import dev.frost819.newbv.biliapi.entity.user.UserSpaceInfo
import dev.frost819.newbv.biliapi.entity.user.UserSpaceStats
import dev.frost819.newbv.biliapi.repositories.UserRepository
import dev.frost819.newbv.data.datastore.Prefs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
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
import dev.frost819.newbv.biliapi.entity.ApiType as BiliApiType
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/**
 * [UserSpaceViewModel] 的单元测试。
 *
 * 验证用户投稿视频列表分页加载、错误与超时处理。
 * 路由昵称头像仅为资料返回前的种子，资料、筛选及成员读取真实仓库结果。
 * 使用 MockK mock [UserRepository]，mockkObject mock [Prefs]。
 */
class UserSpaceViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var userRepository: UserRepository
    private lateinit var viewModel: UserSpaceViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        userRepository = mockk()

        mockkObject(Prefs)
        every { Prefs.apiType } returns DataApiType.Web
        coEvery { userRepository.getUserInfo(any()) } coAnswers {
            UserSpaceInfo(firstArg(), "", "", "", 0, "", false)
        }
        coEvery { userRepository.getUserSpaceStats(any()) } coAnswers { UserSpaceStats(firstArg(), 0, 0) }
        coEvery { userRepository.getSpaceCategories(any()) } returns fakeVideoData(emptyList(), false)
    }

    @AfterEach
    fun tearDown() {
        if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        unmockkObject(Prefs)
        Dispatchers.resetMain()
    }

    private fun createViewModel(): UserSpaceViewModel = UserSpaceViewModel(userRepository = userRepository)

    private fun fakeVideo(aid: Long) =
        SpaceVideo(
            aid = aid,
            bvid = "BV$aid",
            title = "视频$aid",
            cover = "https://example.com/cover$aid.jpg",
            author = "测试UP",
            duration = 600,
            play = 10000,
            danmaku = 500,
            pubTime = "2024-01-01",
        )

    private fun fakeVideoData(
        videos: List<SpaceVideo> = listOf(fakeVideo(1), fakeVideo(2)),
        hasNext: Boolean = true,
    ) = SpaceVideoData(
        videos = videos,
        page = SpaceVideoPage(hasNext = hasNext, nextWebPageNumber = 2),
    )

    // ------------------------------------------------------------------
    // init
    // ------------------------------------------------------------------

    @Test
    fun `init loads videos successfully`() =
        runTest(testDispatcher) {
            val videoData = fakeVideoData(videos = listOf(fakeVideo(1), fakeVideo(2)), hasNext = true)

            coEvery {
                userRepository.getSpaceVideos(
                    mid = 1L,
                    order = SpaceVideoOrder.PubDate,
                    page = any(),
                    preferApiType = BiliApiType.Web,
                )
            } returns videoData

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP", "https://example.com/face.jpg")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.mid).isEqualTo(1L)
            assertThat(state.name).isEqualTo("测试UP")
            assertThat(state.face).isEqualTo("https://example.com/face.jpg")
            assertThat(state.videos).hasSize(2)
            assertThat(state.loading).isFalse()
            assertThat(state.error).isFalse()
            assertThat(state.hasMore).isTrue()
        }

    @Test
    fun `init is idempotent when same mid and videos already loaded`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } returns fakeVideoData()

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            coVerify(exactly = 1) { userRepository.getSpaceVideos(any(), any(), any(), any()) }
        }

    @Test
    fun `init reloads when mid changes`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } returns fakeVideoData()

            viewModel = createViewModel()
            viewModel.init(1L, "UP1")
            advanceUntilIdle()

            viewModel.init(2L, "UP2")
            advanceUntilIdle()

            coVerify(exactly = 1) {
                userRepository.getSpaceVideos(mid = 1L, order = any(), page = any(), preferApiType = any())
            }
            coVerify(exactly = 1) {
                userRepository.getSpaceVideos(mid = 2L, order = any(), page = any(), preferApiType = any())
            }
        }

    // ------------------------------------------------------------------
    // loadVideos pagination
    // ------------------------------------------------------------------

    @Test
    fun `loadVideos loads next page when hasMore is true`() =
        runTest(testDispatcher) {
            val firstPage =
                fakeVideoData(
                    videos = listOf(fakeVideo(1)),
                    hasNext = true,
                )
            val secondPage =
                fakeVideoData(
                    videos = listOf(fakeVideo(2)),
                    hasNext = false,
                )

            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } returnsMany
                listOf(
                    firstPage,
                    secondPage,
                )

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.videos).hasSize(1)
            assertThat(viewModel.uiState.value.hasMore).isTrue()

            viewModel.loadVideos(1L)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.videos).hasSize(2)
            assertThat(viewModel.uiState.value.hasMore).isFalse()
        }

    @Test
    fun `loadVideos does not load when hasMore is false`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } returns
                fakeVideoData(
                    videos = listOf(fakeVideo(1)),
                    hasNext = false,
                )

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            viewModel.loadVideos(1L)
            advanceUntilIdle()

            coVerify(exactly = 1) { userRepository.getSpaceVideos(any(), any(), any(), any()) }
            assertThat(viewModel.uiState.value.videos).hasSize(1)
        }

    @Test
    fun `loadVideos does not load when already loading`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } returns
                fakeVideoData(
                    videos = listOf(fakeVideo(1)),
                    hasNext = true,
                )

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            // loading is true (set synchronously), don't advance yet
            assertThat(viewModel.uiState.value.loading).isTrue()

            viewModel.loadVideos(1L)
            advanceUntilIdle()

            coVerify(exactly = 1) { userRepository.getSpaceVideos(any(), any(), any(), any()) }
        }

    // ------------------------------------------------------------------
    // refresh
    // ------------------------------------------------------------------

    @Test
    fun `refresh clears videos and reloads`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } returns
                fakeVideoData(
                    videos = listOf(fakeVideo(1), fakeVideo(2)),
                    hasNext = true,
                )

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.videos).hasSize(2)

            viewModel.refresh(1L)
            advanceUntilIdle()

            coVerify(exactly = 2) { userRepository.getSpaceVideos(any(), any(), any(), any()) }
            assertThat(viewModel.uiState.value.videos).hasSize(2)
            assertThat(viewModel.uiState.value.error).isFalse()
        }

    // ------------------------------------------------------------------
    // error states
    // ------------------------------------------------------------------

    @Test
    fun `loadVideos error sets error`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } throws IOException("network error")

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.error).isTrue()
            assertThat(state.loading).isFalse()
            assertThat(state.videos).isEmpty()
        }

    // ------------------------------------------------------------------
    // timeout handling
    // ------------------------------------------------------------------

    @Test
    fun `loadVideos timeout sets error`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any()) } coAnswers {
                delay(11_000)
                fakeVideoData()
            }

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.error).isTrue()
            assertThat(state.loading).isFalse()
        }

    // ------------------------------------------------------------------
    // App apiType mapping
    // ------------------------------------------------------------------

    @Test
    fun `uses App apiType when Prefs apiType is App`() =
        runTest(testDispatcher) {
            every { Prefs.apiType } returns DataApiType.App

            coEvery {
                userRepository.getSpaceVideos(
                    mid = any(),
                    order = any(),
                    page = any(),
                    preferApiType = BiliApiType.App,
                )
            } returns fakeVideoData()

            viewModel = createViewModel()
            viewModel.init(1L, "测试UP")
            advanceUntilIdle()

            coVerify {
                userRepository.getSpaceVideos(
                    mid = any(),
                    order = any(),
                    page = any(),
                    preferApiType = BiliApiType.App,
                )
            }
        }

    @Test
    fun `profile displays real header and zero statistics while partial failure stays unknown`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } returns fakeVideoData()
            coEvery { userRepository.getUserInfo(1L) } returns
                UserSpaceInfo(1, "真实UP", "real-face", "真实签名", 6, "real-banner", true, "大会员")
            coEvery { userRepository.getUserSpaceStats(1L) } returns UserSpaceStats(1, 0, 123)
            viewModel = createViewModel()
            viewModel.init(1, "route-seed")
            advanceUntilIdle()
            val state = viewModel.uiState.value
            assertThat(state.name).isEqualTo("真实UP")
            assertThat(state.face).isEqualTo("real-face")
            assertThat(state.topPhoto).isEqualTo("real-banner")
            assertThat(state.sign).isEqualTo("真实签名")
            assertThat(state.level).isEqualTo(6)
            assertThat(state.vipLabel).isEqualTo("大会员")
            assertThat(state.following).isEqualTo(0)
            assertThat(state.follower).isEqualTo(123)
            assertThat(state.profileError).isFalse()

            coEvery { userRepository.getUserSpaceStats(2L) } throws IOException("stats unavailable")
            viewModel.init(2, "route2")
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.following).isNull()
            assertThat(viewModel.uiState.value.follower).isNull()
            assertThat(viewModel.uiState.value.topPhoto).isEmpty()
            assertThat(viewModel.uiState.value.profileError).isTrue()
            assertThat(viewModel.uiState.value.videos).isNotEmpty()
        }

    @Test
    fun `categories and order reset the real source and preserve total count`() =
        runTest(testDispatcher) {
            val requests = mutableListOf<Triple<SpaceVideoOrder, Int, Int>>()
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } coAnswers {
                val order = arg<SpaceVideoOrder>(1)
                val page = arg<SpaceVideoPage>(2)
                val tid = arg<Int>(4)
                requests += Triple(order, tid, page.nextWebPageNumber)
                fakeVideoData(listOf(fakeVideo(requests.size.toLong())), false).copy(
                    categories = listOf(SpaceCategory(188, "科技", 3)),
                    totalCount = if (tid == 0) 9 else 3,
                )
            }
            viewModel = createViewModel()
            viewModel.init(1)
            advanceUntilIdle()
            viewModel.selectCategory(188)
            advanceUntilIdle()
            viewModel.selectOrder(SpaceVideoOrder.Click)
            advanceUntilIdle()
            viewModel.selectOrder(SpaceVideoOrder.Click)
            viewModel.selectCategory(999)
            advanceUntilIdle()
            assertThat(requests)
                .containsExactly(
                    Triple(SpaceVideoOrder.PubDate, 0, 1),
                    Triple(SpaceVideoOrder.PubDate, 188, 1),
                    Triple(SpaceVideoOrder.Click, 188, 1),
                ).inOrder()
            assertThat(viewModel.uiState.value.totalVideoCount).isEqualTo(9)
            assertThat(viewModel.uiState.value.selectedTid).isEqualTo(188)
            assertThat(
                viewModel.uiState.value.videos
                    .single()
                    .aid,
            ).isEqualTo(3)
        }

    @Test
    fun `switch author isolates late videos and metadata and resets cursor`() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            coEvery { userRepository.getSpaceVideos(1L, any(), any(), any(), any()) } coAnswers {
                withContext(NonCancellable) { gate.await() }
                fakeVideoData(listOf(fakeVideo(100)), false)
            }
            coEvery { userRepository.getUserInfo(1) } coAnswers {
                withContext(NonCancellable) { gate.await() }
                UserSpaceInfo(1, "旧作者", "old", "old", 6, "old-banner", false)
            }
            coEvery { userRepository.getSpaceVideos(2L, any(), any(), any(), any()) } returns
                fakeVideoData(listOf(fakeVideo(200)), false)
            viewModel = createViewModel()
            viewModel.init(1)
            runCurrent()
            viewModel.init(2, "新作者")
            runCurrent()
            assertThat(
                viewModel.uiState.value.videos
                    .single()
                    .aid,
            ).isEqualTo(200)
            gate.complete(Unit)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.mid).isEqualTo(2)
            assertThat(viewModel.uiState.value.name).isEqualTo("新作者")
            assertThat(viewModel.uiState.value.topPhoto).isEmpty()
            assertThat(
                viewModel.uiState.value.videos
                    .single()
                    .aid,
            ).isEqualTo(200)
            coVerify { userRepository.getSpaceVideos(2L, any(), SpaceVideoPage(), any(), 0) }
        }

    @Test
    fun `refresh during in flight load starts new first page instead of being blocked by loading`() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } coAnswers {
                calls++
                if (calls == 1) {
                    withContext(NonCancellable) { gate.await() }
                    fakeVideoData(listOf(fakeVideo(1)), false)
                } else {
                    fakeVideoData(listOf(fakeVideo(2)), false)
                }
            }
            viewModel = createViewModel()
            viewModel.init(1)
            runCurrent()
            viewModel.refresh(1)
            runCurrent()
            assertThat(
                viewModel.uiState.value.videos
                    .single()
                    .aid,
            ).isEqualTo(2)
            gate.complete(Unit)
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.videos
                    .single()
                    .aid,
            ).isEqualTo(2)
            assertThat(calls).isEqualTo(2)
        }

    @Test
    fun `duplicate page fails and retries the same cursor without losing existing videos`() =
        runTest(testDispatcher) {
            val requestedPages = mutableListOf<Int>()
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } coAnswers {
                requestedPages += arg<SpaceVideoPage>(2).nextWebPageNumber
                when (requestedPages.size) {
                    1 -> fakeVideoData(listOf(fakeVideo(1)), true)
                    2 -> fakeVideoData(listOf(fakeVideo(1)), true).copy(page = SpaceVideoPage(nextWebPageNumber = 3))
                    else -> fakeVideoData(listOf(fakeVideo(2)), false)
                }
            }
            viewModel = createViewModel()
            viewModel.init(1)
            advanceUntilIdle()
            viewModel.loadVideos(1)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.error).isTrue()
            assertThat(
                viewModel.uiState.value.videos
                    .map { it.aid },
            ).containsExactly(1L)
            viewModel.loadVideos(1)
            advanceUntilIdle()
            assertThat(requestedPages).containsExactly(1, 2, 2).inOrder()
            assertThat(
                viewModel.uiState.value.videos
                    .map { it.aid },
            ).containsExactly(1L, 2L).inOrder()
            assertThat(viewModel.uiState.value.error).isFalse()
        }

    @Test
    fun `collection selection preserves namespaces and exits back to real category and order`() =
        runTest(testDispatcher) {
            val season = SpaceCollection(1, 7, SpaceCollectionKind.Season, "合集", "", 2)
            val series = season.copy(kind = SpaceCollectionKind.Series, title = "系列")
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } returns
                fakeVideoData(hasNext = false).copy(categories = listOf(SpaceCategory(188, "科技", 2)))
            coEvery { userRepository.getSpaceCollections(1, 1) } returns
                SpaceCollectionData(listOf(season, series), 2, false)
            coEvery { userRepository.getSpaceCollectionVideos(series, any()) } returns
                fakeVideoData(listOf(fakeVideo(700)), false)
            viewModel = createViewModel()
            viewModel.init(1)
            advanceUntilIdle()
            viewModel.selectCategory(188)
            advanceUntilIdle()
            viewModel.selectOrder(SpaceVideoOrder.Click)
            advanceUntilIdle()
            viewModel.loadCollections()
            advanceUntilIdle()
            viewModel.loadCollections()
            viewModel.selectCollection(series)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.selectedCollection).isEqualTo(series)
            assertThat(
                viewModel.uiState.value.videos
                    .single()
                    .aid,
            ).isEqualTo(700)
            viewModel.showAllVideos()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.selectedCollection).isNull()
            assertThat(viewModel.uiState.value.selectedTid).isEqualTo(188)
            assertThat(viewModel.uiState.value.order).isEqualTo(SpaceVideoOrder.Click)
            coVerify(exactly = 1) { userRepository.getSpaceCollectionVideos(series, SpaceVideoPage()) }
            coVerify(exactly = 1) { userRepository.getSpaceCollections(1, 1) }
            coVerify(
                exactly = 2,
            ) { userRepository.getSpaceVideos(1, SpaceVideoOrder.Click, SpaceVideoPage(), any(), 188) }
        }

    @Test
    fun `collection failure retries same page and author switch discards old directory`() =
        runTest(testDispatcher) {
            val collection = SpaceCollection(1, 9, SpaceCollectionKind.Season, "真实合集", "", 1)
            val pages = mutableListOf<Int>()
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } returns
                fakeVideoData(hasNext = false)
            coEvery { userRepository.getSpaceCollections(1, any()) } coAnswers {
                pages += secondArg<Int>()
                if (pages.size == 2) throw IOException("page2")
                if (pages.size == 1) {
                    SpaceCollectionData(listOf(collection), 2, true)
                } else {
                    SpaceCollectionData(emptyList(), 3, false)
                }
            }
            viewModel = createViewModel()
            viewModel.init(1)
            advanceUntilIdle()
            viewModel.loadCollections()
            advanceUntilIdle()
            viewModel.loadMoreCollections()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.collectionsError).isTrue()
            assertThat(viewModel.uiState.value.collections).containsExactly(collection)
            viewModel.loadCollections()
            advanceUntilIdle()
            assertThat(pages).containsExactly(1, 2, 2).inOrder()
            assertThat(viewModel.uiState.value.collectionsHasMore).isFalse()
            viewModel.init(2)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.collections).isEmpty()
            assertThat(viewModel.uiState.value.collectionsHasMore).isTrue()
        }

    @Test
    fun `order change rejects a late previous order page`() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            coEvery { userRepository.getSpaceVideos(any(), SpaceVideoOrder.PubDate, any(), any(), any()) } coAnswers {
                if (arg<SpaceVideoPage>(2).nextWebPageNumber == 1) {
                    fakeVideoData(listOf(fakeVideo(1)), true)
                } else {
                    withContext(NonCancellable) { gate.await() }
                    fakeVideoData(listOf(fakeVideo(2)), false)
                }
            }
            coEvery { userRepository.getSpaceVideos(any(), SpaceVideoOrder.Click, any(), any(), any()) } returns
                fakeVideoData(listOf(fakeVideo(300)), false)
            viewModel = createViewModel()
            viewModel.init(1)
            runCurrent()
            viewModel.loadVideos(1)
            runCurrent()
            viewModel.selectOrder(SpaceVideoOrder.Click)
            runCurrent()
            assertThat(
                viewModel.uiState.value.videos
                    .single()
                    .aid,
            ).isEqualTo(300)
            gate.complete(Unit)
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.videos
                    .map { it.aid },
            ).containsExactly(300L)
            assertThat(viewModel.uiState.value.error).isFalse()
            assertThat(viewModel.uiState.value.order).isEqualTo(SpaceVideoOrder.Click)
        }

    @Test
    fun `late collection directory cannot overwrite a different author`() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            val old = SpaceCollection(1, 7, SpaceCollectionKind.Season, "old", "", 1)
            val current = old.copy(mid = 2, title = "current")
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } returns
                fakeVideoData(hasNext = false)
            coEvery { userRepository.getSpaceCollections(1, 1) } coAnswers {
                withContext(NonCancellable) { gate.await() }
                SpaceCollectionData(listOf(old), 2, false)
            }
            coEvery { userRepository.getSpaceCollections(2, 1) } returns SpaceCollectionData(listOf(current), 2, false)
            viewModel = createViewModel()
            viewModel.init(1)
            runCurrent()
            viewModel.loadCollections()
            runCurrent()
            viewModel.init(2)
            viewModel.loadCollections()
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.collections).containsExactly(current)
            assertThat(viewModel.uiState.value.collectionsLoading).isFalse()
            assertThat(viewModel.uiState.value.collectionsError).isFalse()
        }

    @Test
    fun `banner supplement failure keeps primary profile visible and retry clears partial error`() =
        runTest(testDispatcher) {
            coEvery { userRepository.getSpaceVideos(any(), any(), any(), any(), any()) } returns
                fakeVideoData(hasNext = false)
            val info = UserSpaceInfo(1, "真实作者", "face", "sign", 4, "", false, bannerLoadFailed = true)
            coEvery { userRepository.getUserInfo(1) } returns info
            viewModel = createViewModel()
            viewModel.init(1)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.name).isEqualTo("真实作者")
            assertThat(viewModel.uiState.value.level).isEqualTo(4)
            assertThat(viewModel.uiState.value.profileError).isTrue()
            coEvery { userRepository.getUserInfo(1) } returns
                info.copy(topPhoto = "real-banner", bannerLoadFailed = false)
            viewModel.retryProfile()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.topPhoto).isEqualTo("real-banner")
            assertThat(viewModel.uiState.value.profileError).isFalse()
        }
}
