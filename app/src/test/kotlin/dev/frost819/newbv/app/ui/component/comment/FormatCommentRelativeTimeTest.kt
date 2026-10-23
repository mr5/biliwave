package dev.frost819.newbv.app.ui.component.comment

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.Calendar
import java.util.TimeZone

/** 评论秒级接口时间的相对日期测试，不依赖测试运行当天的时间。 */
class FormatCommentRelativeTimeTest {
    private val now =
        Calendar
            .getInstance(TimeZone.getTimeZone("UTC"))
            .apply {
                clear()
                set(2026, Calendar.OCTOBER, 23, 12, 0, 0)
            }.timeInMillis

    @Test
    fun `unknown time stays absent and future time is clamped`() {
        assertThat(formatCommentRelativeTime(0L, now)).isEmpty()
        assertThat(formatCommentRelativeTime(-1L, now)).isEmpty()
        assertThat(formatCommentRelativeTime(now / 1_000L + 60L, now)).isEqualTo("刚刚")
    }

    @Test
    fun `formats minutes hours yesterday days and months from seconds`() {
        val cases =
            mapOf(
                30L to "刚刚",
                60L to "1分钟前",
                3_599L to "59分钟前",
                3_600L to "1小时前",
                86_400L to "昨天",
                5L * 86_400L to "5天前",
                150L * 86_400L to "5个月前",
            )
        cases.forEach { (secondsAgo, expected) ->
            assertThat(formatCommentRelativeTime(now / 1_000L - secondsAgo, now)).isEqualTo(expected)
        }
    }

    @Test
    fun `formats previous calendar year and older years`() {
        assertThat(formatCommentRelativeTime(now / 1_000L - 400L * 86_400L, now)).isEqualTo("去年")
        assertThat(formatCommentRelativeTime(now / 1_000L - 800L * 86_400L, now)).isEqualTo("2年前")
    }
}
