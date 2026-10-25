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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.TvIcons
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
 * 上下两排清空/删除/空格/键盘（可选）/手机（可选）/搜索图标操作 + 6×6 字母数字网格。
 * D-Pad 焦点导航，内容区入口绑定顶部搜索键 [firstButtonFocusRequester]，避免误触清除。
 *
 * @param firstButtonFocusRequester 内容区入口搜索键的焦点请求器
 * @param searchButtonModifier 搜索按钮的额外 modifier（用于焦点恢复）
 * @param phoneButtonModifier 顶部手机键的焦点恢复修饰符
 * @param onPhoneInput 手机遥控配对入口，为空时不显示手机键
 * @param onSystemInput 系统输入法入口，为空时不显示键盘图标；测试标签为 keyboard_system / keyboard_bottom_system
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
    onSystemInput: (() -> Unit)? = null,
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
            onSystemInput = onSystemInput,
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
            onSystemInput = onSystemInput,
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
    onSystemInput: (() -> Unit)? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap)) {
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).testTag("${tagPrefix}_clear"),
            key = "清空",
            icon = TvIcons.Clear,
            onClick = onClear,
        )
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).testTag("${tagPrefix}_delete"),
            key = "删除",
            icon = TvIcons.Delete,
            onClick = onDelete,
        )
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).testTag("${tagPrefix}_space"),
            key = "空格",
            icon = TvIcons.SpaceBar,
            onClick = { onClick(" ") },
        )
        if (onSystemInput != null) {
            SoftKeyboardButton(
                modifier = Modifier.weight(1f).testTag("${tagPrefix}_system"),
                key = "键盘",
                icon = TvIcons.Keyboard,
                onClick = onSystemInput,
            )
        }
        if (onPhoneInput != null) {
            SoftKeyboardButton(
                modifier = Modifier.weight(1f).then(phoneModifier).testTag("${tagPrefix}_phone"),
                key = "手机",
                icon = TvIcons.Phone,
                onClick = onPhoneInput,
            )
        }
        SoftKeyboardButton(
            modifier = Modifier.weight(1f).then(searchModifier).testTag("${tagPrefix}_search"),
            key = "搜索",
            icon = TvIcons.Search,
            onClick = onSearch,
        )
    }
}

@Composable
private fun SoftKeyboardButton(
    modifier: Modifier = Modifier,
    key: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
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
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = key,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = key,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
