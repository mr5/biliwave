package dev.frost819.newbv.app.ui.screen.search

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.remote.PhoneInputUiState
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliModalDialog
import dev.frost819.newbv.app.ui.component.design.BiliOutlinedButton
import io.github.g0dkar.qrcode.QRCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** 首次扫码配对后收藏固定网址；二维码刷新不影响已记住的浏览器。 */
@Composable
internal fun PhoneInputDialog(
    state: PhoneInputUiState,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    onManagePairings: () -> Unit = {},
) {
    val closeFocus = remember { FocusRequester() }
    val pairingUrl = state.pairingUrl
    val qr by produceState<ImageBitmap?>(null, pairingUrl) {
        value = null
        if (pairingUrl != null) {
            value =
                withContext(Dispatchers.Default) {
                    runCatching {
                        val output = ByteArrayOutputStream()
                        QRCode(pairingUrl).render().writeImage(output)
                        val bytes = output.toByteArray()
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
                    }.getOrNull()
                }
        }
    }
    BiliModalDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("phone_input_dialog"),
        width = 440.dp,
    ) {
        LaunchedEffect(Unit) { closeFocus.requestFocus() }
        Text("手机遥控与输入", style = MaterialTheme.typography.titleLarge)
        when {
            state.error != null -> Text(state.error, modifier = Modifier.testTag("phone_input_error"))
            pairingUrl == null -> Text("正在开启手机输入…")
            else -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(168.dp).background(Color.White).padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (qr != null) {
                            Image(
                                bitmap = requireNotNull(qr),
                                contentDescription = "手机输入配对二维码",
                                modifier = Modifier.size(152.dp).testTag("phone_input_qr"),
                            )
                        } else {
                            Text("正在生成二维码…", color = Color.Black)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("首次用手机相机扫码，在 Safari 中打开。", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "配对码 ${state.pairingCode.orEmpty()}",
                            modifier = Modifier.testTag("phone_input_code"),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "配对后可收藏网址，或通过分享菜单添加到主屏幕，以后无需再次扫码。",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text("主屏幕首次打开若需配对，可输入上方配对码。二维码和配对码 5 分钟内有效。", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text(
                    state.url.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("phone_input_url"),
                )
                Text(
                    "手机与电视需在同一局域网，电视保持搜索页。手机发送后更新输入框，再用电视确认搜索。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            BiliOutlinedButton(onClick = onManagePairings, modifier = Modifier.testTag("phone_input_manage")) {
                Text("管理配对")
            }
            BiliOutlinedButton(onClick = onRefresh, modifier = Modifier.testTag("phone_input_refresh")) {
                Text(if (state.error == null) "刷新二维码" else "重试")
            }
            BiliButton(
                onClick = onDismiss,
                modifier = Modifier.focusRequester(closeFocus).testTag("phone_input_close"),
            ) { Text("返回") }
        }
    }
}
