package dev.frost819.newbv.app.ui.screen.user

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.viewmodel.user.UserSpaceUiState
import dev.frost819.newbv.biliapi.entity.user.SpaceCategory
import dev.frost819.newbv.biliapi.entity.user.SpaceCollection
import dev.frost819.newbv.biliapi.entity.user.SpaceCollectionKind
import dev.frost819.newbv.biliapi.entity.user.SpaceVideo
import dev.frost819.newbv.biliapi.entity.user.SpaceVideoOrder
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** C159 作者页面的实际几何、真实字段、分类排序、合集与空错误状态。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class UserSpaceContentTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun referenceHeaderGeometryAndRealDateRemainVisibleAfterInitialCategoryFocus() {
        var themedDensity = 0f
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                val actualDensity = LocalDensity.current.density
                SideEffect { themedDensity = actualDensity }
                AuthorTestFixture(authorTestState())
            }
        }
        waitForFocus("user_space_category_0")
        rule.onNodeWithTag("user_space_name").assertIsDisplayed()
        rule.onNodeWithText("LV.4").assertIsDisplayed()
        rule.onNodeWithText("大会员").assertIsDisplayed()
        rule.onNodeWithText("2,957").assertIsDisplayed()
        rule.onNodeWithText("科技 (32)").assertIsDisplayed()
        rule.onNodeWithText("投稿视频1").assertIsDisplayed()
        rule.onNodeWithText("10月10日").assertIsDisplayed()
        rule.onNodeWithTag("video_creator_avatar", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("video_creator_fallback", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("video_cover_danmaku", useUnmergedTree = true).assertDoesNotExist()
        // Clickable TV cards merge descendants; inspect the actual text nodes, including hidden-row absence.
        val statistics =
            listOf("video_cover_play", "video_cover_duration").map { tag ->
                val layouts = mutableListOf<TextLayoutResult>()
                val node = rule.onNodeWithTag(tag, useUnmergedTree = true)
                node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertThat(layouts.single().lineCount).isEqualTo(1)
                assertThat(layouts.single().hasVisualOverflow).isFalse()
                node.fetchSemanticsNode().boundsInRoot
            }
        val screen = rule.onNodeWithTag("user_space_screen").fetchSemanticsNode().boundsInRoot
        val header = rule.onNodeWithTag("user_space_header").fetchSemanticsNode().boundsInRoot
        val avatar = rule.onNodeWithTag("user_space_avatar").fetchSemanticsNode().boundsInRoot
        val banner = rule.onNodeWithTag("user_space_banner").fetchSemanticsNode()
        val cover = rule.onNodeWithTag("video_cover_1").fetchSemanticsNode().boundsInRoot
        statistics.forEach { bounds ->
            assertThat(bounds.left).isAtLeast(cover.left)
            assertThat(bounds.right).isAtMost(cover.right)
            assertThat(bounds.top).isAtLeast(cover.top)
            assertThat(bounds.bottom).isAtMost(cover.bottom)
        }
        assertThat(statistics[1].left).isGreaterThan(statistics[0].right)
        // BVTheme owns layout density; ComposeTestRule.density describes the host device instead.
        val density = themedDensity
        assertThat(density).isEqualTo(2f)
        assertThat((avatar.left - screen.left) / density).isWithin(1f).of(40f)
        assertThat((avatar.top - screen.top) / density).isWithin(1f).of(114f)
        assertThat(avatar.width / density).isWithin(1f).of(120f)
        assertThat(header.height / density).isWithin(1f).of(298f)
        assertThat((cover.top - screen.top) / density).isWithin(1f).of(318f)
        assertThat(banner.boundsInRoot.left).isWithin(density).of(screen.left)
        assertThat(banner.boundsInRoot.width).isWithin(density).of(screen.width)
        assertThat(banner.boundsInRoot.height / density).isWithin(1f).of(140f)
        assertThat(banner.config[UserSpaceBannerSource]).isEqualTo("https://example.invalid/author-banner.jpg")
    }

    @Test
    fun focusedHeaderControlsCenterTheirActualContentAndKeepPaddingWithoutClipping() {
        var themedDensity = 0f
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                val actualDensity = LocalDensity.current.density
                SideEffect { themedDensity = actualDensity }
                AuthorTestFixture(authorTestState().copy(following = 12_345_678))
            }
        }
        waitForFocus("user_space_category_0")
        assertThat(themedDensity).isEqualTo(2f)
        assertActionContentPadding("user_space_category_0", "user_space_category_0_label", 14f, 8f, themedDensity)
        val categoryViewport = rule.onNodeWithTag("user_space_categories").fetchSemanticsNode().boundsInRoot
        val focusedCategory = rule.onNodeWithTag("user_space_category_0").fetchSemanticsNode().boundsInRoot
        assertThat(focusedCategory.left).isAtLeast(categoryViewport.left)
        assertThat(focusedCategory.top).isAtLeast(categoryViewport.top)
        assertThat(focusedCategory.right).isAtMost(categoryViewport.right)
        assertThat(focusedCategory.bottom).isAtMost(categoryViewport.bottom)

        activate("user_space_following", click = false)
        assertActionContentPadding("user_space_following", "user_space_following_content", 10f, 8f, themedDensity)
        val number = mutableListOf<TextLayoutResult>()
        rule
            .onNodeWithText("1234.5万", useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(number) }
        assertThat(number.single().lineCount).isEqualTo(1)
        assertThat(number.single().hasVisualOverflow).isFalse()

        activate("user_space_collections", click = false)
        assertActionContentPadding("user_space_collections", "user_space_collections_content", 8f, 8f, themedDensity)
        val label = mutableListOf<TextLayoutResult>()
        rule
            .onNodeWithTag("user_space_collections_label", useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(label) }
        val labelLayout = label.single()
        assertThat(labelLayout.lineCount).isEqualTo(1)
        assertWithMessage(
            "collections label: didOverflowWidth=%s, didOverflowHeight=%s, size=%s, " +
                "paragraphWidth=%s, paragraphHeight=%s, constraints=%s, fontScale=%s, lineHeight=%s, fontSize=%s",
            labelLayout.didOverflowWidth,
            labelLayout.didOverflowHeight,
            labelLayout.size,
            labelLayout.multiParagraph.width,
            labelLayout.multiParagraph.height,
            labelLayout.layoutInput.constraints,
            labelLayout.layoutInput.density.fontScale,
            labelLayout.layoutInput.style.lineHeight,
            labelLayout.layoutInput.style.fontSize,
        ).that(labelLayout.hasVisualOverflow).isFalse()

        activate("user_space_sort", click = false)
        assertActionContentPadding("user_space_sort", "user_space_sort_icon", 9f, 9f, themedDensity)
    }

    @Test
    fun realCategoriesAndSortControlChangeTheVideoSourceAndRestoreTheirFocus() {
        var selectedTid = -1
        var selectedOrder: SpaceVideoOrder? = null
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                var state by remember { mutableStateOf(authorTestState()) }
                AuthorTestFixture(
                    state,
                    onSelectCategory = {
                        selectedTid = it
                        state =
                            state.copy(selectedTid = it, videos = listOf(authorTestVideo(7)))
                    },
                    onSelectOrder = {
                        selectedOrder = it
                        state = state.copy(order = it)
                    },
                )
            }
        }
        activate("user_space_category_188")
        rule.onNodeWithText("投稿视频7").assertIsDisplayed()
        rule.onNodeWithTag("user_space_category_188").assertIsSelected()
        rule.runOnIdle { assertThat(selectedTid).isEqualTo(188) }
        activate("user_space_sort")
        rule.onNodeWithTag("user_space_sort_dialog").assertIsDisplayed()
        assertActionContentPadding("user_space_order_PubDate", "user_space_order_PubDate_label", 14f, 14f, 2f)
        activate("user_space_order_Click")
        waitForFocus("user_space_sort")
        rule.onNodeWithTag("user_space_sort_dialog").assertDoesNotExist()
        rule.runOnIdle { assertThat(selectedOrder).isEqualTo(SpaceVideoOrder.Click) }
        activate("user_space_sort")
        waitForFocus("user_space_order_Click")
        pressBack()
        waitForFocus("user_space_sort")
    }

    @Test
    fun selectingRealCollectionShowsItsMembersAndBackReturnsToSelectedCategory() {
        var collectionLoads = 0
        var selected: SpaceCollection? = null
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                var state by remember {
                    mutableStateOf(
                        authorTestState().copy(selectedTid = 188, collections = listOf(authorTestCollection())),
                    )
                }
                AuthorTestFixture(
                    state,
                    onLoadCollections = { collectionLoads++ },
                    onSelectCollection = {
                        selected = it
                        state =
                            state.copy(selectedCollection = it, videos = listOf(authorTestVideo(88)))
                    },
                    onShowAllVideos = {
                        state =
                            state.copy(selectedCollection = null, videos = listOf(authorTestVideo(1)))
                    },
                )
            }
        }
        activate("user_space_collections")
        rule.onNodeWithTag("user_space_collections_dialog").assertIsDisplayed()
        assertActionContentPadding(
            "user_space_collection_Season:9",
            "user_space_collection_Season:9_content",
            8f,
            8f,
            2f,
        )
        activate("user_space_collection_Season:9")
        waitForFocus("user_space_collection_exit")
        rule.onNodeWithText("投稿视频88").assertIsDisplayed()
        rule.onNodeWithTag("user_space_sort").assertDoesNotExist()
        rule.runOnIdle {
            assertThat(collectionLoads).isEqualTo(1)
            assertThat(selected?.id).isEqualTo(9L)
        }
        pressBack()
        waitForFocus("user_space_category_188")
        rule.onNodeWithText("投稿视频1").assertIsDisplayed()
        rule.onNodeWithTag("user_space_category_188").assertIsSelected()
    }

    @Test
    fun returningFromCollectionRecomposesAndFocusesTheFarEndSelectedCategory() {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                var state by remember {
                    mutableStateOf(
                        authorTestState().copy(
                            categories = (1..20).map { SpaceCategory(1000 + it, "真实分类$it", it) },
                            collections = listOf(authorTestCollection()),
                        ),
                    )
                }
                AuthorTestFixture(
                    state,
                    onSelectCategory = { state = state.copy(selectedTid = it) },
                    onSelectCollection = { state = state.copy(selectedCollection = it) },
                    onShowAllVideos = { state = state.copy(selectedCollection = null) },
                )
            }
        }
        rule.onNodeWithTag("user_space_categories").performScrollToIndex(20)
        activate("user_space_category_1020")
        waitForFocus("user_space_category_1020")
        activate("user_space_collections")
        activate("user_space_collection_Season:9")
        waitForFocus("user_space_collection_exit")
        pressBack()
        waitForFocus("user_space_category_1020")
        rule.onNodeWithTag("user_space_category_1020").assertIsSelected()
    }

    @Test
    fun bvOnlyVideosKeepUniqueKeysAndOpenTheirRealBvid() {
        var opened: String? = null
        val first = authorTestVideo(0).copy(bvid = "BValpha", title = "仅 BV 投稿一")
        val second = first.copy(bvid = "BVbeta", title = "仅 BV 投稿二")
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                AuthorTestFixture(
                    authorTestState().copy(videos = listOf(first, first, second, first.copy(bvid = ""))),
                    onVideoClick = { opened = it.bvid },
                )
            }
        }
        waitForFocus("user_space_category_0")
        rule.onNodeWithTag("user_space_video_bv_BValpha").assertIsDisplayed()
        rule.onNodeWithTag("user_space_video_bv_BVbeta").assertIsDisplayed()
        rule.onAllNodesWithTag("video_cover_0").assertCountEquals(2)
        rule
            .onAllNodesWithTag("video_cover_0")[0]
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(opened).isEqualTo("BValpha") }
    }

    @Test
    fun unknownProfileStatsAndEmptyVideosDoNotInventAccountData() {
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                AuthorTestFixture(UserSpaceUiState(mid = 32, name = "无统计作者", hasMore = false))
            }
        }
        rule.onNodeWithText("暂无投稿视频").assertIsDisplayed()
        rule.onNodeWithText("关注数").assertDoesNotExist()
        rule.onNodeWithText("粉丝数").assertDoesNotExist()
        rule.onNodeWithText("大会员").assertDoesNotExist()
        rule.onNodeWithTag("user_space_banner").assertDoesNotExist()
        waitForFocus("user_space_category_0")
    }

    @Test
    fun lightSystemThemeKeepsAuthorCardsAndDialogTextReadableOnDarkMaterial() {
        rule.setContent { BVTheme(themeMode = ThemeMode.Light) { AuthorTestFixture(authorTestState()) } }
        waitForFocus("user_space_category_0")
        val title = mutableListOf<TextLayoutResult>()
        val date = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("投稿视频1").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(title) }
        rule
            .onNodeWithTag(
                "video_creator_date",
            ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(date) }
        assertThat(
            title
                .single()
                .layoutInput.style.color
                .luminance(),
        ).isGreaterThan(0.8f)
        assertThat(
            date
                .single()
                .layoutInput.style.color
                .luminance(),
        ).isGreaterThan(0.8f)
        assertThat(
            date
                .single()
                .layoutInput.style.color.alpha,
        ).isAtLeast(0.45f)
        activate("user_space_sort")
        val dialogTitle = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("视频排序").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(dialogTitle) }
        assertThat(
            dialogTitle
                .single()
                .layoutInput.style.color
                .luminance(),
        ).isGreaterThan(0.8f)
    }

    @Test
    fun profileAndVideoErrorsExposeIndependentRealRetryCallbacks() {
        var profiles = 0
        var videos = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                AuthorTestFixture(
                    authorTestState().copy(videos = emptyList(), profileError = true, error = true),
                    onRetryProfile = { profiles++ },
                    onLoadMore = { videos++ },
                )
            }
        }
        activate("user_space_profile_retry")
        activate("user_space_video_retry")
        rule.runOnIdle {
            assertThat(profiles).isEqualTo(1)
            assertThat(videos).isEqualTo(1)
        }
    }

    @Test
    fun collectionFailureRetriesAndEmptyDirectoryCanCloseWithRemote() {
        var retries = 0
        var closes = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark, density = 2f) {
                var state by remember { mutableStateOf(authorTestState().copy(collectionsError = true)) }
                UserSpaceCollectionsDialog(
                    state,
                    onDismiss = { closes++ },
                    onLoadMore = {},
                    onRetry = {
                        retries++
                        state = state.copy(collectionsError = false, collectionsHasMore = false)
                    },
                    onSelect = {},
                )
            }
        }
        rule.onNodeWithText("合集加载失败").assertIsDisplayed()
        waitForFocus("user_space_collections_retry")
        activate("user_space_collections_retry")
        rule.onNodeWithText("这位 UP 主还没有合集或系列").assertIsDisplayed()
        waitForFocus("user_space_collections_close")
        assertActionContentPadding("user_space_collections_close", "user_space_collections_close_icon", 10f, 10f, 2f)
        activate("user_space_collections_close")
        rule.runOnIdle {
            assertThat(retries).isEqualTo(1)
            assertThat(closes).isEqualTo(1)
        }
    }

    @Test
    fun pagedVideosLoadNearEndOnceAndMenuStillRefreshes() {
        var loads = 0
        var refreshes = 0
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                var state by remember {
                    mutableStateOf(authorTestState().copy(videos = (1L..24L).map(::authorTestVideo), hasMore = true))
                }
                AuthorTestFixture(
                    state,
                    onLoadMore = {
                        loads++
                        state = state.copy(loading = true)
                    },
                    onRefresh = { refreshes++ },
                )
            }
        }
        rule.runOnIdle { assertThat(loads).isEqualTo(0) }
        rule.onNodeWithTag("user_space_grid").performScrollToIndex(22)
        rule.waitUntil(5_000) { loads == 1 }
        activate("video_cover_23", click = false)
        rule.onNodeWithTag("video_cover_23").performKeyInput { pressKey(Key.Menu) }
        rule.runOnIdle {
            assertThat(loads).isEqualTo(1)
            assertThat(refreshes).isEqualTo(1)
        }
    }

    private fun activate(
        tag: String,
        click: Boolean = true,
    ) {
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        if (click) rule.onNodeWithTag(tag).performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun assertActionContentPadding(
        controlTag: String,
        contentTag: String,
        horizontalDp: Float,
        verticalDp: Float,
        themedDensity: Float,
    ) {
        val control =
            rule
                .onNodeWithTag(controlTag)
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        val contentNode =
            rule
                .onNodeWithTag(
                    contentTag,
                    useUnmergedTree = true,
                ).assertIsDisplayed()
                .fetchSemanticsNode()
        val content = contentNode.boundsInRoot
        assertThat((content.center.x - control.center.x) / themedDensity).isWithin(1f).of(0f)
        assertThat((content.center.y - control.center.y) / themedDensity).isWithin(1f).of(0f)
        // Surface's control semantics sit outside its focus-scale layer, while content sits inside.
        // Measure padding in the wrapping Box's local coordinates so both edges share that layer
        // and the assertion checks the actual layout padding, independent of focus animation.
        val paddingLayout = requireNotNull(contentNode.layoutInfo.parentInfo).coordinates
        val surfaceCoordinates = requireNotNull(paddingLayout.parentLayoutCoordinates)
        // LayoutInfo exposes the inner coordinator; walk this Box's modifiers to include padding.
        var paddingBox = paddingLayout
        while (paddingBox.parentCoordinates !== surfaceCoordinates) {
            paddingBox = requireNotNull(paddingBox.parentCoordinates)
        }
        val localContent = paddingBox.localBoundingBoxOf(contentNode.layoutInfo.coordinates, clipBounds = false)
        assertThat(localContent.left / themedDensity).isAtLeast(horizontalDp - 0.5f)
        assertThat((paddingBox.size.width - localContent.right) / themedDensity).isAtLeast(horizontalDp - 0.5f)
        assertThat(localContent.top / themedDensity).isAtLeast(verticalDp - 0.5f)
        assertThat((paddingBox.size.height - localContent.bottom) / themedDensity).isAtLeast(verticalDp - 0.5f)
    }

    private fun waitForFocus(tag: String) {
        rule.waitUntil(5_000) {
            runCatching {
                rule
                    .onNodeWithTag(
                        tag,
                    ).fetchSemanticsNode()
                    .config[SemanticsProperties.Focused]
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(tag).assertIsFocused().assertIsDisplayed()
    }
}

@Composable
internal fun AuthorTestFixture(
    state: UserSpaceUiState,
    onRefresh: () -> Unit = {},
    onRetryProfile: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSelectOrder: (SpaceVideoOrder) -> Unit = {},
    onSelectCategory: (Int) -> Unit = {},
    onLoadCollections: () -> Unit = {},
    onLoadMoreCollections: () -> Unit = {},
    onSelectCollection: (SpaceCollection) -> Unit = {},
    onShowAllVideos: () -> Unit = {},
    onFollowingClick: () -> Unit = {},
    onVideoClick: (VideoCardData) -> Unit = {},
) {
    UserSpaceContent(
        state,
        rememberFocusSaver(),
        onRefresh,
        onRetryProfile,
        onLoadMore,
        onSelectOrder,
        onSelectCategory,
        onLoadCollections,
        onLoadMoreCollections,
        onSelectCollection,
        onShowAllVideos,
        onFollowingClick,
        onVideoClick,
        onVideoDetail = {},
        onAddWatchLater = {},
    )
}

internal fun authorTestState(): UserSpaceUiState =
    UserSpaceUiState(
        mid = 32,
        name = "Sipeed矽速科技",
        topPhoto = "https://example.invalid/author-banner.jpg",
        sign = "wiki.sipeed.com\n官方开源资料入口",
        level = 4,
        vipLabel = "年度大会员",
        following = 13,
        follower = 2957,
        categories = listOf(SpaceCategory(188, "科技", 32)),
        videos = listOf(authorTestVideo(1)),
        hasMore = false,
    )

internal fun authorTestVideo(aid: Long): SpaceVideo =
    SpaceVideo(
        aid,
        "BV$aid",
        "投稿视频$aid",
        "",
        "Sipeed矽速科技",
        26,
        2108,
        12,
        "10月10日",
    )

internal fun authorTestCollection(): SpaceCollection =
    SpaceCollection(32, 9, SpaceCollectionKind.Season, "开源硬件资料", "", 12)
