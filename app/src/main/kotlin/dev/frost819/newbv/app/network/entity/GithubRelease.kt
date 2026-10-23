package dev.frost819.newbv.app.network.entity

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GitHub Release 数据模型。
 *
 * 对应 `GET /repos/{owner}/{repo}/releases/latest` 响应。
 *
 * @property assets 附件列表（APK 等）。
 * @property body Release Notes 正文。
 * @property name Release 标题。
 * @property tagName Git 标签名。
 * @property prerelease 是否为预发布。
 */
@Serializable
data class GithubRelease(
    val assets: List<Asset>,
    @SerialName("assets_url")
    val assetsUrl: String,
    val body: String,
    @SerialName("created_at")
    val createdAt: String,
    val draft: Boolean,
    @SerialName("html_url")
    val htmlUrl: String,
    val id: Int,
    val name: String,
    val prerelease: Boolean,
    @SerialName("published_at")
    val publishedAt: String,
    @SerialName("tag_name")
    val tagName: String,
    @SerialName("tarball_url")
    val tarballUrl: String,
    @SerialName("target_commitish")
    val targetCommitish: String,
    @SerialName("upload_url")
    val uploadUrl: String,
    val url: String,
    @SerialName("zipball_url")
    val zipballUrl: String,
) {
    /** 是否为预发布版本。 */
    val isPreRelease: Boolean get() = prerelease

    /**
     * 用于展示的版本号：去掉 Release 标题里的 `newBV ` 前缀，
     * 与 [dev.frost819.newbv.BuildConfig.VERSION_NAME] 的格式保持一致。
     *
     * 例：`newBV 1.1.0.r145.0b1c2d3e` → `1.1.0.r145.0b1c2d3e`。
     */
    val versionLabel: String get() = name.removePrefix("newBV").trim()

    /**
     * Release 附件（APK 文件等）。
     *
     * @property browserDownloadUrl 直链下载地址。
     * @property name 文件名。
     * @property size 文件大小（字节）。
     * @property contentType MIME 类型。
     */
    @Serializable
    data class Asset(
        @SerialName("browser_download_url")
        val browserDownloadUrl: String,
        @SerialName("content_type")
        val contentType: String,
        @SerialName("download_count")
        val downloadCount: Int,
        val id: Int,
        val name: String,
        val size: Int,
        val state: String,
        val url: String,
    )
}

/**
 * 从 Release 中选择与当前构建类型及字体版本一致的 APK。
 * 旧命名没有字体标识，只允许系统字体构建使用，避免覆盖私有字体版。
 */
fun GithubRelease.selectUpdateAsset(
    debug: Boolean,
    privateFonts: Boolean,
): GithubRelease.Asset? {
    val buildType = if (debug) "debug" else "release"
    val fonts = if (privateFonts) "apple" else "system"
    val suffix = "_$buildType-$fonts-fonts.apk"
    val legacySuffix = "_$buildType.apk"
    return assets
        .filter { asset ->
            asset.versionCode != null &&
                asset.state == "uploaded" &&
                asset.browserDownloadUrl.startsWith("https://github.com/") &&
                (asset.name.endsWith(suffix) || (!privateFonts && asset.name.endsWith(legacySuffix)))
        }.maxByOrNull { it.versionCode ?: 0 }
}

/** 从发布 APK 名称读取版本码；未知名称返回 null，不猜测可安装性。 */
val GithubRelease.Asset.versionCode: Int?
    get() =
        Regex("^newBV_([0-9]+)_.+\\.apk$")
            .matchEntire(name)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
