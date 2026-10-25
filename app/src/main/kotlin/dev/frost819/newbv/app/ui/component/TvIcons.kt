package dev.frost819.newbv.app.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * 电视界面共用的细线图标。
 *
 * 使用统一 24 × 24 视口、圆端线条和圆角转折，颜色继承调用处的 Icon tint。
 * 每个矢量按需缓存，不依赖系统字体或平台版本专属的图标资源。
 */
internal object TvIcons {
    /** 推荐：断续圆环与笑脸。 */
    val Recommend: ImageVector by lazy {
        outlineIcon("Recommend") {
            repeat(8) { index -> arc(12f, 12f, 9f, index * 45f + 5f, index * 45f + 30f) }
            circle(8.8f, 10f, 0.35f)
            circle(15.2f, 10f, 0.35f)
            moveTo(7.9f, 13.6f)
            curveTo(9.7f, 17.3f, 14.3f, 17.3f, 16.1f, 13.6f)
        }
    }

    /** 发现：环绕排列的小圆。 */
    val Discover: ImageVector by lazy {
        outlineIcon("Discover") {
            circle(12f, 4.8f, 2.2f)
            circle(18.2f, 8.4f, 2.2f)
            circle(18.2f, 15.6f, 2.2f)
            circle(12f, 19.2f, 2.2f)
            circle(5.8f, 15.6f, 2.2f)
            circle(5.8f, 8.4f, 2.2f)
            circle(12f, 12f, 1.7f)
        }
    }

    /** 直播：圆环内播放符号。 */
    val Live: ImageVector by lazy {
        outlineIcon("Live") {
            circle(12f, 12f, 9f)
            playTriangle()
        }
    }

    /** 热门：圆环内火焰。 */
    val Popular: ImageVector by lazy {
        outlineIcon("Popular") {
            circle(12f, 12f, 9f)
            moveTo(12.6f, 6.3f)
            curveTo(14.9f, 8.5f, 11.6f, 10.3f, 14.5f, 12.1f)
            curveTo(15.1f, 11.4f, 15.5f, 10.6f, 15.6f, 9.8f)
            curveTo(18.1f, 14.3f, 15.4f, 18.1f, 12.1f, 18.1f)
            curveTo(8.4f, 18.1f, 6.3f, 14.6f, 8.8f, 11.3f)
            curveTo(8.8f, 13.1f, 10f, 13.1f, 10.3f, 12.3f)
            curveTo(10.9f, 10.4f, 9.7f, 9f, 12.6f, 6.3f)
            close()
        }
    }

    /** 动态：同心圆。 */
    val Dynamics: ImageVector by lazy {
        outlineIcon("Dynamics") {
            circle(12f, 12f, 9f)
            circle(12f, 12f, 5f)
        }
    }

    /** 影视：圆角场记板。 */
    val Cinema: ImageVector by lazy {
        outlineIcon("Cinema") {
            moveTo(4f, 9f)
            horizontalLineTo(20f)
            verticalLineTo(18.5f)
            curveTo(20f, 19.9f, 19.2f, 20.5f, 18f, 20.5f)
            horizontalLineTo(6f)
            curveTo(4.8f, 20.5f, 4f, 19.9f, 4f, 18.5f)
            close()
            moveTo(4f, 9f)
            lineTo(3.2f, 5f)
            lineTo(18.9f, 2.5f)
            lineTo(19.7f, 6.5f)
            close()
            moveTo(7.8f, 4.3f)
            lineTo(10.2f, 7.8f)
            moveTo(13.4f, 3.5f)
            lineTo(15.7f, 6.9f)
        }
    }

