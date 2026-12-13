package dev.frost819.newbv.player

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI

enum class ProvisionResult {
    Accepted,
    Rejected,
    RequestFailed,
}

enum class WidevineServer(
    internal val baseUrl: String,
) {
    GoogleChina("https://www.googleapis.cn"),
    Bilibili("https://bvc-drm.bilivideo.com/googleapis"),
    Google("https://www.googleapis.com"),
}

enum class WidevinePriority(
    val id: String,
    private val first: WidevineServer? = null,
) {
    Auto("auto"),
    GoogleChina("google_cn", WidevineServer.GoogleChina),
    Bilibili("bilibili", WidevineServer.Bilibili),
    Google("google", WidevineServer.Google),
    Custom("custom"),
    ;

    /** 优先项前移，剩余服务保持默认相对顺序。 */
    val order: List<WidevineServer>
        get() {
            if (this == Custom) return emptyList()
            return listOfNotNull(first) + WidevineServer.entries.filterNot { it == first }
        }
}

/** 一个持久化值表示内置选项或完整地址。避免在播放器选项的 toString 中输出自定义地址。 */
data class WidevineConfig(
    private val value: String = WidevinePriority.Auto.id,
) {
    internal fun serviceName(index: Int): String =
        priority.order
            .getOrNull(index)
            ?.baseUrl
            ?.removePrefix("https://")
            ?.substringBefore('/') ?: "自定义地址"

    override fun toString(): String = "WidevineConfig($priority)"

    val customUrl: String? = value.takeIf(::validProvisionUrl)
    val priority: WidevinePriority =
        if (customUrl != null) {
            WidevinePriority.Custom
        } else {
            WidevinePriority.entries.firstOrNull { it != WidevinePriority.Custom && it.id == value }
                ?: WidevinePriority.Auto
        }
}

fun validProvisionUrl(value: String): Boolean {
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true) ||
        uri.host == null ||
        uri.rawUserInfo != null ||
        uri.fragment != null
    ) {
        return false
    }
    val url = value.toHttpUrlOrNull() ?: return false
    return url.queryParameterNames.none { it.equals("signedRequest", ignoreCase = true) }
}
