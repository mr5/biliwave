package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Real temporary DataStore transactions with deterministic gates; no account or device store is accessed. */
class PlaybackSettingsResetTest {
    private lateinit var directory: File
    private lateinit var store: ControlledStore
    private val storeJob = SupervisorJob()

    @BeforeEach
    fun setUp() =
        runBlocking<Unit> {
            directory =
                kotlin.io.path
                    .createTempDirectory("playback-reset")
                    .toFile()
            val disk =
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(Dispatchers.IO + storeJob),
                    produceFile = { File(directory, "playback.preferences_pb") },
                )
            disk.edit {
                it[PrefKeys.buvid] = "reset-test-buvid"
                it[PrefKeys.buvid3] = "reset-test-buvid3"
                it[PrefKeys.defaultDanmakuEnabled] = true
            }
            store = ControlledStore(disk)
            Prefs.resetForTesting()
            Prefs.init(store)
            // Count only reset/setter transactions after the startup migration has completed.
            store.commits.clear()
        }

    @AfterEach
    fun tearDown() =
        runBlocking<Unit> {
            try {
                store.releaseGates()
                drainWrites()
            } finally {
                Prefs.resetForTesting()
                storeJob.cancelAndJoin()
                directory.deleteRecursively()
            }
        }

    private suspend fun drainWrites() {
        val drained = CompletableDeferred<Unit>()
        Prefs.launchPersist { drained.complete(Unit) }
        withTimeout(5_000) { drained.await() }
    }

    private fun changeEveryPlaybackSetting() {
        Prefs.defaultQuality = Resolution.R4K
        Prefs.defaultVideoCodec = VideoCodec.HEVC
        Prefs.filterAbove60Fps = true
        Prefs.filterAbove30Fps = true
        Prefs.defaultAudio = Audio.A64K
        Prefs.defaultPlaySpeed = PlaySpeed.X2
        Prefs.commonPlaySpeeds = listOf(3f, 1f, Float.NaN)
        Prefs.rememberPlaySpeed = true
        Prefs.lastPlaySpeed = 3f
        Prefs.actionAfterPlay = ActionAfterPlay.Exit
        Prefs.playerCustomShortcuts = "reset-test-custom-shortcuts"
        Prefs.enableSoftwareVideoDecoder = true
        Prefs.enableFfmpegAudioRenderer = true
        Prefs.showPlayerDebugInfo = true
        Prefs.autoSelectCdn = false
        Prefs.widevineProvisioning = "bilibili"
    }

    private fun encodedSnapshot(snapshot: PlaybackSettingsSnapshot): Map<Preferences.Key<*>, Any> =
        mapOf(
            kotlin.Pair(PrefKeys.defaultQuality, snapshot.defaultQuality.code),
            kotlin.Pair(PrefKeys.defaultVideoCodec, snapshot.defaultVideoCodec.ordinal),
            kotlin.Pair(PrefKeys.filterAbove60Fps, snapshot.filterAbove60Fps),
            kotlin.Pair(PrefKeys.filterAbove30Fps, snapshot.filterAbove30Fps),
            kotlin.Pair(PrefKeys.defaultAudio, snapshot.defaultAudio.code),
            kotlin.Pair(PrefKeys.defaultPlaySpeed, snapshot.defaultPlaySpeed.code),
            kotlin.Pair(PrefKeys.commonPlaySpeeds, snapshot.commonPlaySpeeds.joinToString(",")),
            kotlin.Pair(PrefKeys.rememberPlaySpeed, snapshot.rememberPlaySpeed),
            kotlin.Pair(PrefKeys.lastPlaySpeed, snapshot.lastPlaySpeed),
            kotlin.Pair(PrefKeys.actionAfterPlay, snapshot.actionAfterPlay.code),
            kotlin.Pair(PrefKeys.playerCustomShortcuts, snapshot.playerCustomShortcuts),
            kotlin.Pair(PrefKeys.enableSoftwareVideoDecoder, snapshot.enableSoftwareVideoDecoder),
            kotlin.Pair(PrefKeys.enableFfmpegAudioRenderer, snapshot.enableFfmpegAudioRenderer),
            kotlin.Pair(PrefKeys.showPlayerDebugInfo, snapshot.showPlayerDebugInfo),
            kotlin.Pair(PrefKeys.autoSelectCdn, snapshot.autoSelectCdn),
            kotlin.Pair(PrefKeys.widevineProvisioning, snapshot.widevineProvisioning),
        )

    @Test
    fun `Widevine settings retain the selected endpoint across restart`() =
        runBlocking<Unit> {
            assertThat(Prefs.widevineProvisioning).isEqualTo("auto")
            for (value in listOf("google_cn", "bilibili", "google", "https://example.org/provision", "auto")) {
                Prefs.widevineProvisioning = value
                drainWrites()
                Prefs.resetForTesting()
                Prefs.init(store)
                assertThat(Prefs.playbackSettingsSnapshot().widevineProvisioning).isEqualTo(value)
            }
        }

    @Test
    fun `automatic CDN selection defaults on and remembers an explicit opt out after restart`() =
        runBlocking<Unit> {
            assertThat(Prefs.autoSelectCdn).isTrue()
            assertThat(Prefs.playbackSettingsSnapshot().autoSelectCdn).isTrue()

            Prefs.autoSelectCdn = false
            drainWrites()
            assertThat(store.data.first()[PrefKeys.autoSelectCdn]).isFalse()

            Prefs.resetForTesting()
            Prefs.init(store)
            assertThat(Prefs.autoSelectCdn).isFalse()
            assertThat(Prefs.playbackSettingsSnapshot().autoSelectCdn).isFalse()
        }

    @Test
    fun `reset restores all playback defaults in one edit and survives preferences restart`() =
        runBlocking<Unit> {
            val defaults = Prefs.playbackSettingsSnapshot()
            val encodedDefaults = encodedSnapshot(defaults)
            changeEveryPlaybackSetting()
            drainWrites()
            val before = store.data.first().asMap()
            assertThat(playbackSettingsKeys).hasSize(16)
            encodedDefaults.forEach { (key, value) -> assertThat(before[key]).isNotEqualTo(value) }
            store.commits.clear()
            val restored = Prefs.resetPlaybackSettingsToDefaults().getOrThrow()
            assertThat(restored).isEqualTo(defaults)
            assertThat(restored.defaultQuality).isEqualTo(Resolution.HighestAvailable)
            assertThat(restored.autoSelectCdn).isTrue()
            assertThat(restored.widevineProvisioning).isEqualTo("auto")
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(defaults)
            assertThat(store.commits).hasSize(1)
            val disk = store.data.first()
            assertThat(disk.asMap().filterKeys { it in playbackSettingsKeys }).isEqualTo(encodedDefaults)
            assertThat(defaults.commonPlaySpeeds).contains(0.75f)
            Prefs.resetForTesting()
            Prefs.init(store)
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(defaults)
        }

    @Test
    fun `single reset transaction preserves every non playback key including navigation and future fields`() =
        runBlocking<Unit> {
            val defaults = Prefs.playbackSettingsSnapshot()
            val unknown = stringPreferencesKey("future_non_playback")
            store.edit { it[unknown] = "retain-future-field" }
            Prefs.uid = 123L
            Prefs.isLogin = true
            Prefs.navigationStyle = NavigationStyle.Side
            Prefs.tabConfiguration = TabConfiguration(hidden = TabIds.all.toSet())
            Prefs.firstHomeTopNavItem = HomeTopNavItem.Popular
            Prefs.firstPersonalTopNavItem = PersonalTopNavItem.History
            Prefs.continuousEpisodes = false
            Prefs.continuousCollections = false
            Prefs.continuousRecommendations = false
            Prefs.defaultDanmakuOpacity = 0.37f
            Prefs.defaultSubtitleFontSize = 33
            changeEveryPlaybackSetting()
            drainWrites()
            val before = store.data.first().asMap()
            val retained = before.filterKeys { it !in playbackSettingsKeys }
            store.commits.clear()
            Prefs.resetPlaybackSettingsToDefaults().getOrThrow()
            assertThat(store.commits).hasSize(1)
            val committed = store.commits.single().asMap()
            assertThat(committed.filterKeys { it !in playbackSettingsKeys }).isEqualTo(retained)
            assertThat(committed.filterKeys { it in playbackSettingsKeys }).isEqualTo(encodedSnapshot(defaults))
            assertThat(Prefs.uid).isEqualTo(123L)
            assertThat(Prefs.isLogin).isTrue()
            assertThat(Prefs.continuousEpisodes).isFalse()
            assertThat(Prefs.defaultDanmakuOpacity).isEqualTo(0.37f)
            assertThat(Prefs.defaultSubtitleFontSize).isEqualTo(33)
        }

    @Test
    fun `an older blocked setter cannot restore its value after the queued reset`() =
        runBlocking<Unit> {
            val defaults = Prefs.playbackSettingsSnapshot()
            val gate = store.gateNextUpdate()
            Prefs.defaultQuality = Resolution.R4K
            withTimeout(5_000) { gate.entered.await() }
            val reset = async(start = CoroutineStart.UNDISPATCHED) { Prefs.resetPlaybackSettingsToDefaults() }
            assertThat(Prefs.defaultQuality).isEqualTo(Resolution.R4K)
            gate.release.complete(Unit)
            assertThat(withTimeout(5_000) { reset.await() }.getOrThrow()).isEqualTo(defaults)
            drainWrites()
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(defaults)
            assertThat(store.data.first()[PrefKeys.defaultQuality]).isEqualTo(defaults.defaultQuality.code)
            assertThat(store.commits).hasSize(2)
        }

    @Test
    fun `later ordinary writes win in cache and disk while navigation keeps its own final intent`() =
        runBlocking<Unit> {
            changeEveryPlaybackSetting()
            drainWrites()
            val gate = store.gateNextUpdate()
            val reset = async(start = CoroutineStart.UNDISPATCHED) { Prefs.resetPlaybackSettingsToDefaults() }
            withTimeout(5_000) { gate.entered.await() }
            Prefs.lastPlaySpeed = 2.5f
            Prefs.defaultQuality = Resolution.R720P
            Prefs.tabConfiguration = TabConfiguration().moved(TabGroup.Content, "popular", -1)
            Prefs.firstHomeTopNavItem = HomeTopNavItem.Popular
            Prefs.resetTabConfiguration()
            val finalTabs = TabConfiguration(hidden = emptySet()).moved(TabGroup.Personal, "courses", -1)
            Prefs.tabConfiguration = finalTabs
            gate.release.complete(Unit)
            val restored = withTimeout(5_000) { reset.await() }.getOrThrow()
            assertThat(restored.lastPlaySpeed).isEqualTo(2.5f)
            assertThat(restored.defaultQuality).isEqualTo(Resolution.R720P)
            drainWrites()
            val disk = store.data.first()
            assertThat(Prefs.lastPlaySpeed).isEqualTo(2.5f)
            assertThat(Prefs.defaultQuality).isEqualTo(Resolution.R720P)
            assertThat(disk[PrefKeys.lastPlaySpeed]).isEqualTo(2.5f)
            assertThat(disk[PrefKeys.defaultQuality]).isEqualTo(Resolution.R720P.code)
            assertThat(Prefs.tabConfiguration).isEqualTo(finalTabs)
            assertThat(disk[PrefKeys.tabConfiguration]).isEqualTo(finalTabs.encode())
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Popular)
            assertThat(disk[PrefKeys.firstHomeTopNavItem]).isEqualTo(HomeTopNavItem.Popular.code)
        }

    @Test
    fun `failed disk reset leaves cache and disk unchanged and retry does not stall the write queue`() =
        runBlocking<Unit> {
            val defaults = Prefs.playbackSettingsSnapshot()
            changeEveryPlaybackSetting()
            drainWrites()
            val before = Prefs.playbackSettingsSnapshot()
            val diskBefore = store.data.first().asMap()
            store.failNextUpdate.set(true)
            val failure = Prefs.resetPlaybackSettingsToDefaults()
            assertThat(failure.exceptionOrNull()).isInstanceOf(IOException::class.java)
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(before)
            assertThat(store.data.first().asMap()).isEqualTo(diskBefore)
            Prefs.showPlayerDebugInfo = false
            drainWrites()
            assertThat(store.data.first()[PrefKeys.showPlayerDebugInfo]).isFalse()
            assertThat(Prefs.resetPlaybackSettingsToDefaults().getOrThrow()).isEqualTo(defaults)
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(defaults)
            assertThat(
                store.data
                    .first()
                    .asMap()
                    .filterKeys { it in playbackSettingsKeys },
            ).isEqualTo(encodedSnapshot(defaults))
        }

    @Test
    fun `cancelling the UI waiter does not interrupt an already queued disk and cache commit`() =
        runBlocking<Unit> {
            val defaults = Prefs.playbackSettingsSnapshot()
            changeEveryPlaybackSetting()
            drainWrites()
            val before = Prefs.playbackSettingsSnapshot()
            val gate = store.gateNextUpdate()
            store.commits.clear()
            val waiter = async(start = CoroutineStart.UNDISPATCHED) { Prefs.resetPlaybackSettingsToDefaults() }
            withTimeout(5_000) { gate.entered.await() }
            waiter.cancelAndJoin()
            assertThat(waiter.isCancelled).isTrue()
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(before)
            gate.release.complete(Unit)
            drainWrites()
            assertThat(Prefs.playbackSettingsSnapshot()).isEqualTo(defaults)
            assertThat(store.commits).hasSize(1)
            assertThat(
                store.data
                    .first()
                    .asMap()
                    .filterKeys { it in playbackSettingsKeys },
            ).isEqualTo(encodedSnapshot(defaults))
        }

    private class UpdateGate {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
    }

    /** Gate/failure affect only updateData; successful commits still use the real disk-backed store. */
    private class ControlledStore(
        private val disk: DataStore<Preferences>,
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> = disk.data
        val failNextUpdate = AtomicBoolean(false)
        val commits = CopyOnWriteArrayList<Preferences>()
        private val nextGate = AtomicReference<UpdateGate?>()
        private val gates = CopyOnWriteArrayList<UpdateGate>()

        fun gateNextUpdate(): UpdateGate =
            UpdateGate().also {
                check(nextGate.compareAndSet(null, it))
                gates += it
            }

        fun releaseGates() {
            gates.forEach { it.release.complete(Unit) }
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            nextGate.getAndSet(null)?.let {
                it.entered.complete(Unit)
                it.release.await()
            }
            if (failNextUpdate.getAndSet(false)) throw IOException("Injected reset store failure")
            return disk.updateData(transform).also { commits += it }
        }
    }
}
