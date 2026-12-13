package dev.frost819.newbv.core.log

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局崩溃处理器。
 *
 * 通过 [Thread.setDefaultUncaughtExceptionHandler] 捕获未处理异常，
 * 将崩溃日志（仅含设备信息、异常类型和调用栈）写入文件，
 * 然后转发给原始 handler 执行默认行为（如退出）。
 *
 * 日志目录：`filesDir/crash_logs`
 *
 * @param context 应用 Context（用于获取文件目录和包信息）。
 * @param maxLogCount 崩溃日志最大保留数量，超出删除最旧的。
 */
class CrashHandler(
    private val context: Context,
    private val maxLogCount: Int = 10,
) {
    private val logger = Loggers.get("CrashHandler")

    companion object {
        const val LOG_DIR = "crash_logs"
        const val CRASH_LOG_PREFIX = "logs_crash_v2"
        const val MANUAL_LOG_PREFIX = "logs_manual_v2"
    }

    private var originalHandler: Thread.UncaughtExceptionHandler? = null

    /**
     * 崩溃上传器。
     *
     * 由 app 层通过 Hilt DI 注入后设置。
     * 为 null 表示上传功能不可用（token 未配置或未启用）。
     */
    var crashUploader: CrashUploader? = null

    fun install() {
        originalHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
            handleCrash(exception)
            originalHandler?.uncaughtException(thread, exception)
        }

        cleanupOldLogFiles()
    }

    /**
     * 卸载崩溃处理器，恢复原始 handler。
     */
    fun uninstall() {
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)
    }

    /** 仅保存结构化字段。旧版日志可能包含原始 logcat，不能加入可分享列表。 */
    fun createManualLog(): File? =
        runCatching { saveLog(collectDeviceInfo()) }
            .onFailure { logger.error(it) { "Failed to create manual log" } }
            .getOrNull()

    /**
     * 列出所有崩溃日志文件。
     */
    fun listCrashLogs(): List<File> =
        File(context.filesDir, LOG_DIR)
            .listFiles { it.isFile && it.name.startsWith("${CRASH_LOG_PREFIX}_") && it.extension == "log" }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    /**
     * 列出所有手动日志文件。
     */
    fun listManualLogs(): List<File> =
        File(context.filesDir, LOG_DIR)
            .listFiles { it.isFile && it.name.startsWith("${MANUAL_LOG_PREFIX}_") && it.extension == "log" }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    /**
     * 刷新日志文件列表并清理超出 [maxLogCount] 的旧文件。
     */
    fun cleanupOldLogFiles() {
        val crashFiles = listCrashLogs()
        if (crashFiles.size > maxLogCount) {
            crashFiles.takeLast(crashFiles.size - maxLogCount).forEach { it.delete() }
        }
        val manualFiles = listManualLogs()
        if (manualFiles.size > maxLogCount) {
            manualFiles.takeLast(manualFiles.size - maxLogCount).forEach { it.delete() }
        }
    }

    internal fun handleCrash(exception: Throwable) {
        runCatching {
            val info = collectDeviceInfo()
            saveLog(info, exception)
            crashUploader?.uploadCrash(info, exception)
        }.onFailure { error ->
            logger.error(error) { "Failed to write crash log" }
        }
    }

    private fun saveLog(
        info: DeviceInfo,
        exception: Throwable? = null,
    ): File {
        val dir = File(context.filesDir, LOG_DIR)
        dir.mkdirs()
        val prefix = if (exception == null) MANUAL_LOG_PREFIX else CRASH_LOG_PREFIX
        val date = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss.SSS", Locale.US).format(Date())
        val file = File(dir, "${prefix}_$date.log")
        val header = if (exception == null) LogFormat::header else LogFormat::crashHeader
        file.writer().use { writer ->
            writer.append(
                header(
                    info.appVersion,
                    info.appVersionCode,
                    info.androidVersion,
                    info.androidSdk,
                    info.device,
                    info.model,
                    info.manufacturer,
                ),
            )
            if (exception != null) writer.appendLine(LogFormat.exceptionSummary(exception))
        }
        return file
    }

    private fun collectDeviceInfo(): DeviceInfo {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        return DeviceInfo(
            appVersion = packageInfo.versionName ?: "unknown",
            appVersionCode = packageInfo.versionCodeCompat().toInt(),
            androidVersion = Build.VERSION.RELEASE ?: "unknown",
            androidSdk = Build.VERSION.SDK_INT,
            device = Build.DEVICE ?: "unknown",
            model = Build.MODEL ?: "unknown",
            manufacturer = Build.MANUFACTURER ?: "unknown",
        )
    }
}

/**
 * 读取应用版本号，兼容 Android 9 以下设备。
 *
 * [PackageInfo.longVersionCode] 是 API 28 新增方法，Android 5.0 等旧系统上调用会抛
 * [NoSuchMethodError]，导致崩溃日志写入中断并留下 0 字节文件。这里按系统版本回退
 * 到已废弃的 [PackageInfo.versionCode]。
 *
 * @param sdkInt 系统 SDK 版本（默认取 [Build.VERSION.SDK_INT]，测试可显式传入）。
 * @return 应用版本号。
 */
@Suppress("DEPRECATION")
@SuppressLint("NewApi") // sdkInt 保证只在 API 28+ 才调用 longVersionCode
internal fun PackageInfo.versionCodeCompat(sdkInt: Int = Build.VERSION.SDK_INT): Long =
    if (sdkInt >= Build.VERSION_CODES.P) {
        longVersionCode
    } else {
        versionCode.toLong()
    }

/**
 * 崩溃日志中的设备与应用信息。
 *
 * @property appVersion 应用版本名。
 * @property appVersionCode 应用版本号。
 * @property androidVersion Android 版本。
 * @property androidSdk Android SDK 版本。
 * @property device 设备代号。
 * @property model 设备型号。
 * @property manufacturer 设备制造商。
 */
data class DeviceInfo(
    val appVersion: String,
    val appVersionCode: Int,
    val androidVersion: String,
    val androidSdk: Int,
    val device: String,
    val model: String,
    val manufacturer: String,
)
