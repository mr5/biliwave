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
    val body: String = "",
    @SerialName("created_at")
    val createdAt: String,
    val draft: Boolean,
    @SerialName("html_url")
    val htmlUrl: String,
    val id: Int,
    val name: String = "",
    val prerelease: Boolean,
    @SerialName("published_at")
    val publishedAt: String = "",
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
     * 用于展示的版本号：去掉 Release 标题里的 `BiliWave ` 或历史品牌前缀，
     * 与 [dev.frost819.newbv.BuildConfig.VERSION_NAME] 的格式保持一致。
     *
     * 例：`BiliWave 1.1.0.r145.0b1c2d3e` → `1.1.0.r145.0b1c2d3e`。
     */
    val versionLabel: String
        get() {
            val label = name.ifBlank { tagName }
            return label.replaceFirst(Regex("""^(BiliWave|BV-ATV|newBV)\s+"""), "").trim()
        }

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
        val digest: String? = null,
    )
}

/** 仅接受指定仓库稳定版中已上传的对应系统安装包。 */
fun GithubRelease.selectUpdateAsset(
    debug: Boolean,
    android5: Boolean = false,
    repository: String = dev.frost819.newbv.BuildConfig.UPDATE_REPOSITORY,
): GithubRelease.Asset? {
    if (draft || prerelease || !tagName.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*"))) return null
    val buildType = if (debug) "debug" else "release"
    val platform = if (android5) "-android5" else ""
    val suffix = "_$buildType$platform-system-fonts.apk"
    val prefix = "https://github.com/$repository/releases/download/$tagName/"
    return assets
        .filter { asset ->
            asset.versionCode != null &&
                asset.state == "uploaded" &&
                asset.size in 1..MAX_APK_BYTES &&
                asset.browserDownloadUrl == prefix + asset.name &&
                asset.name.endsWith(suffix)
        }.maxByOrNull { it.versionCode ?: 0 }
}

private const val MAX_APK_BYTES = 256 * 1024 * 1024
private val apkName = Regex("""BiliWave_([1-9][0-9]*)_[a-zA-Z0-9.-]+_(debug|release)(-android5)?-system-fonts[.]apk""")

/** 使用版本码判断覆盖升级，避免按字符串比较版本名。 */
val GithubRelease.Asset.versionCode: Int?
    get() =
        apkName
            .matchEntire(name)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
