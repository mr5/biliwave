package dev.frost819.newbv.app.update

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.app.network.GithubApi
import dev.frost819.newbv.app.network.entity.GithubRelease
import dev.frost819.newbv.app.network.entity.selectUpdateAsset
import dev.frost819.newbv.app.ui.component.settings.UpdateDialog
import dev.frost819.newbv.core.theme.BVTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** 本地构造发布元数据，不依赖公网或真实发布。 */
class UpdateDeviceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun check(version: Int): UpdateCheck {
        val json =
            """
            {
                "assets": [], "assets_url": "", "created_at": "", "draft": false, "html_url": "",
                "id": 1, "name": "BiliWave 1.2.3", "prerelease": false, "tag_name": "v1.2.3",
                "tarball_url": "", "target_commitish": "", "upload_url": "", "url": "", "zipball_url": ""
            }
            """.trimIndent()
        val release = Json.decodeFromString<GithubRelease>(json).copy(body = "更新说明和兼容性修复。".repeat(90))
        val name = "BiliWave_${version}_1.2.3_release-system-fonts.apk"
        val asset = GithubRelease.Asset("", "", 0, 1, name, 10485760, "uploaded", "")
        return UpdateCheck(release, asset)
    }

    @Test
    fun showsReleaseAndLetsUserDismissBeforeDownload() {
        val update = check(BuildConfig.VERSION_CODE + 1)
        var closed = false
        compose.setContent { BVTheme { UpdateDialog(show = true, onHideDialog = { closed = true }, initial = update) } }
        compose.onNodeWithText("下载并安装").assertIsDisplayed()
        compose.onNodeWithText("稍后再说").performClick()
        compose.runOnIdle { assertThat(closed).isTrue() }
    }

    @Test
    fun noDowngradeOrReinstall() {
        assertThat(check(BuildConfig.VERSION_CODE - 1).hasUpdate).isFalse()
        val same = check(BuildConfig.VERSION_CODE)
        compose.setContent { BVTheme { UpdateDialog(show = true, onHideDialog = {}, initial = same) } }
        compose.onNodeWithText("已是最新版本").assertIsDisplayed()
        compose.onNodeWithText("下载并安装").assertDoesNotExist()
    }

    private fun rejection(
        file: File,
        version: Int,
    ): UpdateRejection? {
        val error = runCatching { context.verifyUpdate(file, version) }.exceptionOrNull()
        return (error as? UpdateVerificationException)?.reason
    }

    /** 离线解析缓存里的同签名 APK 应通过证书校验，随后因版本相同被拒绝。 */
    @Test
    fun readsSignersFromCachedApkBeforeRejectingReinstall() {
        val copy = File.createTempFile("own", ".apk", context.cacheDir)
        try {
            assertThat(rejection(copy, BuildConfig.VERSION_CODE + 1)).isEqualTo(UpdateRejection.UnreadableApk)
            File(context.applicationInfo.sourceDir).copyTo(copy, overwrite = true)
            assertThat(rejection(copy, BuildConfig.VERSION_CODE)).isEqualTo(UpdateRejection.WrongVersion)
            assertThat(rejection(copy, BuildConfig.VERSION_CODE + 1)).isEqualTo(UpdateRejection.WrongVersion)
            val testContext = InstrumentationRegistry.getInstrumentation().context
            val testApk = File(testContext.applicationInfo.sourceDir)
            assertThat(rejection(testApk, BuildConfig.VERSION_CODE + 1)).isEqualTo(UpdateRejection.WrongPackage)
        } finally {
            copy.delete()
        }
    }

    /** 显式联网测试 GitHub 的跨域跳转和附件校验，绝不安装测试下载的文件。 */
    @Test
    fun publicReleaseDownload() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicReleaseDownload") == "yes")
        val target = File.createTempFile("release-check", ".apk", context.cacheDir)
        try {
            runBlocking {
                val release = GithubApi.getLatestBuild()
                // 首个兼容版发布前也能在 API 21、22 上单独验证同一下载域名的 TLS。
                val asset = checkNotNull(release.selectUpdateAsset(debug = false, android5 = false))
                GithubApi.downloadUpdate(asset, target) {}
                assertThat(target.length()).isEqualTo(asset.size.toLong())
            }
        } finally {
            target.delete()
        }
    }

    /** 仅显式放入调试签名测试包并传参时，在一次性模拟器上启动系统安装确认。 */
    @Test
    fun installerFixture() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("installerFixture") == "yes")
        val next = BuildConfig.VERSION_CODE + 1
        val bad = File(context.cacheDir, "other-signer.apk")
        val valid = File(context.cacheDir, "next.apk")
        assertThat(bad.isFile).isTrue()
        assertThat(rejection(bad, next)).isEqualTo(UpdateRejection.SignerMismatch)
        compose.setContent { BVTheme { androidx.tv.material3.Text("系统安装确认测试") } }
        compose.waitForIdle()
        runBlocking { context.submitUpdate(valid, next) }
        Thread.sleep(4500)
    }
}
