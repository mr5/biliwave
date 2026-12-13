package dev.frost819.newbv.bilisubtitle

import dev.frost819.newbv.bilisubtitle.entity.BiliSubtitleItem
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import dev.frost819.newbv.bilisubtitle.entity.Timestamp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object SubtitleParser {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class BccDocument(
        val body: List<BiliSubtitleItem>,
    )

    /** 播放时需要区分解析失败和合法的空字幕。 */
    fun parseBcc(bcc: String): List<SubtitleItem> =
        json.decodeFromString<BccDocument>(bcc).body.map { cue ->
            require(cue.from >= 0 && cue.to >= cue.from) { "Invalid BCC interval" }
            SubtitleItem(Timestamp.fromBccString(cue.from), Timestamp.fromBccString(cue.to), cue.content)
        }

    fun fromBccString(bcc: String): List<SubtitleItem> =
        try {
            parseBcc(bcc)
        } catch (_: IllegalArgumentException) {
            emptyList()
        }

    fun fromSrtString(srt: String): List<SubtitleItem> =
        buildList {
            val lines = srt.removePrefix("\uFEFF").lineSequence().iterator()
            while (lines.hasNext()) {
                val first = lines.next().trim()
                if (first.isEmpty()) continue
                val interval = if (first.toIntOrNull() != null && lines.hasNext()) lines.next() else first
                val times = interval.split("-->", limit = 2)
                require(times.size == 2) { "Invalid SRT interval" }
                val content =
                    buildList {
                        while (lines.hasNext()) {
                            val line = lines.next()
                            if (line.isBlank()) break
                            add(line)
                        }
                    }
                add(
                    SubtitleItem(
                        from = Timestamp.fromSrtString(times.first().trim()),
                        to = Timestamp.fromSrtString(times.last().trim().substringBefore(' ')),
                        content = content.joinToString("\n"),
                    ),
                )
            }
        }
}
