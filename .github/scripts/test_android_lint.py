from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import check_android_lint as lint


def finding(rule="DefaultLocale", severity="Warning", root="/a", line=1, source="format(x)"):
    return (
        f'<issue id="{rule}" severity="{severity}" message="message" errorLine1="{source}">'
        f'<location file="{root}/app/src/main/kotlin/app/Screen.kt" line="{line}"/></issue>'
    )


class AndroidLintTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.module = Path(directory.name)
        self.report = self.module / "build/reports/lint-results-debug.xml"
        self.report.parent.mkdir(parents=True)

    def parse(self, *issues, variant="standardDebug"):
        self.report.write_text("<issues>" + "".join(issues) + "</issues>")
        return lint.warnings("app", variant, self.report)

    def test_runner_and_line_moves_do_not_mask_new_locations_or_duplicates(self):
        current = self.parse(finding())
        self.assertEqual(current, self.parse(finding(root="/b", line=18)))
        self.assertNotEqual(current, self.parse(finding(source="format(y)")))
        self.assertNotEqual(current, self.parse(finding(), finding()))
        self.assertNotEqual(current, self.parse(finding(), variant="legacyDebug"))
        self.assertIn("src/main/kotlin/app/Screen.kt", next(iter(current)))

    def test_errors_are_never_baselined_even_for_advisory_rules(self):
        self.assertFalse(self.parse(finding(rule="GradleDependency"), finding(severity="Hint")))
        for severity in ("Fatal", "Error"):
            with self.assertRaises(SystemExit):
                self.parse(finding(rule="GradleDependency", severity=severity))

    def test_missing_reports_fail_and_fixed_warnings_require_removal(self):
        with patch.object(lint, "REPORTS", {str(self.module): ("debug",)}):
            with self.assertRaises(FileNotFoundError):
                lint.check(False)
            self.parse(finding())
            with self.assertRaises(SystemExit):
                lint.check(False)
            lint.check(True)
            lint.check(False)
            self.parse()
            with self.assertRaises(SystemExit):
                lint.check(False)
