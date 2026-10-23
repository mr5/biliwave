package dev.frost819.newbv.data.datastore

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 全局导航的两个排序分组；搜索、账号和设置不属于可隐藏项。 */
enum class TabGroup { Content, Personal }

/** 全局入口的稳定存储 ID，独立于现有导航枚举的 code 和 ordinal。 */
object TabIds {
    /** 内容入口的默认分组次序。 */
    val content = listOf("recommend", "discover", "live", "popular", "anime", "cinema", "pgc_index", "dynamics")

    /** 个人快捷入口和完整个人页；不改变个人页内部栏目排序。 */
    val personal =
        listOf("history", "watch_later", "following_bangumi", "following_cinema", "favorites", "courses", "personal")

    /** 所有可配置入口，内容组始终在个人组之前。 */
    val all = content + personal

    /** 新增快捷入口默认隐藏，使升级后保留原七个可配置入口及固定搜索。 */
    val defaultHidden =
        setOf(
            "anime",
            "pgc_index",
            "history",
            "watch_later",
            "following_bangumi",
            "following_cinema",
            "favorites",
            "courses",
        )

    /** 返回指定排序分组的合法入口。 */
    fun forGroup(group: TabGroup): List<String> = if (group == TabGroup.Content) content else personal
}

/**
 * 十五个全局入口的显示和排序；空 [order] 表示沿用调用方提供的旧首页置顶顺序。
 *
 * [hidden] 可以包含全部入口，宿主仍提供固定搜索。隐藏不删除页面或个人页内部栏目。
 */
@Serializable
data class TabConfiguration(
    val order: List<String> = emptyList(),
    val hidden: Set<String> = TabIds.defaultHidden,
) {
    /** 去除未知和重复 ID，保留组内次序并补齐已知入口，不允许跨组重排。 */
    fun normalized(): TabConfiguration =
        copy(
            order = if (order.any { it in TabIds.all }) completeOrder(order) else emptyList(),
            hidden = hidden.intersect(TabIds.all.toSet()),
        )

    /** 包含隐藏项的完整次序；未自定义时采用 [legacyOrder]，缺少的已知入口自动补齐。 */
    fun orderedIds(legacyOrder: List<String> = TabIds.all): List<String> = completeOrder(order.ifEmpty { legacyOrder })

    /** 真实可见入口；允许空列表，由宿主保留搜索入口作为导航兜底。 */
    fun visibleIds(legacyOrder: List<String> = TabIds.all): List<String> =
        orderedIds(legacyOrder).filterNot { it in hidden }

    /** 修改单个合法入口的显示状态；固定搜索、账号、设置以及未知 ID 不产生配置项。 */
    fun withVisibility(
        id: String,
        visible: Boolean,
    ): TabConfiguration {
        if (id !in TabIds.all) return this
        return copy(hidden = if (visible) hidden - id else hidden + id).normalized()
    }

    /** 在所属组内移动一位，隐藏项保留排序位置，边界不循环；不合法的移动保持原配置。 */
    fun moved(
        group: TabGroup,
        id: String,
        delta: Int,
        legacyOrder: List<String> = TabIds.all,
    ): TabConfiguration {
        val groupIds = TabIds.forGroup(group)
        if (id !in groupIds || delta !in listOf(-1, 1)) return this
        val changed = orderedIds(legacyOrder).toMutableList()
        val from = changed.indexOf(id)
        val to = from + delta
        if (to !in changed.indices || changed[to] !in groupIds) return this
        changed.add(to, changed.removeAt(from))
        return copy(order = changed).normalized()
    }

    /**
     * 显式设置旧首页置顶项时，调整自定义次序中三个 Home 槽位的内容。
     *
     * 其它入口的位置和显示状态保持不变；未自定义顺序时仍由旧偏好派生完整顺序。
     */
    fun withHomePin(first: HomeTopNavItem): TabConfiguration {
        if (order.isEmpty()) return this
        val target = first.tabId
        val homeIds = setOf("recommend", "popular", "dynamics")
        val current = orderedIds()
        val homeOrder = listOf(target) + current.filter { it in homeIds && it != target }
        var index = 0
        return copy(order = current.map { if (it in homeIds) homeOrder[index++] else it }).normalized()
    }

    /** 编码独立导航配置，不包含旧置顶、账号、播放或其它外观偏好。 */
    fun encode(): String = codec.encodeToString(serializer(), normalized())

    companion object {
        private val codec = Json { ignoreUnknownKeys = true }

        /** 损坏配置安全回退默认；未知 JSON 字段允许以后扩展。 */
        fun decode(value: String): TabConfiguration =
            runCatching { codec.decodeFromString(serializer(), value).normalized() }.getOrDefault(TabConfiguration())

        private fun completeOrder(ids: List<String>): List<String> =
            TabGroup.entries.flatMap { group ->
                val known = TabIds.forGroup(group)
                val retained = ids.filter { it in known }.distinct()
                retained + known.filterNot { it in retained }
            }
    }
}

/** 首页三流在独立字符串 ID 中的对应入口。 */
val HomeTopNavItem.tabId: String
    get() =
        when (this) {
            HomeTopNavItem.Dynamics -> "dynamics"
            HomeTopNavItem.Recommend -> "recommend"
            HomeTopNavItem.Popular -> "popular"
        }

/** 共享导航偏好快照；个人页置顶仍由原个人页独立观察和使用。 */
data class NavigationTabPreferences(
    val configuration: TabConfiguration = TabConfiguration(),
    val homePin: HomeTopNavItem = HomeTopNavItem.Dynamics,
)
