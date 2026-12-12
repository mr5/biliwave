package dev.frost819.newbv.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** 安装前能明确识别的拒绝原因。没有读到签名和签名不一致需要分别提示。 */
internal enum class UpdateRejection {
    UnreadableApk,
    WrongPackage,
    WrongVersion,
    MissingSigners,
    SignerMismatch,
}

/** 校验失败即中止安装，不向界面传递系统异常中的路径或其他信息。 */
internal class UpdateVerificationException(
    val reason: UpdateRejection,
) : IllegalStateException(reason.name)

/** 核验候选 APK，安装器仍会独立校验签名和安装策略。 */
@Suppress("DEPRECATION")
internal fun Context.verifyUpdate(
    file: File,
    expectedVersion: Int,
) {
    val flags =
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed = packageManager.getPackageInfo(packageName, flags)
    // Android 9、10 等系统解析离线 APK 时仅在带 GET_SIGNATURES 时提取证书。
    // API 28 起仍然只比较 signingInfo 的当前签名者，不接受历史证书替代。
    val archive =
        packageManager.getPackageArchiveInfo(file.absolutePath, flags or PackageManager.GET_SIGNATURES)
            ?: throw UpdateVerificationException(UpdateRejection.UnreadableApk)
    if (archive.packageName != packageName) throw UpdateVerificationException(UpdateRejection.WrongPackage)
    val signers = installed.currentSigners()
    val candidate = archive.currentSigners()
    if (signers.isEmpty() || candidate.isEmpty()) throw UpdateVerificationException(UpdateRejection.MissingSigners)
    if (signers != candidate) throw UpdateVerificationException(UpdateRejection.SignerMismatch)
    if (PackageInfoCompat.getLongVersionCode(archive) != expectedVersion.toLong() ||
        expectedVersion <= PackageInfoCompat.getLongVersionCode(installed)
    ) {
        throw UpdateVerificationException(UpdateRejection.WrongVersion)
    }
}

@Suppress("DEPRECATION")
private fun PackageInfo.currentSigners() =
    if (Build.VERSION.SDK_INT >= 28) {
        signingInfo?.apkContentsSigners.orEmpty().toSet()
    } else {
        signatures.orEmpty().toSet()
    }

/** 使用系统安装会话，Android 5 也不需要暴露文件路径或申请存储权限。 */
internal suspend fun Context.submitUpdate(
    file: File,
    expectedVersion: Int,
) {
    verifyUpdate(file, expectedVersion)
    val installer = packageManager.packageInstaller
    val params =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(file.length())
        }
    val id = installer.createSession(params)
    var committed = false
    try {
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { output ->
                file.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            // PackageInstaller 会填入用户确认 Intent 及结果，回调只能到本应用的非导出接收器。
            val callback = Intent(this, InstallResultReceiver::class.java)
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val target = PendingIntent.getBroadcast(this, id, callback, PendingIntent.FLAG_UPDATE_CURRENT or flags)
            currentCoroutineContext().ensureActive()
            session.commit(target.intentSender)
            committed = true
        }
    } finally {
        if (!committed) installer.abandonSession(id)
    }
}

/** 转交系统的安装确认，取消后可回到应用重新检查。 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    val result = runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    if (result.isSuccess) return
                }
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> return
        }
        Toast.makeText(context, "系统未能安装更新，请在设置中重试", Toast.LENGTH_LONG).show()
    }
}
