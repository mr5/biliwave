package dev.frost819.newbv.app.ui.component.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.design.BiliControlDefaults
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign

/**
 * 胶囊设置行：标题在左，当前值或操作在右，说明在行下方。
 *
 * @param title 标题，也是当前作用域内的稳定焦点 key。
 * @param supportText 以“当前：”开头时作为右侧值，其它文字作为行下说明。
 * @param onClick 整行的真实设置操作。
 * @param trailingContent 尾部状态，不应再创建独立可聚焦开关。
 */
@Composable
fun SettingListItem(
    modifier: Modifier = Modifier,
    title: String,
    supportText: String,
    onClick: () -> Unit,
    trailingContent: @Composable (() -> Unit)? = null,
) {
    val currentValue = supportText.takeIf { it.startsWith("当前：") }?.removePrefix("当前：")
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Surface(
            modifier = modifier.fillMaxWidth().settingsFocusItem(title).touchClickable(onClick),
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(BiliWaveDesign.RowRadius)),
            scale = BiliControlDefaults.focusScale(),
            colors = BiliControlDefaults.colors(),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(
                            min = BiliWaveDesign.ControlHeight,
                        ).padding(
                            horizontal = BiliWaveDesign.ControlHorizontalPadding,
                            vertical = BiliWaveDesign.ControlVerticalPadding,
                        ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = title, modifier = Modifier.weight(1f), fontSize = 14.sp, lineHeight = 18.sp)
                when {
                    trailingContent != null -> trailingContent()
                    currentValue != null ->
                        Text(
                            text = currentValue,
                            modifier = Modifier.widthIn(max = 190.dp),
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.End,
                        )
                    else -> Icon(TvIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
        if (currentValue == null && supportText.isNotBlank()) {
            Text(
                text = supportText,
                modifier = Modifier.padding(horizontal = BiliWaveDesign.ControlHorizontalPadding, vertical = 2.dp),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = Color.White.copy(alpha = 0.43f),
            )
        }
    }
}
