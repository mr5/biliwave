package dev.frost819.newbv.app.remote

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class RemoteNetworkTest {
    @Test
    fun `duplicate network events do not interrupt a session but loss and recovery rebind`() =
        runTest {
            val addresses = listOf("wifi", "wifi", null, null, "wifi", "ethernet")
            val current = addresses.iterator()
            val changes =
                List(addresses.size) { Unit }
                    .asFlow()
                    .addressChanges { current.next() ?: error("offline") }
                    .toList()
            assertThat(changes).containsExactly("wifi", null, "wifi", "ethernet").inOrder()
        }
}
