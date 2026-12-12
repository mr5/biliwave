package dev.frost819.newbv.app.ui.component.settings

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.update.UpdateRejection
import org.junit.jupiter.api.Test

/**
 * [UpdateStatus] 枚举的单元测试。
 */
class UpdateStatusTest {
    @Test
    fun onlyDifferentCertificatesReportSignatureMismatch() {
        assertThat(installErrorMessage(UpdateRejection.SignerMismatch)).contains("签名不一致")
        assertThat(installErrorMessage(UpdateRejection.MissingSigners)).contains("无法读取")
        for (reason in UpdateRejection.entries.filterNot { it == UpdateRejection.SignerMismatch }) {
            assertThat(installErrorMessage(reason)).doesNotContain("签名不一致")
        }
        assertThat(installErrorMessage(null)).doesNotContain("签名")
    }

    @Test
    fun enum_hasNineEntries() {
        assertThat(UpdateStatus.entries).hasSize(9)
    }

    @Test
    fun enum_containsExpectedStates() {
        assertThat(UpdateStatus.entries).containsAtLeast(
            UpdateStatus.UpdatingInfo,
            UpdateStatus.Ready,
            UpdateStatus.Downloading,
            UpdateStatus.Installing,
            UpdateStatus.NoAvailableUpdate,
            UpdateStatus.CheckError,
            UpdateStatus.DownloadError,
            UpdateStatus.InstallError,
            UpdateStatus.InstallPermissionRequired,
        )
    }
}
