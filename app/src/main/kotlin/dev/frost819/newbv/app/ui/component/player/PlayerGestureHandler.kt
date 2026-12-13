package dev.frost819.newbv.app.ui.component.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 手势状态，用于驱动 [GestureTip] 覆盖层显示。
 *
 * @property isActive 手势是否正在执行中（用于显示提示）。
 * @property type 当前手势类型。
 * @property value 当前手势值（亮度百分比 0~1、音量百分比 0~100、倍速值或有符号的拖动毫秒数）。
 */
data class GestureTipState(
    val isActive: Boolean = false,
    val type: GestureTipType = GestureTipType.None,
    val value: Float = 0f,
)

/**
 * 手势提示类型。
 */
enum class GestureTipType {
    None,
    Brightness,
    Volume,
    Speed,
    Seek,
}

/**
 * 播放器手势回调。
 *
 * @param onSingleTap 单击：显示/隐藏控制器。
 * @param onDoubleTap 双击：播放/暂停。
 * @param onSeekDelta 水平拖拽 seek：正值快进、负值快退（毫秒增量）。
 * @param onBrightnessChange 亮度变化：deltaY > 0 增加亮度，< 0 降低亮度。
 * @param onVolumeChange 音量变化：deltaY > 0 增加音量，< 0 降低音量。
 * @param onUserInteraction 任意触摸交互（含被子组件消费的按钮点击），用于重置控制器自动隐藏倒计时。
 */
data class PlayerGestureCallbacks(
    val onSingleTap: () -> Unit,
    val onDoubleTap: () -> Unit,
    val onSeekDelta: (deltaMs: Long) -> Unit,
    val onBrightnessChange: (deltaY: Float) -> Unit,
    val onVolumeChange: (deltaY: Float) -> Unit,
    val onUserInteraction: () -> Unit = {},
)

@Composable
fun rememberGestureTipState(): MutableState<GestureTipState> = remember { mutableStateOf(GestureTipState()) }

