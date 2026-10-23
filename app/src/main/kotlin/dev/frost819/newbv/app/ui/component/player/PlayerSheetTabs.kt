package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.core.focus.touchClickable

/** 播放器底部信息面板的两个页面。 */
internal enum class PlayerSheetTab {
    Info,
    Episodes,
}

/**
 * 简介与选集共用的遥控胶囊；左右移动焦点即可切换，向下进入面板内容。
 *
 * [selectedFocusRequester] 绑定当前页标签，供切页和内容的向上键恢复焦点。
 */
@Composable
internal fun PlayerSheetTabs(
    selected: PlayerSheetTab,
    hasEpisodes: Boolean,
    onInfo: () -> Unit,
    onEpisodes: () -> Unit,
    modifier: Modifier = Modifier,
    selectedFocusRequester: FocusRequester? = null,
    contentFocusRequester: FocusRequester? = null,
    hasInfo: Boolean = true,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val tabs =
            buildList {
                if (hasInfo) add(PlayerSheetTab.Info)
                if (hasEpisodes) add(PlayerSheetTab.Episodes)
            }
        tabs.forEach { tab ->
            val isSelected = selected == tab
            val onSelect = if (tab == PlayerSheetTab.Info) onInfo else onEpisodes
            val focusModifier =
                if (isSelected && selectedFocusRequester != null) {
                    Modifier.focusRequester(selectedFocusRequester)
                } else {
                    Modifier
                }
            Surface(
                modifier =
                    focusModifier
                        .semantics { this.selected = isSelected }
                        .focusProperties {
                            if (contentFocusRequester != null) down = contentFocusRequester
                        }.onFocusChanged {
                            if (it.isFocused && !isSelected) onSelect()
                        }.touchClickable(onClick = onSelect),
                onClick = onSelect,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                colors =
                    ClickableSurfaceDefaults.colors(
                        containerColor =
                            if (isSelected) {
                                Color.White.copy(
                                    alpha = 0.19f,
                                )
                            } else {
                                Color.White.copy(alpha = 0.10f)
                            },
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
            ) {
                Text(
                    text = if (tab == PlayerSheetTab.Info) "简介" else "选集",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
