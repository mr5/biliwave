package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Wait for the real persistence task chain, rather than assuming a disk emission has acknowledged its writer. */
internal suspend fun awaitPrefsWrites() {
    val drained = CompletableDeferred<Unit>()
    Prefs.launchPersist { drained.complete(Unit) }
    withTimeout(5_000) { drained.await() }
}

/** Temporary stores must remain alive until their queued writes finish, including between simulated restarts. */
internal fun resetPrefsAfterWrites() =
    runBlocking<Unit> {
        awaitPrefsWrites()
        Prefs.resetForTesting()
    }

/** Verify real disk after its writer completes, avoiding DataStore 1.1.7 cold-collector race b/431787506. */
internal suspend fun awaitSubtitleStyleStored(
    store: DataStore<Preferences>,
    expected: String,
    matches: (Preferences) -> Boolean = { true },
): Preferences =
    awaitPreferenceWithDiagnostics(store, PrefKeys.defaultSubtitleStyle, expected, {
        Prefs.defaultSubtitleStyle.code
    }, matches)

/** Diagnose only the non-sensitive personal navigation pin; account and authentication keys cannot be inspected. */
internal suspend fun awaitPersonalPinStored(
    store: DataStore<Preferences>,
    expected: Int,
): Preferences =
    awaitPreferenceWithDiagnostics(store, PrefKeys.firstPersonalTopNavItem, expected, {
        Prefs.firstPersonalTopNavItem.ordinal
    })

/** Diagnose only the master Boolean, retaining the same five-second disk predicate after a same-store restart. */
internal suspend fun awaitDanmakuMasterStored(
    store: DataStore<Preferences>,
    expected: Boolean,
): Preferences =
    awaitPreferenceWithDiagnostics(store, PrefKeys.defaultDanmakuEnabled, expected, { Prefs.defaultDanmakuEnabled })

/** Home pin and custom-order transaction are checked against the real committed navigation snapshot. */
internal suspend fun awaitHomePinStored(
    store: DataStore<Preferences>,
    expected: Int,
): Preferences =
    awaitPreferenceWithDiagnostics(store, PrefKeys.firstHomeTopNavItem, expected, { Prefs.firstHomeTopNavItem.code })

/** A null expected value requires that reset actually removed the configuration key on disk. */
internal suspend fun awaitTabConfigurationStored(
    store: DataStore<Preferences>,
    expected: String?,
): Preferences =
    awaitPreferenceWithDiagnostics(store, PrefKeys.tabConfiguration, expected, { Prefs.tabConfiguration.encode() })

private suspend fun <T> awaitPreferenceWithDiagnostics(
    store: DataStore<Preferences>,
    key: Preferences.Key<T>,
    expected: T?,
    cached: () -> T?,
    matches: (Preferences) -> Boolean = { true },
): Preferences {
    require(key in diagnosticPreferenceKeys)
    // Capture the setter's task before adding the drain marker; inspecting the marker would hide its failure Result.
    val setterTail = prefsTestField("persistTail") as? Deferred<*>
    val matchedStoreAtStart = prefsTestField("dataStoreRef") === store
    val drained = CompletableDeferred<Unit>()
    Prefs.launchPersist { drained.complete(Unit) }
    var observed: T? = null
    return try {
        withTimeout(5_000) {
            val result = requireNotNull(setterTail) { "Missing setter persistence task" }.await()
            require(result is Result<*>) { "Unexpected setter persistence result" }
            result.getOrThrow()
            store.data.first {
                observed = it[key]
                observed == expected && matches(it)
            }
        }
    } catch (error: TimeoutCancellationException) {
        throw AssertionError(
            "Preference ${key.name}: expected=$expected cache=${cached()} disk=$observed " +
                "storeMatchedAtStart=$matchedStoreAtStart storeMatchedNow=${prefsTestField(
                    "dataStoreRef",
                ) === store} " +
                "setterTail=${describeSetterTail(setterTail)} persistenceDrainCompleted=${drained.isCompleted}",
            error,
        )
    }
}

private val diagnosticPreferenceKeys =
    setOf<Preferences.Key<*>>(
        PrefKeys.defaultSubtitleStyle,
        PrefKeys.firstPersonalTopNavItem,
        PrefKeys.defaultDanmakuEnabled,
        PrefKeys.firstHomeTopNavItem,
        PrefKeys.tabConfiguration,
    )

private fun prefsTestField(name: String): Any? =
    Prefs::class.java
        .getDeclaredField(name)
        .apply { isAccessible = true }
        .get(Prefs)

@OptIn(ExperimentalCoroutinesApi::class)
private fun describeSetterTail(tail: Deferred<*>?): String {
    if (tail == null) return "missing"
    val state = "completed=${tail.isCompleted},active=${tail.isActive},cancelled=${tail.isCancelled}"
    if (!tail.isCompleted) return "$state,result=pending"
    val completed = runCatching { tail.getCompleted() }
    val failure = completed.exceptionOrNull() ?: (completed.getOrNull() as? Result<*>)?.exceptionOrNull()
    return if (failure == null) {
        "$state,result=success"
    } else {
        "$state,failure=${failure.javaClass.name},message=${failure.message}"
    }
}
