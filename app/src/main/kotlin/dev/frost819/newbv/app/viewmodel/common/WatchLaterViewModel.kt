package dev.frost819.newbv.app.viewmodel.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.repositories.ToViewRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import dev.frost819.newbv.data.datastore.ApiType as DataApiType

/** 稍后再看操作产生的一次性界面效果。 */
sealed interface WatchLaterEffect {
    /** 显示操作结果提示。 */
    data class ShowToast(
        val message: String,
    ) : WatchLaterEffect
}

/**
 * 稍后再看通用 ViewModel。
 *
 * 可在任意页面通过 `hiltViewModel<WatchLaterViewModel>()` 获取，
 * 提供添加/移除稍后再看的能力，无需修改各页面已有的 ViewModel。
 *
 * @param toViewRepository 稍后再看仓库。
 */
@HiltViewModel
class WatchLaterViewModel
    @Inject
    constructor(
        private val toViewRepository: ToViewRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("WatchLaterViewModel")

        private fun prefApiType(): ApiType = if (Prefs.apiType == DataApiType.App) ApiType.App else ApiType.Web

        private val _effect = MutableSharedFlow<WatchLaterEffect>()

        /** 添加、移除或读取失败时的提示。 */
        val effect = _effect.asSharedFlow()

        private val _addedAids = MutableStateFlow<Set<Long>>(emptySet())

        /** 已从服务端确认加入稍后再看的 AV 号；初始为空，调用 [loadMembership] 后填充。 */
        val addedAids = _addedAids.asStateFlow()

        private val _pendingAids = MutableStateFlow<Set<Long>>(emptySet())

        /** 正在查询或修改的 AV 号，用于禁止同一视频重复提交。 */
        val pendingAids = _pendingAids.asStateFlow()

        private val membershipMutex = Mutex()
        private var membershipLoaded = false
        private val membershipOverrides = mutableMapOf<Long, Boolean>()

        /**
         * 登录后读取真实稍后再看成员；成功后缓存，失败可重试，未登录时不发请求。
         * 当前仓库使用返回完整列表的 HTTP 接口，返回的 cursor 固定为零，无分页请求。
         */
        fun loadMembership() {
            if (!Prefs.isLogin) return
            viewModelScope.launch {
                try {
                    ensureMembership()
                } catch (error: Exception) {
                    reportFailure("读取稍后再看失败", error)
                }
            }
        }

        /**
         * 根据真实成员状态添加或移除视频；首次操作先读取列表，读取失败时不执行写入。
         * 同一 AV 号的操作进行中时忽略后续点击。
         *
         * @param aid 视频 AV 号。
         * @param bvid 视频 BV 号（可选，仅添加时使用）。
         */
        fun toggle(
            aid: Long,
            bvid: String? = null,
        ) {
            if (!Prefs.isLogin) {
                viewModelScope.launch { _effect.emit(WatchLaterEffect.ShowToast("请先登录")) }
                return
            }
            changeMembership(aid, bvid, added = null)
        }

        /**
         * 添加视频到稍后再看；服务端成功后更新 [addedAids]。
         *
         * @param aid 视频 AV 号。
         * @param bvid 视频 BV 号（可选）。
         */
        fun addToView(
            aid: Long,
            bvid: String? = null,
        ) {
            changeMembership(aid, bvid, added = true)
        }

        /**
         * 从稍后再看移除视频；服务端成功后更新 [addedAids]。
         *
         * @param aid 视频 AV 号。
         */
        fun delToView(aid: Long) {
            changeMembership(aid, bvid = null, added = false)
        }

        private suspend fun ensureMembership() {
            membershipMutex.withLock {
                if (membershipLoaded || !Prefs.isLogin) return
                val data = withTimeout(15_000) { toViewRepository.getToView(0, prefApiType()) }
                // 列表查询期间可能有兼容 API 的写操作完成，保留这些更新以免被旧快照覆盖。
                _addedAids.value =
                    data.data.map { it.oid }.toSet().toMutableSet().apply {
                        membershipOverrides.forEach { (aid, added) ->
                            if (added) add(aid) else remove(aid)
                        }
                    }
                membershipLoaded = true
            }
        }

        private fun changeMembership(
            aid: Long,
            bvid: String?,
            added: Boolean?,
        ) {
            if (aid in _pendingAids.value) return
            _pendingAids.update { it + aid }
            viewModelScope.launch {
                var shouldAdd = added
                try {
                    if (shouldAdd == null) {
                        ensureMembership()
                        if (!Prefs.isLogin) return@launch
                        shouldAdd = aid !in _addedAids.value
                    }
                    withTimeout(15_000) {
                        if (shouldAdd == true) {
                            toViewRepository.addToView(aid, bvid, prefApiType())
                        } else {
                            toViewRepository.delToView(aid, viewed = false, preferApiType = prefApiType())
                        }
                    }
                    val isAdded = shouldAdd == true
                    membershipOverrides[aid] = isAdded
                    _addedAids.update { if (isAdded) it + aid else it - aid }
                    _effect.emit(WatchLaterEffect.ShowToast(if (isAdded) "已添加到稍后再看" else "已移除稍后再看"))
                } catch (error: Exception) {
                    val action =
                        when (shouldAdd) {
                            true -> "添加失败"
                            false -> "移除失败"
                            null -> "读取稍后再看失败"
                        }
                    reportFailure(action, error)
                } finally {
                    _pendingAids.update { it - aid }
                }
            }
        }

        private suspend fun reportFailure(
            action: String,
            error: Exception,
        ) {
            if (error is CancellationException && error !is TimeoutCancellationException) throw error
            logger.error(error) { action }
            val reason = if (error is TimeoutCancellationException) "请求超时" else error.message ?: "未知错误"
            _effect.emit(WatchLaterEffect.ShowToast("$action: $reason"))
        }
    }

/**
 * 收集 [WatchLaterViewModel] 的 effect 并显示 Toast。
 *
 * 在使用 [WatchLaterViewModel] 的页面中调用此 Composable 即可自动显示 toast。
 */
@Composable
fun CollectWatchLaterEffects(watchLaterViewModel: WatchLaterViewModel) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        watchLaterViewModel.effect.collect { effect ->
            when (effect) {
                is WatchLaterEffect.ShowToast -> {
                    ToastUtils.show(context, effect.message)
                }
            }
        }
    }
}
