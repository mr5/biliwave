package dev.frost819.newbv.core.log

import android.util.Log
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.core.BuildConfig
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * [AndroidLogger] 与 [Loggers] 的单元测试。
 *
 * 通过 mockkStatic 拦截 [android.util.Log] 的静态方法，
 * 验证各日志级别调用时传入了正确的 priority、tag 和消息内容。
 */
class LoggerTest {
    private val messageCount = if (BuildConfig.DEBUG) 1 else 0

    @BeforeEach
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.println(any(), any(), any()) } returns 0
        every { Log.getStackTraceString(any()) } returns "stack-trace"
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `debug calls Log println with DEBUG priority`() {
        val logger = Loggers.get("TestTag")

        logger.debug { "debug msg" }

        verify(exactly = messageCount) { Log.println(Log.DEBUG, "TestTag", "debug msg") }
    }

    @Test
    fun `info calls Log println with INFO priority`() {
        val logger = Loggers.get("TestTag")

        logger.info { "info msg" }

        verify(exactly = messageCount) { Log.println(Log.INFO, "TestTag", "info msg") }
    }

    @Test
    fun `warn calls Log println with WARN priority`() {
        val logger = Loggers.get("TestTag")

        logger.warn { "warn msg" }

        verify(exactly = messageCount) { Log.println(Log.WARN, "TestTag", "warn msg") }
    }

    @Test
    fun `warn with throwable only includes details in debug builds`() {
        val logger = Loggers.get("TestTag")
        val exception = IllegalStateException("boom")

        logger.warn(exception) { "warn msg" }

        val expected = if (BuildConfig.DEBUG) "warn msg\nstack-trace" else exception.javaClass.name
        verify { Log.println(Log.WARN, "TestTag", expected) }
    }

    @Test
    fun `error calls Log println with ERROR priority`() {
        val logger = Loggers.get("TestTag")

        logger.error { "error msg" }

        verify(exactly = messageCount) { Log.println(Log.ERROR, "TestTag", "error msg") }
    }

    @Test
    fun `error with throwable only includes details in debug builds`() {
        val logger = Loggers.get("TestTag")
        val exception = RuntimeException("fail")

        logger.error(exception) { "error msg" }

        val expected = if (BuildConfig.DEBUG) "error msg\nstack-trace" else exception.javaClass.name
        verify { Log.println(Log.ERROR, "TestTag", expected) }
    }

    @Test
    fun `Loggers returns same tag on multiple calls`() {
        val logger1 = Loggers.get("TagA")
        val logger2 = Loggers.get("TagA")

        logger1.info { "first" }
        logger2.info { "second" }

        verify(exactly = messageCount) { Log.println(Log.INFO, "TagA", "first") }
        verify(exactly = messageCount) { Log.println(Log.INFO, "TagA", "second") }
    }

    @Test
    fun `free text is evaluated only in debug builds`() {
        val logger = Loggers.get("TestTag")
        var evaluated = false

        every { Log.println(any(), any(), any()) } throws RuntimeException("mock failure")

        logger.info {
            evaluated = true
            "should not be used"
        }

        assertThat(evaluated).isEqualTo(BuildConfig.DEBUG)
    }

    @Test
    fun `logger does not throw when Log throws`() {
        val logger = Loggers.get("TestTag")
        every { Log.println(any(), any(), any()) } throws RuntimeException("mock failure")

        logger.info { "safe" }
        logger.error(RuntimeException("err")) { "safe error" }
    }
}
