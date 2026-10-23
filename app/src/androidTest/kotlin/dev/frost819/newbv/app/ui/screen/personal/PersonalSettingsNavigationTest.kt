package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.frost819.newbv.app.data.AccountUiState
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.navigation.HomeRoute
import dev.frost819.newbv.app.ui.screen.settings.settingsScreen
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 从侧栏底部进入真实 SettingsRoute，再通过系统返回恢复设置行与原栏目。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PersonalSettingsNavigationTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun bottomSettingsNavigatesAndBackRestoresFocusWithoutChangingSelectedSection() {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                val navController = rememberNavController()
                NavHost(navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        var selected by rememberSaveable { mutableStateOf(PersonalTopNavItem.Courses) }
                        val saver = rememberFocusSaver()
                        saver.RestoreFocus()
                        PersonalSidebar(
                            account = AccountUiState(isLogin = true, uid = 1, username = "测试用户"),
                            selectedTab = selected,
                            items = personalSectionsForPreference(PersonalTopNavItem.ToView),
                            focusSaver = saver,
                            navFocusRequester = remember { FocusRequester() },
                            onSelect = { selected = it },
                            onRefresh = {},
                            onAccountClick = {},
                            onEnterContent = { false },
                            onSettingsClick = navController::openPersonalSettings,
                            onFollowingClick = {},
                        )
                    }
                    settingsScreen(navController)
                }
            }
        }
        rule.onNodeWithText("我的课程").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithText("我的课程").performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithTag("personal_settings").assertIsFocused().assertIsDisplayed()
        rule.onNodeWithTag("personal_settings").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        rule.onNodeWithTag("settings_overview").assertIsDisplayed()
        pressBack()
        rule.waitUntil(5_000L) {
            runCatching {
                rule.onNodeWithTag("personal_settings").fetchSemanticsNode().config[SemanticsProperties.Focused]
            }.getOrDefault(false)
        }
        rule.onNodeWithTag("personal_settings").assertIsFocused().assertIsDisplayed()
        rule.onNodeWithText("我的课程").assertIsSelected()
    }
}
