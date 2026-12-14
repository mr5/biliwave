package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.frost819.newbv.app.ui.component.ResumedBackHandler
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.SettingsFocusGroup
import dev.frost819.newbv.app.ui.component.settings.SettingsPage
import dev.frost819.newbv.app.ui.screen.settings.content.AboutSetting
import dev.frost819.newbv.app.ui.screen.settings.content.AudioVideoSetting
import dev.frost819.newbv.app.ui.screen.settings.content.ContinuousPlaybackSetting
import dev.frost819.newbv.app.ui.screen.settings.content.DanmakuSetting
import dev.frost819.newbv.app.ui.screen.settings.content.InfoSetting
import dev.frost819.newbv.app.ui.screen.settings.content.OtherSetting
import dev.frost819.newbv.app.ui.screen.settings.content.StorageSetting
import dev.frost819.newbv.app.ui.screen.settings.content.SubtitleSetting
import dev.frost819.newbv.app.ui.screen.settings.content.UISetting
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.Prefs

/**
 * 设置总览与分类页，保留底座九类真实设置；根据已保存外观偏好切换布局。
 *
 * Top 分类页 Back/Left 返回总览并恢复原分类；Side 右内容 Back 或边界 Left 返回常驻分类，
 * 分类侧 Back 返回上一页。外部日志/编解码导航返回保留行与滚动位置。
 *
 * @param onNavigateToMediaCodec 跳转编解码信息页。
 * @param onNavigateToLogViewer 跳转日志查看页。
 * @param onNavigateToTabConfiguration 跳转独立全局 Tab 配置页，返回恢复原行。
 * @param onBack 从 Top 总览或 Side 分类侧返回上一页。
 */
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onNavigateToMediaCodec: () -> Unit = {},
    onNavigateToLogViewer: () -> Unit = {},
    onBack: () -> Unit = {},
    onNavigateToTabConfiguration: () -> Unit = {},
) {
    val screenFocusSaver = rememberFocusSaver()
    val appearance by Prefs.appearanceFlow.collectAsStateWithLifecycle()
    SettingsBrowser(modifier = modifier, navigationStyle = appearance.navigationStyle, onBack = onBack) { category ->
        when (category) {
            SettingsMenuNavItem.AudioVideo -> AudioVideoSetting()
            SettingsMenuNavItem.UI -> UISetting(onNavigateToTabConfiguration = onNavigateToTabConfiguration)
            SettingsMenuNavItem.Other ->
                OtherSetting(
                    onNavigateToLogViewer = onNavigateToLogViewer,
                    screenFocusSaver = screenFocusSaver,
                )
            SettingsMenuNavItem.Storage -> StorageSetting()
            SettingsMenuNavItem.Info ->
                InfoSetting(
                    onOpenMediaCodec = onNavigateToMediaCodec,
                    screenFocusSaver = screenFocusSaver,
                )
            SettingsMenuNavItem.About -> AboutSetting()
            SettingsMenuNavItem.Subtitle -> SubtitleSetting()
            SettingsMenuNavItem.Continuous -> ContinuousPlaybackSetting()
            SettingsMenuNavItem.Danmaku -> DanmakuSetting()
        }
    }
}

/**
 * 设置的真实导航与状态容器；默认 Top 契约保持，Side 只改变左槽与焦点层级。
 *
 * 两种风格共用 selectedPage 和同一右页保存区。Side 移动分类焦点不切页，确认后才更新内容。
 */
