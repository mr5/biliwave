package dev.frost819.newbv.app.remote

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

/** 当前应用的遥控入口；未提供时不注册窗口，测试和独立预览可安全使用基础组件。 */
internal val LocalAppRemoteController = staticCompositionLocalOf<AppRemoteController?> { null }

/** 只在本应用注册的可见窗口中分发按键，不调用系统输入注入、ADB或无障碍服务。 */
internal class AppRemoteKeyDispatcher(
    private val onDpadKey: () -> Unit = {},
    private val onAvailabilityChanged: () -> Unit,
) {
    private data class Target(
        val view: View,
        val contentView: View,
        val onBack: (() -> Unit)?,
    )

    private val targets = mutableListOf<Target>()

    /** 注册窗口根视图并监听窗口焦点；返回只注销本次注册的清理函数。 */
    fun register(
        view: View,
        onBack: (() -> Unit)? = null,
    ): () -> Unit {
        val target = Target(view.rootView, view, onBack)
        targets += target
        val observer = target.view.viewTreeObserver
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { onAvailabilityChanged() }
        observer.addOnWindowFocusChangeListener(listener)
        onAvailabilityChanged()
        return {
            targets.removeAll { it === target }
            if (observer.isAlive) observer.removeOnWindowFocusChangeListener(listener)
            onAvailabilityChanged()
        }
    }

    /** Activity、Dialog与Popup共用同一白名单，始终选择真正持有窗口焦点的目标。 */
    fun hasActiveWindow(): Boolean = activeView() != null

    /** 发送一次完整按下/抬起；未知命令或没有应用窗口时拒绝，不能控制系统主页或电源。 */
    fun dispatch(command: String): Boolean {
        val code =
            when (command) {
                "up" -> KeyEvent.KEYCODE_DPAD_UP
                "down" -> KeyEvent.KEYCODE_DPAD_DOWN
                "left" -> KeyEvent.KEYCODE_DPAD_LEFT
                "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
                "ok" -> KeyEvent.KEYCODE_DPAD_CENTER
                "back" -> KeyEvent.KEYCODE_BACK
                "playPause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                "menu" -> KeyEvent.KEYCODE_MENU
                else -> return false
            }
        val target = activeView() ?: return false
        onDpadKey()
        val backHandler =
            if (command == "back") {
                targets.asReversed().firstOrNull { it.view === target && it.onBack != null }?.onBack
            } else {
                null
            }
        val now = SystemClock.uptimeMillis()
        // Keep down/up on the same window so opening or closing a modal on down
        // cannot deliver its matching up as an extra action to a different window.
        // DecorView can consume synthetic Back for predictive-back bookkeeping without
        // delivering it to Compose. Start at its focused editor/Compose view instead.
        val keyTarget =
            if (command == "back") {
                val focused = target.findFocus()?.takeUnless { it === target }
                focused ?: targets.asReversed().first { it.view === target }.contentView
            } else {
                target
            }
        var handled = false
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val consumed =
                keyTarget.dispatchKeyEvent(
                    KeyEvent(
                        now,
                        SystemClock.uptimeMillis(),
                        action,
                        code,
                        0,
                        0,
                        KeyCharacterMap.VIRTUAL_KEYBOARD,
                        0,
                        0,
                        InputDevice.SOURCE_DPAD,
                    ),
                )
            handled = consumed || handled
        }
        // Physical Back reaches focused controls before Android's back dispatcher.
        // Player overlays consume it to hide themselves; only unhandled keys fall back.
        if (!handled) backHandler?.invoke()
        return true
    }

    private fun activeView(): View? =
        targets
            .asReversed()
            .firstOrNull {
                it.view.isAttachedToWindow && it.view.hasWindowFocus()
            }?.view
}

/** 注册当前Compose窗口，供网页遥控正确操作应用内Dialog和播放器Popup。 */
@Composable
internal fun RegisterAppRemoteWindow(onBack: (() -> Unit)? = null) {
    val controller = LocalAppRemoteController.current
    val view = LocalView.current
    val dialogOwner = (view.parent as? DialogWindowProvider)?.window?.callback as? OnBackPressedDispatcherOwner
    val dispatcher =
        dialogOwner?.onBackPressedDispatcher
            ?: LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val callback by rememberUpdatedState(onBack ?: dispatcher?.let { { it.onBackPressed() } })
    val hasBack = callback != null
    DisposableEffect(controller, view, hasBack) {
        val unregister =
            controller?.keyDispatcher?.register(
                view,
                if (hasBack) {
                    { callback?.invoke() }
                } else {
                    null
                },
            )
        onDispose { unregister?.invoke() }
    }
}
