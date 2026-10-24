package dev.frost819.newbv.app.ui.screen.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.settings.SettingsFocusGroup
import dev.frost819.newbv.app.ui.component.settings.settingsFocusItem
import dev.frost819.newbv.app.ui.screen.main.legacyNavigationTabIds
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.TabConfiguration
import dev.frost819.newbv.data.datastore.TabGroup
import dev.frost819.newbv.data.datastore.TabIds

/**
 * 全局 Tab 显隐和组内排序的独立 Native 页面，Top / Side 共用同一份真实偏好。
 *
 * 排序确认拿起后仅修改草稿，第二次确认提交，Back 取消草稿；没有草稿时 Back 返回设置原行。
 * 可隐藏全部内容与个人 Tab，固定搜索入口仍由主导航提供。恢复默认只重置 Tab 配置。
 */
@Composable
fun TabConfigurationScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val preferences by Prefs.navigationTabsFlow.collectAsStateWithLifecycle()
    TabConfigurationContent(
        modifier = modifier,
        configuration = preferences.configuration,
        legacyOrder = legacyNavigationTabIds(preferences.homePin),
        onConfigurationChange = { Prefs.tabConfiguration = it },
        onReset = Prefs::resetTabConfiguration,
        onBack = onBack,
        readConfiguration = { Prefs.tabConfiguration },
    )
}

/** 分离页面布局与持久化，所有修改仍通过调用方真实提交，不在焦点移动时写入。 */
@Composable
internal fun TabConfigurationContent(
    configuration: TabConfiguration,
    legacyOrder: List<String>,
    onConfigurationChange: (TabConfiguration) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    readConfiguration: () -> TabConfiguration = { configuration },
) {
    var sorting by rememberSaveable { mutableStateOf(false) }
    var pickedId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftValue by rememberSaveable { mutableStateOf<String?>(null) }
    val draft = draftValue?.let { TabConfiguration.decode(it) }
    val displayed = draft ?: configuration
    val orderedIds = displayed.orderedIds(legacyOrder)
    val cancelDraft = {
        pickedId = null
        draftValue = null
    }
    val move: (TabGroup, String, Int) -> Unit = { group, id, delta ->
        if (pickedId == id) {
            val currentDraft = draftValue?.let { TabConfiguration.decode(it) } ?: readConfiguration()
            draftValue = currentDraft.moved(group, id, delta, legacyOrder).encode()
        } else {
            cancelDraft()
            onConfigurationChange(readConfiguration().moved(group, id, delta, legacyOrder))
        }
    }
    BackHandler {
        if (pickedId != null) cancelDraft() else onBack()
    }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF414344), Color(0xFF302A28), Color(0xFF211C1A))),
                ),
    ) {
        SettingsFocusGroup(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 40.dp, end = 40.dp, top = 123.5.dp, bottom = 50.5.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                TabConfigurationRow(
                    id = "",
                    modifier =
                        Modifier.testTag("tab_configuration_sorting").semantics {
                            role = Role.Switch
                            toggleableState = ToggleableState(sorting)
                        },
                    label = "排序模式",
                    onClick = {
                        cancelDraft()
                        sorting = !sorting
                    },
                    trailingContent = { Text(if (sorting) "打开" else "关闭", fontSize = 13.sp) },
                )
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(33.dp)
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = if (sorting) "确认拿起，上下移动，再次确认保存；返回取消移动" else "开关控制 Tab 显示",
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        color = Color.White.copy(alpha = 0.43f),
                    )
                }
                TabGroup.entries.forEach { group ->
                    Box(Modifier.fillMaxWidth().height(20.dp).padding(start = 10.dp)) {
                        Text(
                            if (group == TabGroup.Content) "内容" else "个人",
                            modifier = Modifier.offset(y = 5.dp),
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            color = Color.White.copy(alpha = 0.43f),
                        )
                    }
                    val ids = orderedIds.filter { it in TabIds.forGroup(group) }
                    ids.forEachIndexed { index, id ->
                        key(id) {
                            val label = tabLabel(id)
                            val picked = pickedId == id
                            val bringIntoView = remember { BringIntoViewRequester() }
                            // 位置变化不产生新的焦点事件；拿起的行仍需随真实布局移动保持可见。
                            LaunchedEffect(picked, index) {
                                if (picked) {
                                    withFrameNanos { }
                                    bringIntoView.bringIntoView()
                                }
                            }
                            val select = {
                                val currentConfiguration = readConfiguration()
                                when {
                                    !sorting ->
                                        onConfigurationChange(
                                            currentConfiguration.withVisibility(
                                                id,
                                                id in currentConfiguration.hidden,
                                            ),
                                        )
                                    pickedId == id -> {
                                        val currentDraft = draftValue?.let { TabConfiguration.decode(it) }
                                        onConfigurationChange(
                                            (currentDraft ?: currentConfiguration).copy(
                                                hidden = currentConfiguration.hidden,
                                            ),
                                        )
                                        cancelDraft()
                                    }
                                    else -> {
                                        pickedId = id
                                        draftValue = currentConfiguration.encode()
                                    }
                                }
                            }
                            TabConfigurationRow(
                                id = id,
                                modifier =
                                    Modifier
                                        .testTag("tab_configuration_$id")
                                        .bringIntoViewRequester(bringIntoView)
                                        .onPreviewKeyEvent { event ->
                                            val direction =
                                                when (event.key) {
                                                    Key.DirectionUp -> -1
                                                    Key.DirectionDown -> 1
                                                    else -> 0
                                                }
                                            if (pickedId == id && direction != 0) {
                                                if (event.type == KeyEventType.KeyDown) move(group, id, direction)
                                                true
                                            } else {
                                                false
                                            }
                                        }.semantics {
                                            if (sorting) {
                                                selected = picked
                                                customActions =
                                                    buildList {
                                                        if (index > 0) {
                                                            add(
                                                                CustomAccessibilityAction("上移") {
                                                                    move(group, id, -1)
                                                                    true
                                                                },
                                                            )
                                                        }
                                                        if (index < ids.lastIndex) {
                                                            add(
                                                                CustomAccessibilityAction("下移") {
                                                                    move(group, id, 1)
                                                                    true
                                                                },
                                                            )
                                                        }
                                                    }
                                            } else {
                                                role = Role.Switch
                                                toggleableState =
                                                    ToggleableState(id !in configuration.hidden)
                                            }
                                        },
                                label = label,
                                onClick = select,
                                trailingContent = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (sorting) {
                                            Text(if (picked) "已拿起" else "${index + 1}", fontSize = 13.sp)
                                            TabMoveAction(id, label, -1, index > 0) { move(group, id, -1) }
                                            TabMoveAction(id, label, 1, index < ids.lastIndex) { move(group, id, 1) }
                                        } else {
                                            Text(if (id in configuration.hidden) "关闭" else "打开", fontSize = 13.sp)
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                Box(Modifier.padding(top = 7.dp)) {
                    TabConfigurationRow(
                        id = "",
                        modifier = Modifier.testTag("tab_configuration_reset"),
                        label = "恢复默认设置",
                        titleColor = Color(0xFFFFB2B2),
                        onClick = {
                            cancelDraft()
                            onReset()
                        },
                        trailingContent = {},
                    )
                }
            }
        }
        // 标题独立叠在滚动层上；C107 的上方行可从标题后经过，不留固定空白视口。
        Text(
            text = "Tab 配置",
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 54.75.dp),
            fontSize = 37.sp,
            lineHeight = 44.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.62f),
        )
    }
}

