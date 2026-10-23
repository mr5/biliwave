package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.frost819.newbv.app.ui.component.player.SubtitleCueText
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.SettingsOptionsDialog
import dev.frost819.newbv.app.ui.component.settings.settingsFocusItem
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.SubtitleStyle
import kotlin.math.roundToInt

/**
 * 全局字幕偏好与真实渲染预览。
 *
 * 提供已实现的黑底白字 / 边框文字与自动选择、字重、字号、背景和间距；预览共用实际渲染。
 * 自动选择为本应用策略；用户手动选择或关闭优先，下一视频才重新自动选择。
 */
@Composable
fun SubtitleSetting(modifier: Modifier = Modifier) {
    var automatic by remember { mutableStateOf(Prefs.autoLoadSubtitles) }
    var allowAi by remember { mutableStateOf(Prefs.autoLoadAiSubtitles) }
    var bold by remember { mutableStateOf(Prefs.defaultSubtitleBold) }
    var style by remember { mutableStateOf(Prefs.defaultSubtitleStyle) }
    var showStyleOptions by remember { mutableStateOf(false) }
    var size by remember { mutableIntStateOf(Prefs.defaultSubtitleFontSize.coerceIn(8, 48)) }
    var opacity by remember {
        mutableFloatStateOf(Prefs.defaultSubtitleBackgroundOpacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.4f)
    }
    var bottomPadding by remember { mutableIntStateOf(Prefs.defaultSubtitleBottomPadding.coerceIn(0, 48)) }
    var adjustment by remember { mutableStateOf<SubtitleAdjustment?>(null) }
    var previewFocused by remember { mutableStateOf(false) }
    SettingsColumn(modifier) {
        SettingSectionTitle("自动选择 · 本应用优先人工字幕，同类优先系统语言")
        SettingSwitchListItem(
            title = "自动加载视频字幕",
            supportText = "手选或关闭优先，切换到下一视频后重新自动选择",
            checked = automatic,
            onCheckedChange = {
                automatic = it
                Prefs.autoLoadSubtitles = it
            },
        )
        SettingSwitchListItem(
            title = "自动加载 AI 字幕",
            supportText = "仅自动字幕开启且无人工轨道时回退 AI；不限制手动选择 AI",
            checked = allowAi,
            onCheckedChange = {
                allowAi = it
                Prefs.autoLoadAiSubtitles = it
            },
        )
        SettingSectionTitle("字幕显示 · 与播放器使用相同渲染")
        SettingListItem(
            title = "字幕样式",
            supportText = style.displayName,
            onClick = { showStyleOptions = true },
        )
        SettingSwitchListItem(
            title = "粗体",
            supportText = "",
            checked = bold,
            onCheckedChange = {
                bold = it
                Prefs.defaultSubtitleBold = it
            },
        )
        SettingListItem(
            title = "字幕大小",
            supportText = "当前：${size}sp",
            onClick = { adjustment = SubtitleAdjustment.Size },
        )
        SettingListItem(
            title = "背景不透明度",
            supportText = "仅黑底白字 · 当前：${(opacity * 100).roundToInt()}%",
            onClick = { adjustment = SubtitleAdjustment.Opacity },
        )
        SettingListItem(
            title = "底部间距",
            supportText = "当前：${bottomPadding}dp",
            onClick = { adjustment = SubtitleAdjustment.Padding },
        )
        SettingSectionTitle("预览 · 示例文字，非当前视频字幕")
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .border(
                        width = 2.dp,
                        color = if (previewFocused) Color.White else Color.Transparent,
                        shape = RoundedCornerShape(16.dp),
                    ).padding(12.dp)
                    .heightIn(min = 150.dp)
                    .settingsFocusItem("字幕预览")
                    .onFocusChanged { previewFocused = it.isFocused }
                    .semantics { contentDescription = "字幕预览" }
                    .testTag("subtitle_preview")
                    .focusable(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            SubtitleCueText(
                text = "这是一段测试字幕\n我长这样",
                fontSize = size.sp,
                opacity = opacity,
                bold = bold,
                style = style,
                modifier = Modifier.padding(bottom = bottomPadding.dp),
            )
        }
    }
    if (showStyleOptions) {
        SettingsOptionsDialog(initialFocusKey = style.displayName, onDismiss = { showStyleOptions = false }) {
            SettingSectionTitle("字幕样式 · 选择即时保存")
            SubtitleStyle.entries.forEach { option ->
                SettingListItem(
                    title = option.displayName,
                    supportText = if (style == option) "已选择" else "",
                    onClick = {
                        style = option
                        Prefs.defaultSubtitleStyle = option
                        showStyleOptions = false
                    },
                )
            }
        }
    }
    adjustment?.let { target ->
        SubtitleAdjustmentDialog(
            title = target.title,
            value =
                when (target) {
                    SubtitleAdjustment.Size -> "${size}sp"
                    SubtitleAdjustment.Opacity -> "${(opacity * 100).roundToInt()}%"
                    SubtitleAdjustment.Padding -> "${bottomPadding}dp"
                },
            onAdjust = { direction ->
                when (target) {
                    SubtitleAdjustment.Size -> {
                        size = (size + direction).coerceIn(8, 48)
                        Prefs.defaultSubtitleFontSize = size
                    }
                    SubtitleAdjustment.Opacity -> {
                        opacity = (opacity + direction * 0.05f).coerceIn(0f, 1f)
                        Prefs.defaultSubtitleBackgroundOpacity = opacity
                    }
                    SubtitleAdjustment.Padding -> {
                        bottomPadding = (bottomPadding + direction).coerceIn(0, 48)
                        Prefs.defaultSubtitleBottomPadding = bottomPadding
                    }
                }
            },
            onDismiss = { adjustment = null },
        )
    }
}

private enum class SubtitleAdjustment(
    val title: String,
) {
    Size("字幕大小"),
    Opacity("背景不透明度"),
    Padding("底部间距"),
}

@Composable
private fun SubtitleAdjustmentDialog(
    title: String,
    value: String,
    onAdjust: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsOptionsDialog(initialFocusKey = "增大", onDismiss = onDismiss) {
        SettingSectionTitle("$title · $value · 选择即时保存")
        SettingListItem(title = "增大", supportText = "", onClick = { onAdjust(1) })
        SettingListItem(title = "减小", supportText = "", onClick = { onAdjust(-1) })
        SettingListItem(title = "完成", supportText = "", onClick = onDismiss)
    }
}
