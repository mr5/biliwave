package dev.frost819.newbv.app.ui.component.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliIconButton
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

@Composable
internal fun ValueEditor(
    scale: ValueScale,
    value: Float,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var current by remember(scale, value) { mutableIntStateOf(scale.tick(value)) }

    fun adjust(
        direction: Int,
        repeats: Int = 0,
    ) {
        val next = scale.move(current, direction, repeats)
        if (current == next) return
        current = next
        onChange(scale.value(next))
    }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .onPreviewKeyEvent { event ->
                    val direction =
                        when (event.key) {
                            Key.DirectionLeft -> -1
                            Key.DirectionRight -> 1
                            else -> return@onPreviewKeyEvent false
                        }
                    if (event.type == KeyEventType.KeyDown) adjust(direction, event.nativeKeyEvent.repeatCount)
                    true
                },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BiliIconButton(
                modifier = Modifier.focusProperties { canFocus = false },
                onClick = { adjust(-1) },
                enabled = current > scale.ticks.first,
            ) { Icon(Icons.Rounded.Remove, contentDescription = "减小") }
            BiliButton(
                modifier = modifier.weight(1f).testTag("value_editor"),
                onClick = onDone,
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                Text(
                    text = scale.format(current),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
            BiliIconButton(
                modifier = Modifier.focusProperties { canFocus = false },
                onClick = { adjust(1) },
                enabled = current < scale.ticks.last,
            ) { Icon(Icons.Rounded.Add, contentDescription = "增大") }
        }
        Text("${scale.format(scale.ticks.first)} – ${scale.format(scale.ticks.last)}")
        Text("左右调节 · 确认完成")
    }
}

@Composable
internal fun ValueDialog(
    title: String,
    scale: ValueScale,
    value: Float,
    onDismiss: () -> Unit,
    onChange: (Float) -> Unit,
) {
    SettingsOptionsDialog(initialFocusKey = title, onDismiss = onDismiss) {
        SettingSectionTitle(title)
        ValueEditor(scale, value, onChange, onDismiss, Modifier.settingsFocusItem(title))
    }
}
