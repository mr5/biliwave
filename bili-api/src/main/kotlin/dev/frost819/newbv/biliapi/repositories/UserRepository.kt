package dev.frost819.newbv.biliapi.repositories

import bilibili.app.dynamic.v2.DynamicGrpcKt
import bilibili.app.dynamic.v2.Refresh
import bilibili.app.dynamic.v2.dynVideoReq
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.DynamicUpdatedAuthor
import dev.frost819.newbv.biliapi.entity.user.DynamicVideoData
import dev.frost819.newbv.biliapi.entity.user.FollowedUser
import dev.frost819.newbv.biliapi.entity.user.SpaceCollection
import dev.frost819.newbv.biliapi.entity.user.SpaceCollectionData
import dev.frost819.newbv.biliapi.entity.user.SpaceCollectionKind
import dev.frost819.newbv.biliapi.entity.user.SpaceVideo
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoData
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoPage
import dev.frost819.newbv.biliapi.entity.user.UserSpaceInfo
import dev.frost819.newbv.biliapi.entity.user.UserSpaceStats
import dev.frost819.newbv.biliapi.grpc.utils.handleGrpcException
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.user.FollowAction
import dev.frost819.newbv.biliapi.http.entity.user.FollowActionSource
import dev.frost819.newbv.biliapi.http.entity.user.RelationType
import dev.frost819.newbv.biliapi.http.util.toSmartDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.ceil

