package dev.frost819.newbv.app.viewmodel.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.ui.action.player.SubtitleSettingAction
import dev.frost819.newbv.app.ui.state.player.SubtitleState
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Locale
import javax.inject.Inject
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/**
 * 字幕列表、自动选择、手动覆盖与显示配置。
 *
 * 自动选择是本应用策略：优先人工字幕，在同类中优先系统语言；仅允许 AI 时才回退 AI。
 * 手选和关闭优先于自动选择，直到切换视频。每次请求校验来源与选择代次，旧响应不能恢复字幕。
 */
@HiltViewModel
class SubtitleViewModel
    @Inject
    constructor(
        private val videoPlayRepository: VideoPlayRepository,
        private val loader: SubtitleLoader,
    ) : ViewModel() {
        private val logger = Loggers.get("SubtitleViewModel")
        private val mutableStyle = MutableStateFlow(readSubtitleStyle())

        /** 当前播放器与预览共用的字幕显示参数。 */
        val subtitleState = mutableStyle.asStateFlow()
        private val mutableList = MutableStateFlow<List<Subtitle>>(emptyList())

        /** 服务端真实字幕轨道，保留手选 AI 和关闭入口。 */
        val subtitleList = mutableList.asStateFlow()
        private val mutableId = MutableStateFlow(-1L)

        /** 已成功下载并选中的轨道；-1 为关闭。 */
        val subtitleId = mutableId.asStateFlow()
        private val mutableData = MutableStateFlow<List<SubtitleItem>>(emptyList())

        /** 当前有效轨道的真实字幕条目。 */
        val subtitleData = mutableData.asStateFlow()
        private var source: Pair<Long, Long>? = null
        private var sourceGeneration = 0L
        private var listGeneration = 0L
        private var selectionGeneration = 0L
        private var manualSelection = false
        private var listJob: Job? = null
        private var downloadJob: Job? = null

        /** 加载当前视频轨道；同源刷新不会覆盖用户手选或关闭，换源才重启自动选择。 */
        fun loadSubtitleList(
            aid: Long,
            cid: Long,
        ) {
            if (aid <= 0L || cid <= 0L) {
                clearSubtitle()
                return
            }
            val nextSource = aid to cid
            if (source != nextSource) {
                clearSubtitle()
                source = nextSource
            }
            mutableStyle.value = readSubtitleStyle()
            listJob?.cancel()
            val requestSource = sourceGeneration
            val requestList = ++listGeneration
            listJob =
                viewModelScope.launch {
                    try {
                        val apiType = if (Prefs.apiType == DataApiType.App) ApiType.App else ApiType.Web
                        val list =
                            withTimeout(20_000L) {
                                videoPlayRepository.getSubtitle(aid = aid, cid = cid, preferApiType = apiType)
                            }
                        currentCoroutineContext().ensureActive()
                        if (requestSource != sourceGeneration || requestList != listGeneration) return@launch
                        mutableList.value = list.distinctBy { it.id }
                        if (!manualSelection) applyAutomaticSelection()
                    } catch (error: TimeoutCancellationException) {
                        logger.warn { "Load subtitle list timed out" }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        logger.warn { "Load subtitle list failed: $error" }
                    }
                }
        }

        /** 清空源与所有在途请求；即使旧请求不配合取消，也不能回写新视频。 */
        fun clearSubtitle() {
            sourceGeneration++
            listGeneration++
            listJob?.cancel()
            stopSubtitle()
            source = null
            manualSelection = false
            mutableList.value = emptyList()
        }

        /** 用户明确手选轨道，或以 -1 关闭；关闭立即取消下载并保持到下一视频。 */
        fun selectSubtitle(id: Long) {
            if (id == -1L) {
                manualSelection = true
                stopSubtitle()
                return
            }
            val subtitle = mutableList.value.firstOrNull { it.id == id && it.id > 0L && it.url.isNotBlank() } ?: return
            manualSelection = true
            requestSubtitle(subtitle)
        }

        private fun applyAutomaticSelection() {
            val selected =
                if (Prefs.autoLoadSubtitles) {
                    SubtitleAutoSelection.choose(mutableList.value, Prefs.autoLoadAiSubtitles, Locale.getDefault())
                } else {
                    null
                }
            when {
                selected == null -> stopSubtitle()
                selected.id != mutableId.value -> requestSubtitle(selected)
            }
        }

        private fun stopSubtitle() {
            selectionGeneration++
            downloadJob?.cancel()
            mutableId.value = -1L
            mutableData.value = emptyList()
        }

        private fun requestSubtitle(subtitle: Subtitle) {
            downloadJob?.cancel()
            val requestSource = sourceGeneration
            val requestSelection = ++selectionGeneration
            downloadJob =
                viewModelScope.launch {
                    try {
                        val data = withTimeout(20_000L) { loader.load(subtitle.url) }
                        currentCoroutineContext().ensureActive()
                        if (requestSource != sourceGeneration || requestSelection != selectionGeneration) return@launch
                        mutableData.value = data
                        mutableId.value = subtitle.id
                    } catch (error: TimeoutCancellationException) {
                        logger.warn { "Subtitle download timed out" }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        logger.warn { "Subtitle download failed: $error" }
                    }
                }
        }

        /** 手动开关不受自动 AI 偏好限制；用户仍可主动选服务器提供的 AI 轨。 */
        fun toggleSubtitle() {
            if (mutableId.value != -1L) {
                selectSubtitle(-1L)
            } else {
                mutableList.value.firstOrNull { it.id > 0L && it.url.isNotBlank() }?.let { selectSubtitle(it.id) }
            }
        }

        /** 更新当前显示与真实持久偏好，播放器和全局设置预览使用相同参数。 */
        fun updateSubtitleState(action: SubtitleSettingAction) {
            val old = mutableStyle.value
            val new =
                when (action) {
                    is SubtitleSettingAction.SetFontSize -> old.copy(fontSize = action.sp.coerceIn(8, 48))
                    is SubtitleSettingAction.SetOpacity ->
                        old.copy(
                            opacity =
                                action.opacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: old.opacity,
                        )
                    is SubtitleSettingAction.SetBottomPadding -> old.copy(bottomPadding = action.dp.coerceIn(0, 48))
                    is SubtitleSettingAction.SetBold -> old.copy(bold = action.enabled)
                    is SubtitleSettingAction.SetStyle -> old.copy(style = action.style)
                }
            if (old == new) return
            mutableStyle.value = new
            when (action) {
                is SubtitleSettingAction.SetFontSize -> Prefs.defaultSubtitleFontSize = new.fontSize
                is SubtitleSettingAction.SetOpacity -> Prefs.defaultSubtitleBackgroundOpacity = new.opacity
                is SubtitleSettingAction.SetBottomPadding -> Prefs.defaultSubtitleBottomPadding = new.bottomPadding
                is SubtitleSettingAction.SetBold -> Prefs.defaultSubtitleBold = new.bold
                is SubtitleSettingAction.SetStyle -> Prefs.defaultSubtitleStyle = new.style
            }
        }
    }

private fun readSubtitleStyle() =
    SubtitleState(
        fontSize = Prefs.defaultSubtitleFontSize.coerceIn(8, 48),
        opacity = Prefs.defaultSubtitleBackgroundOpacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.4f,
        bottomPadding = Prefs.defaultSubtitleBottomPadding.coerceIn(0, 48),
        bold = Prefs.defaultSubtitleBold,
        style = Prefs.defaultSubtitleStyle,
    )
