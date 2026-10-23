package dev.frost819.newbv.app.ui.component.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** 播放器圆形入口使用的细线矢量，统一使用 24 × 24 视口和圆端笔画。 */
internal object PlayerControlIcons {
    /** 弹幕：含文字行的圆角文档。 */
    val Danmaku: ImageVector by lazy {
        controlIcon("Danmaku") {
            moveTo(7f, 3.5f)
            horizontalLineTo(17f)
            quadTo(19f, 3.5f, 19f, 5.5f)
            verticalLineTo(18.5f)
            quadTo(19f, 20.5f, 17f, 20.5f)
            horizontalLineTo(7f)
            quadTo(5f, 20.5f, 5f, 18.5f)
            verticalLineTo(5.5f)
            quadTo(5f, 3.5f, 7f, 3.5f)
            close()
            moveTo(8.5f, 7.5f)
            horizontalLineTo(12f)
            moveTo(8.5f, 12f)
            horizontalLineTo(15.5f)
            moveTo(8.5f, 16.5f)
            horizontalLineTo(15.5f)
        }
    }

    /** 倍速：圆形速度表盘。 */
    val Speed: ImageVector by lazy {
        controlIcon("Speed") {
            circle(12f, 12f, 9f)
            moveTo(12f, 5.5f)
            verticalLineTo(7f)
            moveTo(6.3f, 8f)
            lineTo(7.5f, 9f)
            moveTo(5.5f, 13f)
            horizontalLineTo(7f)
            moveTo(17f, 13f)
            horizontalLineTo(18.5f)
            moveTo(12f, 13f)
            lineTo(16f, 7.5f)
            circle(12f, 13f, 1.1f)
        }
    }

    /** 画质：闪电符号。 */
    val Quality: ImageVector by lazy {
        controlIcon("Quality") {
            moveTo(13.5f, 3f)
            lineTo(6.5f, 13f)
            horizontalLineTo(11f)
            lineTo(10.5f, 21f)
            lineTo(17.5f, 10.5f)
            horizontalLineTo(13f)
            close()
        }
    }

    /** 字幕：「字」形笔画。 */
    val Subtitle: ImageVector by lazy {
        controlIcon("Subtitle") {
            moveTo(12f, 3f)
            verticalLineTo(5f)
            moveTo(4f, 9f)
            verticalLineTo(6f)
            horizontalLineTo(20f)
            verticalLineTo(9f)
            moveTo(7f, 10f)
            horizontalLineTo(17f)
            lineTo(12f, 14f)
            verticalLineTo(20f)
            quadTo(12f, 21f, 8.5f, 20f)
            moveTo(4f, 15f)
            horizontalLineTo(20f)
        }
    }

    /** 显示：太阳。 */
    val Display: ImageVector by lazy {
        controlIcon("Display") {
            circle(12f, 12f, 4.5f)
            repeat(12) { index ->
                val angle = index * kotlin.math.PI.toFloat() / 6f
                moveTo(12f + cos(angle) * 7f, 12f + sin(angle) * 7f)
                lineTo(12f + cos(angle) * 10f, 12f + sin(angle) * 10f)
            }
        }
    }

    /** 音频：对称波形。 */
    val Audio: ImageVector by lazy {
        controlIcon("Audio") {
            listOf(4f to 7f, 8f to 3.5f, 12f to 6f, 16f to 2.5f, 20f to 8f).forEach { (x, top) ->
                moveTo(x, top)
                verticalLineTo(24f - top)
            }
        }
    }
}

private fun controlIcon(
    name: String,
    draw: PathBuilder.() -> Unit,
): ImageVector =
    ImageVector
        .Builder(
            name = "Player$name",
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