class UserRepository(
    private val authRepository: AuthRepository,
    private val channelRepository: ChannelRepository,
) {
    private val dynamicStub
        get() =
            runCatching {
                DynamicGrpcKt.DynamicCoroutineStub(channelRepository.requireDefaultChannel())
            }.getOrNull()

    private suspend fun modifyFollow(
        mid: Long,
        action: FollowAction,
        preferApiType: ApiType,
    ): Boolean {
        val response =
            when (preferApiType) {
                ApiType.Web ->
                    BiliHttpApi.modifyFollow(
                        mid = mid,
                        action = action,
                        actionSource = FollowActionSource.Space,
                        csrf = authRepository.biliJct,
                    )

                ApiType.App ->
                    BiliHttpApi.modifyFollow(
                        mid = mid,
                        action = action,
                        actionSource = FollowActionSource.Space,
                        accessKey = authRepository.accessToken,
                    )
            }
        return response.code == 0
    }

    suspend fun followUser(
        mid: Long,
        preferApiType: ApiType,
    ): Boolean = modifyFollow(mid, FollowAction.AddFollow, preferApiType)

    suspend fun unfollowUser(
        mid: Long,
        preferApiType: ApiType,
    ): Boolean = modifyFollow(mid, FollowAction.DelFollow, preferApiType)

    suspend fun checkIsFollowing(mid: Long): Boolean? {
        if (authRepository.sessionData == null && authRepository.accessToken == null) return null
        return runCatching {
            val response = BiliHttpApi.getRelations(mid = mid).getResponseData()
            listOf(
                RelationType.Followed,
                RelationType.FollowedQuietly,
                RelationType.BothFollowed,
            ).contains(response.relation.attribute)
        }.onFailure {
            it.printStackTrace()
        }.getOrNull()
    }

    suspend fun getFollowingUpCount(
        mid: Long,
        preferApiType: ApiType,
    ): Int {
        if (authRepository.sessionData == null && authRepository.accessToken == null) return 0
        return runCatching {
            val response =
                when (preferApiType) {
                    ApiType.Web ->
                        BiliHttpApi.getRelationStat(mid = mid)
                    ApiType.App ->
                        BiliHttpApi.getRelationStat(
                            mid = mid,
                            accessKey = authRepository.accessToken,
                        )
                }.getResponseData()
            response.following
        }.onFailure {
            it.printStackTrace()
        }.getOrNull() ?: 0
    }

    suspend fun addSeasonFollow(
        seasonId: Int,
        preferApiType: ApiType,
    ): String =
        when (preferApiType) {
            ApiType.Web ->
                BiliHttpApi
                    .addSeasonFollow(
                        seasonId = seasonId,
                        csrf = authRepository.biliJct!!,
                    ).getResponseData()
                    .toast

            ApiType.App ->
                BiliHttpApi
                    .addSeasonFollowApp(
                        seasonId = seasonId,
                        accessKey = authRepository.accessToken ?: "",
                    ).getResponseData()
                    .toast
        }

    suspend fun delSeasonFollow(
        seasonId: Int,
        preferApiType: ApiType,
    ): String =
        when (preferApiType) {
            ApiType.Web ->
                BiliHttpApi
                    .delSeasonFollow(
                        seasonId = seasonId,
                        csrf = authRepository.biliJct!!,
                    ).getResponseData()
                    .toast

            ApiType.App ->
                BiliHttpApi
                    .delSeasonFollowApp(
                        seasonId = seasonId,
                        accessKey = authRepository.accessToken ?: "",
                    ).getResponseData()
                    .toast
        }

    /**
     * 获取用户空间信息（昵称、头像、签名、等级、关注状态等）。
     *
     * 对应接口：`GET /x/space/wbi/acc/info`；主接口未给头图时补读同作者名片 `photo=true`。
     */
    suspend fun getUserInfo(mid: Long): UserSpaceInfo {
        val response = BiliHttpApi.getUserInfo(uid = mid).getResponseData()
        val info = UserSpaceInfo.fromUserInfoData(response)
        check(info.mid == mid) { "User profile belongs to another author" }
        if (info.topPhoto.isNotBlank()) return info
        return try {
            val card = BiliHttpApi.getUserCardInfo(uid = mid, photo = true).getResponseData()
            check(card.card.mid.toLongOrNull() == mid) { "User banner belongs to another author" }
            info.copy(topPhoto = card.space?.lImg?.takeIf { it.isNotBlank() } ?: card.space?.sImg.orEmpty())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Keep successful identity/level/VIP fields and let the page retry the failed supplement.
            info.copy(bannerLoadFailed = true)
        }
    }

    /** 获取公开的真实关注 / 粉丝统计；网络与权限错误照常抛出。 */
    suspend fun getUserSpaceStats(mid: Long): UserSpaceStats {
        val data = BiliHttpApi.getRelationStat(mid = mid).getResponseData()
        check(data.mid == mid) { "User statistics belong to another author" }
        return UserSpaceStats(mid = data.mid, following = data.following, follower = data.follower)
    }

    /** 获取投稿分区目录与总数；此目录来自 Web tlist，App 投稿游标不包含它。 */
    suspend fun getSpaceCategories(mid: Long): SpaceVideoData =
        SpaceVideoData.fromWebSpaceVideoData(
            BiliHttpApi.getWebUserSpaceVideos(mid = mid, pageSize = 1).getResponseData(),
        )

    /** 获取作者投稿；非零 tid 走支持该筛选的 Web 接口，全部投稿保留首选通道。 */
    suspend fun getSpaceVideos(
        mid: Long,
        order: SpaceVideoOrder = SpaceVideoOrder.PubDate,
        page: SpaceVideoPage = SpaceVideoPage(),
        preferApiType: ApiType,
        tid: Int = 0,
    ): SpaceVideoData =
        when (if (tid > 0) ApiType.Web else preferApiType) {
            ApiType.Web -> {
                val webSpaceVideoData =
                    BiliHttpApi
                        .getWebUserSpaceVideos(
                            mid = mid,
                            order = order.value,
                            tid = tid,
                            pageNumber = page.nextWebPageNumber,
                            pageSize = page.nextWebPageSize,
                        ).getResponseData()
                SpaceVideoData.fromWebSpaceVideoData(webSpaceVideoData)
            }

            ApiType.App -> {
                val appSpaceVideoData =
                    BiliHttpApi
                        .getAppUserSpaceVideos(
                            mid = mid,
                            lastAvid = page.lastAvid,
                            order = order.value,
                            ts = System.currentTimeMillis(),
                            accessKey = authRepository.accessToken ?: "",
                        ).getResponseData()
                SpaceVideoData.fromAppSpaceVideoData(appSpaceVideoData)
            }
        }

    /** 读取作者真实合集 / 系列目录，不用投稿预览冒充完整合集列表。 */
    suspend fun getSpaceCollections(
        mid: Long,
        page: Int = 1,
    ): SpaceCollectionData {
        val data = BiliHttpApi.getUserSpaceCollections(mid, pageNumber = page).getResponseData().itemsLists
        val entries =
            data.seasons.map { it to SpaceCollectionKind.Season } +
                data.series.map { it to SpaceCollectionKind.Series }
        val items =
            entries
                .mapNotNull { (entry, kind) ->
                    val meta = entry.meta
                    check(meta.total >= 0) { "Author collection count is invalid" }
                    val id = if (kind == SpaceCollectionKind.Season) meta.seasonId else meta.seriesId
                    if (id <= 0 || meta.name.isBlank() || (meta.mid > 0 && meta.mid != mid)) return@mapNotNull null
                    SpaceCollection(
                        mid = mid,
                        id = id,
                        kind = kind,
                        title = meta.name,
                        cover =
                            meta.cover.ifBlank {
                                entry.archives
                                    .firstOrNull()
                                    ?.pic
                                    .orEmpty()
                            },
                        count = meta.total,
                    )
                }.distinctBy { it.key }
        val size = data.page.pageSize.takeIf { it > 0 } ?: 20
        return SpaceCollectionData(items, nextPage = page + 1, hasMore = page.toLong() * size < data.page.total)
    }

    /** 读取所选 UGC 合集 / 系列成员，使用其真实身份与分页接口。 */
    suspend fun getSpaceCollectionVideos(
        collection: SpaceCollection,
        page: SpaceVideoPage,
    ): SpaceVideoData {
        val response =
            when (collection.kind) {
                SpaceCollectionKind.Season ->
                    BiliHttpApi.getUserSpaceSeasonVideos(
                        collection.mid,
                        collection.id,
                        page.nextWebPageNumber,
                        page.nextWebPageSize,
                    )
                SpaceCollectionKind.Series ->
                    BiliHttpApi.getUserSpaceSeriesVideos(
                        collection.mid,
                        collection.id,
                        page.nextWebPageNumber,
                        page.nextWebPageSize,
                    )
            }.getResponseData()
        val size =
            response.page.pageSize.takeIf { it > 0 }
                ?: response.page.size.takeIf { it > 0 } ?: page.nextWebPageSize
        return SpaceVideoData(
            videos =
                response.archives.map { item ->
                    SpaceVideo(
                        aid = item.aid,
                        bvid = item.bvid,
                        title = item.title,
                        cover = item.pic,
                        author = "",
                        duration = item.duration,
                        play =
                            item.stat
                                ?.view
                                ?.coerceIn(0, Int.MAX_VALUE.toLong())
                                ?.toInt() ?: -1,
                        danmaku = item.stat?.danmaku ?: -1,
                        pubTime = (item.pubdate ?: item.ctime)?.takeIf { it > 0 }?.toSmartDate(),
                        playbackPosition = item.playbackPosition,
                    )
                },
            page =
                SpaceVideoPage(
                    hasNext = page.nextWebPageNumber.toLong() * size < response.page.total,
                    nextWebPageNumber = page.nextWebPageNumber + 1,
                    nextWebPageSize = size,
                ),
            totalCount = response.page.total,
        )
    }

    /**
     * 获取动态视频。首屏同时提供真实关注作者更新状态，作者栏失败由 authorsError 单独报告。
     * Web 使用 Cookie 鉴权；App 使用已初始化的 gRPC 通道。分页不重复请求作者列表。
     */
    suspend fun getDynamicVideos(
        page: Int,
        offset: String,
        updateBaseline: String,
        preferApiType: ApiType,
    ): DynamicVideoData =
        when (preferApiType) {
            ApiType.Web ->
                coroutineScope {
                    val authorsRequest =
                        if (offset.isEmpty()) {
                            async {
                                try {
                                    val authors =
                                        withTimeout(3_000L) {
                                            BiliHttpApi.getDynamicPortal().getResponseData().upList.map {
                                                DynamicUpdatedAuthor(
                                                    mid = it.mid,
                                                    name = it.name,
                                                    face = it.face,
                                                    hasUpdate = it.hasUpdate,
                                                )
                                            }
                                        }
                                    authors to false
                                } catch (_: TimeoutCancellationException) {
                                    // 仅隔离作者请求自身的超时，调用方取消或总超时仍须传播。
                                    currentCoroutineContext().ensureActive()
                                    emptyList<DynamicUpdatedAuthor>() to true
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    emptyList<DynamicUpdatedAuthor>() to true
                                }
                            }
                        } else {
                            null
                        }
                    val responseData =
                        BiliHttpApi
                            .getDynamicList(
                                type = "video",
                                page = page,
                                offset = offset,
                            ).getResponseData()
                    val videos = DynamicVideoData.fromDynamicData(responseData)
                    val authors = authorsRequest?.await()
                    if (authors == null) {
                        videos
                    } else {
                        videos.copy(updatedAuthors = authors.first, authorsError = authors.second)
                    }
                }

            ApiType.App -> {
                // App 通道未就绪时给出明确异常，而不是在 !! 处抛 NPE，
                // 便于上层统一处理为错误状态并提供重试
                val stub = dynamicStub ?: throw IllegalStateException("App gRPC channel is not initialized")
                runCatching {
                    stub.dynVideo(
                        dynVideoReq {
                            this.page = page
                            this.offset = offset
                            this.updateBaseline = updateBaseline
                            localTime = 8
                            refreshType =
                                if (offset == "") Refresh.refresh_new else Refresh.refresh_history
                        },
                    )
                }.getOrElse { handleGrpcException(it) }
                    .let { reply ->
                        val data = DynamicVideoData.fromDynamicData(reply)
                        if (offset.isEmpty()) data else data.copy(updatedAuthors = emptyList())
                    }
            }
        }

    suspend fun getFollowedUsers(
        mid: Long,
        preferApiType: ApiType,
    ): List<FollowedUser> =
        when (preferApiType) {
            ApiType.Web -> {
                val result = mutableListOf<FollowedUser>()
                val firstResponse =
                    BiliHttpApi
                        .getUserFollow(
                            mid = mid,
                        ).getResponseData()
                val userCount = firstResponse.total
                val pageCount = ceil((userCount.toFloat() / 50)).toInt()
                result.addAll(firstResponse.list.map { FollowedUser.fromHttpFollowedUser(it) })
                withContext(Dispatchers.IO) {
                    (2..pageCount)
                        .map { pageNumber ->
                            async {
                                BiliHttpApi
                                    .getUserFollow(
                                        mid = mid,
                                        pageNumber = pageNumber,
                                    ).getResponseData()
                            }
                        }.awaitAll()
                        .forEach { userFollowData ->
                            result.addAll(userFollowData.list.map { FollowedUser.fromHttpFollowedUser(it) })
                        }
                }
                result
            }

            ApiType.App -> {
                val result = mutableListOf<FollowedUser>()
                val firstResponse =
                    BiliHttpApi
                        .getUserFollow(
                            mid = mid,
                            accessKey = authRepository.accessToken,
                        ).getResponseData()
                val userCount = firstResponse.total
                val pageCount = ceil((userCount.toFloat() / 50)).toInt()
                result.addAll(firstResponse.list.map { FollowedUser.fromHttpFollowedUser(it) })
                withContext(Dispatchers.IO) {
                    (2..pageCount)
                        .map { pageNumber ->
                            async {
                                BiliHttpApi
                                    .getUserFollow(
                                        mid = mid,
                                        pageNumber = pageNumber,
                                        accessKey = authRepository.accessToken,
                                    ).getResponseData()
                            }
                        }.awaitAll()
                        .forEach { userFollowData ->
                            result.addAll(userFollowData.list.map { FollowedUser.fromHttpFollowedUser(it) })
                        }
                }
                result
            }
        }
}
