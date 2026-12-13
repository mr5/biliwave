package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliModalDialog
import dev.frost819.newbv.app.ui.component.design.BiliOutlinedButton
import dev.frost819.newbv.app.ui.component.settings.OptionDialog
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.player.WidevineConfig
import dev.frost819.newbv.player.WidevinePriority
import dev.frost819.newbv.player.WidevineServer
import dev.frost819.newbv.player.validProvisionUrl
import java.net.URI

private val WidevinePriority.label: String
    get() =
        when (this) {
            WidevinePriority.Auto -> "自动"
            WidevinePriority.GoogleChina -> "优先 Google 中国区"
            WidevinePriority.Bilibili -> "优先 B 站"
            WidevinePriority.Google -> "优先 Google 主站"
            WidevinePriority.Custom -> "自定义地址"
        }

private fun WidevineConfig.summary(): String {
    customUrl?.let { return "仅使用 ${URI(it).host} 完成设备认证" }
    val order =
        priority.order.joinToString(" → ") {
            when (it) {
                WidevineServer.GoogleChina -> "Google 中国区"
                WidevineServer.Bilibili -> "B 站"
                WidevineServer.Google -> "Google 主站"
            }
        }
    return if (priority == WidevinePriority.Auto) "自动 · $order" else "优先 $order"
}

@Composable
internal fun WidevineSetting(
    value: String,
    onSave: (String) -> Unit,
) {
    val config = remember(value) { WidevineConfig(value) }
    var choosing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    SettingListItem(
        title = "Widevine 设备认证",
        supportText = config.summary(),
        onClick = { choosing = true },
    )
    if (choosing) {
        OptionDialog(
            options = WidevinePriority.entries.toTypedArray(),
            selectedOption = config.priority,
            getDisplayName = { it.label },
            onSelect = {
                if (it == WidevinePriority.Custom) editing = true else onSave(it.id)
            },
            onDismiss = { choosing = false },
        )
    }
    if (editing) {
        CustomProvisionDialog(
            initial = config.customUrl.orEmpty(),
            onDismiss = { editing = false },
            onSave = {
                onSave(it)
                editing = false
            },
        )
    }
}

@Composable
private fun CustomProvisionDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    val endpoint = draft.trim()
    val valid = remember(endpoint) { validProvisionUrl(endpoint) }
    val input = remember { FocusRequester() }
    val save = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    BiliModalDialog(onDismissRequest = onDismiss) {
        val keyboard = LocalSoftwareKeyboardController.current

        fun finishEditing() {
            keyboard?.hide()
            if (valid) save.requestFocus() else cancel.requestFocus()
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap),
        ) {
            Text("自定义认证地址", style = MaterialTheme.typography.titleMedium)
            Text("仅向此地址发送 Widevine 设备认证请求。请使用可信服务，影片许可仍由 B 站提供。")
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                label = { Text("完整 HTTPS 地址") },
                isError = draft.isNotBlank() && !valid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { finishEditing() }),
                modifier =
                    Modifier.fillMaxWidth().focusRequester(input).testTag("widevine_url").onPreviewKeyEvent {
                        if (it.key != Key.DirectionDown) return@onPreviewKeyEvent false
                        if (it.type == KeyEventType.KeyDown) finishEditing()
                        true
                    },
            )
            if (draft.isNotBlank() && !valid) {
                Text("请输入有效的 HTTPS 地址，不含账号、密码、片段或 signedRequest。")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap)) {
                BiliButton(onClick = { onSave(endpoint) }, enabled = valid, modifier = Modifier.focusRequester(save)) {
                    Text("保存")
                }
                BiliOutlinedButton(onClick = onDismiss, modifier = Modifier.focusRequester(cancel)) { Text("取消") }
            }
        }
        LaunchedEffect(Unit) { input.requestFocus() }
    }
}
