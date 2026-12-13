import groovy.json.JsonOutput
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat

fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(inputStream(), digest).use { it.transferTo(OutputStream.nullOutputStream()) }
    return HexFormat.of().formatHex(digest.digest())
}

// 只取实际解析的外部运行时库和脱糖依赖，排除版本约束、项目模块、测试及调试工具。
for (platform in listOf("standard", "legacy")) {
    tasks.register("${platform}ReleaseInventory") {
        group = "verification"
        val report = layout.buildDirectory.file("reports/inventory/$platform.json")
        val classpaths = listOf("${platform}ReleaseRuntimeClasspath", "coreLibraryDesugaring")
            .map { name ->
                configurations.getByName(name).incoming.artifactView {
                    componentFilter { it !is ProjectComponentIdentifier }
                }.artifacts
            }
        val version = AppConfiguration.versionName
        doLast {
            val hashes = classpaths.flatMap { it.artifacts }.groupBy { artifact ->
                val id = artifact.id.componentIdentifier
                require(id is ModuleComponentIdentifier) { "Untracked local dependency: $id" }
                "${id.group}:${id.module}:${id.version}"
            }.mapValues { (coordinate, artifacts) ->
                val files = artifacts.map { it.file }.distinct()
                require(files.size == 1) { "Expected one binary for $coordinate" }
                files.single().sha256()
            }
            val inventory = mapOf("platform" to platform, "version" to version, "artifacts" to hashes.toSortedMap())
            report.get().asFile.apply {
                parentFile.mkdirs()
                writeText(JsonOutput.toJson(inventory))
            }
        }
    }
}
