package dev.frost819.newbv.app.ui.screen.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.viewmodel.comment.CommentUiState
import dev.frost819.newbv.biliapi.entity.comment.Comment
import dev.frost819.newbv.biliapi.entity.video.Tag
import dev.frost819.newbv.core.focus.touchClickable
import kotlinx.coroutines.launch

/** 页底完整标签横排，点击仍沿详情页既有搜索导航。 */
@Composable
internal fun VideoDetailTagsRow(
    tags: List<Tag>,
    onClickTag: (Tag) -> Unit,
    focusSaver: FocusSaver,
    nextSectionFocusRequester: FocusRequester? = null,
) {
    if (tags.isEmpty()) return
    val palette = detailAmbientPaletteLocal.current
    val savedTagId = focusSaver.savedKeyValue().removePrefix("detail_tag_").toIntOrNull()
    val listState = rememberLazyListState(tags.indexOfFirst { it.id == savedTagId }.coerceAtLeast(0))
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DetailCommunityTitle(text = "标签", modifier = Modifier.padding(horizontal = 40.dp))
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth().testTag("detail_tags_row"),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(30.dp),
        ) {
            itemsIndexed(tags, key = { _, tag -> tag.id }) { index, tag ->
                Surface(
                    onClick = { onClickTag(tag) },
                    modifier =
                        Modifier
                            .height(36.dp)
                            .focusProperties {
                                nextSectionFocusRequester?.let { down = it }
                                if (index == 0) left = FocusRequester.Cancel
                                if (index == tags.lastIndex) right = FocusRequester.Cancel
                            }.focusSaverItem(focusSaver, "detail_tag_${tag.id}")
                            .touchClickable(onClick = { onClickTag(tag) }),
                    shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = palette.accent.copy(alpha = 0.24f),
                            contentColor = Color.White.copy(alpha = 0.95f),
                            focusedContainerColor = palette.accent,
                            focusedContentColor = Color.Black,
                        ),
                ) {
                    Text(
                        text = tag.name,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * 页底评论横排预览。
 *
 * 预览与完整弹窗使用同一份评论状态；标题箭头和单卡都打开完整评论列表。
 * 加载/失败/空列表仍保留完整评论入口，失败时可在当前页重试。
 */
@Composable
internal fun VideoDetailCommentsRow(
    state: CommentUiState,
    onShowComments: () -> Unit,
    onRetry: () -> Unit,
    focusSaver: FocusSaver,
) {
    val palette = detailAmbientPaletteLocal.current
    val entryFocusRequester = focusSaver.focusRequesterFor("comments_bottom_entry")
    val sectionRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val initialIndex =
        remember(focusSaver, state.comments) {
            val savedId = focusSaver.savedKeyValue().removePrefix("comment_preview_").toLongOrNull()
            state.comments.indexOfFirst { it.rpid == savedId }.coerceAtLeast(0)
        }
    val listState = rememberLazyListState(initialIndex)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .bringIntoViewRequester(sectionRequester)
                // Keep the page-end margin inside the requested section, including the focused card's scale.
                .padding(bottom = 20.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DetailCommunityTitle(text = "评论")
            Surface(
                onClick = onShowComments,
                modifier =
                    Modifier
                        .size(32.dp)
                        .onFocusChanged {
                            if (it.isFocused) scope.launch { sectionRequester.bringIntoView() }
                        }.focusProperties {
                            state.comments.getOrNull(listState.firstVisibleItemIndex)?.let {
                                down = focusSaver.focusRequesterFor("comment_preview_${it.rpid}")
                            }
                        }.focusSaverItem(focusSaver, "comments_bottom_entry")
                        .touchClickable(onClick = onShowComments),
                shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                colors =
                    ClickableSurfaceDefaults.colors(
                        containerColor = palette.selection.copy(alpha = 0.2f),
                        contentColor = Color.White.copy(alpha = 0.7f),
                        focusedContainerColor = palette.accent,
                        focusedContentColor = Color.Black,
                    ),
                border =
                    ClickableSurfaceDefaults.border(
                        border =
                            Border(
                                border = BorderStroke(0.7.dp, palette.selection.copy(alpha = 0.5f)),
                                shape = CircleShape,
                            ),
                    ),
            ) {
                Icon(
                    imageVector = TvIcons.ChevronRight,
                    contentDescription = "查看全部评论",
                    modifier = Modifier.padding(6.dp),
                )
            }
        }
        when {
            state.comments.isNotEmpty() -> {
                LazyRow(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().testTag("detail_comments_row"),
                    contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(30.dp),
                ) {
                    itemsIndexed(state.comments, key = { _, comment -> comment.rpid }) { index, comment ->
                        DetailCommentPreview(
                            comment = comment,
                            onClick = onShowComments,
                            focusSaver = focusSaver,
                            modifier =
                                Modifier
                                    .onFocusChanged {
                                        if (it.isFocused) scope.launch { sectionRequester.bringIntoView() }
                                    }.focusProperties {
                                        up = entryFocusRequester
                                        down = FocusRequester.Cancel
                                        if (index == 0) left = FocusRequester.Cancel
                                        if (index == state.comments.lastIndex) right = FocusRequester.Cancel
                                    },
                        )
                    }
                }
            }
            state.error -> {
                Surface(
                    onClick = onRetry,
                    modifier =
                        Modifier
                            .padding(horizontal = 40.dp, vertical = 16.dp)
                            .onFocusChanged {
                                if (it.isFocused) scope.launch { sectionRequester.bringIntoView() }
                            }.focusSaverItem(focusSaver, "comments_bottom_retry")
                            .touchClickable(onClick = onRetry),
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = palette.accent.copy(alpha = 0.16f),
                            contentColor = Color.White,
                            focusedContainerColor = palette.accent,
                            focusedContentColor = Color.Black,
                        ),
                ) {
                    Text("评论加载失败，重试", modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
            else -> {
                Text(
                    text = if (state.loading || !state.commentList.loaded) "评论加载中…" else "暂无评论",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 40.dp, vertical = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun DetailCommentPreview(
    comment: Comment,
    onClick: () -> Unit,
    focusSaver: FocusSaver,
    modifier: Modifier = Modifier,
) {
    val palette = detailAmbientPaletteLocal.current
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .width(210.dp)
                .height(140.dp)
                .focusSaverItem(focusSaver, "comment_preview_${comment.rpid}")
                .touchClickable(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.09f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = palette.accent.copy(alpha = 0.2f),
                contentColor = Color.White,
                focusedContainerColor = palette.accent.copy(alpha = 0.36f),
                focusedContentColor = Color.White,
            ),
        border =
            ClickableSurfaceDefaults.border(
                focusedBorder =
                    Border(
                        border = BorderStroke(1.dp, palette.selection.copy(alpha = 0.9f)),
                        shape = shape,
                    ),
            ),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AsyncImage(
                    model = comment.avatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(22.dp).clip(CircleShape),
                )
                Text(
                    text = comment.userName,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = comment.message,
                fontSize = 14.sp,
                lineHeight = 17.sp,
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DetailCommunityTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        modifier = modifier,
    )
}
