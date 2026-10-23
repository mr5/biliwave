package dev.frost819.newbv.biliapi.repositories

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.SpaceCollection
import dev.frost819.newbv.biliapi.entity.user.SpaceCollectionKind
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoPage
import dev.frost819.newbv.biliapi.entity.user.UserSpaceInfo
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.user.RelationStat
import dev.frost819.newbv.biliapi.http.entity.user.UserInfoData
import dev.frost819.newbv.biliapi.http.entity.user.Vip
import dev.frost819.newbv.biliapi.http.entity.user.WebSpaceCollectionVideos
import dev.frost819.newbv.biliapi.http.entity.user.WebSpaceCollections
import dev.frost819.newbv.biliapi.http.entity.user.WebSpaceVideoData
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

/** 作者资料、真实 Web 分类以及两种 UGC 合集协议的离线解析与仓库回归。 */
class UserSpaceFeatureTest {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var repository: UserRepository

    @BeforeEach
    fun setUp() {
        mockkObject(BiliHttpApi)
        repository = UserRepository(AuthRepository(), ChannelRepository())
    }

    @AfterEach
    fun tearDown() = unmockkObject(BiliHttpApi)

    @Test
    fun `web category maps real tid count and sends selected tid order and page`() =
        runTest {
            val data =
                json.decodeFromString<WebSpaceVideoData>(
                    """{"list":{"tlist":{"188":{"tid":188,"name":"科技","count":12},
            "3":{"tid":3,"name":"音乐","count":0},"bad":{"tid":0,"name":"未知","count":9}},"vlist":[]},
            "page":{"pn":3,"ps":20,"count":42}}""",
                )
            coEvery { BiliHttpApi.getWebUserSpaceVideos(any(), any(), any(), any(), any(), any()) } returns
                BiliResponse(0, "", data = data)
            val result =
                repository.getSpaceVideos(
                    10,
                    SpaceVideoOrder.Click,
                    SpaceVideoPage(nextWebPageNumber = 3),
                    ApiType.Web,
                    188,
                )
            assertThat(result.categories.map { it.tid }).containsExactly(188, 3).inOrder()
            assertThat(result.categories.map { it.count }).containsExactly(12, 0).inOrder()
            assertThat(result.totalCount).isEqualTo(42)
            assertThat(result.page.hasNext).isFalse()
            coVerify {
                BiliHttpApi.getWebUserSpaceVideos(
                    mid = 10,
                    order = "click",
                    tid = 188,
                    pageNumber = 3,
                    pageSize = 20,
                )
            }
        }

