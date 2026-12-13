package dev.frost819.newbv.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** 每个弹窗独占一个安装包。下载和授权后的安装复用同一文件，释放时等待在途 IO。 */
internal class UpdatePackage(
    cacheDir: File,
) {
    private val mutex = Mutex()
    private val file = File(cacheDir, "$DIRECTORY/$processPrefix${UUID.randomUUID()}.apk")
    private var closed = false

    suspend fun useFile(action: suspend (File) -> Unit) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                check(!closed) { "Update package already closed" }
                file.parentFile?.mkdirs()
                try {
                    action(file)
                } catch (failure: Exception) {
                    file.delete()
                    throw failure
                }
            }
        }
    }

    suspend fun close() {
        withContext(NonCancellable + Dispatchers.IO) {
            mutex.withLock {
                closed = true
                file.delete()
            }
        }
    }

    companion object {
        private const val DIRECTORY = "update_downloader"
        private val processPrefix = "update-${UUID.randomUUID()}-"
        private val ownedName = Regex("update-[a-f0-9-]{36}-[a-f0-9-]{36}[.]apk")

        /** 应用是单进程。启动清理即使和首次下载并发，也跳过本次进程创建的所有包。 */
        fun cleanupStale(cacheDir: File) {
            File(cacheDir, DIRECTORY).listFiles()?.forEach { file ->
                val stale = ownedName.matches(file.name) && !file.name.startsWith(processPrefix)
                if (file.isFile && (stale || file.name == "update.apk")) file.delete()
            }
        }
    }
}
