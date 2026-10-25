package dev.frost819.newbv.app.ui.component

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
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
            TvIcons.Movies,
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
            TvIcons.Repeat,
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
    fun `account and creator entries share the personal icon`() {
        assertThat(TvIcons.Account).isSameInstanceAs(TvIcons.Personal)
        assertThat(TvIcons.Up).isSameInstanceAs(TvIcons.Personal)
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
