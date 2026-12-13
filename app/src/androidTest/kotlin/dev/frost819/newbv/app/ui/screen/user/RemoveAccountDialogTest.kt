package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.Espresso.pressBack
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class RemoveAccountDialogTest {
    @get:Rule
    val compose = createComposeRule()
    private var confirmed = 0
    private var dismissed = 0

    private fun show(saving: Boolean = false) {
        compose.setContent {
            BVTheme(reduceMotion = true) {
                RemoveAccountDialog(
                    name = "测试账号",
                    current = true,
                    saving = saving,
                    errorMessage = null,
                    onDismiss = { dismissed++ },
                    onConfirm = { confirmed++ },
                )
            }
        }
    }

    @Test
    fun cancelHasFocusAndBackDoesNotConfirm() {
        show()
        compose.onNodeWithText("取消").assertIsFocused()
        pressBack()
        compose.runOnIdle {
            assertThat(dismissed).isEqualTo(1)
            assertThat(confirmed).isEqualTo(0)
        }
    }

    @Test
    fun rightAndCenterConfirmOnce() {
        show()
        compose.onNodeWithText("取消").performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("移除").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertThat(confirmed).isEqualTo(1) }
    }

    @Test
    fun pendingRemovalDisablesBothActions() {
        show(saving = true)
        compose.onNodeWithText("取消").assertIsNotEnabled()
        compose.onNodeWithText("正在移除").assertIsNotEnabled()
    }
}
