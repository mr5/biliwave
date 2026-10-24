package dev.frost819.newbv.app.viewmodel.ugc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.entity.ugc.UgcTypeV2
import dev.frost819.newbv.biliapi.entity.ugc.region.UgcFeedData
import dev.frost819.newbv.biliapi.entity.ugc.region.UgcFeedPage
import dev.frost819.newbv.biliapi.repositories.UgcRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import dev.frost819.newbv.app.viewmodel.ugc.baseline.UgcViewModel as BaselineViewModel

private const val MOCK_DELAY_MS = 250L
private const val SWITCHES_PER_ROUND = 10

/** 固定虚拟 IO 延迟下的请求/状态对照；不测墙钟、Compose 帧耗时或真实网络性能。 */
class UgcCategorySwitchBenchmarkTest {
    @Test
    fun `compare frozen baseline and production with three repeated warmed rounds`() =
        runTest {
            val output = Files.createTempDirectory("biliwave-ugc-switch-")
            val samples = mutableListOf<JsonObject>()
            val warmups = mutableListOf<JsonObject>()
            val root =
                generateSequence(Path.of("").toAbsolutePath()) { it.parent }
                    .first { Files.isDirectory(it.resolve("app/src/main/kotlin")) }
            val source = "app/src/main/kotlin/dev/frost819/newbv/app/viewmodel/ugc/UgcViewModel.kt"
            val testRoot = "app/src/test/kotlin/dev/frost819/newbv/app/viewmodel/ugc/"
            val metadata =
                buildJsonObject {
                    put("startedUtc", Instant.now().toString())
                    put("baselineCommit", "aaa7db9")
                    put("baselineOriginalSha256", "c572bf9180607ca7cf2312dcb846c7e6147c1a032d4548ce7c4ba761b3f61c79")
                    put("baselineFixtureSha256", sha256(root.resolve(testRoot + "baseline/UgcViewModelAaa7db9.kt")))
                    put("productionSha256", sha256(root.resolve(source)))
                    put("benchmarkSha256", sha256(root.resolve(testRoot + "UgcCategorySwitchBenchmarkTest.kt")))
                    put("javaVersion", System.getProperty("java.version"))
                    put("osName", System.getProperty("os.name"))
                    put("osArch", System.getProperty("os.arch"))
                    put("clock", "kotlinx-coroutines-test virtual milliseconds; no wall-clock measurements")
                    put("mockDelayMs", MOCK_DELAY_MS)
                    put("itemsPerCategory", 24)
                    put("switchesPerRound", SWITCHES_PER_ROUND)
                    put("warmupRoundsPerVariant", 1)
                    put("sampledRoundsPerVariant", 3)
                    put("precondition", "fresh VM; await Douga, Game, Douga before measured alternating switches")
                    put("deviceApkFramesCpuMemory", "not measured; JVM logic experiment only")
                }
            output.resolve("metadata.json").toFile().writeText(metadata.toString())
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            var outcome = "failed or interrupted"
            try {
                // One full disposable round warms mock/fixture setup; every round also primes both categories.
                for (round in 0..3) {
                    for (baseline in listOf(true, false)) {
                        val sample = measure(baseline, round)
                        if (round == 0) warmups += sample else samples += sample
                    }
                }
                val baselineSamples = samples.filter { it["variant"]!!.jsonPrimitive.content == "baseline" }
                val productionSamples = samples.filter { it["variant"]!!.jsonPrimitive.content == "production" }
                assertThat(baselineSamples.map { it["requestCount"]!!.jsonPrimitive.int })
                    .containsExactly(10, 10, 10)
                assertThat(productionSamples.map { it["requestCount"]!!.jsonPrimitive.int })
                    .containsExactly(0, 0, 0)
                assertThat(baselineSamples.map { it["emptyTransitions"]!!.jsonPrimitive.int })
                    .containsExactly(10, 10, 10)
                assertThat(productionSamples.map { it["emptyTransitions"]!!.jsonPrimitive.int })
                    .containsExactly(0, 0, 0)
                outcome = "passed"
            } finally {
                Dispatchers.resetMain()
                output.resolve("samples.json").toFile().writeText(JsonArray(samples).toString())
                output.resolve("warmups.json").toFile().writeText(JsonArray(warmups).toString())
                output.resolve("instrumentation.txt").toFile().writeText(
                    "Outcome: $outcome; full runner output must be captured separately.\n",
                )
                println("UGC_CATEGORY_SWITCH_BENCHMARK_OUTPUT=$output")
            }
        }

    private fun TestScope.measure(
        baseline: Boolean,
        round: Int,
    ): JsonObject {
        var requests = 0
        val repository = mockk<UgcRepository>()
        coEvery { repository.getRegionFeedRcmd(any(), any()) } coAnswers {
            requests++
            val type = firstArg<UgcTypeV2>()
            delay(MOCK_DELAY_MS)
            feed(type)
        }
        val lifecycle: ViewModel
        val switch: (UgcTypeV2) -> Unit
        val items: () -> List<UgcItem>
        if (baseline) {
            val vm = BaselineViewModel(repository)
            lifecycle = vm
            switch = vm::switchType
            items = { vm.uiState.value.items }
        } else {
            val vm = UgcViewModel(repository)
            lifecycle = vm
            switch = vm::switchType
            items = { vm.uiState.value.items }
        }
        try {
            advanceUntilIdle()
            switch(UgcTypeV2.Game)
            advanceUntilIdle()
            switch(UgcTypeV2.Douga)
            advanceUntilIdle()
            val preconditionRequests = requests
            var emptyTransitions = 0
            val steps =
                (0 until SWITCHES_PER_ROUND).map { index ->
                    val type = if (index % 2 == 0) UgcTypeV2.Game else UgcTypeV2.Douga
                    val started = testScheduler.currentTime
                    val requestStart = requests
                    val hadItems = items().isNotEmpty()
                    switch(type)
                    val emptyImmediately = items().isEmpty()
                    if (hadItems && emptyImmediately) emptyTransitions++
                    advanceUntilIdle()
                    val visibleMs = testScheduler.currentTime - started
                    check(items().map { it.aid } == feed(type).items.map { it.aid }) {
                        "Wrong category data in $type after switch $index"
                    }
                    buildJsonObject {
                        put("index", index)
                        put("type", type.name)
                        put("requestDelta", requests - requestStart)
                        put("emptyImmediatelyAfterSwitch", emptyImmediately)
                        put("correctDataVisibleVirtualMs", visibleMs)
                        put("items", items().size)
                    }
                }
            return buildJsonObject {
                put("round", round)
                put("variant", if (baseline) "baseline" else "production")
                put("preconditionRequests", preconditionRequests)
                put("requestCount", requests - preconditionRequests)
                put("emptyTransitions", emptyTransitions)
                put("steps", JsonArray(steps))
            }
        } finally {
            lifecycle.viewModelScope.cancel()
            advanceUntilIdle()
        }
    }

    private fun feed(type: UgcTypeV2) =
        UgcFeedData(
            hasNext = false,
            nextPage = UgcFeedPage(2),
            items =
                (0 until 24).map { index ->
                    UgcItem(
                        aid = (type.ordinal + 1) * 1_000L + index,
                        title = "local-$index",
                        cover = "",
                        author = "fixture",
                        authorMid = null,
                        play = 0,
                        danmaku = 0,
                        duration = 60,
                    )
                },
        )

    private fun sha256(path: Path): String =
        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).joinToString("") { "%02x".format(it) }
}