@Composable
private fun TabConfigurationRow(
    id: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleColor: Color = Color.Unspecified,
    trailingContent: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().height(33.dp).drawBehind {
            if (focused) {
                // 33dp 常规行外扩 2dp，密度 2 时对应实拍 66px → 74px；不缩放文字。
                val outset = 2.dp.toPx()
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(-outset, -outset),
                    size = Size(size.width + outset * 2, size.height + outset * 2),
                    cornerRadius = CornerRadius((size.height + outset * 2) / 2),
                )
            }
        },
    ) {
        Surface(
            modifier =
                modifier
                    .fillMaxSize()
                    .onFocusChanged { focused = it.isFocused }
                    .settingsFocusItem(label)
                    .touchClickable(onClick),
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            colors =
                ClickableSurfaceDefaults.colors(
                    containerColor = Color.White.copy(alpha = 0.12f),
                    contentColor = Color.White.copy(alpha = 0.92f),
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (id.isNotEmpty()) Icon(tabIcon(id), contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = titleColor,
                )
                trailingContent()
            }
        }
    }
}

/** 触摸和辅助点击的直接组内移动，不增加额外遥控焦点。 */
@Composable
private fun TabMoveAction(
    id: String,
    label: String,
    delta: Int,
    enabled: Boolean,
    onMove: () -> Unit,
) {
    val action = rememberUpdatedState(onMove)
    val name = if (delta < 0) "上移" else "下移"
    Box(
        modifier =
            Modifier
                .size(30.dp)
                .testTag("tab_move_${if (delta < 0) "up" else "down"}_$id")
                .semantics {
                    contentDescription = "$label$name"
                    role = Role.Button
                    if (enabled) {
                        onClick(name) {
                            action.value()
                            true
                        }
                    } else {
                        disabled()
                    }
                }.pointerInput(enabled) {
                    detectTapGestures { if (enabled) action.value() }
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (delta < 0) TvIcons.ChevronUp else TvIcons.ChevronDown,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.25f),
        )
    }
}

private fun tabLabel(id: String): String =
    when (id) {
        "recommend" -> "推荐"
        "discover" -> "发现"
        "live" -> "直播"
        "popular" -> "热门"
        "anime" -> "番剧"
        "cinema" -> "影视"
        "pgc_index" -> "找影片"
        "dynamics" -> "动态"
        "history" -> "历史记录"
        "watch_later" -> "稍后再看"
        "following_bangumi" -> "我的追番"
        "following_cinema" -> "我的追剧"
        "favorites" -> "收藏与订阅"
        "courses" -> "我的课程"
        "personal" -> "我的"
        else -> id
    }

private fun tabIcon(id: String): ImageVector =
    when (id) {
        "recommend" -> TvIcons.Recommend
        "discover" -> TvIcons.Discover
        "live" -> TvIcons.Live
        "popular", "anime" -> TvIcons.Popular
        "cinema" -> TvIcons.Movies
        "following_cinema" -> TvIcons.FollowingCinema
        "pgc_index" -> TvIcons.FindMovies
        "dynamics" -> TvIcons.Dynamics
        "history" -> TvIcons.History
        "watch_later" -> TvIcons.WatchLater
        "following_bangumi" -> TvIcons.FollowingBangumi
        "favorites" -> TvIcons.Favorite
        "courses" -> TvIcons.Courses
        else -> TvIcons.Personal
    }
