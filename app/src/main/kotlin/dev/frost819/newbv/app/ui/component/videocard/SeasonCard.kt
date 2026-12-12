package dev.frost819.newbv.app.ui.component.videocard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.design.BiliControlDefaults
import dev.frost819.newbv.core.focus.touchClickable

/**
 * 番剧/影视卡片。
 *
 * 竖版海报右上角展示评分，片名与副标题保持在焦点框外。
 * 焦点选中时显示主题边框。
 *
 * @param data 卡片数据。
 * @param onClick 点击回调。
 * @param modifier Modifier。
 */
@Composable
fun SeasonCard(
    data: SeasonCardData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.touchClickable(onClick = onClick)) {
        Surface(
            modifier = Modifier.fillMaxWidth().aspectRatio(0.72f),
            onClick = onClick,
            scale = BiliControlDefaults.focusScale(),
            shape = ClickableSurfaceDefaults.shape(shape = MaterialTheme.shapes.large),
            border =
                ClickableSurfaceDefaults.border(
                    focusedBorder =
                        Border(
                            border = BorderStroke(width = 3.dp, color = MaterialTheme.colorScheme.border),
                            shape = MaterialTheme.shapes.large,
                        ),
                ),
        ) {
            AsyncImage(
                modifier = Modifier.fillMaxSize(),
                model = data.cover,
                contentDescription = data.title,
                contentScale = ContentScale.Crop,
            )
            if (data.hasRating) {
                Text(
                    text = data.rating.orEmpty(),
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = data.title,
            modifier = Modifier.padding(top = 9.dp),
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!data.subTitle.isNullOrBlank()) {
            Text(
                text = data.subTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
