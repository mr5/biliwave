package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.data.datastore.Prefs

/** 三种真实自动连播来源；原播放完成动作和手动上下集仍保留在播放设置 / 播放器。 */
@Composable
fun ContinuousPlaybackSetting(modifier: Modifier = Modifier) {
    var episodes by remember { mutableStateOf(Prefs.continuousEpisodes) }
    var collections by remember { mutableStateOf(Prefs.continuousCollections) }
    var recommendations by remember { mutableStateOf(Prefs.continuousRecommendations) }
    SettingsColumn(modifier) {
        SettingSectionTitle("连播设置")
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
            "单视频循环与暂停 / 退出优先。播放下一集优先当前目录，目录无可播后继时再尝试推荐；播放相关视频优先推荐。手动选集不受开关限制。",
        )
    }
}
