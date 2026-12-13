package dev.frost819.newbv.biliapi.entity.user

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * [ToViewData] 与 [ToViewItem] 实体的单元测试。
 *
 * 覆盖 `fromToViewResponse` 与 `fromToViewItem`的字段映射
 * 与空列表处理。不依赖网络。
 */
class ToViewEntityTest {
    // ------------------------------------------------------------------
    // ToViewData.fromToViewResponse
    // ------------------------------------------------------------------

    @Test
    fun `fromToViewResponse maps list items correctly`() {
        val httpToViewData =
            dev.frost819.newbv.biliapi.http.entity.toview.ToViewData(
                list =
                    listOf(
                        dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem(
                            aid = 100L,
                            bvid = "BV100",
                            cid = 200L,
                            owner =
                                dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem.Owner(
                                    name = "up1",
                                    mid = 1L,
                                ),
                            title = "video-1",
                            pic = "http://pic.test/1",
                            videos = 3,
                            progress = 60,
                            duration = 300,
                        ),
                        dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem(
                            aid = 200L,
                            bvid = "BV200",
                            cid = 400L,
                            owner =
                                dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem.Owner(
                                    name = "up2",
                                    mid = 2L,
                                ),
                            title = "video-2",
                            pic = "http://pic.test/2",
                            videos = 1,
                            progress = 0,
                            duration = 600,
                        ),
                    ),
            )

        val result = ToViewData.fromToViewResponse(httpToViewData)

        assertThat(result.data).hasSize(2)
        assertThat(result.data[0].oid).isEqualTo(100L)
        assertThat(result.data[0].bvid).isEqualTo("BV100")
        assertThat(result.data[0].cid).isEqualTo(200L)
        assertThat(result.data[0].title).isEqualTo("video-1")
        assertThat(result.data[0].cover).isEqualTo("http://pic.test/1")
        assertThat(result.data[0].author).isEqualTo("up1")
        assertThat(result.data[0].mid).isEqualTo(1L)
        assertThat(result.data[0].duration).isEqualTo(300)
        assertThat(result.data[0].progress).isEqualTo(60)
        assertThat(result.data[0].type).isEqualTo(ToViewItemType.Archive)
    }

    @Test
    fun `fromToViewResponse with empty list returns empty data`() {
        val httpToViewData =
            dev.frost819.newbv.biliapi.http.entity.toview.ToViewData(
                list = emptyList(),
            )

        val result = ToViewData.fromToViewResponse(httpToViewData)

        assertThat(result.data).isEmpty()
    }

    // ------------------------------------------------------------------
    // ToViewItem.fromToViewItem
    // ------------------------------------------------------------------

    @Test
    fun `fromToViewItem maps all fields correctly`() {
        val httpItem =
            dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem(
                aid = 999L,
                bvid = "BV999",
                cid = 888L,
                owner =
                    dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem
                        .Owner(name = "test-up", mid = 777L, face = "https://example.com/real-avatar.png"),
                title = "test-title",
                pic = "http://cover.test",
                videos = 5,
                progress = 120,
                duration = 900,
            )

        val result = ToViewItem.fromToViewItem(httpItem)

        assertThat(result.oid).isEqualTo(999L)
        assertThat(result.bvid).isEqualTo("BV999")
        assertThat(result.cid).isEqualTo(888L)
        assertThat(result.kid).isEqualTo(0)
        assertThat(result.epid).isEqualTo(0)
        assertThat(result.seasonId).isNull()
        assertThat(result.title).isEqualTo("test-title")
        assertThat(result.cover).isEqualTo("http://cover.test")
        assertThat(result.author).isEqualTo("test-up")
        assertThat(result.authorAvatar).isEqualTo("https://example.com/real-avatar.png")
        assertThat(result.mid).isEqualTo(777L)
        assertThat(result.duration).isEqualTo(900)
        assertThat(result.progress).isEqualTo(120)
        assertThat(result.type).isEqualTo(ToViewItemType.Archive)
    }

    @Test
    fun `fromToViewItem always maps type to Archive`() {
        val httpItem =
            dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem(
                aid = 1L,
                bvid = "BV1",
                cid = 1L,
                owner =
                    dev.frost819.newbv.biliapi.http.entity.toview.ToViewItem
                        .Owner(name = "u", mid = 1L),
                title = "t",
                pic = "p",
                videos = 1,
                progress = 0,
                duration = 1,
            )

        val result = ToViewItem.fromToViewItem(httpItem)

        assertThat(result.type).isEqualTo(ToViewItemType.Archive)
        assertThat(result.authorAvatar).isNull()
    }
}
