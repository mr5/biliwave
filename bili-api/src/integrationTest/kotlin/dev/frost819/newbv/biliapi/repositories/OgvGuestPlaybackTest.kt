package dev.frost819.newbv.biliapi.repositories

import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/** 访客契约冒烟，只取公开分集元数据，不输出凭据和播放地址。 */
class OgvGuestPlaybackTest {
    @Test
    fun moviePreviews() =
        runBlocking {
            val device = checkNotNull(BiliHttpApi.fetchBuvid3FromSpi())
            BiliHttpApi.init(device.buvid3, device.deviceCookies)
            val repository = VideoPlayRepository(AuthRepository(), ChannelRepository())
            for (epid in listOf(8390008, 8402282, 8612096, 8566154, 8012073)) {
                val data = repository.getPgcPlayData(null, null, epid, preferApiType = ApiType.Web)
                check(data.dashVideos.any { it.baseUrl.isNotBlank() }) { "EP $epid 未返回可用轨道" }
                check(!data.needPay || data.dashVideos.all { it.widevine == null }) { "EP $epid 试看轨道异常" }
            }
        }
}
