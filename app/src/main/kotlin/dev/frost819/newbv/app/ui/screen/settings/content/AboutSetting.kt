package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.tv.material3.Text
import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.UpdateDialog
import dev.frost819.newbv.data.datastore.Prefs

/**
 * 关于页。
 *
 * 显示当前版本，管理自动检查并手动获取稳定版。
 */
@Composable
fun AboutSetting(modifier: Modifier = Modifier) {
    var showUpdateDialog by remember { mutableStateOf(false) }
    var automatic by remember { mutableStateOf(Prefs.autoCheckUpdate) }

    SettingsColumn(modifier) {
        SettingSectionTitle("版本信息")
        Text(text = "当前版本：${BuildConfig.VERSION_NAME}")
        if (!BuildConfig.DEBUG) {
            SettingSwitchListItem(
                title = "自动检查更新",
                supportText = "每天在首页检查一次稳定版，确认后才下载",
                checked = automatic,
                onCheckedChange = {
                    Prefs.autoCheckUpdate = it
                    automatic = it
                },
            )
        }
        SettingListItem(
            title = "检查更新",
            supportText = "从 GitHub Releases 获取最新稳定版",
            onClick = { showUpdateDialog = true },
        )
    }

    UpdateDialog(
        show = showUpdateDialog,
        onHideDialog = { showUpdateDialog = false },
    )
}
