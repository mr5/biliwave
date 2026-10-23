package dev.frost819.newbv.biliapi.repositories

import bilibili.app.card.v1.Base
import bilibili.app.card.v1.Card
import bilibili.app.card.v1.HotTopic
import bilibili.app.show.v1.PopularReply
import bilibili.app.show.v1.PopularResultReq
import bilibili.app.show.v1.RankAllResultReq
import bilibili.app.show.v1.RankListReply
import bilibili.app.show.v1.RankRegionResultReq
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.rank.PopularSource
import dev.frost819.newbv.biliapi.entity.rank.PopularVideoPage
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.video.PopularVideoCollection
import dev.frost819.newbv.biliapi.http.entity.video.PopularWeeklySeries
import io.grpc.CallOptions
import io.grpc.ClientCall
import io.grpc.ManagedChannel
import io.grpc.Metadata
import io.grpc.MethodDescriptor
import io.grpc.Status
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
import java.util.concurrent.TimeUnit

/** Dedicated sources must call their actual endpoints and keep Web/App ranking namespaces distinct. */
class PopularSourceRepositoryTest {
    private lateinit var repository: RecommendVideoRepository
    private lateinit var channels: ChannelRepository

    @BeforeEach
    fun setUp() {
        mockkObject(BiliHttpApi)
        channels = mockk()
        repository = RecommendVideoRepository(AuthRepository(), channels)
        coEvery { BiliHttpApi.getPopularVideoData(any(), any()) } throws AssertionError("Unexpected general endpoint")
        coEvery { BiliHttpApi.getPopularWeeklySeries() } throws AssertionError("Unexpected weekly endpoint")
        coEvery { BiliHttpApi.getPopularWeeklyVideos(any()) } throws AssertionError("Unexpected issue endpoint")
        coEvery { BiliHttpApi.getPopularPreciousVideos() } throws AssertionError("Unexpected precious endpoint")
        coEvery { BiliHttpApi.getPopularRanking(any()) } throws AssertionError("Unexpected ranking endpoint")
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(BiliHttpApi)
    }

    private fun archive(id: Long) =
        PopularVideoCollection.Archive(
            aid = id,
            bvid = "BV$id",
            title = "collection-$id",
            pic = "https://cover.test/$id",
            duration = 120,
            owner = PopularVideoCollection.Owner(10, "creator", "https://avatar.test/10"),
            stat = PopularVideoCollection.Stat(1234, 56),
        )

    @Test
    fun `weekly resolves latest real issue number and loads its finite collection even in App preference`() =
        runTest {
            coEvery { BiliHttpApi.getPopularWeeklySeries() } returns
                BiliResponse(
                    code = 0,
                    message = "",
                    data = PopularWeeklySeries(listOf(PopularWeeklySeries.Issue(3), PopularWeeklySeries.Issue(27))),
                )
            coEvery { BiliHttpApi.getPopularWeeklyVideos(27) } returns
                BiliResponse(code = 0, message = "", data = PopularVideoCollection(listOf(archive(1))))
            val result = repository.getPopularVideos(PopularVideoPage(), ApiType.App, PopularSource.Weekly)
            assertThat(result.list.single().bvid).isEqualTo("BV1")
            assertThat(result.list.single().authorAvatar).isEqualTo("https://avatar.test/10")
            assertThat(result.noMore).isTrue()
            coVerify(exactly = 1) { BiliHttpApi.getPopularWeeklyVideos(27) }
            coVerify(exactly = 0) { BiliHttpApi.getPopularVideoData(any(), any()) }
        }