    /** 找影片：上下叠放的胶片框，两侧保留穿孔。 */
    val FindMovies: ImageVector by lazy {
        outlineIcon("FindMovies") {
            roundedRectangle(3f, 6f, 21f, 21f, 1.5f)
            moveTo(5f, 3.5f)
            horizontalLineTo(19f)
            moveTo(7f, 1f)
            horizontalLineTo(17f)
            moveTo(7f, 6f)
            verticalLineTo(21f)
            moveTo(17f, 6f)
            verticalLineTo(21f)
            listOf(10f, 14f, 18f).forEach { y ->
                moveTo(3f, y)
                horizontalLineTo(7f)
                moveTo(17f, y)
                horizontalLineTo(21f)
            }
        }
    }

    /** 我的追番：大小四角星。 */
    val FollowingBangumi: ImageVector by lazy {
        outlineIcon("FollowingBangumi") {
            sparkle(9f, 14f, 7f)
            sparkle(18.5f, 5f, 3.2f)
            sparkle(19f, 18f, 2f)
        }
    }

    /** 我的追剧：播放屏幕与底座。 */
    val FollowingCinema: ImageVector by lazy {
        outlineIcon("FollowingCinema") {
            roundedRectangle(3f, 3.5f, 21f, 17f, 1.5f)
            playTriangle(9.5f, 7f, 15.5f, 13.5f)
            moveTo(12f, 17f)
            verticalLineTo(21f)
            moveTo(7f, 21f)
            horizontalLineTo(17f)
        }
    }

    /** 我的课程：圆环内的课程文档。 */
    val Courses: ImageVector by lazy {
        outlineIcon("Courses") {
            circle(12f, 12f, 9f)
            roundedRectangle(7f, 5.5f, 17f, 18.5f, 1f)
            moveTo(10f, 6f)
            verticalLineTo(18f)
            moveTo(12.5f, 9f)
            horizontalLineTo(14.5f)
            moveTo(12.5f, 12f)
            horizontalLineTo(14.5f)
            moveTo(12.5f, 15f)
            horizontalLineTo(14.5f)
        }
    }

    /** 影视入口：爆米花与条纹纸桶；旧场记板图标仍保留为 Cinema。 */
    val Movies: ImageVector by lazy {
        outlineIcon("Movies") {
            moveTo(6f, 9f)
            horizontalLineTo(18f)
            lineTo(16f, 22f)
            horizontalLineTo(8f)
            close()
            moveTo(9.5f, 9f)
            lineTo(10.5f, 22f)
            moveTo(14.5f, 9f)
            lineTo(13.5f, 22f)
            moveTo(6f, 9f)
            curveTo(3.5f, 8f, 3.8f, 5.3f, 6.2f, 5.1f)
            curveTo(5.7f, 2.5f, 8.5f, 1.9f, 10f, 3.2f)
            curveTo(10.8f, 0.7f, 14.1f, 1f, 15f, 3.4f)
            curveTo(18.1f, 2.1f, 20.3f, 5f, 18.3f, 6.9f)
            curveTo(20f, 8.1f, 19.1f, 9.7f, 18f, 9f)
        }
    }

    /** 我的：圆环内人像。 */
    val Personal: ImageVector by lazy {
        outlineIcon("Personal") {
            circle(12f, 12f, 9f)
            circle(12f, 9f, 2.7f)
            moveTo(6.4f, 18f)
            curveTo(7f, 13f, 17f, 13f, 17.6f, 18f)
        }
    }

    /** 账号入口。 */
    val Account: ImageVector get() = Personal

    /** UP 主主页入口。 */
    val Up: ImageVector get() = Personal

    /** 搜索：圆形镜片与手柄。 */
    val Search: ImageVector by lazy {
        outlineIcon("Search") {
            circle(10.5f, 10.5f, 7.2f)
            moveTo(15.7f, 15.7f)
            lineTo(21f, 21f)
        }
    }

