package dev.frost819.newbv.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.network.RemotePairingStore
import dev.frost819.newbv.app.viewmodel.pgc.PgcTimelineViewModel
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.SeasonRepository
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar

/** 在设备上执行依赖 Java 库回补的生产路径，避免 JVM 测试掩盖旧系统缺失的方法。 */
@RunWith(AndroidJUnit4::class)
class AndroidCompatibilityTest {
    /** 校验时间表以设备本地自然日为准，允许调用期间跨过午夜。 */
    @Test
    fun timelineReadsLocalDay() {
        val auth = AuthRepository()
        val timeline = PgcTimelineViewModel(SeasonRepository(auth), auth)
        val before = Calendar.getInstance()
        val day = timeline.dateProvider()
        val after = Calendar.getInstance()
        val matchesLocalDay =
            listOf(before, after).any {
                it.get(Calendar.YEAR) == day.year && it.get(Calendar.DAY_OF_YEAR) == day.dayOfYear
            }
        assertThat(matchesLocalDay).isTrue()
    }

    /** 在内存中走完配对、节流更新、恢复和撤销，不接触真实设备凭据。 */
    @Test
    fun pairingPreservesUsageAndRevocation() {
        var now = 1_000L
        var saved: String? = null
        val store = RemotePairingStore(persist = { saved = it }, clock = { now })
        val token = store.remember(null, "test")
        now += 59_999L
        store.markUsed(token)
        assertThat(store.findDevice(token)?.lastUsedAt).isEqualTo(1_000L)
        now++
        store.markUsed(token)
        val restored = RemotePairingStore(saved)
        val device = requireNotNull(restored.findDevice(token))
        assertThat(device.lastUsedAt).isEqualTo(now)
        restored.remove(device.id)
        assertThat(restored.isAuthorized(token)).isFalse()
    }
}
