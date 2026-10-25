package dev.frost819.newbv.app.ui.screen.main

import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import dev.frost819.newbv.data.datastore.TabConfiguration
import dev.frost819.newbv.data.datastore.TabIds

/** 真实导航目标；原八项顺序不变，追加快捷入口使用稳定ID而不改旧偏好编码。 */
internal enum class MainSection(
    val label: String,
    val page: LeftNaviItem,
    val homeTab: HomeTopNavItem? = null,
    val tabId: String,
    val personalTab: PersonalTopNavItem? = null,
    val pgcType: PgcType? = null,
    val isIndexShortcut: Boolean = false,
) {
    Recommend("推荐", LeftNaviItem.Home, HomeTopNavItem.Recommend, "recommend"),
    Discover("发现", LeftNaviItem.UGC, tabId = "discover"),
    Live("直播", LeftNaviItem.Live, tabId = "live"),
    Popular("热门", LeftNaviItem.Home, HomeTopNavItem.Popular, "popular"),
    Dynamics("动态", LeftNaviItem.Home, HomeTopNavItem.Dynamics, "dynamics"),
    Cinema("影视", LeftNaviItem.PGC, tabId = "cinema", pgcType = PgcType.Movie),
    Personal("我的", LeftNaviItem.Personal, tabId = "personal"),
    Search("搜索", LeftNaviItem.Search, tabId = "search"),
    Anime("番剧", LeftNaviItem.PGC, tabId = "anime", pgcType = PgcType.Anime),
    FindMovies("找影片", LeftNaviItem.PGC, tabId = "pgc_index", isIndexShortcut = true),
    History("历史记录", LeftNaviItem.Personal, tabId = "history", personalTab = PersonalTopNavItem.History),
    WatchLater("稍后再看", LeftNaviItem.Personal, tabId = "watch_later", personalTab = PersonalTopNavItem.ToView),
    FollowingBangumi(
        "我的追番",
        LeftNaviItem.Personal,
        tabId = "following_bangumi",
        personalTab = PersonalTopNavItem.FollowingSeason,
    ),
    FollowingCinema(
        "我的追剧",
        LeftNaviItem.Personal,
        tabId = "following_cinema",
        personalTab = PersonalTopNavItem.FollowingCinema,
    ),
    Favorites("收藏与订阅", LeftNaviItem.Personal, tabId = "favorites", personalTab = PersonalTopNavItem.Favorite),
    Courses("我的课程", LeftNaviItem.Personal, tabId = "courses", personalTab = PersonalTopNavItem.Courses),
    ;

    companion object {
        /** 升级默认保持原八项，新增入口可通过Tab配置打开。 */
        val legacySections: List<MainSection> =
            listOf(Recommend, Discover, Live, Popular, Dynamics, Cinema, Personal, Search)

        /** 原置顶偏好只轮转三个Home槽位，保持其它旧入口的位置。 */
        fun orderedForPreferences(firstHomeTab: HomeTopNavItem): List<MainSection> {
            val homeTabs = HomeTopNavItem.entries
            val firstIndex = homeTabs.indexOf(firstHomeTab)
            val homeSections =
                (homeTabs.drop(firstIndex) + homeTabs.take(firstIndex)).map { tab ->
                    legacySections.first {
                        it.homeTab ==
                            tab
                    }
                }
            var homeIndex = 0
            return legacySections.map { if (it.page == LeftNaviItem.Home) homeSections[homeIndex++] else it }
        }

        /** 旧启动页始终映射原目的地，不受新增同page快捷入口顺序影响。 */
        fun fromPreferences(
            page: LeftNaviItem,
            homeTab: HomeTopNavItem,
        ): MainSection =
            when (page) {
                LeftNaviItem.Home -> legacySections.first { it.homeTab == homeTab }
                LeftNaviItem.UGC -> Discover
                LeftNaviItem.Live -> Live
                LeftNaviItem.PGC -> Cinema
                LeftNaviItem.Personal -> Personal
                LeftNaviItem.Search -> Search
            }
    }
}

/** 包含隐藏入口的旧偏好派生顺序；内容与个人组分开，不把新快捷项当原有默认。 */
internal fun legacyNavigationTabIds(firstHomeTab: HomeTopNavItem): List<String> {
    val legacyContent = MainSection.orderedForPreferences(firstHomeTab).map { it.tabId }.filter { it in TabIds.content }
    return legacyContent + TabIds.content.filterNot { it in legacyContent } + TabIds.personal
}

/** 配置投影到全部真实业务目标；搜索固定保留，也承担全部关闭时的可见落点。 */
internal fun navigationSectionsForPreferences(
    configuration: TabConfiguration,
    firstHomeTab: HomeTopNavItem,
): List<MainSection> =
    configuration.visibleIds(legacyNavigationTabIds(firstHomeTab)).mapNotNull { id ->
        MainSection.entries.firstOrNull {
            it.tabId ==
                id
        }
    } +
        MainSection.Search

/** 当前入口被隐藏时只选真实可见目标；损坏/空调用方仍保固定搜索。 */
internal fun visibleMainSelection(
    current: MainSection,
    sections: List<MainSection>,
): MainSection = current.takeIf { it in sections } ?: sections.firstOrNull() ?: MainSection.Search
