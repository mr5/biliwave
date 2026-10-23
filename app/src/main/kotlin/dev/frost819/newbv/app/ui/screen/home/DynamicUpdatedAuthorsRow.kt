package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.biliapi.entity.user.DynamicUpdatedAuthor
import dev.frost819.newbv.core.focus.focusedBorder
import kotlinx.coroutines.flow.first

/** 横向展示动态更新作者；稳定 mid 焦点记录可恢复横向滚动到屏外的作者。 */
@Composable
internal fun DynamicUpdatedAuthorsRow(
    authors: List<DynamicUpdatedAuthor>,
    focusSaver: FocusSaver,
    onAuthorClick: (DynamicUpdatedAuthor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val window = LocalWindowInfo.current
    val restoreKey = remember(focusSaver) { focusSaver.savedKeyValue() }
    LaunchedEffect(restoreKey, authors.map { it.mid }) {
        val index = authors.indexOfFirst { "DynamicAuthor_${it.mid}" == restoreKey }
        if (index >= 0) {
            listState.scrollToItem(index)
            snapshotFlow {
                window.isWindowFocused && listState.layoutInfo.visibleItemsInfo.any { it.key == restoreKey }
            }.first { it }
            withFrameNanos { }
            runCatching { focusSaver.focusRequesterFor(restoreKey).requestFocus() }
        }
    }
    LazyRow(
        modifier = modifier.fillMaxWidth().testTag("dynamic_authors"),
        state = listState,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(authors, key = { "DynamicAuthor_${it.mid}" }) { author ->
            Column(
                modifier =
                    Modifier
                        .width(110.dp)
                        .testTag("DynamicAuthor_${author.mid}")
                        .focusSaverItem(focusSaver, "DynamicAuthor_${author.mid}")
                        .focusedBorder(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White.copy(alpha = 0.85f),
                            width = 2.dp,
                        ).clickable { onAuthorClick(author) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(50.dp).testTag("DynamicAuthorAvatar_${author.mid}")) {
                    AsyncImage(
                        model = author.face,
                        contentDescription = author.name + if (author.hasUpdate) "，有更新" else "",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(50.dp).clip(CircleShape),
                    )
                    if (author.hasUpdate) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(10.dp)
                                .background(Color(0xFFFB7299), CircleShape)
                                .border(1.dp, Color.White, CircleShape)
                                .testTag("DynamicAuthorUnread_${author.mid}"),
                        )
                    }
                }
                Text(
                    author.name,
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
