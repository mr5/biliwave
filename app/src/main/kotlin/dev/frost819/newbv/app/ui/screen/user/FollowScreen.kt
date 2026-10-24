package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.TvLazyVerticalGrid
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.navigation.FollowRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.viewmodel.user.FollowUiState
import dev.frost819.newbv.app.viewmodel.user.FollowViewModel
import dev.frost819.newbv.biliapi.entity.user.FollowedUser
import dev.frost819.newbv.core.focus.focusInvertedColors
import dev.frost819.newbv.core.focus.touchClickable
import kotlinx.coroutines.flow.first

/** 真实关注列表路由，复用现有仓库分页获取的关注数据，可进入每位 UP 主的空间。 */
fun NavGraphBuilder.followScreen(navController: NavController) {
    composable<FollowRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<FollowRoute>()
        val viewModel: FollowViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        LaunchedEffect(route.mid) { viewModel.init(route.mid) }
        FollowContent(
            state = state,
            focusSaver = rememberFocusSaver(),
            onBack = { navController.popBackStack() },
            onRetry = { viewModel.refresh(route.mid) },
            onUserClick = { user ->
                navController.navigate(UserSpaceRoute(mid = user.mid, name = user.name, face = user.avatar))
            },
        )
    }
}

/** 关注列表内容与完整加载、失败重试、空态；以用户 mid 保持进入 UP 空间后的返回焦点。 */
@Composable
internal fun FollowContent(
    state: FollowUiState,
    focusSaver: FocusSaver,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onUserClick: (FollowedUser) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val gridState = rememberLazyGridState()
    var refreshEpoch by rememberSaveable { mutableStateOf(0) }
    val restore = remember(focusSaver) { FollowFocusState(focusSaver.savedKeyValue()) }
    val window = LocalWindowInfo.current
    val retry = {
        refreshEpoch++
        onRetry()
    }
    val fallbackKey =
        when {
            state.users.isNotEmpty() -> "follow_user_${state.users.first().mid}"
            state.error -> "follow_retry"
            else -> "follow_back"
        }
    val validKeys =
        state.users.map { "follow_user_${it.mid}" }.toSet() +
            setOf("follow_back", "follow_refresh") +
            if (state.error && state.users.isEmpty()) setOf("follow_retry") else emptySet()
    val targetKey =
        restore.initialKey.takeIf { refreshEpoch == 0 && it in validKeys } ?: fallbackKey
    LaunchedEffect(state.mid, state.loading, targetKey, refreshEpoch) {
        if (state.mid <= 0L || (state.loading && state.users.isEmpty())) {
            restore.restoredTarget = null
            return@LaunchedEffect
        }
        if (restore.restoredTarget == targetKey && restore.restoredEpoch == refreshEpoch) return@LaunchedEffect
        val userIndex = state.users.indexOfFirst { "follow_user_${it.mid}" == targetKey }
        if (userIndex >= 0) {
            snapshotFlow { window.isWindowFocused && gridState.layoutInfo.totalItemsCount > userIndex }.first { it }
        }
        if (userIndex >= 0 && restore.laidOut[targetKey] != true) gridState.scrollToItem(userIndex)
        snapshotFlow { window.isWindowFocused && restore.laidOut[targetKey] == true }.first { it }
        while (true) {
            withFrameNanos { }
            val accepted =
                window.isWindowFocused &&
                    runCatching { focusSaver.focusRequesterFor(targetKey).requestFocus() }.getOrDefault(false)
            if (accepted && restore.focused[targetKey] == true) {
                restore.restoredTarget = targetKey
                restore.restoredEpoch = refreshEpoch
                break
            }
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("follow_screen")
                .background(Brush.verticalGradient(listOf(scheme.surfaceVariant, scheme.background, scheme.surface)))
                .onKeyEvent { event ->
                    if (event.key == Key.Menu && event.type == KeyEventType.KeyUp) {
                        retry()
                        true
                    } else {
                        false
                    }
                },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 40.dp, top = 28.dp, end = 40.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FollowAction(
                modifier = Modifier.followFocusItem(focusSaver, "follow_back", restore).testTag("follow_back"),
                onClick = onBack,
            ) {
                Icon(TvIcons.Back, contentDescription = "返回", modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("关注列表", fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (state.loading) "正在加载关注列表" else "共 ${state.users.size} 位 UP 主",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
            FollowAction(
                modifier = Modifier.followFocusItem(focusSaver, "follow_refresh", restore).testTag("follow_refresh"),
                onClick = retry,
            ) {
                Text("刷新", fontSize = 14.sp)
            }
        }
        when {
            state.loading && state.users.isEmpty() ->
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.testTag("follow_loading"), color = scheme.onSurface)
                }
            state.error && state.users.isEmpty() ->
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                ) {
                    Text("关注列表加载失败", fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Text("请检查网络后重试", fontSize = 13.sp, color = scheme.onSurfaceVariant)
                    FollowAction(
                        modifier =
                            Modifier
                                .followFocusItem(
                                    focusSaver,
                                    "follow_retry",
                                    restore,
                                ).testTag("follow_retry"),
                        onClick = retry,
                    ) {
                        Text("重试", fontSize = 14.sp)
                    }
                }
            state.users.isEmpty() ->
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("还没有关注任何 UP 主", fontSize = 20.sp, color = scheme.onSurfaceVariant)
                }
            else ->
                TvLazyVerticalGrid(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 40.dp, top = 20.dp, end = 40.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(state.users, key = { it.mid }) { user ->
                        FollowedUserCard(
                            modifier =
                                Modifier
                                    .followFocusItem(focusSaver, "follow_user_${user.mid}", restore)
                                    .testTag("follow_user_${user.mid}"),
                            user = user,
                            onClick = { onUserClick(user) },
                        )
                    }
                }
        }
    }
}

private class FollowFocusState(
    val initialKey: String,
) {
    val laidOut = mutableStateMapOf<String, Boolean>()
    val focused = mutableStateMapOf<String, Boolean>()
    var restoredTarget: String? = null
    var restoredEpoch = -1
}

@Composable
private fun Modifier.followFocusItem(
    saver: FocusSaver,
    key: String,
    state: FollowFocusState,
): Modifier {
    DisposableEffect(state, key) {
        onDispose {
            state.laidOut.remove(key)
            state.focused.remove(key)
        }
    }
    return focusSaverItem(saver, key)
        .onGloballyPositioned { state.laidOut[key] = true }
        .onFocusChanged { state.focused[key] = it.isFocused }
}

@Composable
private fun FollowAction(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.touchClickable(onClick = onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        colors = focusInvertedColors(scheme.onSurface.copy(alpha = 0.1f), scheme.onSurface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun FollowedUserCard(
    modifier: Modifier = Modifier,
    user: FollowedUser,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.touchClickable(onClick = onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(16.dp)),
        colors = focusInvertedColors(scheme.onSurface.copy(alpha = 0.07f), scheme.onSurface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(52.dp).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(TvIcons.Account, contentDescription = null, modifier = Modifier.size(36.dp))
                if (user.avatar.isNotBlank()) {
                    AsyncImage(
                        user.avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    user.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    user.sign.ifBlank { "这个人很神秘" },
                    fontSize = 11.sp,
                    color = LocalContentColor.current.copy(alpha = 0.6f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
