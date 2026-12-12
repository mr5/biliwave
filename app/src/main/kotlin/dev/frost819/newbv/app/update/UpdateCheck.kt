package dev.frost819.newbv.app.update

import android.os.Build
import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.app.network.GithubApi
import dev.frost819.newbv.app.network.entity.GithubRelease
import dev.frost819.newbv.app.network.entity.selectUpdateAsset
import dev.frost819.newbv.app.network.entity.versionCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 同一份检查结果供首页提示和手动更新共用。 */
internal data class UpdateCheck(
    val release: GithubRelease,
    val asset: GithubRelease.Asset?,
) {
    val hasUpdate: Boolean get() = (asset?.versionCode ?: 0) > BuildConfig.VERSION_CODE
}

internal fun automaticCheckDue(
    enabled: Boolean,
    lastCheck: Long,
    now: Long,
): Boolean = enabled && (lastCheck <= 0 || now < lastCheck || now - lastCheck >= 86_400_000L)

internal suspend fun checkForUpdate(): UpdateCheck =
    withContext(Dispatchers.IO) {
        val release = GithubApi.getLatestBuild()
        val asset = release.selectUpdateAsset(debug = BuildConfig.DEBUG, android5 = Build.VERSION.SDK_INT < 23)
        UpdateCheck(release, asset)
    }
