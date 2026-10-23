package dev.frost819.newbv.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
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
import org.junit.jupiter.api.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** A disk value can already be visible while its caller's updateData acknowledgement is still in flight. */
class PrefsFixtureLifecycleTest {
    @Test
    fun `cleanup waits for acknowledged writes before cancelling old store and starting a fresh fixture`() =
        runBlocking<Unit> {
            val directory =
                kotlin.io.path
                    .createTempDirectory("prefs-lifecycle")
                    .toFile()
            val oldJob = SupervisorJob()
            val newJob = SupervisorJob()
            val oldDirectory = File(directory, "old").apply { check(mkdirs()) }
            val oldDisk =
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(Dispatchers.IO + oldJob),
                    produceFile = { File(oldDirectory, "prefs.preferences_pb") },
                )
            val newDisk =
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(Dispatchers.IO + newJob),
                    produceFile = { File(directory, "new.preferences_pb") },
                )
            val oldStore = AcknowledgementGateStore(oldDisk)
            try {
                oldDisk.edit { seedDefaults(it) }
                newDisk.edit { seedDefaults(it) }
                resetPrefsAfterWrites()
                Prefs.init(oldStore)
                oldStore.gateNextCommit.set(true)
                Prefs.defaultSubtitleStyle = SubtitleStyle.Outline
                withTimeout(5_000) { oldStore.committed.await() }
                assertThat(oldDisk.data.first()[PrefKeys.defaultSubtitleStyle]).isEqualTo("outline")

                val cleanup =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        awaitPrefsWrites()
                        Prefs.resetForTesting()
                        oldJob.cancelAndJoin()
                        check(oldDirectory.deleteRecursively())
                    }
                // The post-commit gate is deterministic: no sleep or assumption about IO scheduling.
                assertThat(cleanup.isCompleted).isFalse()
                assertThat(oldJob.isActive).isTrue()
                assertThat(oldDirectory.exists()).isTrue()
                oldStore.acknowledge.complete(Unit)
                withTimeout(5_000) { cleanup.await() }
                assertThat(oldJob.isCompleted).isTrue()
                assertThat(oldDirectory.exists()).isFalse()

                Prefs.init(newDisk)
                assertThat(Prefs.defaultSubtitleStyle).isEqualTo(SubtitleStyle.BlackWhite)
                Prefs.defaultSubtitleStyle = SubtitleStyle.BlackWhite
                awaitPrefsWrites()
                assertThat(newDisk.data.first()[PrefKeys.defaultSubtitleStyle]).isEqualTo("black_white")
            } finally {
                oldStore.acknowledge.complete(Unit)
                try {
                    resetPrefsAfterWrites()
                } finally {
                    oldJob.cancelAndJoin()
                    newJob.cancelAndJoin()
                    directory.deleteRecursively()
                }
            }
        }

    private fun seedDefaults(values: androidx.datastore.preferences.core.MutablePreferences) {
        values[PrefKeys.buvid] = "lifecycle-test-buvid"
        values[PrefKeys.buvid3] = "lifecycle-test-buvid3"
        values[PrefKeys.defaultDanmakuEnabled] = true
    }

    /** Only delays returning a real committed disk update; it does not simulate an AndroidX cancellation bug. */
    private class AcknowledgementGateStore(
        private val disk: DataStore<Preferences>,
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> = disk.data
        val gateNextCommit = AtomicBoolean(false)
        val committed = CompletableDeferred<Unit>()
        val acknowledge = CompletableDeferred<Unit>()

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = disk.updateData(transform)
            if (gateNextCommit.compareAndSet(true, false)) {
                committed.complete(Unit)
                acknowledge.await()
            }
            return updated
        }
    }
}
