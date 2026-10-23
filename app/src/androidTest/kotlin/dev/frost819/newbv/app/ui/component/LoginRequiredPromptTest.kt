package dev.frost819.newbv.app.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso.pressBack
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.navigation.HomeRoute
import dev.frost819.newbv.app.ui.navigation.LoginRoute
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Rule
import org.junit.Test

/** 登录提示的实际路由、遥控确认、触摸及跨导航焦点恢复回归。 */
@OptIn(ExperimentalTestApi::class)
class LoginRequiredPromptTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var navController: NavHostController
    private var windowInfo: WindowInfo? = null

    @Composable
    private fun Content() {
        windowInfo = LocalWindowInfo.current
        BVTheme {
            navController = rememberNavController()
            NavHost(navController, startDestination = HomeRoute) {
                composable<HomeRoute> {
                    val saver = rememberFocusSaver()
                    saver.RestoreFocus()
                    LoginRequiredPrompt(saver, "dynamics_login", navController::openLogin)
                }
                composable<LoginRoute> { Text("扫码登录测试页面") }
            }
        }
    }

    @Test
    fun dpadConfirmationOpensLoginAndBackRestoresEntryFocus() {
        rule.setContent { Content() }
        rule.waitUntil(5_000) { windowInfo?.isWindowFocused == true }
        rule.onNodeWithTag("dynamics_login").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("dynamics_login").assertIsFocused()
        rule.onNodeWithTag("dynamics_login").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText("扫码登录测试页面").assertIsDisplayed()
        rule.runOnIdle { assertThat(navController.currentDestination?.hasRoute<LoginRoute>()).isTrue() }
        pressBack()
        rule.waitUntil(5_000) {
            runCatching {
                rule.onNodeWithTag("dynamics_login").fetchSemanticsNode().config[SemanticsProperties.Focused]
            }.getOrDefault(false)
        }
        rule.onNodeWithTag("dynamics_login").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun touchClickOpensExistingLoginRoute() {
        rule.setContent { Content() }
        rule.onNodeWithText("请先登录").assertIsDisplayed()
        rule.onNodeWithTag("dynamics_login").performTouchInput { click() }
        rule.onNodeWithText("扫码登录测试页面").assertIsDisplayed()
        rule.runOnIdle { assertThat(navController.currentDestination?.hasRoute<LoginRoute>()).isTrue() }
    }
}