@Composable
internal fun Modifier.playerControls(
    gestureTip: MutableState<GestureTipState>,
    onInteraction: () -> Unit,
    handleKey: (KeyEvent) -> Boolean,
    overlayVisible: Boolean,
    closeAll: () -> Unit,
    toggleInfo: () -> Unit,
    playPause: () -> Unit,
    totalDuration: () -> Long = { 0L },
    onSeek: (Long) -> Unit = {},
): Modifier {
    val context = LocalContext.current
    var brightness by remember { mutableFloatStateOf(-1f) }
    val callbacks =
        PlayerGestureCallbacks(
            onSingleTap = { if (overlayVisible) closeAll() else toggleInfo() },
            onDoubleTap = { if (overlayVisible) closeAll() else playPause() },
            onSeekDelta = onSeek,
            onBrightnessChange = { delta ->
                (context as? Activity)?.let {
                    brightness = adjustBrightness(it, delta, brightness)
                    gestureTip.value = GestureTipState(true, GestureTipType.Brightness, brightness)
                }
            },
            onVolumeChange = { delta ->
                (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.let {
                    val volume = adjustVolume(it, delta)
                    gestureTip.value = GestureTipState(true, GestureTipType.Volume, volume.toFloat())
                }
            },
            onUserInteraction = onInteraction,
        )
    return background(Color.Black)
        .onPreviewKeyEvent { event ->
            onInteraction()
            handleKey(event)
        }.focusable()
        .playerGestures(totalDuration, callbacks, gestureTip)
}

/** 等待第二次轻触，避免双击同时切换控制栏。手势协程随画面销毁，回调始终读取最新状态。 */
@Composable
fun Modifier.playerGestures(
    totalDuration: () -> Long,
    callbacks: PlayerGestureCallbacks,
    gestureTipState: MutableState<GestureTipState>,
): Modifier {
    val latest by rememberUpdatedState(callbacks)
    val duration by rememberUpdatedState(totalDuration)
    return pointerInput(Unit) {
        val timeout = viewConfiguration.doubleTapTimeoutMillis
        val longPress = viewConfiguration.longPressTimeoutMillis
        val slop = viewConfiguration.touchSlop
        coroutineScope {
            var pending: Job? = null
            var previousTime = 0L
            var previousPosition = Offset.Zero

            fun tap(
                time: Long,
                position: Offset,
            ) {
                if (pending?.isActive == true) {
                    pending?.cancel()
                    val nearby = (position - previousPosition).getDistance() <= 2 * slop
                    if (nearby && time - previousTime in 0..timeout) {
                        latest.onDoubleTap()
                        return
                    }
                    latest.onSingleTap()
                }
                previousTime = time
                previousPosition = position
                pending =
                    launch {
                        delay(timeout)
                        latest.onSingleTap()
                    }
            }

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                latest.onUserInteraction()
                if (down.isConsumed) return@awaitEachGesture
                val width = size.width.toFloat().coerceAtLeast(1f)
                var horizontal: Boolean? = null
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.singleOrNull()
                    if (change == null || change.isConsumed || change.id != down.id) break
                    val offset = change.position - down.position
                    if (!change.pressed) {
                        val short = change.uptimeMillis - down.uptimeMillis < longPress
                        if (short && horizontal == null && offset.getDistance() <= slop) {
                            tap(change.uptimeMillis, change.position)
                        }
                        change.consume()
                        break
                    }
                    if (!change.positionChanged()) continue
                    if (horizontal == null) {
                        if (offset.getDistance() <= slop) continue
                        horizontal = abs(offset.x) > abs(offset.y)
                    }
                    val delta = change.positionChange()
                    when {
                        horizontal -> {
                            val seek = (delta.x / width * duration() * 0.5f).toLong()
                            if (seek != 0L) {
                                latest.onSeekDelta(seek)
                                gestureTipState.value = GestureTipState(true, GestureTipType.Seek, seek.toFloat())
                            }
                        }
                        down.position.x < width / 2 -> latest.onBrightnessChange(-delta.y)
                        else -> latest.onVolumeChange(-delta.y)
                    }
                    change.consume()
                }
                if (horizontal != null) gestureTipState.value = GestureTipState()
            }
        }
    }
}

/**
 * 亮度调节辅助函数。
 *
 * 通过修改 Activity 窗口的 `screenBrightness` 控制亮度。
 *
 * @param activity 当前 Activity。
 * @param deltaY 垂直位移增量（正值增加亮度，负值降低亮度）。
 * @param currentBrightness 当前亮度值（0~1），-1 表示系统默认。
 * @return 调整后的亮度值（0~1）。
 */
fun adjustBrightness(
    activity: Activity,
    deltaY: Float,
    currentBrightness: Float,
): Float {
    val newBrightness =
        if (currentBrightness < 0) {
            0.5f + deltaY / 1000f
        } else {
            currentBrightness + deltaY / 1000f
        }
    val clamped = newBrightness.coerceIn(0.01f, 1f)
    val layoutParams = activity.window.attributes
    layoutParams.screenBrightness = clamped
    activity.window.attributes = layoutParams
    return clamped
}

/**
 * 音量调节辅助函数。
 *
 * @param audioManager 系统音频管理器。
 * @param deltaY 垂直位移增量（正值增加音量，负值降低音量）。
 * @return 调整后的音量百分比（0~100）。
 */
fun adjustVolume(
    audioManager: AudioManager,
    deltaY: Float,
): Int {
    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    val deltaSteps = (deltaY / 80f).toInt()
    val newVolume = (currentVolume + deltaSteps).coerceIn(0, maxVolume)
    audioManager.setStreamVolume(
        AudioManager.STREAM_MUSIC,
        newVolume,
        0,
    )
    return (newVolume.toFloat() / maxVolume.toFloat() * 100).toInt()
}
