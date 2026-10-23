package dev.frost819.newbv.app.ui.screen.personal

import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.data.datastore.PersonalTopNavItem

/** 显示顺序独立于持久化 ordinal，使追加的追剧仍位于追番之后、课程之前。 */
internal fun personalSectionsForPreference(first: PersonalTopNavItem): List<PersonalTopNavItem> {
    val sections =
        listOf(
            PersonalTopNavItem.ToView,
            PersonalTopNavItem.History,
            PersonalTopNavItem.Favorite,
            PersonalTopNavItem.FollowingSeason,
            PersonalTopNavItem.FollowingCinema,
            PersonalTopNavItem.Courses,
        )
    val index = sections.indexOf(first).coerceAtLeast(0)
    return sections.drop(index) + sections.take(index)
}

/** 独立追番/追剧入口的真实 API 类型；内容筛选仍可选两个类型。 */
internal val PersonalTopNavItem.followingEntryType: FollowingSeasonType?
    get() =
        when (this) {
            PersonalTopNavItem.FollowingSeason -> FollowingSeasonType.Bangumi
            PersonalTopNavItem.FollowingCinema -> FollowingSeasonType.Cinema
            else -> null
        }
