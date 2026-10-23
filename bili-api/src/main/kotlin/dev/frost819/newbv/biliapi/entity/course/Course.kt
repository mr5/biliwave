package dev.frost819.newbv.biliapi.entity.course

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

/** 已购课程的单页响应；服务端列表位于 envelope.data.data，不能把缺失字段当作空列表。 */
@Serializable
data class PurchasedCoursesPage(
    val data: List<CourseSummary>?,
    val total: Int,
)

/** 已购课程卡片，课程 ID 不与番剧 season ID 混用。 */
@Serializable
data class CourseSummary(
    val id: Long = 0L,
    @SerialName("season_id") val seasonId: Long = 0L,
    val title: String,
    val cover: String = "",
    @SerialName("ep_count") val episodeCount: Int = 0,
) {
    /** 已购接口通常使用 id，部分版本使用 season_id。 */
    val courseId: Long get() = id.takeIf { it > 0L } ?: seasonId
}

/** 课程详情及当前账号的学习状态。 */
@Serializable
data class CourseDetail(
    @SerialName("season_id") val seasonId: Long,
    val title: String,
    val cover: String = "",
    val subtitle: String = "",
    @Required val episodes: List<CourseEpisode> = emptyList(),
    @Required @SerialName("episode_page") val episodePage: CourseEpisodePage = CourseEpisodePage(),
    @SerialName("up_info") val author: CourseAuthor = CourseAuthor(),
    @SerialName("user_status") val userStatus: CourseUserStatus = CourseUserStatus(),
    @SerialName("release_info") val releaseInfo: String = "",
    val stat: CourseStat = CourseStat(),
)

/** 课程讲师资料。 */
@Serializable
data class CourseAuthor(
    val mid: Long = 0L,
    val uname: String = "",
    val avatar: String = "",
    val brief: String = "",
)

/** 课程播放统计。 */
@Serializable
data class CourseStat(
    val play: Int? = null,
)

/** 已购权益与最近学习进度，来源于课程详情接口。 */
@Serializable
data class CourseUserStatus(
    val payed: Int = 0,
    val progress: CourseProgress? = null,
)

/** 课程学习进度，时间单位为秒。 */
@Serializable
data class CourseProgress(
    @SerialName("last_ep_id") val episodeId: Long = 0L,
    @SerialName("last_time") val time: Int = 0,
)

/** 课程分集，status=1 表示接口允许观看；其余权限仍以取流接口为最终依据。 */
@Serializable
data class CourseEpisode(
    val id: Long,
    val aid: Long,
    val cid: Long,
    val title: String,
    val cover: String = "",
    val index: Int = 0,
    val duration: Int = 0,
    val status: Int = 0,
    val watched: Boolean = false,
    val watchedHistory: Int = 0,
    @SerialName("release_date") val releaseDate: Long = 0L,
)

/** 课程分集分页信息。 */
@Serializable
data class CourseEpisodePage(
    val next: Boolean = false,
    val num: Int = 1,
    val size: Int = 50,
    val total: Int = 0,
)

/** 独立分集接口的单页响应。 */
@Serializable
data class CourseEpisodesPage(
    val items: List<CourseEpisode>,
    val page: CourseEpisodePage,
)

/** 课程专用取流结构；DURL 不等同于试看，权限由 is_preview/接口错误码决定。 */
@Serializable
data class CoursePlayUrl(
    val quality: Int = 0,
    @SerialName("video_codecid") val videoCodecId: Int = 7,
    @SerialName("is_preview") val isPreview: Int = 0,
    @SerialName("is_drm") val isDrm: Boolean = false,
    @SerialName("has_paid") val hasPaid: Boolean = false,
    @SerialName("timelength") val timeLength: Long = 0L,
    val dash: CourseDash? = null,
    val durl: List<CourseDurl> = emptyList(),
)

/** 课程取流被服务端拒绝，不将未购买/失效权益伪装成空列表或播放器成功。 */
class CoursePermissionException(
    message: String,
) : IllegalStateException(message)

/** 目录明确允许观看，且实际媒体标识齐全的课程分集。 */
val CourseEpisode.isPlayable: Boolean get() = status == 1 && id > 0L && aid > 0L && cid > 0L

/** 课程 DASH 轨道集合，只解析实际选流需要的字段，兼容音频轨道省略尺寸等信息。 */
@Serializable
data class CourseDash(
    val video: List<CourseDashTrack> = emptyList(),
    val audio: List<CourseDashTrack>? = null,
    val dolby: CourseDolby = CourseDolby(),
    val flac: CourseFlac? = null,
)

/** 课程 DASH 视频或音频轨道，兼容 Web 返回的蛇形和驼峰 URL 字段。 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class CourseDashTrack(
    val id: Int,
    @SerialName("base_url") @JsonNames("baseUrl") val baseUrl: String,
    @SerialName("backup_url") @JsonNames("backupUrl") val backupUrl: List<String> = emptyList(),
    val bandwidth: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("frame_rate") @JsonNames("frameRate") val frameRate: String = "",
    @SerialName("codecid") val codecId: Int = 7,
    val codecs: String = "",
)

/** 课程杜比音轨。 */
@Serializable
data class CourseDolby(
    val audio: List<CourseDashTrack>? = null,
)

/** 课程无损音轨。 */
@Serializable
data class CourseFlac(
    val audio: CourseDashTrack? = null,
)

/** 单段课程流；文件大小与时长使用 Long，避免长课程或高码率资源超过 Int。 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class CourseDurl(
    val url: String,
    @SerialName("backup_url") @JsonNames("backupUrl") val backupUrl: List<String> = emptyList(),
    val length: Long = 0L,
    val size: Long = 0L,
    val order: Int = 1,
)
