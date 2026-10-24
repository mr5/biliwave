package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.settings.OptionDialog
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.displayName
import dev.frost819.newbv.app.ui.screen.main.displayName
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.ThemeMode
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * 界面设置页。
 *
 * 启动页/首页 Tab/个人页 Tab/显示视频详情/常显进度条/Density/主题模式。
 * @param onNavigateToTabConfiguration 打开全局 Tab 显隐和排序配置。
 */
@Composable
fun UISetting(
    modifier: Modifier = Modifier,
    onNavigateToTabConfiguration: () -> Unit = {},
) {
    val appearance by Prefs.appearanceFlow.collectAsStateWithLifecycle()
    var showNavigationStyleDialog by remember { mutableStateOf(false) }
    var showDensityDialog by remember { mutableStateOf(false) }
    var dialogDensity by remember { mutableFloatStateOf(Prefs.density) }
    var showStartupPageDialog by remember { mutableStateOf(false) }
    var showHomepageDialog by remember { mutableStateOf(false) }
    var showPersonalPageDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }

    var showVideoInfo by remember { mutableStateOf(Prefs.showVideoInfo) }
    var showPersistentSeek by remember { mutableStateOf(Prefs.showPersistentSeek) }
    var selectedLeftNavItem by remember { mutableStateOf(Prefs.homeLeftNavItem) }
    var selectedFirstHomeTopNavItem by remember { mutableStateOf(Prefs.firstHomeTopNavItem) }
    var selectedFirstPersonalTopNavItem by remember { mutableStateOf(Prefs.firstPersonalTopNavItem) }
    var selectedThemeMode by remember { mutableStateOf(Prefs.themeMode) }
    var density by remember { mutableFloatStateOf(Prefs.density) }

    SettingsColumn(modifier) {
        SettingSectionTitle("导航设置")
        SettingListItem(
            title = "导航样式",
            supportText = "当前：${appearance.navigationStyle.displayName}",
            onClick = { showNavigationStyleDialog = true },
        )
        SettingListItem(
            title = "启动页",
            supportText = "当前：${selectedLeftNavItem.displayName}",
            onClick = { showStartupPageDialog = true },
        )
        SettingListItem(
            title = "首页置顶 Tab",
            supportText = "当前：${selectedFirstHomeTopNavItem.displayName}",
            onClick = { showHomepageDialog = true },
        )
        SettingListItem(
            title = "个人页置顶 Tab",
            supportText = "当前：${selectedFirstPersonalTopNavItem.displayName}",
            onClick = { showPersonalPageDialog = true },
        )
        SettingSectionTitle("外观设置")
        SettingSwitchListItem(
            title = "Tab 图标",
            supportText = "",
            checked = appearance.showTabIcons,
            onCheckedChange = { Prefs.showTabIcons = it },
        )
        SettingSwitchListItem(
            title = "减少动画效果",
            supportText = "减少页面转场和导航 / 卡片缩放，不改变播放速度",
            checked = appearance.reduceMotion,
            onCheckedChange = { Prefs.reduceMotion = it },
        )
        SettingListItem(
            title = "主题模式",
            supportText = "当前：${selectedThemeMode.displayName}",
            onClick = { showThemeDialog = true },
        )
        SettingListItem(
            modifier = Modifier.testTag("settings_tab_configuration"),
            title = "Tab 配置",
            supportText = "",
            onClick = onNavigateToTabConfiguration,
        )
        SettingSectionTitle("播放器界面")
        SettingSwitchListItem(
            title = "显示视频详情",
            supportText = "点击卡片时先进入详情页而非直接播放",
            checked = showVideoInfo,
            onCheckedChange = {
                showVideoInfo = it
                Prefs.showVideoInfo = it
            },
        )
        SettingSwitchListItem(
            title = "常显进度条",
            supportText = "播放器底部常驻迷你进度条",
            checked = showPersistentSeek,
            onCheckedChange = {
                showPersistentSeek = it
                Prefs.showPersistentSeek = it
            },
        )
        SettingListItem(
            title = "界面缩放",
            supportText = "当前：$density",
            onClick = {
                dialogDensity = density
                showDensityDialog = true
            },
        )
    }

    UIDensityDialog(
        show = showDensityDialog,
        onHideDialog = {
            showDensityDialog = false
            if (dialogDensity != density) {
                density = dialogDensity
                Prefs.density = dialogDensity
            }
        },
        density = dialogDensity,
        onDensityChange = { dialogDensity = it },
    )

    if (showNavigationStyleDialog) {
        OptionDialog(
            options = NavigationStyle.entries.toTypedArray(),
            selectedOption = appearance.navigationStyle,
            onDismiss = { showNavigationStyleDialog = false },
            onSelect = { Prefs.navigationStyle = it },
            getDisplayName = { it.displayName },
        )
    }

    if (showStartupPageDialog) {
        OptionDialog(
            options = LeftNaviItem.entries.toTypedArray(),
            selectedOption = selectedLeftNavItem,
            onDismiss = { showStartupPageDialog = false },
            onSelect = {
                Prefs.homeLeftNavItem = it
                selectedLeftNavItem = it
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showHomepageDialog) {
        OptionDialog(
            options = HomeTopNavItem.entries.toTypedArray(),
            selectedOption = selectedFirstHomeTopNavItem,
            onDismiss = { showHomepageDialog = false },
            onSelect = {
                Prefs.firstHomeTopNavItem = it
                selectedFirstHomeTopNavItem = it
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showPersonalPageDialog) {
        OptionDialog(
            options = PersonalTopNavItem.entries.toTypedArray(),
            selectedOption = selectedFirstPersonalTopNavItem,
            onDismiss = { showPersonalPageDialog = false },
            onSelect = {
                Prefs.firstPersonalTopNavItem = it
                selectedFirstPersonalTopNavItem = it
            },
            getDisplayName = { it.displayName },
        )
    }

    if (showThemeDialog) {
        OptionDialog(
            options = ThemeMode.entries.toTypedArray(),
            selectedOption = selectedThemeMode,
            onDismiss = { showThemeDialog = false },
            onSelect = {
                Prefs.themeMode = it
                selectedThemeMode = it
            },
            getDisplayName = { it.displayName },
        )
    }
}

/**
 * Density 调节弹窗。
 *
 * D-Pad Up/Down 调整 density 值，范围 0.5 ~ 5.0，步进 0.1。
 * 弹窗打开期间仅更新本地 [dialogDensity]，关闭时才写入 Prefs，
 * 避免全局 density 变化导致 AlertDialog 窗口重建闪烁。
 */
@Composable
private fun UIDensityDialog(
    modifier: Modifier = Modifier,
    show: Boolean,
    onHideDialog: () -> Unit,
    density: Float,
    onDensityChange: (Float) -> Unit,
) {
    if (show) {
        AlertDialog(
            modifier = modifier,
            onDismissRequest = { onHideDialog() },
            title = { Text(text = "界面缩放") },
            text = {
                val focusRequester = remember { FocusRequester() }
                val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
                LaunchedEffect(Unit) {
                    androidx.compose.runtime
                        .snapshotFlow { windowInfo.isWindowFocused }
                        .first { it }
                    var accepted = false
                    while (!accepted) {
                        androidx.compose.runtime.withFrameNanos { }
                        accepted = runCatching { focusRequester.requestFocus() }.getOrDefault(false)
                    }
                }
                Column(
                    modifier =
                        Modifier
                            .focusRequester(focusRequester)
                            .focusable()
                            .fillMaxWidth()
                            .onPreviewKeyEvent {
                                if ((it.key == Key.DirectionUp || it.key == Key.DirectionDown) &&
                                    it.type == KeyEventType.KeyDown
                                ) {
                                    var newDensity =
                                        if (it.key == Key.DirectionUp) {
                                            density + 0.1f
                                        } else {
                                            density - 0.1f
                                        }
                                    newDensity = (newDensity * 10).roundToInt() / 10f
                                    onDensityChange(newDensity.coerceIn(0.5f, 5f))
                                    true
                                } else {
                                    false
                                }
                            },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier =
                            Modifier.clickable {
                                var newDensity = density + 0.1f
                                newDensity = (newDensity * 10).roundToInt() / 10f
                                onDensityChange(newDensity.coerceIn(0.5f, 5f))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(imageVector = Icons.Rounded.ArrowDropUp, contentDescription = "增加")
                    }
                    Text(text = "$density")
                    Box(
                        modifier =
                            Modifier.clickable {
                                var newDensity = density - 0.1f
                                newDensity = (newDensity * 10).roundToInt() / 10f
                                onDensityChange(newDensity.coerceIn(0.5f, 5f))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(imageVector = Icons.Rounded.ArrowDropDown, contentDescription = "减少")
                    }
                }
            },
            confirmButton = {},
        )
    }
}
