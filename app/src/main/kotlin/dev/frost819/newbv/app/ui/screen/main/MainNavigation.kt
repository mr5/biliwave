package dev.frost819.newbv.app.ui.screen.main

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.TabDoubleActivation
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BVTypography
import dev.frost819.newbv.core.theme.LocalReduceMotion
import dev.frost819.newbv.data.datastore.NavigationStyle

/** 居中的胶囊导航，确认切换页面、向下进入内容，并共享页面焦点记录。 */
@Composable
internal fun MainNavigation(
    selectedSection: MainSection,
    avatar: String,
    isLogin: Boolean,
    focusSaver: FocusSaver,
    selectedFocusRequester: FocusRequester,
    onSelect: (MainSection) -> Unit,
    onEnterContent: () -> Boolean,
    onAccount: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    sections: List<MainSection> = MainSection.legacySections,
    style: NavigationStyle = NavigationStyle.Top,
    showTabIcons: Boolean = true,
    sideExpanded: Boolean = false,
    accountName: String = "",
    onSideExpand: () -> Unit = {},
    onSideDismiss: () -> Unit = {},
    onDoubleClick: (MainSection) -> Unit = {},
    refreshingSection: MainSection? = null,
) {
    if (style == NavigationStyle.Side) {
        SideMainNavigation(
            selectedSection = selectedSection,
            sections = sections,
            accountName = accountName,
            expanded = sideExpanded,
            onExpand = onSideExpand,
            onDismiss = onSideDismiss,
            avatar = avatar,
            isLogin = isLogin,
            focusSaver = focusSaver,
            selectedFocusRequester = selectedFocusRequester,
            onSelect = onSelect,
            onEnterContent = onEnterContent,
            onAccount = onAccount,
            onSettings = onSettings,
            showTabIcons = showTabIcons,
            modifier = modifier,
        )
        return
    }
    val doubleActivation =
        remember { TabDoubleActivation<MainSection>(ViewConfiguration.getDoubleTapTimeout().toLong()) }
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier
                .padding(start = 20.dp, top = 23.dp, end = 20.dp, bottom = 5.dp)
                .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NavigationButton(
            modifier = Modifier.width(42.dp).focusSaverItem(focusSaver, "main_account"),
            label = if (isLogin) "账号" else "登录",
            icon = TvIcons.Account,
            showLabel = false,
            onClick = onAccount,
        ) {
            if (isLogin && avatar.isNotBlank()) {
                AsyncImage(
                    model = avatar,
                    contentDescription = "账号",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(24.dp).clip(CircleShape),
                )
            } else {
                Icon(
                    TvIcons.Account,
                    contentDescription = if (isLogin) "账号" else "登录",
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (scheme.surface.luminance() < 0.5f) {
                            Color.Black.copy(alpha = 0.21f)
                        } else {
                            Color.White.copy(alpha = 0.42f)
                        },
                    ).border(0.5.dp, scheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(50))
                    .padding(4.dp)
                    .onPreviewKeyEvent { event ->
                        event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown && onEnterContent()
                    },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            sections.forEach { section ->
                key(section.tabId) {
                    NavigationButton(
                        modifier =
                            (
                                if (section ==
                                    selectedSection
                                ) {
                                    Modifier.focusRequester(selectedFocusRequester)
                                } else {
                                    Modifier
                                }
                            ).focusSaverItem(focusSaver, "main_${section.name}")
                                .onFocusChanged { if (!it.hasFocus) doubleActivation.reset() },
                        label = section.label,
                        icon = section.icon,
                        selected = selectedSection == section,
                        isTab = true,
                        showLabel = !showTabIcons || section != MainSection.Search,
                        showIcon = showTabIcons,
                        refreshing = refreshingSection == section,
                        onClick = {
                            onSelect(section)
                            if (doubleActivation.activate(section, SystemClock.uptimeMillis())) onDoubleClick(section)
                        },
                    )
                }
            }
        }
        NavigationButton(
            modifier = Modifier.width(42.dp).focusSaverItem(focusSaver, "main_settings"),
            label = "设置",
            icon = TvIcons.Settings,
            showLabel = false,
            onClick = onSettings,
        )
    }
}

/** 主导航真实操作胶囊，顶部与侧边共用焦点、触摸和选中语义。 */
@Composable
internal fun NavigationButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    isTab: Boolean = false,
    showLabel: Boolean = true,
    showIcon: Boolean = true,
    rowHeight: Dp = 26.dp,
    refreshing: Boolean = false,
    content: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .then(
                    if (isTab) {
                        Modifier.semantics {
                            this.selected = selected
                            role = Role.Tab
                        }
                    } else {
                        Modifier
                    },
                ).semantics {
                    if (refreshing) {
                        stateDescription = "正在刷新"
                        if (!showLabel) contentDescription = label
                    }
                }.touchClickable(onClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (selected) scheme.onSurface.copy(alpha = 0.11f) else Color.Transparent,
                contentColor = scheme.onSurface,
                focusedContainerColor = scheme.onSurface,
                focusedContentColor = scheme.surface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (LocalReduceMotion.current) 1f else 1.02f),
    ) {
        Row(
            modifier = Modifier.height(rowHeight).padding(horizontal = if (showLabel) 12.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (content != null) {
                Box(contentAlignment = Alignment.Center) { content() }
            } else if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = androidx.tv.material3.LocalContentColor.current,
                    strokeWidth = 1.5.dp,
                )
            } else if (showIcon) {
                Icon(icon, contentDescription = if (showLabel) null else label, modifier = Modifier.size(16.dp))
            }
            if (showLabel) Text(label, style = BVTypography.navigation)
        }
    }
}

internal val MainSection.icon: ImageVector
    get() =
        when (this) {
            MainSection.Recommend -> TvIcons.Recommend
            MainSection.Discover -> TvIcons.Discover
            MainSection.Live -> TvIcons.Live
            MainSection.Popular -> TvIcons.Popular
            MainSection.Dynamics -> TvIcons.Dynamics
            MainSection.Cinema -> TvIcons.Movies
            MainSection.Personal -> TvIcons.Personal
            MainSection.Search -> TvIcons.Search
            MainSection.Anime -> TvIcons.Popular
            MainSection.FindMovies -> TvIcons.FindMovies
            MainSection.History -> TvIcons.History
            MainSection.WatchLater -> TvIcons.WatchLater
            MainSection.FollowingBangumi -> TvIcons.FollowingBangumi
            MainSection.FollowingCinema -> TvIcons.FollowingCinema
            MainSection.Favorites -> TvIcons.Favorite
            MainSection.Courses -> TvIcons.Courses
        }
