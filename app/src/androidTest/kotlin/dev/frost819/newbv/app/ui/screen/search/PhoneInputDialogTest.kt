package dev.frost819.newbv.app.ui.screen.search

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.network.RemotePairedDevice
import dev.frost819.newbv.app.remote.PhoneInputUiState
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 核查手机输入入口不提交搜索，配对弹窗焦点、固定书签网址与错误重试可用。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PhoneInputDialogTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun phone_entry_keeps_remote_keyboard_and_does_not_submit_or_change_text() {
        var opens = 0
        var searches = 0
        var edits = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                SearchInputColumn(
                    focusRequester = remember { FocusRequester() },
                    searchButtonModifier = Modifier,
                    imeVisible = false,
                    keyword = "中文 原有内容",
                    onKeywordChange = {
                        edits++
                        1L
                    },
                    onSearch = { searches++ },
                    onPhoneInput = { opens++ },
                )
            }
        }
        rule.onNodeWithTag("keyboard_search").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("keyboard_search").performKeyInput { pressKey(Key.DirectionLeft) }
        rule
            .onNodeWithTag("keyboard_phone")
            .assertIsFocused()
            .assertIsDisplayed()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithTag("keyboard_bottom_search").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("keyboard_bottom_search").performKeyInput { pressKey(Key.DirectionLeft) }
        rule
            .onNodeWithTag("keyboard_bottom_phone")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithTag("keyboard_search").assertIsDisplayed()
        rule.onNodeWithTag("keyboard_key_A").assertIsDisplayed()
        rule.onNodeWithTag("keyboard_system").assertIsDisplayed()
        rule.onNodeWithTag("keyboard_bottom_system").assertIsDisplayed()
        assertThat(opens).isEqualTo(2)
        assertThat(searches).isEqualTo(0)
        assertThat(edits).isEqualTo(0)
    }

    @Test
    fun paired_entry_shows_bookmark_url_code_and_accessible_close_without_leaking_key() {
        var closes = 0
        var refreshes = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                PhoneInputDialog(
                    state =
                        PhoneInputUiState(
                            url = "http://192.168.1.2:8278/input",
                            pairingUrl = "http://192.168.1.2:8278/pair/test-ephemeral-token",
                            pairingCode = "123456",
                        ),
                    onRefresh = { refreshes++ },
                    onDismiss = { closes++ },
                )
            }
        }
        rule.onNodeWithTag("phone_input_close").assertIsFocused().assertIsDisplayed()
        rule.onNodeWithText("http://192.168.1.2:8278/input").assertIsDisplayed()
        rule.onNodeWithText("配对码 123456").assertIsDisplayed()
        rule.onNodeWithTag("phone_input_refresh").assertIsDisplayed().performClick()
        rule.onNodeWithTag("phone_input_close").performClick()
        assertThat(refreshes).isEqualTo(1)
        assertThat(closes).isEqualTo(1)
    }

    @Test
    fun network_error_has_retry_and_close_without_showing_stale_qr() {
        var retries = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Light, density = 2f, reduceMotion = true) {
                PhoneInputDialog(
                    state = PhoneInputUiState(error = "无法开启手机输入，请检查电视网络或端口占用后重试"),
                    onRefresh = { retries++ },
                    onDismiss = {},
                )
            }
        }
        rule.onNodeWithTag("phone_input_error").assertIsDisplayed()
        rule.onNodeWithTag("phone_input_qr").assertDoesNotExist()
        rule.onNodeWithText("重试").assertIsDisplayed().performClick()
        assertThat(retries).isEqualTo(1)
    }

    @Test
    fun pairing_management_shows_models_and_removes_only_the_requested_device() {
        val state =
            mutableStateOf(
                PhoneInputUiState(
                    pairedDevices =
                        listOf(
                            RemotePairedDevice(
                                "one",
                                "我的 iPhone 16 Pro",
                                1_760_000_000_000,
                                lastUsedAt = 1_760_100_000_000,
                            ),
                            RemotePairedDevice("two", "Pixel 8 Pro · Chrome", 1_760_000_001_000),
                        ),
                ),
            )
        val removed = mutableListOf<String>()
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = true) {
                PhonePairingsDialog(
                    state.value,
                    onRemove = {
                        removed += it
                        state.value = state.value.copy(removingPairingId = it)
                    },
                    onDismiss = {},
                )
            }
        }
        rule.onNodeWithText("我的 iPhone 16 Pro").assertIsDisplayed()
        rule.onNodeWithText("Pixel 8 Pro · Chrome").assertIsDisplayed()
        rule.onNodeWithTag("pairing_last_used_one").assertTextContains("2025-", substring = true)
        rule.onNodeWithTag("pairing_last_used_two").assertTextEquals("最后使用：暂无记录")
        rule.onNodeWithTag("remove_pairing_one").performClick()
        rule.onNodeWithTag("remove_pairing_one").assertIsNotEnabled()
        rule.onNodeWithTag("remove_pairing_two").assertIsNotEnabled()
        assertThat(removed).containsExactly("one")
    }
}
