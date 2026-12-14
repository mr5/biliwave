package dev.frost819.newbv.app.ui.navigation

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.testutil.IsolatedPrefsFixture
import dev.frost819.newbv.app.ui.component.ResumedBackHandler
import dev.frost819.newbv.app.ui.screen.settings.settingsScreen
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackDuringPopTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var preferences: IsolatedPrefsFixture
    private lateinit var nav: NavHostController
    private lateinit var dispatcher: OnBackPressedDispatcher
    private var homePresses = 0

    @Before fun setUp() {
        preferences = IsolatedPrefsFixture()
    }

    @After fun tearDown() {
        preferences.close()
    }

    private fun openChild(animated: Boolean) {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f, reduceMotion = !animated) {
                nav = rememberNavController()
                dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                GuardBackDuringPop(nav)
                NavHost(
                    nav,
                    startDestination = HomeRoute,
                    enterTransition = { if (animated) fadeIn(tween(700)) else EnterTransition.None },
                    exitTransition = { if (animated) fadeOut(tween(700)) else ExitTransition.None },
                ) {
                    composable<HomeRoute> { ResumedBackHandler { homePresses++ } }
                    settingsScreen(nav)
                }
            }
        }
        rule.runOnIdle { nav.navigate(SettingsRoute) }
        rule.runOnIdle { nav.navigate(TabConfigurationRoute) }
        rule.onNodeWithTag("tab_configuration_sorting").assertIsFocused()
    }

    @Test
    fun queuedBackEventsCannotSkipSettingsOrExitWhileReturningHome() {
        openChild(animated = true)
        rule.mainClock.autoAdvance = false
        rule.runOnIdle {
            dispatcher.onBackPressed()
            dispatcher.onBackPressed()
            assertThat(nav.currentDestination?.route).isEqualTo(SettingsRoute::class.qualifiedName)
        }
        rule.mainClock.advanceTimeBy(200)
        rule.runOnIdle {
            dispatcher.onBackPressed()
            dispatcher.onBackPressed()
        }
        rule.mainClock.autoAdvance = true
        rule.runOnIdle {
            assertThat(nav.currentDestination?.route).isEqualTo(SettingsRoute::class.qualifiedName)
            assertThat(homePresses).isEqualTo(0)
        }
        rule.onNodeWithTag("settings_category_AudioVideo").assertIsFocused()
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { dispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(200)
        rule.runOnIdle {
            dispatcher.onBackPressed()
            dispatcher.onBackPressed()
            assertThat(homePresses).isEqualTo(0)
        }
        rule.mainClock.autoAdvance = true
        rule.runOnIdle {
            assertThat(nav.currentDestination?.route).isEqualTo(HomeRoute::class.qualifiedName)
            dispatcher.onBackPressed()
            dispatcher.onBackPressed()
            assertThat(homePresses).isEqualTo(2)
        }
    }

    @Test
    fun withAnimationsDisabledTheNextPageAcceptsBackAsSoonAsItIsReady() {
        openChild(animated = false)
        rule.runOnIdle { dispatcher.onBackPressed() }
        rule.onNodeWithTag("settings_category_AudioVideo").assertIsFocused()
        rule.runOnIdle { dispatcher.onBackPressed() }
        rule.runOnIdle {
            assertThat(nav.currentDestination?.route).isEqualTo(HomeRoute::class.qualifiedName)
            assertThat(homePresses).isEqualTo(0)
        }
    }
}
