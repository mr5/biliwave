package com.kuaishou.akdanmaku.ui

import android.graphics.Typeface
import com.google.common.truth.Truth.assertThat
import com.kuaishou.akdanmaku.DanmakuConfig
import com.kuaishou.akdanmaku.ecs.system.DanmakuSystem
import com.kuaishou.akdanmaku.render.SimpleRenderer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 验证字形切换使旧测量与 bitmap 失效，而且后续业务配置不能恢复旧缓存版本。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DanmakuPlayerTypefaceTest {
    @Test
    fun sameSystemTypefacesDoNotInvalidateAnyCache() {
        val player = DanmakuPlayer(SimpleRenderer())
        try {
            val original = DanmakuConfig()
            player.updateConfig(original)

            assertThat(player.updateTypefaces(Typeface.DEFAULT, Typeface.DEFAULT_BOLD)).isFalse()
            assertThat(player.getConfig()).isSameInstanceAs(original)
            assertThat(original.allGeneration).isEqualTo(0)
        } finally {
            player.release()
        }
    }

    @Test
    fun changedTypefacesUseANewSnapshotAndPreserveAllPlaybackSettings() {
        val player = DanmakuPlayer(SimpleRenderer())
        try {
            val original =
                DanmakuConfig(
                    bold = false,
                    allowOverlap = true,
                    screenPart = 0.5f,
                    alpha = 0.6f,
                    textSizeScale = 1.25f,
                    rollingSpeedFactor = 1.5f,
                )
            player.updateConfig(original)

            assertThat(player.updateTypefaces(Typeface.SERIF, Typeface.MONOSPACE)).isTrue()
            val updated = requireNotNull(player.getConfig())
            assertThat(updated).isNotSameInstanceAs(original)
            assertThat(original.allGeneration).isEqualTo(0)
            assertThat(updated.measureGeneration).isEqualTo(1)
            assertThat(updated.cacheGeneration).isEqualTo(1)
            assertThat(updated.layoutGeneration).isEqualTo(1)
            assertThat(updated.retainerGeneration).isEqualTo(1)
            assertThat(updated.renderGeneration).isEqualTo(1)
            assertThat(updated.allGeneration).isEqualTo(5)
            assertThat(updated.bold).isFalse()
            assertThat(updated.allowOverlap).isTrue()
            assertThat(updated.screenPart).isEqualTo(original.screenPart)
            assertThat(updated.alpha).isEqualTo(original.alpha)
            assertThat(updated.textSizeScale).isEqualTo(original.textSizeScale)
            assertThat(updated.rollingSpeedFactor).isEqualTo(original.rollingSpeedFactor)

            assertThat(player.updateTypefaces(Typeface.SERIF, Typeface.MONOSPACE)).isFalse()
            assertThat(player.getConfig()).isSameInstanceAs(updated)
            assertThat(updated.allGeneration).isEqualTo(5)
        } finally {
            player.release()
        }
    }

    @Test
    fun laterViewModelCopyKeepsAppliedTypefaceGenerations() {
        val player = DanmakuPlayer(SimpleRenderer())
        try {
            val viewModelConfig = DanmakuConfig(bold = false)
            player.updateConfig(viewModelConfig)
            player.updateTypefaces(Typeface.SERIF, Typeface.MONOSPACE)
            requireNotNull(player.engine.getSystem(DanmakuSystem::class.java)).update(0f)
            val applied = player.engine.context.config

            player.updateConfig(viewModelConfig.copy(alpha = 0.25f, allowOverlap = true))
            val updated = requireNotNull(player.getConfig())
            assertThat(updated.measureGeneration).isAtLeast(applied.measureGeneration)
            assertThat(updated.cacheGeneration).isAtLeast(applied.cacheGeneration)
            assertThat(updated.layoutGeneration).isAtLeast(applied.layoutGeneration)
            assertThat(updated.retainerGeneration).isAtLeast(applied.retainerGeneration)
            assertThat(updated.renderGeneration).isAtLeast(applied.renderGeneration)
            assertThat(updated.allGeneration).isEqualTo(
                updated.measureGeneration + updated.cacheGeneration + updated.layoutGeneration +
                    updated.retainerGeneration + updated.renderGeneration + updated.visibilityGeneration +
                    updated.filterGeneration,
            )
            assertThat(updated.alpha).isEqualTo(0.25f)
            assertThat(updated.allowOverlap).isTrue()
        } finally {
            player.release()
        }
    }

    @Test
    fun resubmittingTheSameOldConfigCannotUpgradeAnOldQueuedSnapshot() {
        val player = DanmakuPlayer(SimpleRenderer())
        try {
            val original = DanmakuConfig(bold = false)
            player.updateConfig(original)
            player.updateTypefaces(Typeface.SERIF, Typeface.MONOSPACE)

            // 与 VM 过滤开关相同：在旧对象上更新过滤版本，再把同一个对象传回来。
            original.updateFilter()
            player.updateConfig(original)
            val updated = requireNotNull(player.getConfig())
            assertThat(updated).isNotSameInstanceAs(original)
            assertThat(updated.filterGeneration).isEqualTo(1)
            assertThat(updated.measureGeneration).isEqualTo(1)
            assertThat(updated.cacheGeneration).isEqualTo(1)
            assertThat(updated.layoutGeneration).isEqualTo(1)
            assertThat(updated.retainerGeneration).isEqualTo(1)
            assertThat(updated.renderGeneration).isEqualTo(1)
            assertThat(original.measureGeneration).isEqualTo(0)
            assertThat(original.cacheGeneration).isEqualTo(0)
            assertThat(original.layoutGeneration).isEqualTo(0)
            assertThat(original.retainerGeneration).isEqualTo(0)
            assertThat(original.renderGeneration).isEqualTo(0)
            assertThat(original.allGeneration).isEqualTo(1)
        } finally {
            player.release()
        }
    }

    @Test
    fun switchingBackToSystemStillInvalidatesThePreviousCustomBitmap() {
        val player = DanmakuPlayer(SimpleRenderer())
        try {
            player.updateConfig(DanmakuConfig())
            player.updateTypefaces(Typeface.SERIF, Typeface.MONOSPACE)
            val custom = requireNotNull(player.getConfig())

            assertThat(player.updateTypefaces(Typeface.DEFAULT, Typeface.DEFAULT_BOLD)).isTrue()
            val system = requireNotNull(player.getConfig())
            assertThat(system.measureGeneration).isGreaterThan(custom.measureGeneration)
            assertThat(system.cacheGeneration).isGreaterThan(custom.cacheGeneration)
            assertThat(system.layoutGeneration).isGreaterThan(custom.layoutGeneration)
            assertThat(system.retainerGeneration).isGreaterThan(custom.retainerGeneration)
            assertThat(system.renderGeneration).isGreaterThan(custom.renderGeneration)
            assertThat(custom.measureGeneration).isEqualTo(1)
        } finally {
            player.release()
        }
    }
}
