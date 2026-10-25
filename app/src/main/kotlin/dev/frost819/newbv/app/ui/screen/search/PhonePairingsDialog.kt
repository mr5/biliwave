package dev.frost819.newbv.app.ui.screen.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.remote.PhoneInputUiState
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliModalDialog
import dev.frost819.newbv.app.ui.component.design.BiliOutlinedButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 仅显示浏览器公开型号/自定义名称；逐个撤销授权，不暴露网络配对凭据。 */
@Composable
internal fun PhonePairingsDialog(
    state: PhoneInputUiState,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    BiliModalDialog(onDismissRequest = onDismiss, width = 480.dp) {
        LaunchedEffect(state.pairedDevices.size) { closeFocus.requestFocus() }
        Text("配对管理（${state.pairedDevices.size}/10）", style = MaterialTheme.typography.titleLarge)
        Text(
            "配对不会自动过期。新增超过 10 个时移除最早配对；设备型号可在网页自定义。",
            style = MaterialTheme.typography.bodySmall,
        )
        if (state.pairedDevices.isEmpty()) {
            Text("暂无已配对设备")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.pairedDevices, key = { it.id }) { device ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(device.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val date =
                                remember(device.pairedAt) {
                                    SimpleDateFormat(
                                        "yyyy-MM-dd HH:mm",
                                        Locale.getDefault(),
                                    ).format(Date(device.pairedAt))
                                }
                            val lastUsed =
                                remember(device.lastUsedAt) {
                                    device.lastUsedAt?.let {
                                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(it))
                                    } ?: "暂无记录"
                                }
                            Text(
                                "配对于 $date · 最后使用：$lastUsed",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.testTag("pairing_last_used_${device.id}"),
                            )
                        }
                        BiliOutlinedButton(
                            onClick = { onRemove(device.id) },
                            modifier = Modifier.testTag("remove_pairing_${device.id}"),
                            enabled = state.removingPairingId == null,
                        ) { Text(if (state.removingPairingId == device.id) "正在移除…" else "移除") }
                    }
                }
            }
        }
        state.pairingError?.let { Text(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BiliButton(onClick = onDismiss, modifier = Modifier.focusRequester(closeFocus).testTag("pairings_close")) {
                Text("返回")
            }
        }
    }
}