    @Test
    fun `weekly empty issue list is legitimate empty but a failed or invalid issue response is not`() =
        runTest {
            coEvery { BiliHttpApi.getPopularWeeklySeries() } returns
                BiliResponse(code = 0, message = "", data = PopularWeeklySeries(emptyList()))
            val empty = repository.getPopularVideos(PopularVideoPage(), ApiType.Web, PopularSource.Weekly)
            assertThat(empty.list).isEmpty()
            assertThat(empty.noMore).isTrue()
            coVerify(exactly = 0) { BiliHttpApi.getPopularWeeklyVideos(any()) }
            coEvery { BiliHttpApi.getPopularWeeklySeries() } throws IOException("weekly service failed")
            val failure =
                runCatching { repository.getPopularVideos(PopularVideoPage(), ApiType.Web, PopularSource.Weekly) }
            assertThat(failure.exceptionOrNull()).isInstanceOf(IOException::class.java)
            coEvery { BiliHttpApi.getPopularWeeklySeries() } returns
                BiliResponse(code = 0, message = "", data = PopularWeeklySeries(listOf(PopularWeeklySeries.Issue(0))))
            val malformed =
                runCatching { repository.getPopularVideos(PopularVideoPage(), ApiType.Web, PopularSource.Weekly) }
            assertThat(malformed.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        }

    @Test
    fun `precious uses its own finite service and preserves exact server item order`() =
        runTest {
            coEvery { BiliHttpApi.getPopularPreciousVideos() } returns
                BiliResponse(code = 0, message = "", data = PopularVideoCollection(listOf(archive(8), archive(2))))
            val result = repository.getPopularVideos(PopularVideoPage(), ApiType.Web, PopularSource.Precious)
            assertThat(result.list.map { it.aid }).containsExactly(8L, 2L).inOrder()
            assertThat(result.noMore).isTrue()
            coVerify(exactly = 0) { BiliHttpApi.getPopularWeeklySeries() }
            coVerify(exactly = 0) { BiliHttpApi.getPopularVideoData(any(), any()) }
        }

    @Test
    fun `server risk failure remains an error rather than an empty finite collection`() =
        runTest {
            coEvery { BiliHttpApi.getPopularPreciousVideos() } returns
                BiliResponse(code = -352, message = "risk control", data = null)
            val result =
                runCatching {
                    repository.getPopularVideos(PopularVideoPage(), ApiType.Web, PopularSource.Precious)
                }
            assertThat(result.exceptionOrNull())
                .isInstanceOf(dev.frost819.newbv.biliapi.http.entity.RiskControlException::class.java)
        }

    @Test
    fun `Web ranking explicitly translates legacy technology rid rather than sending it as a current Web id`() =
        runTest {
            coEvery { BiliHttpApi.getPopularRanking(1012) } returns
                BiliResponse(code = 0, message = "", data = PopularVideoCollection(listOf(archive(30))))
            val source = PopularSource.Ranking(188, "科技数码")
            val result = repository.getPopularVideos(PopularVideoPage(), ApiType.Web, source)
            assertThat(source.rankRid).isEqualTo(188)
            assertThat(result.list.single().aid).isEqualTo(30L)
            assertThat(result.noMore).isTrue()
            coVerify(exactly = 1) { BiliHttpApi.getPopularRanking(1012) }
            coVerify(exactly = 0) { BiliHttpApi.getPopularRanking(188) }
        }

    @Test
    fun `App rank all and region invoke actual RPC requests with order page and old rid`() =
        runTest {
            val item =
                bilibili.app.show.v1.Item
                    .newBuilder()
                    .setGoto("av")
                    .setParam("42")
                    .setTitle("rank-video")
                    .setMid(10)
                    .setFace("https://face.test")
                    .setPlay(77)
                    .setDanmaku(8)
                    .build()
            val channel =
                UnaryChannel(
                    ArrayDeque(
                        listOf(
                            RankListReply.newBuilder().addAllItems(List(100) { item }).build(),
                            RankListReply.newBuilder().addItems(item).build(),
                        ),
                    ),
                )
            every { channels.requireDefaultChannel() } returns channel
            val all = repository.getPopularVideos(PopularVideoPage(), ApiType.App, PopularSource.Ranking(0, "全部"))
            assertThat(all.noMore).isFalse()
            assertThat(all.nextPage.nextWebPageNumber).isEqualTo(2)
            val region =
                repository.getPopularVideos(
                    PopularVideoPage(nextWebPageNumber = 2),
                    ApiType.App,
                    PopularSource.Ranking(188, "科技数码"),
                )
            val allRequest = channel.requests[0] as RankAllResultReq
            val regionRequest = channel.requests[1] as RankRegionResultReq
            assertThat(allRequest.order).isEqualTo("all")
            assertThat(allRequest.pn).isEqualTo(1)
            assertThat(allRequest.ps).isEqualTo(100)
            assertThat(regionRequest.rid).isEqualTo(188)
            assertThat(regionRequest.pn).isEqualTo(2)
            assertThat(regionRequest.ps).isEqualTo(100)
            assertThat(region.noMore).isTrue()
            assertThat(region.list.single().aid).isEqualTo(42L)
            assertThat(region.list.single().authorAvatar).isEqualTo("https://face.test")
            assertThat(
                channel.methods.map { it.substringAfterLast('/') },
            ).containsExactly("RankAll", "RankRegion").inOrder()
        }

    @Test
    fun `App general popular advances cursor from filtered raw cards and keeps continuation metadata`() =
        runTest {
            val card =
                Card.newBuilder().setHotTopic(
                    HotTopic.newBuilder().setBase(Base.newBuilder().setIdx(9).setParam("topic")),
                )
            val channel =
                UnaryChannel(
                    ArrayDeque(
                        listOf(
                            PopularReply
                                .newBuilder()
                                .addItems(card)
                                .setVer("next-version")
                                .build(),
                        ),
                    ),
                )
            every { channels.requireDefaultChannel() } returns channel
            val result =
                repository.getPopularVideos(
                    PopularVideoPage(nextAppIndex = 1, nextAppParam = "previous", nextAppVersion = "old-version"),
                    ApiType.App,
                )
            assertThat(result.list).isEmpty()
            assertThat(result.noMore).isFalse()
            assertThat(result.nextPage.nextAppIndex).isEqualTo(9L)
            assertThat(result.nextPage.nextAppParam).isEqualTo("topic")
            assertThat(result.nextPage.nextAppVersion).isEqualTo("next-version")
            val request = channel.requests.single() as PopularResultReq
            assertThat(request.idx).isEqualTo(1L)
            assertThat(request.lastParam).isEqualTo("previous")
            assertThat(request.ver).isEqualTo("old-version")
        }

    @Test
    fun `App popular preserves int64 cursors in both raw response and next actual request`() =
        runTest {
            val largeIndex = Int.MAX_VALUE.toLong() + 41L
            val firstReply =
                PopularReply
                    .newBuilder()
                    .addItems(
                        Card.newBuilder().setHotTopic(
                            HotTopic.newBuilder().setBase(Base.newBuilder().setIdx(largeIndex).setParam("topic-long")),
                        ),
                    ).setVer("long-version")
                    .build()
            val channel = UnaryChannel(ArrayDeque(listOf(firstReply, PopularReply.getDefaultInstance())))
            every { channels.requireDefaultChannel() } returns channel
            val first = repository.getPopularVideos(PopularVideoPage(), ApiType.App)
            assertThat(first.list).isEmpty()
            assertThat(first.noMore).isFalse()
            assertThat(first.nextPage.nextAppIndex).isEqualTo(largeIndex)
            val last = repository.getPopularVideos(first.nextPage, ApiType.App)
            assertThat(last.noMore).isTrue()
            assertThat(last.nextPage.nextAppIndex).isEqualTo(-1L)
            val request = channel.requests[1] as PopularResultReq
            assertThat(request.idx).isEqualTo(largeIndex)
            assertThat(request.lastParam).isEqualTo("topic-long")
            assertThat(request.ver).isEqualTo("long-version")
        }

    @Test
    fun `App video cards with absent goto keep valid aid while explicit non video cards stay filtered`() =
        runTest {
            val video =
                bilibili.app.card.v1.SmallCoverV5
                    .newBuilder()
                    .setBase(
                        Base
                            .newBuilder()
                            .setIdx(1)
                            .setParam("123")
                            .setTitle("video"),
                    )
            val other =
                bilibili.app.card.v1.SmallCoverV5
                    .newBuilder()
                    .setBase(
                        Base
                            .newBuilder()
                            .setIdx(2)
                            .setParam("456")
                            .setGoto("mid"),
                    )
            val channel =
                UnaryChannel(
                    ArrayDeque(
                        listOf(
                            PopularReply
                                .newBuilder()
                                .addItems(Card.newBuilder().setSmallCoverV5(video))
                                .addItems(Card.newBuilder().setSmallCoverV5(other))
                                .build(),
                        ),
                    ),
                )
            every { channels.requireDefaultChannel() } returns channel
            val result = repository.getPopularVideos(PopularVideoPage(), ApiType.App)
            assertThat(result.list.map { it.aid }).containsExactly(123L)
            assertThat(result.nextPage.nextAppIndex).isEqualTo(2L)
            assertThat(result.noMore).isFalse()
        }

    @Test
    fun `all eighteen observed menu entries have stable identities and valid separate ranking mappings`() {
        assertThat(PopularSource.all).hasSize(18)
        assertThat(PopularSource.all.map { it.id }.distinct()).hasSize(18)
        assertThat(PopularSource.hotSources.map { it.label }).containsExactly("综合热门", "每周必看", "入站必刷").inOrder()
        assertThat(PopularSource.rankingSources.map { it.label })
            .containsExactly(
                "全部",
                "动画",
                "游戏",
                "鬼畜",
                "音乐",
                "舞蹈",
                "影视",
                "娱乐",
                "知识",
                "科技数码",
                "美食",
                "汽车",
                "时尚美妆",
                "体育运动",
                "动物",
            ).inOrder()
        val old = listOf(0, 1, 4, 119, 3, 129, 181, 5, 36, 188, 211, 223, 155, 234, 217)
        val web = listOf(0, 1005, 1008, 1007, 1003, 1004, 1001, 1002, 1010, 1012, 1020, 1013, 1014, 1018, 1024)
        assertThat(PopularSource.rankingSources.map { it.rankRid }).containsExactlyElementsIn(old).inOrder()
        assertThat(
            PopularSource.rankingSources.map {
                (it as PopularSource.Ranking).webRid
            },
        ).containsExactlyElementsIn(web).inOrder()
        PopularSource.all.forEach { assertThat(PopularSource.fromId(it.id)).isEqualTo(it) }
        assertThat(PopularSource.fromId("future-unknown")).isEqualTo(PopularSource.General)
        assertThrows<IllegalArgumentException> { PopularSource.Ranking(1005, "wrong namespace").webRid }
        assertThrows<IllegalArgumentException> { PopularSource.Ranking(24, "child region").webRid }
    }

    @Test
    fun `collection fixture decodes real shared fields without requiring full view response`() {
        val json = Json { ignoreUnknownKeys = true }
        val fixture = """{"list":[{"aid":12,"bvid":"BV12","title":"sample","pic":"cover",
            "duration":64,"owner":{"mid":2,"name":"author","face":"face"},
            "stat":{"view":5000000000,"danmaku":123},"pts":555}]}"""
        val item =
            json
                .decodeFromString<PopularVideoCollection>(fixture)
                .list
                .single()
                .toUgcItem()
        assertThat(item.aid).isEqualTo(12L)
        assertThat(item.bvid).isEqualTo("BV12")
        assertThat(item.duration).isEqualTo(64)
        assertThat(item.play).isEqualTo(Int.MAX_VALUE)
        assertThat(item.danmaku).isEqualTo(123)
        assertThat(item.authorMid).isEqualTo(2L)
        assertThat(item.authorAvatar).isEqualTo("face")
        val missing =
            json
                .decodeFromString<PopularVideoCollection>("""{"list":[{"aid":1,"title":"x","pic":"p"}]}""")
                .list
                .single()
                .toUgcItem()
        assertThat(missing.play).isEqualTo(-1)
        assertThat(missing.danmaku).isEqualTo(-1)
        assertThat(missing.authorMid).isNull()
        assertThrows<SerializationException> { json.decodeFromString<PopularVideoCollection>("{}") }
    }

    /** Captures real generated gRPC calls without a server, network, credentials or additional dependencies. */
    private class UnaryChannel(
        private val responses: ArrayDeque<Any>,
    ) : ManagedChannel() {
        val requests = mutableListOf<Any>()
        val methods = mutableListOf<String>()
        private var closed = false

        override fun authority(): String = "popular-source-unit-test"

        override fun shutdown(): ManagedChannel = apply { closed = true }

        override fun shutdownNow(): ManagedChannel = shutdown()

        override fun isShutdown(): Boolean = closed

        override fun isTerminated(): Boolean = closed

        override fun awaitTermination(
            timeout: Long,
            unit: TimeUnit,
        ): Boolean = closed

        override fun <ReqT : Any?, RespT : Any?> newCall(
            methodDescriptor: MethodDescriptor<ReqT, RespT>,
            callOptions: CallOptions,
        ): ClientCall<ReqT, RespT> {
            methods += methodDescriptor.fullMethodName
            @Suppress("UNCHECKED_CAST")
            val response = responses.removeFirst() as RespT
            return object : ClientCall<ReqT, RespT>() {
                private lateinit var listener: Listener<RespT>

                override fun start(
                    responseListener: Listener<RespT>,
                    headers: Metadata,
                ) {
                    listener = responseListener
                }

                override fun request(numMessages: Int) = Unit

                override fun cancel(
                    message: String?,
                    cause: Throwable?,
                ) = Unit

                override fun sendMessage(message: ReqT) {
                    requests += requireNotNull(message)
                }

                override fun halfClose() {
                    listener.onMessage(response)
                    listener.onClose(Status.OK, Metadata())
                }
            }
        }
    }
}
