package dev.frost819.newbv.app.ui.screen.search

/**
 * 统一 IME、实体键盘和遥控器的搜索提交，过滤候选词编辑与重复按键。
 *
 * 使用单调时钟，避免一次 Enter 同时产生按键事件与 IME action 时重复导航。
 */
internal class SearchSubmissionPolicy(
    private val minimumIntervalMillis: Long = 600,
) {
    private var previousKeyword: String? = null
    private var previousTimestampMillis: Long = 0

    /** 返回可提交的关键词；空白、正在组词或短时间重复提交时返回 null。 */
    fun submit(
        keyword: String,
        isComposing: Boolean,
        timestampMillis: Long,
    ): String? {
        val normalizedKeyword = keyword.trim()
        if (isComposing || normalizedKeyword.isEmpty()) return null
        val elapsedMillis = timestampMillis - previousTimestampMillis
        if (normalizedKeyword == previousKeyword && elapsedMillis in 0 until minimumIntervalMillis) {
            return null
        }
        previousKeyword = normalizedKeyword
        previousTimestampMillis = timestampMillis
        return normalizedKeyword
    }
}

/** 删除末尾完整 Unicode 码点，避免遥控器退格将 emoji 拆成无效代理项。 */
internal fun deleteLastSearchCharacter(keyword: String): String {
    if (keyword.isEmpty()) return keyword
    return keyword.substring(0, Character.offsetByCodePoints(keyword, keyword.length, -1))
}
