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
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/** 验证真实磁盘编码、重启、旧安装回退，保持其他字幕偏好。 */
class SubtitleStylePrefsTest {
    private lateinit var directory: File
    private lateinit var store: DataStore<Preferences>
    private val storeJob = SupervisorJob()

    @BeforeEach
    fun setUp() {
        directory =
            kotlin.io.path
                .createTempDirectory("subtitle-style")
                .toFile()
        store =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + storeJob),
                produceFile = { File(directory, "style.preferences_pb") },
            )
        runBlocking {
            store.edit {
                it[PrefKeys.buvid] = "subtitle-style-test-buvid"
                it[PrefKeys.buvid3] = "subtitle-style-test-buvid3"
            }
        }
        resetPrefsAfterWrites()
        Prefs.init(store)
    }

    @AfterEach
    fun tearDown() =
        runBlocking<Unit> {
            try {
                resetPrefsAfterWrites()
            } finally {
                storeJob.cancelAndJoin()
                directory.deleteRecursively()
            }
        }

    @Test
    fun `old installation defaults to black white and unknown future style also falls back`() =
        runBlocking {
            assertThat(Prefs.defaultSubtitleStyle).isEqualTo(SubtitleStyle.BlackWhite)
            store.edit { it[PrefKeys.defaultSubtitleStyle] = "unsupported_future_style" }
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.defaultSubtitleStyle).isEqualTo(SubtitleStyle.BlackWhite)
            assertThat(SubtitleStyle.fromCode(null)).isEqualTo(SubtitleStyle.BlackWhite)
        }

    @Test
    fun `outline persists as stable code and restart retains all other subtitle appearance`() =
        runBlocking<Unit> {
            Prefs.defaultSubtitleBold = true
            Prefs.defaultSubtitleFontSize = 30
            Prefs.defaultSubtitleBackgroundOpacity = 0.65f
            Prefs.defaultSubtitleBottomPadding = 20
            Prefs.defaultSubtitleStyle = SubtitleStyle.Outline
            awaitSubtitleStyleStored(store, "outline") {
                it[PrefKeys.defaultSubtitleBold] == true &&
                    it[PrefKeys.defaultSubtitleFontSize] == 30 &&
                    it[PrefKeys.defaultSubtitleBackgroundOpacity] == 0.65f &&
                    it[PrefKeys.defaultSubtitleBottomPadding] == 20
            }
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.defaultSubtitleStyle).isEqualTo(SubtitleStyle.Outline)
            assertThat(Prefs.defaultSubtitleBold).isTrue()
            assertThat(Prefs.defaultSubtitleFontSize).isEqualTo(30)
            assertThat(Prefs.defaultSubtitleBackgroundOpacity).isEqualTo(0.65f)
            assertThat(Prefs.defaultSubtitleBottomPadding).isEqualTo(20)
            Prefs.defaultSubtitleStyle = SubtitleStyle.BlackWhite
            awaitSubtitleStyleStored(store, "black_white")
        }
}
