package dev.frost819.newbv.app.viewmodel.personal

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.FavoriteFolderData
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.biliapi.entity.FavoriteItem
import dev.frost819.newbv.biliapi.entity.FavoriteItemType
import dev.frost819.newbv.biliapi.entity.Upper
import dev.frost819.newbv.biliapi.entity.season.FollowingSeason
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonData
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonStatus
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.biliapi.entity.user.HistoryData
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.HistoryItemType
import dev.frost819.newbv.biliapi.entity.user.ToViewData
import dev.frost819.newbv.biliapi.entity.user.ToViewItem
import dev.frost819.newbv.biliapi.entity.user.ToViewItemType
import dev.frost819.newbv.biliapi.repositories.FavoriteRepository
import dev.frost819.newbv.biliapi.repositories.HistoryRepository
import dev.frost819.newbv.biliapi.repositories.SeasonRepository
import dev.frost819.newbv.biliapi.repositories.ToViewRepository
import dev.frost819.newbv.data.datastore.Prefs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File

/**
 * [PersonalViewModel] 的单元测试。
 *
 * 验证稍后再看、历史、收藏、追番四个 Tab 的数据加载、分页、刷新、筛选逻辑。
 * 使用 MockK mock 四个 Repository。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PersonalViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var toViewRepo: ToViewRepository
    private lateinit var historyRepo: HistoryRepository
    private lateinit var favoriteRepo: FavoriteRepository
    private lateinit var seasonRepo: SeasonRepository
    private lateinit var viewModel: PersonalViewModel

    companion object {
        private lateinit var testDataStore: DataStore<Preferences>

        @JvmStatic
        @BeforeAll
        fun initPrefs() {
            Prefs.resetForTesting()
            val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
            val file = File.createTempFile("test_personal_vm", ".preferences_pb")
            file.deleteOnExit()
            testDataStore =
                PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { file },
                )
            Prefs.init(testDataStore)
            Prefs.isLogin = true
        }

        @JvmStatic
        @AfterAll
        fun cleanup() {
        }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        Prefs.isLogin = true
        Prefs.uid = 1L
        toViewRepo = mockk()
        historyRepo = mockk()
        favoriteRepo = mockk()
        seasonRepo = mockk()
    }

    @AfterEach
    fun tearDown() {
        if (this::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun createViewModel(): PersonalViewModel {
        viewModel =
            PersonalViewModel(
                toViewRepository = toViewRepo,
                historyRepository = historyRepo,
                favoriteRepository = favoriteRepo,
                seasonRepository = seasonRepo,
            )
        return viewModel
    }

    private fun fakeToViewItem(
        aid: Long,
        progress: Int = 100,
        duration: Int = 300,
    ) = ToViewItem(
        oid = aid,
        bvid = "BV$aid",
        cid = aid * 10,
        kid = 0,
        epid = null,
        seasonId = null,
        title = "视频 $aid",
        cover = "http://example.com/cover.jpg",
        author = "UP主",
        mid = 100L,
        duration = duration,
        progress = progress,
        type = ToViewItemType.Archive,
    )

    private fun fakeToViewData(items: List<ToViewItem>) =
        ToViewData(
            cursor = 0,
            data = items,
        )

    private fun fakeHistoryItem(
        aid: Long,
        progress: Int = 100,
        duration: Int = 300,
    ) = HistoryItem(
        oid = aid,
        bvid = "BV$aid",
        cid = aid * 10,
        kid = 0,
        epid = null,
        seasonId = null,
        title = "历史 $aid",
        cover = "http://example.com/cover.jpg",
        author = "UP主",
        mid = 100L,
        duration = duration,
        progress = progress,
        type = HistoryItemType.Archive,
    )

    private fun fakeHistoryData(
        items: List<HistoryItem>,
        cursor: Long,
    ) = HistoryData(
        cursor = cursor,
        data = items,
    )

    private fun fakeFolder(
        id: Long,
        title: String = "收藏夹$id",
    ) = FavoriteFolderMetadata(
        id = id,
        fid = id,
        mid = 1L,
        title = title,
        cover = null,
        videoInThisFav = false,
        mediaCount = 10,
    )

    private fun fakeFavoriteItem(id: Long) =
        FavoriteItem(
            id = id,
            type = FavoriteItemType.Video,
            title = "收藏 $id",
            cover = "http://example.com/cover.jpg",
            intro = "",
            page = 1,
            duration = 300,
            upper = Upper(mid = 100L, name = "UP主", face = ""),
            link = "",
            pubtime = 0L,
            bvid = "BV$id",
        )

    private fun fakeFavoriteFolderData(
        items: List<FavoriteItem>,
        hasMore: Boolean,
    ) = FavoriteFolderData(
        info = fakeFolder(1),
        medias = items,
        hasMore = hasMore,
    )

    private fun fakeFollowingSeason(id: Int) =
        FollowingSeason(
            seasonId = id,
            title = "番剧 $id",
            cover = "http://example.com/cover.jpg",
        )

    private fun fakeFollowingSeasonData(
        items: List<FollowingSeason>,
        total: Int,
    ) = FollowingSeasonData(
        list = items,
        total = total,
    )

    @Test
    fun `account switch clears old pages and stale requests cannot restore them`() =
        runTest(testDispatcher) {
            val delayed = CompletableDeferred<HistoryData>()
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(listOf(fakeToViewItem(1)))
            coEvery { historyRepo.getHistories(any(), any()) } coAnswers {
                withContext(NonCancellable) { delayed.await() }
            }
            val vm = createViewModel()
            runCurrent()
            assertThat(vm.toViewItems).hasSize(1)

            val second = fakeHistoryData(listOf(fakeHistoryItem(2)), cursor = 0)
            coEvery { historyRepo.getHistories(0, any()) } returns second
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(emptyList())
            vm.onAccountChanged(2)
            assertThat(vm.toViewItems).isEmpty()
            vm.onAccountChanged(2)
            runCurrent()
            delayed.complete(fakeHistoryData(listOf(fakeHistoryItem(1)), cursor = 100))
            advanceUntilIdle()
            assertThat(vm.uiState.value.historyItems).isEqualTo(second.data)
            coVerify(exactly = 2) { historyRepo.getHistories(0, any()) }

            vm.onAccountChanged(0)
            assertThat(vm.uiState.value).isEqualTo(PersonalUiState())
            vm.onAccountChanged(2)
            advanceUntilIdle()
            assertThat(vm.uiState.value.historyItems).isEqualTo(second.data)
            coVerify(exactly = 3) { historyRepo.getHistories(0, any()) }
        }

    // region ToView

    @Test
    fun `loadToView loads items successfully`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1), fakeToViewItem(2))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.toViewItems).hasSize(2)
            assertThat(vm.uiState.value.toViewLoading).isFalse()
            assertThat(vm.uiState.value.toViewError).isFalse()
        }

    @Test
    fun `loadToView sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } throws RuntimeException("network error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.toViewItems).isEmpty()
            assertThat(vm.uiState.value.toViewError).isTrue()
            assertThat(vm.uiState.value.toViewLoading).isFalse()
        }

    @Test
    fun `delToView removes item from list`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1), fakeToViewItem(2))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)
            coEvery { toViewRepo.delToView(any(), any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.delToView(aid = 1)
            advanceUntilIdle()

            assertThat(vm.toViewItems).hasSize(1)
            assertThat(vm.toViewItems[0].oid).isEqualTo(2)
        }

    @Test
    fun `refreshToView clears and reloads`() =
        runTest(testDispatcher) {
            val items1 = listOf(fakeToViewItem(1))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items1)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.toViewItems).hasSize(1)

            val items2 = listOf(fakeToViewItem(3), fakeToViewItem(4))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items2)

            vm.refreshToView()
            advanceUntilIdle()

            assertThat(vm.toViewItems).hasSize(2)
            assertThat(vm.toViewItems[0].oid).isEqualTo(3)
        }

    // endregion

    // region History

    @Test
    fun `loadHistory loads items with cursor pagination`() =
        runTest(testDispatcher) {
            val items1 = listOf(fakeHistoryItem(1), fakeHistoryItem(2))
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(items1, cursor = 100)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).hasSize(2)
            assertThat(vm.uiState.value.historyHasMore).isTrue()
        }

    @Test
    fun `loadHistory stops when cursor is 0`() =
        runTest(testDispatcher) {
            val items = listOf(fakeHistoryItem(1))
            coEvery { historyRepo.getHistories(any(), any()) } returns fakeHistoryData(items, cursor = 0)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).hasSize(1)
            assertThat(vm.uiState.value.historyHasMore).isFalse()
        }

    @Test
    fun `loadHistory sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } throws RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).isEmpty()
            assertThat(vm.uiState.value.historyError).isTrue()
        }

    @Test
    fun `refreshHistory resets cursor and reloads`() =
        runTest(testDispatcher) {
            val items1 = listOf(fakeHistoryItem(1))
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(items1, cursor = 100)

            val vm = createViewModel()
            advanceUntilIdle()

            val items2 = listOf(fakeHistoryItem(2))
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(items2, cursor = 0)

            vm.refreshHistory()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).hasSize(1)
            assertThat(
                vm.uiState.value.historyItems[0]
                    .oid,
            ).isEqualTo(2)
            assertThat(vm.uiState.value.historyHasMore).isFalse()
        }

    // endregion

    // region Favorite

    @Test
    fun `loadFavoriteFolders loads folders and first folder items`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1), fakeFolder(2))
            val items = listOf(fakeFavoriteItem(10), fakeFavoriteItem(11))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(items, hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolders).hasSize(2)
            assertThat(vm.uiState.value.currentFolderId).isEqualTo(1)
            assertThat(vm.uiState.value.favoriteItems).hasSize(2)
        }

    @Test
    fun `loadFavoriteItems switches folder and loads new items`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1), fakeFolder(2))
            val items1 = listOf(fakeFavoriteItem(10))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(items1, hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.currentFolderId).isEqualTo(1)
            assertThat(vm.uiState.value.favoriteItems).hasSize(1)

            val items2 = listOf(fakeFavoriteItem(20), fakeFavoriteItem(21))
            coEvery { favoriteRepo.getFavoriteFolderData(2, any(), any(), any()) } returns
                fakeFavoriteFolderData(items2, hasMore = false)

            vm.loadFavoriteItems(2, forceRefresh = true)
            advanceUntilIdle()

            assertThat(vm.uiState.value.currentFolderId).isEqualTo(2)
            assertThat(vm.uiState.value.favoriteItems).hasSize(2)
            assertThat(
                vm.uiState.value.favoriteItems[0]
                    .id,
            ).isEqualTo(20)
        }

    @Test
    fun `loadFavoriteFolders sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } throws
                RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolders).isEmpty()
            assertThat(vm.uiState.value.favoriteError).isTrue()
        }

    // endregion

    // region FollowingSeason

    @Test
    fun `loadFollowingSeasons loads items with pagination`() =
        runTest(testDispatcher) {
            val seasons = listOf(fakeFollowingSeason(1), fakeFollowingSeason(2))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons, total = 5)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
            assertThat(vm.uiState.value.followingHasMore).isTrue()
        }

    @Test
    fun `loadFollowingSeasons stops when all loaded`() =
        runTest(testDispatcher) {
            val seasons = listOf(fakeFollowingSeason(1), fakeFollowingSeason(2))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons, total = 2)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
            assertThat(vm.uiState.value.followingHasMore).isFalse()
        }

    @Test
    fun `loadFollowingSeasons sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } throws
                RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).isEmpty()
            assertThat(vm.uiState.value.followingError).isTrue()
        }

    @Test
    fun `setFollowingFilter resets and reloads with new filter`() =
        runTest(testDispatcher) {
            val seasons1 = listOf(fakeFollowingSeason(1))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons1, total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(1)

            val seasons2 = listOf(fakeFollowingSeason(10), fakeFollowingSeason(11))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons2, total = 2)

            vm.setFollowingFilter(FollowingSeasonType.Cinema, FollowingSeasonStatus.Watching)
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingType).isEqualTo(FollowingSeasonType.Cinema)
            assertThat(vm.uiState.value.followingStatus).isEqualTo(FollowingSeasonStatus.Watching)
            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
        }

    // endregion

    // region refresh(tab)

    @Test
    fun `refresh dispatches to correct tab method`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)

            val vm = createViewModel()
            advanceUntilIdle()

            val newItems = listOf(fakeToViewItem(99))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(newItems)

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.ToView)
            advanceUntilIdle()

            assertThat(vm.toViewItems[0].oid).isEqualTo(99)
        }

    // endregion

    @Test
    fun `delToView with viewed true removes item from list`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1), fakeToViewItem(2))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)
            coEvery { toViewRepo.delToView(any(), any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.delToView(aid = 1, viewed = true)
            advanceUntilIdle()

            coVerify { toViewRepo.delToView(aid = 1, viewed = true, preferApiType = any()) }
            assertThat(vm.toViewItems).hasSize(1)
            assertThat(vm.toViewItems[0].oid).isEqualTo(2)
        }

    @Test
    fun `loadHistory is no-op when already loading`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(1)),
                    cursor = 100,
                )
            val vm = createViewModel()
            advanceUntilIdle()

            vm.loadHistory()
            advanceUntilIdle()

            coVerify(exactly = 2) { historyRepo.getHistories(any(), any()) }
        }

    @Test
    fun `loadHistory is no-op when hasMore is false`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(1)),
                    cursor = 0,
                )
            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyHasMore).isFalse()

            vm.loadHistory()
            advanceUntilIdle()

            coVerify(exactly = 1) { historyRepo.getHistories(any(), any()) }
        }

    @Test
    fun `loadFavoriteItems pagination loads multiple pages`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = true)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteItems).hasSize(1)

            vm.loadFavoriteItems(1)
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteItems).hasSize(2)
        }

    @Test
    fun `loadFavoriteItems filters non-video items`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            val videoItem = fakeFavoriteItem(10)
            val nonVideoItem = fakeFavoriteItem(11).copy(type = FavoriteItemType.Audio)
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                FavoriteFolderData(info = fakeFolder(1), medias = listOf(videoItem, nonVideoItem), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteItems).hasSize(1)
            assertThat(
                vm.uiState.value.favoriteItems[0]
                    .id,
            ).isEqualTo(10)
        }

    @Test
    fun `loadFavoriteItems failure sets error`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } throws RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteError).isTrue()
            assertThat(vm.uiState.value.favoriteLoading).isFalse()
        }

    @Test
    fun `refreshFavorite clears and reloads`() =
        runTest(testDispatcher) {
            val folders1 = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders1
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolders).hasSize(1)

            val folders2 = listOf(fakeFolder(2, "新收藏夹"))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders2
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(20)), hasMore = false)

            vm.refreshFavorite()
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.favoriteFolders[0]
                    .id,
            ).isEqualTo(2)
            assertThat(
                vm.uiState.value.favoriteItems[0]
                    .id,
            ).isEqualTo(20)
        }

    @Test
    fun `refreshFollowingSeasons clears and reloads`() =
        runTest(testDispatcher) {
            val seasons1 = listOf(fakeFollowingSeason(1))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons1, total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(1)

            val seasons2 = listOf(fakeFollowingSeason(10), fakeFollowingSeason(11))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons2, total = 2)

            vm.refreshFollowingSeasons()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
            assertThat(
                vm.uiState.value.followingSeasons[0]
                    .seasonId,
            ).isEqualTo(10)
        }

    @Test
    fun `loadFollowingSeasons is no-op when already loading`() =
        runTest(testDispatcher) {
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(1)), total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            vm.loadFollowingSeasons()
            advanceUntilIdle()

            coVerify(exactly = 1) { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `refresh History tab resets cursor and reloads`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(1)),
                    cursor = 100,
                )
            val vm = createViewModel()
            advanceUntilIdle()

            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(99)),
                    cursor = 0,
                )

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.History)
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.historyItems[0]
                    .oid,
            ).isEqualTo(99)
            assertThat(vm.uiState.value.historyHasMore).isFalse()
        }

    @Test
    fun `refresh Favorite tab clears and reloads`() =
        runTest(testDispatcher) {
            val folders1 = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders1
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            val folders2 = listOf(fakeFolder(2))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders2
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(20)), hasMore = false)

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.Favorite)
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.favoriteFolders[0]
                    .id,
            ).isEqualTo(2)
        }

    @Test
    fun `refresh FollowingSeason tab clears and reloads`() =
        runTest(testDispatcher) {
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(1)), total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(99)), total = 1)

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.FollowingSeason)
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.followingSeasons[0]
                    .seasonId,
            ).isEqualTo(99)
        }

    @Test
    fun `init does not load data when not logged in`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val vm = createViewModel()
            advanceUntilIdle()

            coVerify(exactly = 0) { toViewRepo.getToView(any(), any()) }
            coVerify(exactly = 0) { historyRepo.getHistories(any(), any()) }
            coVerify(exactly = 0) { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) }
            coVerify(exactly = 0) { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `loadToView is no-op when already loading`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } returns
                fakeToViewData(
                    listOf(fakeToViewItem(1)),
                )
            val vm = createViewModel()
            advanceUntilIdle()

            vm.loadToView()
            advanceUntilIdle()

            coVerify(exactly = 2) { toViewRepo.getToView(any(), any()) }
        }

    @Test
    fun `Cinema section requests real cinema type and clears previous cache`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(10)), total = 1)
            val vm = createViewModel()
            vm.selectFollowingSection(FollowingSeasonType.Cinema)
            assertThat(vm.uiState.value.followingSeasons).isEmpty()
            assertThat(vm.uiState.value.followingLoading).isTrue()
            advanceUntilIdle()
            assertThat(vm.uiState.value.followingSection).isEqualTo(FollowingSeasonType.Cinema)
            assertThat(vm.uiState.value.followingType).isEqualTo(FollowingSeasonType.Cinema)
            coVerify(exactly = 1) {
                seasonRepo.getFollowingSeasons(FollowingSeasonType.Cinema, FollowingSeasonStatus.All, 1, any(), any())
            }
            assertThat(
                vm.uiState.value.followingSeasons
                    .single()
                    .seasonId,
            ).isEqualTo(10)
        }

    @Test
    fun `old response cannot replace Cinema result and pagination resets`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val old = CompletableDeferred<FollowingSeasonData>()
            coEvery {
                seasonRepo.getFollowingSeasons(
                    FollowingSeasonType.Bangumi,
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } coAnswers
                {
                    withContext(NonCancellable) { old.await() }
                }
            coEvery { seasonRepo.getFollowingSeasons(FollowingSeasonType.Cinema, any(), 1, any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(10)), total = 2)
            coEvery { seasonRepo.getFollowingSeasons(FollowingSeasonType.Cinema, any(), 2, any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(20)), total = 2)
            val vm = createViewModel()
            vm.selectFollowingSection(FollowingSeasonType.Bangumi)
            runCurrent()
            vm.selectFollowingSection(FollowingSeasonType.Cinema)
            runCurrent()
            old.complete(fakeFollowingSeasonData(listOf(fakeFollowingSeason(1)), total = 1))
            advanceUntilIdle()
            assertThat(
                vm.uiState.value.followingSeasons
                    .map { it.seasonId },
            ).containsExactly(10)
            assertThat(vm.uiState.value.followingLoading).isFalse()
            vm.loadFollowingSeasons()
            advanceUntilIdle()
            assertThat(
                vm.uiState.value.followingSeasons
                    .map { it.seasonId },
            ).containsExactly(10, 20).inOrder()
            coVerify(exactly = 1) {
                seasonRepo.getFollowingSeasons(FollowingSeasonType.Cinema, FollowingSeasonStatus.All, 2, any(), any())
            }
        }

    @Test
    fun `late old failure cannot mark new Cinema result as error`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val old = CompletableDeferred<FollowingSeasonData>()
            coEvery {
                seasonRepo.getFollowingSeasons(
                    FollowingSeasonType.Bangumi,
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } coAnswers
                {
                    withContext(NonCancellable) { old.await() }
                }
            coEvery { seasonRepo.getFollowingSeasons(FollowingSeasonType.Cinema, any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(10)), total = 1)
            val vm = createViewModel()
            vm.selectFollowingSection(FollowingSeasonType.Bangumi)
            runCurrent()
            vm.selectFollowingSection(FollowingSeasonType.Cinema)
            runCurrent()
            old.completeExceptionally(IllegalStateException("old failed"))
            advanceUntilIdle()
            assertThat(vm.uiState.value.followingError).isFalse()
            assertThat(
                vm.uiState.value.followingSeasons
                    .single()
                    .seasonId,
            ).isEqualTo(10)
        }

    @Test
    fun `both sections keep every type and watch status filter`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(emptyList(), total = 0)
            val vm = createViewModel()
            for (type in FollowingSeasonType.entries) {
                for (status in FollowingSeasonStatus.entries) {
                    vm.setFollowingFilter(type, status)
                    advanceUntilIdle()
                    assertThat(vm.uiState.value.followingType).isEqualTo(type)
                    assertThat(vm.uiState.value.followingStatus).isEqualTo(status)
                    coVerify { seasonRepo.getFollowingSeasons(type, status, 1, any(), any()) }
                }
            }
        }

    @Test
    fun `FollowingCinema refresh changes actual type and reentry retains status only`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(emptyList(), total = 0)
            val vm = createViewModel()
            vm.setFollowingFilter(FollowingSeasonType.Bangumi, FollowingSeasonStatus.Watching)
            advanceUntilIdle()
            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.FollowingCinema)
            advanceUntilIdle()
            assertThat(vm.uiState.value.followingType).isEqualTo(FollowingSeasonType.Cinema)
            assertThat(vm.uiState.value.followingStatus).isEqualTo(FollowingSeasonStatus.Watching)
            vm.setFollowingFilter(FollowingSeasonType.Bangumi, FollowingSeasonStatus.Watched)
            advanceUntilIdle()
            vm.selectFollowingSection(FollowingSeasonType.Cinema)
            assertThat(vm.uiState.value.followingType).isEqualTo(FollowingSeasonType.Bangumi)
            vm.selectFollowingSection(FollowingSeasonType.Cinema, force = true)
            advanceUntilIdle()
            assertThat(vm.uiState.value.followingType).isEqualTo(FollowingSeasonType.Cinema)
            assertThat(vm.uiState.value.followingStatus).isEqualTo(FollowingSeasonStatus.Watched)
        }

    @Test
    fun `duplicate following page retries the failed page instead of skipping it`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), 1, any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(1)), total = 2)
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), 2, any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(1)), total = 2)
            val vm = createViewModel()
            vm.selectFollowingSection(FollowingSeasonType.Cinema)
            advanceUntilIdle()
            vm.loadFollowingSeasons()
            advanceUntilIdle()
            assertThat(vm.uiState.value.followingError).isTrue()
            assertThat(
                vm.uiState.value.followingSeasons
                    .map { it.seasonId },
            ).containsExactly(1)

            coEvery { seasonRepo.getFollowingSeasons(any(), any(), 2, any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(2)), total = 2)
            vm.loadFollowingSeasons()
            advanceUntilIdle()
            assertThat(vm.uiState.value.followingError).isFalse()
            assertThat(
                vm.uiState.value.followingSeasons
                    .map { it.seasonId },
            ).containsExactly(1, 2).inOrder()
            assertThat(vm.uiState.value.followingHasMore).isFalse()
            coVerify(exactly = 2) {
                seasonRepo.getFollowingSeasons(FollowingSeasonType.Cinema, any(), 2, any(), any())
            }
            coVerify(exactly = 0) { seasonRepo.getFollowingSeasons(any(), any(), 3, any(), any()) }
        }

    @Test
    fun `first favorite folder loads under immediate main dispatch`() =
        runTest(testDispatcher) {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            Prefs.isLogin = false
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(fakeFolder(1))
            coEvery {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 1,
                    pageSize = any(),
                    pageNumber = 1,
                    preferApiType = any(),
                )
            } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)
            val vm = createViewModel()
            vm.loadFavoriteFolders()

            assertThat(vm.uiState.value.favoriteError).isFalse()
            assertThat(vm.uiState.value.favoriteLoading).isFalse()
            assertThat(vm.uiState.value.currentFolderId).isEqualTo(1L)
            assertThat(
                vm.uiState.value.favoriteItems
                    .map { it.id },
            ).containsExactly(10L)
            coVerify(exactly = 1) {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 1,
                    pageSize = any(),
                    pageNumber = 1,
                    preferApiType = any(),
                )
            }
        }

    @Test
    fun `switching favorite folder during load ignores late old items and pagination`() =
        runTest(testDispatcher) {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            Prefs.isLogin = false
            val old = CompletableDeferred<FavoriteFolderData>()
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(fakeFolder(1), fakeFolder(2))
            coEvery {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 1,
                    pageSize = any(),
                    pageNumber = 1,
                    preferApiType = any(),
                )
            } coAnswers {
                withContext(NonCancellable) { old.await() }
            }
            coEvery {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 2,
                    pageSize = any(),
                    pageNumber = 1,
                    preferApiType = any(),
                )
            } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(20)), hasMore = true)
            coEvery {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 2,
                    pageSize = any(),
                    pageNumber = 2,
                    preferApiType = any(),
                )
            } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(21)), hasMore = false)
            val vm = createViewModel()
            vm.loadFavoriteFolders()
            vm.loadFavoriteItems(2, forceRefresh = true)
            old.complete(fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false))
            runCurrent()

            assertThat(vm.uiState.value.currentFolderId).isEqualTo(2L)
            assertThat(
                vm.uiState.value.favoriteItems
                    .map { it.id },
            ).containsExactly(20L)
            assertThat(vm.uiState.value.favoriteHasMore).isTrue()
            assertThat(vm.uiState.value.favoriteLoading).isFalse()
            vm.loadFavoriteItems(2)
            assertThat(
                vm.uiState.value.favoriteItems
                    .map { it.id },
            ).containsExactly(20L, 21L).inOrder()
            assertThat(vm.uiState.value.favoriteHasMore).isFalse()
            coVerify(exactly = 1) {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 2,
                    pageSize = any(),
                    pageNumber = 2,
                    preferApiType = any(),
                )
            }
        }

    @Test
    fun `late failed favorite folder cannot mark the selected folder as failed`() =
        runTest(testDispatcher) {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            Prefs.isLogin = false
            val old = CompletableDeferred<FavoriteFolderData>()
            coEvery {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 1,
                    pageSize = any(),
                    pageNumber = 1,
                    preferApiType = any(),
                )
            } coAnswers {
                withContext(NonCancellable) { old.await() }
            }
            coEvery {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 2,
                    pageSize = any(),
                    pageNumber = 1,
                    preferApiType = any(),
                )
            } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(20)), hasMore = false)
            val vm = createViewModel()
            vm.loadFavoriteItems(1)
            vm.loadFavoriteItems(2, forceRefresh = true)
            old.completeExceptionally(IllegalStateException("old folder failed"))
            runCurrent()

            assertThat(vm.uiState.value.currentFolderId).isEqualTo(2L)
            assertThat(
                vm.uiState.value.favoriteItems
                    .map { it.id },
            ).containsExactly(20L)
            assertThat(vm.uiState.value.favoriteError).isFalse()
            assertThat(vm.uiState.value.favoriteLoading).isFalse()
        }

    @Test
    fun `user toview refresh waits for its own empty response`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val vm = createViewModel()
            Prefs.isLogin = true
            val response = CompletableDeferred<ToViewData>()
            coEvery { toViewRepo.getToView(any(), any()) } coAnswers { response.await() }
            val refresh = async { vm.refreshForUser(dev.frost819.newbv.data.datastore.PersonalTopNavItem.ToView) }
            runCurrent()
            assertThat(refresh.isCompleted).isFalse()
            assertThat(vm.uiState.value.toViewLoading).isTrue()
            response.complete(fakeToViewData(emptyList()))
            runCurrent()
            assertThat(refresh.await()).isTrue()
            assertThat(vm.toViewItems).isEmpty()
            assertThat(vm.uiState.value.toViewLoading).isFalse()
        }

    @Test
    fun `user refresh returns false for actual failure and cancellation remains cancellation`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val vm = createViewModel()
            Prefs.isLogin = true
            coEvery { toViewRepo.getToView(any(), any()) } throws IllegalStateException("offline")
            assertThat(vm.refreshForUser(dev.frost819.newbv.data.datastore.PersonalTopNavItem.ToView)).isFalse()
            assertThat(vm.uiState.value.toViewError).isTrue()
            val response = CompletableDeferred<ToViewData>()
            coEvery { toViewRepo.getToView(any(), any()) } coAnswers { response.await() }
            val refresh = async { vm.refreshForUser(dev.frost819.newbv.data.datastore.PersonalTopNavItem.ToView) }
            runCurrent()
            refresh.cancel()
            runCurrent()
            assertThat(refresh.isCancelled).isTrue()
            assertThat(vm.uiState.value.toViewLoading).isFalse()
            assertThat(vm.uiState.value.toViewError).isFalse()
        }

    @Test
    fun `user favorite refresh retains the selected folder rather than reloading the first one`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val vm = createViewModel()
            Prefs.isLogin = true
            coEvery {
                favoriteRepo.getFavoriteFolderData(mediaId = 7, pageSize = any(), pageNumber = 1, preferApiType = any())
            } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(7)), false)
            vm.loadFavoriteItems(7, forceRefresh = true)
            runCurrent()
            val response = CompletableDeferred<FavoriteFolderData>()
            coEvery {
                favoriteRepo.getFavoriteFolderData(mediaId = 7, pageSize = any(), pageNumber = 1, preferApiType = any())
            } coAnswers { response.await() }
            val refresh = async { vm.refreshForUser(dev.frost819.newbv.data.datastore.PersonalTopNavItem.Favorite) }
            runCurrent()
            assertThat(refresh.isCompleted).isFalse()
            assertThat(vm.uiState.value.currentFolderId).isEqualTo(7L)
            response.complete(fakeFavoriteFolderData(emptyList(), false))
            runCurrent()
            assertThat(refresh.await()).isTrue()
            assertThat(vm.uiState.value.currentFolderId).isEqualTo(7L)
            coVerify(exactly = 0) {
                favoriteRepo.getAllFavoriteFolderMetadataList(
                    mid = any(),
                    type = any(),
                    rid = any(),
                    preferApiType = any(),
                )
            }
        }

    @Test
    fun `user following refresh preserves actual type status and section`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val vm = createViewModel()
            Prefs.isLogin = true
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(emptyList(), 0)
            vm.setFollowingFilter(FollowingSeasonType.Cinema, FollowingSeasonStatus.Watching)
            runCurrent()
            assertThat(vm.refreshForUser(dev.frost819.newbv.data.datastore.PersonalTopNavItem.FollowingSeason)).isTrue()
            val state = vm.uiState.value
            assertThat(state.followingSection).isEqualTo(FollowingSeasonType.Bangumi)
            assertThat(state.followingType).isEqualTo(FollowingSeasonType.Cinema)
            assertThat(state.followingStatus).isEqualTo(FollowingSeasonStatus.Watching)
            coVerify(exactly = 2) {
                seasonRepo.getFollowingSeasons(
                    FollowingSeasonType.Cinema,
                    FollowingSeasonStatus.Watching,
                    1,
                    any(),
                    any(),
                )
            }
        }

    @Test
    fun `user history refresh isolates an already pending pagination response`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val vm = createViewModel()
            Prefs.isLogin = true
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(listOf(fakeHistoryItem(1)), 100)
            vm.loadHistory()
            runCurrent()
            val old = CompletableDeferred<HistoryData>()
            coEvery { historyRepo.getHistories(100, any()) } coAnswers { withContext(NonCancellable) { old.await() } }
            vm.loadHistory()
            runCurrent()
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(listOf(fakeHistoryItem(2)), 0)
            assertThat(vm.refreshForUser(dev.frost819.newbv.data.datastore.PersonalTopNavItem.History)).isTrue()
            old.complete(fakeHistoryData(listOf(fakeHistoryItem(9)), 200))
            runCurrent()
            assertThat(
                vm.uiState.value.historyItems
                    .map { it.oid },
            ).containsExactly(2L)
            assertThat(vm.uiState.value.historyHasMore).isFalse()
        }
}
