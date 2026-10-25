package dev.frost819.newbv.app.ui.component.player

import androidx.compose.ui.input.key.Key

/**
 * 点播与直播共用的默认上下键动作：上键呼出控制条，下键呼出简介或选集。
 *
 * 调用方先处理显式自定义快捷键和 KeyUp，并仅在没有可交互覆盖层时调用，
 * 以保留用户已有映射和覆盖层内部的方向导航。
 *
 * @return 是否消费本次默认方向键。
 */
internal fun handlePlayerVerticalKey(
    key: Key,
    onShowControlBar: () -> Unit,
    onShowDetails: () -> Unit,
): Boolean =
    when (key) {
        Key.DirectionUp -> {
            onShowControlBar()
            true
        }
        Key.DirectionDown -> {
            onShowDetails()
            true
        }
        else -> false
    }