    /** 设置：环形齿轮。 */
    val Settings: ImageVector by lazy {
        outlineIcon("Settings") {
            repeat(8) { index ->
                val angle = index * 45f
                val start = polar(12f, 12f, 9.5f, angle - 8f)
                moveTo(start.first, start.second)
                val outer = polar(12f, 12f, 9.5f, angle + 8f)
                lineTo(outer.first, outer.second)
                val innerStart = polar(12f, 12f, 7.6f, angle + 14f)
                lineTo(innerStart.first, innerStart.second)
                val innerEnd = polar(12f, 12f, 7.6f, angle + 31f)
                lineTo(innerEnd.first, innerEnd.second)
                val end = polar(12f, 12f, 9.5f, angle + 37f)
                lineTo(end.first, end.second)
            }
            circle(12f, 12f, 3.2f)
        }
    }

    /** 播放：细线三角形。 */
    val Play: ImageVector by lazy { outlineIcon("Play") { playTriangle(7f, 4.5f, 19f, 19.5f) } }

    /** 暂停：两条圆端竖线。 */
    val Pause: ImageVector by lazy {
        outlineIcon("Pause") {
            moveTo(8f, 5f)
            verticalLineTo(19f)
            moveTo(16f, 5f)
            verticalLineTo(19f)
        }
    }

    /** 点赞：拇指轮廓。 */
    val Like: ImageVector by lazy {
        outlineIcon("Like") {
            moveTo(8.5f, 10f)
            lineTo(11.1f, 6.3f)
            lineTo(11.8f, 3.1f)
            curveTo(11.9f, 2.5f, 13.6f, 2.5f, 13.9f, 3.8f)
            curveTo(14.3f, 5.4f, 13.5f, 7.7f, 13.4f, 9f)
            horizontalLineTo(18.6f)
            curveTo(20.4f, 9f, 21f, 10.2f, 20.6f, 11.9f)
            lineTo(19.3f, 18.1f)
            curveTo(19f, 19.6f, 18.1f, 20.4f, 16.6f, 20.4f)
            horizontalLineTo(11.8f)
            curveTo(10.4f, 20.4f, 9.4f, 19.9f, 8.5f, 19.2f)
            close()
            moveTo(4.1f, 10f)
            horizontalLineTo(8.5f)
            verticalLineTo(19.2f)
            horizontalLineTo(4.1f)
            curveTo(3f, 19.2f, 2.5f, 17.9f, 2.5f, 14.7f)
            curveTo(2.5f, 11.5f, 3f, 10f, 4.1f, 10f)
            close()
        }
    }

    /** Like 已激活的实心版本，与轮廓版本保持相同几何形状。 */
    val LikeFilled: ImageVector by lazy {
        filledIcon("LikeFilled") {
            moveTo(8.5f, 10f)
            lineTo(11.1f, 6.3f)
            lineTo(11.8f, 3.1f)
            curveTo(11.9f, 2.5f, 13.6f, 2.5f, 13.9f, 3.8f)
            curveTo(14.3f, 5.4f, 13.5f, 7.7f, 13.4f, 9f)
            horizontalLineTo(18.6f)
            curveTo(20.4f, 9f, 21f, 10.2f, 20.6f, 11.9f)
            lineTo(19.3f, 18.1f)
            curveTo(19f, 19.6f, 18.1f, 20.4f, 16.6f, 20.4f)
            horizontalLineTo(11.8f)
            curveTo(10.4f, 20.4f, 9.4f, 19.9f, 8.5f, 19.2f)
            close()
            moveTo(4.1f, 10f)
            horizontalLineTo(8.5f)
            verticalLineTo(19.2f)
            horizontalLineTo(4.1f)
            curveTo(3f, 19.2f, 2.5f, 17.9f, 2.5f, 14.7f)
            curveTo(2.5f, 11.5f, 3f, 10f, 4.1f, 10f)
            close()
        }
    }

