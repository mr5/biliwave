package dev.frost819.newbv.app.ui.component.comment

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.biliapi.entity.comment.Comment
import dev.frost819.newbv.core.focus.touchClickable
import java.util.Calendar

private val commentAccent = Color(0xFFFF6C9D)
private val commentMuted = Color.White.copy(alpha = 0.5f)

/** 详情模式的全屏深色模糊背景；旧平台使用低透明封面和渐变保持可读性。 */
@Composable
internal fun DetailCommentsBackdrop(cover: String?) {
    Box(
        modifier =
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF323235), Color(0xFF241E22), Color(0xFF19171B))),
            ),
    ) {
        if (!cover.isNullOrBlank()) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier.fillMaxSize().then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(90.dp).alpha(0.22f)
                        } else {
                            Modifier.alpha(0.035f)
                        },
                    ),
            )
        }
    }
}

/**
 * 详情评论页宽行。
 *
 * 圆头像、昵称、相对时间和轻量操作与正文、大图分层排列。子操作获得焦点时整行
 * 使用玻璃底高亮；赞、楼中楼、文字展开、图片查看沿用原回调。
 */
@Composable
internal fun DetailCommentCard(
    comment: Comment,
    isLiking: Boolean,
    showReplyButton: Boolean,
    isExpanded: Boolean,
    isLoadingReplies: Boolean,
    isTextExpanded: Boolean,
    onToggleTextExpand: () -> Unit,
    onToggleReplies: () -> Unit,
    onToggleLike: () -> Unit,
    onImageClick: (List<String>, Int) -> Unit,
    indent: Dp = 0.dp,
    initialFocusRequester: FocusRequester? = null,
) {
    var hasFocus by remember(comment.rpid) { mutableStateOf(false) }
    var isTextOverflowing by remember(comment.rpid) { mutableStateOf(false) }
    val relativeTime = remember(comment.ctime) { formatCommentRelativeTime(comment.ctime) }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = indent)
                .onFocusChanged { hasFocus = it.hasFocus }
                .then(initialFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .focusGroup()
                .clip(RoundedCornerShape(10.dp))
                .background(if (hasFocus) Color.White.copy(alpha = 0.1f) else Color.Transparent)
                .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AsyncImage(
            model = comment.avatar,
            contentDescription = "${comment.userName}头像",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(if (indent > 0.dp) 32.dp else 40.dp).clip(CircleShape),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = comment.userName,
                    color = if (comment.isUp) commentAccent else Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 260.dp),
                )
                if (relativeTime.isNotEmpty()) {
                    Text(text = relativeTime, fontSize = 15.sp, color = commentMuted, maxLines = 1)
                }
                DetailCommentAction(
                    text = comment.likeCount.toString(),
                    description = if (comment.isLiked) "取消点赞 ${comment.likeCount}" else "点赞 ${comment.likeCount}",
                    icon = TvIcons.Like,
                    selected = comment.isLiked,
                    enabled = !isLiking,
                    onClick = onToggleLike,
                )
                if (showReplyButton) {
                    DetailCommentAction(
                        text = if (isLoadingReplies) "加载中" else comment.replyCount.toString(),
                        description = if (isExpanded) "收起回复" else "展开回复 ${comment.replyCount}",
                        icon = TvIcons.Comments,
                        selected = isExpanded,
                        enabled = !isLoadingReplies,
                        onClick = onToggleReplies,
                    )
                }
            }
            Text(
                text = comment.message,
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 14.sp,
                lineHeight = 18.sp,
                maxLines = if (isTextExpanded) Int.MAX_VALUE else 8,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (it.hasVisualOverflow) isTextOverflowing = true },
            )
            if (comment.pictures.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.testTag("detail_comment_pictures_${comment.rpid}"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(comment.pictures) { index, picture ->
                        DetailCommentPicture(
                            picture = picture,
                            index = index,
                            onClick = { onImageClick(comment.pictures, index) },
                        )
                    }
                }
            }
            if (isTextOverflowing) {
                DetailCommentAction(
                    text = if (isTextExpanded) "收起" else "展开",
                    description = if (isTextExpanded) "收起评论正文" else "展开评论正文",
                    icon = if (isTextExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    onClick = onToggleTextExpand,
                )
            }
        }
    }
}

@Composable
private fun DetailCommentPicture(
    picture: String,
    index: Int,
    onClick: () -> Unit,
) {
    var aspectRatio by remember(picture) { mutableStateOf(16f / 9f) }
    val width = minOf(432f, 300f * aspectRatio).dp
    val height = (width.value / aspectRatio).dp
    Surface(
        onClick = onClick,
        modifier =
            Modifier
                .size(width = width, height = height)
                .touchClickable(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.04f),
                focusedContainerColor = Color.White.copy(alpha = 0.1f),
            ),
    ) {
        AsyncImage(
            model = picture,
            contentDescription = "评论图片 ${index + 1}",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            onSuccess = { result ->
                val image = result.result.image
                if (image.width > 0 && image.height > 0) aspectRatio = image.width.toFloat() / image.height
            },
        )
    }
}

@Composable
private fun DetailCommentAction(
    text: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description }.touchClickable(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(6.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = if (selected) commentAccent else commentMuted,
                focusedContainerColor = Color.Transparent,
                focusedContentColor = Color.White,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = text, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 1)
        }
    }
}

/** 将评论接口的秒级时间转换为电视界面使用的简短中文相对时间。 */
internal fun formatCommentRelativeTime(
    createdAtSeconds: Long,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    if (createdAtSeconds <= 0) return ""
    val createdAt = createdAtSeconds.coerceAtMost(Long.MAX_VALUE / 1_000L) * 1_000L
    val elapsedSeconds = ((nowMillis - createdAt).coerceAtLeast(0L) / 1_000L)
    val days = elapsedSeconds / 86_400L
    return when {
        elapsedSeconds < 60L -> "刚刚"
        elapsedSeconds < 3_600L -> "${elapsedSeconds / 60L}分钟前"
        elapsedSeconds < 86_400L -> "${elapsedSeconds / 3_600L}小时前"
        days == 1L -> "昨天"
        days < 30L -> "${days}天前"
        days < 365L -> "${days / 30L}个月前"
        else -> {
            val currentYear = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.YEAR)
            val createdYear = Calendar.getInstance().apply { timeInMillis = createdAt }.get(Calendar.YEAR)
            val years = (currentYear - createdYear).coerceAtLeast(1)
            if (years == 1) "去年" else "${years}年前"
        }
    }
}
