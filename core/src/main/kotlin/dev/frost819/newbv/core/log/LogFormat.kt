package dev.frost819.newbv.core.log

/**
 * 日志格式定义。
 *
 * 统一 BiliWave 崩溃日志和手动日志的文件头格式。
 */
object LogFormat {
    /**
     * 日志文件头部格式。
     *
     * @param appVersion 应用版本名
     * @param appVersionCode 应用版本号
     * @param androidVersion Android 版本
     * @param androidSdk Android SDK 版本
     * @param device 设备型号
     * @param model 设备型号
     * @param manufacturer 制造商
     */
    fun header(
        appVersion: String,
        appVersionCode: Int,
        androidVersion: String,
        androidSdk: Int,
        device: String,
        model: String,
        manufacturer: String,
    ): String =
        buildString {
            appendLine("======== BiliWave Log ========")
            appendLine("App Version: $appVersion ($appVersionCode)")
            appendLine("Android Version: $androidVersion ($androidSdk)")
            appendLine("Device: $device")
            appendLine("Model: $model")
            appendLine("Manufacturer: $manufacturer")
            appendLine("================================")
        }

    /**
     * 崩溃日志头部。
     */
    fun crashHeader(
        appVersion: String,
        appVersionCode: Int,
        androidVersion: String,
        androidSdk: Int,
        device: String,
        model: String,
        manufacturer: String,
    ): String =
        buildString {
            appendLine("======== BiliWave Crash ========")
            appendLine("App Version: $appVersion ($appVersionCode)")
            appendLine("Android Version: $androidVersion ($androidSdk)")
            appendLine("Device: $device")
            appendLine("Model: $model")
            appendLine("Manufacturer: $manufacturer")
            appendLine("================================")
        }

    /** 异常消息、线程名和文件路径可能含有用户输入或完整 URL。 */
    internal fun exceptionSummary(error: Throwable): String =
        buildString {
            generateSequence(error) { it.cause }.take(4).forEachIndexed { index, cause ->
                if (index > 0) append("Caused by: ")
                appendLine(cause.javaClass.name)
                cause.stackTrace.take(64).forEach { frame ->
                    appendLine("    at ${frame.className}.${frame.methodName}:${frame.lineNumber}")
                }
            }
        }.trimEnd()
}
