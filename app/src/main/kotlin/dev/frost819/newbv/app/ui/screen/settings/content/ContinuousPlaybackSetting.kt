package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.frost819.newbv.app.ui.component.settings.OptionDialog
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.displayName
import dev.frost819.newbv.data.datastore.ActionAfterPlay
import dev.frost819.newbv.data.datastore.Prefs

/** 集中配置播放结束动作与三种自动连播来源；手动上下集不受来源开关限制。 */
@Composable
fun ContinuousPlaybackSetting(modifier: Modifier = Modifier) {
    var showActionAfterPlayDialog by remember { mutableStateOf(false) }
    var selectedActionAfterPlay by remember { mutableStateOf(Prefs.actionAfterPlay) }
    var episodes by remember { mutableStateOf(Prefs.continuousEpisodes) }
    var collections by remember { mutableStateOf(Prefs.continuousCollections) }
    var recommendations by remember { mutableStateOf(Prefs.continuousRecommendations) }
    SettingsColumn(modifier) {
        SettingSectionTitle("连播设置")
        SettingListItem(
            title = "播放结束后动作",
            supportText = "当前：${selectedActionAfterPlay.displayName}",
            onClick = { showActionAfterPlayDialog = true },
        )
        SettingSectionTitle("连播来源", "仅播放下一集 / 播放相关视频时使用以下开关；暂停 / 退出和单视频循环优先。")
        SettingSwitchListItem(
            title = "分集连播",
            supportText = "",
            checked = episodes,
            onCheckedChange = {
                episodes = it
                Prefs.continuousEpisodes = it
            },
        )
        SettingSwitchListItem(
            title = "合集连播",
            supportText = "",
            checked = collections,
            onCheckedChange = {
                collections = it
                Prefs.continuousCollections = it
            },
        )
        SettingSwitchListItem(
            title = "推荐连播",
            supportText = "",
            checked = recommendations,
            onCheckedChange = {
                recommendations = it
                Prefs.continuousRecommendations = it
            },
        )
        SettingSectionTitle(
            "播放顺序",
            "单视频循环与暂停 / 退出优先。播放下一集优先当前目录，目录无可播后继时再尝试推荐；播放相关视频优先推荐。没有允许且可播的候选时退出播放器。手动选集不受开关限制。",
        )
    }
    if (showActionAfterPlayDialog) {
        OptionDialog(
            options = ActionAfterPlay.entries.toTypedArray(),
            selectedOption = selectedActionAfterPlay,
            onDismiss = { showActionAfterPlayDialog = false },
            onSelect = {
                Prefs.actionAfterPlay = it
                selectedActionAfterPlay = it
            },
            getDisplayName = { it.displayName },
        )
    }
}
