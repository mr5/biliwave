package dev.frost819.newbv.core.theme

import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 旧的本地调试资源也不能进入新构建。 */
class LocalUiFontsDeviceTest {
    @Test
    fun localFontAssetsAreExcluded() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        assertThat(assets.list("private_fonts").orEmpty().toList()).isEmpty()
    }
}
