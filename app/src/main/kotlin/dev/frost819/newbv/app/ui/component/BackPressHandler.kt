package dev.frost819.newbv.app.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.frost819.newbv.app.util.ToastUtils

/** 返回目标已挂载但仍在转场时，消费连发事件，避免触发下一层返回或首页退出计时。 */
@Composable
internal fun ResumedBackHandler(onBack: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    BackHandler {
        if (lifecycle.currentState == Lifecycle.State.RESUMED) onBack()
    }
}

/**
 * 双击返回退出/返回的状态持有器。
 *
 * 在 [intervalMs] 时间内按两次返回键才会触发 [onExit]，
 * 第一次按下时显示 [message] Toast 提示。
 *
 * 返回一个 lambda，既可用于 [BackHandler] 也可传递给子组件
 * （如播放器控制器的 D-Pad Back 键处理）。
 *
 * 典型用法：
 * ```kotlin
 * val handleBack = rememberDoublePressExit(
 *     onExit = { navController.popBackStack() },
 *     message = "再按一次退出播放",
 * )
 * BackHandler { handleBack() }
 * VideoPlayerController(onExit = handleBack, ...)
 * ```
 *
 * @param onExit 双击间隔内触发的退出动作。
 * @param message 第一次按下时显示的 Toast 文案。
 * @param intervalMs 双击间隔（毫秒），默认 3000。
 *
 * @param resetKey 页面或内容身份变化时废弃旧的退出计时。
 * @param consumeBack 更高优先级的回顶动作；消费后清空退出计时。
 * @return 返回键处理 lambda，内部管理计时器与 Toast。
 */
@Composable
fun rememberDoublePressExit(
    onExit: () -> Unit,
    message: String,
    intervalMs: Long = 3000L,
    resetKey: () -> Any? = { Unit },
    consumeBack: () -> Boolean = { false },
): () -> Unit {
    val context = LocalContext.current
    val state = remember(intervalMs) { DoublePressExitState(intervalMs) }
    val currentResetKey = rememberUpdatedState(resetKey)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentExit = rememberUpdatedState(onExit)
    val currentConsume = rememberUpdatedState(consumeBack)
    DisposableEffect(state, lifecycle) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) state.reset()
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            state.reset()
        }
    }
    return {
        state.updateContext(currentResetKey.value())
        if (currentConsume.value()) {
            state.reset()
        } else if (state.press(android.os.SystemClock.elapsedRealtime())) {
            currentExit.value()
        } else {
            ToastUtils.show(context, message)
        }
    }
}
