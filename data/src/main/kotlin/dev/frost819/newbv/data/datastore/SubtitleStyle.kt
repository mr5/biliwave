package dev.frost819.newbv.data.datastore

/**
 * 已实现的字幕渲染样式；以稳定字符串保存，未知旧值回退为原有黑底白字。
 *
 * 毛玻璃需要真实视频画面采样，尚未实现，不列为可选择的样式。
 * @property code 与声明顺序无关的持久化值。
 * @property displayName 设置与播放器菜单中的名称。
 */
enum class SubtitleStyle(
    val code: String,
    val displayName: String,
) {
    /** 白色填充文字及黑色背景，背景透明度保留原有设置。 */
    BlackWhite("black_white", "黑底白字"),

    /** 白色填充文字及细黑色描边，不绘制背景矩形。 */
    Outline("outline", "边框文字"),
    ;

    companion object {
        /** 缺失、未知或未来版本的样式均回退原有显示方式。 */
        fun fromCode(code: String?): SubtitleStyle = entries.firstOrNull { it.code == code } ?: BlackWhite
    }
}
