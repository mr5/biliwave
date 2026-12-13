package dev.frost819.newbv.app.ui.component.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.design.BiliIconButton
import dev.frost819.newbv.core.theme.BiliWaveDesign
import kotlin.math.roundToInt

internal enum class ValueScale(
    val ticks: IntRange,
    private val divisor: Int,
    private val unit: String,
) {
    Opacity(0..100, 100, "%"),
    Area(10..100, 100, "%"),
    Font(50..400, 100, "%"),
    Speed(2..50, 10, "×"),
    SubtitleSize(8..48, 1, "sp"),
    Padding(0..48, 1, "dp"),
    ;

    fun tick(value: Float): Int = (value * divisor).roundToInt().coerceIn(ticks)

    fun value(tick: Int): Float = tick.toFloat() / divisor

    fun label(value: Float): String = format(tick(value))

    fun format(tick: Int): String = if (this == Speed) "${value(tick)}$unit" else "$tick$unit"

    fun move(
        tick: Int,
        direction: Int,
        repeats: Int,
    ): Int = (tick + direction * if (repeats >= 5) 5 else 1).coerceIn(ticks)
}

/** 保留原行及其焦点节点，仅在编辑时替换尾部内容并接管左右键。 */
@Composable
internal fun ValueEditor(
    scale: ValueScale,
    value: Float,
    onChange: (Float) -> Unit,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    compact: Boolean = false,
    row: @Composable (modifier: Modifier, onClick: () -> Unit, controls: (@Composable () -> Unit)?) -> Unit,
) {
    val focus = remember { FocusRequester() }
    var current by remember(scale, value, editing) { mutableIntStateOf(scale.tick(value)) }

    fun adjust(
        direction: Int,
        repeats: Int = 0,
    ) {
        val next = scale.move(current, direction, repeats)
        if (current == next) return
        current = next
        onChange(scale.value(next))
    }

    val modifier =
        Modifier
            .focusRequester(focus)
            .onFocusChanged { if (!it.isFocused && editing) onEditingChange(false) }
            .onPreviewKeyEvent { event ->
                if (!editing) return@onPreviewKeyEvent false
                val direction =
                    when (event.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                if (event.type == KeyEventType.KeyDown) adjust(direction, event.nativeKeyEvent.repeatCount)
                true
            }
    val controls: @Composable () -> Unit = {
        val textSize = if (compact) BiliWaveDesign.OverlayDetailTextSize else BiliWaveDesign.ControlTextSize
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 1.dp else BiliWaveDesign.ControlGap / 2),
        ) {
            BiliIconButton(
                modifier = Modifier.focusProperties { canFocus = false },
                onClick = { adjust(-1) },
                enabled = current > scale.ticks.first,
                compact = true,
            ) { Icon(Icons.Rounded.Remove, contentDescription = "减小") }
            Text(
                text = scale.format(current),
                modifier = Modifier.widthIn(min = if (compact) 27.dp else BiliWaveDesign.ControlHeight),
                style =
                    MaterialTheme.typography.labelLarge.copy(
                        fontSize = textSize,
                        lineHeight = BiliWaveDesign.ControlLineHeight,
                        fontFeatureSettings = "tnum",
                    ),
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            BiliIconButton(
                modifier = Modifier.focusProperties { canFocus = false },
                onClick = { adjust(1) },
                enabled = current < scale.ticks.last,
                compact = true,
            ) { Icon(Icons.Rounded.Add, contentDescription = "增大") }
        }
    }
    row(
        if (editing) modifier.testTag("value_editor") else modifier,
        {
            if (!editing) focus.requestFocus()
            onEditingChange(!editing)
        },
        if (editing) controls else null,
    )
}

@Composable
internal fun ValueSettingItem(
    title: String,
    scale: ValueScale,
    value: Float,
    supportText: String = "",
    onChange: (Float) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    BackHandler(enabled = editing) { editing = false }
    ValueEditor(scale, value, onChange, editing, { editing = it }) { modifier, toggle, controls ->
        SettingListItem(
            modifier = modifier,
            title = title,
            supportText = supportText,
            onClick = toggle,
            trailingContent = controls ?: { Text(scale.label(value), style = MaterialTheme.typography.bodyMedium) },
        )
    }
}
