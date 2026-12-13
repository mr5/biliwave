package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliModalDialog
import dev.frost819.newbv.app.ui.component.design.BiliOutlinedButton
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.viewmodel.settings.WidevineDiagnosticViewModel
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.player.WidevineConfig
import dev.frost819.newbv.player.WidevineStatus
import dev.frost819.newbv.player.inspectWidevine
import kotlinx.coroutines.launch

@Composable
internal fun WidevineDiagnosticSetting(
    value: String,
    probe: (suspend (WidevineConfig) -> Map<String, String>)?,
) {
    var visible by remember { mutableStateOf(false) }
    SettingListItem(
        title = "设备认证诊断",
        supportText = "查看 Widevine 安全等级、会话状态和最近一次认证，检测认证服务连接",
        onClick = { visible = true },
    )
    if (visible) {
        val check = probe ?: hiltViewModel<WidevineDiagnosticViewModel>()::probe
        WidevineDiagnosticDialog(
            onDismiss = { visible = false },
            probe = { check(WidevineConfig(value)) },
        )
    }
}

@Composable
private fun WidevineDiagnosticDialog(
    onDismiss: () -> Unit,
    probe: suspend () -> Map<String, String>,
) {
    var status by remember { mutableStateOf<WidevineStatus?>(null) }
    var results by remember { mutableStateOf(emptyMap<String, String>()) }
    var pending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    BiliModalDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap),
        ) {
            Text("Widevine 设备认证诊断", style = MaterialTheme.typography.titleMedium)
            val level = status?.level?.takeIf { it > 0 }?.let { "L$it" } ?: "未知"
            Text("安全等级  $level     ·     ${status?.session ?: "正在检查会话…"}")
            Text("这里只检查本机会话，影片播放许可需单独申请。", style = MaterialTheme.typography.bodySmall)
            Text("最近一次实际认证", style = MaterialTheme.typography.titleSmall)
            Text(Prefs.lastWidevineProvision.ifBlank { "暂无记录。已有证书时可能无需再次认证。" })
            Text("认证服务连接", style = MaterialTheme.typography.titleSmall)
            for ((name, result) in results) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name)
                    Text(result)
                }
            }
            Text("检测不提交设备凭据。HTTP 响应仅说明服务可达。", style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap)) {
            BiliButton(
                onClick = {
                    if (!pending) {
                        pending = true
                        scope.launch {
                            results = probe()
                            pending = false
                        }
                    }
                },
                modifier = Modifier.focusRequester(focus),
            ) {
                val label =
                    when {
                        pending -> "检测中…"
                        results.isEmpty() -> "检测连接"
                        else -> "重新检测"
                    }
                Text(label)
            }
            BiliOutlinedButton(onClick = onDismiss) { Text("关闭") }
        }
        LaunchedEffect(Unit) {
            focus.requestFocus()
            status = inspectWidevine()
        }
    }
}
