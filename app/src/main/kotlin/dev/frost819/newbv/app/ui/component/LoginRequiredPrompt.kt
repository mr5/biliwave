package dev.frost819.newbv.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.navigation.LoginRoute
import dev.frost819.newbv.core.focus.touchClickable

/** 需登录内容的统一入口；按钮支持遥控确认、触摸，并沿用所在页面的焦点恢复。 */
@Composable
internal fun LoginRequiredPrompt(
    focusSaver: FocusSaver,
    focusKey: String,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = "请先登录",
) {
    if (focusSaver.savedKeyValue() == focusKey) focusSaver.RestoreFocus()
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurface)
        Button(
            onClick = onLogin,
            modifier =
                Modifier
                    .testTag(focusKey)
                    .focusSaverItem(focusSaver, focusKey)
                    .touchClickable(onClick = onLogin),
        ) {
            Text("登录")
        }
    }
}

/** 登录入口复用现有单 Activity 路由，快速重复确认时只保留一份登录页。 */
internal fun NavController.openLogin() {
    navigate(LoginRoute) { launchSingleTop = true }
}
