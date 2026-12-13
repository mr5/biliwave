package dev.frost819.newbv.biliapi.http.util

import com.google.common.truth.Truth.assertThat
import okio.ByteString.Companion.decodeHex
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ZlibTest {
    @Test
    fun `brotli budget applies to the whole stream across decoder reads`() {
        // Brotli encoding of 8193 ASCII 'A' bytes, one byte past the first decoder buffer.
        val compressed = "1b0020f82582e2b14040f70200".decodeHex().toByteArray()
        assertThrows<IllegalArgumentException> { compressed.brotliDecompress(8192) }
        assertThat(compressed.brotliDecompress(8193)).isEqualTo(ByteArray(8193) { 'A'.code.toByte() })
    }

    @Test
    fun `incomplete or oversized streams are rejected without affecting the next batch`() {
        val original = ByteArray(32_768)
        val compressed = original.zlibCompress()
        assertThrows<IllegalArgumentException> { compressed.copyOf(compressed.size - 1).zlibDecompress() }
        assertThrows<IllegalArgumentException> { compressed.zlibDecompress(original.size - 1) }
        assertThat(compressed.zlibDecompress(original.size)).isEqualTo(original)
    }

    @Test
    fun `zlibCompress and zlibDecompress round-trip preserves data`() {
        val original = "Hello, World! This is a test string.".toByteArray()
        val compressed = original.zlibCompress()
        val decompressed = compressed.zlibDecompress()
        assertThat(decompressed).isEqualTo(original)
    }

    @Test
    fun `zlibCompress produces smaller output for repetitive data`() {
        val original = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa".toByteArray()
        val compressed = original.zlibCompress()
        assertThat(compressed.size).isLessThan(original.size)
    }

    @Test
    fun `zlibDecompress handles empty compressed data`() {
        val original = ByteArray(0)
        val compressed = original.zlibCompress()
        val decompressed = compressed.zlibDecompress()
        assertThat(decompressed).isEqualTo(original)
    }

    @Test
    fun `zlib round-trip with large data`() {
        val original = (1..1000).joinToString("").toByteArray()
        val compressed = original.zlibCompress()
        val decompressed = compressed.zlibDecompress()
        assertThat(decompressed).isEqualTo(original)
    }

    @Test
    fun `zlib round-trip with binary data`() {
        val original = ByteArray(256) { it.toByte() }
        val compressed = original.zlibCompress()
        val decompressed = compressed.zlibDecompress()
        assertThat(decompressed).isEqualTo(original)
    }
}
