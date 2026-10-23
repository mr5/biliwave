package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.app.viewmodel.user.UserSpaceUiState
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.LocalReduceMotion
import java.text.NumberFormat
import java.util.Locale

/** 用于验证作者头图来自真实资料，不将 URL 加入辅助功能朗读内容。 */
internal val UserSpaceBannerSource = SemanticsPropertyKey<String>("UserSpaceBannerSource")

/** 依据 Cheers C159 的 960×540dp 坐标呈现完整头图、跨边头像、账户信息和分类。 */
@Composable
internal fun UserSpaceHeader(
    state: UserSpaceUiState,
    viewportWidth: Dp,
    focusSaver: FocusSaver,
    focus: UserSpaceFocusState,
    onFollowingClick: () -> Unit,
    onRetryProfile: () -> Unit,
    onSelectCategory: (Int) -> Unit,
    onShowAllVideos: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenSort: () -> Unit,
) {
    val categories = state.categories.filter { it.tid > 0 }.distinctBy { it.tid }
    val categoryList = rememberLazyListState()
    LaunchedEffect(state.selectedCollection?.key, state.selectedTid, categories) {
        if (state.selectedCollection == null) {
            val index = if (state.selectedTid == 0) 0 else categories.indexOfFirst { it.tid == state.selectedTid } + 1
            if (index >= 0) categoryList.scrollToItem(index)
        }
    }
    Box(Modifier.fillMaxWidth().height(298.dp).testTag("user_space_header")) {
        if (state.topPhoto.isNotBlank()) {
            AsyncImage(
                model = state.topPhoto,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .offset(
                            x = (-40).dp,
                        ).wrapContentWidth(Alignment.Start, unbounded = true)
                        .requiredWidth(viewportWidth)
                        .height(140.dp)
                        .semantics { this[UserSpaceBannerSource] = state.topPhoto }
                        .testTag("user_space_banner"),
            )
        }
        Box(
            Modifier
                .offset(y = 114.dp)
                .size(120.dp)
                .clip(CircleShape)
                .background(Color(0xFF3F4649))
                .border(4.dp, Color.White, CircleShape)
                .testTag("user_space_avatar"),
        ) {
            Icon(
                TvIcons.Account,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(25.dp),
                tint = Color.White.copy(alpha = 0.45f),
            )
            if (state.face.isNotBlank()) {
                AsyncImage(
                    model = state.face,
                    contentDescription = "${state.name}的头像",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(4.dp).clip(CircleShape),
                )
            }
        }
        Column(
            Modifier.offset(x = 150.dp, y = 153.dp).width((viewportWidth - 630.dp).coerceAtLeast(200.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    state.name,
                    modifier = Modifier.weight(1f, fill = false).testTag("user_space_name"),
                    fontSize = 24.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.level?.let { level ->
                    AuthorBadge("LV.$level", Color(0xFFDD7138))
                }
                state.vipLabel?.takeIf { it.isNotBlank() }?.let { label ->
                    AuthorBadge(if (label == "年度大会员") "大会员" else label, Color(0xFF8E8F90))
                }
            }
            if (state.sign.isNotBlank()) {
                Text(
                    state.sign,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    color = Color.White.copy(alpha = 0.48f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("user_space_signature"),
                )
            }
        }
        HeaderStatisticsAndActions(state, focusSaver, focus, onFollowingClick, onOpenCollections, onOpenSort)
        if (state.profileError || state.categoriesError) {
            UserSpaceAction(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(y = 222.dp)
                        .userSpaceFocusItem(
                            focusSaver,
                            "user_space_profile_retry",
                            focus,
                        ).testTag("user_space_profile_retry"),
                onClick = onRetryProfile,
            ) {
                Text(
                    if (state.profileError) "资料加载失败，重试" else "分类加载失败，重试",
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                )
            }
        }
        if (state.selectedCollection == null) {
            LazyRow(
                modifier = Modifier.align(Alignment.TopCenter).offset(y = 259.dp).testTag("user_space_categories"),
                state = categoryList,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(30.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = 0) {
                    CategoryPill("全部", 0, state.selectedTid == 0, focusSaver, focus, onSelectCategory)
                }
                items(categories, key = { it.tid }) { category ->
                    CategoryPill(
                        "${category.name} (${category.count})",
                        category.tid,
                        state.selectedTid == category.tid,
                        focusSaver,
                        focus,
                        onSelectCategory,
                    )
                }
            }
        } else {
            UserSpaceAction(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = 261.dp)
                        .widthIn(max = viewportWidth - 160.dp)
                        .height(34.dp)
                        .userSpaceFocusItem(
                            focusSaver,
                            "user_space_collection_exit",
                            focus,
                        ).testTag("user_space_collection_exit"),
                onClick = onShowAllVideos,
                selected = true,
            ) {
                Row(
                    modifier = Modifier.testTag("user_space_collection_exit_content"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(TvIcons.Back, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        state.selectedCollection.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 15.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.HeaderStatisticsAndActions(
    state: UserSpaceUiState,
    saver: FocusSaver,
    focus: UserSpaceFocusState,
    onFollowingClick: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenSort: () -> Unit,
) {
    // The taller focus target grows around the statistics; preserve the reference text and action centers.
    Row(
        Modifier.align(Alignment.TopEnd).offset(y = 161.dp).height(58.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.following != null) {
            UserSpaceAction(
                modifier =
                    Modifier
                        .width(
                            90.dp,
                        ).height(58.dp)
                        .userSpaceFocusItem(saver, "user_space_following", focus)
                        .testTag("user_space_following"),
                onClick = onFollowingClick,
                container = Color.Transparent,
                padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) { AuthorStatistic(state.following, "关注数", Modifier.testTag("user_space_following_content")) }
        } else {
            Spacer(Modifier.width(90.dp))
        }
        Spacer(Modifier.width(17.dp))
        Box(Modifier.width(90.dp), contentAlignment = Alignment.Center) {
            state.follower?.let { AuthorStatistic(it, "粉丝数") }
        }
        Spacer(Modifier.width(41.dp))
        UserSpaceAction(
            modifier =
                Modifier
                    .width(
                        75.dp,
                    ).height(
                        40.dp,
                    ).userSpaceFocusItem(saver, "user_space_collections", focus)
                    .testTag("user_space_collections"),
            onClick = onOpenCollections,
            container = Color(0xFF929393),
            contentColor = Color.Black,
            padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.testTag("user_space_collections_content"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuthorCollectionIcon(Modifier.size(20.dp).testTag("user_space_collections_icon"))
                Text(
                    "合集",
                    modifier = Modifier.testTag("user_space_collections_label"),
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (state.selectedCollection == null) {
            Spacer(Modifier.width(33.dp))
            UserSpaceAction(
                modifier =
                    Modifier
                        .size(42.dp)
                        .userSpaceFocusItem(saver, "user_space_sort", focus)
                        .testTag("user_space_sort")
                        .semantics { contentDescription = "视频排序" },
                onClick = onOpenSort,
                container = Color.Black.copy(alpha = 0.7f),
                padding = PaddingValues(9.dp),
            ) { AuthorSortIcon(Modifier.size(23.dp).testTag("user_space_sort_icon")) }
        } else {
            Spacer(Modifier.width(75.dp))
        }
    }
}

@Composable
private fun AuthorStatistic(
    value: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    val color = androidx.tv.material3.LocalContentColor.current
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (value >= 10_000) value.toWanString() else NumberFormat.getIntegerInstance(Locale.US).format(value),
            fontSize = 15.sp,
            lineHeight = 18.sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
        )
        Text(
            label,
            fontSize = 14.sp,
            lineHeight = 17.sp,
            color = color.copy(alpha = if (color == Color.Black) 0.68f else 0.47f),
            maxLines = 1,
        )
    }
}

@Composable
private fun AuthorBadge(
    text: String,
    color: Color,
) {
    Text(
        text,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 5.dp, vertical = 3.dp),
        fontSize = 10.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        maxLines = 1,
    )
}

@Composable
private fun CategoryPill(
    text: String,
    tid: Int,
    selected: Boolean,
    saver: FocusSaver,
    focus: UserSpaceFocusState,
    onClick: (Int) -> Unit,
) {
    UserSpaceAction(
        modifier =
            Modifier
                .height(
                    34.dp,
                ).userSpaceFocusItem(saver, "user_space_category_$tid", focus)
                .testTag("user_space_category_$tid"),
        onClick = { onClick(tid) },
        selected = selected,
    ) {
        Text(
            text,
            modifier = Modifier.testTag("user_space_category_${tid}_label"),
            fontSize = 15.sp,
            lineHeight = 18.sp,
            maxLines = 1,
        )
    }
}

/** 作者页胶囊控件；选中与遥控焦点分别呈现，触屏和遥控执行同一真实动作。 */
@Composable
internal fun UserSpaceAction(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    selected: Boolean = false,
    container: Color = Color.White.copy(alpha = 0.08f),
    contentColor: Color = Color.White,
    padding: PaddingValues =
        PaddingValues(
            horizontal = 14.dp,
            vertical = 8.dp,
        ),
    shape: Shape = RoundedCornerShape(50),
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.semantics { this.selected = selected }.touchClickable(onClick = onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (selected) Color(0xFF989999) else container,
                contentColor = if (selected) Color.Black else contentColor,
                focusedContainerColor = Color(0xFFD5D5D5),
                focusedContentColor = Color.Black,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (LocalReduceMotion.current) 1f else 1.04f),
    ) {
        // Surface's Box owns fixed bounds; a wrapping child must align within those bounds rather than hug TopStart.
        Box(Modifier.align(Alignment.Center).padding(padding), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun AuthorCollectionIcon(modifier: Modifier) {
    val color = androidx.tv.material3.LocalContentColor.current
    Canvas(modifier) {
        val stroke = size.width * 0.07f
        drawRoundRect(
            color,
            Offset(size.width * 0.17f, size.height * 0.34f),
            Size(
                size.width * 0.66f,
                size.height * 0.55f,
            ),
            CornerRadius(stroke),
            style = Stroke(stroke),
        )
        drawLine(
            color,
            Offset(size.width * 0.23f, size.height * 0.22f),
            Offset(size.width * 0.77f, size.height * 0.22f),
            stroke,
            StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(size.width * 0.31f, size.height * 0.1f),
            Offset(size.width * 0.69f, size.height * 0.1f),
            stroke,
            StrokeCap.Round,
        )
    }
}

@Composable
private fun AuthorSortIcon(modifier: Modifier) {
    val color = androidx.tv.material3.LocalContentColor.current
    Canvas(modifier) {
        val stroke = size.width * 0.08f

        fun line(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
        ) = drawLine(
            color,
            Offset(size.width * x1, size.height * y1),
            Offset(
                size.width * x2,
                size.height * y2,
            ),
            stroke,
            StrokeCap.Round,
        )
        line(0.32f, 0.17f, 0.32f, 0.83f)
        line(0.12f, 0.37f, 0.32f, 0.17f)
        line(0.52f, 0.37f, 0.32f, 0.17f)
        line(0.68f, 0.17f, 0.68f, 0.83f)
        line(0.48f, 0.63f, 0.68f, 0.83f)
        line(0.88f, 0.63f, 0.68f, 0.83f)
    }
}