    /** 投币：圆形硬币和双横币记号。 */
    val Coin: ImageVector by lazy {
        outlineIcon("Coin") {
            circle(12f, 12f, 9f)
            moveTo(10f, 6.5f)
            verticalLineTo(17.5f)
            moveTo(10f, 7.5f)
            horizontalLineTo(13.6f)
            curveTo(16.8f, 7.5f, 16.8f, 11.7f, 13.6f, 11.7f)
            horizontalLineTo(10f)
            moveTo(13.6f, 11.7f)
            curveTo(17.3f, 11.7f, 17.3f, 16.5f, 13.6f, 16.5f)
            horizontalLineTo(10f)
            moveTo(12f, 6.5f)
            verticalLineTo(7.5f)
            moveTo(12f, 16.5f)
            verticalLineTo(17.5f)
        }
    }

    /** 已投币：实心圆币，B 字样镂空，聚焦反色时仍清晰。 */
    val CoinFilled: ImageVector by lazy {
        filledIcon("CoinFilled") {
            circle(12f, 12f, 9f)
            moveTo(9f, 6f)
            lineTo(13.4f, 6f)
            curveTo(17.5f, 6f, 18f, 10.5f, 15.2f, 11.5f)
            curveTo(18.5f, 12.5f, 18f, 18f, 13.4f, 18f)
            lineTo(9f, 18f)
            close()
            roundedRectangle(11f, 8f, 14.7f, 10.5f, 1f)
            roundedRectangle(11f, 12.5f, 15f, 16f, 1f)
        }
    }

    /** 收藏：五角星轮廓。 */
    val Favorite: ImageVector by lazy {
        outlineIcon("Favorite") {
            moveTo(12f, 2.6f)
            lineTo(14.8f, 8.9f)
            lineTo(21.6f, 9.5f)
            lineTo(16.4f, 14f)
            lineTo(18f, 20.7f)
            lineTo(12f, 17.2f)
            lineTo(6f, 20.7f)
            lineTo(7.6f, 14f)
            lineTo(2.4f, 9.5f)
            lineTo(9.2f, 8.9f)
            close()
        }
    }

    /** Favorite 已激活的实心版本，与轮廓版本保持相同几何形状。 */
    val FavoriteFilled: ImageVector by lazy {
        filledIcon("FavoriteFilled") {
            moveTo(12f, 2.6f)
            lineTo(14.8f, 8.9f)
            lineTo(21.6f, 9.5f)
            lineTo(16.4f, 14f)
            lineTo(18f, 20.7f)
            lineTo(12f, 17.2f)
            lineTo(6f, 20.7f)
            lineTo(7.6f, 14f)
            lineTo(2.4f, 9.5f)
            lineTo(9.2f, 8.9f)
            close()
        }
    }

    /** 稍后再看：带缺口的时钟。 */
    val WatchLater: ImageVector by lazy {
        outlineIcon("WatchLater") {
            arc(12f, 12f, 9f, -90f, 230f)
            moveTo(12f, 3f)
            verticalLineTo(7f)
            moveTo(8.5f, 8f)
            lineTo(12f, 12f)
            lineTo(14f, 9f)
        }
    }

    /** 已加入稍后再看：实心圆内镂空勾号，与未加入时的时钟区分。 */
    val WatchLaterAdded: ImageVector by lazy {
        filledIcon("WatchLaterAdded") {
            circle(12f, 12f, 9f)
            moveTo(6.5f, 12f)
            lineTo(8f, 10.5f)
            lineTo(10.5f, 13f)
            lineTo(16f, 7.5f)
            lineTo(17.5f, 9f)
            lineTo(10.5f, 16f)
            close()
        }
    }

    /** 评论：圆角对话气泡。 */
    val Comments: ImageVector by lazy {
        outlineIcon("Comments") {
            moveTo(6.7f, 19f)
            lineTo(3.1f, 20.4f)
            lineTo(4.1f, 16.3f)
            curveTo(2.9f, 14.9f, 2.5f, 13.8f, 2.5f, 11.8f)
            curveTo(2.5f, 6.7f, 6.5f, 3.7f, 12f, 3.7f)
            curveTo(17.5f, 3.7f, 21.5f, 6.7f, 21.5f, 11.8f)
            curveTo(21.5f, 16.8f, 17.5f, 19.8f, 12f, 19.8f)
            curveTo(10.1f, 19.8f, 8.3f, 19.6f, 6.7f, 19f)
            close()
        }
    }

