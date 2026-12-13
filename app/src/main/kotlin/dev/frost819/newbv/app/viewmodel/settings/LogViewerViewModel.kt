package dev.frost819.newbv.app.viewmodel.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.network.HttpServer
import dev.frost819.newbv.core.log.CrashHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import javax.inject.Inject

@HiltViewModel
class LogViewerViewModel
    @Inject
    constructor(
        private val httpServer: HttpServer,
        private val crashHandler: CrashHandler,
    ) : ViewModel() {
        private val state = MutableStateFlow(LogViewerUiState())
        val uiState = state.asStateFlow()
        private val refreshMutex = Mutex()
        private var shareJob: Job? = null

        init {
            refreshLogs()
        }

        fun refreshLogs(createManual: Boolean = false) {
            viewModelScope.launch(Dispatchers.IO) {
                refreshMutex.withLock {
                    val failed = createManual && crashHandler.createManualLog() == null
                    val logs = crashHandler.listManualLogs() + crashHandler.listCrashLogs()
                    val sorted = logs.sortedByDescending { it.lastModified() }
                    state.update { it.copy(logFiles = sorted, createFailed = failed) }
                }
            }
        }

        fun toggleSharing(file: File) {
            if (file !in state.value.logFiles) return
            val stopping = state.value.sharedFile == file
            stopSharing()
            if (stopping) return

            state.update { it.copy(sharedFile = file) }
            shareJob =
                viewModelScope.launch {
                    try {
                        httpServer.share(file).collect { url -> state.update { it.copy(shareUrl = url) } }
                        state.update { it.copy(sharedFile = null, shareUrl = null) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        state.update { it.copy(sharedFile = null, shareUrl = null, shareFailed = true) }
                    }
                }
        }

        fun stopSharing() {
            shareJob?.cancel()
            shareJob = null
            state.update { it.copy(sharedFile = null, shareUrl = null, shareFailed = false) }
        }
    }

data class LogViewerUiState(
    val logFiles: List<File> = emptyList(),
    val sharedFile: File? = null,
    val shareUrl: String? = null,
    val shareFailed: Boolean = false,
    val createFailed: Boolean = false,
)
