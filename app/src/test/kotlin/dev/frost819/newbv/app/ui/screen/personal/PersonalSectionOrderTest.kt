package dev.frost819.newbv.app.ui.screen.personal

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import org.junit.jupiter.api.Test

/** 新增追剧不改变旧偏好 ordinal，显示顺序与真实 API 类型分别验证。 */
class PersonalSectionOrderTest {
    @Test
    fun `existing ordinal values remain stable while cinema displays before courses`() {
        assertThat(PersonalTopNavItem.Courses.ordinal).isEqualTo(4)
        assertThat(PersonalTopNavItem.FollowingCinema.ordinal).isEqualTo(5)
        val order = personalSectionsForPreference(PersonalTopNavItem.ToView)
        assertThat(order)
            .containsExactly(
                PersonalTopNavItem.ToView,
                PersonalTopNavItem.History,
                PersonalTopNavItem.Favorite,
                PersonalTopNavItem.FollowingSeason,
                PersonalTopNavItem.FollowingCinema,
                PersonalTopNavItem.Courses,
            ).inOrder()
    }

    @Test
    fun `preferred cinema rotates to first without dropping existing sections`() {
        val order = personalSectionsForPreference(PersonalTopNavItem.FollowingCinema)
        assertThat(order.first()).isEqualTo(PersonalTopNavItem.FollowingCinema)
        assertThat(order).containsExactlyElementsIn(PersonalTopNavItem.entries)
        assertThat(PersonalTopNavItem.FollowingCinema.followingEntryType).isEqualTo(FollowingSeasonType.Cinema)
        assertThat(PersonalTopNavItem.FollowingSeason.followingEntryType).isEqualTo(FollowingSeasonType.Bangumi)
        assertThat(PersonalTopNavItem.Courses.followingEntryType).isNull()
    }
}
