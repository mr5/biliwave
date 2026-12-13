package dev.frost819.newbv.bilisubtitle

import dev.frost819.newbv.bilisubtitle.entity.BiliSubtitle
import dev.frost819.newbv.bilisubtitle.entity.BiliSubtitleItem
import dev.frost819.newbv.bilisubtitle.entity.SrtSubtitleItem
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object SubtitleEncoder {
    private val json =
        Json {
            encodeDefaults = true
            explicitNulls = false
        }

    fun encodeToBcc(subtitles: List<SubtitleItem>): String {
        val bccSubtitles = mutableListOf<BiliSubtitleItem>()
        subtitles.forEach {
            bccSubtitles.add(
                BiliSubtitleItem(
                    from = it.from.getBccTime(),
                    to = it.to.getBccTime(),
                    location = 2,
                    content = it.content,
                ),
            )
        }
        val bccSubtitle =
            BiliSubtitle(
                fontSize = 0.4f,
                fontColor = "#FFFFFF",
                backgroundAlpha = 0.5f,
                backgroundColor = "#9C27B0",
                stroke = "none",
                body = bccSubtitles,
            )
        return json.encodeToString(bccSubtitle)
    }

    fun encodeToSrt(subtitles: List<SubtitleItem>): String =
        buildString {
            subtitles.forEachIndexed { index, data ->
                if (index > 0) append('\n')
                append(SrtSubtitleItem(index + 1, data.from.getSrtTime(), data.to.getSrtTime(), data.content).toRaw())
            }
        }
}
