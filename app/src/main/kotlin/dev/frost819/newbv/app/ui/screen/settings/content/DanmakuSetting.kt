package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.frost819.newbv.app.ui.component.settings.SettingListItem
import dev.frost819.newbv.app.ui.component.settings.SettingSectionTitle
import dev.frost819.newbv.app.ui.component.settings.SettingSwitchListItem
import dev.frost819.newbv.app.ui.component.settings.SettingsColumn
import dev.frost819.newbv.app.ui.component.settings.SettingsOptionsDialog
import dev.frost819.newbv.data.datastore.DanmakuPreferences
import dev.frost819.newbv.data.datastore.DanmakuType
import dev.frost819.newbv.data.datastore.Prefs
import kotlin.math.roundToInt

/** Global preferences used by the real renderer on the next player entry, with independent filters. */
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
fun DanmakuSetting(modifier: Modifier = Modifier) {
    var enabled by remember { mutableStateOf(Prefs.defaultDanmakuEnabled) }
    var overlap by remember { mutableStateOf(Prefs.defaultDanmakuAllowOverlap) }
    var bold by remember { mutableStateOf(Prefs.defaultDanmakuBold) }
    var mask by remember { mutableStateOf(Prefs.defaultDanmakuMask) }
    var scale by remember { mutableFloatStateOf(DanmakuPreferences.scale(Prefs.defaultDanmakuScale)) }
    var opacity by remember { mutableFloatStateOf(DanmakuPreferences.opacity(Prefs.defaultDanmakuOpacity)) }
    var area by remember { mutableFloatStateOf(DanmakuPreferences.area(Prefs.defaultDanmakuArea)) }
    var speed by remember { mutableFloatStateOf(DanmakuPreferences.speed(Prefs.defaultDanmakuSpeedFactor)) }
    var types by remember { mutableStateOf(DanmakuPreferences.types(Prefs.defaultDanmakuTypes)) }
    var showFonts by remember { mutableStateOf(false) }
    var adjustment by remember { mutableStateOf<DanmakuAdjustment?>(null) }
    val fontNames = listOf("极大", "大", "默认", "小", "极小")
    val fontIndex = DanmakuPreferences.fontScales.indexOf(scale)
    val changeType: (DanmakuType, Boolean) -> Unit = { type, blocked ->
        types = DanmakuPreferences.withType(types, type, !blocked)
        Prefs.defaultDanmakuTypes = types
    }
    SettingsColumn(modifier) {
        SettingSectionTitle("弹幕设置", "选择即时保存，下次进入播放器生效")
        SettingSwitchListItem(
            title = "启用弹幕",
            supportText = "关闭后保留样式与屏蔽选择",
            checked = enabled,
            onCheckedChange = {
                enabled = it
                Prefs.defaultDanmakuEnabled = it
            },
        )
        SettingSectionTitle("样式")
        SettingSwitchListItem(
            title = "允许重叠",
            supportText = "",
            checked = overlap,
            onCheckedChange = {
                overlap = it
                Prefs.defaultDanmakuAllowOverlap = it
            },
        )
        SettingSwitchListItem(
            title = "粗体",
            supportText = "",
            checked = bold,
            onCheckedChange = {
                bold = it
                Prefs.defaultDanmakuBold = it
            },
        )
        SettingListItem(
            title = "字体大小",
            supportText = fontNames.getOrNull(fontIndex) ?: "自定义 · ${(scale * 100).roundToInt()}%",
            onClick = { showFonts = true },
        )
        SettingListItem(
            title = "透明度",
            supportText = "${(opacity * 100).roundToInt()}%",
            onClick = { adjustment = DanmakuAdjustment.Opacity },
        )
        SettingSectionTitle("屏蔽")
        SettingListItem(
            title = "显示范围",
            supportText = "滚动弹幕 · 顶部 ${(area * 100).roundToInt()}%",
            onClick = { adjustment = DanmakuAdjustment.Area },
        )
        SettingSwitchListItem(
            title = "屏蔽顶部固定弹幕",
            supportText = "",
            checked = DanmakuType.Top !in types,
            onCheckedChange = { changeType(DanmakuType.Top, it) },
        )
        SettingSwitchListItem(
            title = "屏蔽底部固定弹幕",
            supportText = "",
            checked = DanmakuType.Bottom !in types,
            onCheckedChange = { changeType(DanmakuType.Bottom, it) },
        )
        SettingSectionTitle("防遮挡")
        SettingSwitchListItem(
            title = "自动防遮挡",
            supportText = "点播使用视频提供的蒙版；无蒙版时不生效",
            checked = mask,
            onCheckedChange = {
                mask = it
                Prefs.defaultDanmakuMask = it
            },
        )
        SettingSectionTitle("更多弹幕设置")
        SettingSwitchListItem(
            title = "屏蔽滚动弹幕",
            supportText = "",
            checked = DanmakuType.Rolling !in types,
            onCheckedChange = { changeType(DanmakuType.Rolling, it) },
        )
        SettingListItem(
            title = "大小精调",
            supportText = "${(scale * 100).roundToInt()}%",
            onClick = { adjustment = DanmakuAdjustment.Scale },
        )
        SettingListItem(
            title = "弹幕滚动速度",
            supportText = "${(speed * 100).roundToInt()}%",
            onClick = { adjustment = DanmakuAdjustment.Speed },
        )
    }
    if (showFonts) {
        SettingsOptionsDialog(
            initialFocusKey = fontNames.getOrNull(fontIndex) ?: "默认",
            onDismiss = { showFonts = false },
        ) {
            SettingSectionTitle("字体大小")
            fontNames.forEachIndexed { index, name ->
                SettingListItem(
                    title = name,
                    supportText = if (index == fontIndex) "已选择" else "",
                    onClick = {
                        scale = DanmakuPreferences.fontScales[index]
                        Prefs.defaultDanmakuScale = scale
                        showFonts = false
                    },
                )
            }
        }
    }
    adjustment?.let { target ->
        val value =
            when (target) {
                DanmakuAdjustment.Opacity -> opacity
                DanmakuAdjustment.Area -> area
                DanmakuAdjustment.Scale -> scale
                DanmakuAdjustment.Speed -> speed
            }
        SettingsOptionsDialog(initialFocusKey = "增大", onDismiss = { adjustment = null }) {
            SettingSectionTitle("${target.title} · ${(value * 100).roundToInt()}% · 选择即时保存")
            val adjust: (Int) -> Unit = { direction ->
                val next = value + target.step * direction
                when (target) {
                    DanmakuAdjustment.Opacity -> {
                        opacity = DanmakuPreferences.opacity(next)
                        Prefs.defaultDanmakuOpacity = opacity
                    }
                    DanmakuAdjustment.Area -> {
                        area = DanmakuPreferences.area(next)
                        Prefs.defaultDanmakuArea = area
                    }
                    DanmakuAdjustment.Scale -> {
                        scale = DanmakuPreferences.scale(next)
                        Prefs.defaultDanmakuScale = scale
                    }
                    DanmakuAdjustment.Speed -> {
                        speed = DanmakuPreferences.speed(next)
                        Prefs.defaultDanmakuSpeedFactor = speed
                    }
                }
            }
            SettingListItem(title = "增大", supportText = "", onClick = { adjust(1) })
            SettingListItem(title = "减小", supportText = "", onClick = { adjust(-1) })
            SettingListItem(title = "完成", supportText = "", onClick = { adjustment = null })
        }
    }
}

private enum class DanmakuAdjustment(
    val title: String,
    val step: Float,
) {
    Opacity("透明度", 0.01f),
    Area("显示范围", 0.01f),
    Scale("大小精调", 0.01f),
    Speed("弹幕滚动速度", 0.1f),
}
