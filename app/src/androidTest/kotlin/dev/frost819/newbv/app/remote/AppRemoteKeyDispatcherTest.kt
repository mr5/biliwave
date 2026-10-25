package dev.frost819.newbv.app.remote

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.test.onNodeWithContentDescription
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
import dev.frost819.newbv.app.ui.component.player.LivePlayerController
import dev.frost819.newbv.core.interaction.InputMethod
import dev.frost819.newbv.core.interaction.InteractionTracker
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.danmaku.config.DanmakuState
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
        val tracker = InteractionTracker(InputMethod.Touch)
        val dispatcher = AppRemoteKeyDispatcher(onDpadKey = tracker::onDpadKey) {}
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
            assertThat(tracker.current).isEqualTo(InputMethod.DPad)
            tracker.onTouch()
            val before = events.toList()
            assertThat(dispatcher.dispatch("power")).isFalse()
            assertThat(dispatcher.dispatch("home")).isFalse()
            assertThat(tracker.current).isEqualTo(InputMethod.Touch)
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

    /** Unconsumed Back falls back once to the focused Popup callback after the native pair. */
    @Test
    fun unconsumedPopupBackFallsBackAfterRawPairWithoutInvokingActivity() {
        verifyFocusedBackCallback(isDialog = false)
    }

    /** An unconsumed native pair closes a Dialog through its callback, then restores Activity Back. */
    @Test
    fun unconsumedBackClosesActualDialogAndRestoresActivityCallback() {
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
            RecordingWindow(dispatcher, true, activityEvents, onBack = { activityBackCalls++ }, consumeBack = false) {
                activityRoot = it
            }
            if (showOverlay.value) {
                val dismiss = { showOverlay.value = false }
                val content: @Composable () -> Unit = {
                    RecordingWindow(
                        dispatcher,
                        true,
                        overlayEvents,
                        consumeBack = false,
                        onBack = {
                            overlayBackCalls++
                            if (isDialog) dismiss()
                        },
                    ) { overlayRoot = it }
                }
                if (isDialog) {
                    Dialog(
                        onDismissRequest = dismiss,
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
            val unregisterActivityAgain =
                dispatcher.register(requireNotNull(activityRoot), onBack = { activityBackCalls++ })
            assertThat(dispatcher.dispatch("back")).isTrue()
            assertThat(overlayBackCalls).isEqualTo(1)
            assertThat(activityBackCalls).isEqualTo(0)
            assertThat(activityEvents).isEmpty()
            assertThat(overlayEvents)
                .containsExactly(
                    KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_BACK,
                    KeyEvent.ACTION_UP to KeyEvent.KEYCODE_BACK,
                ).inOrder()
            unregisterActivityAgain()
            if (!isDialog) showOverlay.value = false
        }
        composeRule.waitUntil { activityRoot?.hasWindowFocus() == true }
        composeRule.runOnIdle {
            assertThat(requireNotNull(overlayRoot).isAttachedToWindow).isFalse()
            assertThat(dispatcher.dispatch("back")).isTrue()
            assertThat(activityBackCalls).isEqualTo(1)
            assertThat(overlayBackCalls).isEqualTo(1)
            assertThat(activityEvents)
                .containsExactly(
                    KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_BACK,
                    KeyEvent.ACTION_UP to KeyEvent.KEYCODE_BACK,
                ).inOrder()
            assertThat(overlayEvents).hasSize(2)
        }
    }

    /** The real live player consumes native Back to hide controls before a later Back exits playback. */
    @Test
    fun remoteBackHidesActualPlayerControlsBeforeActivityExitCallback() {
        val dispatcher = AppRemoteKeyDispatcher {}
        val events = mutableListOf<Pair<Int, Int>>()
        var activityBackCalls = 0
        var playerExitCalls = 0
        var windowRoot: View? = null
        composeRule.setContent {
            val root = LocalView.current.rootView
            val playerFocus = remember { FocusRequester() }
            DisposableEffect(root) {
                windowRoot = root
                val unregister = dispatcher.register(root, onBack = { activityBackCalls++ })
                onDispose { unregister() }
            }
            Box(
                Modifier.fillMaxSize().onPreviewKeyEvent {
                    events += it.nativeKeyEvent.action to it.nativeKeyEvent.keyCode
                    false
                },
            ) {
                LivePlayerController(
                    modifier = Modifier.fillMaxSize().focusRequester(playerFocus),
                    isPlaying = true,
                    isBuffering = false,
                    isError = false,
                    errorMessage = null,
                    title = "网页返回测试直播",
                    areaName = "游戏",
                    onlineCount = "100",
                    clock = 12 to 30,
                    danmakuEnabled = true,
                    danmakuState = DanmakuState(),
                    availableQualities = emptyList(),
                    currentQuality = 0,
                    availableLines = emptyList(),
                    currentLine = 0,
                    onBack = { playerExitCalls++ },
                    onPlayPause = {},
                    onRefresh = {},
                    onToggleDanmaku = {},
                    onQualityChange = {},
                    onLineChange = {},
                    onDanmakuSettingChange = {},
                    debugInfo = "",
                ) {}
            }
            LaunchedEffect(root) { playerFocus.requestFocus() }
        }
        composeRule.waitUntil { windowRoot?.hasWindowFocus() == true }
        composeRule.onNodeWithContentDescription("直播简介").assertIsDisplayed()
        composeRule.runOnIdle {
            assertThat(dispatcher.dispatch("back")).isTrue()
            assertThat(playerExitCalls).isEqualTo(0)
            assertThat(activityBackCalls).isEqualTo(0)
            assertThat(events)
                .containsExactly(
                    KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_BACK,
                    KeyEvent.ACTION_UP to KeyEvent.KEYCODE_BACK,
                ).inOrder()
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithContentDescription("直播简介").assertDoesNotExist()
        composeRule.runOnIdle {
            assertThat(dispatcher.dispatch("back")).isTrue()
            assertThat(playerExitCalls).isEqualTo(1)
            assertThat(activityBackCalls).isEqualTo(0)
            assertThat(events).hasSize(4)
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
                InteractionTracker(),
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
        consumeBack: Boolean = true,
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
                    consumeBack || it.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_BACK
                }.focusable(),
        )
        LaunchedEffect(root) { requester.requestFocus() }
    }
}
