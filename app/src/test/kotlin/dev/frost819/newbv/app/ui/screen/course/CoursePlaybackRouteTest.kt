package dev.frost819.newbv.app.ui.screen.course

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CourseEpisode
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** 课程路由使用独立 Long ID，且拒绝跨课程分集或锁定课时。 */
class CoursePlaybackRouteTest {
    @Test
    fun `course route keeps long IDs and never populates PGC episode`() {
        val episode = CourseEpisode(5_000_000_001L, 10, 111, "真实分集", status = 1)
        val detail = CourseDetail(6_000_000_001L, "课程", cover = "course-cover", episodes = listOf(episode))
        val route = coursePlaybackRoute(detail, episode)
        assertThat(route.courseEpisodeId).isEqualTo(5_000_000_001L)
        assertThat(route.courseSeasonId).isEqualTo(6_000_000_001L)
        assertThat(route.epid).isNull()
        assertThat(route.cid).isEqualTo(111L)
        assertThat(route.cover).isEqualTo("course-cover")
    }

    @Test
    fun `locked or unrelated episode cannot produce playable route`() {
        val episode = CourseEpisode(790, 10, 111, "课时", status = 1)
        val detail = CourseDetail(61, "课程", episodes = listOf(episode))
        assertThrows<IllegalArgumentException> { coursePlaybackRoute(detail, episode.copy(status = 2)) }
        assertThrows<IllegalArgumentException> { coursePlaybackRoute(detail, episode.copy(id = 999)) }
    }
}
