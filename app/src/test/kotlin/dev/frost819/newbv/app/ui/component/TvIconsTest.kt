package dev.frost819.newbv.app.ui.component

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.player.PlayerControlIcons
import dev.frost819.newbv.app.ui.component.player.menu.LivePlayerMenuNavItem
import dev.frost819.newbv.app.ui.screen.main.MainSection
import dev.frost819.newbv.app.ui.screen.main.icon
import dev.frost819.newbv.app.viewmodel.player.VideoPlayerMenuNavItem
import org.junit.jupiter.api.Test

/** 验证共享电视图标保持一致尺寸、细线绘制与完整路径。 */
class TvIconsTest {
    private val icons =
        listOf(
            TvIcons.Recommend,
            TvIcons.Discover,
            TvIcons.Live,
            TvIcons.Popular,
            TvIcons.Dynamics,
            TvIcons.Cinema,
            TvIcons.FindMovies,
            TvIcons.FollowingBangumi,
            TvIcons.FollowingCinema,
            TvIcons.Courses,
            TvIcons.Anime,
            TvIcons.Personal,
            TvIcons.Search,
            TvIcons.Settings,
            TvIcons.Play,
            TvIcons.Pause,
            TvIcons.Like,
            TvIcons.Coin,
            TvIcons.Favorite,
            TvIcons.WatchLater,
            TvIcons.Comments,
            TvIcons.Back,
            TvIcons.Clear,
            TvIcons.Delete,
            TvIcons.History,
            TvIcons.Keyboard,
            TvIcons.SpaceBar,
            TvIcons.Phone,
            TvIcons.Heart,
            TvIcons.Subscriptions,
            TvIcons.ChevronRight,
            TvIcons.ChevronUp,
            TvIcons.ChevronDown,
            TvIcons.Close,
            TvIcons.Trash,
            TvIcons.More,
            TvIcons.Info,
            TvIcons.Calendar,
            TvIcons.RepeatOne,
            TvIcons.PlayNext,
            TvIcons.PlayCount,
            TvIcons.Watching,
            TvIcons.Up,
            TvIcons.Tag,
            TvIcons.Lock,
            TvIcons.Interaction,
            TvIcons.Subtitle,
            TvIcons.DanmakuOff,
            PlayerControlIcons.Speed,
            PlayerControlIcons.Quality,
            PlayerControlIcons.Audio,
            PlayerControlIcons.Debug,
            PlayerControlIcons.Line,
            TvIcons.Danmaku,
        )

    @Test
    fun `icons share a television sized square viewport`() {
        icons.forEach { icon ->
            assertThat(icon.defaultWidth).isEqualTo(24.dp)
            assertThat(icon.defaultHeight).isEqualTo(24.dp)
            assertThat(icon.viewportWidth).isEqualTo(24f)
            assertThat(icon.viewportHeight).isEqualTo(24f)
        }
    }

    @Test
    fun `icons use visible rounded outlines without solid fills`() {
        icons.forEach { icon ->
            assertThat(icon.root.size).isGreaterThan(0)
            icon.root.forEach { node ->
                val path = node as VectorPath
                assertThat(path.pathData).isNotEmpty()
                assertThat(path.fill).isNull()
                assertThat(path.stroke).isNotNull()
                assertThat(path.strokeLineWidth).isEqualTo(1.7f)
                assertThat(path.strokeLineCap).isEqualTo(StrokeCap.Round)
                assertThat(path.strokeLineJoin).isEqualTo(StrokeJoin.Round)
            }
        }
    }

    @Test
    fun `avatar placeholders and creator actions have different roles`() {
        assertThat(TvIcons.Account).isSameInstanceAs(TvIcons.Personal)
        assertThat(TvIcons.Up).isNotSameInstanceAs(TvIcons.Personal)
    }

    @Test
    fun `navigation destinations have distinct silhouettes`() {
        val shapes = MainSection.entries.map { (it.icon.root[0] as VectorPath).pathData }
        assertThat(shapes).containsNoDuplicates()
        assertThat(MainSection.Anime.icon).isSameInstanceAs(TvIcons.Anime)
        assertThat(MainSection.Live.icon).isNotSameInstanceAs(TvIcons.PlayCount)
    }

    @Test
    fun `settings shortcuts and menus share category icons`() {
        assertThat(VideoPlayerMenuNavItem.Danmaku.icon).isSameInstanceAs(TvIcons.Danmaku)
        assertThat(LivePlayerMenuNavItem.Danmaku.icon).isSameInstanceAs(TvIcons.Danmaku)
        assertThat(VideoPlayerMenuNavItem.Picture.icon).isSameInstanceAs(PlayerControlIcons.Quality)
        assertThat(LivePlayerMenuNavItem.Picture.icon).isSameInstanceAs(PlayerControlIcons.Quality)
        assertThat(LivePlayerMenuNavItem.Line.icon).isSameInstanceAs(PlayerControlIcons.Line)
        assertThat(VideoPlayerMenuNavItem.ClosedCaption.icon).isSameInstanceAs(TvIcons.Subtitle)
    }

    @Test
    fun `active interaction icons have real filled paths with matching viewports`() {
        listOf(
            TvIcons.Like to TvIcons.LikeFilled,
            TvIcons.Coin to TvIcons.CoinFilled,
            TvIcons.Favorite to TvIcons.FavoriteFilled,
        ).forEach { (outline, filled) ->
            assertThat(filled.defaultWidth).isEqualTo(outline.defaultWidth)
            assertThat(filled.defaultHeight).isEqualTo(outline.defaultHeight)
            filled.root.forEach { node ->
                val path = node as VectorPath
                assertThat(path.fill).isNotNull()
                assertThat(path.stroke).isNull()
                assertThat(path.pathData).isNotEmpty()
            }
            assertThat((outline.root[0] as VectorPath).fill).isNull()
        }
    }
}
