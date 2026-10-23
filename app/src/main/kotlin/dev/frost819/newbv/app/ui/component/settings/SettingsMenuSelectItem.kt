package dev.frost819.newbv.app.ui.component.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon

/**
 * 选项弹层的整行单选项；勾选标记不创建额外焦点。
 *
 * @param text 选项名称。
 * @param selected 当前是否选中。
 * @param onClick 选中回调。
 */
@Composable
fun SettingsMenuSelectItem(
    modifier: Modifier = Modifier,
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    SettingListItem(
        modifier =
            modifier.semantics {
                this.selected = selected
                role = Role.RadioButton
            },
        title = text,
        supportText = "",
        onClick = onClick,
        trailingContent = {
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = "已选中", modifier = Modifier.size(18.dp))
            } else {
                Spacer(Modifier.size(18.dp))
            }
        },
    )
}
