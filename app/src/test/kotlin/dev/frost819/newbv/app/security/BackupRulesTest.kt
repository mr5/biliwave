package dev.frost819.newbv.app.security

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** 源资源备份策略回归，防止登录或配对凭据随云备份和设备转移复制。 */
class BackupRulesTest {
    private val mainDirectory: File
        get() = listOf(File("src/main"), File("app/src/main")).first { File(it, "AndroidManifest.xml").isFile }

    private fun parse(relativePath: String): Element =
        DocumentBuilderFactory
            .newInstance()
            .apply {
                isNamespaceAware = true
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }.newDocumentBuilder()
            .parse(File(mainDirectory, relativePath))
            .documentElement

    private fun Element.directElements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun assertAllStorageExcluded(rules: Element) {
        // Android's root domain alone must not be mistaken for the separately traversed
        // files/database/sharedpref domains; cover credential and device protected storage.
        val domains =
            setOf(
                "root",
                "file",
                "database",
                "sharedpref",
                "external",
                "device_root",
                "device_file",
                "device_database",
                "device_sharedpref",
            )
        val exclusions = rules.directElements()
        assertThat(exclusions.map { it.tagName }.toSet()).containsExactly("exclude")
        assertThat(exclusions.map { it.getAttribute("domain") }).containsExactlyElementsIn(domains)
        exclusions.forEach { assertThat(it.getAttribute("path")).isEqualTo(".") }
    }

    @Test
    fun `outbound network policy permits only system trust and disallows cleartext`() {
        val ns = "http://schemas.android.com/apk/res/android"
        val app = parse("AndroidManifest.xml").directElements().single { it.tagName == "application" }
        assertThat(app.getAttributeNS(ns, "usesCleartextTraffic")).isEqualTo("false")
        assertThat(app.getAttributeNS(ns, "networkSecurityConfig")).isEqualTo("@xml/network_security_config")
        val base = parse("res/xml/network_security_config.xml").directElements().single()
        assertThat(base.tagName).isEqualTo("base-config")
        assertThat(base.getAttribute("cleartextTrafficPermitted")).isEqualTo("false")
        val anchors = base.directElements().single()
        assertThat(anchors.directElements().single().getAttribute("src")).isEqualTo("system")
    }

    @Test
    fun `manifest disables backup and connects both generation rules without a custom agent`() {
        val manifest = parse("AndroidManifest.xml")
        val application = manifest.directElements().single { it.tagName == "application" }
        val androidNamespace = "http://schemas.android.com/apk/res/android"
        assertThat(application.getAttributeNS(androidNamespace, "allowBackup")).isEqualTo("false")
        assertThat(application.getAttributeNS(androidNamespace, "fullBackupContent")).isEqualTo("@xml/backup_rules")
        assertThat(application.getAttributeNS(androidNamespace, "dataExtractionRules"))
            .isEqualTo("@xml/data_extraction_rules")
        assertThat(application.hasAttributeNS(androidNamespace, "backupAgent")).isFalse()
    }

    @Test
    fun `android 9 through 11 exclude all private data including database datastore and shared preferences`() {
        val rules = parse("res/xml/backup_rules.xml")
        assertThat(rules.tagName).isEqualTo("full-backup-content")
        assertAllStorageExcluded(rules)
    }

    @Test
    fun `android 12 and later exclude all storage from cloud backup and device transfer independently`() {
        val rules = parse("res/xml/data_extraction_rules.xml")
        assertThat(rules.tagName).isEqualTo("data-extraction-rules")
        val transports = rules.directElements()
        assertThat(transports.map { it.tagName }).containsExactly("cloud-backup", "device-transfer")
        transports.forEach(::assertAllStorageExcluded)
    }
}
