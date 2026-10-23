package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * [Prefs] 的单元测试。
 *
 * 验证偏好设置的默认值、读写、枚举映射、buvid 自动生成。
 * 使用临时文件创建真实 DataStore，不依赖 Android 环境。
 */
class PrefsTest {
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var tempDir: File
    private val storeJob = SupervisorJob()

    @BeforeEach
    fun setUp() {
        tempDir =
            kotlin.io.path
                .createTempDirectory(prefix = "prefs_test")
                .toFile()
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + storeJob),
                produceFile = { File(tempDir, "Test.preferences_pb") },
            )
        resetPrefsAfterWrites()
        Prefs.init(dataStore)
    }

    @AfterEach
    fun tearDown() =
        runBlocking<Unit> {
            try {
                resetPrefsAfterWrites()
            } finally {
                storeJob.cancelAndJoin()
                tempDir.deleteRecursively()
            }
        }

    // ===== 默认值测试 =====

    @Test
    fun `default isLogin is false`() {
        assertThat(Prefs.isLogin).isFalse()
    }

    @Test
    fun `default uid is zero`() {
        assertThat(Prefs.uid).isEqualTo(0L)
    }

    @Test
    fun `default sessData is empty`() {
        assertThat(Prefs.sessData).isEmpty()
    }

    @Test
    fun `default biliJct is empty`() {
        assertThat(Prefs.biliJct).isEmpty()
    }

    @Test
    fun `default incognitoMode is false`() {
        assertThat(Prefs.incognitoMode).isFalse()
    }

    @Test
    fun `default apiType is Web`() {
        assertThat(Prefs.apiType).isEqualTo(ApiType.Web)
    }

    @Test
    fun `default quality is HighestAvailable`() {
        assertThat(Prefs.defaultQuality).isEqualTo(Resolution.HighestAvailable)
    }

    @Test
    fun `empty and cleared preferences expose matching dark and highest defaults`() =
        runBlocking<Unit> {
            assertThat(Prefs.playbackSettingsSnapshot().defaultQuality).isEqualTo(Resolution.HighestAvailable)
            assertThat(Prefs.flowOf(PrefKeys.defaultQuality)?.value).isEqualTo(Resolution.HighestAvailable.code)
            withTimeout(5_000) { Prefs.themeModeFlow.first { it == ThemeMode.Dark } }
            Prefs.themeMode = ThemeMode.Light
            Prefs.defaultQuality = Resolution.R720P
            awaitPrefsWrites()
            Prefs.clear()
            assertThat(Prefs.defaultQuality).isEqualTo(Resolution.HighestAvailable)
            assertThat(Prefs.themeMode).isEqualTo(ThemeMode.Dark)
            assertThat(Prefs.playbackSettingsSnapshot().defaultQuality).isEqualTo(Resolution.HighestAvailable)
            withTimeout(5_000) { Prefs.themeModeFlow.first { it == ThemeMode.Dark } }
        }

    @Test
    fun `stored explicit themes and quality survive new defaults`() =
        runBlocking<Unit> {
            for (theme in listOf(ThemeMode.FollowSystem, ThemeMode.Light)) {
                Prefs.themeMode = theme
                Prefs.defaultQuality = Resolution.R1080P
                awaitPrefsWrites()
                Prefs.resetForTesting()
                Prefs.init(dataStore)
                assertThat(Prefs.themeMode).isEqualTo(theme)
                assertThat(Prefs.defaultQuality).isEqualTo(Resolution.R1080P)
                withTimeout(5_000) { Prefs.themeModeFlow.first { it == theme } }
            }
        }

    @Test
    fun `default videoCodec is AVC`() {
        assertThat(Prefs.defaultVideoCodec).isEqualTo(VideoCodec.AVC)
    }

    @Test
    fun `default audio is A192K`() {
        assertThat(Prefs.defaultAudio).isEqualTo(Audio.A192K)
    }

    @Test
    fun `default actionAfterPlay is PlayNext`() {
        assertThat(Prefs.actionAfterPlay).isEqualTo(ActionAfterPlay.PlayNext)
    }

    @Test
    fun `default playSpeed is X1`() {
        assertThat(Prefs.defaultPlaySpeed).isEqualTo(PlaySpeed.X1)
    }

    @Test
    fun `speed defaults include all six presets and keep memory disabled`() {
        assertThat(Prefs.commonPlaySpeeds).containsExactly(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).inOrder()
        assertThat(Prefs.rememberPlaySpeed).isFalse()
        assertThat(Prefs.lastPlaySpeed).isEqualTo(1f)
        assertThat(PlaySpeed.fromCode(5)).isEqualTo(PlaySpeed.X0_75)
        assertThat(PlaySpeed.fromCode(4)).isEqualTo(PlaySpeed.X2)
    }

    @Test
    fun `speed list and memory are normalized persisted and restored after restart`() =
        runBlocking {
            Prefs.commonPlaySpeeds = listOf(2f, 0.75f, 2f, Float.NaN, -1f, Float.POSITIVE_INFINITY, 9f)
            Prefs.rememberPlaySpeed = true
            Prefs.lastPlaySpeed = 1.75f
            assertThat(Prefs.commonPlaySpeeds).containsExactly(0.75f, 1f, 2f).inOrder()
            awaitAsyncWrite()
            assertThat(dataStore.data.first()[PrefKeys.commonPlaySpeeds]).isEqualTo("0.75,1.0,2.0")
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.commonPlaySpeeds).containsExactly(0.75f, 1f, 2f).inOrder()
            assertThat(Prefs.rememberPlaySpeed).isTrue()
            assertThat(Prefs.lastPlaySpeed).isEqualTo(1.75f)
            Prefs.commonPlaySpeeds = emptyList()
            Prefs.lastPlaySpeed = Float.NaN
            assertThat(Prefs.commonPlaySpeeds).containsExactly(1f)
            assertThat(Prefs.lastPlaySpeed).isEqualTo(1f)
            awaitAsyncWrite()
        }

    @Test
    fun `corrupt speed storage cannot remove normal speed or restore an invalid last value`() =
        runBlocking {
            dataStore.edit {
                it[PrefKeys.commonPlaySpeeds] = "invalid,NaN,Infinity,0,-1,9,0.75,0.75"
                it[PrefKeys.lastPlaySpeed] = Float.NEGATIVE_INFINITY
            }
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.commonPlaySpeeds).containsExactly(0.75f, 1f).inOrder()
            assertThat(Prefs.lastPlaySpeed).isEqualTo(1f)
        }

    @Test
    fun `default danmakuScale is 1_75`() {
        assertThat(Prefs.defaultDanmakuScale).isEqualTo(1.75f)
    }

    @Test
    fun `default danmakuOpacity is 0_7`() {
        assertThat(Prefs.defaultDanmakuOpacity).isEqualTo(0.7f)
    }

    @Test
    fun `default danmakuArea is 0_5`() {
        assertThat(Prefs.defaultDanmakuArea).isEqualTo(0.5f)
    }

    @Test
    fun `default danmakuMask is false`() {
        assertThat(Prefs.defaultDanmakuMask).isFalse()
    }

    @Test
    fun `default subtitleFontSize is 24`() {
        assertThat(Prefs.defaultSubtitleFontSize).isEqualTo(24)
    }

    @Test
    fun `default subtitleBackgroundOpacity is 0_4`() {
        assertThat(Prefs.defaultSubtitleBackgroundOpacity).isEqualTo(0.4f)
    }

    @Test
    fun `default subtitleBottomPadding is 12`() {
        assertThat(Prefs.defaultSubtitleBottomPadding).isEqualTo(12)
    }

    @Test
    fun `default showVideoInfo is true`() {
        assertThat(Prefs.showVideoInfo).isTrue()
    }

    @Test
    fun `default showPersistentSeek is false`() {
        assertThat(Prefs.showPersistentSeek).isFalse()
    }

    @Test
    fun `default density is 2f`() {
        assertThat(Prefs.density).isEqualTo(2f)
    }

    @Test
    fun `default homeLeftNavItem is Home`() {
        assertThat(Prefs.homeLeftNavItem).isEqualTo(LeftNaviItem.Home)
    }

    @Test
    fun `default firstHomeTopNavItem is Dynamics`() {
        assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Dynamics)
    }

    @Test
    fun `default firstPersonalTopNavItem is ToView`() {
        assertThat(Prefs.firstPersonalTopNavItem).isEqualTo(PersonalTopNavItem.ToView)
    }

    @Test
    fun `default showHotword is true`() {
        assertThat(Prefs.showHotword).isTrue()
    }

    @Test
    fun `default themeMode is Dark`() {
        assertThat(Prefs.themeMode).isEqualTo(ThemeMode.Dark)
    }

    @Test
    fun `default cacheThreshold is 0`() {
        assertThat(Prefs.cacheThreshold).isEqualTo(0)
    }

    @Test
    fun `default cacheAutoClean is true`() {
        assertThat(Prefs.cacheAutoClean).isTrue()
    }

    @Test
    fun `default crashReportEnabled is false`() {
        assertThat(Prefs.crashReportEnabled).isFalse()
    }

    @Test
    fun `default enableSoftwareVideoDecoder is false`() {
        assertThat(Prefs.enableSoftwareVideoDecoder).isFalse()
    }

    @Test
    fun `default enableFfmpegAudioRenderer is false`() {
        assertThat(Prefs.enableFfmpegAudioRenderer).isFalse()
    }

    @Test
    fun `default playerCustomShortcuts is empty`() {
        assertThat(Prefs.playerCustomShortcuts).isEmpty()
    }

    @Test
    fun `default tokenExpiredDate is epoch`() {
        assertThat(Prefs.tokenExpiredDate.time).isEqualTo(0L)
    }

    @Test
    fun `default danmakuTypes contains All Rolling Top Bottom`() {
        assertThat(Prefs.defaultDanmakuTypes).containsExactly(
            DanmakuType.All,
            DanmakuType.Rolling,
            DanmakuType.Top,
            DanmakuType.Bottom,
        )
    }

    // ===== 读写测试 =====

    @Test
    fun `write and read basic types`() =
        runBlocking {
            Prefs.isLogin = true
            Prefs.uid = 12345L
            Prefs.sessData = "test_sessdata"
            Prefs.biliJct = "test_bili_jct"
            Prefs.incognitoMode = true
            Prefs.density = 2.5f
            Prefs.cacheThreshold = 1000

            awaitAsyncWrite()

            assertThat(Prefs.isLogin).isTrue()
            assertThat(Prefs.uid).isEqualTo(12345L)
            assertThat(Prefs.sessData).isEqualTo("test_sessdata")
            assertThat(Prefs.biliJct).isEqualTo("test_bili_jct")
            assertThat(Prefs.incognitoMode).isTrue()
            assertThat(Prefs.density).isEqualTo(2.5f)
            assertThat(Prefs.cacheThreshold).isEqualTo(1000)
        }

    @Test
    fun `write and read enum types`() =
        runBlocking {
            Prefs.apiType = ApiType.App
            Prefs.defaultQuality = Resolution.R4K
            Prefs.defaultVideoCodec = VideoCodec.HEVC
            Prefs.defaultAudio = Audio.AHiRes
            Prefs.actionAfterPlay = ActionAfterPlay.Exit
            Prefs.defaultPlaySpeed = PlaySpeed.X2
            Prefs.themeMode = ThemeMode.Dark
            Prefs.homeLeftNavItem = LeftNaviItem.Search

            awaitAsyncWrite()

            assertThat(Prefs.apiType).isEqualTo(ApiType.App)
            assertThat(Prefs.defaultQuality).isEqualTo(Resolution.R4K)
            assertThat(Prefs.defaultVideoCodec).isEqualTo(VideoCodec.HEVC)
            assertThat(Prefs.defaultAudio).isEqualTo(Audio.AHiRes)
            assertThat(Prefs.actionAfterPlay).isEqualTo(ActionAfterPlay.Exit)
            assertThat(Prefs.defaultPlaySpeed).isEqualTo(PlaySpeed.X2)
            assertThat(Prefs.themeMode).isEqualTo(ThemeMode.Dark)
            assertThat(Prefs.homeLeftNavItem).isEqualTo(LeftNaviItem.Search)
        }

    @Test
    fun `write and read date type`() =
        runBlocking {
            val testDate = java.util.Date(1700000000000L)
            Prefs.tokenExpiredDate = testDate

            awaitAsyncWrite()

            assertThat(Prefs.tokenExpiredDate.time).isEqualTo(1700000000000L)
        }

    @Test
    fun `write and read danmaku types list`() =
        runBlocking {
            val types = listOf(DanmakuType.Top, DanmakuType.Bottom)
            Prefs.defaultDanmakuTypes = types

            awaitAsyncWrite()

            assertThat(Prefs.defaultDanmakuTypes).containsExactly(DanmakuType.Top, DanmakuType.Bottom)
        }

    @Test
    fun `write persists to DataStore and survives reinit`() =
        runBlocking {
            Prefs.uid = 99999L
            Prefs.isLogin = true
            awaitAsyncWrite()

            // 重置并重新初始化（模拟应用重启）
            resetPrefsAfterWrites()
            Prefs.init(dataStore)

            assertThat(Prefs.uid).isEqualTo(99999L)
            assertThat(Prefs.isLogin).isTrue()
        }

    // ===== buvid 自动生成测试 =====

    @Test
    fun `buvid is auto generated when missing`() {
        val buvid = Prefs.buvid
        assertThat(buvid).startsWith("XY")
        assertThat(buvid.length).isEqualTo(37)
    }

    @Test
    fun `buvid3 is auto generated when missing`() {
        val buvid3 = Prefs.buvid3
        assertThat(buvid3).endsWith("infoc")
    }

    @Test
    fun `custom buvid is preserved across reinit`() =
        runBlocking {
            Prefs.buvid = "custom_buvid_value"
            awaitAsyncWrite()

            resetPrefsAfterWrites()
            Prefs.init(dataStore)

            assertThat(Prefs.buvid).isEqualTo("custom_buvid_value")
        }

    // ===== init 约束测试 =====

    @Test
    fun `init throws when called twice without reset`() =
        runBlocking {
            try {
                Prefs.init(dataStore)
                assert(false) { "应该抛出 IllegalStateException" }
            } catch (e: IllegalStateException) {
                assertThat(e.message).contains("已经初始化")
            }
        }

    @Test
    fun `clear resets all prefs to defaults`() =
        runBlocking {
            Prefs.isLogin = true
            Prefs.uid = 999L
            Prefs.density = 5f
            awaitAsyncWrite()

            Prefs.clear()
            awaitAsyncWrite()

            assertThat(Prefs.isLogin).isFalse()
            assertThat(Prefs.uid).isEqualTo(0L)
            assertThat(Prefs.density).isEqualTo(2f)
        }

    // ===== flowOf 测试 =====

    @Test
    fun `flowOf returns StateFlow for existing key`() {
        val flow = Prefs.flowOf(PrefKeys.isLogin)
        assertThat(flow).isNotNull()
    }

    @Test
    fun `flowOf returns null for unregistered key`() {
        val unregisteredKey =
            androidx.datastore.preferences.core
                .booleanPreferencesKey("nonexistent_key")
        val flow = Prefs.flowOf(unregisteredKey)
        assertThat(flow).isNull()
    }

    // ===== 枚举安全解析测试 =====

    @Test
    fun `Resolution fromCode returns default for invalid`() {
        assertThat(Resolution.fromCode(99999)).isEqualTo(Resolution.HighestAvailable)
    }

    @Test
    fun `VideoCodec fromCode returns default for invalid`() {
        assertThat(VideoCodec.fromCode(99999)).isEqualTo(VideoCodec.AVC)
    }

    @Test
    fun `Audio fromCode returns default for invalid`() {
        assertThat(Audio.fromCode(99999)).isEqualTo(Audio.A192K)
    }

    @Test
    fun `ActionAfterPlay fromCode returns default for invalid`() {
        assertThat(ActionAfterPlay.fromCode(99999)).isEqualTo(ActionAfterPlay.PlayNext)
    }

    @Test
    fun `PlaySpeed fromCode returns default for invalid`() {
        assertThat(PlaySpeed.fromCode(99999)).isEqualTo(PlaySpeed.X1)
    }

    @Test
    fun `ApiType fromOrdinal returns default for invalid`() {
        assertThat(ApiType.fromOrdinal(99999)).isEqualTo(ApiType.Web)
    }

    @Test
    fun `LeftNaviItem fromOrdinal returns default for invalid`() {
        assertThat(LeftNaviItem.fromOrdinal(99999)).isEqualTo(LeftNaviItem.Home)
    }

    @Test
    fun `PersonalTopNavItem fromOrdinal returns default for invalid`() {
        assertThat(PersonalTopNavItem.fromOrdinal(99999)).isEqualTo(PersonalTopNavItem.ToView)
    }

    @Test
    fun `ThemeMode fromOrdinal returns default for invalid`() {
        assertThat(ThemeMode.fromOrdinal(99999)).isEqualTo(ThemeMode.Dark)
    }

    @Test
    fun `VideoCodec fromCodecString matches by prefix`() {
        assertThat(VideoCodec.fromCodecString("avc1.640028")).isEqualTo(VideoCodec.AVC)
        assertThat(VideoCodec.fromCodecString("hev1.1.6.L120.B0")).isEqualTo(VideoCodec.HEVC)
    }

    @Test
    fun `VideoCodec fromCodecString returns null for unknown`() {
        assertThat(VideoCodec.fromCodecString("unknown")).isNull()
    }

    @Test
    fun `VideoCodec fromCodecId returns AVC for unknown`() {
        assertThat(VideoCodec.fromCodecId(999)).isEqualTo(VideoCodec.AVC)
    }

    @Test
    fun `PlaySpeed fromSpeed matches correctly`() {
        assertThat(PlaySpeed.fromSpeed(1f)).isEqualTo(PlaySpeed.X1)
        assertThat(PlaySpeed.fromSpeed(2f)).isEqualTo(PlaySpeed.X2)
        assertThat(PlaySpeed.fromSpeed(0.5f)).isEqualTo(PlaySpeed.X0_5)
    }

    @Test
    fun `PlaySpeed fromSpeed returns X1 for invalid`() {
        assertThat(PlaySpeed.fromSpeed(999f)).isEqualTo(PlaySpeed.X1)
    }

    @Test
    fun `HomeTopNavItem fromCode handles invalid`() {
        assertThat(HomeTopNavItem.fromCode(999)).isEqualTo(HomeTopNavItem.Dynamics)
    }

    /**
     * 等待异步写入完成。
     *
     * Prefs 写入通过短任务链异步执行，以同链标记确认前面的实际任务已结束。
     */
    private suspend fun awaitAsyncWrite() {
        awaitPrefsWrites()
    }

    @Test
    fun `danmaku style defaults to normal weight and collision prevention`() {
        assertThat(Prefs.defaultDanmakuBold).isFalse()
        assertThat(Prefs.defaultDanmakuAllowOverlap).isFalse()
    }

    @Test
    fun `danmaku style flags are persisted in DataStore and can be disabled again`() =
        runBlocking {
            Prefs.defaultDanmakuBold = true
            Prefs.defaultDanmakuAllowOverlap = true
            awaitAsyncWrite()

            val enabled = dataStore.data.first()
            assertThat(enabled[PrefKeys.defaultDanmakuBold]).isTrue()
            assertThat(enabled[PrefKeys.defaultDanmakuAllowOverlap]).isTrue()

            Prefs.defaultDanmakuBold = false
            Prefs.defaultDanmakuAllowOverlap = false
            awaitAsyncWrite()

            val disabled = dataStore.data.first()
            assertThat(disabled[PrefKeys.defaultDanmakuBold]).isFalse()
            assertThat(disabled[PrefKeys.defaultDanmakuAllowOverlap]).isFalse()
        }

    @Test
    fun `subtitle automation and bold defaults preserve manual playback behavior`() {
        assertThat(Prefs.autoLoadSubtitles).isFalse()
        assertThat(Prefs.autoLoadAiSubtitles).isFalse()
        assertThat(Prefs.defaultSubtitleBold).isFalse()
    }

    @Test
    fun `subtitle automation bold and existing appearance survive a real DataStore restart`() =
        runBlocking {
            Prefs.autoLoadSubtitles = true
            Prefs.autoLoadAiSubtitles = true
            Prefs.defaultSubtitleBold = true
            Prefs.defaultSubtitleFontSize = 30
            Prefs.defaultSubtitleBackgroundOpacity = 0.7f
            Prefs.defaultSubtitleBottomPadding = 20
            awaitAsyncWrite()
            assertThat(dataStore.data.first()[PrefKeys.autoLoadSubtitles]).isTrue()
            assertThat(dataStore.data.first()[PrefKeys.autoLoadAiSubtitles]).isTrue()
            assertThat(dataStore.data.first()[PrefKeys.defaultSubtitleBold]).isTrue()
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.autoLoadSubtitles).isTrue()
            assertThat(Prefs.autoLoadAiSubtitles).isTrue()
            assertThat(Prefs.defaultSubtitleBold).isTrue()
            assertThat(Prefs.defaultSubtitleFontSize).isEqualTo(30)
            assertThat(Prefs.defaultSubtitleBackgroundOpacity).isEqualTo(0.7f)
            assertThat(Prefs.defaultSubtitleBottomPadding).isEqualTo(20)
        }

    @Test
    fun `frame rate filters default off to preserve all original playback sources`() {
        assertThat(Prefs.filterAbove60Fps).isFalse()
        assertThat(Prefs.filterAbove30Fps).isFalse()
    }

    @Test
    fun `independent frame rate filters persist through real datastore reinitialization`() =
        runBlocking {
            Prefs.filterAbove60Fps = true
            Prefs.filterAbove30Fps = true
            awaitAsyncWrite()
            assertThat(dataStore.data.first()[PrefKeys.filterAbove60Fps]).isTrue()
            assertThat(dataStore.data.first()[PrefKeys.filterAbove30Fps]).isTrue()
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.filterAbove60Fps).isTrue()
            assertThat(Prefs.filterAbove30Fps).isTrue()
            Prefs.filterAbove60Fps = false
            awaitAsyncWrite()
            assertThat(dataStore.data.first()[PrefKeys.filterAbove60Fps]).isFalse()
            assertThat(dataStore.data.first()[PrefKeys.filterAbove30Fps]).isTrue()
        }

    @Test
    fun `continuous source defaults allow all three sources without changing legacy action codes`() {
        assertThat(Prefs.continuousEpisodes).isTrue()
        assertThat(Prefs.continuousCollections).isTrue()
        assertThat(Prefs.continuousRecommendations).isTrue()
        assertThat(ActionAfterPlay.entries.map { it.code }).containsExactly(0, 1, 2, 3).inOrder()
    }

    @Test
    fun `continuous sources persist independently and never overwrite legacy completion action`() =
        runBlocking {
            Prefs.actionAfterPlay = ActionAfterPlay.Pause
            Prefs.continuousEpisodes = false
            Prefs.continuousCollections = true
            Prefs.continuousRecommendations = false
            awaitAsyncWrite()
            assertThat(dataStore.data.first()[PrefKeys.continuousEpisodes]).isFalse()
            assertThat(dataStore.data.first()[PrefKeys.continuousCollections]).isTrue()
            assertThat(dataStore.data.first()[PrefKeys.continuousRecommendations]).isFalse()
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.continuousEpisodes).isFalse()
            assertThat(Prefs.continuousCollections).isTrue()
            assertThat(Prefs.continuousRecommendations).isFalse()
            assertThat(Prefs.actionAfterPlay).isEqualTo(ActionAfterPlay.Pause)
            Prefs.continuousRecommendations = true
            awaitAsyncWrite()
            assertThat(Prefs.continuousEpisodes).isFalse()
            assertThat(Prefs.continuousCollections).isTrue()
            assertThat(Prefs.actionAfterPlay).isEqualTo(ActionAfterPlay.Pause)
        }

    @Test
    fun `appearance switches persist independently and preserve the original startup and pinned tabs`() =
        runBlocking {
            Prefs.homeLeftNavItem = LeftNaviItem.Search
            Prefs.firstHomeTopNavItem = HomeTopNavItem.Popular
            Prefs.firstPersonalTopNavItem = PersonalTopNavItem.History
            Prefs.navigationStyle = NavigationStyle.Side
            Prefs.showTabIcons = false
            Prefs.reduceMotion = true
            awaitAsyncWrite()
            val stored = dataStore.data.first()
            assertThat(stored[PrefKeys.navigationStyle]).isEqualTo(1)
            assertThat(stored[PrefKeys.showTabIcons]).isFalse()
            assertThat(stored[PrefKeys.reduceMotion]).isTrue()
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.navigationStyle).isEqualTo(NavigationStyle.Side)
            assertThat(Prefs.showTabIcons).isFalse()
            assertThat(Prefs.reduceMotion).isTrue()
            assertThat(Prefs.homeLeftNavItem).isEqualTo(LeftNaviItem.Search)
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Popular)
            assertThat(Prefs.firstPersonalTopNavItem).isEqualTo(PersonalTopNavItem.History)
            withTimeout(5_000) {
                assertThat(
                    Prefs.appearanceFlow.first { it == AppearancePreferences(NavigationStyle.Side, false, true) },
                ).isEqualTo(AppearancePreferences(NavigationStyle.Side, false, true))
            }
        }

    @Test
    fun `appearance observers share one flow and react without recreating the preferences store`() =
        runBlocking {
            val shared = Prefs.appearanceFlow
            assertThat(Prefs.appearanceFlow).isSameInstanceAs(shared)
            Prefs.navigationStyle = NavigationStyle.Side
            Prefs.showTabIcons = false
            Prefs.reduceMotion = true
            withTimeout(5_000) { shared.first { it == AppearancePreferences(NavigationStyle.Side, false, true) } }
            Prefs.showTabIcons = true
            val changed =
                withTimeout(5_000) { shared.first { it == AppearancePreferences(NavigationStyle.Side, true, true) } }
            assertThat(changed.navigationStyle).isEqualTo(NavigationStyle.Side)
            assertThat(changed.reduceMotion).isTrue()
            assertThat(Prefs.appearanceFlow).isSameInstanceAs(shared)
            awaitAsyncWrite()
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.appearanceFlow).isSameInstanceAs(shared)
            withTimeout(5_000) { shared.first { it == AppearancePreferences(NavigationStyle.Side, true, true) } }
            Prefs.reduceMotion = false
            val restored =
                withTimeout(5_000) { shared.first { it == AppearancePreferences(NavigationStyle.Side, true, false) } }
            assertThat(restored.reduceMotion).isFalse()
        }

    @Test
    fun `theme and density observers are reused and survive a preferences restart`() =
        runBlocking {
            val themes = Prefs.themeModeFlow
            val densities = Prefs.densityFlow
            repeat(42) {
                assertThat(Prefs.themeModeFlow).isSameInstanceAs(themes)
                assertThat(Prefs.densityFlow).isSameInstanceAs(densities)
            }
            Prefs.themeMode = ThemeMode.Dark
            Prefs.density = 2.5f
            withTimeout(5_000) { themes.first { it == ThemeMode.Dark } }
            withTimeout(5_000) { densities.first { it == 2.5f } }
            awaitAsyncWrite()
            resetPrefsAfterWrites()
            Prefs.init(dataStore)
            assertThat(Prefs.themeModeFlow).isSameInstanceAs(themes)
            assertThat(Prefs.densityFlow).isSameInstanceAs(densities)
            withTimeout(5_000) { themes.first { it == ThemeMode.Dark } }
            withTimeout(5_000) { densities.first { it == 2.5f } }
            Prefs.themeMode = ThemeMode.Light
            Prefs.density = 1.5f
            withTimeout(5_000) { themes.first { it == ThemeMode.Light } }
            withTimeout(5_000) { densities.first { it == 1.5f } }
            assertThat(themes.value).isEqualTo(ThemeMode.Light)
            assertThat(densities.value).isEqualTo(1.5f)
        }
}
