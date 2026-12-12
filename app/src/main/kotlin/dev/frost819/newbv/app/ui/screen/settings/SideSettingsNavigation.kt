package dev.frost819.newbv.app.ui.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.frost819.newbv.app.ui.component.TvIcons
import dev.frost819.newbv.app.ui.component.design.BiliControlDefaults
import dev.frost819.newbv.app.ui.component.settings.SettingsFocusGroup
import dev.frost819.newbv.app.ui.component.settings.settingsFocusItem
import dev.frost819.newbv.core.focus.touchClickable
import dev.frost819.newbv.core.theme.BiliWaveDesign

/** Side 的视觉顺序独立于旧枚举编码；全部九类真实设置保留。 */
internal val sideSettingsCategories =
    listOf(
        SettingsMenuNavItem.UI,
        SettingsMenuNavItem.AudioVideo,
        SettingsMenuNavItem.Continuous,
        SettingsMenuNavItem.Danmaku,
        SettingsMenuNavItem.Subtitle,
        SettingsMenuNavItem.Other,
        SettingsMenuNavItem.Storage,
        SettingsMenuNavItem.Info,
        SettingsMenuNavItem.About,
    )

/** 常驻左侧设置分类；白色焦点与当前右页选中语义分离，确认才切换真实页。 */
@Composable
internal fun SideSettingsNavigation(
    activeCategory: SettingsMenuNavItem,
    focusRequestKey: Any?,
    onFocusRestored: () -> Unit,
    onSelect: (SettingsMenuNavItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsFocusGroup(
        modifier = modifier.testTag("settings_side_navigation"),
        initialFocusKey = activeCategory.displayName,
        focusRequestKey = focusRequestKey,
        requestedFocusKey = activeCategory.displayName,
        onFocusRestored = onFocusRestored,
    ) {
        BoxWithConstraints {
            val inset = if (maxWidth < 200.dp) 12.dp else 20.dp
            Column(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = inset, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                sideSettingsCategories.forEach { item ->
                    SideSettingsButton(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag("settings_category_${item.name}")
                                .settingsFocusItem(item.displayName),
                        label = item.sideLabel,
                        icon = item.sideIcon,
                        selected = item == activeCategory,
                        onClick = { onSelect(item) },
                    )
                }
            }
        }
    }
}

/** Side 左上真实返回按钮；本阶段返回当前 Native route，不提供虚假的全局侧栏覆盖。 */
@Composable
internal fun SideSettingsHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier.padding(start = 16.dp, top = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(TvIcons.Back, null, Modifier.size(14.dp))
        SideSettingsButton(
            label = "设置",
            icon = TvIcons.Settings,
            onClick = onBack,
            modifier = Modifier.testTag("settings_side_back"),
            isCategory = false,
        )
    }
}

@Composable
private fun SideSettingsButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    isCategory: Boolean = true,
) {
    Surface(
        modifier =
            modifier
                .semantics {
                    if (isCategory) this.selected = selected
                    role = if (isCategory) Role.Tab else Role.Button
                }.touchClickable(onClick),
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(BiliWaveDesign.RowRadius)),
        scale = BiliControlDefaults.focusScale(),
        colors = BiliControlDefaults.colors(),
    ) {
        Row(
            modifier = Modifier.height(34.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(icon, null, Modifier.size(18.dp))
            Text(
                label,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val SettingsMenuNavItem.sideLabel: String
    get() = displayName

private val SettingsMenuNavItem.sideIcon: ImageVector
    get() =
        when (this) {
            SettingsMenuNavItem.UI -> appearanceIcon
            SettingsMenuNavItem.AudioVideo -> TvIcons.Play
            SettingsMenuNavItem.Continuous -> TvIcons.PlayNext
            SettingsMenuNavItem.Danmaku -> TvIcons.Danmaku
            SettingsMenuNavItem.Subtitle -> TvIcons.Subtitle
            SettingsMenuNavItem.Other -> diagnosticsIcon
            SettingsMenuNavItem.Storage -> storageIcon
            SettingsMenuNavItem.Info -> displayIcon
            SettingsMenuNavItem.About -> TvIcons.Info
        }

private val appearanceIcon by lazy {
    settingsOutline("SettingsAppearance") {
        moveTo(5f, 4f)
        horizontalLineTo(19f)
        curveTo(20.66f, 4f, 22f, 5.34f, 22f, 7f)
        verticalLineTo(17f)
        curveTo(22f, 18.66f, 20.66f, 20f, 19f, 20f)
        horizontalLineTo(5f)
        curveTo(3.34f, 20f, 2f, 18.66f, 2f, 17f)
        verticalLineTo(7f)
        curveTo(2f, 5.34f, 3.34f, 4f, 5f, 4f)
        close()
        moveTo(2f, 9f)
        horizontalLineTo(22f)
        moveTo(8f, 9f)
        verticalLineTo(20f)
    }
}
private val diagnosticsIcon by lazy {
    settingsOutline("SettingsDiagnostics") {
        moveTo(2f, 12f)
        horizontalLineTo(6.5f)
        lineTo(10f, 3.5f)
        lineTo(14f, 20.5f)
        lineTo(17.5f, 12f)
        horizontalLineTo(22f)
    }
}
private val storageIcon by lazy {
    settingsOutline("SettingsStorage") {
        moveTo(20f, 6f)
        curveTo(20f, 8f, 4f, 8f, 4f, 6f)
        curveTo(4f, 2f, 20f, 2f, 20f, 6f)
        close()
        moveTo(4f, 6f)
        lineTo(4f, 18f)
        curveTo(4f, 22f, 20f, 22f, 20f, 18f)
        lineTo(20f, 6f)
        moveTo(4f, 12f)
        curveTo(4f, 16f, 20f, 16f, 20f, 12f)
    }
}
private val displayIcon by lazy {
    settingsOutline("SettingsDisplay") {
        moveTo(5f, 4f)
        lineTo(19f, 4f)
        curveTo(20f, 4f, 21f, 5f, 21f, 6f)
        lineTo(21f, 16f)
        curveTo(21f, 17f, 20f, 18f, 19f, 18f)
        lineTo(5f, 18f)
        curveTo(4f, 18f, 3f, 17f, 3f, 16f)
        lineTo(3f, 6f)
        curveTo(3f, 5f, 4f, 4f, 5f, 4f)
        close()
        moveTo(12f, 18f)
        lineTo(12f, 21f)
        moveTo(8f, 21f)
        lineTo(16f, 21f)
    }
}

private fun settingsOutline(
    name: String,
    block: PathBuilder.() -> Unit,
): ImageVector =
    ImageVector
        .Builder(name, 24.dp, 24.dp, 24f, 24f)
        .apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
                pathBuilder = block,
            )
        }.build()
