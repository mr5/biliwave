package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** 验证头图的真实来源、固定视口和跨导航边界的连续裁剪。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AccountBannerTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun headerAndSidebarUseSameUrlWithReferenceViewportDimensions() {
        val source = "https://example.com/real-account-banner.png"
        composeRule.setContent {
            Column {
                AccountBannerSlice(source, AccountBannerPart.Header, Modifier.testTag("header"))
                AccountBannerSlice(source, AccountBannerPart.Sidebar, Modifier.testTag("sidebar"))
            }
        }

        composeRule
            .onNodeWithTag("header")
            .assertWidthIsEqualTo(250.dp)
            .assertHeightIsEqualTo(62.dp)
            .assert(SemanticsMatcher.expectValue(AccountBannerSource, source))
        composeRule
            .onNodeWithTag("sidebar")
            .assertWidthIsEqualTo(250.dp)
            .assertHeightIsEqualTo(63.dp)
            .assert(SemanticsMatcher.expectValue(AccountBannerSource, source))
    }

    @Test
    fun sidebarContinuesTheSourceImageRatherThanRepeatingItsTop() {
        composeRule.setContent {
            Column {
                AccountBannerViewport(AccountBannerPart.Header, Modifier.testTag("header")) {
                    SourceGradient()
                }
                AccountBannerViewport(AccountBannerPart.Sidebar, Modifier.testTag("sidebar")) {
                    SourceGradient()
                }
            }
        }

        val header = composeRule.onNodeWithTag("header").captureToImage().toPixelMap()
        val sidebar = composeRule.onNodeWithTag("sidebar").captureToImage().toPixelMap()
        val headerLastPixel = header[header.width / 2, header.height - 1]
        val sidebarFirstPixel = sidebar[sidebar.width / 2, 0]

        assertThat(abs(headerLastPixel.red - sidebarFirstPixel.red)).isLessThan(0.02f)
        assertThat(abs(headerLastPixel.blue - sidebarFirstPixel.blue)).isLessThan(0.02f)
        assertThat(sidebar[sidebar.width / 2, sidebar.height - 1].blue).isGreaterThan(0.9f)
    }

    @Test
    fun absentSourceLeavesTheExistingGradientVisible() {
        composeRule.setContent {
            Column {
                AccountBannerSlice(null, AccountBannerPart.Header, Modifier.testTag("header"))
                AccountBannerSlice("", AccountBannerPart.Sidebar, Modifier.testTag("sidebar"))
            }
        }

        composeRule.onNodeWithTag("header").assertDoesNotExist()
        composeRule.onNodeWithTag("sidebar").assertDoesNotExist()
    }

    @Composable
    private fun SourceGradient() {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color.Red, Color.Blue)))
        }
    }
}
