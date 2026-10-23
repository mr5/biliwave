package dev.frost819.newbv.app.ui.component.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/**
 * 可滚动的真实枚举选项弹层；当前值先聚焦，确认选择后关闭并交还原行焦点。
 *
 * @param options 完整选项，不按可见行数截断。
 * @param selectedOption 当前值。
 * @param onDismiss 关闭回调。
 * @param onSelect 选择真实选项的回调。
 * @param getDisplayName 选项名称。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : Enum<T>> OptionDialog(
    modifier: Modifier = Modifier,
    options: Array<T>,
    selectedOption: T,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
    getDisplayName: (T) -> String,
) {
    SettingsOptionsDialog(modifier, getDisplayName(selectedOption), onDismiss) {
        options.forEach { option ->
            SettingsMenuSelectItem(
                text = getDisplayName(option),
                selected = selectedOption == option,
                onClick = {
                    onSelect(option)
                    onDismiss()
                },
            )
        }
    }
}

/** 共用可滚动设置弹层；单选与常用倍速编辑使用相同容器、窗口焦点和返回行为。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsOptionsDialog(
    modifier: Modifier = Modifier,
    initialFocusKey: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val parentWindow = LocalWindowInfo.current
    val maxHeight = with(LocalDensity.current) { (parentWindow.containerSize.height * 0.75f).toDp() }
    BasicAlertDialog(modifier = modifier.padding(vertical = 24.dp), onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.9f).wrapContentHeight(),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF373534),
        ) {
            SettingsFocusGroup(initialFocusKey = initialFocusKey) {
                Column(
                    modifier = Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    content()
                }
            }
        }
    }
}
