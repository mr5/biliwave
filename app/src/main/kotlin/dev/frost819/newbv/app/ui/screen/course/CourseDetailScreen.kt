package dev.frost819.newbv.app.ui.screen.course

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.LoadingTip
import dev.frost819.newbv.app.ui.component.LoginRequiredPrompt
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.openLogin
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.navigation.CourseDetailRoute
import dev.frost819.newbv.app.ui.navigation.VideoPlayerRoute
import dev.frost819.newbv.app.ui.screen.detail.VideoDetailScrollLayout
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.app.viewmodel.course.CourseDetailUiState
import dev.frost819.newbv.app.viewmodel.course.CourseDetailViewModel
import dev.frost819.newbv.biliapi.entity.course.CourseDetail
import dev.frost819.newbv.biliapi.entity.course.CourseEpisode
import dev.frost819.newbv.biliapi.entity.course.isPlayable
import dev.frost819.newbv.core.focus.focusInvertedColors
import dev.frost819.newbv.core.focus.touchClickable

/** 注册课程专属详情路由，课程 season/episode ID 不进入普通视频或番剧详情。 */
fun NavGraphBuilder.courseDetailScreen(navController: NavController) {
    composable<CourseDetailRoute> {
        val model: CourseDetailViewModel = hiltViewModel()
        val state by model.uiState.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val focusSaver = rememberFocusSaver()
        LifecycleResumeEffect(model) {
            if (model.uiState.value.loginRequired) model.load()
            onPauseOrDispose {}
        }
        CourseDetailContent(
            state = state,
            focusSaver = focusSaver,
            onRetry = model::load,
            onLogin = navController::openLogin,
            onUnavailable = { ToastUtils.show(context, "当前账号不可观看此分集") },
            onPlay = { detail, episode ->
                if (episode.isPlayable) {
                    navController.navigate(coursePlaybackRoute(detail, episode))
                } else {
                    ToastUtils.show(context, "当前账号不可观看此分集")
                }
            },
        )
    }
}

/** 课程真实详情与完整分集目录；未知、锁定或未发布分集仍可查看权限说明。 */
@Composable
internal fun CourseDetailContent(
    state: CourseDetailUiState,
    focusSaver: FocusSaver,
    onRetry: () -> Unit,
    onLogin: () -> Unit,
    onPlay: (CourseDetail, CourseEpisode) -> Unit,
    onUnavailable: () -> Unit,
) {
    val detail = state.detail
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingTip() }
        state.loginRequired ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoginRequiredPrompt(focusSaver, "course_detail_login", onLogin, message = "登录已失效，请重新登录")
            }
        state.error != null ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CourseStatus(state.error, "重试", onRetry, focusSaver, "course_detail_retry")
            }
        detail != null -> {
            focusSaver.RestoreFocus()
            VideoDetailScrollLayout(cover = detail.cover, modifier = Modifier.testTag("course_detail_scroll")) {
                CourseHeader(detail, focusSaver) { onPlay(detail, it) }
                Text(
                    "分集（${detail.episodes.size}）",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 40.dp, vertical = 12.dp),
                )
                if (detail.episodes.isEmpty()) {
                    Text("课程暂无分集", modifier = Modifier.padding(horizontal = 40.dp, vertical = 20.dp))
                }
                // 使用详情页的最小焦点滚动策略，使首屏标题与播放入口不会因 TV 定轴滚动移出视口。
                detail.episodes.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        row.forEach { episode ->
                            CourseEpisodeCard(
                                episode = episode,
                                focusSaver = focusSaver,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (episode.isPlayable) onPlay(detail, episode) else onUnavailable()
                                },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseHeader(
    detail: CourseDetail,
    focusSaver: FocusSaver,
    onPlay: (CourseEpisode) -> Unit,
) {
    val progress = detail.userStatus.progress
    val resume = detail.episodes.firstOrNull { it.id == progress?.episodeId && it.isPlayable }
    val target = resume ?: detail.episodes.firstOrNull { it.isPlayable }
    val completedResume = resume != null && progress?.time == -1
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 40.dp, top = 32.dp, end = 40.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                detail.title,
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("course_title"),
            )
            if (detail.author.uname.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(
                        model = detail.author.avatar,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                    Text(detail.author.uname, fontSize = 16.sp)
                }
            }
            Text(
                listOfNotNull(
                    detail.releaseInfo.takeIf { it.isNotBlank() },
                    if (detail.userStatus.payed == 1) "已购课程" else "课程",
                ).joinToString(" · "),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            if (detail.subtitle.isNotBlank()) {
                Text(detail.subtitle, fontSize = 16.sp, lineHeight = 24.sp)
            }
            if (target != null) {
                if (completedResume) {
                    Text("上次课时已学完", fontSize = 14.sp)
                }
                Surface(
                    onClick = { onPlay(target) },
                    modifier =
                        Modifier
                            .focusSaverItem(focusSaver, "course_play")
                            .testTag("course_play")
                            .touchClickable(onClick = { onPlay(target) }),
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
                    colors =
                        focusInvertedColors(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                            MaterialTheme.colorScheme.onSurface,
                        ),
                ) {
                    Row(
                        Modifier.heightIn(min = 48.dp).padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(TvIcons.Play, contentDescription = null, modifier = Modifier.size(20.dp))
                        val action =
                            when {
                                completedResume -> "重新学习"
                                resume != null && (progress?.time ?: 0) > 0 -> "继续学习"
                                else -> "开始学习"
                            }
                        Text(action, fontSize = 18.sp)
                    }
                }
            } else {
                Text("当前账号暂无可观看分集", fontSize = 14.sp)
            }
        }
        AsyncImage(
            model = detail.cover,
            contentDescription = "课程封面",
            contentScale = ContentScale.Crop,
            modifier = Modifier.width(250.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)),
        )
    }
}

@Composable
private fun CourseEpisodeCard(
    episode: CourseEpisode,
    focusSaver: FocusSaver,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .focusSaverItem(focusSaver, "course_episode_${episode.id}")
                .testTag("course_episode_${episode.id}")
                .touchClickable(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors =
            focusInvertedColors(
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (episode.isPlayable) 0.9f else 0.5f),
            ),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${episode.index.takeIf { it > 0 }?.let { "$it. " }.orEmpty()}${episode.title}",
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (episode.isPlayable) courseDuration(episode.duration) else "当前账号不可观看",
                fontSize = 12.sp,
            )
        }
    }
}

private fun courseDuration(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/** 仅将属于当前课程的可播放分集映射到独立课程源，保留 Long ID 而不填入 PGC epid。 */
internal fun coursePlaybackRoute(
    detail: CourseDetail,
    episode: CourseEpisode,
): VideoPlayerRoute {
    require(episode.isPlayable) { "当前账号不可观看此分集" }
    require(detail.episodes.any { it.id == episode.id && it.aid == episode.aid && it.cid == episode.cid }) {
        "分集不属于当前课程"
    }
    return VideoPlayerRoute(
        aid = episode.aid,
        cid = episode.cid,
        title = episode.title,
        cover = episode.cover.ifBlank { detail.cover },
        courseSeasonId = detail.seasonId,
        courseEpisodeId = episode.id,
    )
}