    /** 返回：向左的圆端箭头。 */
    val Back: ImageVector by lazy {
        outlineIcon("Back") {
            moveTo(10.5f, 5f)
            lineTo(3.5f, 12f)
            lineTo(10.5f, 19f)
            moveTo(3.5f, 12f)
            horizontalLineTo(20.5f)
        }
    }

    /** 清空：圆内交叉。 */
    val Clear: ImageVector by lazy {
        outlineIcon("Clear") {
            circle(12f, 12f, 9f)
            moveTo(9f, 9f)
            lineTo(15f, 15f)
            moveTo(15f, 9f)
            lineTo(9f, 15f)
        }
    }

    /** 退格：左向按键与交叉。 */
    val Delete: ImageVector by lazy {
        outlineIcon("Delete") {
            moveTo(8.2f, 5f)
            horizontalLineTo(20.5f)
            verticalLineTo(19f)
            horizontalLineTo(8.2f)
            lineTo(2f, 12f)
            close()
            moveTo(11f, 9f)
            lineTo(17f, 15f)
            moveTo(17f, 9f)
            lineTo(11f, 15f)
        }
    }

    /** 历史：圆形时钟与回转箭头。 */
    val History: ImageVector by lazy {
        outlineIcon("History") {
            arc(12f, 12f, 9f, -140f, 180f)
            moveTo(3f, 3.8f)
            verticalLineTo(9f)
            horizontalLineTo(8.2f)
            moveTo(12f, 7f)
            verticalLineTo(12f)
            lineTo(15.5f, 14f)
        }
    }

    /** 键盘：圆角键盘轮廓。 */
    val Keyboard: ImageVector by lazy {
        outlineIcon("Keyboard") {
            roundedRectangle(2.5f, 5.5f, 21.5f, 18.5f, 2f)
            listOf(6f, 10f, 14f, 18f).forEach { x ->
                moveTo(x, 9.5f)
                horizontalLineTo(x + 0.2f)
                moveTo(x, 12.5f)
                horizontalLineTo(x + 0.2f)
            }
            moveTo(8f, 15.5f)
            horizontalLineTo(16f)
        }
    }

    /** 空格：两端上折的水平空格键。 */
    val SpaceBar: ImageVector by lazy {
        outlineIcon("SpaceBar") {
            moveTo(4f, 10f)
            verticalLineTo(16f)
            horizontalLineTo(20f)
            verticalLineTo(10f)
        }
    }

    /** 手机：圆角机身与底部指示线。 */
    val Phone: ImageVector by lazy {
        outlineIcon("Phone") {
            roundedRectangle(6f, 2.5f, 18f, 21.5f, 2f)
            moveTo(10f, 18f)
            horizontalLineTo(14f)
        }
    }

    /** 关注与追番：爱心轮廓。 */
    val Heart: ImageVector by lazy {
        outlineIcon("Heart") {
            moveTo(12f, 20.3f)
            curveTo(9.1f, 18.3f, 2.7f, 13.5f, 2.7f, 8.5f)
            curveTo(2.7f, 3.1f, 9.2f, 2.3f, 12f, 6.4f)
            curveTo(14.8f, 2.3f, 21.3f, 3.1f, 21.3f, 8.5f)
            curveTo(21.3f, 13.5f, 14.9f, 18.3f, 12f, 20.3f)
            close()
        }
    }

    /** 订阅：叠放的视频卡片。 */
    val Subscriptions: ImageVector by lazy {
        outlineIcon("Subscriptions") {
            roundedRectangle(3f, 8f, 21f, 21f, 2f)
            moveTo(6f, 5f)
            horizontalLineTo(18f)
            moveTo(8.5f, 2f)
            horizontalLineTo(15.5f)
            moveTo(10f, 11.3f)
            lineTo(15f, 14.5f)
            lineTo(10f, 17.7f)
            close()
        }
    }

