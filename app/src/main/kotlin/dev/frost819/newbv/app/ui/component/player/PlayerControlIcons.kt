package dev.frost819.newbv.app.ui.component.player

import androidx.compose.ui.graphics.vector.ImageVector
import dev.frost819.newbv.app.ui.component.circle
import dev.frost819.newbv.app.ui.component.outlineIcon
import dev.frost819.newbv.app.ui.component.roundedRectangle

/** 点播和直播的控制条、设置菜单共用同一组矢量。 */
internal object PlayerControlIcons {
    /** 倍速：圆形速度表盘。 */
    val Speed: ImageVector by lazy {
        outlineIcon("Speed") {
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

    /** 画质：屏幕中的 HD 轮廓表示清晰度选择。 */
    val Quality: ImageVector by lazy {
        outlineIcon("Quality") {
            roundedRectangle(1.8f, 4.5f, 22.2f, 19.5f, 2.8f)
            moveTo(5.5f, 8.8f)
            verticalLineTo(15.2f)
            moveTo(10f, 8.8f)
            verticalLineTo(15.2f)
            moveTo(5.5f, 12f)
            horizontalLineTo(10f)
            moveTo(13.7f, 8.8f)
            horizontalLineTo(15.6f)
            curveTo(19.8f, 8.8f, 19.8f, 15.2f, 15.6f, 15.2f)
            horizontalLineTo(13.7f)
            close()
        }
    }

    /** 调试：带触角的程序错误标记。 */
    val Debug: ImageVector by lazy {
        outlineIcon("Debug") {
            roundedRectangle(6.5f, 7.5f, 17.5f, 21f, 5f)
            moveTo(8f, 3f)
            lineTo(12f, 7.5f)
            lineTo(16f, 3f)
            moveTo(7f, 12.5f)
            horizontalLineTo(17f)
            moveTo(12f, 13f)
            verticalLineTo(20.5f)
            for (x in listOf(4f, 20f)) {
                val side = if (x < 12f) 6.5f else 17.5f
                moveTo(x, 8f)
                lineTo(side, 10.5f)
                moveTo(x - (side - x) * 0.4f, 14f)
                horizontalLineTo(side)
                moveTo(x, 20f)
                lineTo(side, 17.5f)
            }
        }
    }

    /** 直播线路：分叉的两条可选路径。 */
    val Line: ImageVector by lazy {
        outlineIcon("LiveLine") {
            moveTo(12f, 21f)
            verticalLineTo(13f)
            lineTo(5f, 5f)
            moveTo(12f, 13f)
            lineTo(19f, 5f)
            moveTo(3f, 8f)
            lineTo(5f, 4f)
            lineTo(9f, 5f)
            moveTo(15f, 5f)
            lineTo(19f, 4f)
            lineTo(21f, 8f)
        }
    }

    /** 音频：对称波形。 */
    val Audio: ImageVector by lazy {
        outlineIcon("Audio") {
            listOf(4f to 7f, 8f to 3.5f, 12f to 6f, 16f to 2.5f, 20f to 8f).forEach { (x, top) ->
                moveTo(x, top)
                verticalLineTo(24f - top)
            }
        }
    }
}
