package dev.frost819.newbv.app.update

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.network.copyUpdate
import dev.frost819.newbv.app.network.entity.GithubRelease
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** 检查周期、附件长度及摘要验证不能依赖网络环境。 */
class UpdateCheckTest {
    @Test
    fun dailyCheckHonorsSettingsAndClockChanges() {
        assertThat(automaticCheckDue(false, 0, 100)).isFalse()
        assertThat(automaticCheckDue(true, 0, 100)).isTrue()
        assertThat(automaticCheckDue(true, 100, 86_400_099)).isFalse()
        assertThat(automaticCheckDue(true, 100, 86_400_100)).isTrue()
        assertThat(automaticCheckDue(true, 100, 1)).isTrue()
    }

    @Test
    fun verifyDownload(
        @TempDir dir: File,
    ) {
        runBlocking {
            val file = File(dir, "update.apk")
            val data = "abc".toByteArray()
            val asset =
                GithubRelease.Asset(
                    browserDownloadUrl = "",
                    contentType = "",
                    downloadCount = 0,
                    id = 1,
                    name = "",
                    size = data.size,
                    state = "uploaded",
                    url = "",
                    digest = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                )
            copyUpdate(ByteReadChannel(data), file, asset) {}
            assertThat(file.readBytes()).isEqualTo(data)
            val invalid = listOf(asset.copy(size = 2), asset.copy(size = 4), asset.copy(digest = "sha256:00"))
            for (metadata in invalid) {
                val result = runCatching { copyUpdate(ByteReadChannel(data), file, metadata) {} }
                assertThat(result.isFailure).isTrue()
            }
        }
    }
}