    /** 进入下一级：向右箭头。 */
    val ChevronRight: ImageVector by lazy {
        outlineIcon("ChevronRight") {
            moveTo(9f, 5f)
            lineTo(16f, 12f)
            lineTo(9f, 19f)
        }
    }

    /** 向上：收起列表。 */
    val ChevronUp: ImageVector by lazy {
        outlineIcon("ChevronUp") {
            moveTo(5f, 15f)
            lineTo(12f, 8f)
            lineTo(19f, 15f)
        }
    }

    /** 向下：展开列表。 */
    val ChevronDown: ImageVector by lazy {
        outlineIcon("ChevronDown") {
            moveTo(5f, 9f)
            lineTo(12f, 16f)
            lineTo(19f, 9f)
        }
    }

    /** 关闭：不带外框的交叉。 */
    val Close: ImageVector by lazy {
        outlineIcon("Close") {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }
    }

    /** 删除记录：带提手的回收桶。 */
    val Trash: ImageVector by lazy {
        outlineIcon("Trash") {
            moveTo(3.5f, 6f)
            horizontalLineTo(20.5f)
            moveTo(8f, 6f)
            verticalLineTo(3f)
            horizontalLineTo(16f)
            verticalLineTo(6f)
            moveTo(5.5f, 6f)
            lineTo(6.4f, 19f)
            curveTo(6.5f, 20.4f, 7.1f, 21f, 8.5f, 21f)
            horizontalLineTo(15.5f)
            curveTo(16.9f, 21f, 17.5f, 20.4f, 17.6f, 19f)
            lineTo(18.5f, 6f)
            moveTo(10f, 10f)
            verticalLineTo(17f)
            moveTo(14f, 10f)
            verticalLineTo(17f)
        }
    }

    /** 更多：三个圆点。 */
    val More: ImageVector by lazy {
        outlineIcon("More") {
            circle(5f, 12f, 0.8f)
            circle(12f, 12f, 0.8f)
            circle(19f, 12f, 0.8f)
        }
    }

    /** 信息：圆环与小写 i。 */
    val Info: ImageVector by lazy {
        outlineIcon("Info") {
            circle(12f, 12f, 9f)
            moveTo(12f, 10.7f)
            verticalLineTo(17f)
            circle(12f, 7.2f, 0.2f)
        }
    }

    /** 日期：圆角日历。 */
    val Calendar: ImageVector by lazy {
        outlineIcon("Calendar") {
            roundedRectangle(3.5f, 5f, 20.5f, 21f, 2f)
            moveTo(3.5f, 10f)
            horizontalLineTo(20.5f)
            moveTo(8f, 2.5f)
            verticalLineTo(7f)
            moveTo(16f, 2.5f)
            verticalLineTo(7f)
            moveTo(8f, 14f)
            horizontalLineTo(10f)
            moveTo(14f, 14f)
            horizontalLineTo(16f)
            moveTo(8f, 17.5f)
            horizontalLineTo(10f)
        }
    }

    /** 循环：首尾相接的两条箭头。 */
    val Repeat: ImageVector by lazy {
        outlineIcon("Repeat") {
            moveTo(4f, 10f)
            verticalLineTo(8f)
            curveTo(4f, 5.8f, 5.8f, 4f, 8f, 4f)
            horizontalLineTo(20f)
            moveTo(16f, 1f)
            lineTo(20f, 4f)
            lineTo(16f, 7f)
            moveTo(20f, 14f)
            verticalLineTo(16f)
            curveTo(20f, 18.2f, 18.2f, 20f, 16f, 20f)
            horizontalLineTo(4f)
            moveTo(8f, 17f)
            lineTo(4f, 20f)
            lineTo(8f, 23f)
        }
    }

