package dev.frost819.newbv.biliapi.repositories

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CourseEpisode
import dev.frost819.newbv.biliapi.entity.course.CourseEpisodePage
import dev.frost819.newbv.biliapi.entity.course.CourseEpisodesPage
import dev.frost819.newbv.biliapi.entity.course.CoursePermissionException
import dev.frost819.newbv.biliapi.entity.course.CoursePlayUrl
import dev.frost819.newbv.biliapi.entity.course.PurchasedCoursesPage
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

/**
 * 课程 API 的响应结构、分页、真实空态与权限边界。
 *
 * Fixture 来源（媒体 URL 已替换为无签名的测试域名）：
 * https://github.com/lifegpc/bili/blob/master/JSONParser2.py
 * https://github.com/BACNext/bilibili-API-collect-backup/blob/master/docs/cheese/info.md
 * https://github.com/BACNext/bilibili-API-collect-backup/blob/master/docs/cheese/videostream_url.md
 */
class CourseFeatureTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val auth = mockk<AuthRepository>()
    private lateinit var repository: CourseRepository

    @BeforeEach
    fun setUp() {
        mockkObject(BiliHttpApi)
        every { auth.sessionData } returns "test-session"
        every { auth.biliJct } returns "test-csrf"
        repository = CourseRepository(auth)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(BiliHttpApi)
    }

    private fun episode(id: Int) = CourseEpisode(id.toLong(), id + 100L, id + 200L, "分集$id", status = 1)

    private fun fixture(name: String): String = requireNotNull(javaClass.getResource("/course/$name.json")).readText()

    @Test
    fun `purchased payload uses nested data and preserves independent season id`() {
        val response = json.decodeFromString<BiliResponse<PurchasedCoursesPage>>(fixture("purchased"))
        assertThat(
            response
                .getResponseData()
                .data
                ?.single()
                ?.courseId,
        ).isEqualTo(61L)
        assertThat(response.getResponseData().total).isEqualTo(1)
        assertThrows<SerializationException> {
            json.decodeFromString<PurchasedCoursesPage>("{\"total\":0}")
        }
    }

    @Test
    fun `anonymous purchased request is authentication failure before network`() =
        runTest {
            repository.rememberProgress(61, 790, 42)
            every { auth.sessionData } returns null
            assertThrows<AuthFailureException> { repository.getPurchasedCourses() }
            assertThat(repository.localProgress.value).isEmpty()
            coVerify(exactly = 0) { BiliHttpApi.getPurchasedCourses(any(), any()) }
        }

    @Test
    fun `purchased query preserves current progress but clears previous owner even when request fails`() =
        runTest {
            repository.rememberProgress(61, 790, 42)
            val ownProgress = repository.localProgress.value
            coEvery { BiliHttpApi.getPurchasedCourses(1, 20) } returns
                BiliResponse(0, "success", data = PurchasedCoursesPage(emptyList(), 0))
            repository.getPurchasedCourses()
            assertThat(repository.localProgress.value).isEqualTo(ownProgress)

            every { auth.sessionData } returns "other-session"
            coEvery { BiliHttpApi.getPurchasedCourses(1, 20) } coAnswers {
                assertThat(repository.localProgress.value).isEmpty()
                throw IOException("offline")
            }
            assertThrows<IOException> { repository.getPurchasedCourses() }
            assertThat(repository.localProgress.value).isEmpty()
        }

    @Test
    fun `only successful empty list becomes empty result and errors stay errors`() =
        runTest {
            coEvery { BiliHttpApi.getPurchasedCourses(1, 20) } returns
                BiliResponse(0, "success", data = PurchasedCoursesPage(emptyList(), 0))
            assertThat(repository.getPurchasedCourses().data).isEmpty()
            coEvery { BiliHttpApi.getPurchasedCourses(1, 20) } returns BiliResponse(-101, "登录失效")
            assertThrows<AuthFailureException> { repository.getPurchasedCourses() }
            coEvery { BiliHttpApi.getPurchasedCourses(1, 20) } returns BiliResponse(-403, "无权限")
            assertThrows<CoursePermissionException> { repository.getPurchasedCourses() }
            coEvery { BiliHttpApi.getPurchasedCourses(1, 20) } returns
                BiliResponse(0, "success", data = PurchasedCoursesPage(null, 2))
            assertThrows<IllegalStateException> { repository.getPurchasedCourses() }
        }

    @Test
    fun `detail loads every episode page instead of truncating first fifty`() =
        runTest {
            coEvery { BiliHttpApi.getCourseDetail(61) } returns
                BiliResponse(
                    0,
                    "success",
                    data =
                        CourseDetail(
                            61,
                            "课程",
                            episodes = listOf(episode(1)),
                            episodePage = CourseEpisodePage(next = true, total = 164),
                        ),
                )
            for (page in 1..4) {
                val first = (page - 1) * 50 + 1
                val last = (page * 50).coerceAtMost(164)
                coEvery { BiliHttpApi.getCourseEpisodes(61, page, 50) } returns
                    BiliResponse(
                        0,
                        "success",
                        data =
                            CourseEpisodesPage(
                                (first..last).map(::episode),
                                CourseEpisodePage(next = page < 4, num = page, total = 164),
                            ),
                    )
            }
            val detail = repository.getCourseDetail(61)
            assertThat(detail.episodes.map { it.id }).containsExactlyElementsIn((1L..164L).toList()).inOrder()
            coVerify(exactly = 1) { BiliHttpApi.getCourseEpisodes(61, 4, 50) }
        }

    @Test
    fun `duplicate pagination and mismatched season fail rather than silently truncate`() =
        runTest {
            coEvery { BiliHttpApi.getCourseDetail(61) } returns
                BiliResponse(
                    0,
                    "success",
                    data = CourseDetail(61, "课程", episodePage = CourseEpisodePage(next = true, total = 2)),
                )
            coEvery { BiliHttpApi.getCourseEpisodes(61, any(), 50) } returns
                BiliResponse(
                    0,
                    "success",
                    data = CourseEpisodesPage(listOf(episode(1)), CourseEpisodePage(next = true, total = 2)),
                )
            assertThrows<IllegalStateException> { repository.getCourseDetail(61) }
            coEvery { BiliHttpApi.getCourseDetail(61) } returns
                BiliResponse(0, "success", data = CourseDetail(62, "错位"))
            assertThrows<IllegalStateException> { repository.getCourseDetail(61) }
        }

    @Test
    fun `course progress uses course namespace and clears on account change`() =
        runTest {
            coEvery { BiliHttpApi.getCourseDetail(61) } returns
                BiliResponse(0, "success", data = CourseDetail(61, "课程"))
            repository.rememberProgress(61, 790, 42)
            assertThat(
                repository
                    .getCourseDetail(61)
                    .userStatus.progress
                    ?.episodeId,
            ).isEqualTo(790L)
            every { auth.sessionData } returns "other-session"
            assertThat(repository.getCourseDetail(61).userStatus.progress).isNull()
            assertThat(repository.localProgress.value).isEmpty()
            coEvery { BiliHttpApi.sendCourseHeartbeat(76973173, 132105993, 790, 61, 42, "test-csrf") } returns
                BiliResponse(0, "success", data = kotlinx.serialization.json.buildJsonObject {})
            repository.sendHeartbeat(76973173, 132105993, 790, 61, 42)
            coVerify(exactly = 1) { BiliHttpApi.sendCourseHeartbeat(76973173, 132105993, 790, 61, 42, "test-csrf") }
        }

    @Test
    fun `documented full DURL does not become preview while explicit preview does`() {
        val response = json.decodeFromString<BiliResponse<CoursePlayUrl>>(fixture("playurl-durl"))
        val media = response.getResponseData().toPlayData()
        assertThat(media.needPay).isFalse()
        assertThat(media.dashVideos.single().quality).isEqualTo(116)
        assertThat(
            response
                .getResponseData()
                .copy(isPreview = 1)
                .toPlayData()
                .needPay,
        ).isTrue()
        assertThrows<CoursePermissionException> { response.getResponseData().copy(isDrm = true).toPlayData() }
        assertThrows<IllegalStateException> { CoursePlayUrl().toPlayData() }
        assertThrows<IllegalStateException> {
            response.getResponseData().let { it.copy(durl = it.durl + it.durl).toPlayData() }
        }
    }

    @Test
    fun `documented course detail preserves locked episodes and per episode history`() {
        val detail = json.decodeFromString<BiliResponse<CourseDetail>>(fixture("detail")).getResponseData()
        assertThat(detail.seasonId).isEqualTo(61L)
        assertThat(detail.episodes.map { it.id }).containsExactly(790L, 795L).inOrder()
        assertThat(detail.episodes[1].status).isEqualTo(2)
        assertThat(detail.userStatus.progress?.time).isEqualTo(1)
        assertThat(detail.author.uname).isEqualTo("盾盾桑教你学日语")
    }

    @Test
    fun `DASH keeps video audio quality and Dolby FLAC with both URL spellings`() {
        val data = json.decodeFromString<BiliResponse<CoursePlayUrl>>(fixture("playurl-dash")).getResponseData()
        val media = data.toPlayData()
        assertThat(media.dashVideos.single().baseUrl).isEqualTo("https://test.invalid/video.m4s")
        assertThat(media.dashVideos.single().backUrl).containsExactly("https://backup.test.invalid/video.m4s")
        assertThat(media.dashAudios.single().codecId).isEqualTo(30280)
        assertThat(media.dolby?.codecId).isEqualTo(30250)
        assertThat(media.flac?.codecId).isEqualTo(30251)
        assertThat(media.needPay).isFalse()
    }
}
