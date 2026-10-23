package dev.frost819.newbv.app.ui.screen.settings.content

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.settings.SettingsFocusGroup
import dev.frost819.newbv.app.ui.component.settings.settingsFocusItem
import dev.frost819.newbv.core.focus.touchClickable
import androidx.tv.material3.Surface as TvSurface

/** 本页恢复确认窗口：初次取消优先，已提交等待期间保留模态隔离，失败可重试。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaybackResetDialog(
    pending: Boolean,
    failed: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val window = LocalWindowInfo.current
    val maxHeight = with(LocalDensity.current) { (window.containerSize.height * 0.75f).toDp() }
    val phase =
        if (pending) {
            "pending"
        } else if (failed) {
            "failed"
        } else {
            "confirm"
        }
    BasicAlertDialog(
        modifier = Modifier.padding(vertical = 24.dp).testTag("playback_reset_dialog"),
        onDismissRequest = { if (!pending) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !pending, dismissOnClickOutside = !pending),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.9f),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF373534),
        ) {
            SettingsFocusGroup(
                initialFocusKey = "取消",
                focusRequestKey = phase,
                requestedFocusKey =
                    if (pending) {
                        "playback_reset_pending"
                    } else if (failed) {
                        "恢复默认"
                    } else {
                        "取消"
                    },
            ) {
                Column(
                    modifier = Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "恢复本页播放设置默认？",
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        "将恢复画质、编码、帧率、倍速及记忆、播放结束动作、高级选项和自定义播放快捷键。" +
                            "\n登录、观看记录、独立连播开关、弹幕和字幕保留。当前播放不会被重启。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                    if (pending) {
                        Row(
                            modifier =
                                Modifier
                                    .testTag("playback_reset_pending")
                                    .settingsFocusItem("playback_reset_pending")
                                    .focusable()
                                    .semantics(
                                        mergeDescendants = true,
                                    ) { liveRegion = LiveRegionMode.Polite },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                            Text("正在恢复…", color = Color.White, fontSize = 14.sp)
                        }
                    }
                    if (failed) {
                        Text(
                            "恢复失败，请重试",
                            modifier =
                                Modifier.testTag("playback_reset_error").semantics {
                                    liveRegion =
                                        LiveRegionMode.Polite
                                },
                            color = Color(0xFFFFB2B2),
                            fontSize = 13.sp,
                        )
                    }
                    PlaybackResetButton("取消", "playback_reset_cancel", !pending, onDismiss)
                    PlaybackResetButton("恢复默认", "playback_reset_confirm", !pending, onConfirm)
                }
            }
        }
    }
}

@Composable
private fun PlaybackResetButton(
    label: String,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TvSurface(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(tag)
                .settingsFocusItem(label)
                .then(if (enabled) Modifier.touchClickable(onClick = onClick) else Modifier),
        enabled = enabled,
        onClick = { if (enabled) onClick() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.12f),
                contentColor = Color.White.copy(alpha = 0.92f),
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black,
            ),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            fontSize = 14.sp,
            lineHeight = 18.sp,
        )
    }
}
