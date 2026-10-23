package dev.frost819.newbv.app.ui.screen.search

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 验证不同 Android 输入来源共用的提交规则与 Unicode 退格。 */
class SearchSubmissionPolicyTest {
    @Test
    fun `committed keyword is trimmed before submission`() {
        val policy = SearchSubmissionPolicy()

        assertThat(policy.submit("  中文搜索  ", isComposing = false, timestampMillis = 1_000))
            .isEqualTo("中文搜索")
    }

    @Test
    fun `IME candidate confirmation does not submit uncommitted text`() {
        val policy = SearchSubmissionPolicy()

        assertThat(policy.submit("zhong", isComposing = true, timestampMillis = 1_000)).isNull()
        assertThat(policy.submit("中", isComposing = false, timestampMillis = 1_001)).isEqualTo("中")
    }

    @Test
    fun `blank input does not navigate`() {
        val policy = SearchSubmissionPolicy()

        assertThat(policy.submit(" \n\t ", isComposing = false, timestampMillis = 1_000)).isNull()
        assertThat(policy.submit("", isComposing = false, timestampMillis = 1_001)).isNull()
    }

    @Test
    fun `key event and IME action for the same gesture submit once`() {
        val policy = SearchSubmissionPolicy()

        assertThat(policy.submit("电视", isComposing = false, timestampMillis = 1_000)).isEqualTo("电视")
        assertThat(policy.submit(" 电视 ", isComposing = false, timestampMillis = 1_001)).isNull()
        assertThat(policy.submit("电视", isComposing = false, timestampMillis = 1_600)).isEqualTo("电视")
    }

    @Test
    fun `different query can submit immediately`() {
        val policy = SearchSubmissionPolicy()
        policy.submit("电视", isComposing = false, timestampMillis = 1_000)

        assertThat(policy.submit("电影", isComposing = false, timestampMillis = 1_001)).isEqualTo("电影")
    }

    @Test
    fun `remote delete removes a whole surrogate pair`() {
        assertThat(deleteLastSearchCharacter("中文🍨")).isEqualTo("中文")
        assertThat(deleteLastSearchCharacter("中文")).isEqualTo("中")
        assertThat(deleteLastSearchCharacter("")).isEmpty()
    }
}
