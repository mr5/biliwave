package dev.frost819.newbv.app.ui.component.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.bilisubtitle.SubtitleIndex
import dev.frost819.newbv.bilisubtitle.entity.SubtitleItem
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.data.datastore.SubtitleStyle

/**
 * 底部字幕显示组件。
 *
 * 根据当前播放位置查找匹配的字幕条目并显示在屏幕底部居中位置。
 * 可选择半透明黑色圆角背景或真实文字描边，支持字号、字重和底部间距。
 *
 * 无匹配条目时不显示文字；预览使用独立标注的示例，不混入视频时间轴。
 *
 * @param modifier 修饰符
 * @param subtitleData 字幕数据列表
 * @param currentTime 当前播放位置（毫秒）
 * @param fontSize 字体大小
 * @param opacity 背景不透明度（0-1）
 * @param padding 底部间距
 * @param bold 是否使用粗体字形。
 * @param style 字幕样式；背景不透明度仅作用于黑底白字。
 */
@Composable
fun BottomSubtitle(
    modifier: Modifier = Modifier,
    subtitleData: List<SubtitleItem>,
    currentTime: Long,
    fontSize: TextUnit,
    opacity: Float,
    padding: Dp,
    bold: Boolean = false,
    style: SubtitleStyle = SubtitleStyle.BlackWhite,
) {
    val index = remember(subtitleData) { SubtitleIndex(subtitleData) }
    val currentText = index.find(currentTime)?.content.orEmpty()
    Box(modifier = modifier.fillMaxSize()) {
        if (currentText.isNotEmpty()) {
            SubtitleCueText(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = padding),
                text = currentText,
                fontSize = fontSize,
                opacity = opacity,
                bold = bold,
                style = style,
            )
        }
    }
}

/** 播放字幕与设置样张共用的实际文字组件，统一字重、字号、背景和换行。 */
@Composable
internal fun SubtitleCueText(
    text: String,
    fontSize: TextUnit,
    opacity: Float,
    bold: Boolean,
    modifier: Modifier = Modifier,
    style: SubtitleStyle = SubtitleStyle.BlackWhite,
) {
    val background =
        if (style == SubtitleStyle.BlackWhite) {
            Color.Black.copy(alpha = opacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.4f)
        } else {
            Color.Transparent
        }
    val textStyle = LocalTextStyle.current
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    val strokeWidth = with(LocalDensity.current) { (fontSize.toPx() / 32f).coerceIn(0.75f, 3f) }
    // 两层使用同一字形、约束和基线；下层只画字形描边，不重复暴露无障碍文字。
    Box(
        modifier =
            modifier
                .clip(MaterialTheme.shapes.small)
                .background(background)
                .padding(vertical = 4.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (style == SubtitleStyle.Outline) {
            Text(
                modifier = Modifier.clearAndSetSemantics {},
                text = text,
                color = Color.Black,
                fontSize = fontSize,
                fontWeight = weight,
                textAlign = TextAlign.Center,
                style = textStyle.copy(drawStyle = Stroke(width = strokeWidth, join = StrokeJoin.Round)),
            )
        }
        Text(
            text = text,
            color = Color.White,
            fontSize = fontSize,
            fontWeight = weight,
            textAlign = TextAlign.Center,
            style = textStyle,
        )
    }
}

// region Previews

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun BottomSubtitlePreview() {
    val sampleSubtitle =
        listOf(
            SubtitleItem(
                from =
                    dev.frost819.newbv.bilisubtitle.entity.Timestamp(
                        hours = 0,
                        minutes = 0,
                        seconds = 0,
                        milliSeconds = 0,
                    ),
                to =
                    dev.frost819.newbv.bilisubtitle.entity.Timestamp(
                        hours = 0,
                        minutes = 0,
                        seconds = 10,
                        milliSeconds = 0,
                    ),
                content = "这是一条示例字幕",
            ),
        )

    BVTheme {
        BottomSubtitle(
            subtitleData = sampleSubtitle,
            currentTime = 5000L,
            fontSize = 24.sp,
            opacity = 0.4f,
            padding = 12.dp,
        )
    }
}

// endregion
