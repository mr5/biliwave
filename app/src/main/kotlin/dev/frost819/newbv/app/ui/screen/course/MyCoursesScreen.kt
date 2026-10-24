package dev.frost819.newbv.app.ui.screen.course

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.LoadingTip
import dev.frost819.newbv.app.ui.component.LoginRequiredPrompt
import dev.frost819.newbv.app.ui.component.RegisterRootBackToTop
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.openLogin
import dev.frost819.newbv.app.ui.navigation.CourseDetailRoute
import dev.frost819.newbv.app.viewmodel.course.MyCoursesUiState
import dev.frost819.newbv.app.viewmodel.course.MyCoursesViewModel
import dev.frost819.newbv.biliapi.entity.course.CourseSummary
import dev.frost819.newbv.core.focus.focusInvertedColors
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.data.datastore.LeftNaviItem
import kotlinx.coroutines.flow.distinctUntilChanged

/** 个人侧栏中的已购课程，复用当前登录会话并通过独立详情路由进入课程。 */
@Composable
fun MyCoursesScreen(
    ownerUid: Long,
    viewModel: MyCoursesViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(ownerUid) {
        if (viewModel.uiState.value.loginRequired) viewModel.refresh(ownerUid) else viewModel.load(ownerUid)
        onPauseOrDispose {}
    }
    MyCoursesContent(
        state = if (state.ownerUid == ownerUid) state else MyCoursesUiState(loading = true),
        focusSaver = focusSaver,
        onRetry = { viewModel.refresh(ownerUid) },
        onLoadMore = viewModel::loadMore,
        onLogin = navController::openLogin,
        onCourseClick = { navController.navigate(CourseDetailRoute(it.courseId)) },
    )
}

/** 真实已购课程网格；仅请求成功且列表为空时显示“没有相关记录”。 */
@Composable
internal fun MyCoursesContent(
    state: MyCoursesUiState,
    focusSaver: FocusSaver,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onLogin: () -> Unit,
    onCourseClick: (CourseSummary) -> Unit,
) {
    when {
        state.loginRequired -> LoginRequiredPrompt(focusSaver, "courses_login", onLogin, message = "登录后查看已购课程")
        state.loading || (!state.loaded && state.error == null) -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingTip() }
        }
        state.error != null && state.courses.isEmpty() ->
            CourseStatus(state.error, "重试", onRetry, focusSaver, "courses_retry")
        state.courses.isEmpty() -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CourseEmptyIcon()
                Spacer(Modifier.height(20.dp))
                Text("没有相关记录", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), fontSize = 18.sp)
            }
        }
        else -> {
            val savedCourseId = focusSaver.savedKeyValue().removePrefix("course_").toLongOrNull()
            val initialIndex =
                state.courses
                    .indexOfFirst { it.courseId == savedCourseId }
                    .takeIf { it >= 0 }
                    ?.plus(1) ?: 0
            val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = initialIndex)
            RegisterRootBackToTop(
                owner = LeftNaviItem.Personal,
                contentKey = "courses",
                canScrollBack = { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 },
            ) { gridState.scrollToItem(0) }
            LaunchedEffect(gridState, state.hasMore, state.loadingMore, state.loadMoreError, state.courses.size) {
                snapshotFlow {
                    gridState.layoutInfo.visibleItemsInfo
                        .lastOrNull()
                        ?.index ?: 0
                }.distinctUntilChanged()
                    .collect { last ->
                        if (state.hasMore &&
                            !state.loadingMore &&
                            state.loadMoreError == null &&
                            last >= state.courses.size - 6
                        ) {
                            onLoadMore()
                        }
                    }
            }
            TvLazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 30.dp, top = 16.dp, end = 40.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("我的课程", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
                items(state.courses, key = { it.courseId }) { course ->
                    Card(
                        onClick = { onCourseClick(course) },
                        modifier =
                            Modifier
                                .focusSaverItem(focusSaver, "course_${course.courseId}")
                                .touchClickable(onClick = { onCourseClick(course) }),
                        shape = CardDefaults.shape(shape = RoundedCornerShape(10.dp)),
                        colors = CardDefaults.colors(containerColor = Color.Transparent),
                    ) {
                        AsyncImage(
                            model = course.cover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        )
                        Text(
                            text = course.title,
                            fontSize = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
                        )
                        if (course.episodeCount > 0) {
                            Text("${course.episodeCount} 集", fontSize = 12.sp, modifier = Modifier.padding(4.dp))
                        }
                    }
                }
                if (state.loadingMore || state.loadMoreError != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (state.loadMoreError != null) {
                            CourseStatus("后续课程加载失败", "重试", onLoadMore, focusSaver, "courses_more_retry")
                        } else {
                            Text("课程加载中…", modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }
}

/** 课程页面的登录、错误和重试入口。 */
@Composable
internal fun CourseStatus(
    message: String,
    action: String,
    onAction: () -> Unit,
    focusSaver: FocusSaver,
    focusKey: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(message)
        Surface(
            onClick = onAction,
            modifier = Modifier.focusSaverItem(focusSaver, focusKey).touchClickable(onClick = onAction),
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
            colors = focusInvertedColors(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface),
        ) {
            Text(action, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
        }
    }
}

@Composable
private fun CourseEmptyIcon() {
    val color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    Canvas(Modifier.size(width = 72.dp, height = 52.dp)) {
        val path =
            Path().apply {
                moveTo(size.width * 0.03f, size.height * 0.46f)
                lineTo(size.width * 0.24f, size.height * 0.06f)
                quadraticBezierTo(size.width * 0.27f, 0f, size.width * 0.34f, 0f)
                lineTo(size.width * 0.66f, 0f)
                quadraticBezierTo(size.width * 0.73f, 0f, size.width * 0.76f, size.height * 0.06f)
                lineTo(size.width * 0.97f, size.height * 0.46f)
                lineTo(size.width * 0.97f, size.height * 0.9f)
                quadraticBezierTo(size.width * 0.97f, size.height, size.width * 0.88f, size.height)
                lineTo(size.width * 0.12f, size.height)
                quadraticBezierTo(size.width * 0.03f, size.height, size.width * 0.03f, size.height * 0.9f)
                close()
                moveTo(size.width * 0.03f, size.height * 0.46f)
                lineTo(size.width * 0.36f, size.height * 0.46f)
                cubicTo(
                    size.width * 0.36f,
                    size.height * 0.77f,
                    size.width * 0.64f,
                    size.height * 0.77f,
                    size.width * 0.64f,
                    size.height * 0.46f,
                )
                lineTo(size.width * 0.97f, size.height * 0.46f)
            }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
    }
}
