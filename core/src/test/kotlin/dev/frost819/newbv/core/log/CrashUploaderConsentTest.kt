package dev.frost819.newbv.core.log

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.mockk.Called
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

/** 不发网络请求，确认授权在同一进程内撤销立即影响后续上传门控。 */
class CrashUploaderConsentTest {
    @Test
    fun `live consent overrides stale enabled snapshot without application restart`() {
        var consent = true
        val context = mockk<Context>()
        val uploader = CrashUploader(context, "test-token", enabledProvider = { consent })
        uploader.enabled = true
        assertThat(uploader.canUpload()).isTrue()
        consent = false
        assertThat(uploader.canUpload()).isFalse()
        uploader.uploadPendingCrashLogs()
        uploader.uploadCrash(mockk(), Thread.currentThread(), IllegalStateException("local test"), "")
        verify { context wasNot Called }
        consent = true
        assertThat(uploader.canUpload()).isTrue()
    }

    @Test
    fun `missing configuration cannot upload even with consent`() {
        val uploader = CrashUploader(mockk<Context>(), "", enabledProvider = { true })
        uploader.enabled = true
        assertThat(uploader.canUpload()).isFalse()
    }
}
