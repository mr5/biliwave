package dev.frost819.newbv.core.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 应用内减少运动偏好；根主题提供，嵌套播放器主题继续继承。
 *
 * 仅影响显式消费此值的 UI 转场 / 缩放，不更改系统动画、媒体播放或弹幕速度。
 */
val LocalReduceMotion = staticCompositionLocalOf { false }
