package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.app.data.AccountUiState
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.core.focus.focusInvertedColors
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.data.datastore.PersonalTopNavItem

/**
 * 个人页账户侧栏，无 ViewModel 依赖，便于验证栏目选择和遥控器入口。
 *
 * 使用账户资料中的真实硬币、关注、粉丝和空间头图；未加载的数据以省略号占位。
 */
@Composable
internal fun PersonalSidebar(
    account: AccountUiState,
    selectedTab: PersonalTopNavItem,
    items: List<PersonalTopNavItem>,
    focusSaver: FocusSaver,
    navFocusRequester: FocusRequester,
    onSelect: (PersonalTopNavItem) -> Unit,
    onRefresh: (PersonalTopNavItem) -> Unit,
    onAccountClick: () -> Unit,
    onEnterContent: () -> Boolean,
    onSettingsClick: () -> Unit,
    onFollowingClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val selectedColor = if (isDark) Color(0xFFEB6D9A) else Color(0xFFAB3860)
    Box(
        modifier =
            Modifier
                .width(250.dp)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(
                        if (isDark) {
                            listOf(Color(0xFF2B2A29), Color(0xFF241C1C))
                        } else {
                            listOf(scheme.surfaceVariant, scheme.background)
                        },
                    ),
                ),
    ) {
        AccountBannerSlice(topPhoto = account.topPhoto, part = AccountBannerPart.Sidebar)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState())
                    .focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusSaverItem(focusSaver, "personal_account")
                        .touchClickable(onClick = onAccountClick),
                onClick = onAccountClick,
                shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(18.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                colors = focusInvertedColors(containerColor = Color.Transparent, contentColor = scheme.onSurface),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .background(scheme.onSurface.copy(alpha = 0.1f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (account.avatar.isNotBlank()) {
                            AsyncImage(
                                model = account.avatar,
                                contentDescription = "用户头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(82.dp),
                            )
                        } else {
                            Icon(
                                TvIcons.Account,
                                contentDescription = "用户头像",
                                modifier = Modifier.size(64.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    if (account.isLogin) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(30.dp).padding(start = 22.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = account.username.ifBlank { "哔哩哔哩用户" },
                                modifier = Modifier.widthIn(max = if (account.vipLabel == null) 138.dp else 100.dp),
                                style =
                                    MaterialTheme.typography.titleLarge.copy(
                                        fontSize = 24.sp,
                                        lineHeight = 30.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.sp,
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFFE58045))
                                        .padding(horizontal = 5.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = "LV.${account.level}",
                                    color = Color.White,
                                    style =
                                        MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.sp,
                                        ),
                                )
                            }
                            account.vipLabel?.let { vipLabel ->
                                Box(
                                    modifier =
                                        Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFDF729C))
                                            .padding(horizontal = 5.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = personalVipBadgeLabel(vipLabel),
                                        color = Color.White,
                                        modifier = Modifier.widthIn(max = 43.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style =
                                            MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                letterSpacing = 0.sp,
                                            ),
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            "登录哔哩哔哩",
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 30.sp),
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            "扫码登录，同步你的观看记录",
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 41.sp),
                        )
                    }
                }
            }
            if (account.isLogin) {
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccountStatistic(
                        value = formatAccountCount(account.coins),
                        label = "硬币",
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                    Surface(
                        onClick = onFollowingClick,
                        modifier =
                            Modifier
                                .weight(1f)
                                .focusSaverItem(focusSaver, "personal_following")
                                .testTag("personal_following")
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "查看关注列表"
                                }.touchClickable(onClick = onFollowingClick),
                        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                        colors = focusInvertedColors(Color.Transparent, scheme.onSurface),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AccountStatistic(value = formatAccountCount(account.following), label = "关注")
                        }
                    }
                    AccountStatistic(
                        value = formatAccountCount(account.follower),
                        label = "粉丝",
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(36.dp))
            items.forEachIndexed { index, item ->
                if (index > 0) Spacer(Modifier.height(7.dp))
                val isSelected = item == selectedTab
                Surface(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .then(if (isSelected) Modifier.focusRequester(navFocusRequester) else Modifier)
                            .focusSaverItem(focusSaver, "personal_section_${item.name}")
                            .onFocusChanged { if (it.isFocused) onSelect(item) }
                            .semantics { selected = isSelected }
                            .onPreviewKeyEvent { event ->
                                event.key == Key.DirectionRight &&
                                    event.type == KeyEventType.KeyDown &&
                                    onEnterContent()
                            }.touchClickable(onClick = {
                                onSelect(item)
                                onRefresh(item)
                            }),
                    onClick = {
                        onSelect(item)
                        onRefresh(item)
                    },
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = scheme.onSurface.copy(alpha = if (isSelected) 0.14f else 0.10f),
                            contentColor = if (isSelected) selectedColor else scheme.onSurface,
                            focusedContainerColor = scheme.onSurface.copy(alpha = 0.22f),
                            focusedContentColor = if (isSelected) selectedColor else scheme.onSurface,
                        ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(33.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            item.personalLabel,
                            modifier = Modifier.weight(1f),
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.sp,
                                ),
                        )
                        Icon(TvIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Surface(
                onClick = onSettingsClick,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusSaverItem(focusSaver, "personal_settings")
                        .testTag("personal_settings")
                        .onPreviewKeyEvent { event ->
                            if (event.key == Key.DirectionRight) {
                                if (event.type == KeyEventType.KeyDown) onSettingsClick()
                                true
                            } else {
                                false
                            }
                        }.touchClickable(onClick = onSettingsClick),
                shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                colors =
                    focusInvertedColors(
                        containerColor = scheme.onSurface.copy(alpha = 0.1f),
                        contentColor = scheme.onSurface,
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(33.dp).padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "设置",
                        modifier = Modifier.weight(1f),
                        style =
                            MaterialTheme.typography.labelLarge.copy(
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                    )
                    Icon(TvIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(15.dp))
                }
            }
            if (account.incognitoMode) {
                Text(
                    text = "无痕模式已开启",
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AccountStatistic(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            value,
            style =
                MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp,
                ),
        )
        Text(
            label,
            color = LocalContentColor.current.copy(alpha = 0.6f),
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp,
                ),
        )
    }
}

private val PersonalTopNavItem.personalLabel: String
    get() =
        when (this) {
            PersonalTopNavItem.ToView -> "稍后再看"
            PersonalTopNavItem.History -> "历史记录"
            PersonalTopNavItem.Favorite -> "收藏与订阅"
            PersonalTopNavItem.FollowingSeason -> "我的追番"
            PersonalTopNavItem.Courses -> "我的课程"
            PersonalTopNavItem.FollowingCinema -> "我的追剧"
        }
