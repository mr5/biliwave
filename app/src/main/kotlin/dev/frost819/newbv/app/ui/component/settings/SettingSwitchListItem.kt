package dev.frost819.newbv.app.ui.component.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

/**
 * 整行切换的设置开关；显示真实状态，不创建第二个遥控器焦点。
 *
 * @param title 设置标题。
 * @param supportText 行下说明。
 * @param checked 当前偏好状态。
 * @param onCheckedChange 实际偏好变化回调。
 */
@Composable
fun SettingSwitchListItem(
    modifier: Modifier = Modifier,
    title: String,
    supportText: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    var current by remember(checked) { mutableStateOf(checked) }
    SettingListItem(
        modifier =
            modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(current)
            },
        title = title,
        supportText = supportText,
        onClick = {
            current = !current
            onCheckedChange(current)
        },
        trailingContent = { Text(text = if (current) "打开" else "关闭", fontSize = 13.sp) },
    )
}
