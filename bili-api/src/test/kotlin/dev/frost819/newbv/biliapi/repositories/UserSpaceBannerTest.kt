package dev.frost819.newbv.biliapi.repositories

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.user.UserCardData
import dev.frost819.newbv.biliapi.http.entity.user.UserInfoData
import dev.frost819.newbv.biliapi.http.entity.user.Vip
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

/** 真实公开名片 fixture 验证空 top_photo 的同作者头图补充，不将灰色会员图形误报权益。 */
class UserSpaceBannerTest {
    private lateinit var repository: UserRepository
    private val card by lazy {
        val text = checkNotNull(javaClass.getResource("/user/sipeed-card-photo.json")).readText()
        Json { ignoreUnknownKeys = true }.decodeFromString<UserCardData>(text)
    }

    @BeforeEach
    fun setUp() {
        mockkObject(BiliHttpApi)
        repository = UserRepository(AuthRepository(), ChannelRepository())
        coEvery { BiliHttpApi.getUserInfo(MID) } returns BiliResponse(0, "", data = profile(""))
        coEvery { BiliHttpApi.getUserCardInfo(MID, true) } returns BiliResponse(0, "", data = card)
    }

    @AfterEach
    fun tearDown() = unmockkObject(BiliHttpApi)

    @Test
    fun `actual photo card fills missing banner while preserving primary profile and inactive VIP`() =
        runTest {
            val result = repository.getUserInfo(MID)
            assertThat(result.topPhoto).isEqualTo(card.space?.lImg)
            assertThat(result.topPhoto).isNotEmpty()
            assertThat(result.name).isEqualTo("primary-profile")
            assertThat(result.face).isEqualTo("primary-avatar")
            assertThat(result.sign).isEqualTo("primary-sign")
            assertThat(result.level).isEqualTo(4)
            assertThat(result.vipLabel).isNull()
            assertThat(result.bannerLoadFailed).isFalse()
            assertThat(card.card.vip.status).isEqualTo(0)
            assertThat(card.card.vip.type).isEqualTo(0)
            assertThat(card.card.vip.label.text).isEmpty()
            coVerify(exactly = 1) { BiliHttpApi.getUserCardInfo(MID, photo = true) }
        }

    @Test
    fun `custom primary banner does not request or replace it with default card image`() =
        runTest {
            coEvery { BiliHttpApi.getUserInfo(MID) } returns
                BiliResponse(0, "", data = profile("custom-primary-banner"))
            val result = repository.getUserInfo(MID)
            assertThat(result.topPhoto).isEqualTo("custom-primary-banner")
            coVerify(exactly = 0) { BiliHttpApi.getUserCardInfo(any(), any()) }
        }

    @Test
    fun `small card image is fallback and a genuinely absent banner stays empty without false error`() =
        runTest {
            coEvery { BiliHttpApi.getUserCardInfo(MID, true) } returns
                BiliResponse(0, "", data = card.copy(space = UserCardData.Space(sImg = "real-small-image", lImg = "")))
            assertThat(repository.getUserInfo(MID).topPhoto).isEqualTo("real-small-image")
            coEvery { BiliHttpApi.getUserCardInfo(MID, true) } returns
                BiliResponse(0, "", data = card.copy(space = null))
            val result = repository.getUserInfo(MID)
            assertThat(result.topPhoto).isEmpty()
            assertThat(result.bannerLoadFailed).isFalse()
        }

    @Test
    fun `supplement error and mismatched author preserve successful profile with retry marker`() =
        runTest {
            coEvery { BiliHttpApi.getUserCardInfo(MID, true) } throws IOException("public banner unavailable")
            val failed = repository.getUserInfo(MID)
            assertThat(failed.name).isEqualTo("primary-profile")
            assertThat(failed.level).isEqualTo(4)
            assertThat(failed.topPhoto).isEmpty()
            assertThat(failed.bannerLoadFailed).isTrue()
            coEvery { BiliHttpApi.getUserCardInfo(MID, true) } returns
                BiliResponse(0, "", data = card.copy(card = card.card.copy(mid = "999")))
            val mismatched = repository.getUserInfo(MID)
            assertThat(mismatched.topPhoto).isEmpty()
            assertThat(mismatched.bannerLoadFailed).isTrue()
        }

    @Test
    fun `cancelling supplemental banner propagates cancellation instead of publishing success`() =
        runTest {
            coEvery { BiliHttpApi.getUserCardInfo(MID, true) } throws CancellationException("screen closed")
            assertThrows<CancellationException> { repository.getUserInfo(MID) }
        }

    private fun profile(banner: String): UserInfoData =
        mockk {
            every { mid } returns MID
            every { name } returns "primary-profile"
            every { face } returns "primary-avatar"
            every { sign } returns "primary-sign"
            every { level } returns 4
            every { topPhoto } returns banner
            every { isFollowed } returns false
            every { vip } returns mockk<Vip> { every { status } returns 0 }
        }

    private companion object {
        const val MID = 1806004244L
    }
}
