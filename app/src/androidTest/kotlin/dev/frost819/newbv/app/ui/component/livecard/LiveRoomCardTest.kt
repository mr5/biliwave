package dev.frost819.newbv.app.ui.component.livecard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.focusSaverItem
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** 直播卡片真实焦点、遥控器点击、信息位置及跨页面恢复，图片为空时也保留完整交互。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LiveRoomCardTest {
    @get:Rule
    val rule = createComposeRule()

    private fun room(id: Long) =
        LiveRoomCardData(
            roomId = id,
            title = "测试直播 $id",
            uname = "主播 $id",
            uid = id + 100,
            cover = "",
            face = "",
            areaV2Name = "策略",
            areaV2ParentName = "游戏",
            onlineString = "1.2万",
            watchedString = "3.5万",
        )

    private fun awaitFocus(id: Long) {
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNodeWithTag(
                        "live_cover_$id",
                    ).fetchSemanticsNode()
                    .config
                    .getOrElse(SemanticsProperties.Focused) { false }
            }.getOrDefault(false)
        }
        rule.onNodeWithTag("live_cover_$id").assertIsFocused()
    }

    private fun showCards(onClick: (Long) -> Unit = {}) {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                val requester = remember { FocusRequester() }
                val window = LocalWindowInfo.current
                LaunchedEffect(Unit) {
                    snapshotFlow { window.isWindowFocused }.first { it }
                    do {
                        withFrameNanos { }
                    } while (!requester.requestFocus())
                }
                Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    LiveRoomCard(Modifier.width(200.dp).focusRequester(requester), room(1), { onClick(1) })
                    LiveRoomCard(Modifier.width(200.dp), room(2), { onClick(2) })
                }
            }
        }
        awaitFocus(1)
    }

    @Test
    fun entryFocusLandsOnTheCoverAndDpadCanOpenTheNextRoom() {
        val opened = mutableListOf<Long>()
        showCards { opened += it }
        rule.onNodeWithTag("live_cover_1").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocus(2)
        rule.onNodeWithTag("live_cover_2").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(opened).containsExactly(2L) }
    }

    @Test
    fun realMetadataUsesTheReferenceCornersAndTwoCompactLinesBelowTheCover() {
        showCards()
        val cover = rule.onNodeWithTag("live_cover_1").fetchSemanticsNode().boundsInRoot
        val badge = rule.onNodeWithTag("live_badge_1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val host = rule.onNodeWithTag("live_host_overlay_1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val online = rule.onNodeWithTag("live_online_1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val title = rule.onNodeWithTag("live_title_1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val creator = rule.onNodeWithTag("live_host_1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertThat(abs(cover.width / cover.height - 1.625f)).isLessThan(0.01f)
        assertThat(badge.center.x).isGreaterThan(cover.center.x)
        assertThat(badge.center.y).isLessThan(cover.center.y)
        assertThat(host.center.x).isLessThan(cover.center.x)
        assertThat(host.center.y).isGreaterThan(cover.center.y)
        assertThat(online.center.x).isGreaterThan(cover.center.x)
        assertThat(online.center.y).isGreaterThan(cover.center.y)
        assertThat(title.top).isAtLeast(cover.bottom - 1f)
        assertThat(creator.top).isAtLeast(title.bottom)
        rule.onNodeWithTag("live_title_1", useUnmergedTree = true).assertTextEquals("测试直播 1")
        rule.onNodeWithTag("live_host_1", useUnmergedTree = true).assertTextEquals("主播 1")
        rule.onNodeWithTag("live_online_1", useUnmergedTree = true).assertTextEquals("1.2万")
        val description =
            rule
                .onNodeWithTag(
                    "live_cover_1",
                ).fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .joinToString()
        assertThat(description).contains("测试直播 1")
        assertThat(description).contains("主播 1")
        assertThat(description).contains("策略")
    }

    @Test
    fun returningAfterRoomOrderChangesRestoresTheSameRoomAndItsClick() {
        val visible = mutableStateOf(true)
        val reversed = mutableStateOf(false)
        var opened: Long? = null
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                val saver = rememberFocusSaver()
                val requester = remember { FocusRequester() }
                val window = LocalWindowInfo.current
                Box {
                    if (visible.value) {
                        saver.RestoreFocus()
                        LaunchedEffect(Unit) {
                            if (saver.savedKeyValue().isEmpty()) {
                                snapshotFlow { window.isWindowFocused }.first { it }
                                do {
                                    withFrameNanos { }
                                } while (!requester.requestFocus())
                            }
                        }
                        Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            (if (reversed.value) listOf(2L, 1L) else listOf(1L, 2L)).forEach { id ->
                                key(id) {
                                    LiveRoomCard(
                                        modifier =
                                            Modifier
                                                .width(200.dp)
                                                .then(
                                                    if (id ==
                                                        1L
                                                    ) {
                                                        Modifier.focusRequester(requester)
                                                    } else {
                                                        Modifier
                                                    },
                                                ).focusSaverItem(saver, "live_follow_$id"),
                                        data = room(id),
                                        onClick = { opened = id },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        awaitFocus(1)
        rule.onNodeWithTag("live_cover_1").performKeyInput { pressKey(Key.DirectionRight) }
        awaitFocus(2)
        rule.runOnIdle {
            visible.value = false
            reversed.value = true
        }
        rule.waitForIdle()
        rule.runOnIdle { visible.value = true }
        awaitFocus(2)
        rule.onNodeWithTag("live_cover_2").assertIsDisplayed().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(opened).isEqualTo(2L) }
    }
}