    /** 弹幕：带文字划线的屏幕气泡。 */
    val Danmaku: ImageVector by lazy {
        outlineIcon("Danmaku") {
            roundedRectangle(2.5f, 4f, 21.5f, 18f, 2.5f)
            moveTo(7f, 18f)
            verticalLineTo(21f)
            lineTo(11f, 18f)
            moveTo(6.5f, 8.5f)
            horizontalLineTo(11.5f)
            moveTo(15f, 8.5f)
            horizontalLineTo(17.5f)
            moveTo(6.5f, 13f)
            horizontalLineTo(8.5f)
            moveTo(12f, 13f)
            horizontalLineTo(17.5f)
        }
    }
}

private fun filledIcon(
    name: String,
    draw: PathBuilder.() -> Unit,
): ImageVector =
    ImageVector
        .Builder(
            name = "Tv$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply { path(fill = SolidColor(Color.White), pathFillType = PathFillType.EvenOdd, pathBuilder = draw) }
        .build()

private fun outlineIcon(
    name: String,
    draw: PathBuilder.() -> Unit,
): ImageVector =
    ImageVector
        .Builder(
            name = "Tv$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = draw,
            )
        }.build()

private fun PathBuilder.circle(
    cx: Float,
    cy: Float,
    radius: Float,
) {
    val control = radius * 0.5522848f
    moveTo(cx + radius, cy)
    curveTo(cx + radius, cy + control, cx + control, cy + radius, cx, cy + radius)
    curveTo(cx - control, cy + radius, cx - radius, cy + control, cx - radius, cy)
    curveTo(cx - radius, cy - control, cx - control, cy - radius, cx, cy - radius)
    curveTo(cx + control, cy - radius, cx + radius, cy - control, cx + radius, cy)
    close()
}

private fun PathBuilder.sparkle(
    cx: Float,
    cy: Float,
    radius: Float,
) {
    val inner = radius * 0.18f
    moveTo(cx, cy - radius)
    curveTo(cx + inner, cy - inner, cx + inner, cy - inner, cx + radius, cy)
    curveTo(cx + inner, cy + inner, cx + inner, cy + inner, cx, cy + radius)
    curveTo(cx - inner, cy + inner, cx - inner, cy + inner, cx - radius, cy)
    curveTo(cx - inner, cy - inner, cx - inner, cy - inner, cx, cy - radius)
    close()
}

private fun PathBuilder.arc(
    cx: Float,
    cy: Float,
    radius: Float,
    start: Float,
    end: Float,
) {
    val steps =
        kotlin.math
            .ceil((end - start) / 60f)
            .toInt()
            .coerceAtLeast(1)
    val first = polar(cx, cy, radius, start)
    moveTo(first.first, first.second)
    repeat(steps) { step ->
        val next = polar(cx, cy, radius, start + (end - start) * (step + 1f) / steps)
        arcTo(radius, radius, 0f, false, true, next.first, next.second)
    }
}

private fun polar(
    cx: Float,
    cy: Float,
    radius: Float,
    degrees: Float,
): Pair<Float, Float> {
    val radians = degrees * kotlin.math.PI.toFloat() / 180f
    return cx + radius * cos(radians) to cy + radius * sin(radians)
}

private fun PathBuilder.playTriangle(
    left: Float = 9.5f,
    top: Float = 7f,
    right: Float = 17f,
    bottom: Float = 17f,
) {
    moveTo(left, top)
    lineTo(right, (top + bottom) / 2f)
    lineTo(left, bottom)
    close()
}

private fun PathBuilder.roundedRectangle(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    radius: Float,
) {
    moveTo(left + radius, top)
    horizontalLineTo(right - radius)
    quadTo(right, top, right, top + radius)
    verticalLineTo(bottom - radius)
    quadTo(right, bottom, right - radius, bottom)
    horizontalLineTo(left + radius)
    quadTo(left, bottom, left, bottom - radius)
    verticalLineTo(top + radius)
    quadTo(left, top, left + radius, top)
    close()
}
