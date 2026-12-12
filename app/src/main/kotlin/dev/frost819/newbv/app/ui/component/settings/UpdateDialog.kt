package dev.frost819.newbv.app.ui.component.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.frost819.newbv.BuildConfig
import dev.frost819.newbv.app.network.GithubApi
import dev.frost819.newbv.app.network.entity.versionCode
import dev.frost819.newbv.app.ui.component.design.BiliButton
import dev.frost819.newbv.app.ui.component.design.BiliModalDialog
import dev.frost819.newbv.app.ui.component.design.BiliOutlinedButton
import dev.frost819.newbv.app.update.UpdateCheck
import dev.frost819.newbv.app.update.UpdateRejection
import dev.frost819.newbv.app.update.UpdateVerificationException
import dev.frost819.newbv.app.update.automaticCheckDue
import dev.frost819.newbv.app.update.checkForUpdate
import dev.frost819.newbv.app.update.submitUpdate
import dev.frost819.newbv.app.util.CacheManager
import dev.frost819.newbv.core.theme.BiliWaveDesign
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 只在主界面停留时检查，网络失败不打断浏览，离开页面则取消。 */
@Composable
internal fun HomeUpdatePrompt() {
    if (BuildConfig.DEBUG) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var candidate by remember { mutableStateOf<UpdateCheck?>(null) }
    LaunchedEffect(Unit) {
        delay(3_000)
        if (!automaticCheckDue(Prefs.autoCheckUpdate, Prefs.lastUpdateCheck, System.currentTimeMillis())) {
            return@LaunchedEffect
        }
        val result = runCatching { checkForUpdate() }.getOrNull() ?: return@LaunchedEffect
        if (lifecycle.currentState != Lifecycle.State.RESUMED || !Prefs.autoCheckUpdate) return@LaunchedEffect
        Prefs.lastUpdateCheck = System.currentTimeMillis()
        if (result.hasUpdate) candidate = result
    }
    candidate?.let { UpdateDialog(show = true, onHideDialog = { candidate = null }, initial = it) }
}

/** 同一弹窗负责手动检查、用户确认、下载和系统安装授权。 */
@Composable
internal fun UpdateDialog(
    modifier: Modifier = Modifier,
    show: Boolean,
    onHideDialog: () -> Unit,
    initial: UpdateCheck? = null,
) {
    if (!show) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf(initial) }
    var status by remember { mutableStateOf(UpdateStatus.UpdatingInfo) }
    var rejection by remember { mutableStateOf<UpdateRejection?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val file = remember { File(context.cacheDir, "${CacheManager.OTHER_CACHE_DIR}/update.apk") }
    DisposableEffect(Unit) {
        onDispose { file.delete() }
    }
    LaunchedEffect(status) {
        if (status != UpdateStatus.UpdatingInfo) return@LaunchedEffect
        val check = result ?: runCatching { checkForUpdate() }.getOrNull()
        result = check
        status =
            when {
                check == null -> UpdateStatus.CheckError
                check.hasUpdate -> UpdateStatus.Ready
                else -> UpdateStatus.NoAvailableUpdate
            }
    }

    fun install() {
        val code = result?.asset?.versionCode ?: return
        if (!context.canInstallUpdates()) {
            status = UpdateStatus.InstallPermissionRequired
            return
        }
        status = UpdateStatus.Installing
        scope.launch {
            try {
                withContext(Dispatchers.IO) { context.submitUpdate(file, code) }
                onHideDialog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                rejection = (error as? UpdateVerificationException)?.reason
                status = UpdateStatus.InstallError
            }
        }
    }

    fun download() {
        val asset = result?.asset ?: return
        status = UpdateStatus.Downloading
        progress = 0f
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    file.parentFile?.mkdirs()
                    GithubApi.downloadUpdate(asset, file) { progress = it }
                }
                install()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                file.delete()
                status = UpdateStatus.DownloadError
            }
        }
    }

    fun confirm() {
        when (status) {
            UpdateStatus.CheckError -> status = UpdateStatus.UpdatingInfo
            UpdateStatus.Ready, UpdateStatus.DownloadError, UpdateStatus.InstallError -> download()
            UpdateStatus.InstallPermissionRequired -> {
                if (!file.isFile) {
                    download()
                } else if (context.canInstallUpdates()) {
                    install()
                } else {
                    context.openInstallSettings()
                }
            }
            else -> Unit
        }
    }

    UpdatePanel(modifier, status, result, progress, rejection, onHideDialog, ::confirm)
}

