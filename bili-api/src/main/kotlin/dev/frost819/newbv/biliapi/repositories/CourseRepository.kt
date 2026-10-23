package dev.frost819.newbv.biliapi.repositories

import dev.frost819.newbv.biliapi.entity.DashAudio
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CoursePermissionException
import dev.frost819.newbv.biliapi.entity.course.CoursePlayUrl
import dev.frost819.newbv.biliapi.entity.course.CourseProgress
import dev.frost819.newbv.biliapi.entity.course.PurchasedCoursesPage
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.AuthFailureException
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 已购课程、真实课程分集和专用播放地址。
 *
 * API 来源：
 * https://github.com/lifegpc/bili/blob/master/JSONParser2.py （getchel 已购分页）
 * https://github.com/BACNext/bilibili-API-collect-backup/blob/master/docs/cheese/info.md
 * https://github.com/BACNext/bilibili-API-collect-backup/blob/master/docs/cheese/videostream_url.md
 *
 * 使用当前登录 Cookie；不创建订单，也不替用户购买课程。
 */
class CourseRepository(
    private val authRepository: AuthRepository,
) {
    private val mutableProgress = MutableStateFlow<Map<Long, CourseProgress>>(emptyMap())
    private var progressOwner: String? = null

    /** 当前会话内的学习进度，用于播放器返回详情时即时更新继续学习入口。 */
    val localProgress = mutableProgress.asStateFlow()

    /** 同步课程本地进度；切换登录会话后不保留上个账户的数据。 */
    fun rememberProgress(
        seasonId: Long,
        episodeId: Long,
        time: Int,
    ) {
        synchronizeProgressOwner()
        if (seasonId <= 0L || episodeId <= 0L) return
        mutableProgress.update { it + (seasonId to CourseProgress(episodeId, time)) }
    }

    @Synchronized
    private fun synchronizeProgressOwner() {
        val session = authRepository.sessionData
        if (session != progressOwner) {
            progressOwner = session
            mutableProgress.value = emptyMap()
        }
    }

    private fun CourseDetail.withLocalProgress(): CourseDetail =
        mutableProgress.value[seasonId]?.let { copy(userStatus = userStatus.copy(progress = it)) } ?: this

    /** 加载已购课程的一页，匿名会话直接进入登录状态而非假空列表。 */
    suspend fun getPurchasedCourses(
        page: Int = 1,
        pageSize: Int = 20,
    ): PurchasedCoursesPage {
        synchronizeProgressOwner()
        if (authRepository.sessionData.isNullOrBlank()) throw AuthFailureException("请登录后查看已购课程")
        val result = BiliHttpApi.getPurchasedCourses(page, pageSize).courseData()
        check(result.data.orEmpty().all { it.courseId > 0L }) { "课程列表缺少有效课程 ID" }
        check(result.total >= 0) { "课程总数无效" }
        check(page > 1 || result.total == 0 || result.data.orEmpty().isNotEmpty()) { "课程列表与总数不一致" }
        return result
    }

    /** 加载完整课程及全部分集，避免详情接口只返回前 50 集时截断目录。 */
    suspend fun getCourseDetail(seasonId: Long): CourseDetail {
        require(seasonId > 0L)
        synchronizeProgressOwner()
        val detail = BiliHttpApi.getCourseDetail(seasonId).courseData()
        check(detail.seasonId == seasonId) { "课程详情与请求 ID 不匹配" }
        if (!detail.episodePage.next && detail.episodes.size >= detail.episodePage.total) {
            return detail.withLocalProgress()
        }
        val episodes = linkedMapOf<Long, dev.frost819.newbv.biliapi.entity.course.CourseEpisode>()
        var page = 1
        var expectedTotal = detail.episodePage.total
        do {
            val response = BiliHttpApi.getCourseEpisodes(seasonId, page, 50).courseData()
            expectedTotal = maxOf(expectedTotal, response.page.total)
            check(response.items.all { it.id > 0L }) { "课程目录缺少有效分集 ID" }
            val previousSize = episodes.size
            response.items.forEach { episodes[it.id] = it }
            check(!response.page.next || episodes.size > previousSize) { "课程分集分页未返回新内容" }
            page++
        } while (response.page.next)
        check(episodes.size >= expectedTotal) { "课程目录未完整加载" }
        return detail.copy(episodes = episodes.values.toList()).withLocalProgress()
    }

    /** 通过课程专用 API 取流；课程 EP 不进入番剧或普通视频接口。 */
    suspend fun getPlayData(
        aid: Long,
        cid: Long,
        episodeId: Long,
    ): PlayData = BiliHttpApi.getCoursePlayUrl(aid, cid, episodeId).courseData().toPlayData()

    /** 上报课程学习进度，按 type=10 使用课程 ID 空间；不修改购买状态。 */
    suspend fun sendHeartbeat(
        aid: Long,
        cid: Long,
        episodeId: Long,
        seasonId: Long,
        time: Int,
    ) {
        val csrf = authRepository.biliJct?.takeIf { it.isNotBlank() } ?: return
        BiliHttpApi.sendCourseHeartbeat(aid, cid, episodeId, seasonId, time, csrf).checkCourseCode()
    }
}

private fun <T> BiliResponse<T>.courseData(): T {
    checkCourseCode()
    return getResponseData()
}

private fun BiliResponse<*>.checkCourseCode() {
    when (code) {
        -101, 401 -> throw AuthFailureException(message.ifBlank { "登录已失效，请重新登录" })
        -403, 403 -> throw CoursePermissionException(message.ifBlank { "当前账号没有该课程的观看权限" })
        0 -> Unit
        else -> throw IllegalStateException(message.ifBlank { "课程接口错误 ($code)" })
    }
}

/** 将合法课程媒体数据交给既有 Media3 选流流程，不把普通 DURL 错判为试看。 */
internal fun CoursePlayUrl.toPlayData(): PlayData {
    if (isDrm) throw CoursePermissionException("该课程使用受保护播放格式，当前播放器无法播放")
    val videos =
        dash
            ?.video
            .orEmpty()
            .map {
                DashVideo(
                    quality = it.id,
                    baseUrl = it.baseUrl,
                    bandwidth = it.bandwidth,
                    codecId = it.codecId,
                    width = it.width,
                    height = it.height,
                    frameRate = it.frameRate,
                    backUrl = it.backupUrl,
                    codecs = it.codecs.takeIf { codec -> codec.isNotBlank() },
                )
            }.ifEmpty {
                check(durl.size <= 1) { "课程返回多段视频格式，当前播放器无法合并播放" }
                durl.map {
                    DashVideo(quality, it.url, 0, videoCodecId, 0, 0, "", it.backupUrl)
                }
            }
    check(videos.isNotEmpty() && videos.all { it.baseUrl.isNotBlank() }) { "课程未返回可播放视频" }
    val audios = dash?.audio.orEmpty().map { DashAudio(it.baseUrl, it.bandwidth, it.id, it.backupUrl) }

    fun dev.frost819.newbv.biliapi.entity.course.CourseDashTrack.audio() = DashAudio(baseUrl, bandwidth, id, backupUrl)
    return PlayData(
        dashVideos = videos,
        dashAudios = audios,
        dolby =
            dash
                ?.dolby
                ?.audio
                ?.firstOrNull()
                ?.audio(),
        flac = dash?.flac?.audio?.audio(),
        needPay = isPreview != 0,
    )
}
