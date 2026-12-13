package dev.frost819.newbv.core.log

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CrashHandlerStorageTest {
    @Test
    fun `new summaries exclude credentials and old files remain private`(
        @TempDir root: File,
    ) {
        val manager = mockk<PackageManager>()
        val context = mockk<Context>()
        every { context.filesDir } returns root
        every { context.packageManager } returns manager
        every { context.packageName } returns "test"
        every { manager.getPackageInfo("test", 0) } returns mockk<PackageInfo>(relaxed = true)
        val dir = File(root, CrashHandler.LOG_DIR).apply { mkdirs() }
        val legacy = File(dir, "logs_crash_old.log").apply { writeText("SECRET") }
        val queued = File(dir, "logs_crash_v2_pending.json").apply { writeText("SECRET") }
        val handler = CrashHandler(context, maxLogCount = 1)
        val manual = requireNotNull(handler.createManualLog())
        handler.handleCrash(IllegalStateException("cookie=SECRET", RuntimeException("access_key=SECRET")))
        val crash = handler.listCrashLogs().single()
        assertThat(handler.listManualLogs()).containsExactly(manual)
        assertThat(crash.readText()).contains("Caused by: java.lang.RuntimeException")
        assertThat(crash.readText()).doesNotContain("SECRET")
        assertThat(manual.readText()).doesNotContain("SECRET")

        val outdated = File(dir, "logs_crash_v2_older.log").apply { writeText("outdated") }
        check(outdated.setLastModified(crash.lastModified() - 10_000L))
        handler.cleanupOldLogFiles()
        assertThat(handler.listCrashLogs()).containsExactly(crash)
        assertThat(outdated.exists()).isFalse()
        assertThat(legacy.exists()).isTrue()
        assertThat(queued.exists()).isTrue()
    }
}
