package dev.frost819.newbv.app.ui.screen.search

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 快速输入、组词确认与外部清空共用的状态合并规则。 */
class SearchKeywordSyncTest {
    @Test
    fun `late prefix echo cannot replace more recent text or composing selection`() {
        val local = TextFieldValue("zhong", selection = TextRange(2), composition = TextRange(0, 5))

        val merged = reconcileSearchKeyword(local, latestLocalRevision = 5, keyword = "zho", keywordRevision = 3)

        assertThat(merged).isSameInstanceAs(local)
        assertThat(merged.text).isEqualTo("zhong")
        assertThat(merged.selection).isEqualTo(TextRange(2))
        assertThat(merged.composition).isEqualTo(TextRange(0, 5))
    }

    @Test
    fun `acknowledging the same text preserves cursor and candidate composition`() {
        val local = TextFieldValue("中文搜索", selection = TextRange(2), composition = TextRange(0, 2))

        val merged = reconcileSearchKeyword(local, latestLocalRevision = 6, keyword = "中文搜索", keywordRevision = 6)

        assertThat(merged).isSameInstanceAs(local)
        assertThat(merged.selection).isEqualTo(TextRange(2))
        assertThat(merged.composition).isEqualTo(TextRange(0, 2))
    }

    @Test
    fun `a newer external clear replaces pending input even during composition`() {
        val local = TextFieldValue("zhong", selection = TextRange(5), composition = TextRange(0, 5))

        val merged = reconcileSearchKeyword(local, latestLocalRevision = 8, keyword = "", keywordRevision = 9)

        assertThat(merged.text).isEmpty()
        assertThat(merged.selection).isEqualTo(TextRange.Zero)
        assertThat(merged.composition).isNull()
    }

    @Test
    fun `new external query replaces local text and moves cursor to its end`() {
        val local = TextFieldValue("previous", selection = TextRange(2))

        val merged =
            reconcileSearchKeyword(local, latestLocalRevision = 9, keyword = "Android TV", keywordRevision = 10)

        assertThat(merged.text).isEqualTo("Android TV")
        assertThat(merged.selection).isEqualTo(TextRange(10))
        assertThat(merged.composition).isNull()
    }

    @Test
    fun `remote space inserts at cursor and replaces reversed selection`() {
        val cursor = insertSearchText(TextFieldValue("中文", TextRange(1)), " ")
        assertThat(cursor.text).isEqualTo("中 文")
        assertThat(cursor.selection).isEqualTo(TextRange(2))
        val selected = insertSearchText(TextFieldValue("中文电视", TextRange(3, 1), TextRange(0, 4)), " ")
        assertThat(selected.text).isEqualTo("中 视")
        assertThat(selected.selection).isEqualTo(TextRange(2))
        assertThat(selected.composition).isNull()
    }

    @Test
    fun `remote delete removes selected text or code point before cursor`() {
        val emoji = deleteSearchText(TextFieldValue("中😀文", TextRange(3)))
        assertThat(emoji.text).isEqualTo("中文")
        assertThat(emoji.selection).isEqualTo(TextRange(1))
        val selected = deleteSearchText(TextFieldValue("中😀文", TextRange(4, 1)))
        assertThat(selected.text).isEqualTo("中")
        assertThat(selected.selection).isEqualTo(TextRange(1))
        val beginning = deleteSearchText(TextFieldValue("中文", TextRange.Zero))
        assertThat(beginning.text).isEqualTo("中文")
        assertThat(beginning.selection).isEqualTo(TextRange.Zero)
    }

    @Test
    fun `remote edits normalize restored selection inside a surrogate pair`() {
        val deleted = deleteSearchText(TextFieldValue("中😀文", TextRange(2)))
        assertThat(deleted.text).isEqualTo("中文")
        val inserted = insertSearchText(TextFieldValue("中😀文", TextRange(2)), " ")
        assertThat(inserted.text).isEqualTo("中 😀文")
        val selected = deleteSearchText(TextFieldValue("中😀文", TextRange(2, 3)))
        assertThat(selected.text).isEqualTo("中文")
    }
}
