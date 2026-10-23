package dev.frost819.newbv.app.ui.screen.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.focusSaverItem
import kotlinx.coroutines.flow.first

/**
 * C111 / C112 侧边模式：收起后只有左上入口与页名，展开浮层覆盖全宽内容而不挤动列表。
 *
 * 账号、八个底座目的地和设置全部保留；模糊按第二期边界使用普通材质。
 */
@Composable
internal fun SideMainNavigation(
    selectedSection: MainSection,
    sections: List<MainSection>,
    avatar: String,
    accountName: String,
    isLogin: Boolean,
    expanded: Boolean,
    focusSaver: FocusSaver,
    selectedFocusRequester: FocusRequester,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (MainSection) -> Unit,
    onEnterContent: () -> Boolean,
    onAccount: () -> Unit,
    onSettings: () -> Unit,
    showTabIcons: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.then(if (expanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(62.dp))) {
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 20.dp)
                .then(if (expanded) Modifier.clearAndSetSemantics { } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(TvIcons.Back, null, Modifier.size(14.dp))
            if (!expanded) {
                NavigationButton(
                    modifier =
                        Modifier
                            .focusRequester(selectedFocusRequester)
                            .focusSaverItem(focusSaver, "main_${selectedSection.name}")
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) {
                                    false
                                } else {
                                    when (event.key) {
                                        Key.DirectionLeft -> {
                                            onExpand()
                                            true
                                        }
                                        Key.DirectionRight, Key.DirectionDown -> onEnterContent()
                                        else -> false
                                    }
                                }
                            },
                    label = selectedSection.label,
                    icon = selectedSection.icon,
                    showIcon = showTabIcons,
                    selected = true,
                    onClick = onExpand,
                )
            }
        }
        Text(
            selectedSection.label,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 21.dp)
                    .clearAndSetSemantics { },
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (expanded) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
            )
            Column(
                modifier =
                    Modifier
                        .testTag("side_navigation_overlay")
                        .width(196.dp)
                        .fillMaxHeight()
                        .padding(start = 18.dp, top = 18.dp, bottom = 18.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color(0xEE242322))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(28.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp)
                        .onPreviewKeyEvent { event ->
                            event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown && onEnterContent()
                        },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                NavigationButton(
                    modifier = Modifier.fillMaxWidth().focusSaverItem(focusSaver, "main_account"),
                    label = if (isLogin) accountName.ifBlank { "账号" } else "登录",
                    icon = TvIcons.Account,
                    onClick = onAccount,
                    rowHeight = 32.dp,
                    content =
                        if (isLogin && avatar.isNotBlank()) {
                            {
                                AsyncImage(
                                    avatar,
                                    null,
                                    modifier = Modifier.size(20.dp).clip(CircleShape),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        } else {
                            null
                        },
                )
                sections.forEach { section ->
                    key(section.tabId) {
                        NavigationButton(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (section ==
                                            selectedSection
                                        ) {
                                            Modifier.focusRequester(selectedFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                    ).focusSaverItem(focusSaver, "main_${section.name}"),
                            label = section.label,
                            icon = section.icon,
                            showIcon = showTabIcons,
                            selected = selectedSection == section,
                            isTab = true,
                            rowHeight = 32.dp,
                            onClick = {
                                onSelect(section)
                                if (!section.isIndexShortcut) onDismiss()
                            },
                        )
                    }
                }
                NavigationButton(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusSaverItem(focusSaver, "main_settings")
                            .onPreviewKeyEvent { event ->
                                event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown && onEnterContent()
                            },
                    label = "设置",
                    icon = TvIcons.Settings,
                    rowHeight = 32.dp,
                    onClick = onSettings,
                )
            }
            val windowInfo = LocalWindowInfo.current
            LaunchedEffect(selectedFocusRequester) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
                while (true) {
                    withFrameNanos { }
                    if (runCatching { selectedFocusRequester.requestFocus() }.getOrDefault(false)) break
                }
            }
        }
    }
}
