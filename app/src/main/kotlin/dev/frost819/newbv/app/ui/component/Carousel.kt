package dev.frost819.newbv.app.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.CarouselDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.frost819.newbv.biliapi.entity.CarouselData
import dev.frost819.newbv.core.focus.focusedBorder
import dev.frost819.newbv.core.theme.LocalReduceMotion
import kotlinx.coroutines.delay

/**
 * PGC 轮播图组件。
 *
 * 自动滚动展示番剧/影视封面，获焦点时暂停自动滚动。
 * D-Pad 左右切换，点击跳转详情页。
 *
 * @param data 轮播图数据列表。
 * @param onClick 点击回调，传入当前轮播项。
 * @param modifier Modifier。
 */
@Composable
fun PgcCarousel(
    data: List<CarouselData.CarouselItem>,
    onClick: (CarouselData.CarouselItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (data.isEmpty()) return
    CarouselContent(
        modifier = modifier,
        data = data,
        onClick = onClick,
    )
}

@Composable
private fun CarouselContent(
    data: List<CarouselData.CarouselItem>,
    onClick: (CarouselData.CarouselItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Carousel(
        itemCount = data.size,
        modifier =
            modifier
                .fillMaxSize()
                .clip(MaterialTheme.shapes.large)
                .focusedBorder(),
        onClick = { itemIndex ->
            onClick(data[itemIndex])
        },
    ) { itemIndex ->
        CarouselCard(data = data[itemIndex], showTitle = data.size == 1)
    }
}

@Composable
private fun CarouselCard(
    data: CarouselData.CarouselItem,
    showTitle: Boolean,
) {
    val caption = showTitle && data.title.isNotBlank()
    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            modifier = Modifier.fillMaxSize(),
            model = data.cover,
            contentDescription = if (caption) null else data.title,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
        )
        if (caption) {
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.8f), 0.6f to Color.Transparent),
                ),
            )
            Text(
                text = data.title,
                modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(0.38f).padding(start = 32.dp),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                lineHeight = 34.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 通用轮播图引擎。
 *
 * 基于 [AnimatedContent] 实现自动滚动 + D-Pad 导航。
 * 自动滚动在获得焦点时暂停。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Carousel(
    itemCount: Int,
    onClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    autoScrollInterval: Long = CarouselDefaults.TimeToDisplayItemMillis,
    contentTransformStartToEnd: ContentTransform =
        fadeIn(tween(1000))
            .togetherWith(fadeOut(tween(1000))),
    contentTransformEndToStart: ContentTransform =
        fadeIn(tween(1000))
            .togetherWith(fadeOut(tween(1000))),
    content: @Composable AnimatedContentScope.(index: Int) -> Unit,
) {
    var hasFocus by remember { mutableStateOf(false) }
    var isMovingBackward by remember { mutableStateOf(false) }
    var position by rememberSaveable { mutableIntStateOf(0) }
    val currentIndex by rememberUpdatedState(position.coerceIn(0, itemCount - 1))
    val reduceMotion = LocalReduceMotion.current

    LaunchedEffect(currentIndex, itemCount, reduceMotion) {
        if (reduceMotion || itemCount < 2) return@LaunchedEffect
        while (true) {
            delay(autoScrollInterval)
            if (hasFocus) continue
            isMovingBackward = false
            position = (currentIndex + 1) % itemCount
        }
    }

    Box(
        modifier =
            modifier
                .onFocusChanged { focusState ->
                    hasFocus = focusState.isFocused
                }.clickable { onClick(currentIndex) }
                .pointerInput(itemCount) {
                    if (itemCount < 2) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { },
                        onDragEnd = { },
                    ) { _, dragAmount ->
                        if (dragAmount > 40f) {
                            isMovingBackward = true
                            position = (currentIndex - 1 + itemCount) % itemCount
                        } else if (dragAmount < -40f) {
                            isMovingBackward = false
                            position = (currentIndex + 1) % itemCount
                        }
                    }
                }.onKeyEvent {
                    when {
                        itemCount < 2 -> false
                        it.type == KeyEventType.KeyUp -> false
                        it.key == Key.DirectionLeft -> {
                            isMovingBackward = true
                            position = (currentIndex - 1 + itemCount) % itemCount
                            true
                        }

                        it.key == Key.DirectionRight -> {
                            isMovingBackward = false
                            position = (currentIndex + 1) % itemCount
                            true
                        }

                        else -> false
                    }
                },
    ) {
        AnimatedContent(
            targetState = currentIndex,
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (isMovingBackward) {
                    contentTransformEndToStart
                } else {
                    contentTransformStartToEnd
                }
            },
            label = "CarouselAnimation",
        ) { activeItemIndex ->
            if (activeItemIndex in 0 until itemCount) content(activeItemIndex)
        }
        if (itemCount > 1) {
            CarouselDefaults.IndicatorRow(
                itemCount = itemCount,
                activeItemIndex = currentIndex,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
            )
        }
    }
}
