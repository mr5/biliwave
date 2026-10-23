package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/** 头图在主导航和个人侧栏中的两个连续视口；共同使用 250×125dp 的同一图像坐标。 */
internal enum class AccountBannerPart(
    val sourceTop: Int,
    val viewportHeight: Int,
) {
    Header(sourceTop = 0, viewportHeight = 62),
    Sidebar(sourceTop = 62, viewportHeight = 63),
}

/** 用于验证两处头图绑定同一真实来源，不作为辅助功能描述朗读。 */
internal val AccountBannerSource = SemanticsPropertyKey<String>("AccountBannerSource")

/**
 * 将完整头图按统一 250×125dp 裁剪，再显示对应视口，避免分别 Crop 导致图片重复。
 *
 * 空 URL 不绘制图片，保留下方现有渐变；此装饰组件不参与焦点导航。
 */
@Composable
internal fun AccountBannerSlice(
    topPhoto: String?,
    part: AccountBannerPart,
    modifier: Modifier = Modifier,
) {
    if (topPhoto.isNullOrBlank()) return
    AccountBannerViewport(
        part = part,
        modifier = modifier.semantics { this[AccountBannerSource] = topPhoto },
    ) {
        AsyncImage(
            model = topPhoto,
            contentDescription = if (part == AccountBannerPart.Sidebar) "账户空间头图" else null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** 固定图像测量尺寸，只移动非交互图片的绘制位置；侧栏布局和账户焦点位置保持不变。 */
@Composable
internal fun AccountBannerViewport(
    part: AccountBannerPart,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        modifier = modifier.width(250.dp).height(part.viewportHeight.dp).clipToBounds(),
        content = content,
    ) { measurables, constraints ->
        val imageWidth = 250.dp.roundToPx()
        // Quantize the two adjacent viewports together to avoid a one-pixel gap at fractional density.
        val imageHeight = AccountBannerPart.entries.sumOf { it.viewportHeight.dp.roundToPx() }
        val image = measurables.single().measure(Constraints.fixed(imageWidth, imageHeight))
        layout(
            constraints.constrainWidth(imageWidth),
            constraints.constrainHeight(part.viewportHeight.dp.roundToPx()),
        ) {
            image.placeRelative(x = 0, y = -part.sourceTop.dp.roundToPx())
        }
    }
}
