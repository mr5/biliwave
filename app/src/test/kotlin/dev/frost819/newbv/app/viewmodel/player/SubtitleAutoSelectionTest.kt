package dev.frost819.newbv.app.viewmodel.player

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiStatus
import dev.frost819.newbv.biliapi.entity.video.SubtitleAiType
import dev.frost819.newbv.biliapi.entity.video.SubtitleType
import org.junit.jupiter.api.Test
import java.util.Locale

/** 自动选轨是 Android 本应用的公开策略，不从 Cheers 可见开关推断其内部算法。 */
class SubtitleAutoSelectionTest {
    private fun track(
        id: Long,
        language: String,
        ai: Boolean = false,
    ) = Subtitle(
        id,
        language,
        language,
        "https://subtitle.test/$id",
        if (ai) SubtitleType.AI else SubtitleType.CC,
        SubtitleAiType.Normal,
        SubtitleAiStatus.None,
    )

    @Test
    fun `manual source wins over AI even when AI matches system language`() {
        val manual = track(1, "en")
        assertThat(
            SubtitleAutoSelection.choose(listOf(track(2, "ai-zh", true), manual), true, Locale.CHINA),
        ).isEqualTo(manual)
    }

    @Test
    fun `same kind prefers exact language tag then matching language and keeps server tie order`() {
        val english = track(1, "en")
        val genericChinese = track(2, "zh")
        val exactChinese = track(3, "zh-CN")
        val duplicateLanguage = track(4, "zh-CN")
        assertThat(
            SubtitleAutoSelection.choose(
                listOf(english, genericChinese, exactChinese, duplicateLanguage),
                false,
                Locale.CHINA,
            ),
        ).isEqualTo(exactChinese)
        assertThat(
            SubtitleAutoSelection.choose(listOf(english, genericChinese), false, Locale.CHINA),
        ).isEqualTo(genericChinese)
    }

    @Test
    fun `AI source is allowed only as explicit fallback and locale prefix is normalized`() {
        val chinese = track(2, "AI-zh_CN", true)
        val tracks = listOf(track(1, "ai-en", true), chinese)
        assertThat(SubtitleAutoSelection.choose(tracks, false, Locale.CHINA)).isNull()
        assertThat(SubtitleAutoSelection.choose(tracks, true, Locale.CHINA)).isEqualTo(chinese)
    }

    @Test
    fun `empty invalid or missing URL tracks cannot be automatically selected`() {
        assertThat(SubtitleAutoSelection.choose(emptyList(), true, Locale.CHINA)).isNull()
        val tracks = listOf(track(-1, "zh"), track(1, "zh").copy(url = ""), track(2, "en"))
        assertThat(SubtitleAutoSelection.choose(tracks, false, Locale.CHINA)?.id).isEqualTo(2L)
    }
}
