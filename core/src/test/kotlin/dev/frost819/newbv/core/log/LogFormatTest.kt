package dev.frost819.newbv.core.log

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * [LogFormat] 的单元测试。
 *
 * 验证日志头部格式和崩溃头部格式。
 */
class LogFormatTest {
    @Test
    fun `header contains all device info fields`() {
        val header =
            LogFormat.header(
                appVersion = "1.0.0",
                appVersionCode = 100,
                androidVersion = "14",
                androidSdk = 34,
                device = "Pixel",
                model = "Pixel 8",
                manufacturer = "Google",
            )
        assertThat(header).contains("BiliWave Log")
        assertThat(header).contains("App Version: 1.0.0 (100)")
        assertThat(header).contains("Android Version: 14 (34)")
        assertThat(header).contains("Device: Pixel")
        assertThat(header).contains("Model: Pixel 8")
        assertThat(header).contains("Manufacturer: Google")
    }

    @Test
    fun `crashHeader omits logcat`() {
        val header =
            LogFormat.crashHeader(
                appVersion = "1.0.0",
                appVersionCode = 100,
                androidVersion = "14",
                androidSdk = 34,
                device = "Pixel",
                model = "Pixel 8",
                manufacturer = "Google",
            )
        assertThat(header).contains("BiliWave Crash")
        assertThat(header).doesNotContain("Logcat")
    }

    @Test
    fun `exception summary excludes free text even in nested causes`() {
        val cause = IllegalArgumentException("access_key=SECRET")
        val error = IllegalStateException("cookie=SECRET", cause)
        error.stackTrace = arrayOf(StackTraceElement("Example", "send", "SECRET", 42))
        val summary = LogFormat.exceptionSummary(error)
        assertThat(summary).contains("Example.send:42")
        assertThat(summary).contains("Caused by: java.lang.IllegalArgumentException")
        assertThat(summary).doesNotContain("SECRET")
    }
}
