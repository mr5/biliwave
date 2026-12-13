package dev.frost819.newbv.biliapi.http.util

import org.brotli.dec.BrotliInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

fun ByteArray.zlibCompress(): ByteArray {
    val output = ByteArrayOutputStream()
    DeflaterOutputStream(output).use { it.write(this) }
    return output.toByteArray()
}

fun ByteArray.zlibDecompress(limit: Int = 4 * 1024 * 1024): ByteArray {
    val inflater = Inflater()
    try {
        inflater.setInput(this)
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            require(count > 0 || inflater.finished()) { "Incomplete zlib stream" }
            require(count <= limit - output.size()) { "Decoded batch too large" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    } finally {
        inflater.end()
    }
}

fun ByteArray.brotliDecompress(limit: Int = 4 * 1024 * 1024): ByteArray {
    val output = ByteArrayOutputStream()
    BrotliInputStream(ByteArrayInputStream(this)).use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(count <= limit - output.size()) { "Decoded batch too large" }
            output.write(buffer, 0, count)
        }
    }
    return output.toByteArray()
}
