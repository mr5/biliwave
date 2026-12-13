package dev.frost819.newbv.app.update

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.UUID

class UpdatePackageTest {
    @Test
    fun `close before download prevents late file creation`(
        @TempDir dir: File,
    ) = runBlocking {
        val update = UpdatePackage(dir)
        update.close()
        val result = runCatching { update.useFile { it.writeText("late") } }
        assertThat(result.isFailure).isTrue()
        assertThat(dir.listFiles()).isEmpty()
    }

    @Test
    fun `interrupted download cannot leave a partial package`(
        @TempDir dir: File,
    ) = runBlocking {
        val update = UpdatePackage(dir)
        val writing = CompletableDeferred<File>()
        val download =
            launch {
                update.useFile { file ->
                    file.writeText("partial")
                    writing.complete(file)
                    awaitCancellation()
                }
            }
        val file = withTimeout(5_000) { writing.await() }
        val cleanup = async { update.close() }
        download.cancelAndJoin()
        cleanup.await()
        assertThat(file.exists()).isFalse()
    }

    @Test
    fun `startup only removes abandoned files and permission retry keeps the correct download`(
        @TempDir dir: File,
    ) = runBlocking {
        val first = UpdatePackage(dir)
        val second = UpdatePackage(dir)
        first.useFile { it.writeText("first") }
        second.useFile { it.writeText("second") }
        val downloads = File(dir, "update_downloader")
        val stale = File(downloads, "update-${UUID.randomUUID()}-${UUID.randomUUID()}.apk")
        val legacy = File(downloads, "update.apk")
        val other = File(downloads, "other.apk")
        listOf(stale, legacy, other).forEach { it.writeText("old") }
        UpdatePackage.cleanupStale(dir)
        assertThat(stale.exists()).isFalse()
        assertThat(legacy.exists()).isFalse()
        assertThat(other.exists()).isTrue()
        first.close()
        second.useFile { assertThat(it.readText()).isEqualTo("second") }
        second.close()
        assertThat(downloads.listFiles()?.toList()).containsExactly(other)
    }
}
