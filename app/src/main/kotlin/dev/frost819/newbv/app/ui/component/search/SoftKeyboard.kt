package dev.frost819.newbv.app.ui.component.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.design.BiliControlDefaults
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign

private val keyboardKeys =
    listOf(
        listOf("A", "B", "C", "D", "E", "F"),
        listOf("G", "H", "I", "J", "K", "L"),
        listOf("M", "N", "O", "P", "Q", "R"),
        listOf("S", "T", "U", "V", "W", "X"),
        listOf("Y", "Z", "1", "2", "3", "4"),
        listOf("5", "6", "7", "8", "9", "0"),
    )

/**
 * TV 软键盘。
 *
 * 上下两排清除/删除/空格/手机（可选）/搜索操作 + 6×6 字母数字网格。
 * D-Pad 焦点导航，内容区入口绑定顶部搜索键 [firstButtonFocusRequester]，避免误触清除。
 *
 * @param firstButtonFocusRequester 内容区入口搜索键的焦点请求器
 * @param searchButtonModifier 搜索按钮的额外 modifier（用于焦点恢复）
 * @param phoneButtonModifier 顶部手机键的焦点恢复修饰符
 * @param onPhoneInput 手机遥控配对入口，为空时不显示手机键
 * @param onClick 字符键点击回调
 * @param onClear 清除全部
 * @param onDelete 删除选区或光标前的完整字符
 * @param onSearch 执行搜索
 */
@Composable
fun SoftKeyboard(
    modifier: Modifier = Modifier,
    firstButtonFocusRequester: FocusRequester,
    searchButtonModifier: Modifier = Modifier,
    onClick: (String) -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    onSearch: () -> Unit,
    phoneButtonModifier: Modifier = Modifier,
    onPhoneInput: (() -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .width(BiliWaveDesign.ControlHeight * 6 + BiliWaveDesign.ControlGap * 5)
                .testTag("search_keyboard"),
        verticalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap),
    ) {
        SoftKeyboardActions(
            searchModifier = Modifier.focusRequester(firstButtonFocusRequester).then(searchButtonModifier),
            phoneModifier = phoneButtonModifier,
            onPhoneInput = onPhoneInput,
            onClick = onClick,
            onClear = onClear,
            onDelete = onDelete,
            onSearch = onSearch,
        )
        keyboardKeys.forEach { rowKeys ->
            Row(horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap)) {
                rowKeys.forEach { key ->
                    SoftKeyboardButton(
                        modifier = Modifier.size(BiliWaveDesign.ControlHeight).testTag("keyboard_key_$key"),
                        key = key,
                        onClick = { onClick(key) },
                    )
                }
            }
        }
        SoftKeyboardActions(
            tagPrefix = "keyboard_bottom",
            onPhoneInput = onPhoneInput,
            onClick = onClick,
            onClear = onClear,
            onDelete = onDelete,
            onSearch = onSearch,
        )
    }
}

@Composable
private fun SoftKeyboardActions(
    searchModifier: Modifier = Modifier,
    tagPrefix: String = "keyboard",
    onClick: (String) -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    onSearch: () -> Unit,
    phoneModifier: Modifier = Modifier,
    onPhoneInput: (() -> Unit)? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap)) {
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).testTag("${tagPrefix}_clear"),
            key = "清除",
            onClick = onClear,
        )
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).testTag("${tagPrefix}_delete"),
            key = "删除",
            onClick = onDelete,
        )
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).testTag("${tagPrefix}_space"),
            key = "空格",
            onClick = { onClick(" ") },
        )
        if (onPhoneInput != null) {
            SoftKeyboardButton(
                modifier = Modifier.weight(1f).then(phoneModifier).testTag("${tagPrefix}_phone"),
                key = "手机",
                onClick = onPhoneInput,
            )
        }
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).then(searchModifier).testTag("${tagPrefix}_search"),
            key = "搜索",
            onClick = onSearch,
        )
    }
}

@Composable
private fun SoftKeyboardButton(
    modifier: Modifier = Modifier,
    key: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.height(BiliWaveDesign.ControlHeight).touchClickable(onClick = onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(BiliWaveDesign.RowRadius)),
        colors = BiliControlDefaults.colors(),
        scale = BiliControlDefaults.focusScale(),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = key,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
