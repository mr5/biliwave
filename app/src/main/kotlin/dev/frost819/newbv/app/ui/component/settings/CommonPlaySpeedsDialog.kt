package dev.frost819.newbv.app.ui.component.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.frost819.newbv.data.datastore.PlaybackSpeeds

/** 常用倍速的即时多选编辑器；1 倍速始终可用，关闭后返回原设置行。 */
@Composable
internal fun CommonPlaySpeedsDialog(
    speeds: List<Float>,
    onSpeedsChange: (List<Float>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(speeds) { mutableStateOf(PlaybackSpeeds.normalizeCommon(speeds)) }
    val options = (PlaybackSpeeds.defaults + selected).distinct().sorted().filter { it != 1f }
    SettingsOptionsDialog(initialFocusKey = PlaybackSpeeds.label(options.first()), onDismiss = onDismiss) {
        SettingSectionTitle("常用倍速 · 1.0x 始终保留，选择即时保存")
        options.forEach { speed ->
            SettingSwitchListItem(
                modifier = Modifier.testTag("common_speed_$speed"),
                title = PlaybackSpeeds.label(speed),
                supportText = "",
                checked = speed in selected,
                onCheckedChange = { enabled ->
                    selected = PlaybackSpeeds.normalizeCommon(if (enabled) selected + speed else selected - speed)
                    onSpeedsChange(selected)
                },
            )
        }
        SettingListItem(title = "完成", supportText = "", onClick = onDismiss)
    }
}
