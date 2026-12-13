"""License gates must be applied to the resolved variant, including transitive dependencies."""
import unittest

from sbom import check_web, generate


class BillOfMaterialsTest(unittest.TestCase):
    def setUp(self):
        self.common = "example:core:1.0"
        self.decoder = "org.jellyfin.media3:media3-ffmpeg-decoder:1.8.0+1"
        self.tls = "org.conscrypt:conscrypt-android:2.9.0"
        self.licenses = {self.common: "MIT", self.decoder: "GPL-3.0-only", self.tls: "Apache-2.0"}
        self.inventory = {"platform": "standard", "version": "0.1.14", "artifacts": {self.common: "0" * 64}}

    def generate(self):
        return generate(self.inventory["platform"], self.inventory, self.licenses)

    def test_both_flavors_preserve_digests_versions_and_license_expressions(self):
        report = self.generate()
        self.assertEqual(report["metadata"]["component"]["version"], "0.1.14")
        self.assertEqual(len(report["components"]), 1)
        self.assertEqual(report["components"][0]["hashes"], [{"alg": "SHA-256", "content": "0" * 64}])
        self.inventory["platform"] = "legacy"
        self.inventory["artifacts"] = {key: "a" * 64 for key in self.licenses}
        report = self.generate()
        decoder = next(c for c in report["components"] if c["group"] == "org.jellyfin.media3")
        self.assertTrue(decoder["purl"].endswith("@1.8.0%2B1"))
        self.assertEqual(decoder["licenses"], [{"expression": "GPL-3.0-only"}])

    def test_new_version_and_unapproved_or_misclassified_licenses_fail(self):
        self.inventory["artifacts"]["example:core:2.0"] = "b" * 64
        with self.assertRaisesRegex(ValueError, "register"):
            self.generate()
        del self.inventory["artifacts"]["example:core:2.0"]
        for expression in ("Unknown", "GPL-3.0-only", "GPL-2.0-only WITH Classpath-exception-2.0"):
            self.licenses[self.common] = expression
            with self.assertRaisesRegex(ValueError, "Unapproved"):
                self.generate()

    def test_platform_boundaries(self):
        with self.assertRaisesRegex(ValueError, "nonempty legacy"):
            generate("legacy", self.inventory, self.licenses)
        for key in (self.decoder, self.tls):
            self.inventory["artifacts"] = {self.common: "0" * 64, key: "f" * 64}
            for platform in ("standard", "legacy"):
                self.inventory["platform"] = platform
                with self.assertRaisesRegex(ValueError, "Unexpected decoder"):
                    self.generate()

    def test_empty_and_invalid_hashes_fail(self):
        self.inventory["artifacts"][self.common] = "not-a-digest"
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            self.generate()
        self.inventory["artifacts"].clear()
        with self.assertRaisesRegex(ValueError, "nonempty"):
            self.generate()

    def test_only_dev_tools_allowed_for_static_web_assets(self):
        check_web({"devDependencies": {"typescript": "5.9.3"}})
        for field in ("dependencies", "optionalDependencies", "peerDependencies", "bundledDependencies"):
            with self.assertRaisesRegex(ValueError, "Web"):
                check_web({field: {"library": "1.0"}})
