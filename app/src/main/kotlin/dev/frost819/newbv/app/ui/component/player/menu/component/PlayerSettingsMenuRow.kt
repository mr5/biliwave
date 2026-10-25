package dev.frost819.newbv.app.ui.component.player.menu.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.design.BiliControlDefaults
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign

/** 点播与直播共用的透明设置行；固定状态槽保证各类选项的标签和值始终对齐。 */
@Composable
@Suppress("LongParameterList")
internal fun PlayerSettingsMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    checked: Boolean? = null,
    submenu: Boolean = false,
    description: String? = null,
    onIncrement: (() -> Unit)? = null,
    onDecrement: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { checked?.let { selected = it } }
                .onPreviewKeyEvent { event ->
                    val adjust =
                        when (event.key) {
                            Key.DirectionUp -> onIncrement
                            Key.DirectionDown -> onDecrement
                            else -> null
                        }
                    when {
                        adjust != null -> {
                            if (event.type == KeyEventType.KeyDown) adjust()
                            true
                        }
                        event.key == Key.DirectionRight && submenu -> {
                            if (event.type == KeyEventType.KeyDown) onClick()
                            true
                        }
                        else -> false
                    }
                }.touchClickable(onClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(BiliWaveDesign.RowRadius)),
        colors = BiliControlDefaults.overlayColors(),
        scale = BiliControlDefaults.overlayScale(),
    ) {
        Column {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(BiliWaveDesign.OverlayRowHeight)
                        .padding(horizontal = BiliWaveDesign.OverlayRowPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.OverlayRowGap),
            ) {
                Box(
                    modifier = Modifier.size(BiliWaveDesign.OverlayMarkerSize).testTag("player_settings_row_marker"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked == true) {
                        Text(
                            "✓",
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontSize = BiliWaveDesign.OverlayLabelTextSize,
                                    lineHeight = BiliWaveDesign.OverlayLabelLineHeight,
                                ),
                        )
                    }
                }
                Text(
                    label,
                    modifier = Modifier.weight(1f).testTag("player_settings_row_label"),
                    style =
                        MaterialTheme.typography.labelLarge.copy(
                            fontSize = BiliWaveDesign.OverlayLabelTextSize,
                            lineHeight = BiliWaveDesign.OverlayLabelLineHeight,
                            fontWeight = FontWeight.Medium,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                value?.let {
                    Text(
                        it,
                        modifier =
                            Modifier
                                .widthIn(max = BiliWaveDesign.OverlayValueMaxWidth)
                                .testTag("player_settings_row_value"),
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontSize = BiliWaveDesign.OverlayDetailTextSize,
                                lineHeight = BiliWaveDesign.OverlayDetailLineHeight,
                            ),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier.size(BiliWaveDesign.OverlayArrowSize).testTag("player_settings_row_arrow"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (submenu) {
                        Icon(
                            TvIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(BiliWaveDesign.OverlayArrowSize),
                        )
                    }
                }
            }
            description?.let {
                Text(
                    it,
                    modifier =
                        Modifier
                            .padding(
                                start = BiliWaveDesign.OverlayLabelStart,
                                end = BiliWaveDesign.OverlayRowPadding,
                                bottom = BiliWaveDesign.OverlayDescriptionBottomPadding,
                            ).testTag("player_settings_row_description"),
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            fontSize = BiliWaveDesign.OverlayDetailTextSize,
                            lineHeight = BiliWaveDesign.OverlayDetailLineHeight,
                        ),
                )
            }
        }
    }
}

/** 播放器面板标题与设置行标签使用相同的左侧起点。 */
@Composable
internal fun PlayerSettingsMenuHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        title,
        modifier =
            modifier.padding(
                start = BiliWaveDesign.OverlayLabelStart,
                end = BiliWaveDesign.OverlayRowPadding,
                top = BiliWaveDesign.OverlayHeaderVerticalPadding,
                bottom = BiliWaveDesign.OverlayHeaderVerticalPadding,
            ),
        style =
            MaterialTheme.typography.labelSmall.copy(
                fontSize = BiliWaveDesign.OverlayHeaderTextSize,
                lineHeight = BiliWaveDesign.OverlayDetailLineHeight,
                fontWeight = FontWeight.Medium,
            ),
        color = Color.White.copy(alpha = 0.68f),
    )
}
