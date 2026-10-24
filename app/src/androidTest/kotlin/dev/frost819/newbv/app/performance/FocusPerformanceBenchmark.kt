package dev.frost819.newbv.app.performance

import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import dev.frost819.newbv.core.focus.focusedBorder
import dev.frost819.newbv.core.focus.focusedScale
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 固定 24 张卡片、真实系统时钟的焦点性能基准；不使用 Compose 测试虚拟时钟。
 *
 * 通过 instrumentation 参数 benchmarkLabel 标记前后版本；每个场景预热 5000ms，
 * 采样 3000ms、重复三次。仅用于同设备同构建的比较，不代表视频解码或电视实测性能。
 */
@RunWith(AndroidJUnit4::class)
class FocusPerformanceBenchmark {
    @Test
    fun recordFocusScenarios() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val label = InstrumentationRegistry.getArguments().getString("benchmarkLabel", "unlabelled")
        listOf("static", "breathing", "navigation").forEach { name ->
            repeat(3) { iteration ->
                ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                    val requesters = List(24) { FocusRequester() }
                    val durations = mutableListOf<Long>()
                    val callbackThread = HandlerThread("focus-frame-metrics").apply { start() }
                    val callbackHandler = Handler(callbackThread.looper)
                    val listener =
                        Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
                            synchronized(durations) { durations.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION)) }
                        }
                    try {
                        scenario.onActivity { activity ->
                            activity.setContent {
                                MaterialTheme {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        repeat(4) { row ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                repeat(6) { column ->
                                                    val index = row * 6 + column
                                                    Box(
                                                        Modifier
                                                            .size(100.dp, 48.dp)
                                                            .focusRequester(requesters[index])
                                                            .focusedBorder(animate = name == "breathing")
                                                            .focusedScale()
                                                            .background(Color.DarkGray)
                                                            .focusable(),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    LaunchedEffect(Unit) { requesters.first().requestFocus() }
                                }
                            }
                        }
                        SystemClock.sleep(5_000)
                        var startCpu = 0L
                        scenario.onActivity { activity ->
                            activity.window.addOnFrameMetricsAvailableListener(listener, callbackHandler)
                            startCpu = Debug.threadCpuTimeNanos()
                        }
                        val start = SystemClock.elapsedRealtimeNanos()
                        if (name == "navigation") {
                            repeat(30) { step ->
                                scenario.onActivity { requesters[(step + 1) % requesters.size].requestFocus() }
                                SystemClock.sleep(100)
                            }
                        } else {
                            SystemClock.sleep(3_000)
                        }
                        var cpu = 0L
                        scenario.onActivity { activity ->
                            cpu = Debug.threadCpuTimeNanos() - startCpu
                            activity.window.removeOnFrameMetricsAvailableListener(listener)
                        }
                        val elapsed = SystemClock.elapsedRealtimeNanos() - start
                        val flushed = CountDownLatch(1)
                        callbackHandler.post { flushed.countDown() }
                        check(flushed.await(5, TimeUnit.SECONDS)) { "Frame metrics callback did not drain" }
                        val frames = synchronized(durations) { durations.toList() }
                        val result =
                            JSONObject()
                                .put("schemaVersion", 1)
                                .put("label", label)
                                .put("scenario", name)
                                .put("iteration", iteration + 1)
                                .put("warmupMs", 5_000)
                                .put("elapsedMs", elapsed / 1_000_000.0)
                                .put("mainThreadCpuMs", cpu / 1_000_000.0)
                                .put("processPssKb", Debug.getPss())
                                .put("frameTotalDurationNs", JSONArray(frames))
                        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "PERF_JSON=$result\n") })
                    } finally {
                        callbackThread.quitSafely()
                        callbackThread.join(5_000)
                    }
                }
            }
        }
    }
}
