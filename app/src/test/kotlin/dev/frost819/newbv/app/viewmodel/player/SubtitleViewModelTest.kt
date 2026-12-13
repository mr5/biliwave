package dev.frost819.newbv.app.viewmodel.player

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.action.player.SubtitleSettingAction
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiStatus
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiType
import dev.frost819.newbv.biliapi.entity.video.SubtitleType
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import dev.frost819.newbv.bilisubtitle.entity.Timestamp
import dev.frost819.newbv.data.datastore.ApiType
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.SubtitleStyle
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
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

/**
 * [SubtitleViewModel] 的单元测试。
 *
 * 验证字幕状态更新逻辑：字体大小、透明度、底部间距的设置。
 */
class SubtitleViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var videoPlayRepository: VideoPlayRepository
    private lateinit var loader: SubtitleLoader
    private lateinit var viewModel: SubtitleViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkObject(Prefs)
        every { Prefs.defaultSubtitleFontSize } returns 24
        every { Prefs.defaultSubtitleBackgroundOpacity } returns 0.4f
        every { Prefs.defaultSubtitleBottomPadding } returns 12
        every { Prefs.defaultSubtitleBold } returns false
        every { Prefs.defaultSubtitleStyle } returns SubtitleStyle.BlackWhite
        every { Prefs.defaultSubtitleStyle = any() } answers {}
        every { Prefs.autoLoadSubtitles } returns false
        every { Prefs.autoLoadAiSubtitles } returns false
        every { Prefs.apiType } returns ApiType.Web
        every { Prefs.defaultSubtitleBold = any() } answers {}
        every { Prefs.defaultSubtitleFontSize = any() } answers {}
        every { Prefs.defaultSubtitleBackgroundOpacity = any() } answers {}
        every { Prefs.defaultSubtitleBottomPadding = any() } answers {}

        videoPlayRepository = mockk()
        loader = mockk()
        viewModel = SubtitleViewModel(videoPlayRepository, loader)
    }

    @AfterEach
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state has default values`() {
        val state = viewModel.subtitleState.value
        assertThat(state.fontSize).isEqualTo(24)
        assertThat(state.opacity).isEqualTo(0.4f)
        assertThat(state.bottomPadding).isEqualTo(12)
        assertThat(state.bold).isFalse()
        assertThat(state.style).isEqualTo(SubtitleStyle.BlackWhite)
    }

    @Test
    fun `style changes persist without resetting subtitle or other appearance settings`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetBold(true))
            viewModel.updateSubtitleState(SubtitleSettingAction.SetFontSize(32))
            viewModel.updateSubtitleState(SubtitleSettingAction.SetOpacity(0.65f))
            viewModel.updateSubtitleState(SubtitleSettingAction.SetBottomPadding(20))
            viewModel.updateSubtitleState(SubtitleSettingAction.SetStyle(SubtitleStyle.Outline))
            val outlined = viewModel.subtitleState.value
            assertThat(outlined.style).isEqualTo(SubtitleStyle.Outline)
            assertThat(outlined.bold).isTrue()
            assertThat(outlined.fontSize).isEqualTo(32)
            assertThat(outlined.opacity).isEqualTo(0.65f)
            assertThat(outlined.bottomPadding).isEqualTo(20)
            verify(exactly = 1) { Prefs.defaultSubtitleStyle = SubtitleStyle.Outline }
            viewModel.updateSubtitleState(SubtitleSettingAction.SetStyle(SubtitleStyle.BlackWhite))
            assertThat(viewModel.subtitleState.value).isEqualTo(outlined.copy(style = SubtitleStyle.BlackWhite))
            verify(exactly = 1) { Prefs.defaultSubtitleStyle = SubtitleStyle.BlackWhite }
        }

    @Test
    fun `saved outline is applied when a later subtitle source loads`() =
        runTest(testDispatcher) {
            every { Prefs.defaultSubtitleStyle } returns SubtitleStyle.Outline
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns emptyList()
            viewModel.loadSubtitleList(aid = 1, cid = 2)
            advanceUntilIdle()
            assertThat(viewModel.subtitleState.value.style).isEqualTo(SubtitleStyle.Outline)
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
        }

    @Test
    fun `failed manual switch keeps previous cues and a valid empty track can still be selected`() =
        runTest(testDispatcher) {
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1), track(2))
            coEvery { loader.load("https://subtitle.test/1") } returns cues("原字幕")
            coEvery { loader.load("https://subtitle.test/2") } throws IllegalArgumentException()
            viewModel.loadSubtitleList(aid = 1, cid = 2)
            advanceUntilIdle()
            viewModel.selectSubtitle(1)
            advanceUntilIdle()
            viewModel.selectSubtitle(2)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(1L)
            assertThat(viewModel.subtitleData.value).isEqualTo(cues("原字幕"))
            coEvery { loader.load("https://subtitle.test/2") } returns emptyList()
            viewModel.selectSubtitle(2)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(2L)
            assertThat(viewModel.subtitleData.value).isEmpty()
        }

    @Test
    fun `initial subtitleId is -1`() {
        assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
    }

    @Test
    fun `updateSubtitleState SetFontSize updates font size`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetFontSize(32))
            advanceUntilIdle()

            assertThat(viewModel.subtitleState.value.fontSize).isEqualTo(32)
        }

    @Test
    fun `updateSubtitleState SetOpacity updates opacity`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetOpacity(0.8f))
            advanceUntilIdle()

            assertThat(viewModel.subtitleState.value.opacity).isEqualTo(0.8f)
        }

    @Test
    fun `updateSubtitleState SetBottomPadding updates padding`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetBottomPadding(24))
            advanceUntilIdle()

            assertThat(viewModel.subtitleState.value.bottomPadding).isEqualTo(24)
        }

    @Test
    fun `toggleSubtitle does nothing when subtitle list is empty`() =
        runTest(testDispatcher) {
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            viewModel.toggleSubtitle()
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
        }

    @Test
    fun `selectSubtitle minus one disables subtitle`() =
        runTest(testDispatcher) {
            viewModel.selectSubtitle(-1L)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            assertThat(viewModel.subtitleData.value).isEmpty()
        }

    @Test
    fun `clearSubtitle resets all subtitle state`() =
        runTest(testDispatcher) {
            viewModel.clearSubtitle()

            assertThat(viewModel.subtitleList.value).isEmpty()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            assertThat(viewModel.subtitleData.value).isEmpty()
        }

    @Test
    fun `updateSubtitleState SetFontSize persists to Prefs`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetFontSize(48))
            advanceUntilIdle()

            verify { Prefs.defaultSubtitleFontSize = 48 }
        }

    @Test
    fun `updateSubtitleState SetOpacity persists to Prefs`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetOpacity(0.6f))
            advanceUntilIdle()

            verify { Prefs.defaultSubtitleBackgroundOpacity = 0.6f }
        }

    @Test
    fun `updateSubtitleState SetBottomPadding persists to Prefs`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetBottomPadding(30))
            advanceUntilIdle()

            verify { Prefs.defaultSubtitleBottomPadding = 30 }
        }

    @Test
    fun `updateSubtitleState with no change is no-op`() =
        runTest(testDispatcher) {
            val initialFontSize = viewModel.subtitleState.value.fontSize
            viewModel.updateSubtitleState(SubtitleSettingAction.SetFontSize(initialFontSize))
            advanceUntilIdle()

            assertThat(viewModel.subtitleState.value.fontSize).isEqualTo(initialFontSize)
        }

    @Test
    fun `toggleSubtitle does nothing when subtitle is active and list is empty`() =
        runTest(testDispatcher) {
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            viewModel.toggleSubtitle()
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
        }

    private fun track(
        id: Long,
        ai: Boolean = false,
    ) = Subtitle(
        id,
        if (ai) "ai-zh" else "zh-CN",
        "轨道$id",
        "https://subtitle.test/$id",
        if (ai) SubtitleType.AI else SubtitleType.CC,
        SubtitleAiType.Normal,
        SubtitleAiStatus.None,
    )

    private fun cues(text: String) =
        listOf(
            SubtitleItem(Timestamp(0, 0, 0, 0), Timestamp(0, 0, 10, 0), text),
        )

    @Test
    fun `automatic loading disabled still exposes every real manual track without downloading`() =
        runTest(testDispatcher) {
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1), track(2, true))
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleList.value.map { it.id }).containsExactly(1L, 2L).inOrder()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            coVerify(exactly = 0) { loader.load(any()) }
        }

    @Test
    fun `automatic loading chooses real manual captions and parses selected content through loader`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(2, true), track(1))
            coEvery { loader.load("https://subtitle.test/1") } returns cues("真实人工字幕")
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(1L)
            assertThat(
                viewModel.subtitleData.value
                    .single()
                    .content,
            ).isEqualTo("真实人工字幕")
            coVerify(exactly = 0) { loader.load("https://subtitle.test/2") }
        }

    @Test
    fun `AI fallback requires permission but explicit manual AI selection always works`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(2, true))
            coEvery { loader.load(any()) } returns cues("真实AI字幕")
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            coVerify(exactly = 0) { loader.load(any()) }
            viewModel.selectSubtitle(2)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(2L)
            every { Prefs.autoLoadAiSubtitles } returns true
            viewModel.loadSubtitleList(10, 200)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(2L)
            coVerify(exactly = 2) { loader.load("https://subtitle.test/2") }
        }

    @Test
    fun `manual off before list completion prevents automatic selection until next source`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            val pending = CompletableDeferred<List<Subtitle>>()
            coEvery { videoPlayRepository.getSubtitle(10, 100, any()) } coAnswers { pending.await() }
            coEvery { videoPlayRepository.getSubtitle(10, 200, any()) } returns listOf(track(2))
            coEvery { loader.load(any()) } returns cues("下一视频")
            viewModel.loadSubtitleList(10, 100)
            runCurrent()
            viewModel.selectSubtitle(-1)
            pending.complete(listOf(track(1)))
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            coVerify(exactly = 0) { loader.load(any()) }
            viewModel.loadSubtitleList(10, 200)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(2L)
        }

    @Test
    fun `manual close cancels pending auto download and late response cannot reopen captions`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            val pending = CompletableDeferred<List<SubtitleItem>>()
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1))
            coEvery { loader.load(any()) } coAnswers { withContext(NonCancellable) { pending.await() } }
            viewModel.loadSubtitleList(10, 100)
            runCurrent()
            viewModel.selectSubtitle(-1)
            pending.complete(cues("迟到字幕"))
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            assertThat(viewModel.subtitleData.value).isEmpty()
            coVerify(exactly = 1) { loader.load(any()) }
        }

    @Test
    fun `manual new track beats old automatic response and same source list refresh`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            val pending = CompletableDeferred<List<SubtitleItem>>()
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1), track(2, true))
            coEvery { loader.load("https://subtitle.test/1") } coAnswers
                { withContext(NonCancellable) { pending.await() } }
            coEvery { loader.load("https://subtitle.test/2") } returns cues("手选字幕")
            viewModel.loadSubtitleList(10, 100)
            runCurrent()
            viewModel.selectSubtitle(2)
            runCurrent()
            assertThat(viewModel.subtitleId.value).isEqualTo(2L)
            pending.complete(cues("迟到自动字幕"))
            advanceUntilIdle()
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(2L)
            assertThat(
                viewModel.subtitleData.value
                    .single()
                    .content,
            ).isEqualTo("手选字幕")
            coVerify(exactly = 1) { loader.load("https://subtitle.test/1") }
        }

    @Test
    fun `late subtitle list cannot replace new video tracks`() =
        runTest(testDispatcher) {
            val pending = CompletableDeferred<List<Subtitle>>()
            coEvery { videoPlayRepository.getSubtitle(10, 100, any()) } coAnswers
                { withContext(NonCancellable) { pending.await() } }
            coEvery { videoPlayRepository.getSubtitle(10, 200, any()) } returns listOf(track(2))
            viewModel.loadSubtitleList(10, 100)
            runCurrent()
            viewModel.loadSubtitleList(10, 200)
            runCurrent()
            pending.complete(listOf(track(1)))
            advanceUntilIdle()
            assertThat(viewModel.subtitleList.value.map { it.id }).containsExactly(2L)
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
        }

    @Test
    fun `late downloaded cue cannot replace subtitles of the next video`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            val pending = CompletableDeferred<List<SubtitleItem>>()
            coEvery { videoPlayRepository.getSubtitle(10, 100, any()) } returns listOf(track(1))
            coEvery { videoPlayRepository.getSubtitle(10, 200, any()) } returns listOf(track(2))
            coEvery { loader.load("https://subtitle.test/1") } coAnswers
                { withContext(NonCancellable) { pending.await() } }
            coEvery { loader.load("https://subtitle.test/2") } returns cues("新视频字幕")
            viewModel.loadSubtitleList(10, 100)
            runCurrent()
            viewModel.loadSubtitleList(10, 200)
            runCurrent()
            pending.complete(cues("旧视频字幕"))
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(2L)
            assertThat(
                viewModel.subtitleData.value
                    .single()
                    .content,
            ).isEqualTo("新视频字幕")
        }

    @Test
    fun `failed automatic download never claims a selected or visible caption`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1))
            coEvery { loader.load(any()) } throws IOException("offline")
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            assertThat(viewModel.subtitleData.value).isEmpty()
        }

    @Test
    fun `bold style affects state and is persisted with original numeric settings`() =
        runTest(testDispatcher) {
            viewModel.updateSubtitleState(SubtitleSettingAction.SetBold(true))
            assertThat(viewModel.subtitleState.value.bold).isTrue()
            verify { Prefs.defaultSubtitleBold = true }
            viewModel.updateSubtitleState(SubtitleSettingAction.SetFontSize(100))
            viewModel.updateSubtitleState(SubtitleSettingAction.SetBottomPadding(-2))
            viewModel.updateSubtitleState(SubtitleSettingAction.SetOpacity(Float.NaN))
            assertThat(viewModel.subtitleState.value.fontSize).isEqualTo(48)
            assertThat(viewModel.subtitleState.value.bottomPadding).isEqualTo(0)
            assertThat(viewModel.subtitleState.value.opacity).isEqualTo(0.4f)
        }

    @Test
    fun `unchanged automatic track is not downloaded again on same source refresh`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1))
            coEvery { loader.load(any()) } returns cues("同一字幕")
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(1L)
            coVerify(exactly = 1) { loader.load(any()) }
        }

    @Test
    fun `same source refresh clears an automatic track when no allowed track remains`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1))
            coEvery { loader.load(any()) } returns cues("即将移除的字幕")
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(2, true))
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleList.value.map { it.id }).containsExactly(2L)
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            assertThat(viewModel.subtitleData.value).isEmpty()
            coVerify(exactly = 1) { loader.load(any()) }
        }

    @Test
    fun `disabling automatic preference clears automatic captions but preserves a manual selection`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1))
            coEvery { loader.load(any()) } returns cues("有效字幕")
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            every { Prefs.autoLoadSubtitles } returns false
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            viewModel.selectSubtitle(1)
            advanceUntilIdle()
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            assertThat(viewModel.subtitleId.value).isEqualTo(1L)
            assertThat(
                viewModel.subtitleData.value
                    .single()
                    .content,
            ).isEqualTo("有效字幕")
        }

    @Test
    fun `invalid next source clears current captions without querying the server`() =
        runTest(testDispatcher) {
            every { Prefs.autoLoadSubtitles } returns true
            coEvery { videoPlayRepository.getSubtitle(any(), any(), any()) } returns listOf(track(1))
            coEvery { loader.load(any()) } returns cues("旧源字幕")
            viewModel.loadSubtitleList(10, 100)
            advanceUntilIdle()
            viewModel.loadSubtitleList(10, 0)
            advanceUntilIdle()
            assertThat(viewModel.subtitleList.value).isEmpty()
            assertThat(viewModel.subtitleId.value).isEqualTo(-1L)
            assertThat(viewModel.subtitleData.value).isEmpty()
            coVerify(exactly = 1) { videoPlayRepository.getSubtitle(any(), any(), any()) }
        }
}
