package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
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

/** Real DataStore coverage for navigation-only changes, ordered writes and surviving shared flows. */
class NavigationTabsPrefsTest {
    private lateinit var directory: File
    private lateinit var store: DataStore<Preferences>
    private val storeJob = SupervisorJob()

    @BeforeEach
    fun setUp() {
        directory =
            kotlin.io.path
                .createTempDirectory("navigation-tabs")
                .toFile()
        store =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + storeJob),
                produceFile = { File(directory, "navigation.preferences_pb") },
            )
        resetPrefsAfterWrites()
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

    private fun initialize(values: MutablePreferences.() -> Unit = {}) =
        runBlocking {
            store.edit {
                it[PrefKeys.buvid] = "tabs-test-buvid"
                it[PrefKeys.buvid3] = "tabs-test-buvid3"
                it[PrefKeys.defaultDanmakuEnabled] = true
                values.invoke(it)
            }
            Prefs.init(store)
        }

    @Test
    fun `old installation keeps pins and startup without materializing a custom configuration`() =
        runBlocking {
            initialize {
                this[PrefKeys.firstHomeTopNavItem] = HomeTopNavItem.Popular.code
                this[PrefKeys.firstPersonalTopNavItem] = PersonalTopNavItem.History.ordinal
                this[PrefKeys.homeLeftNavItem] = LeftNaviItem.Personal.ordinal
            }
            assertThat(Prefs.tabConfiguration).isEqualTo(TabConfiguration())
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Popular)
            assertThat(Prefs.firstPersonalTopNavItem).isEqualTo(PersonalTopNavItem.History)
            assertThat(Prefs.homeLeftNavItem).isEqualTo(LeftNaviItem.Personal)
            assertThat(store.data.first().contains(PrefKeys.tabConfiguration)).isFalse()
        }

    @Test
    fun `all hidden configuration persists and keeps the same shared observer across restart`() =
        runBlocking<Unit> {
            initialize()
            val shared = Prefs.navigationTabsFlow
            repeat(42) { assertThat(Prefs.navigationTabsFlow).isSameInstanceAs(shared) }
            val configuration =
                TabConfiguration(
                    order = TabIds.all.reversed(),
                    hidden = TabIds.all.toSet(),
                ).normalized()
            Prefs.tabConfiguration = configuration
            assertThat(Prefs.tabConfiguration).isEqualTo(configuration)
            withTimeout(5_000) { shared.first { it.configuration == configuration } }
            awaitTabConfigurationStored(store, configuration.encode())
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.navigationTabsFlow).isSameInstanceAs(shared)
            assertThat(Prefs.tabConfiguration.visibleIds()).isEmpty()
            withTimeout(5_000) { shared.first { it.configuration == configuration } }
            Prefs.tabConfiguration = configuration.withVisibility("anime", true)
            val updated = withTimeout(5_000) { shared.first { it.configuration.visibleIds() == listOf("anime") } }
            assertThat(updated.homePin).isEqualTo(HomeTopNavItem.Dynamics)
            awaitTabConfigurationStored(store, updated.configuration.encode())
        }

    @Test
    fun `explicit home pin atomically updates custom home slots and survives real restart`() =
        runBlocking {
            val custom =
                TabConfiguration(order = listOf("live", "popular", "anime", "dynamics", "recommend"))
                    .withVisibility("dynamics", false)
            initialize { this[PrefKeys.tabConfiguration] = custom.encode() }
            val expected = custom.withHomePin(HomeTopNavItem.Recommend)
            Prefs.firstHomeTopNavItem = HomeTopNavItem.Recommend
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Recommend)
            assertThat(Prefs.tabConfiguration).isEqualTo(expected)
            val persisted = awaitHomePinStored(store, HomeTopNavItem.Recommend.code)
            assertThat(
                TabConfiguration.decode(requireNotNull(persisted[PrefKeys.tabConfiguration])),
            ).isEqualTo(expected)
            assertThat(expected.hidden).contains("dynamics")
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Recommend)
            assertThat(Prefs.tabConfiguration).isEqualTo(expected)
        }

    @Test
    fun `rapid configuration pin and reset writes preserve action order and other preferences`() =
        runBlocking {
            initialize {
                this[PrefKeys.firstPersonalTopNavItem] = PersonalTopNavItem.Favorite.ordinal
                this[PrefKeys.navigationStyle] = NavigationStyle.Side.code
                this[PrefKeys.uid] = 123L
                this[PrefKeys.defaultDanmakuOpacity] = 0.42f
            }
            val custom = TabConfiguration().moved(TabGroup.Content, "popular", -1).withVisibility("courses", true)
            Prefs.tabConfiguration = custom
            Prefs.firstHomeTopNavItem = HomeTopNavItem.Popular
            Prefs.resetTabConfiguration()
            val final = TabConfiguration(hidden = emptySet()).moved(TabGroup.Personal, "courses", -1)
            Prefs.tabConfiguration = final
            val disk = awaitTabConfigurationStored(store, final.encode())
            assertThat(disk[PrefKeys.firstHomeTopNavItem]).isEqualTo(HomeTopNavItem.Popular.code)
            assertThat(disk[PrefKeys.firstPersonalTopNavItem]).isEqualTo(PersonalTopNavItem.Favorite.ordinal)
            assertThat(disk[PrefKeys.navigationStyle]).isEqualTo(NavigationStyle.Side.code)
            assertThat(disk[PrefKeys.uid]).isEqualTo(123L)
            assertThat(disk[PrefKeys.defaultDanmakuOpacity]).isEqualTo(0.42f)
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.tabConfiguration).isEqualTo(final)
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Popular)
        }

    @Test
    fun `configuration reset removes only its key and preserves old personal pin`() =
        runBlocking {
            initialize {
                this[PrefKeys.tabConfiguration] = TabConfiguration(hidden = TabIds.all.toSet()).encode()
                this[PrefKeys.firstHomeTopNavItem] = HomeTopNavItem.Recommend.code
                this[PrefKeys.firstPersonalTopNavItem] = PersonalTopNavItem.Courses.ordinal
                this[PrefKeys.homeLeftNavItem] = LeftNaviItem.Live.ordinal
                this[PrefKeys.navigationStyle] = NavigationStyle.Side.code
                this[PrefKeys.uid] = 123L
                this[PrefKeys.defaultDanmakuOpacity] = 0.42f
            }
            val before = store.data.first().asMap()
            Prefs.firstPersonalTopNavItem = PersonalTopNavItem.History
            awaitPersonalPinStored(store, PersonalTopNavItem.History.ordinal)
            assertThat(Prefs.tabConfiguration.hidden).containsExactlyElementsIn(TabIds.all)
            Prefs.resetTabConfiguration()
            assertThat(Prefs.tabConfiguration).isEqualTo(TabConfiguration())
            val after = awaitTabConfigurationStored(store, null)
            assertThat(after.asMap()).isEqualTo(
                (before - PrefKeys.tabConfiguration) +
                    kotlin.Pair(PrefKeys.firstPersonalTopNavItem, PersonalTopNavItem.History.ordinal),
            )
            resetPrefsAfterWrites()
            Prefs.init(store)
            assertThat(Prefs.tabConfiguration).isEqualTo(TabConfiguration())
            assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Recommend)
            assertThat(Prefs.firstPersonalTopNavItem).isEqualTo(PersonalTopNavItem.History)
        }

    @Test
    fun `malformed stored configuration falls back without clearing unrelated preferences`() {
        initialize {
            this[PrefKeys.tabConfiguration] = "{not-json"
            this[PrefKeys.firstHomeTopNavItem] = HomeTopNavItem.Popular.code
            this[PrefKeys.uid] = 123L
        }
        assertThat(Prefs.tabConfiguration).isEqualTo(TabConfiguration())
        assertThat(Prefs.firstHomeTopNavItem).isEqualTo(HomeTopNavItem.Popular)
        assertThat(Prefs.uid).isEqualTo(123L)
    }
}
