package dev.frost819.newbv.biliapi.entity.user

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.dynamic.DynamicPortalData
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

/** 验证 portal 原始响应字段，避免将视频作者误当作未读作者。 */
class DynamicPortalDataTest {
    @Test
    fun `portal decodes real uname and boolean flags and name alias`() {
        val payload =
            """
            {"code":0,"message":"0","ttl":1,"data":{"my_info":{"mid":999},"live_users":null,
            "up_list":[{"mid":123,"uname":"Updated","face":"https://example.com/123.png","has_update":true},
            {"mid":456,"name":"Read","face":"","has_update":false}]}}
            """.trimIndent()
        val result =
            Json {
                ignoreUnknownKeys = true
            }.decodeFromString<BiliResponse<DynamicPortalData>>(payload).getResponseData()

        assertThat(result.upList.map { it.mid }).containsExactly(123L, 456L).inOrder()
        assertThat(result.upList.map { it.hasUpdate }).containsExactly(true, false).inOrder()
        assertThat(result.upList.first().name).isEqualTo("Updated")
        assertThat(result.upList.last().name).isEqualTo("Read")
        assertThat(result.upList.first().face).isEqualTo("https://example.com/123.png")
    }

    @Test
    fun `absent optional up_list does not fabricate authors`() {
        assertThat(Json.decodeFromString<DynamicPortalData>("{}").upList).isEmpty()
    }
}
