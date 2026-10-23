package dev.frost819.newbv.app.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * 显式快捷入口只消费一次；本地切栏和详情返回不重放旧入口，重新确认则用新serial重新进入。
 *
 * 宿主在跨内容页移出时使用SaveableStateHolder，导航返回由NavHost保存选中项与消费serial。
 * onRequest用于同步真实ViewModel；changed只表示本地选择是否改变，不代表网络成功。
 */
@Composable
internal fun <T : Enum<T>> rememberShortcutTabSelection(
    initial: T,
    requested: T?,
    requestSerial: Long,
    onRequest: (T, Boolean) -> Unit,
): MutableState<T> {
    val selected = rememberSaveable { mutableStateOf(requested ?: initial) }
    var consumedSerial by rememberSaveable { mutableStateOf<Long?>(null) }
    val currentRequest by rememberUpdatedState(onRequest)
    LaunchedEffect(requested, requestSerial) {
        if (requested != null && consumedSerial != requestSerial) {
            val changed = selected.value != requested
            consumedSerial = requestSerial
            selected.value = requested
            currentRequest(requested, changed)
        }
    }
    return selected
}
