package dev.frost819.newbv.data.datastore

/**
 * 全局导航的位置；新增独立 code，不改已有启动页与 Tab 枚举编码。
 *
 * @property code 稳定持久化编码，不依赖枚举顺序。
 * @property displayName 设置页显示的真实可选名称。
 */
enum class NavigationStyle(
    val code: Int,
    val displayName: String,
) {
    Top(0, "顶部导航"),
    Side(1, "侧边导航 (Beta)"),
    ;

    companion object {
        /** 未知持久化值保守回退到原顶部导航。 */
        fun fromCode(code: Int): NavigationStyle = entries.firstOrNull { it.code == code } ?: Top
    }
}

/** 实时外观快照；默认保持当前顶部导航、Tab 图标与正常动效。 */
data class AppearancePreferences(
    val navigationStyle: NavigationStyle = NavigationStyle.Top,
    val showTabIcons: Boolean = true,
    val reduceMotion: Boolean = false,
)
