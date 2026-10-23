package dev.frost819.newbv.app.viewmodel.player

import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.entity.video.SubtitleType
import java.util.Locale

/** 本应用的确定性自动选择规则，不代表已观察到 Cheers 内部选择优先级。 */
internal object SubtitleAutoSelection {
    /** 优先人工轨，再在允许时回退 AI；同类型按完整系统语言、语言和服务器顺序选轨。 */
    fun choose(
        tracks: List<Subtitle>,
        allowAi: Boolean,
        locale: Locale,
    ): Subtitle? =
        tracks
            .asSequence()
            .filter { it.id > 0L && it.url.isNotBlank() }
            .filter { allowAi || !it.isAi() }
            .minWithOrNull(compareBy<Subtitle>({ if (it.isAi()) 1 else 0 }, { languageRank(it.lang, locale) }))

    private fun Subtitle.isAi() = type == SubtitleType.AI || lang.startsWith("ai-", ignoreCase = true)

    private fun languageRank(
        language: String,
        locale: Locale,
    ): Int {
        val tag = if (language.startsWith("ai-", ignoreCase = true)) language.substring(3) else language
        val track = Locale.forLanguageTag(tag.replace('_', '-'))
        return when {
            track.toLanguageTag().equals(locale.toLanguageTag(), ignoreCase = true) -> 0
            track.language.isNotEmpty() && track.language == locale.language -> 1
            else -> 2
        }
    }
}
