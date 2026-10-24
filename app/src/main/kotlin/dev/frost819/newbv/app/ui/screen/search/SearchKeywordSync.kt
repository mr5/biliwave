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

/** 在选区替换或光标处插入遥控器文本，完成已有组词并将光标移到插入内容之后。 */
internal fun insertSearchText(
    value: TextFieldValue,
    text: String,
): TextFieldValue {
    val start = searchCodePointBoundary(value.text, value.selection.min, roundUp = false)
    val end =
        if (value.selection.collapsed) {
            start
        } else {
            searchCodePointBoundary(value.text, value.selection.max, roundUp = true)
        }
    val updated = value.text.replaceRange(start, end, text)
    return TextFieldValue(updated, selection = TextRange(start + text.length))
}

/** 删除选区或光标前的完整 Unicode 码点，避免退格拆开 emoji 的代理项。 */
internal fun deleteSearchText(value: TextFieldValue): TextFieldValue {
    val end = searchCodePointBoundary(value.text, value.selection.max, roundUp = true)
    val start =
        if (value.selection.collapsed) {
            if (end == 0) 0 else Character.offsetByCodePoints(value.text, end, -1)
        } else {
            searchCodePointBoundary(value.text, value.selection.min, roundUp = false)
        }
    return TextFieldValue(value.text.removeRange(start, end), selection = TextRange(start))
}

// InputConnection usually supplies valid UTF-16 boundaries; guard restored or external
// selections too, so remote editing cannot leave an unpaired surrogate in the query.
private fun searchCodePointBoundary(
    text: String,
    offset: Int,
    roundUp: Boolean,
): Int {
    val bounded = offset.coerceIn(0, text.length)
    return if (
        bounded > 0 &&
        bounded < text.length &&
        text[bounded - 1].isHighSurrogate() &&
        text[bounded].isLowSurrogate()
    ) {
        bounded + if (roundUp) 1 else -1
    } else {
        bounded
    }
}