@Composable
internal fun SettingsBrowser(
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    navigationStyle: NavigationStyle = NavigationStyle.Top,
    pageContent: @Composable (SettingsMenuNavItem) -> Unit,
) {
    var selectedPage by rememberSaveable { mutableStateOf<SettingsMenuNavItem?>(null) }
    val pageStates = rememberSaveableStateHolder()
    val side = navigationStyle == NavigationStyle.Side
    val category = selectedPage ?: if (side) SettingsMenuNavItem.UI else null
    var lastSidePane by rememberSaveable { mutableStateOf(SettingsPane.Categories) }
    var requestedPane by remember { mutableStateOf(lastSidePane) }
    var focusEpoch by remember { mutableIntStateOf(0) }
    var transferPending by remember { mutableStateOf(true) }
    var contentHasFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val requestPane: (SettingsPane) -> Unit = { pane ->
        requestedPane = pane
        transferPending = true
        focusEpoch++
    }
    LaunchedEffect(side) {
        if (side && selectedPage == null) selectedPage = SettingsMenuNavItem.UI
    }
    val goBack = {
        if (side) {
            if (contentHasFocus) requestPane(SettingsPane.Categories) else onBack()
        } else {
            if (selectedPage == null) onBack() else selectedPage = null
        }
    }
    ResumedBackHandler(goBack)
    SettingsPage(
        title = category?.displayName ?: "设置",
        modifier =
            modifier.onKeyEvent {
                if (!side && category != null && it.key == Key.DirectionLeft) {
                    if (it.type == KeyEventType.KeyDown) selectedPage = null
                    true
                } else {
                    false
                }
            },
        sideHeader =
            if (side) {
                { SideSettingsHeader(onBack = onBack) }
            } else {
                null
            },
        sideNavigation =
            if (side) {
                {
                    SideSettingsNavigation(
                        activeCategory = category ?: SettingsMenuNavItem.UI,
                        modifier =
                            Modifier
                                .onFocusChanged { if (it.hasFocus) lastSidePane = SettingsPane.Categories }
                                .onPreviewKeyEvent { event ->
                                    transferPending &&
                                        requestedPane == SettingsPane.Content &&
                                        event.key.isSettingsNavigationKey()
                                }.focusProperties {
                                    onExit =
                                        { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                                }.onKeyEvent { event ->
                                    if (event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown) {
                                        requestPane(SettingsPane.Content)
                                        true
                                    } else {
                                        false
                                    }
                                },
                        focusRequestKey = if (requestedPane == SettingsPane.Categories) focusEpoch else null,
                        onFocusRestored = { transferPending = false },
                        onSelect = {
                            selectedPage = it
                            requestedPane = SettingsPane.Categories
                            transferPending = false
                        },
                    )
                }
            } else {
                null
            },
    ) {
        pageStates.SaveableStateProvider(category?.name ?: "overview") {
            SettingsFocusGroup(
                modifier =
                    Modifier
                        .testTag(category?.let { "settings_${it.name}" } ?: "settings_overview")
                        .onFocusChanged {
                            contentHasFocus = it.hasFocus
                            if (side && it.hasFocus) lastSidePane = SettingsPane.Content
                        }.onPreviewKeyEvent { event ->
                            side &&
                                transferPending &&
                                requestedPane == SettingsPane.Categories &&
                                event.key.isSettingsNavigationKey()
                        }.focusProperties {
                            onExit = { if (side && requestedFocusDirection == FocusDirection.Left) cancelFocusChange() }
                        }.onKeyEvent { event ->
                            if (side && event.key == Key.DirectionLeft && event.type == KeyEventType.KeyDown) {
                                if (focusManager.moveFocus(FocusDirection.Left)) {
                                    true
                                } else {
                                    requestPane(SettingsPane.Categories)
                                    true
                                }
                            } else {
                                false
                            }
                        },
                focusRequestKey =
                    if (!side) {
                        Unit
                    } else if (requestedPane == SettingsPane.Content) {
                        focusEpoch
                    } else {
                        null
                    },
                onFocusRestored = { if (side) transferPending = false },
            ) {
                if (category == null) {
                    SettingsColumn {
                        SettingSectionTitle("设置")
                        SettingsMenuNavItem.entries.forEach { item ->
                            SettingListItem(
                                modifier = Modifier.testTag("settings_category_${item.name}"),
                                title = item.displayName,
                                supportText = "",
                                onClick = { selectedPage = item },
                            )
                        }
                    }
                } else {
                    pageContent(category)
                }
            }
        }
    }
}

private enum class SettingsPane { Categories, Content }

private fun Key.isSettingsNavigationKey(): Boolean =
    when (this) {
        Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown,
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
        -> true
        else -> false
    }

/** 底座设置分类；视觉重排不删除或改写已有偏好入口。 */
enum class SettingsMenuNavItem(
    val displayName: String,
) {
    AudioVideo("播放设置"),
    UI("界面与导航"),
    Other("接口与诊断"),
    Storage("存储管理"),
    Info("设备信息"),
    About("关于"),
    Subtitle("字幕设置"),
    Continuous("连播设置"),
    Danmaku("弹幕设置"),
}