    @Test
    fun `App category uses supported Web filter instead of an unfiltered App list`() =
        runTest {
            coEvery { BiliHttpApi.getWebUserSpaceVideos(any(), any(), any(), any(), any(), any()) } returns
                BiliResponse(0, "", data = WebSpaceVideoData())
            repository.getSpaceVideos(10, preferApiType = ApiType.App, tid = 188)
            coVerify(exactly = 1) { BiliHttpApi.getWebUserSpaceVideos(mid = 10, tid = 188, pageSize = 20) }
            coVerify(exactly = 0) { BiliHttpApi.getAppUserSpaceVideos(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `stats keep real zero without login and reject another author or server error`() =
        runTest {
            coEvery { BiliHttpApi.getRelationStat(10) } returns
                BiliResponse(0, "", data = RelationStat(0, 12, 0, 10, 0))
            val data = repository.getUserSpaceStats(10)
            assertThat(data.following).isEqualTo(0)
            assertThat(data.follower).isEqualTo(12)
            coEvery { BiliHttpApi.getRelationStat(10) } returns
                BiliResponse(0, "", data = RelationStat(0, 12, 0, 20, 0))
            assertThrows<IllegalStateException> { repository.getUserSpaceStats(10) }
            coEvery { BiliHttpApi.getRelationStat(10) } returns BiliResponse(-403, "unavailable")
            assertThrows<IllegalStateException> { repository.getUserSpaceStats(10) }
        }

    @Test
    fun `catalog preserves Season and Series namespaces and real preview cover`() =
        runTest {
            val directory = json.decodeFromString<WebSpaceCollections>(DIRECTORY)
            coEvery { BiliHttpApi.getUserSpaceCollections(10, 1) } returns BiliResponse(0, "", data = directory)
            val result = repository.getSpaceCollections(10)
            assertThat(result.items.map { it.key }).containsExactly("Season:7", "Series:7").inOrder()
            assertThat(result.items.map { it.count }).containsExactly(4, 8).inOrder()
            assertThat(result.items[1].cover).isEqualTo("https://preview.test/70.jpg")
            assertThat(result.items.all { it.mid == 10L }).isTrue()
            assertThat(result.nextPage).isEqualTo(2)
            assertThat(result.hasMore).isTrue()
        }

    @Test
    fun `member requests retain actual collection identity pagination and unknown metadata`() =
        runTest {
            val response = json.decodeFromString<WebSpaceCollectionVideos>(MEMBERS)
            val season = SpaceCollection(10, 7, SpaceCollectionKind.Season, "合集", "", 40)
            val series = season.copy(kind = SpaceCollectionKind.Series)
            coEvery { BiliHttpApi.getUserSpaceSeasonVideos(10, 7, 2, 20) } returns BiliResponse(0, "", data = response)
            coEvery { BiliHttpApi.getUserSpaceSeriesVideos(10, 7, 2, 20) } returns BiliResponse(0, "", data = response)
            val page = SpaceVideoPage(nextWebPageNumber = 2)
            val data = repository.getSpaceCollectionVideos(season, page)
            assertThat(data.videos.single().bvid).isEqualTo("BV-real")
            assertThat(data.videos.single().pubTime).isNull()
            assertThat(data.videos.single().play).isEqualTo(-1)
            assertThat(data.videos.single().danmaku).isEqualTo(-1)
            assertThat(data.page.nextWebPageNumber).isEqualTo(3)
            assertThat(data.page.hasNext).isTrue()
            assertThat(repository.getSpaceCollectionVideos(series, page)).isEqualTo(data)
            coVerify(exactly = 1) { BiliHttpApi.getUserSpaceSeasonVideos(10, 7, 2, 20) }
            coVerify(exactly = 1) { BiliHttpApi.getUserSpaceSeriesVideos(10, 7, 2, 20) }
        }

    @Test
    fun `malformed catalog and server error are not converted into a successful empty collection`() =
        runTest {
            assertThrows<SerializationException> { json.decodeFromString<WebSpaceCollections>("{}") }
            assertThrows<SerializationException> {
                json.decodeFromString<WebSpaceCollectionVideos>(
                    "{\"archives\":[]}",
                )
            }
            coEvery { BiliHttpApi.getUserSpaceCollections(10, 1) } returns BiliResponse(-403, "unavailable")
            assertThrows<IllegalStateException> { repository.getSpaceCollections(10) }
        }

    @Test
    fun `VIP requires active server status and maps its real label`() {
        val info = mockk<UserInfoData>()
        every { info.mid } returns 10
        every { info.name } returns "author"
        every { info.face } returns "avatar"
        every { info.sign } returns "sign"
        every { info.level } returns 6
        every { info.topPhoto } returns "banner"
        every { info.isFollowed } returns false
        val vip = mockk<Vip>()
        val label = mockk<Vip.Label>()
        every { info.vip } returns vip
        every { vip.status } returns 1
        every { vip.label } returns label
        every { label.text } returns "年度大会员"
        assertThat(UserSpaceInfo.fromUserInfoData(info).vipLabel).isEqualTo("年度大会员")
        every { vip.status } returns 0
        assertThat(UserSpaceInfo.fromUserInfoData(info).vipLabel).isNull()
    }

    private companion object {
        // Minimal protocol fixtures: IDs/names are synthetic, not hardcoded production author data.
        val DIRECTORY =
            """
            {"items_lists":{"page":{"page_num":1,"page_size":2,"total":5},
            "seasons_list":[{"meta":{"mid":10,"season_id":7,"name":"合集","cover":"https://cover.test/7","total":4}}],
            "series_list":[{"meta":{"mid":10,"series_id":7,"name":"系列","total":8},
            "archives":[{"aid":70,"title":"预览","pic":"https://preview.test/70.jpg"}]},
            {"meta":{"mid":10,"series_id":0,"name":"无真实ID","total":0}},
            {"meta":{"mid":99,"series_id":9,"name":"其他作者","total":0}}]}}
            """.trimIndent()
        val MEMBERS =
            """
            {"archives":[{"aid":70,"bvid":"BV-real","title":"成员","pic":"https://cover.test/70","duration":120}],
            "page":{"num":2,"size":20,"total":45}}
            """.trimIndent()
    }
}
