package dev.frost819.newbv.app.viewmodel.player

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.MutableState
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.RelatedPlaybackResolution
import dev.frost819.newbv.app.data.VideoInfoRepository
import dev.frost819.newbv.app.data.VideoSharedState
import dev.frost819.newbv.app.entity.player.VideoAspectRatio
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.action.player.MediaProfileSettingAction
import dev.frost819.newbv.app.ui.state.VideoInteractionAction
import dev.frost819.newbv.app.ui.state.player.MediaProfileState
import dev.frost819.newbv.app.ui.state.player.PlaybackSource
import dev.frost819.newbv.app.ui.state.player.PlayerState
import dev.frost819.newbv.app.ui.state.player.PlayerUiEffect
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.ui.state.player.SeekerState
import dev.frost819.newbv.app.util.PlayerConstants
import dev.frost819.newbv.app.util.VideoCapabilityProvider
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.DashAudio
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.entity.WidevineInit
import dev.frost819.newbv.biliapi.entity.course.CourseAuthor
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CourseEpisode
import dev.frost819.newbv.biliapi.entity.course.CourseProgress
import dev.frost819.newbv.biliapi.entity.user.Author
import dev.frost819.newbv.biliapi.entity.video.HeartbeatVideoType
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.entity.video.VideoDetail
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.CoinRepository
import dev.frost819.newbv.biliapi.repositories.CourseRepository
import dev.frost819.newbv.biliapi.repositories.FavoriteRepository
import dev.frost819.newbv.biliapi.repositories.LikeRepository
import dev.frost819.newbv.biliapi.repositories.OneClickTripleActionRepository
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.danmaku.config.DanmakuState
import dev.frost819.newbv.data.datastore.ActionAfterPlay
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.PlaySpeed
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.Resolution
import dev.frost819.newbv.data.datastore.VideoCodec
import dev.frost819.newbv.player.AbstractVideoPlayer
import dev.frost819.newbv.player.CdnSelector
import dev.frost819.newbv.player.ProvisionResult
import dev.frost819.newbv.player.VideoPlayerListener
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.WidevinePlaybackException
import dev.frost819.newbv.player.WidevineTracks
import dev.frost819.newbv.player.impl.exo.ExoMediaPlayer
import dev.frost819.newbv.player.impl.exo.ExoPlayerFactory
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/**
 * [PlayerViewModel] 的单元测试。
 *
 * 验证播放器状态管理、播放控制、切集逻辑、播放结束动作、
 * 监听器回调等核心功能。
 *
 * 使用 MockK mock 所有 Repository 和播放器实例，
 * Prefs 通过 mockkObject 模拟。videoPlayer 和 videoPlayerListener
 * 通过反射设置/获取（因为它们有 private setter / 是 private 字段）。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var videoPlayRepository: VideoPlayRepository
    private lateinit var videoInfoRepository: VideoInfoRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var exoPlayerFactory: ExoPlayerFactory
    private lateinit var videoCapabilityProvider: VideoCapabilityProvider
    private lateinit var likeRepository: LikeRepository
    private lateinit var coinRepository: CoinRepository
    private lateinit var favoriteRepository: FavoriteRepository
    private lateinit var oneClickTripleActionRepository: OneClickTripleActionRepository
    private lateinit var cdnSelector: CdnSelector
    private lateinit var courseRepository: CourseRepository
    private lateinit var viewModel: PlayerViewModel
    private lateinit var mockPlayer: AbstractVideoPlayer

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        videoPlayRepository = mockk(relaxed = true)
        videoInfoRepository = mockk(relaxed = true)
        authRepository = mockk(relaxed = true)
        exoPlayerFactory = mockk()
        videoCapabilityProvider = mockk()
        every { videoCapabilityProvider.isDecodable(any()) } returns true
        likeRepository = mockk(relaxed = true)
        coinRepository = mockk(relaxed = true)
        favoriteRepository = mockk(relaxed = true)
        oneClickTripleActionRepository = mockk(relaxed = true)
        cdnSelector = mockk(relaxed = true)
        courseRepository = mockk(relaxed = true)
        every { courseRepository.localProgress } returns MutableStateFlow<Map<Long, CourseProgress>>(emptyMap())

        mockkObject(Prefs)
        every { Prefs.apiType } returns DataApiType.Web
        every { Prefs.defaultQuality } returns Resolution.R1080P
        every { Prefs.defaultVideoCodec } returns VideoCodec.AVC
        every { Prefs.defaultAudio } returns Audio.A192K
        every { Prefs.incognitoMode } returns true
        every { Prefs.actionAfterPlay } returns ActionAfterPlay.Pause
        every { Prefs.continuousEpisodes } returns true
        every { Prefs.continuousCollections } returns true
        every { Prefs.continuousRecommendations } returns true
        every { Prefs.defaultPlaySpeed } returns PlaySpeed.X1
        every { Prefs.rememberPlaySpeed } returns false
        every { Prefs.lastPlaySpeed } returns 1f
        every { Prefs.lastPlaySpeed = any() } returns Unit
        every { Prefs.enableFfmpegAudioRenderer } returns false
        every { Prefs.enableSoftwareVideoDecoder } returns false
        every { Prefs.autoSelectCdn } returns false
        every { Prefs.widevineProvisioning } returns "auto"
        every { Prefs.filterAbove60Fps } returns false
        every { Prefs.filterAbove30Fps } returns false
        every { Prefs.showPlayerDebugInfo } returns false
        every { Prefs.showPlayerDebugInfo = any() } returns Unit

        mockPlayer = mockk(relaxed = true)

        every { videoInfoRepository.videoDetail } returns MutableStateFlow<VideoDetail?>(null)
        every { videoInfoRepository.videoList } returns MutableStateFlow<List<VideoListItem>>(emptyList())
        every { videoInfoRepository.relatedVideos } returns MutableStateFlow<List<RelatedVideo>>(emptyList())
        every { videoInfoRepository.videoSharedState } returns MutableStateFlow<VideoSharedState?>(null)

        viewModel =
            PlayerViewModel(
                videoPlayRepository = videoPlayRepository,
                videoInfoRepository = videoInfoRepository,
                authRepository = authRepository,
                exoPlayerFactory = exoPlayerFactory,
                videoCapabilityProvider = videoCapabilityProvider,
                likeRepository = likeRepository,
                coinRepository = coinRepository,
                favoriteRepository = favoriteRepository,
                oneClickTripleActionRepository = oneClickTripleActionRepository,
                cdnSelector = cdnSelector,
                courseRepository = courseRepository,
            )
    }

    @AfterEach
    fun tearDown() {
        if (this::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        unmockkObject(Prefs)
        Dispatchers.resetMain()
    }

    @Test
    fun `player like shows progress ignores repeated input and emits success`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10L) }
            every { authRepository.mid } returns 1L
            coEvery { favoriteRepository.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(
                    dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata(
                        id = 1L,
                        fid = 1L,
                        mid = 1L,
                        title = "默认收藏夹",
                        cover = null,
                        videoInThisFav = false,
                        mediaCount = 0,
                    ),
                )
            coEvery { likeRepository.updateVideoLiked(any(), any(), any(), any()) } coAnswers {
                delay(500)
                Unit
            }
            viewModel.uiEffect.test {
                viewModel.toggleVideoLike()
                assertThat(
                    viewModel.uiState.value.pendingInteraction
                        ?.action,
                ).isEqualTo(VideoInteractionAction.Like)
                viewModel.toggleVideoLike()
                runCurrent()
                coVerify(exactly = 1) { likeRepository.updateVideoLiked(any(), any(), any(), any()) }
                expectNoEvents()
                advanceTimeBy(500)
                runCurrent()
                assertThat((awaitItem() as PlayerUiEffect.ShowToast).message).isEqualTo("已点赞")
                runCurrent()
                coVerify(exactly = 1) { videoInfoRepository.refreshVideoStatistics(10L) }
                assertThat(viewModel.uiState.value.pendingInteraction).isNull()
            }
        }

    @Test
    fun `player coin shows progress ignores repeated input and emits success`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10L) }
            every { authRepository.mid } returns 1L
            coEvery { favoriteRepository.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(
                    dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata(
                        id = 1L,
                        fid = 1L,
                        mid = 1L,
                        title = "默认收藏夹",
                        cover = null,
                        videoInThisFav = false,
                        mediaCount = 0,
                    ),
                )
            coEvery { coinRepository.sendVideoCoin(any(), any(), any(), any()) } coAnswers {
                delay(500)
                Unit
            }
            viewModel.uiEffect.test {
                viewModel.sendVideoCoin()
                assertThat(
                    viewModel.uiState.value.pendingInteraction
                        ?.action,
                ).isEqualTo(VideoInteractionAction.Coin)
                viewModel.sendVideoCoin()
                runCurrent()
                coVerify(exactly = 1) { coinRepository.sendVideoCoin(any(), any(), any(), any()) }
                expectNoEvents()
                advanceTimeBy(500)
                runCurrent()
                assertThat((awaitItem() as PlayerUiEffect.ShowToast).message).isEqualTo("投币成功")
                runCurrent()
                coVerify(exactly = 1) { videoInfoRepository.refreshVideoStatistics(10L) }
                assertThat(viewModel.uiState.value.pendingInteraction).isNull()
            }
        }

    @Test
    fun `player favorite shows progress ignores repeated input and emits success`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10L) }
            every { authRepository.mid } returns 1L
            coEvery { favoriteRepository.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(
                    dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata(
                        id = 1L,
                        fid = 1L,
                        mid = 1L,
                        title = "默认收藏夹",
                        cover = null,
                        videoInThisFav = false,
                        mediaCount = 0,
                    ),
                )
            coEvery { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) } coAnswers
                {
                    delay(500)
                    Unit
                }
            viewModel.uiEffect.test {
                viewModel.toggleVideoFavorite()
                assertThat(
                    viewModel.uiState.value.pendingInteraction
                        ?.action,
                ).isEqualTo(VideoInteractionAction.Favorite)
                viewModel.toggleVideoFavorite()
                runCurrent()
                coVerify(exactly = 1) { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) }
                expectNoEvents()
                advanceTimeBy(500)
                runCurrent()
                assertThat((awaitItem() as PlayerUiEffect.ShowToast).message).isEqualTo("已收藏")
                runCurrent()
                coVerify(exactly = 1) { videoInfoRepository.refreshVideoStatistics(10L) }
                assertThat(viewModel.uiState.value.pendingInteraction).isNull()
            }
        }

    @Test
    fun `favorite without default folder reports failure without mutation or shared success`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10L) }
            every { authRepository.mid } returns 1L
            coEvery { favoriteRepository.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                emptyList()
            viewModel.uiEffect.test {
                viewModel.toggleVideoFavorite()
                runCurrent()
                val effect = awaitItem() as PlayerUiEffect.ShowToast
                assertThat(effect.message).contains("未找到默认收藏夹")
            }
            coVerify(exactly = 0) { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) }
            verify(exactly = 0) { videoInfoRepository.updateVideoActionState(aid = 10L, favorited = any()) }
        }

    @Test
    fun `favorite API failure leaves shared action state unchanged`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10L) }
            every { authRepository.mid } returns 1L
            coEvery { favoriteRepository.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(
                    dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata(
                        id = 1L,
                        fid = 1L,
                        mid = 1L,
                        title = "默认收藏夹",
                        cover = null,
                        videoInThisFav = false,
                        mediaCount = 0,
                    ),
                )
            coEvery { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) } throws
                IOException("offline")
            viewModel.uiEffect.test {
                viewModel.toggleVideoFavorite()
                runCurrent()
                assertThat((awaitItem() as PlayerUiEffect.ShowToast).message).contains("收藏失败")
            }
            verify(exactly = 0) { videoInfoRepository.updateVideoActionState(aid = 10L, favorited = any()) }
        }

    private fun favoriteFolder(
        id: Long,
        selected: Boolean = false,
    ) = dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata(
        id = id,
        fid = id,
        mid = 1L,
        title = "收藏夹 $id",
        cover = null,
        videoInThisFav = selected,
        mediaCount = 0,
    )

    private fun prepareFavoriteFolders(selected: Boolean = false) {
        updateUiState { it.copy(aid = 10L) }
        every { authRepository.mid } returns 1L
        coEvery { favoriteRepository.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
            listOf(favoriteFolder(1L, selected), favoriteFolder(2L), favoriteFolder(3L))
        viewModel.loadVideoFavoriteFolders()
    }

    @Test
    fun `favorite picker loads actual membership without writing on cancel`() =
        runPlayerTest {
            prepareFavoriteFolders(selected = true)
            runCurrent()
            assertThat(viewModel.uiState.value.videoFavoriteFolderIds).containsExactly(1L)
            coVerify { favoriteRepository.getAllFavoriteFolderMetadataList(mid = 1L, rid = 10L, preferApiType = any()) }
            coVerify(exactly = 0) { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) }
        }

    @Test
    fun `favorite picker selects non default and multiple folders by difference`() =
        runPlayerTest {
            prepareFavoriteFolders(selected = true)
            runCurrent()
            viewModel.updateVideoFavoriteFolders(listOf(2L, 3L))
            runCurrent()
            coVerify { favoriteRepository.updateVideoToFavoriteFolder(10L, listOf(2L, 3L), listOf(1L), any()) }
            assertThat(viewModel.uiState.value.videoFavoriteFolderIds).containsExactly(2L, 3L)
            assertThat(viewModel.uiState.value.favoriteSaveGeneration).isEqualTo(1)
            verify { videoInfoRepository.updateVideoActionState(aid = 10L, favorited = true) }
        }

    @Test
    fun `favorite picker removes all folders when selection is empty`() =
        runPlayerTest {
            prepareFavoriteFolders(selected = true)
            runCurrent()
            viewModel.updateVideoFavoriteFolders(emptyList())
            runCurrent()
            coVerify { favoriteRepository.updateVideoToFavoriteFolder(10L, emptyList(), listOf(1L), any()) }
            assertThat(viewModel.uiState.value.videoFavoriteFolderIds).isEmpty()
            verify { videoInfoRepository.updateVideoActionState(aid = 10L, favorited = false) }
        }

    @Test
    fun `favorite picker ignores missing folders and changed account`() =
        runPlayerTest {
            prepareFavoriteFolders()
            runCurrent()
            viewModel.updateVideoFavoriteFolders(listOf(999))
            every { authRepository.mid } returns 2L
            viewModel.updateVideoFavoriteFolders(listOf(1))
            runCurrent()
            coVerify(exactly = 0) { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) }
        }

    @Test
    fun `favorite picker unchanged selection closes without writing`() =
        runPlayerTest {
            prepareFavoriteFolders(selected = true)
            runCurrent()
            viewModel.updateVideoFavoriteFolders(listOf(1L))
            runCurrent()
            assertThat(viewModel.uiState.value.favoriteSaveGeneration).isEqualTo(1)
            coVerify(exactly = 0) { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) }
        }

    @Test
    fun `favorite picker failed save preserves confirmed membership and panel`() =
        runPlayerTest {
            prepareFavoriteFolders(selected = true)
            runCurrent()
            coEvery { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) } throws
                IOException("offline")
            viewModel.updateVideoFavoriteFolders(listOf(2L))
            runCurrent()
            assertThat(viewModel.uiState.value.videoFavoriteFolderIds).containsExactly(1L)
            assertThat(viewModel.uiState.value.favoriteSaveGeneration).isEqualTo(0)
            assertThat(viewModel.uiState.value.favoriteFoldersError).isNull()
            verify(exactly = 0) { videoInfoRepository.updateVideoActionState(aid = 10L, favorited = any()) }
        }

    @Test
    fun `favorite picker stale load does not overwrite new video folders`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10L) }
            every { authRepository.mid } returns 1L
            coEvery { favoriteRepository.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } coAnswers {
                if (thirdArg<Long?>() == 10L) {
                    delay(500)
                    listOf(favoriteFolder(1L, true))
                } else {
                    listOf(favoriteFolder(2L, true))
                }
            }
            viewModel.loadVideoFavoriteFolders()
            runCurrent()
            updateUiState { it.copy(aid = 20L) }
            viewModel.loadVideoFavoriteFolders()
            runCurrent()
            advanceTimeBy(500)
            runCurrent()
            assertThat(viewModel.uiState.value.videoFavoriteFolderIds).containsExactly(2L)
            assertThat(
                viewModel.uiState.value.favoriteFolders
                    .map { it.id },
            ).containsExactly(2L)
        }

    @Test
    fun `favorite picker stale save does not change new video state`() =
        runPlayerTest {
            prepareFavoriteFolders(selected = true)
            runCurrent()
            coEvery { favoriteRepository.updateVideoToFavoriteFolder(any(), any(), any(), any()) } coAnswers
                { delay(500) }
            viewModel.updateVideoFavoriteFolders(listOf(2L))
            runCurrent()
            updateUiState { it.copy(aid = 20L) }
            viewModel.loadVideoFavoriteFolders()
            runCurrent()
            advanceTimeBy(500)
            runCurrent()
            assertThat(viewModel.uiState.value.videoFavoriteFolderIds).containsExactly(1L)
            assertThat(viewModel.uiState.value.favoriteSaveGeneration).isEqualTo(0)
            verify(exactly = 0) { videoInfoRepository.updateVideoActionState(aid = 10L, favorited = any()) }
        }

    // ── Helpers ──────────────────────────────────────────────

    // 在 runTest 自己等待协程结束之前清理 VM；JUnit AfterEach 对断言失败后的无限轮询来得太晚。
    private fun runPlayerTest(block: suspend TestScope.() -> Unit) =
        runTest(testDispatcher) {
            try {
                block()
            } finally {
                viewModel.viewModelScope.cancel()
            }
        }

    /**
     * Set the videoPlayer field via reflection.
     *
     * videoPlayer is `var by mutableStateOf(null) private set`,
     * so we access the Compose delegate field and set its value directly.
     */
    private fun setVideoPlayer(player: AbstractVideoPlayer?) {
        val field = PlayerViewModel::class.java.getDeclaredField("videoPlayer${'$'}delegate")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val delegate = field.get(viewModel) as MutableState<AbstractVideoPlayer?>
        delegate.value = player
    }

    /**
     * Get the private videoPlayerListener field via reflection.
     *
     * The listener is a `private val` anonymous object implementing [VideoPlayerListener].
     */
    private fun getVideoPlayerListener(): VideoPlayerListener {
        val field = PlayerViewModel::class.java.getDeclaredField("videoPlayerListener")
        field.isAccessible = true
        return field.get(viewModel) as VideoPlayerListener
    }

    /**
     * Update _uiState directly via reflection, for test setup.
     */
    private fun updateUiState(transform: (PlayerUiState) -> PlayerUiState) {
        val field = PlayerViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val state = field.get(viewModel) as MutableStateFlow<PlayerUiState>
        state.value = transform(state.value)
    }

    // ── init tests ───────────────────────────────────────────

    @Test
    fun `init sets uiState with correct values`() {
        updateUiState { it.copy(videoHeight = 2160, videoWidth = 3840) }
        // init's state update is synchronous; no runTest needed to avoid
        // the infinite clock updater coroutine hanging runTest's scheduler drain
        viewModel.init(
            aid = 100L,
            cid = 200L,
            epid = 300,
            title = "Test Video",
            lastPlayed = 60,
            authorMid = 999L,
            authorName = "TestUP",
        )

        val state = viewModel.uiState.value
        assertThat(state.aid).isEqualTo(100L)
        assertThat(state.cid).isEqualTo(200L)
        assertThat(state.epid).isEqualTo(300)
        assertThat(state.title).isEqualTo("Test Video")
        assertThat(state.lastPlayed).isEqualTo(60)
        assertThat(state.isPgc).isTrue()
        assertThat(state.authorMid).isEqualTo(999L)
        assertThat(state.authorName).isEqualTo("TestUP")
        assertThat(state.videoHeight).isEqualTo(0)
        assertThat(state.videoWidth).isEqualTo(0)
    }

    @Test
    fun `init with zero epid sets epid to null`() {
        viewModel.init(
            aid = 1L,
            cid = 2L,
            epid = 0,
            title = "Test",
            lastPlayed = 0,
            authorName = "UP",
        )

        assertThat(viewModel.uiState.value.epid).isNull()
    }

    @Test
    fun `init with null epid keeps epid null`() {
        viewModel.init(
            aid = 1L,
            cid = 2L,
            epid = null,
            title = "Test",
            lastPlayed = 0,
            authorName = "UP",
        )

        assertThat(viewModel.uiState.value.epid).isNull()
    }

    // ── togglePlayPause tests ────────────────────────────────

    @Test
    fun `togglePlayPause pauses when playing`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.isPlaying } returns true

            viewModel.togglePlayPause()

            verify { mockPlayer.pause() }
        }

    @Test
    fun `togglePlayPause starts when paused`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.isPlaying } returns false

            viewModel.togglePlayPause()

            verify { mockPlayer.start() }
        }

    @Test
    fun `togglePlayPause does nothing when player is null`() =
        runPlayerTest {
            viewModel.togglePlayPause()
        }

    // ── seekToTime test ──────────────────────────────────────

    @Test
    fun `seekToTime updates seekerState`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)

            viewModel.seekToTime(5000L)

            verify { mockPlayer.seekTo(5000L) }
            assertThat(viewModel.seekerState.value.currentTime).isEqualTo(5000L)
        }

    // ── backToStart test ─────────────────────────────────────

    @Test
    fun `backToStart seeks to 0 and clears showBackToStart`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            updateUiState { it.copy(showBackToStart = true) }

            viewModel.backToStart()

            verify { mockPlayer.seekTo(0) }
            assertThat(viewModel.uiState.value.showBackToStart).isFalse()
        }

    // ── playNewVideo tests ──────────────────────────────────

    @Test
    fun `playNewVideo clears playData and resets UI state`() =
        runPlayerTest {
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } coAnswers {
                delay(Long.MAX_VALUE)
                error("unreachable")
            }

            updateUiState { it.copy(videoHeight = 2160, videoWidth = 3840) }
            viewModel.playNewVideo(VideoListItem(aid = 10, cid = 20, title = "New Video"))

            val state = viewModel.uiState.value
            assertThat(state.aid).isEqualTo(10L)
            assertThat(state.cid).isEqualTo(20L)
            assertThat(state.title).isEqualTo("New Video")
            assertThat(state.isBuffering).isTrue()
            assertThat(state.availableQuality).isEmpty()
            assertThat(state.videoShot).isNull()
            assertThat(state.lastPlayed).isEqualTo(0)
            assertThat(state.videoHeight).isEqualTo(0)
            assertThat(state.videoWidth).isEqualTo(0)
        }

    @Test
    fun `playNewVideo emits videoSwitchEvent`() =
        runPlayerTest {
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } coAnswers {
                delay(Long.MAX_VALUE)
                error("unreachable")
            }

            viewModel.videoSwitchEvent.test {
                viewModel.playNewVideo(VideoListItem(aid = 10, cid = 20, title = "New Video"))
                advanceUntilIdle()

                val event = awaitItem()
                assertThat(event.aid).isEqualTo(10L)
                assertThat(event.cid).isEqualTo(20L)
            }
        }

    @Test
    fun `playNewVideo pauses old player`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } coAnswers {
                delay(Long.MAX_VALUE)
                error("unreachable")
            }

            viewModel.playNewVideo(VideoListItem(aid = 10, cid = 20, title = "New"))

            verify { mockPlayer.pause() }
        }

    // ── online watching polling tests ────────────────────────

    /**
     * 初始化 ViewModel 并进入播放会话（会启动时钟与在线人数观察者任务）。
     */
    private fun initSession(
        aid: Long,
        cid: Long,
    ) {
        viewModel.init(
            aid = aid,
            cid = cid,
            epid = null,
            title = "Video",
            lastPlayed = 0,
            authorMid = 1L,
            authorName = "UP",
        )
    }

    @Test
    fun `init fetches online watching immediately when cid ready`() =
        runPlayerTest {
            coEvery { videoInfoRepository.getOnlineWatchingText(any(), any(), any()) } returns "9.4万+"

            initSession(aid = 10, cid = 20)
            runCurrent()

            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("9.4万+")
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `online watching refreshes periodically every 60s`() =
        runPlayerTest {
            var calls = 0
            coEvery { videoInfoRepository.getOnlineWatchingText(any(), any(), any()) } coAnswers {
                calls++
                "count$calls"
            }

            initSession(aid = 10, cid = 20)
            runCurrent()
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("count1")

            advanceTimeBy(60_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("count2")

            advanceTimeBy(60_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("count3")
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `online watching keeps previous text on refresh failure`() =
        runPlayerTest {
            var calls = 0
            coEvery { videoInfoRepository.getOnlineWatchingText(any(), any(), any()) } coAnswers {
                calls++
                if (calls == 1) "9.4万+" else throw RuntimeException("network error")
            }

            initSession(aid = 10, cid = 20)
            runCurrent()
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("9.4万+")

            advanceTimeBy(60_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("9.4万+")
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `playNewVideo clears online watching then refetches for new cid instantly`() =
        runPlayerTest {
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } coAnswers {
                delay(Long.MAX_VALUE)
                error("unreachable")
            }
            var calls = 0
            coEvery { videoInfoRepository.getOnlineWatchingText(any(), any(), any()) } coAnswers {
                calls++
                "count$calls"
            }

            initSession(aid = 10, cid = 20)
            runCurrent()
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("count1")

            // 切集时同步清空旧文案；cid 变化触发观察者立即拉取，无需等待刷新周期
            viewModel.playNewVideo(VideoListItem(aid = 11, cid = 21, title = "Second"))
            assertThat(viewModel.uiState.value.onlineWatching).isEmpty()

            runCurrent()
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("count2")

            // 验证第二次请求使用的是新视频的 aid/cid
            coVerify {
                videoInfoRepository.getOnlineWatchingText(aid = 11L, cid = 21L, preferApiType = any())
            }
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `online watching skips fetch while cid not ready and fetches once it becomes valid`() =
        runPlayerTest {
            var calls = 0
            coEvery { videoInfoRepository.getOnlineWatchingText(any(), any(), any()) } coAnswers {
                calls++
                "text$calls"
            }

            initSession(aid = 10, cid = 0)
            runCurrent()
            advanceTimeBy(6_000L)
            runCurrent()
            assertThat(calls).isEqualTo(0)

            // 详情返回、cid 就绪 → 立即拉取（无固定等待）
            updateUiState { it.copy(cid = 20L) }
            runCurrent()

            assertThat(calls).isEqualTo(1)
            assertThat(viewModel.uiState.value.onlineWatching).isEqualTo("text1")
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `online watching does not refetch when unrelated state changes`() =
        runPlayerTest {
            var calls = 0
            coEvery { videoInfoRepository.getOnlineWatchingText(any(), any(), any()) } coAnswers {
                calls++
                ""
            }

            initSession(aid = 10, cid = 20)
            runCurrent()
            assertThat(calls).isEqualTo(1)

            // 标题等无关字段变化不影响 cid 去重，不应重新拉取
            updateUiState { it.copy(title = "Changed") }
            runCurrent()
            assertThat(calls).isEqualTo(1)
            viewModel.viewModelScope.cancel()
        }

    // ── updatePlaySpeed tests ────────────────────────────────

    private fun initializeSpeedPlayer(): ExoMediaPlayer {
        val context = mockk<Context>()
        every { context.applicationContext } returns context
        val player = mockk<ExoMediaPlayer>(relaxed = true)
        every { exoPlayerFactory.create(context, any()) } returns player
        viewModel.initVideoPlayer(context)
        return player
    }

    @Test
    fun `player only records the service and outcome after actual provisioning`() =
        runPlayerTest {
            val options = slot<VideoPlayerOptions>()
            val record = slot<String>()
            every { Prefs.lastWidevineProvision = capture(record) } returns Unit
            every { Prefs.widevineProvisioning } returns "https://custom.example/path?fixture=secret"
            initializeSpeedPlayer()
            verify { exoPlayerFactory.create(any(), capture(options)) }
            assertThat(record.isCaptured).isFalse()
            val report = requireNotNull(options.captured.onProvision)
            report("自定义地址", ProvisionResult.Accepted)
            assertThat(record.captured).endsWith(" · 自定义地址 · 认证通过")
            assertThat(record.captured).doesNotContain("custom.example")
            report("www.googleapis.cn", ProvisionResult.Rejected)
            assertThat(record.captured).endsWith(" · www.googleapis.cn · 系统未接受响应")
            report("www.googleapis.cn", ProvisionResult.RequestFailed)
            assertThat(record.captured).endsWith(" · www.googleapis.cn · 请求失败")
        }

    @Test
    fun `new session ignores saved speed when memory is off and uses original default`() =
        runPlayerTest {
            every { Prefs.defaultPlaySpeed } returns PlaySpeed.X1_5
            every { Prefs.lastPlaySpeed } returns 0.75f
            val player = initializeSpeedPlayer()
            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(1.5f)
            verify { player.speed = 1.5f }
        }

    @Test
    fun `new session restores valid custom shortcut speed when memory is enabled`() =
        runPlayerTest {
            every { Prefs.rememberPlaySpeed } returns true
            every { Prefs.lastPlaySpeed } returns 1.75f
            val player = initializeSpeedPlayer()
            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(1.75f)
            verify { player.speed = 1.75f }
        }

    @Test
    fun `speed selection persists immediately and resource reinitialization retains session speed`() =
        runPlayerTest {
            initializeSpeedPlayer()
            viewModel.updatePlaySpeed(0.75f)
            verify(exactly = 1) { Prefs.lastPlaySpeed = 0.75f }
            viewModel.init(10, 111, null, "另一个资源", 0, authorName = "")
            val replacement = initializeSpeedPlayer()
            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(0.75f)
            verify { replacement.speed = 0.75f }
        }

    @Test
    fun `invalid speed input is rejected and corrupt remembered speed safely uses normal speed`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 0f, 4.1f).forEach { viewModel.updatePlaySpeed(it) }
            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(1f)
            verify(exactly = 0) { Prefs.lastPlaySpeed = any() }
            verify(exactly = 0) { mockPlayer.speed = any() }
            every { Prefs.rememberPlaySpeed } returns true
            every { Prefs.lastPlaySpeed } returns Float.NaN
            val player = initializeSpeedPlayer()
            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(1f)
            verify { player.speed = 1f }
        }

    @Test
    fun `updatePlaySpeed updates state and player`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)

            viewModel.updatePlaySpeed(1.5f)

            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(1.5f)
            verify { mockPlayer.speed = 1.5f }
        }

    @Test
    fun `updatePlaySpeed with forceUpdate applies even when unchanged`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)

            viewModel.updatePlaySpeed(1f, forceUpdate = true)

            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(1f)
            verify { mockPlayer.speed = 1f }
        }

    @Test
    fun `updatePlaySpeed does nothing when speed unchanged and not forced`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)

            viewModel.updatePlaySpeed(1f)

            assertThat(viewModel.uiState.value.playSpeed).isEqualTo(1f)
            verify(exactly = 0) { mockPlayer.speed = any() }
        }

    // ── toggleLoop test ──────────────────────────────────────

    @Test
    fun `toggleLoop toggles isLooping`() =
        runPlayerTest {
            assertThat(viewModel.uiState.value.isLooping).isFalse()

            viewModel.toggleLoop()
            assertThat(viewModel.uiState.value.isLooping).isTrue()

            viewModel.toggleLoop()
            assertThat(viewModel.uiState.value.isLooping).isFalse()
        }

    // ── updateVideoAspectRatio test ──────────────────────────

    @Test
    fun `updateVideoAspectRatio updates state`() =
        runPlayerTest {
            viewModel.updateVideoAspectRatio(VideoAspectRatio.FourToThree)

            assertThat(viewModel.uiState.value.aspectRatio).isEqualTo(VideoAspectRatio.FourToThree)
        }

    // ── Listener callback tests ──────────────────────────────

    @Test
    fun `onError sets PlayerState Error and clears isBuffering`() =
        runPlayerTest {
            val listener = getVideoPlayerListener()
            updateUiState { it.copy(isBuffering = true) }

            listener.onError(RuntimeException("test error"))

            val state = viewModel.uiState.value
            assertThat(state.playerState).isInstanceOf(PlayerState.Error::class.java)
            assertThat((state.playerState as PlayerState.Error).message).isEqualTo("test error")
            assertThat(state.isBuffering).isFalse()
        }

    @Test
    fun `onError with null message uses default`() =
        runPlayerTest {
            val listener = getVideoPlayerListener()

            listener.onError(RuntimeException())

            val state = viewModel.uiState.value
            assertThat(state.playerState).isInstanceOf(PlayerState.Error::class.java)
            assertThat((state.playerState as PlayerState.Error).message).isEqualTo("Unknown error")
        }

    @Test
    fun `onPlay sets PlayerState Playing and clears isBuffering`() =
        runPlayerTest {
            val listener = getVideoPlayerListener()
            updateUiState { it.copy(isBuffering = true) }

            listener.onPlay()

            val state = viewModel.uiState.value
            assertThat(state.playerState).isEqualTo(PlayerState.Playing)
            assertThat(state.isBuffering).isFalse()
        }

    @Test
    fun `onPlay with lastPlayed greater than zero seeks and clears lastPlayed`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            val listener = getVideoPlayerListener()
            updateUiState { it.copy(lastPlayed = 30, isBuffering = true) }

            listener.onPlay()

            verify { mockPlayer.seekTo(30_000L) }
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(0)
            assertThat(viewModel.uiState.value.showBackToStart).isTrue()
        }

    @Test
    fun `onPause sets PlayerState Paused`() =
        runPlayerTest {
            val listener = getVideoPlayerListener()

            listener.onPause()

            assertThat(viewModel.uiState.value.playerState).isEqualTo(PlayerState.Paused)
        }

    @Test
    fun `onBuffering sets isBuffering true`() =
        runPlayerTest {
            val listener = getVideoPlayerListener()

            listener.onBuffering()

            assertThat(viewModel.uiState.value.isBuffering).isTrue()
        }

    @Test
    fun `onEnd sets PlayerState Ended and emits PlayEnded effect`() =
        runPlayerTest {
            val listener = getVideoPlayerListener()

            viewModel.uiEffect.test {
                listener.onEnd()
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isEqualTo(PlayerUiEffect.PlayEnded)
            }

            assertThat(viewModel.uiState.value.playerState).isEqualTo(PlayerState.Ended)
        }

    // ── onPlaybackEnded tests ────────────────────────────────

    @Test
    fun `onPlaybackEnded with looping calls backToStart`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            updateUiState { it.copy(isLooping = true) }

            viewModel.onPlaybackEnded()

            verify { mockPlayer.seekTo(0) }
            assertThat(viewModel.uiState.value.showBackToStart).isFalse()
        }

    @Test
    fun `onPlaybackEnded without looping calls checkAndPlayNext`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.Pause
            updateUiState { it.copy(isLooping = false) }

            viewModel.onPlaybackEnded()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
        }

    // ── checkAndPlayNext tests ────────────────────────────────

    @Test
    fun `checkAndPlayNext with Pause action does nothing`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.Pause

            viewModel.checkAndPlayNext()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
        }

    @Test
    fun `checkAndPlayNext with Exit action emits FinishActivity`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.Exit

            viewModel.uiEffect.test {
                viewModel.checkAndPlayNext()
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isEqualTo(PlayerUiEffect.FinishActivity)
            }
        }

    @Test
    fun `checkAndPlayNext with PlayNext and no next target emits FinishActivity`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext

            viewModel.uiEffect.test {
                viewModel.checkAndPlayNext()
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isEqualTo(PlayerUiEffect.FinishActivity)
            }
        }

    @Test
    fun `checkAndPlayNext with PlayRelated shows countdown`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayRelated
            updateUiState { it.copy(aid = 10, cid = 111) }
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            every { videoInfoRepository.relatedVideos } returns
                MutableStateFlow(
                    listOf(
                        RelatedVideo(
                            aid = 999L,
                            cid = 888L,
                            cover = "",
                            title = "Related Video",
                            duration = 0,
                            author = null,
                            jumpToSeason = false,
                            epid = null,
                            view = 0,
                            danmaku = 0,
                        ),
                    ),
                )

            viewModel.checkAndPlayNext()
            runCurrent()

            assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()
        }

    @Test
    fun `checkAndPlayNext with PlayRelated and no related videos falls through to PlayNext`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayRelated
            every { videoInfoRepository.relatedVideos } returns MutableStateFlow(emptyList())

            viewModel.uiEffect.test {
                viewModel.checkAndPlayNext()
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isEqualTo(PlayerUiEffect.FinishActivity)
            }
        }

    @Test
    fun `automatic countdown reports remaining seconds and cancellation clears it without switching`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousRecommendations } returns false
            every { videoInfoRepository.videoList } returns
                MutableStateFlow(listOf(VideoListItem(10, 111, title = "P1"), VideoListItem(10, 222, title = "P2")))
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.checkAndPlayNext()
            runCurrent()
            assertThat(viewModel.uiState.value.playNextCountdownSeconds).isEqualTo(5)
            advanceTimeBy(999L)
            runCurrent()
            assertThat(viewModel.uiState.value.playNextCountdownSeconds).isEqualTo(5)
            advanceTimeBy(1L)
            runCurrent()
            assertThat(viewModel.uiState.value.playNextCountdownSeconds).isEqualTo(4)
            advanceTimeBy(3_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.playNextCountdownSeconds).isEqualTo(1)
            viewModel.cancelPlayNext()
            assertThat(viewModel.uiState.value.playNextCountdownSeconds).isNull()
            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
            advanceTimeBy(2_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.cid).isEqualTo(111L)
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
        }

    // ── cancelPlayNext test ───────────────────────────────────

    @Test
    fun `cancelPlayNext clears showSkipToNextEp`() =
        runPlayerTest {
            updateUiState { it.copy(showSkipToNextEp = true) }
            assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()

            viewModel.cancelPlayNext()

            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
        }

    // ── updateMediaProfile tests ──────────────────────────────

    @Test
    fun `updateMediaProfile updates quality in state`() =
        runPlayerTest {
            setPlayData(PlayData(dashVideos = listOf(dashVideo(116, 7, "avc1.640028")), dashAudios = emptyList()))
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(116))

            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(116)
        }

    @Test
    fun `updateMediaProfile updates videoCodec in state`() =
        runPlayerTest {
            setPlayData(PlayData(dashVideos = listOf(dashVideo(80, 12, "hev1.1.6.L120.90")), dashAudios = emptyList()))
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetVideoCodec(VideoCodec.HEVC))

            assertThat(viewModel.uiState.value.mediaProfileState.videoCodec).isEqualTo(VideoCodec.HEVC)
        }

    @Test
    fun `updateMediaProfile updates audio in state`() =
        runPlayerTest {
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetAudio(Audio.A132K))

            assertThat(viewModel.uiState.value.mediaProfileState.audio).isEqualTo(Audio.A132K)
        }

    @Test
    fun `updateMediaProfile does nothing when state unchanged`() =
        runPlayerTest {
            val before = viewModel.uiState.value.mediaProfileState

            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(80))

            assertThat(viewModel.uiState.value.mediaProfileState).isEqualTo(before)
        }

    @Test
    fun `updateMediaProfile with player pauses and re-resolves`() =
        runPlayerTest {
            setPlayData(PlayData(dashVideos = listOf(dashVideo(116, 7, "avc1.640028")), dashAudios = emptyList()))
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 5000L

            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(116))
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(116)
            verify { mockPlayer.pause() }
        }

    @Test
    fun `unsupported manual quality keeps current profile and playback running`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            setPlayData(
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(120, 7, "avc1.640034", 2160, 3840),
                            dashVideo(80, 12, "hev1.1.6.L120.90"),
                        ),
                    dashAudios = emptyList(),
                ),
            )
            every { videoCapabilityProvider.isDecodable(any()) } returns false
            updateUiState { it.copy(playerState = PlayerState.Playing, availableVideoCodec = listOf(VideoCodec.AVC)) }
            val before = viewModel.uiState.value
            viewModel.uiEffect.test {
                for (action in listOf(
                    MediaProfileSettingAction.SetQuality(120),
                    MediaProfileSettingAction.SetVideoCodec(VideoCodec.HEVC),
                )) {
                    viewModel.updateMediaProfile(action)
                    runCurrent()
                    assertThat((awaitItem() as PlayerUiEffect.ShowToast).message).contains("设备不支持")
                }
            }
            assertThat(viewModel.uiState.value).isEqualTo(before)
            verify(exactly = 0) { mockPlayer.pause() }
            verify(exactly = 0) { mockPlayer.playUrl(any(), any()) }
        }

    @Test
    fun `manual quality picks supported codec at exactly the requested quality`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            setPlayData(
                PlayData(
                    dashVideos = listOf(dashVideo(116, 7, "avc1.640034"), dashVideo(116, 12, "hev1.1.6.L120.90")),
                    dashAudios = emptyList(),
                ),
            )
            every { videoCapabilityProvider.isDecodable(any()) } answers {
                firstArg<dev.frost819.newbv.app.util.VideoDecodeProfile>().codec == VideoCodec.HEVC
            }
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(116))
            runCurrent()
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(116)
            assertThat(viewModel.uiState.value.mediaProfileState.videoCodec).isEqualTo(VideoCodec.HEVC)
            verify { mockPlayer.playUrl("https://example.com/116-12.m4s", null) }
        }

    @Test
    fun `explicit compatible output allows manual unsupported real track`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            setPlayData(
                PlayData(dashVideos = listOf(dashVideo(120, 7, "avc1.640034", 2160, 3840)), dashAudios = emptyList()),
            )
            every { videoCapabilityProvider.isDecodable(any()) } returns false
            updateUiState { it.copy(compatibleVideoOutput = true) }
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(120))
            runCurrent()
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(120)
            verify { mockPlayer.playUrl("https://example.com/120-7.m4s", null) }
        }

    @Test
    fun `disabling compatible output pauses forced 4k and reloads a device supported track`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 23_000L
            every { mockPlayer.duration } returns 60_000L
            every { videoCapabilityProvider.isDecodable(any()) } answers {
                firstArg<dev.frost819.newbv.app.util.VideoDecodeProfile>().width <= 1920
            }
            val data =
                PlayData(
                    dashVideos = listOf(dashVideo(120, 7, "avc1.640034", 3840, 2160), dashVideo(80, 7, "avc1.640028")),
                    dashAudios = emptyList(),
                )
            setPlayData(data)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns data
            updateUiState {
                it.copy(
                    aid = 10L,
                    cid = 20L,
                    lastPlayed = 5,
                    compatibleVideoOutput = true,
                    mediaProfileState = it.mediaProfileState.copy(qualityId = 120),
                )
            }
            viewModel.setCompatibleVideoOutput(false)
            assertThat(viewModel.uiState.value.compatibleVideoOutput).isFalse()
            verify { mockPlayer.pause() }
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(80)
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(23)
            verify { mockPlayer.playUrl("https://example.com/80-7.m4s", null) }
            verify(exactly = 0) { mockPlayer.playUrl("https://example.com/120-7.m4s", any()) }
        }

    @Test
    fun `compatible output still rejects a nonexistent quality codec combination`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            setPlayData(PlayData(dashVideos = listOf(dashVideo(120, 12, "hev1.1.6.L153.90")), dashAudios = emptyList()))
            updateUiState { it.copy(compatibleVideoOutput = true) }
            val before = viewModel.uiState.value.mediaProfileState
            viewModel.uiEffect.test {
                viewModel.updateMediaProfile(MediaProfileSettingAction.SetVideoCodec(VideoCodec.HEVC))
                runCurrent()
                assertThat((awaitItem() as PlayerUiEffect.ShowToast).message).contains("设备不支持")
            }
            assertThat(viewModel.uiState.value.mediaProfileState).isEqualTo(before)
            verify(exactly = 0) { mockPlayer.pause() }
        }

    @Test
    fun `no decodable initial candidate fails without selecting a rejected fallback`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { videoCapabilityProvider.isDecodable(any()) } returns false
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns
                PlayData(dashVideos = listOf(dashVideo(120, 7, "avc1.640034")), dashAudios = emptyList())
            updateUiState { it.copy(aid = 10L, cid = 20L) }
            val before = viewModel.uiState.value.mediaProfileState
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            val error = viewModel.uiState.value.playerState as PlayerState.Error
            assertThat(error.message).contains("当前设备不支持")
            assertThat(viewModel.uiState.value.mediaProfileState).isEqualTo(before)
            verify(exactly = 0) { mockPlayer.playUrl(any(), any()) }
        }

    // ── detachPlayer test ─────────────────────────────────────

    private fun finalReports(): Job {
        val field = PlayerViewModel::class.java.getDeclaredField("finalReports")
        field.isAccessible = true
        return field.get(viewModel) as Job
    }

    @Test
    fun `movie progress uses the episode and season instead of a submission heartbeat`() =
        runPlayerTest {
            every { Prefs.incognitoMode } returns false
            every { mockPlayer.currentPosition } returns 12_000L
            setVideoPlayer(mockPlayer)
            updateUiState { it.copy(aid = 10, cid = 222, epid = 51, seasonId = 91, subType = 2) }
            viewModel.detachPlayer()
            finalReports().children.toList().forEach { it.join() }
            coVerify(exactly = 1) {
                videoPlayRepository.sendHeartbeat(10, 222, 12, HeartbeatVideoType.Season, 2, 51, 91, any())
            }
            coVerify(exactly = 0) { videoPlayRepository.sendHeartbeat(10, 222, 12, preferApiType = any()) }
        }

    @Test
    fun `a bounded final upload survives immediate ViewModel clearing`() =
        runPlayerTest {
            val release = CompletableDeferred<Unit>()
            every { Prefs.incognitoMode } returns false
            every { mockPlayer.currentPosition } returns 12_000L
            setVideoPlayer(mockPlayer)
            updateUiState { it.copy(aid = 10, cid = 222) }
            coEvery { videoPlayRepository.sendHeartbeat(10, 222, 12, preferApiType = any()) } coAnswers {
                release.await()
            }

            viewModel.detachPlayer()
            val clear = PlayerViewModel::class.java.getDeclaredMethod("onCleared")
            clear.isAccessible = true
            clear.invoke(viewModel)
            assertThat(finalReports().isCompleted).isFalse()
            release.complete(Unit)
            finalReports().join()
            coVerify(exactly = 1) { videoPlayRepository.sendHeartbeat(10, 222, 12, preferApiType = any()) }
        }

    @Test
    fun `detachPlayer releases player and sets videoPlayer to null`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)

            viewModel.detachPlayer()

            verify { mockPlayer.release() }
            assertThat(viewModel.videoPlayer).isNull()
        }

    @Test
    fun `detachPlayer does nothing when player is null`() =
        runPlayerTest {
            viewModel.detachPlayer()

            assertThat(viewModel.videoPlayer).isNull()
        }

    @Test
    fun `detach reports history with the identity of the releasing playback session`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 123L, cid = 456L) }
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 23_000L
            every { mockPlayer.duration } returns 60_000L
            viewModel.detachPlayer()
            verify(exactly = 1) {
                videoInfoRepository.updateHistory(aid = 123L, progress = 23, lastPlayedCid = 456L)
            }
        }

    // ── trySendHeartbeat test ─────────────────────────────────

    @Test
    fun `trySendHeartbeat does not update local history`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 5000L
            every { mockPlayer.duration } returns 60000L

            viewModel.trySendHeartbeat()

            verify(exactly = 0) { videoInfoRepository.updateHistory(any(), any(), any()) }
        }

    // ── 解码回退 (#288) ───────────────────────────────────────

    private fun setPlayData(data: PlayData) {
        val field = PlayerViewModel::class.java.getDeclaredField("playData")
        field.isAccessible = true
        field.set(viewModel, data)
    }

    private fun setCdnCandidates(
        video: List<String>,
        audio: List<String>,
    ) {
        PlayerViewModel::class.java
            .getDeclaredField("currentMedia")
            .apply {
                isAccessible = true
                set(viewModel, PlayerViewModel.MediaUrls(video, audio))
            }
    }

    @Test
    fun `App movie retries network failure once with Web media headers without changing preferences`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.apiType } returns DataApiType.App
            every { Prefs.autoSelectCdn } returns true
            coEvery { videoPlayRepository.getPgcPlayData(10, 111, 51, any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111, epid = 51, playbackSource = PlaybackSource.Pgc) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            verify { mockPlayer.setHeader(PlayerConstants.mediaHeaders(ApiType.App)) }
            val listener = getVideoPlayerListener()
            listener.onError(WidevinePlaybackException("授权失败"))
            coVerify(exactly = 0) { videoPlayRepository.getPgcPlayData(any(), any(), any(), any(), ApiType.Web) }
            mockkStatic(SystemClock::class)
            val error =
                try {
                    every { SystemClock.elapsedRealtime() } returns 100L
                    PlaybackException("offline", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
                } finally {
                    unmockkStatic(SystemClock::class)
                }
            listener.onError(error)
            awaitResourceLoad()
            verify { mockPlayer.setHeader(PlayerConstants.mediaHeaders(ApiType.Web)) }
            listener.onError(error)
            awaitResourceLoad()
            coVerify(exactly = 1) { videoPlayRepository.getPgcPlayData(10, 111, 51, any(), ApiType.Web) }
            assertThat(Prefs.apiType).isEqualTo(DataApiType.App)
            val timeout = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            assertThat(canRetryOgvOnWeb(ApiType.App, timeout)).isTrue()
            assertThat(canRetryOgvOnWeb(ApiType.App, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)).isFalse()
        }

    @Test
    fun `protected source preserves both DRM tracks on CDN retry and stops on license error`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.autoSelectCdn } returns true
            val video = dashVideo(80, 7, "avc1").copy(widevine = WidevineInit.from("v"), backUrl = listOf("v2", "v3"))
            val audio = DashAudio("audio", 1, Audio.A64K.code, emptyList(), WidevineInit.from("a"))
            val tracks = WidevineTracks(video.widevine, audio.widevine)
            coEvery { videoPlayRepository.getPgcPlayData(any(), any(), any(), any(), any()) } returns
                PlayData(listOf(video), listOf(audio))
            updateUiState { it.copy(aid = 10, cid = 111, epid = 51, playbackSource = PlaybackSource.Pgc) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            verify { mockPlayer.playWidevine(any(), listOf("audio"), tracks) }
            getVideoPlayerListener().onError(RuntimeException("network"))
            verify { mockPlayer.playWidevine(listOf("v2", "v3"), listOf("audio"), tracks) }
            getVideoPlayerListener().onError(WidevinePlaybackException("授权失败"))
            verify(exactly = 2) { mockPlayer.playWidevine(any(), any(), any()) }
            verify(exactly = 0) { mockPlayer.playUrl(any(), any()) }
            assertThat(viewModel.uiState.value.playerState).isEqualTo(PlayerState.Error("授权失败"))
        }

    @Test
    fun `onError falls back to next CDN candidate when autoSelectCdn enabled`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.autoSelectCdn } returns true
            every { mockPlayer.currentPosition } returns 5000L
            setCdnCandidates(
                video = listOf("https://cdn1.example/v.m4s", "https://cdn2.example/v.m4s"),
                audio = listOf("https://cdn1.example/a.m4s"),
            )

            getVideoPlayerListener().onError(RuntimeException("source error"))

            verify { mockPlayer.playUrl("https://cdn2.example/v.m4s", "https://cdn1.example/a.m4s") }
            verify { mockPlayer.prepare() }
            verify { mockPlayer.seekTo(5000L) }
            verify { mockPlayer.start() }
            assertThat(viewModel.uiState.value.playerState).isNotInstanceOf(PlayerState.Error::class.java)
        }

    @Test
    fun `audio backup is attempted once after single video source failure`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.autoSelectCdn } returns true
            every { mockPlayer.currentPosition } returns 1234L
            setCdnCandidates(listOf("video"), listOf("audio", "backup"))
            val listener = getVideoPlayerListener()
            repeat(2) { listener.onError(RuntimeException("source error")) }
            verify(exactly = 1) { mockPlayer.playUrl("video", "backup") }
            verify { mockPlayer.seekTo(1234L) }
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
        }

    @Test
    fun `late manual quality probe cannot replace another episode or its backups`() =
        runPlayerTest {
            val release = CompletableDeferred<Unit>()
            val stale = dashVideo(64, 7, "avc1.640028", width = 1280).copy(backUrl = listOf("old"))
            setVideoPlayer(mockPlayer)
            setPlayData(PlayData(listOf(stale), emptyList()))
            updateUiState {
                it.copy(aid = 10, cid = 111, mediaProfileState = it.mediaProfileState.copy(qualityId = 80))
            }
            every { Prefs.autoSelectCdn } returns true
            coEvery { cdnSelector.rank(any()) } coAnswers {
                withContext(NonCancellable) { release.await() }
                listOf("old", stale.baseUrl)
            }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(64))
            runCurrent()
            coVerify { cdnSelector.rank(any()) }
            viewModel.playNewVideo(VideoListItem(10, 222, title = "B"))
            awaitResourceLoad()
            release.complete(Unit)
            runCurrent()
            assertThat(viewModel.uiState.value.videoWidth).isEqualTo(1920)
            getVideoPlayerListener().onError(RuntimeException("no more"))
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            verify(exactly = 0) { mockPlayer.playUrl("old", any()) }
        }

    @Test
    fun `onError sets error when no remaining CDN candidate`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.autoSelectCdn } returns true
            setCdnCandidates(
                video = listOf("https://cdn1.example/v.m4s"),
                audio = emptyList(),
            )

            getVideoPlayerListener().onError(RuntimeException("boom"))

            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
        }

    @Test
    fun `onError sets error when autoSelectCdn disabled`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.autoSelectCdn } returns false
            setCdnCandidates(
                video = listOf("https://cdn1.example/v.m4s", "https://cdn2.example/v.m4s"),
                audio = emptyList(),
            )

            getVideoPlayerListener().onError(RuntimeException("boom"))

            verify(exactly = 0) { mockPlayer.playUrl(any(), any()) }
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
        }

    private fun dashVideo(
        quality: Int,
        codecId: Int,
        codecs: String,
        width: Int = 1920,
        height: Int = 1080,
    ) = DashVideo(
        quality = quality,
        baseUrl = "https://example.com/$quality-$codecId.m4s",
        bandwidth = 1_000_000,
        codecId = codecId,
        width = width,
        height = height,
        frameRate = "30",
        backUrl = emptyList(),
        codecs = codecs,
    )

    @Test
    fun `onVideoDecodeUnsupported falls back to next decodable codec and toasts`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 1000L
            setPlayData(
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(120, 7, "avc1.640034", 2160, 3840),
                            dashVideo(120, 12, "hev1.1.6.L153.90", 2160, 3840),
                        ),
                    dashAudios = emptyList(),
                ),
            )
            updateUiState {
                it.copy(
                    mediaProfileState =
                        MediaProfileState(
                            qualityId = 120,
                            videoCodec = VideoCodec.AVC,
                            audio = Audio.A192K,
                        ),
                )
            }
            every { videoCapabilityProvider.isDecodable(match { it.codec == VideoCodec.AVC }) } returns false
            every { videoCapabilityProvider.isDecodable(match { it.codec == VideoCodec.HEVC }) } returns true

            viewModel.uiEffect.test {
                getVideoPlayerListener().onVideoDecodeUnsupported()
                advanceUntilIdle()

                val effect = awaitItem()
                assertThat(effect).isInstanceOf(PlayerUiEffect.ShowToast::class.java)
                assertThat((effect as PlayerUiEffect.ShowToast).message).contains("HEVC/H.265")
            }

            assertThat(viewModel.uiState.value.mediaProfileState.videoCodec).isEqualTo(VideoCodec.HEVC)
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(120)
            verify { mockPlayer.playUrl(any(), any()) }
        }

    @Test
    fun `onVideoDecodeUnsupported fails without forcing rejected candidates or looping`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 1000L
            setPlayData(
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(120, 7, "avc1.640034", 2160, 3840),
                            dashVideo(80, 7, "avc1.640028"),
                        ),
                    dashAudios = emptyList(),
                ),
            )
            updateUiState {
                it.copy(
                    mediaProfileState =
                        MediaProfileState(qualityId = 120, videoCodec = VideoCodec.AVC, audio = Audio.A192K),
                )
            }
            every { videoCapabilityProvider.isDecodable(any()) } returns false

            repeat(2) {
                getVideoPlayerListener().onVideoDecodeUnsupported()
                advanceUntilIdle()
            }
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(120)
            verify(exactly = 0) { mockPlayer.playUrl(any(), any()) }
        }

    @Test
    fun `playNewVideo resets media profile from prefs`() =
        runPlayerTest {
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } coAnswers {
                delay(Long.MAX_VALUE)
                error("unreachable")
            }
            updateUiState {
                it.copy(
                    mediaProfileState =
                        MediaProfileState(
                            qualityId = 120,
                            videoCodec = VideoCodec.HEVC,
                            audio = Audio.ADolbyAtoms,
                        ),
                )
            }

            viewModel.playNewVideo(VideoListItem(aid = 10, cid = 20, title = "New"))

            val profile = viewModel.uiState.value.mediaProfileState
            assertThat(profile.qualityId).isEqualTo(Resolution.R1080P.code)
            assertThat(profile.videoCodec).isEqualTo(VideoCodec.AVC)
            assertThat(profile.audio).isEqualTo(Audio.A192K)
        }

    @Test
    fun `init resets media profile from prefs`() {
        updateUiState {
            it.copy(
                mediaProfileState =
                    MediaProfileState(qualityId = 120, videoCodec = VideoCodec.HEVC, audio = Audio.ADolbyAtoms),
            )
        }

        viewModel.init(
            aid = 1L,
            cid = 2L,
            epid = null,
            title = "t",
            lastPlayed = 0,
            authorName = "",
        )

        val profile = viewModel.uiState.value.mediaProfileState
        assertThat(profile.qualityId).isEqualTo(Resolution.R1080P.code)
        assertThat(profile.videoCodec).isEqualTo(VideoCodec.AVC)
        assertThat(profile.audio).isEqualTo(Audio.A192K)
    }

    @Test
    fun `updateMediaProfile refreshes available codecs for new quality`() =
        runPlayerTest {
            setPlayData(
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(116, 12, "hev1.1.6.L120.90"),
                            dashVideo(80, 7, "avc1.640028"),
                        ),
                    dashAudios = emptyList(),
                ),
            )

            updateUiState { it.copy(mediaProfileState = it.mediaProfileState.copy(videoCodec = VideoCodec.HEVC)) }
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(116))

            assertThat(viewModel.uiState.value.availableVideoCodec).containsExactly(VideoCodec.HEVC)
        }

    @Test
    fun `updateMediaProfile resolves url by target codec`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 0L
            setPlayData(
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(80, 7, "avc1.640028"),
                            dashVideo(80, 12, "hev1.1.6.L120.90"),
                        ),
                    dashAudios = emptyList(),
                ),
            )
            updateUiState {
                it.copy(
                    mediaProfileState =
                        MediaProfileState(qualityId = 80, videoCodec = VideoCodec.AVC, audio = Audio.A192K),
                )
            }

            viewModel.updateMediaProfile(MediaProfileSettingAction.SetVideoCodec(VideoCodec.HEVC))
            advanceUntilIdle()

            // baseUrl 形如 https://example.com/<quality>-<codecId>.m4s
            verify { mockPlayer.playUrl(match { it.contains("80-12") }, any()) }
        }

    @Test
    fun `onVideoDecodeUnsupported fails when no candidate left`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 1000L
            setPlayData(
                PlayData(
                    dashVideos = listOf(dashVideo(120, 7, "avc1.640034", 2160, 3840)),
                    dashAudios = emptyList(),
                ),
            )
            updateUiState {
                it.copy(
                    mediaProfileState =
                        MediaProfileState(qualityId = 120, videoCodec = VideoCodec.AVC, audio = Audio.A192K),
                )
            }
            every { videoCapabilityProvider.isDecodable(any()) } returns false

            getVideoPlayerListener().onVideoDecodeUnsupported()
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
        }

    // ── loadVideoDetail cid tests ────────────────────────────

    private fun fakeVideoDetail(
        cid: Long,
        aid: Long = 10L,
        authorName: String = "UP",
    ): VideoDetail {
        val detail = mockk<VideoDetail>()
        every { detail.aid } returns aid
        every { detail.cid } returns cid
        every { detail.description } returns "description"
        every { detail.cover } returns "cover"
        every { detail.pages } returns emptyList()
        every { detail.author } returns
            Author(
                mid = 42L,
                name = authorName,
                face = if (authorName == "UP") "face" else "face-$authorName",
            )
        every { detail.stat } returns
            mockk {
                every { view } returns 25_905_792
                every { reply } returns 47_586
            }
        every { detail.publishDate } returns java.util.Date(1_659_920_400_000L)
        return detail
    }

    @Test
    fun `loadVideoDetail preserves clicked part cid`() =
        runPlayerTest {
            // 回归：点击指定分P进入播放器时，详情接口返回的默认分P cid（第一个分P）
            // 不得覆盖传入的 cid，否则播放的不是所选分P
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(cid = 111L))
            initSession(aid = 10, cid = 333L)

            viewModel.loadVideoDetail(aid = 10)
            runCurrent()

            val state = viewModel.uiState.value
            assertThat(state.cid).isEqualTo(333L)
            assertThat(state.authorMid).isEqualTo(42L)
            assertThat(state.authorAvatar).isEqualTo("face")
            assertThat(state.playCount).isEqualTo(25_905_792)
            assertThat(state.commentCount).isEqualTo(47_586)
            assertThat(state.publishTimeMillis).isEqualTo(1_659_920_400_000L)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `loadVideoDetail fills default cid when entry cid is zero`() =
        runPlayerTest {
            // 直进播放器（route.cid = 0）时用详情返回的默认分P补齐
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(cid = 111L))
            initSession(aid = 10, cid = 0L)

            viewModel.loadVideoDetail(aid = 10)
            runCurrent()

            assertThat(viewModel.uiState.value.cid).isEqualTo(111L)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `loadVideoDetail without cid adopts history cid and applies lastPlayed`() =
        runPlayerTest {
            // 与 BV 直进逻辑一致：未指定分P时采用历史分P并断点续播
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(cid = 111L))
            every { videoInfoRepository.videoSharedState } returns
                MutableStateFlow(VideoSharedState(aid = 10, lastPlayedCid = 333L, lastPlayedTime = 120))
            initSession(aid = 10, cid = 0L)

            viewModel.loadVideoDetail(aid = 10)
            runCurrent()

            val state = viewModel.uiState.value
            assertThat(state.cid).isEqualTo(333L)
            assertThat(state.lastPlayed).isEqualTo(120)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `loadVideoDetail with clicked cid ignores other part history`() =
        runPlayerTest {
            // 指定了分P（222）时不得被历史分P（333）覆盖，也不应用其进度
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(cid = 111L))
            every { videoInfoRepository.videoSharedState } returns
                MutableStateFlow(VideoSharedState(aid = 10, lastPlayedCid = 333L, lastPlayedTime = 120))
            initSession(aid = 10, cid = 222L)

            viewModel.loadVideoDetail(aid = 10)
            runCurrent()

            val state = viewModel.uiState.value
            assertThat(state.cid).isEqualTo(222L)
            assertThat(state.lastPlayed).isEqualTo(0)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `loadVideoDetail applies lastPlayed when clicked cid equals history cid`() =
        runPlayerTest {
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(cid = 111L))
            every { videoInfoRepository.videoSharedState } returns
                MutableStateFlow(VideoSharedState(aid = 10, lastPlayedCid = 222L, lastPlayedTime = 90))
            initSession(aid = 10, cid = 222L)

            viewModel.loadVideoDetail(aid = 10)
            runCurrent()

            val state = viewModel.uiState.value
            assertThat(state.cid).isEqualTo(222L)
            assertThat(state.lastPlayed).isEqualTo(90)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `history arriving after first play or user seek never takes over on resume`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(222))
            every { videoInfoRepository.videoSharedState } returns
                MutableStateFlow(VideoSharedState(aid = 10, lastPlayedCid = 222, lastPlayedTime = 90))
            for (manual in listOf(true, false)) {
                initSession(aid = 10, cid = 222)
                if (manual) viewModel.seekToTime(4000) else getVideoPlayerListener().onPlay()
                viewModel.loadVideoDetail(10)
                getVideoPlayerListener().onPlay()
                assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(0)
            }
            verify(exactly = 0) { mockPlayer.seekTo(90_000) }
        }

    @Test
    fun `missing cid stops playback until a successful detail retry`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            initSession(aid = 10, cid = 0)
            coEvery { videoInfoRepository.loadVideoDetail(10, any(), any()) } throws IllegalStateException("offline")
            assertThat(viewModel.loadVideoDetail(10)).isFalse()
            assertThat(viewModel.uiState.value.playerState).isEqualTo(PlayerState.Error("offline"))
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }

            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(222))
            coEvery { videoInfoRepository.loadVideoDetail(10, any(), any()) } returns Unit
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            viewModel.retryPlayback()
            viewModel.retryPlayback()
            runCurrent()
            awaitResourceLoad()
            coVerify(exactly = 1) { videoPlayRepository.getPlayData(10, 222, any()) }
        }

    @Test
    fun `loadVideoDetail ignores history belonging to another aid`() =
        runPlayerTest {
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(cid = 111L))
            every { videoInfoRepository.videoSharedState } returns
                MutableStateFlow(VideoSharedState(aid = 999, lastPlayedCid = 333L, lastPlayedTime = 120))
            initSession(aid = 10, cid = 0L)

            viewModel.loadVideoDetail(aid = 10)
            runCurrent()

            val state = viewModel.uiState.value
            assertThat(state.cid).isEqualTo(111L)
            assertThat(state.lastPlayed).isEqualTo(0)
            viewModel.viewModelScope.cancel()
        }

    private suspend fun awaitResourceLoad() {
        val field = PlayerViewModel::class.java.getDeclaredField("loadVideoJob")
        field.isAccessible = true
        (field.get(viewModel) as? Job)?.join()
    }

    private fun updateSeekerState(state: SeekerState) {
        val field = PlayerViewModel::class.java.getDeclaredField("_seekerState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(viewModel) as MutableStateFlow<SeekerState>
        flow.value = state
    }

    @Test
    fun `first movie play and retry both use episode endpoint and retain season metadata`() =
        runPlayerTest {
            val episode = VideoListItem(10, 111, epid = 51, seasonId = 91, title = "原版", pgcSubType = 2)
            every { videoInfoRepository.videoList } returns MutableStateFlow(listOf(episode))
            coEvery { videoPlayRepository.getPgcPlayData(10, 111, 51, any(), any()) } returns retryPlayData()
            viewModel.init(10, 111, 51, "电影", 0, authorName = "")
            setVideoPlayer(mockPlayer)
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.seasonId).isEqualTo(91)
            assertThat(viewModel.uiState.value.subType).isEqualTo(2)
            viewModel.retryPlayback()
            awaitResourceLoad()
            coVerify(exactly = 2) { videoPlayRepository.getPgcPlayData(10, 111, 51, any(), any()) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
        }

    private fun retryPlayData(): PlayData =
        PlayData(
            dashVideos =
                listOf(
                    dashVideo(80, 7, "avc1.640028"),
                    dashVideo(64, 7, "avc1.640028"),
                    dashVideo(64, 12, "hev1.1.6.L120.90"),
                ),
            dashAudios =
                listOf(
                    DashAudio("https://example.com/a64.m4s", 64_000, Audio.A64K.code, emptyList()),
                    DashAudio("https://example.com/a192.m4s", 192_000, Audio.A192K.code, emptyList()),
                ),
        )

    @Test
    fun `retry reloads current resource and restores exact position and selected settings`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 123_456L
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            val profile = MediaProfileState(qualityId = 64, videoCodec = VideoCodec.HEVC, audio = Audio.A64K)
            val danmaku = DanmakuState(scale = 0.75f, bold = true, allowOverlap = true)
            updateUiState {
                it.copy(aid = 10, cid = 333, mediaProfileState = profile, playSpeed = 1.5f, danmakuState = danmaku)
            }

            viewModel.retryPlayback()
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(123)
            assertThat(viewModel.uiState.value.isBuffering).isTrue()
            awaitResourceLoad()

            coVerify { videoPlayRepository.getPlayData(aid = 10, cid = 333, preferApiType = any()) }
            verify { mockPlayer.playUrl("https://example.com/64-12.m4s", "https://example.com/a64.m4s") }
            assertThat(viewModel.uiState.value.mediaProfileState).isEqualTo(profile)
            assertThat(viewModel.uiState.value.danmakuState).isEqualTo(danmaku)
            getVideoPlayerListener().onReady()
            getVideoPlayerListener().onPlay()
            runCurrent()
            verify { mockPlayer.seekTo(123_456L) }
            verify { mockPlayer.speed = 1.5f }
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(0)
            assertThat(viewModel.uiState.value.cid).isEqualTo(333L)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `retry from error retains cached progress across another load failure`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 0L
            updateSeekerState(SeekerState(currentTime = 42_750L))
            updateUiState { it.copy(aid = 10, cid = 333, playerState = PlayerState.Error("expired")) }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } throws IllegalStateException("offline")

            viewModel.retryPlayback()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            assertThat(viewModel.uiState.value.isBuffering).isFalse()
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(42)

            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            viewModel.retryPlayback()
            awaitResourceLoad()
            getVideoPlayerListener().onPlay()
            verify { mockPlayer.seekTo(42_750L) }
            assertThat(viewModel.uiState.value.playerState).isEqualTo(PlayerState.Playing)
        }

    @Test
    fun `retry preserves pending history before the first playback event`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 0L
            updateUiState { it.copy(aid = 10, cid = 333, lastPlayed = 90) }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()

            viewModel.retryPlayback()
            awaitResourceLoad()
            getVideoPlayerListener().onPlay()

            verify { mockPlayer.seekTo(90_000L) }
        }

    @Test
    fun `retry without initialized player or valid session is ignored`() =
        runPlayerTest {
            viewModel.retryPlayback()
            setVideoPlayer(mockPlayer)
            viewModel.retryPlayback()

            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
            verify(exactly = 0) { mockPlayer.pause() }
        }

    @Test
    fun `retry of a newly failed part does not restore the previous player source position`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 42_000L
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } throws IllegalStateException("offline")
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.playNewVideo(VideoListItem(aid = 10, cid = 333, title = "新分P"))
            awaitResourceLoad()

            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            viewModel.retryPlayback()
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(0)
            awaitResourceLoad()
            getVideoPlayerListener().onPlay()

            assertThat(viewModel.uiState.value.cid).isEqualTo(333L)
            verify(exactly = 0) { mockPlayer.seekTo(any()) }
        }

    @Test
    fun `retry clears exhausted decode candidates so another codec can be tried again`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 1_000L
            val data =
                PlayData(
                    dashVideos = listOf(dashVideo(80, 7, "avc1.640028"), dashVideo(80, 12, "hev1.1.6.L120.90")),
                    dashAudios = emptyList(),
                )
            setPlayData(data)
            updateUiState { it.copy(aid = 10, cid = 333) }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns data

            viewModel.uiEffect.test {
                getVideoPlayerListener().onVideoDecodeUnsupported()
                runCurrent()
                awaitItem()
                getVideoPlayerListener().onVideoDecodeUnsupported()
                runCurrent()
                assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)

                viewModel.retryPlayback()
                awaitResourceLoad()
                getVideoPlayerListener().onVideoDecodeUnsupported()
                runCurrent()
                assertThat(awaitItem()).isInstanceOf(PlayerUiEffect.ShowToast::class.java)
            }
            assertThat(viewModel.uiState.value.mediaProfileState.videoCodec).isEqualTo(VideoCodec.AVC)
        }

    @Test
    fun `loadVideoDetail rejects metadata from another aid`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10, cid = 0, authorName = "当前作者") }
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111, aid = 999))

            viewModel.loadVideoDetail(10)

            assertThat(viewModel.uiState.value.cid).isEqualTo(0L)
            assertThat(viewModel.uiState.value.authorName).isEqualTo("当前作者")
            assertThat(viewModel.uiState.value.authorAvatar).isEmpty()
            assertThat(viewModel.uiState.value.playCount).isNull()
        }

    @Test
    fun `loadVideoDetail does not update a session that changed while loading`() =
        runPlayerTest {
            updateUiState { it.copy(aid = 10, cid = 111) }
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111, aid = 10))
            coEvery { videoInfoRepository.loadVideoDetail(10, any(), any()) } coAnswers {
                updateUiState { it.copy(aid = 20, cid = 222, authorName = "新的作者", playCount = 99) }
            }

            viewModel.loadVideoDetail(10)

            assertThat(viewModel.uiState.value.aid).isEqualTo(20L)
            assertThat(viewModel.uiState.value.authorName).isEqualTo("新的作者")
            assertThat(viewModel.uiState.value.playCount).isEqualTo(99)
        }

    @Test
    fun `playNewVideo clears old author immediately and then loads matching metadata`() =
        runPlayerTest {
            val releaseDetail = CompletableDeferred<Unit>()
            val details = MutableStateFlow<VideoDetail?>(fakeVideoDetail(111, aid = 10, authorName = "旧作者"))
            every { videoInfoRepository.videoDetail } returns details
            coEvery { videoInfoRepository.loadVideoDetail(20, any(), any()) } coAnswers {
                releaseDetail.await()
                details.value = fakeVideoDetail(222, aid = 20, authorName = "新作者")
            }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } throws IllegalStateException("no media")
            updateUiState {
                it.copy(
                    aid = 10,
                    cid = 111,
                    authorName = "旧作者",
                    authorAvatar = "old",
                    playCount = 1,
                    commentCount = 2,
                    publishTimeMillis = 3,
                )
            }

            viewModel.playNewVideo(VideoListItem(aid = 20, cid = 222, title = "新视频"))
            assertThat(viewModel.uiState.value.authorName).isEmpty()
            assertThat(viewModel.uiState.value.authorAvatar).isEmpty()
            assertThat(viewModel.uiState.value.playCount).isNull()
            assertThat(viewModel.uiState.value.commentCount).isNull()
            assertThat(viewModel.uiState.value.publishTimeMillis).isNull()
            awaitResourceLoad()
            runCurrent()
            val detailJob = requireNotNull(viewModel.viewModelScope.coroutineContext[Job]).children.single()
            releaseDetail.complete(Unit)
            detailJob.join()

            assertThat(viewModel.uiState.value.authorName).isEqualTo("新作者")
            assertThat(viewModel.uiState.value.authorAvatar).isEqualTo("face-新作者")
            assertThat(viewModel.uiState.value.playCount).isEqualTo(25_905_792)
            assertThat(viewModel.uiState.value.commentCount).isEqualTo(47_586)
            assertThat(viewModel.uiState.value.publishTimeMillis).isEqualTo(1_659_920_400_000L)
        }

    @Test
    fun `same aid part switch preserves current author metadata`() =
        runPlayerTest {
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } throws IllegalStateException("no media")
            updateUiState {
                it.copy(
                    aid = 10,
                    cid = 111,
                    authorName = "相同作者",
                    authorAvatar = "face",
                    playCount = 9,
                    commentCount = 3,
                    publishTimeMillis = 123,
                )
            }

            viewModel.playNewVideo(VideoListItem(aid = 10, cid = 222, title = "第二P"))
            awaitResourceLoad()
            runCurrent()

            assertThat(viewModel.uiState.value.authorName).isEqualTo("相同作者")
            assertThat(viewModel.uiState.value.authorAvatar).isEqualTo("face")
            assertThat(viewModel.uiState.value.playCount).isEqualTo(9)
            assertThat(viewModel.uiState.value.commentCount).isEqualTo(3)
            coVerify(exactly = 0) { videoInfoRepository.loadVideoDetail(any(), any(), any()) }
        }

    @Test
    fun `pending author detail still applies after part switch without applying other part history`() =
        runPlayerTest {
            val releaseDetail = CompletableDeferred<Unit>()
            val details = MutableStateFlow<VideoDetail?>(null)
            every { videoInfoRepository.videoDetail } returns details
            every { videoInfoRepository.videoSharedState } returns
                MutableStateFlow(VideoSharedState(aid = 20, lastPlayedCid = 222, lastPlayedTime = 90))
            coEvery { videoInfoRepository.loadVideoDetail(20, any(), any()) } coAnswers {
                releaseDetail.await()
                details.value = fakeVideoDetail(222, aid = 20, authorName = "同一作者")
            }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } throws IllegalStateException("no media")
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.playNewVideo(VideoListItem(20, 222, title = "第一P"))
            awaitResourceLoad()
            runCurrent()
            val detailJob = requireNotNull(viewModel.viewModelScope.coroutineContext[Job]).children.single()

            viewModel.playNewVideo(VideoListItem(20, 333, title = "第二P"))
            awaitResourceLoad()
            releaseDetail.complete(Unit)
            detailJob.join()

            assertThat(viewModel.uiState.value.cid).isEqualTo(333L)
            assertThat(viewModel.uiState.value.authorName).isEqualTo("同一作者")
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(0)
        }

    @Test
    fun `late previous video response cannot overwrite newest author or history`() =
        runPlayerTest {
            val releaseOld = CompletableDeferred<Unit>()
            val releaseNew = CompletableDeferred<Unit>()
            val details = MutableStateFlow<VideoDetail?>(null)
            every { videoInfoRepository.videoDetail } returns details
            coEvery { videoInfoRepository.loadVideoDetail(20, any(), any()) } coAnswers {
                releaseOld.await()
                details.value = fakeVideoDetail(222, aid = 20, authorName = "迟到的作者")
            }
            coEvery { videoInfoRepository.loadVideoDetail(30, any(), any()) } coAnswers {
                releaseNew.await()
                details.value = fakeVideoDetail(333, aid = 30, authorName = "当前作者")
            }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } throws IllegalStateException("no media")
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.playNewVideo(VideoListItem(20, 222, title = "旧请求"))
            awaitResourceLoad()
            runCurrent()
            val scopeJob = requireNotNull(viewModel.viewModelScope.coroutineContext[Job])
            val oldDetailJob = scopeJob.children.single()
            viewModel.playNewVideo(VideoListItem(30, 333, title = "最新视频"))
            awaitResourceLoad()
            runCurrent()
            val newDetailJob = scopeJob.children.single { it !== oldDetailJob }
            releaseNew.complete(Unit)
            newDetailJob.join()
            releaseOld.complete(Unit)
            oldDetailJob.join()

            assertThat(viewModel.uiState.value.aid).isEqualTo(30L)
            assertThat(viewModel.uiState.value.cid).isEqualTo(333L)
            assertThat(viewModel.uiState.value.authorName).isEqualTo("当前作者")
            assertThat(viewModel.uiState.value.authorAvatar).isEqualTo("face-当前作者")
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(0)
        }

    @Test
    fun `debug info enabled during playback samples immediately and stops when disabled`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            var sample = "codec=AVC fps=24"
            every { mockPlayer.debugInfo } answers { sample }
            updateSeekerState(SeekerState(currentTime = 42_000L))

            viewModel.setDebugInfoEnabled(true)
            runCurrent()
            assertThat(viewModel.uiState.value.debugInfoEnabled).isTrue()
            assertThat(viewModel.seekerState.value.debugInfo).isEqualTo(sample)
            verify { Prefs.showPlayerDebugInfo = true }

            sample = "codec=AVC fps=30"
            advanceTimeBy(500)
            runCurrent()
            assertThat(viewModel.seekerState.value.debugInfo).isEqualTo(sample)

            viewModel.setDebugInfoEnabled(false)
            assertThat(viewModel.uiState.value.debugInfoEnabled).isFalse()
            assertThat(viewModel.seekerState.value.debugInfo).isEmpty()
            assertThat(viewModel.seekerState.value.currentTime).isEqualTo(42_000L)
            verify { Prefs.showPlayerDebugInfo = false }
            advanceTimeBy(1_000)
            runCurrent()
            verify(exactly = 2) { mockPlayer.debugInfo }
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `repeated debug enable keeps one sampler`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { mockPlayer.debugInfo } returns "sample"

            viewModel.setDebugInfoEnabled(true)
            viewModel.setDebugInfoEnabled(true)
            runCurrent()
            advanceTimeBy(500)
            runCurrent()

            verify(exactly = 2) { mockPlayer.debugInfo }
        }

    @Test
    fun `debug setting before player exists is sampled on ready`() =
        runPlayerTest {
            viewModel.setDebugInfoEnabled(true)
            runCurrent()
            assertThat(viewModel.seekerState.value.debugInfo).isEmpty()
            setVideoPlayer(mockPlayer)
            every { mockPlayer.debugInfo } returns "new player"

            getVideoPlayerListener().onReady()
            runCurrent()

            assertThat(viewModel.seekerState.value.debugInfo).isEqualTo("new player")
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun `init restores saved debug flag and discards old sample`() {
        every { Prefs.showPlayerDebugInfo } returns true
        updateSeekerState(SeekerState(debugInfo = "old"))

        initSession(aid = 10, cid = 111)

        assertThat(viewModel.uiState.value.debugInfoEnabled).isTrue()
        assertThat(viewModel.seekerState.value.debugInfo).isEmpty()
    }

    private fun courseDetailFixture(): CourseDetail =
        CourseDetail(
            seasonId = 61L,
            title = "课程标题",
            subtitle = "真实课程简介",
            cover = "course-cover",
            author = CourseAuthor(mid = 42L, uname = "课程讲师", avatar = "course-avatar"),
            episodes =
                listOf(
                    CourseEpisode(790, 10, 111, "第一课", duration = 60, status = 1, watchedHistory = 12),
                    CourseEpisode(795, 20, 222, "第二课", duration = 120, status = 1, watchedHistory = 20),
                    CourseEpisode(797, 30, 333, "锁定课", status = 2),
                ),
        )

    private suspend fun awaitCourseSwitch() {
        val field = PlayerViewModel::class.java.getDeclaredField("courseSwitchJob")
        field.isAccessible = true
        (field.get(viewModel) as? Job)?.join()
        awaitResourceLoad()
    }

    @Test
    fun `course metadata and retry keep independent episode namespace and settings`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            val profile = MediaProfileState(64, VideoCodec.HEVC, Audio.A64K)
            val danmaku = DanmakuState(scale = 0.75f, bold = false, allowOverlap = true)
            updateUiState {
                it.copy(
                    aid = 10,
                    cid = 111,
                    playbackSource = PlaybackSource.Course,
                    courseSeasonId = 61,
                    courseEpisodeId = 790,
                    mediaProfileState = profile,
                    playSpeed = 1.5f,
                    danmakuState = danmaku,
                )
            }
            coEvery { courseRepository.getCourseDetail(61) } returns courseDetailFixture()
            coEvery { courseRepository.getPlayData(10, 111, 790) } returns retryPlayData()
            assertThat(viewModel.loadCourseDetail()).isTrue()
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(12)
            assertThat(viewModel.uiState.value.description).isEqualTo("真实课程简介")
            assertThat(viewModel.uiState.value.authorName).isEqualTo("课程讲师")
            assertThat(viewModel.uiState.value.durationMillis).isEqualTo(60_000L)
            assertThat(viewModel.uiState.value.isPgc).isFalse()
            getVideoPlayerListener().onPlay()
            every { mockPlayer.currentPosition } returns 123_456L
            viewModel.retryPlayback()
            awaitResourceLoad()
            getVideoPlayerListener().onPlay()
            verify { mockPlayer.seekTo(123_456L) }
            coVerify(exactly = 1) { courseRepository.getPlayData(10, 111, 790) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
            coVerify(exactly = 0) { videoPlayRepository.getPgcPlayData(any(), any(), any(), any(), any()) }
            assertThat(viewModel.uiState.value.mediaProfileState).isEqualTo(profile)
            assertThat(viewModel.uiState.value.danmakuState).isEqualTo(danmaku)
            assertThat(viewModel.uiState.value.courseEpisodeId).isEqualTo(790L)
            assertThat(viewModel.uiState.value.epid).isNull()
        }

    @Test
    fun `course episode switch retains permitted course playlist and never loads UGC detail`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            coEvery { courseRepository.getCourseDetail(61) } returns courseDetailFixture()
            coEvery { courseRepository.getPlayData(20, 222, 795) } returns retryPlayData()
            updateUiState {
                it.copy(
                    aid = 10,
                    cid = 111,
                    playbackSource = PlaybackSource.Course,
                    courseSeasonId = 61,
                    courseEpisodeId = 790,
                )
            }
            assertThat(viewModel.loadCourseDetail()).isTrue()
            viewModel.playNewVideo(VideoListItem(20, 222, title = "第二课", courseSeasonId = 61, courseEpisodeId = 795))
            runCurrent()
            awaitCourseSwitch()
            assertThat(viewModel.uiState.value.isCourse).isTrue()
            assertThat(viewModel.uiState.value.courseEpisodeId).isEqualTo(795L)
            assertThat(viewModel.uiState.value.cid).isEqualTo(222L)
            assertThat(viewModel.uiState.value.lastPlayed).isEqualTo(20)
            assertThat(viewModel.uiState.value.title).isEqualTo("第二课")
            assertThat(viewModel.uiState.value.authorName).isEqualTo("课程讲师")
            coVerify(exactly = 1) { courseRepository.getCourseDetail(61) }
            verify {
                videoInfoRepository.updateCourseVideoList(
                    match { items ->
                        items.map { it.courseEpisodeId } == listOf(790L, 795L) && items.all { it.epid == null }
                    },
                )
            }
            coVerify(exactly = 0) { videoInfoRepository.loadVideoDetail(any(), any(), any()) }
            coVerify(exactly = 0) { videoInfoRepository.updateUgcPages(any()) }
            coVerify(exactly = 1) { courseRepository.getPlayData(20, 222, 795) }
        }

    @Test
    fun `locked course episode remains explicit error and cannot resolve video stream`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            coEvery { courseRepository.getCourseDetail(61) } returns courseDetailFixture()
            updateUiState {
                it.copy(
                    aid = 30,
                    cid = 333,
                    playbackSource = PlaybackSource.Course,
                    courseSeasonId = 61,
                    courseEpisodeId = 797,
                )
            }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            assertThat(viewModel.uiState.value.isBuffering).isFalse()
            coVerify(exactly = 0) { courseRepository.getPlayData(any(), any(), any()) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
        }

    @Test
    fun `stale course response cannot replace current normal video metadata`() =
        runPlayerTest {
            val result = CompletableDeferred<CourseDetail>()
            coEvery { courseRepository.getCourseDetail(61) } coAnswers { result.await() }
            updateUiState {
                it.copy(
                    aid = 10,
                    cid = 111,
                    playbackSource = PlaybackSource.Course,
                    courseSeasonId = 61,
                    courseEpisodeId = 790,
                )
            }
            val pending = launch { viewModel.loadCourseDetail() }
            runCurrent()
            updateUiState { it.copy(aid = 99, cid = 999, playbackSource = PlaybackSource.Ugc, title = "当前视频") }
            result.complete(courseDetailFixture())
            pending.join()
            assertThat(viewModel.uiState.value.title).isEqualTo("当前视频")
            assertThat(viewModel.uiState.value.authorName).isEmpty()
            verify(exactly = 0) { videoInfoRepository.updateCourseVideoList(any()) }
        }

    private suspend fun prepareCourseQueue(episodeId: Long = 790L) {
        setVideoPlayer(mockPlayer)
        val detail = courseDetailFixture()
        val queue = MutableStateFlow<List<VideoListItem>>(emptyList())
        every { videoInfoRepository.videoList } returns queue
        every { videoInfoRepository.updateCourseVideoList(any()) } answers {
            queue.value = firstArg()
        }
        coEvery { courseRepository.getCourseDetail(61) } returns detail
        coEvery { courseRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
        val episode = detail.episodes.first { it.id == episodeId }
        updateUiState {
            it.copy(
                aid = episode.aid,
                cid = episode.cid,
                playbackSource = PlaybackSource.Course,
                courseSeasonId = 61,
                courseEpisodeId = episodeId,
            )
        }
        assertThat(viewModel.loadCourseDetail()).isTrue()
    }

    @Test
    fun `course next action uses original course identity and course stream API`() =
        runPlayerTest {
            prepareCourseQueue()
            viewModel.playNextNow()
            runCurrent()
            awaitCourseSwitch()
            assertThat(viewModel.uiState.value.isCourse).isTrue()
            assertThat(viewModel.uiState.value.courseSeasonId).isEqualTo(61L)
            assertThat(viewModel.uiState.value.courseEpisodeId).isEqualTo(795L)
            coVerify(exactly = 1) { courseRepository.getPlayData(20, 222, 795) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
            coVerify(exactly = 0) { videoPlayRepository.getPgcPlayData(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `course previous action uses original course identity and course stream API`() =
        runPlayerTest {
            prepareCourseQueue(episodeId = 795L)
            viewModel.playPreviousNow()
            runCurrent()
            awaitCourseSwitch()
            assertThat(viewModel.uiState.value.isCourse).isTrue()
            assertThat(viewModel.uiState.value.courseEpisodeId).isEqualTo(790L)
            coVerify(exactly = 1) { courseRepository.getPlayData(10, 111, 790) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
            coVerify(exactly = 0) { videoPlayRepository.getPgcPlayData(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `course ended countdown preserves course identity through automatic next playback`() =
        runPlayerTest {
            prepareCourseQueue()
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            viewModel.onPlaybackEnded()
            runCurrent()
            assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()
            advanceTimeBy(5_000L)
            runCurrent()
            awaitCourseSwitch()
            assertThat(viewModel.uiState.value.isCourse).isTrue()
            assertThat(viewModel.uiState.value.courseEpisodeId).isEqualTo(795L)
            coVerify(exactly = 1) { courseRepository.getPlayData(20, 222, 795) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
            coVerify(exactly = 0) { videoPlayRepository.getPgcPlayData(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `failed course switch cannot save or upload old media position under new episode`() =
        runPlayerTest {
            prepareCourseQueue()
            every { Prefs.incognitoMode } returns false
            every { mockPlayer.currentPosition } returns 42_000L
            every { mockPlayer.duration } returns 60_000L
            coEvery { courseRepository.getPlayData(20, 222, 795) } throws IllegalStateException("course offline")
            viewModel.playNextNow()
            runCurrent()
            awaitCourseSwitch()
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            viewModel.detachPlayer()
            finalReports().children.forEach { it.join() }
            verify(exactly = 1) { courseRepository.rememberProgress(61, 790, 42) }
            verify(exactly = 0) { courseRepository.rememberProgress(61, 795, any()) }
            coVerify(exactly = 1) { courseRepository.sendHeartbeat(10, 111, 790, 61, 42) }
            coVerify(exactly = 0) { courseRepository.sendHeartbeat(any(), any(), 795, any(), any()) }
        }

    @Test
    fun `frame rate filtering controls defaults codecs manual quality and actual playback URLs`() =
        runPlayerTest {
            every { Prefs.filterAbove30Fps } returns true
            setVideoPlayer(mockPlayer)
            every { mockPlayer.currentPosition } returns 5_000L
            val data =
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(120, 7, "avc1.640034").copy(frameRate = "120"),
                            dashVideo(80, 7, "avc1.640028").copy(frameRate = "60"),
                            dashVideo(80, 12, "hev1.1.6.L120.90").copy(frameRate = "30000/1001"),
                            dashVideo(64, 12, "hev1.1.6.L120.90"),
                        ),
                    dashAudios = emptyList(),
                    codec = mapOf(120 to listOf("avc1"), 80 to listOf("avc1", "hev1")),
                )
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns data
            updateUiState { it.copy(aid = 10, cid = 333) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.availableQuality.keys).containsExactly(80, 64)
            assertThat(viewModel.uiState.value.availableVideoCodec).containsExactly(VideoCodec.HEVC)
            assertThat(viewModel.uiState.value.mediaProfileState.videoCodec).isEqualTo(VideoCodec.HEVC)
            verify { mockPlayer.playUrl("https://example.com/80-12.m4s", null) }
            verify(exactly = 0) { mockPlayer.playUrl("https://example.com/80-7.m4s", any()) }
            verify(exactly = 0) { mockPlayer.playUrl("https://example.com/120-7.m4s", any()) }

            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(64))
            advanceUntilIdle()
            verify { mockPlayer.playUrl("https://example.com/64-12.m4s", null) }
            verify { mockPlayer.seekTo(5_000L) }
            assertThat(viewModel.uiState.value.availableVideoCodec).containsExactly(VideoCodec.HEVC)
        }

    @Test
    fun `highest default retries the real maximum after initial failure and preserves later manual quality`() =
        runPlayerTest {
            every { Prefs.defaultQuality } returns Resolution.HighestAvailable
            setVideoPlayer(mockPlayer)
            val data =
                PlayData(
                    dashVideos = listOf(dashVideo(120, 7, "avc1.640034"), dashVideo(64, 7, "avc1.640028")),
                    dashAudios = emptyList(),
                )
            var requests = 0
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } coAnswers {
                if (++requests == 1) error("first request offline") else data
            }
            viewModel.init(
                aid = 10,
                cid = 333,
                epid = null,
                title = "最高可用",
                lastPlayed = 0,
                authorName = "",
            )
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(80)
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            assertThat(viewModel.uiState.value.availableQuality).isEmpty()
            viewModel.retryPlayback()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(120)
            assertThat(viewModel.uiState.value.availableQuality.keys).containsExactly(120, 64)
            verify { mockPlayer.playUrl("https://example.com/120-7.m4s", null) }

            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(64))
            runCurrent()
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(Resolution.HighestAvailable.code))
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(64)
            viewModel.retryPlayback()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(64)
            verify { mockPlayer.playUrl("https://example.com/64-7.m4s", null) }
            assertThat(requests).isEqualTo(3)
        }

    @Test
    fun `highest default falls from unsupported 4k to an actual decodable 1080 track`() =
        runPlayerTest {
            every { Prefs.defaultQuality } returns Resolution.HighestAvailable
            every { videoCapabilityProvider.isDecodable(any()) } answers {
                val profile = firstArg<dev.frost819.newbv.app.util.VideoDecodeProfile>()
                profile.width <= 1920 && profile.height <= 1080
            }
            setVideoPlayer(mockPlayer)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(120, 7, "avc1.640034", width = 3840, height = 2160),
                            dashVideo(120, 12, "hev1.1.6.L153.90", width = 3840, height = 2160),
                            dashVideo(80, 7, "avc1.640028"),
                        ),
                    dashAudios = emptyList(),
                )
            updateUiState { it.copy(aid = 10, cid = 333) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(80)
            assertThat(viewModel.uiState.value.mediaProfileState.videoCodec).isEqualTo(VideoCodec.AVC)
            verify { mockPlayer.playUrl("https://example.com/80-7.m4s", null) }
            verify(exactly = 0) { mockPlayer.playUrl("https://example.com/120-7.m4s", any()) }
            verify(exactly = 0) { mockPlayer.playUrl("https://example.com/120-12.m4s", any()) }
        }

    @Test
    fun `highest mode and decoder fallback cannot restore a frame filtered higher track`() =
        runPlayerTest {
            every { Prefs.defaultQuality } returns Resolution.HighestAvailable
            every { Prefs.filterAbove30Fps } returns true
            setVideoPlayer(mockPlayer)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(120, 7, "avc1.640034").copy(frameRate = "60"),
                            dashVideo(80, 7, "avc1.640028"),
                            dashVideo(64, 7, "avc1.640028"),
                        ),
                    dashAudios = emptyList(),
                )
            updateUiState { it.copy(aid = 10, cid = 333) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.availableQuality.keys).containsExactly(80, 64)
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(80)
            viewModel.uiEffect.test {
                getVideoPlayerListener().onVideoDecodeUnsupported()
                runCurrent()
                assertThat(awaitItem()).isInstanceOf(PlayerUiEffect.ShowToast::class.java)
            }
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(64)
            verify { mockPlayer.playUrl("https://example.com/64-7.m4s", null) }
            verify(exactly = 0) { mockPlayer.playUrl("https://example.com/120-7.m4s", any()) }
        }

    @Test
    fun `all frame filtered tracks give explicit error and no stale menu or decoder failure claim`() =
        runPlayerTest {
            every { Prefs.filterAbove60Fps } returns true
            setVideoPlayer(mockPlayer)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns
                PlayData(
                    dashVideos = listOf(dashVideo(80, 7, "avc1.640028").copy(frameRate = "90")),
                    dashAudios = emptyList(),
                )
            updateUiState {
                it.copy(
                    aid = 10,
                    cid = 333,
                    availableQuality = mapOf(80 to "旧画质"),
                    availableVideoCodec = listOf(VideoCodec.AVC),
                )
            }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            val error = viewModel.uiState.value.playerState as PlayerState.Error
            assertThat(error.message).contains("帧率过滤后无可用视频流")
            assertThat(error.message).doesNotContain("解码器不支持")
            assertThat(viewModel.uiState.value.availableQuality).isEmpty()
            assertThat(viewModel.uiState.value.availableVideoCodec).isEmpty()
            assertThat(viewModel.uiState.value.isBuffering).isFalse()
            verify(exactly = 0) { mockPlayer.playUrl(any(), any()) }
            verify(exactly = 0) { videoCapabilityProvider.isDecodable(any()) }
        }

    @Test
    fun `decode fallback cannot resurrect a frame filtered codec`() =
        runPlayerTest {
            every { Prefs.filterAbove30Fps } returns true
            setVideoPlayer(mockPlayer)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns
                PlayData(
                    dashVideos =
                        listOf(
                            dashVideo(80, 7, "avc1.640028"),
                            dashVideo(80, 12, "hev1.1.6.L120.90").copy(frameRate = "60"),
                        ),
                    dashAudios = emptyList(),
                )
            updateUiState { it.copy(aid = 10, cid = 333) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            getVideoPlayerListener().onVideoDecodeUnsupported()
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            verify(exactly = 1) { mockPlayer.playUrl("https://example.com/80-7.m4s", null) }
            verify(exactly = 0) { mockPlayer.playUrl("https://example.com/80-12.m4s", any()) }
        }

    @Test
    fun `unknown frame rate preview remains playable with filters enabled`() =
        runPlayerTest {
            every { Prefs.filterAbove30Fps } returns true
            setVideoPlayer(mockPlayer)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns
                PlayData(
                    dashVideos = listOf(dashVideo(80, 7, "").copy(frameRate = "", width = 0, height = 0)),
                    dashAudios = emptyList(),
                    codec = mapOf(80 to listOf("avc1")),
                    needPay = true,
                )
            updateUiState { it.copy(aid = 10, cid = 333) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            verify { mockPlayer.playUrl("https://example.com/80-7.m4s", null) }
            assertThat(viewModel.uiState.value.playerState).isNotInstanceOf(PlayerState.Error::class.java)
            assertThat(viewModel.uiState.value.availableQuality.keys).containsExactly(80)
        }

    @Test
    fun `disabling frame filter and retrying restores real previously excluded stream`() =
        runPlayerTest {
            every { Prefs.filterAbove60Fps } returns true
            setVideoPlayer(mockPlayer)
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns
                PlayData(
                    dashVideos = listOf(dashVideo(80, 7, "avc1.640028").copy(frameRate = "120")),
                    dashAudios = emptyList(),
                )
            updateUiState { it.copy(aid = 10, cid = 333) }
            viewModel.loadVideoWithResources()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.playerState).isInstanceOf(PlayerState.Error::class.java)
            every { Prefs.filterAbove60Fps } returns false
            viewModel.retryPlayback()
            awaitResourceLoad()
            verify(exactly = 1) { mockPlayer.playUrl("https://example.com/80-7.m4s", null) }
            assertThat(viewModel.uiState.value.availableQuality.keys).containsExactly(80)
            coVerify(exactly = 2) { videoPlayRepository.getPlayData(aid = 10, cid = 333, preferApiType = any()) }
        }

    @Test
    fun `disabled episode automation preserves manual next and last part collection uses separate switch`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousEpisodes } returns false
            every { Prefs.continuousCollections } returns true
            every { Prefs.continuousRecommendations } returns false
            val queue =
                MutableStateFlow(
                    listOf(
                        VideoListItem(10, 111, title = "P1"),
                        VideoListItem(10, 222, title = "P2"),
                        VideoListItem(20, 333, title = "合集下一项"),
                    ),
                )
            every { videoInfoRepository.videoList } returns queue
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.uiEffect.test {
                viewModel.onPlaybackEnded()
                runCurrent()
                assertThat(awaitItem()).isEqualTo(PlayerUiEffect.FinishActivity)
            }
            viewModel.playNextNow()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.cid).isEqualTo(222L)
            viewModel.onPlaybackEnded()
            runCurrent()
            assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()
            advanceTimeBy(5_000L)
            runCurrent()
            awaitResourceLoad()
            assertThat(viewModel.uiState.value.aid).isEqualTo(20L)
            coVerify(exactly = 1) { videoPlayRepository.getPlayData(20, 333, any()) }
        }

    @Test
    fun `PGC and course endings never borrow stale UGC related videos`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayRelated
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            every { videoInfoRepository.relatedVideos } returns
                MutableStateFlow(listOf(RelatedVideo(999, 888, "", "旧UGC", 1, null, false, null, 0, 0)))
            updateUiState { it.copy(aid = 10, cid = 111, epid = 51, playbackSource = PlaybackSource.Pgc) }
            viewModel.uiEffect.test {
                viewModel.onPlaybackEnded()
                runCurrent()
                assertThat(awaitItem()).isEqualTo(PlayerUiEffect.FinishActivity)
            }
            updateUiState {
                it.copy(epid = null, playbackSource = PlaybackSource.Course, courseSeasonId = 61, courseEpisodeId = 790)
            }
            viewModel.uiEffect.test {
                viewModel.onPlaybackEnded()
                runCurrent()
                assertThat(awaitItem()).isEqualTo(PlayerUiEffect.FinishActivity)
            }
            coVerify(exactly = 0) { videoInfoRepository.resolveRelatedPlayback(any(), any()) }
        }

    @Test
    fun `manual resource switch invalidates previous episode countdown`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousRecommendations } returns false
            every { videoInfoRepository.videoList } returns
                MutableStateFlow(listOf(VideoListItem(10, 111, title = "P1"), VideoListItem(10, 222, title = "旧下一P")))
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.onPlaybackEnded()
            runCurrent()
            viewModel.playNewVideo(VideoListItem(30, 333, title = "手动目标"))
            awaitResourceLoad()
            advanceTimeBy(6_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.aid).isEqualTo(30L)
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(10, 222, any()) }
            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
        }

    @Test
    fun `late related resolution cannot replace manually selected different resource`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayRelated
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            val related = RelatedVideo(20, 0, "", "待解析推荐", 1, null, false, null, 0, 0)
            every { videoInfoRepository.relatedVideos } returns MutableStateFlow(listOf(related))
            val release = CompletableDeferred<Unit>()
            coEvery { videoInfoRepository.resolveRelatedPlayback(related, any()) } coAnswers {
                withContext(NonCancellable) { release.await() }
                val target = VideoListItem(20, 222, title = "旧推荐")
                RelatedPlaybackResolution(target, listOf(target))
            }
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.onPlaybackEnded()
            runCurrent()
            advanceTimeBy(5_000L)
            runCurrent()
            viewModel.playNewVideo(VideoListItem(30, 333, title = "新目标"))
            awaitResourceLoad()
            release.complete(Unit)
            runCurrent()
            assertThat(viewModel.uiState.value.aid).isEqualTo(30L)
            verify(exactly = 0) { videoInfoRepository.updateVideoList(match { it.any { row -> row.aid == 20L } }) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(20, 222, any()) }
        }

    @Test
    fun `turning recommendation switch off during countdown cancels automatic candidate`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayRelated
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            every { videoInfoRepository.relatedVideos } returns
                MutableStateFlow(listOf(RelatedVideo(20, 222, "", "推荐", 1, null, false, null, 0, 0)))
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.onPlaybackEnded()
            runCurrent()
            every { Prefs.continuousRecommendations } returns false
            advanceTimeBy(5_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.aid).isEqualTo(10L)
            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
            coVerify(exactly = 0) { videoInfoRepository.resolveRelatedPlayback(any(), any()) }
        }

    @Test
    fun `seek and explicit media controls cancel countdown even while resource identity stays unchanged`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousRecommendations } returns false
            every { videoInfoRepository.videoList } returns
                MutableStateFlow(listOf(VideoListItem(10, 111, title = "P1"), VideoListItem(10, 222, title = "P2")))
            updateUiState { it.copy(aid = 10, cid = 111) }
            val controls: List<() -> Unit> =
                listOf(
                    { viewModel.seekToTime(12_000L) },
                    {
                        every { mockPlayer.isPlaying } returns true
                        viewModel.pausePlayback()
                    },
                    {
                        every { mockPlayer.isPlaying } returns false
                        viewModel.resumePlayback()
                    },
                    {
                        every { mockPlayer.isPlaying } returns true
                        viewModel.togglePlayPause()
                    },
                )
            controls.forEach { control ->
                viewModel.onPlaybackEnded()
                runCurrent()
                assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()
                control()
                advanceTimeBy(6_000L)
                runCurrent()
                assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
                assertThat(viewModel.uiState.value.cid).isEqualTo(111L)
            }
            verify { mockPlayer.seekTo(12_000L) }
            verify { mockPlayer.pause() }
            verify { mockPlayer.start() }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(10, 222, any()) }
        }

    @Test
    fun `recommendation failure reports an error without fabricating identity or starting another video`() =
        runPlayerTest {
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayRelated
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            val related = RelatedVideo(20, 0, "", "未知CID", 1, null, false, null, 0, 0)
            every { videoInfoRepository.relatedVideos } returns MutableStateFlow(listOf(related))
            coEvery { videoInfoRepository.resolveRelatedPlayback(related, any()) } throws
                IllegalStateException("missing CID")
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.uiEffect.test {
                viewModel.onPlaybackEnded()
                runCurrent()
                advanceTimeBy(5_000L)
                runCurrent()
                assertThat(awaitItem()).isEqualTo(PlayerUiEffect.ShowToast("连播视频加载失败，请手动选择"))
                expectNoEvents()
            }
            assertThat(viewModel.uiState.value.aid).isEqualTo(10L)
            assertThat(viewModel.uiState.value.cid).isEqualTo(111L)
            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
            verify(exactly = 0) { videoInfoRepository.updateVideoList(any()) }
        }

    @Test
    fun `PGC related completion preserves resolved EP season directory and uses only the PGC stream API`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayRelated
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            val related = RelatedVideo(20, 0, "", "PGC推荐", 1, null, true, 52, 0, 0)
            every { videoInfoRepository.relatedVideos } returns MutableStateFlow(listOf(related))
            val target =
                VideoListItem(20, 222, epid = 52, seasonId = 91, title = "第二集", cover = "ep-cover", pgcSubType = 2)
            val resolvedQueue = listOf(VideoListItem(19, 221, epid = 51, seasonId = 91, title = "第一集"), target)
            val queue = MutableStateFlow<List<VideoListItem>>(emptyList())
            every { videoInfoRepository.videoList } returns queue
            every { videoInfoRepository.updateVideoList(any()) } answers { queue.value = firstArg() }
            coEvery { videoInfoRepository.resolveRelatedPlayback(related, any()) } returns
                RelatedPlaybackResolution(target, resolvedQueue)
            coEvery { videoPlayRepository.getPgcPlayData(any(), any(), any(), any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.onPlaybackEnded()
            runCurrent()
            advanceTimeBy(5_000L)
            runCurrent()
            awaitResourceLoad()
            val state = viewModel.uiState.value
            assertThat(state.isPgc).isTrue()
            assertThat(state.epid).isEqualTo(52)
            assertThat(state.seasonId).isEqualTo(91)
            assertThat(state.subType).isEqualTo(2)
            assertThat(state.cover).isEqualTo("ep-cover")
            assertThat(queue.value).containsExactlyElementsIn(resolvedQueue).inOrder()
            coVerify(exactly = 1) { videoPlayRepository.getPgcPlayData(20, 222, 52, any(), any()) }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(any(), any(), any()) }
            coVerify(exactly = 0) { courseRepository.getPlayData(any(), any(), any()) }
        }

    @Test
    fun `disabled episode automation blocks course auto next without blocking manual course navigation`() =
        runPlayerTest {
            prepareCourseQueue()
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousEpisodes } returns false
            every { Prefs.continuousCollections } returns true
            viewModel.uiEffect.test {
                viewModel.onPlaybackEnded()
                runCurrent()
                assertThat(awaitItem()).isEqualTo(PlayerUiEffect.FinishActivity)
            }
            coVerify(exactly = 0) { courseRepository.getPlayData(any(), any(), any()) }
            viewModel.playNextNow()
            runCurrent()
            awaitCourseSwitch()
            assertThat(viewModel.uiState.value.courseEpisodeId).isEqualTo(795L)
            coVerify(exactly = 1) { courseRepository.getPlayData(20, 222, 795) }
        }

    @Test
    fun `PlayNext prioritizes an allowed sequence whereas disabled recommendation falls back from PlayRelated`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            val related = RelatedVideo(20, 222, "", "推荐", 1, null, false, null, 0, 0)
            every { videoInfoRepository.relatedVideos } returns MutableStateFlow(listOf(related))
            every { videoInfoRepository.videoList } returns
                MutableStateFlow(listOf(VideoListItem(10, 111, title = "P1"), VideoListItem(10, 333, title = "P2")))
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            listOf(ActionAfterPlay.PlayNext, ActionAfterPlay.PlayRelated).forEach { action ->
                every { Prefs.actionAfterPlay } returns action
                every { Prefs.continuousRecommendations } returns (action == ActionAfterPlay.PlayNext)
                updateUiState { it.copy(aid = 10, cid = 111) }
                viewModel.onPlaybackEnded()
                runCurrent()
                advanceTimeBy(5_000L)
                runCurrent()
                awaitResourceLoad()
                assertThat(viewModel.uiState.value.cid).isEqualTo(333L)
            }
            coVerify(exactly = 2) { videoPlayRepository.getPlayData(10, 333, any()) }
            coVerify(exactly = 0) { videoInfoRepository.resolveRelatedPlayback(any(), any()) }
        }

    @Test
    fun `queued completion exit cannot close a manually switched resource`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousRecommendations } returns false
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.uiEffect.test {
                viewModel.onPlaybackEnded()
                viewModel.playNewVideo(VideoListItem(30, 333, title = "手动新目标"))
                runCurrent()
                awaitResourceLoad()
                expectNoEvents()
            }
            assertThat(viewModel.uiState.value.aid).isEqualTo(30L)
        }

    @Test
    fun `natural pause around the ended listener event does not cancel real automatic next playback`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousRecommendations } returns false
            every { videoInfoRepository.videoList } returns
                MutableStateFlow(listOf(VideoListItem(10, 111, title = "P1"), VideoListItem(10, 222, title = "P2")))
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            listOf(false, true).forEach { pauseBeforeEnd ->
                updateUiState { it.copy(aid = 10, cid = 111) }
                val listener = getVideoPlayerListener()
                viewModel.uiEffect.test {
                    if (pauseBeforeEnd) listener.onPause()
                    listener.onEnd()
                    runCurrent()
                    assertThat(awaitItem()).isEqualTo(PlayerUiEffect.PlayEnded)
                    viewModel.onPlaybackEnded()
                    if (!pauseBeforeEnd) listener.onPause()
                    runCurrent()
                    assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()
                    advanceTimeBy(5_000L)
                    runCurrent()
                    awaitResourceLoad()
                    expectNoEvents()
                }
                assertThat(viewModel.uiState.value.cid).isEqualTo(222L)
            }
            coVerify(exactly = 2) { videoPlayRepository.getPlayData(10, 222, any()) }
        }

    @Test
    fun `PlayNext at the last item can use enabled real recommendation instead of exiting`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { videoInfoRepository.videoDetail } returns MutableStateFlow(fakeVideoDetail(111))
            val related = RelatedVideo(20, 222, "cover-20", "真实推荐", 1, null, false, null, 0, 0)
            every { videoInfoRepository.relatedVideos } returns MutableStateFlow(listOf(related))
            every { videoInfoRepository.videoList } returns
                MutableStateFlow(listOf(VideoListItem(10, 111, title = "末P")))
            val target = VideoListItem(20, 222, title = "真实推荐", cover = "cover-20")
            coEvery { videoInfoRepository.resolveRelatedPlayback(related, any()) } returns
                RelatedPlaybackResolution(target, listOf(target))
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111) }
            viewModel.uiEffect.test {
                viewModel.onPlaybackEnded()
                runCurrent()
                assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()
                advanceTimeBy(5_000L)
                runCurrent()
                awaitResourceLoad()
                expectNoEvents()
            }
            assertThat(viewModel.uiState.value.aid).isEqualTo(20L)
            assertThat(viewModel.uiState.value.cid).isEqualTo(222L)
            coVerify(exactly = 1) { videoInfoRepository.resolveRelatedPlayback(related, any()) }
            coVerify(exactly = 1) { videoPlayRepository.getPlayData(20, 222, any()) }
        }

    @Test
    fun `explicit quality replay invalidates the ended countdown for the same CID`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            setPlayData(retryPlayData())
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousRecommendations } returns false
            every { videoInfoRepository.videoList } returns
                MutableStateFlow(listOf(VideoListItem(10, 111, title = "P1"), VideoListItem(10, 222, title = "P2")))
            every { mockPlayer.currentPosition } returns 5_000L
            updateUiState {
                it.copy(
                    aid = 10,
                    cid = 111,
                    mediaProfileState = MediaProfileState(64, VideoCodec.AVC, Audio.A192K),
                )
            }
            viewModel.onPlaybackEnded()
            runCurrent()
            assertThat(viewModel.uiState.value.showSkipToNextEp).isTrue()
            viewModel.updateMediaProfile(MediaProfileSettingAction.SetQuality(80))
            runCurrent()
            advanceTimeBy(6_000L)
            runCurrent()
            assertThat(viewModel.uiState.value.cid).isEqualTo(111L)
            assertThat(viewModel.uiState.value.showSkipToNextEp).isFalse()
            assertThat(viewModel.uiState.value.mediaProfileState.qualityId).isEqualTo(80)
            verify(exactly = 1) { mockPlayer.playUrl("https://example.com/80-7.m4s", "https://example.com/a192.m4s") }
            verify { mockPlayer.seekTo(5_000L) }
            verify { mockPlayer.start() }
            coVerify(exactly = 0) { videoPlayRepository.getPlayData(10, 222, any()) }
        }

    @Test
    fun `completion exit already suspended in a slow collector is cancelled by manual resource switch`() =
        runPlayerTest {
            setVideoPlayer(mockPlayer)
            every { Prefs.actionAfterPlay } returns ActionAfterPlay.PlayNext
            every { Prefs.continuousRecommendations } returns false
            coEvery { videoPlayRepository.getPlayData(any(), any(), any()) } returns retryPlayData()
            updateUiState { it.copy(aid = 10, cid = 111) }
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val effects = mutableListOf<PlayerUiEffect>()
            val collector =
                launch {
                    viewModel.uiEffect.collect { effect ->
                        effects += effect
                        if (effect == PlayerUiEffect.PlayEnded) {
                            entered.complete(Unit)
                            release.await()
                        }
                    }
                }
            try {
                runCurrent()
                getVideoPlayerListener().onEnd()
                entered.await()
                viewModel.onPlaybackEnded()
                runCurrent()
                viewModel.playNewVideo(VideoListItem(30, 333, title = "手动新目标"))
                awaitResourceLoad()
                release.complete(Unit)
                runCurrent()
                assertThat(effects).containsExactly(PlayerUiEffect.PlayEnded)
                assertThat(viewModel.uiState.value.aid).isEqualTo(30L)
            } finally {
                release.complete(Unit)
                collector.cancelAndJoin()
            }
        }

    @Test
    fun `decoder size corrects API metadata and preserves sample aspect`() {
        getVideoPlayerListener().onVideoSizeChanged(2160, 3840, 1.2f)
        assertThat(viewModel.uiState.value.videoWidth).isEqualTo(2160)
        assertThat(viewModel.uiState.value.videoHeight).isEqualTo(3840)
        assertThat(viewModel.uiState.value.videoPixelWidthHeightRatio).isEqualTo(1.2f)
    }

    @Test
    fun `unknown decoder dimensions do not erase known video geometry`() {
        getVideoPlayerListener().onVideoSizeChanged(3840, 2160, 1f)
        getVideoPlayerListener().onVideoSizeChanged(0, 0, 1f)
        assertThat(viewModel.uiState.value.videoWidth).isEqualTo(3840)
        assertThat(viewModel.uiState.value.videoHeight).isEqualTo(2160)
    }

    @Test
    fun `invalid sample aspect falls back to square pixels`() {
        for (ratio in listOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, -1f)) {
            getVideoPlayerListener().onVideoSizeChanged(1920, 1080, ratio)
            assertThat(viewModel.uiState.value.videoPixelWidthHeightRatio).isEqualTo(1f)
        }
    }
}
