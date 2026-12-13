package dev.frost819.newbv.app.performance

import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.Window
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.mutableStateOf
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.screen.detail.VideoDetailCommentsRow
import dev.frost819.newbv.app.ui.screen.home.PopularContent
import dev.frost819.newbv.app.viewmodel.comment.CommentListState
import dev.frost819.newbv.app.viewmodel.comment.CommentSort
import dev.frost819.newbv.app.viewmodel.comment.CommentUiState
import dev.frost819.newbv.biliapi.entity.comment.Comment
import dev.frost819.newbv.biliapi.entity.rank.PopularSource
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 仅使用本地模拟数据，单独运行，避免与其他用例共享全局偏好或跟踪器。 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 24)
@OptIn(InternalComposeTracingApi::class)
class ScreenPerformanceBenchmark {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val label = InstrumentationRegistry.getArguments().getString("benchmarkLabel", "unlabelled")

    @Before
    fun requireIsolatedRun() {
        assumeTrue("Run separately with -e benchmarkLabel before/after", label != "unlabelled")
    }

    private fun report(
        name: String,
        iteration: Int,
        sample: JSONObject,
    ) {
        sample.put("scenario", name).put("label", label).put("iteration", iteration)
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "PERF_JSON=$sample\n") })
    }

    /** 冷 DataStore 主线程阻塞和到合成页面首次绘制的时间，不包含冷进程创建。 */
    @Test
    fun recordPreferences() {
        listOf("fresh", "upgrade", "current").forEach { name ->
            repeat(4) { iteration ->
                val file = File(instrumentation.targetContext.cacheDir, "perf-${System.nanoTime()}.preferences_pb")
                try {
                    if (name != "fresh") {
                        withStore(file) { store ->
                            runBlocking {
                                store.edit { prefs ->
                                    repeat(100) { prefs[stringPreferencesKey("fixture_$it")] = "sample" }
                                }
                            }
                            if (name == "current") Prefs.init(store)
                        }
                    }
                    withStore(file) { store ->
                        var start = 0L
                        var wait = 0L
                        instrumentation.runOnMainSync {
                            start = SystemClock.elapsedRealtimeNanos()
                            Prefs.init(store)
                            wait = SystemClock.elapsedRealtimeNanos() - start
                        }
                        val draw = CountDownLatch(1)
                        var elapsed = 0L
                        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                            scenario.onActivity { activity ->
                                val view = TextView(activity)
                                view.text = "本地测试"
                                view.viewTreeObserver.addOnDrawListener {
                                    if (draw.count > 0) {
                                        elapsed = SystemClock.elapsedRealtimeNanos() - start
                                        draw.countDown()
                                    }
                                }
                                activity.setContentView(view)
                            }
                            check(draw.await(10, TimeUnit.SECONDS))
                        }
                        if (iteration != 0) {
                            report(name, iteration, JSONObject().put("prefsWaitNs", wait).put("firstDrawNs", elapsed))
                        }
                    }
                } finally {
                    file.delete()
                }
            }
        }
    }

    private fun withStore(
        file: File,
        block: (DataStore<Preferences>) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        Prefs.resetForTesting()
        try {
            block(PreferenceDataStoreFactory.create(scope = scope) { file })
        } finally {
            runBlocking {
                Prefs.awaitPendingWrites()
                scope.coroutineContext[Job]?.cancelAndJoin()
            }
            Prefs.resetForTesting()
        }
    }

    /** 统计目标函数实际执行次数。使用方向键前进 15 次再返回。 */
    @Test
    fun recordScroll() {
        listOf("PopularVideoGrid", "VideoDetailCommentsRow").forEach { name ->
            repeat(3) { iteration ->
                ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                    val saver = FocusSaver(mutableStateOf(""))
                    val grid = name == "PopularVideoGrid"
                    val initial = if (grid) "popular_general_1000_0" else "comment_preview_1"
                    val cards =
                        List(120) {
                            VideoCardData(avid = 1000L + it, title = "视频 $it", cover = "", upName = "作者")
                        }
                    val comments = commentState(120)
                    scenario.onActivity { activity ->
                        activity.setContent {
                            BVTheme(density = 2f, reduceMotion = true) {
                                if (grid) {
                                    PopularContent(
                                        source = PopularSource.General,
                                        items = cards,
                                        isLoading = false,
                                        isError = false,
                                        hasMore = false,
                                        focusSaver = saver,
                                        onSelectSource = {},
                                        onLoadMore = {},
                                        onRefresh = {},
                                        onPlay = {},
                                        onDetail = {},
                                        onUp = {},
                                        onWatchLater = {},
                                    )
                                } else {
                                    VideoDetailCommentsRow(comments, {}, {}, saver)
                                }
                            }
                        }
                    }
                    SystemClock.sleep(4000)
                    scenario.onActivity { check(saver.focusRequesterFor(initial).requestFocus()) }
                    SystemClock.sleep(1000)
                    val sample = measureScroll(name, scenario, grid, saver, initial)
                    report(name, iteration + 1, sample)
                }
            }
        }
    }

    private fun measureScroll(
        name: String,
        scenario: ActivityScenario<ComponentActivity>,
        grid: Boolean,
        saver: FocusSaver,
        initial: String,
    ): JSONObject {
        val thread = HandlerThread("screen-frames").apply { start() }
        val handler = Handler(thread.looper)
        val frames = JSONArray()
        var dropped = 0
        val listener =
            Window.OnFrameMetricsAvailableListener { _, metrics, lost ->
                frames.put(metrics.getMetric(FrameMetrics.TOTAL_DURATION))
                dropped += lost
            }
        val counter = ExecutionCounter(name)
        var cpu = 0L
        try {
            val start = SystemClock.elapsedRealtimeNanos()
            scenario.onActivity {
                it.window.addOnFrameMetricsAvailableListener(listener, handler)
                Composer.setTracer(counter)
                cpu = Debug.threadCpuTimeNanos()
            }
            var reached = ""
            try {
                repeat(30) { step ->
                    val key =
                        when {
                            grid && step < 15 -> KeyEvent.KEYCODE_DPAD_DOWN
                            grid -> KeyEvent.KEYCODE_DPAD_UP
                            step < 15 -> KeyEvent.KEYCODE_DPAD_RIGHT
                            else -> KeyEvent.KEYCODE_DPAD_LEFT
                        }
                    scenario.onActivity {
                        it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                        it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                        if (step == 14) reached = saver.savedKeyValue()
                    }
                    SystemClock.sleep(120)
                }
            } finally {
                scenario.onActivity {
                    cpu = Debug.threadCpuTimeNanos() - cpu
                    Composer.setTracer(null)
                    it.window.removeOnFrameMetricsAvailableListener(listener)
                }
            }
            val elapsed = SystemClock.elapsedRealtimeNanos() - start
            val flushed = CountDownLatch(1)
            handler.post { flushed.countDown() }
            check(flushed.await(5, TimeUnit.SECONDS))
            check(reached != initial && saver.savedKeyValue() != reached) { "Focus did not move in both directions" }
            return JSONObject()
                .put("warmupMs", 5000)
                .put("elapsedMs", elapsed / 1_000_000.0)
                .put("mainThreadCpuMs", cpu / 1_000_000.0)
                .put("processPssKb", Debug.getPss())
                .put("targetExecutions", counter.count)
                .put("frameTotalDurationNs", frames)
                .put("droppedCallbacks", dropped)
        } finally {
            thread.quitSafely()
            thread.join(5000)
        }
    }

    private class ExecutionCounter(
        name: String,
    ) : CompositionTracer {
        private val prefix = if (name == "PopularVideoGrid") "home" else "detail"
        private val target = "dev.frost819.newbv.app.ui.screen.$prefix.$name "
        var count = 0

        override fun isTraceInProgress() = true

        override fun traceEventStart(
            key: Int,
            dirty1: Int,
            dirty2: Int,
            info: String,
        ) {
            if (info.startsWith(target)) count++
        }

        override fun traceEventEnd() = Unit
    }

    private fun comment(index: Int): Comment =
        Comment(
            rpid = index.toLong(),
            oid = 1L,
            type = 1,
            mid = index.toLong(),
            rootRpid = 0L,
            parentRpid = 0L,
            userName = "用户$index",
            avatar = "",
            level = 5,
            message = "第${index}条评论内容",
            pictures = emptyList(),
            ctime = 0L,
            likeCount = 0L,
            replyCount = 0,
            isLiked = false,
            isUp = false,
        )

    private fun commentState(count: Int = 5): CommentUiState =
        CommentUiState(
            aid = 1L,
            commentLists =
                mapOf(
                    CommentSort.Hot to
                        CommentListState(
                            comments = (1..count).map(::comment),
                            loaded = true,
                            hasMore = false,
                        ),
                ),
        )
}
