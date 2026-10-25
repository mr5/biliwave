package dev.frost819.newbv.app.remote

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.network.RemoteInputServer
import dev.frost819.newbv.app.network.RemotePairingStore
import dev.frost819.newbv.app.ui.component.design.BiliDialogSurface
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Provider

/** Exercise native app-window delivery without a server, device input injection, or account data. */
@RunWith(AndroidJUnit4::class)
class AppRemoteKeyDispatcherTest {
    /** Compose host used to create real Activity, Dialog and Popup window roots. */
    @get:Rule
    val composeRule = createComposeRule()

    /** A command emits one down/up pair; forbidden keys and disposed targets emit nothing. */
    @Test
    fun deliversCompleteKeyPairsAndRejectsForbiddenOrUnregisteredTargets() {
        val dispatcher = AppRemoteKeyDispatcher {}
        val registered = mutableStateOf(true)
        val events = mutableListOf<Pair<Int, Int>>()
        var root: View? = null
        composeRule.setContent {
            RecordingWindow(dispatcher, registered.value, events) { root = it }
        }
        composeRule.waitUntil { root?.hasWindowFocus() == true }
        composeRule.runOnIdle {
            val commands =
                listOf(
                    "up" to KeyEvent.KEYCODE_DPAD_UP,
                    "down" to KeyEvent.KEYCODE_DPAD_DOWN,
                    "left" to KeyEvent.KEYCODE_DPAD_LEFT,
                    "right" to KeyEvent.KEYCODE_DPAD_RIGHT,
                    "ok" to KeyEvent.KEYCODE_DPAD_CENTER,
                    "back" to KeyEvent.KEYCODE_BACK,
                )
            commands.forEach { (command, _) -> assertThat(dispatcher.dispatch(command)).isTrue() }
            assertThat(events)
                .containsExactlyElementsIn(
                    commands.flatMap { (_, code) ->
                        listOf(KeyEvent.ACTION_DOWN to code, KeyEvent.ACTION_UP to code)
                    },
                ).inOrder()
            val before = events.toList()
            assertThat(dispatcher.dispatch("power")).isFalse()
            assertThat(dispatcher.dispatch("home")).isFalse()
            assertThat(events).containsExactlyElementsIn(before).inOrder()
            registered.value = false
        }
        composeRule.runOnIdle {
            assertThat(dispatcher.hasActiveWindow()).isFalse()
            assertThat(dispatcher.dispatch("ok")).isFalse()
            // A detached view is never a fallback when no app window owns focus.
            val unregister = dispatcher.register(View(requireNotNull(root).context))
            assertThat(dispatcher.hasActiveWindow()).isFalse()
            assertThat(dispatcher.dispatch("back")).isFalse()
            unregister()
        }
    }

    /** A focused Dialog wins over a more recently registered Activity and unregisters on dismissal. */
    @Test
    fun dispatchesToFocusedDialogAndReturnsToActivityAfterDismissal() {
        verifyFocusedOverlay(isDialog = true)
    }

    /** A focusable Popup owns remote input while the Activity window has lost focus. */
    @Test
    fun dispatchesToFocusedPopupAndReturnsToActivityAfterDismissal() {
        verifyFocusedOverlay(isDialog = false)
    }

    /** Back invokes only the focused Popup callback, even if Activity registered more recently. */
    @Test
    fun focusedPopupBackCallbackDoesNotDispatchRawBackOrInvokeActivity() {
        verifyFocusedBackCallback(isDialog = false)
    }

    /** The callback closes a real Dialog and restores Activity Back without consuming a fake key. */
    @Test
    fun remoteBackClosesActualDialogAndRestoresActivityCallback() {
        verifyFocusedBackCallback(isDialog = true)
    }

    private fun verifyFocusedBackCallback(isDialog: Boolean) {
        val dispatcher = AppRemoteKeyDispatcher {}
        val showOverlay = mutableStateOf(false)
        val activityEvents = mutableListOf<Pair<Int, Int>>()
        val overlayEvents = mutableListOf<Pair<Int, Int>>()
        var activityRoot: View? = null
        var overlayRoot: View? = null
        var activityBackCalls = 0
        var overlayBackCalls = 0
        composeRule.setContent {
            RecordingWindow(dispatcher, true, activityEvents, onBack = { activityBackCalls++ }) {
                activityRoot = it
            }
            if (showOverlay.value) {
                val dismiss = { showOverlay.value = false }
                val content: @Composable () -> Unit = {
                    RecordingWindow(
                        dispatcher,
                        true,
                        overlayEvents,
                        onBack = {
                            overlayBackCalls++
                            if (isDialog) dismiss()
                        },
                    ) { overlayRoot = it }
                }
                if (isDialog) {
                    Dialog(onDismissRequest = dismiss, content = content)
                } else {
                    Popup(properties = PopupProperties(focusable = true), content = content)
                }
            }
        }
        composeRule.waitUntil { activityRoot?.hasWindowFocus() == true }
        composeRule.runOnIdle { showOverlay.value = true }
        composeRule.waitUntil { overlayRoot?.hasWindowFocus() == true && activityRoot?.hasWindowFocus() == false }
        composeRule.runOnIdle {
            val unregisterActivityAgain =
                dispatcher.register(requireNotNull(activityRoot), onBack = { activityBackCalls++ })
            assertThat(dispatcher.dispatch("back")).isTrue()
            assertThat(overlayBackCalls).isEqualTo(1)
            assertThat(activityBackCalls).isEqualTo(0)
            assertThat(activityEvents).isEmpty()
            assertThat(overlayEvents).isEmpty()
            unregisterActivityAgain()
            if (!isDialog) showOverlay.value = false
        }
        composeRule.waitUntil { activityRoot?.hasWindowFocus() == true }
        composeRule.runOnIdle {
            assertThat(requireNotNull(overlayRoot).isAttachedToWindow).isFalse()
            assertThat(dispatcher.dispatch("back")).isTrue()
            assertThat(activityBackCalls).isEqualTo(1)
            assertThat(overlayBackCalls).isEqualTo(1)
            assertThat(activityEvents).isEmpty()
            assertThat(overlayEvents).isEmpty()
        }
    }

