package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.first

/** Ordered, atomic settings upgrades. An absent version is the released unversioned format (0). */
internal object SettingsMigrations {
    const val CURRENT_VERSION = 1

    /** Complete all upgrades before Prefs publishes values; a failure leaves the original file intact. */
    suspend fun migrate(store: DataStore<Preferences>): Preferences {
        val initial = store.data.first()
        if (version(initial) == CURRENT_VERSION) return initial
        return store.updateData { current ->
            val upgraded = current.toMutablePreferences()
            var version = version(current)
            while (version < CURRENT_VERSION) {
                when (version) {
                    0 -> migrateUnversioned(upgraded)
                    else -> error("Missing settings migration")
                }
                version += 1
                upgraded[PrefKeys.storageVersion] = version
            }
            upgraded
        }
    }

    private fun version(preferences: Preferences): Int {
        val version = preferences[PrefKeys.storageVersion] ?: 0
        check(version in 0..CURRENT_VERSION) { "Unsupported settings format version: $version" }
        return version
    }

    private fun migrateUnversioned(preferences: MutablePreferences) {
        // Earlier releases already wrote the separate master without a storage version.
        if (preferences.contains(PrefKeys.defaultDanmakuEnabled)) return
        val types =
            preferences[PrefKeys.defaultDanmakuTypes]?.split(",")?.mapNotNull {
                it.toIntOrNull()?.let(DanmakuType.entries::getOrNull)
            } ?: DanmakuType.entries
        val enabled = types.isNotEmpty()
        preferences[PrefKeys.defaultDanmakuEnabled] = enabled
        preferences[PrefKeys.defaultDanmakuTypes] =
            (if (enabled) types else DanmakuType.entries).joinToString(",") { it.ordinal.toString() }
    }
}
