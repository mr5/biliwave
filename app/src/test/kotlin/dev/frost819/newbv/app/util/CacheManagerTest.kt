package dev.frost819.newbv.app.util

import coil3.disk.DiskCache
import com.google.common.truth.Truth.assertThat
import okio.Path.Companion.toPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CacheManagerTest {
    @Test
    fun `threshold and automatic cleanup configure the next Coil instance`() {
        assertThat(CacheManager.diskLimit(true, 50)).isEqualTo(50 * CacheManager.BYTES_PER_MB)
        assertThat(CacheManager.diskLimit(false, 50)).isEqualTo(CacheManager.diskLimit(true, 0))
    }

    @Test
    fun `clearing the image cache preserves updates and allows new writes`(
        @TempDir root: File,
    ) {
        val apk = File(root, "update_downloader/update.apk")
        apk.parentFile?.mkdirs()
        apk.writeText("in progress")
        val disk =
            DiskCache
                .Builder()
                .directory(File(root, CacheManager.IMAGE_CACHE_DIR).absolutePath.toPath())
                .maxSizeBytes(CacheManager.BYTES_PER_MB)
                .build()
        val manager = CacheManager { disk }
        try {
            fun writeCover() {
                val editor = requireNotNull(disk.openEditor("cover"))
                disk.fileSystem.write(editor.metadata) { writeUtf8("type") }
                disk.fileSystem.write(editor.data) { writeUtf8("content") }
                editor.commit()
            }

            writeCover()
            assertThat(manager.cacheSize()).isEqualTo(11L)
            val snapshot = requireNotNull(disk.openSnapshot("cover"))
            try {
                manager.clearAll()
                assertThat(disk.fileSystem.read(snapshot.data) { readUtf8() }).isEqualTo("content")
            } finally {
                snapshot.close()
            }
            assertThat(disk.openSnapshot("cover")).isNull()
            writeCover()
            assertThat(manager.cacheSize()).isEqualTo(11L)
            assertThat(apk.readText()).isEqualTo("in progress")
        } finally {
            disk.shutdown()
        }
    }
}
