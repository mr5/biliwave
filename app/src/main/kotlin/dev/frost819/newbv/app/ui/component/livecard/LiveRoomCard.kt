package dev.frost819.newbv.app.ui.component.livecard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BVTypography

/**
 * 直播卡片。
 *
 * 展示直播封面、LIVE 标记、主播、人气和封面下两行信息；分区仍保留在可访问说明中。
 * 点击卡片进入直播间。
 *
 * @param data 卡片数据。
 * @param onClick 点击回调。
 */
@Composable
fun LiveRoomCard(
    modifier: Modifier = Modifier,
    data: LiveRoomCardData,
    onClick: () -> Unit,
) {
    var coverFocused by remember { mutableStateOf(false) }
    var coverHeight by remember { mutableIntStateOf(0) }
    val expansion = with(LocalDensity.current) { (coverHeight * 0.075f).toDp() }
    Column(modifier = modifier.fillMaxWidth()) {
        Card(
            onClick = onClick,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.625f)
                    .onSizeChanged { coverHeight = it.height }
                    .onFocusChanged { coverFocused = it.isFocused }
                    .testTag("live_cover_${data.roomId}")
                    .semantics {
                        contentDescription =
                            listOf(
                                "直播：${data.title}",
                                "主播：${data.uname}",
                                "在线：${data.onlineString}",
                                data.areaV2ParentName,
                                data.areaV2Name,
                            ).filter { it.isNotBlank() }.joinToString("，")
                    }.touchClickable(onClick = onClick),
            shape = CardDefaults.shape(RoundedCornerShape(6.dp)),
            scale = CardDefaults.scale(focusedScale = 1.15f),
            border =
                CardDefaults.border(
                    focusedBorder =
                        Border(
                            border = androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent),
                            shape = RoundedCornerShape(6.dp),
                        ),
                ),
        ) {
            LiveCardCover(
                cover = data.cover,
                uname = data.uname,
                onlineString = data.onlineString,
                roomId = data.roomId,
            )
        }

        LiveCardInfo(
            // 焦点封面向上下各扩展 7.5%，说明文字同步下移，保持与参考一样的封面下间距。
            modifier = Modifier.fillMaxWidth().padding(top = if (coverFocused) expansion else 0.dp),
            title = data.title,
            uname = data.uname,
            roomId = data.roomId,
        )
    }
}

@Composable
private fun LiveCardCover(
    modifier: Modifier = Modifier,
    cover: String,
    uname: String,
    onlineString: String,
    roomId: Long,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(6.dp)),
    ) {
        AsyncImage(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp)),
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
        )

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.6f),
                                ),
                        ),
                    ),
        )

        Box(
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFEC78A5))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = "LIVE",
                modifier = Modifier.testTag("live_badge_$roomId"),
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
            )
        }

        Text(
            text = uname,
            style = BVTypography.videoStats.copy(fontSize = 10.5.sp),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .align(
                        Alignment.BottomStart,
                    ).fillMaxWidth(0.72f)
                    .padding(8.dp)
                    .testTag("live_host_overlay_$roomId"),
        )

        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = onlineString,
                modifier = Modifier.testTag("live_online_$roomId"),
                style = BVTypography.videoStats,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LiveCardInfo(
    modifier: Modifier = Modifier,
    title: String,
    uname: String,
    roomId: Long,
) {
    Column(
        modifier = modifier.padding(top = 7.dp, bottom = 5.dp),
    ) {
        Text(
            text = title,
            modifier = Modifier.fillMaxWidth().testTag("live_title_$roomId"),
            style = BVTypography.videoTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = uname,
            style = BVTypography.videoCreator,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().testTag("live_host_$roomId"),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LiveRoomCardPreview() {
    dev.frost819.newbv.core.theme.BVTheme {
        Box(modifier = Modifier.width(380.dp)) {
            LiveRoomCard(
                data =
                    LiveRoomCardData(
                        roomId = 2537621,
                        title = "你控灯，我来拍。互动拍拍灯(砸地鼠玩法)",
                        uname = "诺艾尔",
                        uid = 33306582,
                        cover = "",
                        face = "",
                        areaV2Name = "搞笑整蛊",
                        areaV2ParentName = "互动玩法",
                        onlineString = "1.2万",
                        watchedString = "3.5万",
                    ),
                onClick = {},
            )
        }
    }
}