/** 只有读到两份不同的签名时才提示签名不一致。 */
internal fun installErrorMessage(rejection: UpdateRejection?): String =
    when (rejection) {
        UpdateRejection.UnreadableApk -> "无法读取安装包，请重新下载。"
        UpdateRejection.WrongPackage -> "下载的安装包不属于当前应用，已停止安装。"
        UpdateRejection.WrongVersion -> "安装包版本不符或已经安装，请重新检查更新。"
        UpdateRejection.MissingSigners -> "无法读取应用或安装包的签名，已停止安装。请重新下载后重试。"
        UpdateRejection.SignerMismatch -> "安装包与当前应用的签名不一致，已停止安装。请确认下载来源。"
        null -> "系统未能启动安装，请检查安装权限和可用空间后重试。"
    }

private fun Context.canInstallUpdates(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()

private fun Context.openInstallSettings() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri())
    runCatching { startActivity(settings) }.recoverCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
}

@Composable
private fun UpdatePanel(
    modifier: Modifier,
    status: UpdateStatus,
    result: UpdateCheck?,
    progress: Float,
    rejection: UpdateRejection?,
    dismiss: () -> Unit,
    confirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    val release = result?.release
    val title =
        when (status) {
            UpdateStatus.UpdatingInfo -> "正在检查更新"
            UpdateStatus.Ready -> "发现新版本 ${release?.versionLabel}"
            UpdateStatus.Downloading -> "正在下载更新 · ${(progress * 100).toInt()}%"
            UpdateStatus.Installing -> "正在验证安装包"
            UpdateStatus.NoAvailableUpdate -> if (result?.asset == null) "暂无匹配的安装包" else "已是最新版本"
            UpdateStatus.CheckError -> "检查更新失败"
            UpdateStatus.DownloadError -> "下载失败"
            UpdateStatus.InstallError -> "无法安装更新"
            UpdateStatus.InstallPermissionRequired -> "需要安装权限"
        }
    val action =
        when (status) {
            UpdateStatus.Ready -> "下载并安装"
            UpdateStatus.InstallPermissionRequired -> "授权或重试"
            UpdateStatus.CheckError, UpdateStatus.DownloadError, UpdateStatus.InstallError -> "重试"
            else -> null
        }
    BiliModalDialog(onDismissRequest = dismiss, modifier = modifier) {
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        when (status) {
            UpdateStatus.Ready -> {
                val body = release?.body.orEmpty()
                val notes = body.substringBefore("## 全部提交").trim()
                Text(notes.ifEmpty { "安装前请在系统窗口确认更新。" }, maxLines = 7, overflow = TextOverflow.Ellipsis)
                val size = (result?.asset?.size ?: 0) / 1048576.0
                val platform = if (Build.VERSION.SDK_INT < 23) "Android 5 兼容版" else "Android 6+ 主版"
                Text("$platform · ${"%.1f".format(size)} MiB", style = MaterialTheme.typography.bodySmall)
            }
            UpdateStatus.Downloading ->
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            UpdateStatus.InstallPermissionRequired ->
                Text("请允许 BiliWave 安装未知应用，返回后选择重试。")
            UpdateStatus.CheckError -> Text("暂时无法读取 GitHub 发布记录，请检查网络或稍后重试。")
            UpdateStatus.DownloadError -> Text("未能完整下载安装包，请检查网络和可用空间。")
            UpdateStatus.InstallError -> Text(installErrorMessage(rejection))
            UpdateStatus.NoAvailableUpdate -> Text("当前版本 ${BuildConfig.VERSION_NAME} · 最新稳定版 ${release?.versionLabel}")
            else -> Unit
        }
        Row(horizontalArrangement = Arrangement.spacedBy(BiliWaveDesign.ControlGap)) {
            BiliOutlinedButton(onClick = dismiss, modifier = Modifier.focusRequester(cancelFocus)) {
                Text(
                    when (status) {
                        UpdateStatus.Ready -> "稍后再说"
                        UpdateStatus.Downloading -> "取消下载"
                        else -> "关闭"
                    },
                )
            }
            if (action != null) BiliButton(onClick = confirm) { Text(action) }
        }
    }
}

/** 更新弹窗的交互状态。 */
internal enum class UpdateStatus {
    UpdatingInfo,
    Ready,
    Downloading,
    Installing,
    NoAvailableUpdate,
    CheckError,
    DownloadError,
    InstallError,
    InstallPermissionRequired,
}