    /** Legacy settings windows use their own dispatcher even with Android predictive Back. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun sharedLegacyDialogBackUsesItsOwnWindowDismissal() {
        val shown = mutableStateOf(true)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller =
            AppRemoteController(
                Provider<RemoteInputServer> { error("No network during window test") },
                Provider<RemotePairingStore> { error("No store during window test") },
                context,
            )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppRemoteController provides controller) {
                BVTheme {
                    Text("parent content")
                    if (shown.value) {
                        BasicAlertDialog(onDismissRequest = { shown.value = false }) {
                            BiliDialogSurface { Text("legacy settings window") }
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithText("legacy settings window").assertIsDisplayed()
        composeRule.waitUntil { controller.keyDispatcher.hasActiveWindow() }
        composeRule.runOnIdle { assertThat(controller.keyDispatcher.dispatch("back")).isTrue() }
        composeRule.waitUntil { !shown.value }
        composeRule.onNodeWithText("parent content").assertIsDisplayed()
    }

    private fun verifyFocusedOverlay(isDialog: Boolean) {
        val dispatcher = AppRemoteKeyDispatcher {}
        val showOverlay = mutableStateOf(false)
        val activityEvents = mutableListOf<Pair<Int, Int>>()
        val overlayEvents = mutableListOf<Pair<Int, Int>>()
        var activityRoot: View? = null
        var overlayRoot: View? = null
        composeRule.setContent {
            RecordingWindow(dispatcher, true, activityEvents) { activityRoot = it }
            if (showOverlay.value) {
                val content: @Composable () -> Unit = {
                    RecordingWindow(dispatcher, true, overlayEvents) { overlayRoot = it }
                }
                if (isDialog) {
                    Dialog(
                        onDismissRequest = {},
                        properties = DialogProperties(dismissOnBackPress = false),
                        content = content,
                    )
                } else {
                    Popup(
                        properties = PopupProperties(focusable = true, dismissOnBackPress = false),
                        content = content,
                    )
                }
            }
        }
        composeRule.waitUntil { activityRoot?.hasWindowFocus() == true }
        composeRule.runOnIdle { showOverlay.value = true }
        composeRule.waitUntil { overlayRoot?.hasWindowFocus() == true && activityRoot?.hasWindowFocus() == false }
        composeRule.runOnIdle {
            // Registration order alone must not override actual Android window focus.
            val unregisterActivityAgain = dispatcher.register(requireNotNull(activityRoot))
            assertThat(dispatcher.dispatch("ok")).isTrue()
            assertThat(activityEvents).isEmpty()
            assertThat(overlayEvents)
                .containsExactly(
                    KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.ACTION_UP to KeyEvent.KEYCODE_DPAD_CENTER,
                ).inOrder()
            unregisterActivityAgain()
            showOverlay.value = false
        }
        composeRule.waitUntil { activityRoot?.hasWindowFocus() == true }
        composeRule.runOnIdle {
            assertThat(requireNotNull(overlayRoot).isAttachedToWindow).isFalse()
            assertThat(dispatcher.dispatch("left")).isTrue()
            assertThat(activityEvents)
                .containsExactly(
                    KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.ACTION_UP to KeyEvent.KEYCODE_DPAD_LEFT,
                ).inOrder()
            assertThat(overlayEvents).hasSize(2)
        }
    }

    @Composable
    private fun RecordingWindow(
        dispatcher: AppRemoteKeyDispatcher,
        registered: Boolean,
        events: MutableList<Pair<Int, Int>>,
        onBack: (() -> Unit)? = null,
        onRoot: (View) -> Unit,
    ) {
        val root = LocalView.current.rootView
        val requester = remember { FocusRequester() }
        DisposableEffect(root, registered, onBack) {
            onRoot(root)
            val unregister = if (registered) dispatcher.register(root, onBack = onBack) else null
            onDispose { unregister?.invoke() }
        }
        Box(
            Modifier
                .size(80.dp)
                .focusRequester(requester)
                .onPreviewKeyEvent {
                    events += it.nativeKeyEvent.action to it.nativeKeyEvent.keyCode
                    true
                }.focusable(),
        )
        LaunchedEffect(root) { requester.requestFocus() }
    }
}
