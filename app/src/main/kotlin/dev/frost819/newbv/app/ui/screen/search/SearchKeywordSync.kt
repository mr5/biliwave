package dev.frost819.newbv.app.ui.screen.search

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * 合并搜索状态回显，同时保留更晚的本地输入和当前输入法的选区/组词。
 *
 * 同一文本的确认无需重建编辑值；更新的外部替换或清空则作为新的编辑内容。
 */
internal fun reconcileSearchKeyword(
    localValue: TextFieldValue,
    latestLocalRevision: Long,
    keyword: String,
    keywordRevision: Long,
): TextFieldValue =
    if (keywordRevision < latestLocalRevision || keyword == localValue.text) {
        localValue
    } else {
        TextFieldValue(keyword, selection = TextRange(keyword.length))
    }
