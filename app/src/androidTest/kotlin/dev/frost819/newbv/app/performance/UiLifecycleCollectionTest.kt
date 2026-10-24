package dev.frost819.newbv.app.performance

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证整轮 UI 订阅采用的生命周期策略：后台停止收集，返回时取得最新状态。 */
@RunWith(AndroidJUnit4::class)
class UiLifecycleCollectionTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun stoppedUiUnsubscribesAndResumingDisplaysLatestValue() {
        val owner =
            object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry(this)
            }
        val flow = MutableStateFlow("初始")
        rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                val value by flow.collectAsStateWithLifecycle()
                BasicText(value)
            }
        }
        rule.waitUntil { flow.subscriptionCount.value == 1 }
        rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        rule.waitUntil { flow.subscriptionCount.value == 0 }
        rule.runOnIdle { flow.value = "后台更新" }
        rule.onNodeWithText("初始").assertExists()
        rule.runOnIdle { assertThat(flow.subscriptionCount.value).isEqualTo(0) }
        rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        rule.waitUntil { flow.subscriptionCount.value == 1 }
        rule.onNodeWithText("后台更新").assertExists()
        rule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.DESTROYED }
        rule.waitUntil { flow.subscriptionCount.value == 0 }
    }
}
