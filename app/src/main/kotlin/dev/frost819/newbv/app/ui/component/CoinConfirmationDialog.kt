package dev.frost819.newbv.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.core.focus.touchClickable

/** 投币不可撤回；追加投币也明确确认，避免把已投币图标误当取消开关。 */
@Composable
fun CoinConfirmationDialog(
    alreadyCoined: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        Column(
            Modifier
                .width(420.dp)
                .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.large)
                .padding(24.dp)
                .testTag("coin_confirmation_dialog"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(if (alreadyCoined) "追加投币" else "投币", style = MaterialTheme.typography.titleLarge)
            Text(if (alreadyCoined) "你已投过币。继续将再投出 1 枚硬币，投出后无法撤回。" else "确认投出 1 枚硬币？投出后无法撤回。")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onDismiss,
                    modifier =
                        Modifier
                            .focusRequester(
                                cancelFocus,
                            ).testTag("coin_cancel")
                            .touchClickable(onClick = onDismiss),
                ) { Text("取消") }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.testTag("coin_confirm").touchClickable(onClick = onConfirm),
                ) {
                    Text("投 1 枚")
                }
            }
        }
    }
}
