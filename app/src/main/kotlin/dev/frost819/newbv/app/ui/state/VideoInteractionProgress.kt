package dev.frost819.newbv.app.ui.state

/** 视频互动请求类型；进度文案用于可见反馈与无障碍播报。
 * @property progressMessage 请求进行中的提示。
 */
enum class VideoInteractionAction(
    val progressMessage: String,
) {
    Like("正在点赞…"),
    Coin("正在投币…"),
    Favorite("正在更新收藏…"),
    Triple("正在一键三连…"),
}

/** 与具体视频绑定的进行中请求；避免旧视频请求影响新视频按钮。 */
data class VideoInteractionProgress(
    val aid: Long,
    val action: VideoInteractionAction,
)
