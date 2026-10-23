package dev.frost819.newbv.biliapi.repositories

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.BiliLiveHttpApi
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.RiskControlException
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntrance
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntranceList
import dev.frost819.newbv.biliapi.http.entity.live.LiveListResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Verifies the live homepage's recommendation source independently from the complete area catalog. */
class RecommendedLiveAreasTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val repository = LiveRepository()

    @BeforeEach
    fun setUp() {
        mockkObject(BiliLiveHttpApi)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(BiliLiveHttpApi)
    }

    @Test
    fun `captured public homepage decodes its ordered mixed-parent recommendation entrances`() {
        val fixture = checkNotNull(javaClass.getResource("/live/recommended-area-entrances.json")).readText()
        val response = json.decodeFromString<BiliResponse<LiveListResponse>>(fixture)
        val areas = response.getResponseData().areaEntranceV2.list

        assertThat(areas).hasSize(24)
        assertThat(areas.take(5).map { it.title })
            .containsExactly("颜值", "英雄联盟", "王者荣耀", "CS2", "视频唱见")
            .inOrder()
        assertThat(areas.take(5).map { it.parentAreaId }).containsExactly(1, 2, 3, 2, 1).inOrder()
        assertThat(areas.first().areaId).isEqualTo(145)
    }

    @Test
    fun `repository preserves recommended order and does not enumerate the game catalog`() =
        runBlocking {
            val fixture = checkNotNull(javaClass.getResource("/live/recommended-area-entrances.json")).readText()
            coEvery { BiliLiveHttpApi.getLiveList() } returns json.decodeFromString(fixture)

            val areas = repository.getRecommendedLiveAreas()

            assertThat(areas.first().title).isEqualTo("颜值")
            assertThat(areas.last().title).isEqualTo("第五人格")
            assertThat(areas.map { it.parentAreaId }.distinct().size).isGreaterThan(3)
            coVerify(exactly = 1) { BiliLiveHttpApi.getLiveList() }
            coVerify(exactly = 0) { BiliLiveHttpApi.getLiveAreaList() }
        }

    @Test
    fun `invalid entries and duplicate areas cannot create broken routes or replace the first title`() =
        runBlocking {
            val valid = LiveAreaEntrance(id = 999, title = "颜值", areaId = 145, parentAreaId = 1)
            val entries =
                listOf(
                    valid.copy(areaId = 0),
                    valid.copy(parentAreaId = -1),
                    valid.copy(title = "  "),
                    valid,
                    valid.copy(title = "duplicate"),
                    LiveAreaEntrance(id = 35, title = "王者荣耀", areaId = 35, parentAreaId = 3),
                )
            coEvery { BiliLiveHttpApi.getLiveList() } returns
                BiliResponse(0, "0", data = LiveListResponse(areaEntranceV2 = LiveAreaEntranceList(entries)))

            val areas = repository.getRecommendedLiveAreas()

            assertThat(areas.map { it.title }).containsExactly("颜值", "王者荣耀").inOrder()
            assertThat(areas.first().areaId).isEqualTo(145)
            assertThat(areas.first().id).isEqualTo(999)
        }

    @Test
    fun `empty recommendations remain empty rather than falling back to all catalog children`() =
        runBlocking {
            coEvery { BiliLiveHttpApi.getLiveList() } returns BiliResponse(0, "0", data = LiveListResponse())

            assertThat(repository.getRecommendedLiveAreas()).isEmpty()
            coVerify(exactly = 0) { BiliLiveHttpApi.getLiveAreaList() }
        }

    @Test
    fun `legacy modular homepage without entrance field still decodes`() {
        val response = json.decodeFromString<LiveListResponse>("""{"modules":[],"unrelated":true}""")

        assertThat(response.modules).isEmpty()
        assertThat(response.areaEntranceV2.list).isEmpty()
    }

    @Test
    fun `server failure remains a retryable error instead of a successful empty directory`() =
        runBlocking<Unit> {
            coEvery { BiliLiveHttpApi.getLiveList() } returns BiliResponse(-352, "risk control", data = null)

            assertThrows<RiskControlException> { repository.getRecommendedLiveAreas() }
        }
}
