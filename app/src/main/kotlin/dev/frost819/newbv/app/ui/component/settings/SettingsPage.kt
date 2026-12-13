package dev.frost819.newbv.app.ui.component.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.TvIcons
import kotlinx.coroutines.flow.first

/**
 * 设置共用骨架：默认保留左侧大标识，传入侧分类槽时采用常驻 splitpane。
 *
 * 两种风格使用同一右内容组合位置，改变布局不卸载页内状态与焦点记录。
 */
@Composable
internal fun SettingsPage(
    title: String,
    modifier: Modifier = Modifier,
    sideNavigation: (@Composable () -> Unit)? = null,
    sideHeader: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        androidx.tv.material3.LocalContentColor provides Color.White,
        androidx.compose.material3.LocalContentColor provides Color.White,
    ) {
        BoxWithConstraints(
            modifier =
                modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0xFF414344), Color(0xFF302A28), Color(0xFF211C1A))),
                ),
        ) {
            val side = sideNavigation != null
            val sideInset = minOf(40.dp, maxWidth * 0.05f)
            val sideWidth = minOf(250.dp, maxWidth * 0.29f)
            val sideTop = minOf(60.dp, maxHeight * 0.12f)
            val sideBottom = minOf(32.dp, maxHeight * 0.06f)
            Row(
                modifier =
                    Modifier.fillMaxSize().then(
                        if (side) {
                            Modifier.padding(start = sideInset, end = sideInset, top = sideTop, bottom = sideBottom)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (side) {
                    Box(
                        Modifier
                            .width(sideWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(40.dp))
                            .background(Color.Black.copy(alpha = 0.12f)),
                    ) { sideNavigation?.invoke() }
                    Spacer(Modifier.width(sideInset))
                } else {
                    Column(
                        modifier = Modifier.weight(0.37f).fillMaxSize().padding(bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            TvIcons.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(124.dp),
                            tint = Color.White.copy(alpha = 0.42f),
                        )
                        Spacer(Modifier.height(38.dp))
                        Text(
                            text = title,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.62f),
                        )
                    }
                }
                Box(
                    modifier =
                        if (side) {
                            Modifier.weight(1f).fillMaxHeight()
                        } else {
                            Modifier.weight(0.63f).fillMaxSize().padding(end = 80.dp, top = 32.dp, bottom = 32.dp)
                        },
                ) { content() }
            }
            if (side) sideHeader?.invoke()
        }
    }
}

/** 可完整滚动的设置列；有限设置行同时挂载，便于恢复页尾的真实焦点。 */
@Composable
internal fun SettingsColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(
                    rememberScrollState(),
                ).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** 可滚动的设置分组标题和说明。 */
@Composable
internal fun SettingSectionTitle(
    title: String,
    description: String = "",
) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 2.dp)) {
        Text(text = title, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.43f))
        if (description.isNotEmpty()) {
            Text(text = description, fontSize = 11.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.4f))
        }
    }
}

private class SettingsFocusEntry {
    val requester = FocusRequester()
    var laidOut = false
    var focused = false
}

private class SettingsFocusRegistry(
    val savedKey: MutableState<String>,
) {
    val entries = linkedMapOf<String, SettingsFocusEntry>()
    var hasRequestedFocus = false
    var inputEpoch = 0L
}

private val LocalSettingsFocusRegistry = staticCompositionLocalOf<SettingsFocusRegistry?> { null }

/**
 * 页面或独立 Dialog 的焦点作用域。
 *
 * 挂载时等待本窗口与真实布局后恢复一次；普通方向移动只记录位置，不重新抢焦点。
 * [initialFocusKey] 用于选项弹层首次定位选中值。
 * [focusRequestKey] 为 null 时只记录焦点；调用方更新非空 token 时恢复最近一行，避免侧栏右页抢焦点。
 * [requestedFocusKey] 可显式返回当前确认的分类；默认为页面最近焦点。
 */
@Composable
internal fun SettingsFocusGroup(
    modifier: Modifier = Modifier,
    initialFocusKey: String = "",
    focusRequestKey: Any? = Unit,
    requestedFocusKey: String? = null,
    onFocusRestored: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val savedKey = rememberSaveable { mutableStateOf(initialFocusKey) }
    val registry = remember { SettingsFocusRegistry(savedKey) }
    val initialKey = remember { savedKey.value }
    val windowInfo = LocalWindowInfo.current
    val restoreCompleted = rememberUpdatedState(onFocusRestored)
    LaunchedEffect(registry, focusRequestKey) {
        if (focusRequestKey == null) return@LaunchedEffect
        val start = registry.inputEpoch
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        withFrameNanos { }
        val key = requestedFocusKey ?: if (registry.hasRequestedFocus) registry.savedKey.value else initialKey
        val initial = registry.savedKey.value
        val target = registry.entries[key] ?: registry.entries.values.firstOrNull()
        if (target != null) {
            val candidates = registry.entries.values.toList()
            val index = candidates.indexOf(target)
            val neighbor = candidates.getOrNull(index + 1) ?: candidates.getOrNull(index - 1)
            for (attempt in 0..12) {
                if (!windowInfo.isWindowFocused || start != registry.inputEpoch) break
                if (initial != registry.savedKey.value) break
                val entry = if (attempt == 12) neighbor else target
                if (entry?.laidOut == true && runCatching { entry.requester.requestFocus() }.getOrDefault(false)) {
                    if (entry.focused) {
                        registry.hasRequestedFocus = true
                        break
                    }
                }
                withFrameNanos { }
            }
        }
        restoreCompleted.value()
    }
    CompositionLocalProvider(LocalSettingsFocusRegistry provides registry) {
        Box(
            modifier =
                modifier
                    .onPreviewKeyEvent {
                        if (it.type == KeyEventType.KeyDown) registry.inputEpoch++
                        false
                    }.focusGroup(),
        ) { content() }
    }
}

/** 登记共享设置行的稳定 key；独立调用行组件时保留调用方自己的焦点控制。 */
@Composable
internal fun Modifier.settingsFocusItem(key: String): Modifier {
    val registry = LocalSettingsFocusRegistry.current ?: return this
    val entry = remember(registry, key) { SettingsFocusEntry() }
    DisposableEffect(registry, key) {
        registry.entries[key] = entry
        onDispose { registry.entries.remove(key) }
    }
    return this.focusRequester(entry.requester).onGloballyPositioned { entry.laidOut = true }.onFocusChanged {
        entry.focused = it.isFocused
        if (it.isFocused) registry.savedKey.value = key
    }
}
