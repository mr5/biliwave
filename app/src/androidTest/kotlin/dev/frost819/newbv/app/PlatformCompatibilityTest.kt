package dev.frost819.newbv.app

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.remote.activeInputNetwork
import dev.frost819.newbv.app.ui.screen.settings.content.InfoSetting
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 在真实系统服务上检查 Android 5 兼容分支与新版平台行为。 */
@RunWith(AndroidJUnit4::class)
class PlatformCompatibilityTest {
    @get:Rule
    val compose = createComposeRule()

    /** 旧系统使用屏幕真实尺寸，新系统仍以当前物理显示模式为准。 */
    @Test
    fun deviceInfoShowsScreenSizeAndRefreshRate() {
        compose.setContent { BVTheme { InfoSetting(onOpenMediaCodec = {}) } }
        compose.onNodeWithText("屏幕：", substring = true).assertIsDisplayed()
        compose.onNodeWithText("屏幕：无法读取").assertDoesNotExist()
        compose.onNodeWithText("fps", substring = true).assertIsDisplayed()
    }

    /** 遥控服务必须跟随默认连接，离线或旧系统无法唯一定位时不应绑定其他网卡。 */
    @Suppress("DEPRECATION")
    @Test
    fun phoneRemoteUsesActiveNetwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val selected = manager.activeInputNetwork()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            assertThat(selected).isEqualTo(manager.activeNetwork)
            return
        }
        val active = manager.activeNetworkInfo
        if (active?.isConnected != true) {
            assertThat(selected).isNull()
            return
        }
        val matching =
            manager.allNetworks.filter { network ->
                manager.getNetworkInfo(network)?.let { it.isConnected && it.type == active.type } == true
            }
        assertThat(selected).isEqualTo(matching.singleOrNull())
    }
}
