package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.tv.material3.Text
import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.app.network.GithubApi
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.UpdateDialog
import dev.frost819.newbv.core.log.Loggers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 关于页。
 *
 * 显示当前版本号、最新版本号，按钮打开更新弹窗。
 */
@Composable
fun AboutSetting(modifier: Modifier = Modifier) {
    val logger = Loggers.get("AboutSetting")

    var showUpdateDialog by remember { mutableStateOf(false) }
    var latestVersionName by remember { mutableStateOf("Loading...") }

    LaunchedEffect(Unit) {
        if (BuildConfig.PRIVATE_RELEASE_REPOSITORY) return@LaunchedEffect
        launch(Dispatchers.IO) {
            runCatching {
                latestVersionName = GithubApi.getLatestBuild().versionLabel
                logger.info { "Find latest version $latestVersionName" }
            }.onFailure {
                logger.error(it) { "Failed to get latest version" }
                latestVersionName = "Error"
            }
        }
    }

    SettingsColumn(modifier) {
        SettingSectionTitle("版本信息")
        Text(text = "当前版本：${BuildConfig.VERSION_NAME}")
        if (!BuildConfig.PRIVATE_RELEASE_REPOSITORY) {
            Text(text = "最新版本：$latestVersionName")
        }
        SettingListItem(
            title = "检查更新",
            supportText =
                if (BuildConfig.PRIVATE_RELEASE_REPOSITORY) {
                    "在 GitHub Releases 查看更新（需登录仓库账号）"
                } else {
                    "查看发布说明和可用更新"
                },
            onClick = { showUpdateDialog = true },
        )
    }

    UpdateDialog(
        show = showUpdateDialog,
        onHideDialog = { showUpdateDialog = false },
    )
}
