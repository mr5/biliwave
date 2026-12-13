import io
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest.mock import patch

import coverage_gate as gate


class PolicyTest(unittest.TestCase):
    baseline = 'val jacocoExcludes = listOf(\n    "**/generated/**", // generated\n)'

    def test_diff_skips_deletions_and_counts_literal_plus_signs(self):
        diff = """diff --git a/X.kt b/X.kt
--- a/X.kt
+++ b/X.kt
@@ -1,2 +1,3 @@
-old
+new
+++value
+extra
@@ -9 +10,0 @@
-last
diff --git a/m/src/main/Y.java b/m/src/main/Y.java
+++ b/m/src/main/Y.java
@@ -0,0 +1 @@
+ok
"""
        self.assertEqual([(path.name, n) for path, n, _ in gate.added_lines(diff)],
                         [("X.kt", 1), ("X.kt", 2), ("X.kt", 3), ("Y.java", 1)])

    def test_replacing_an_exclusion_is_an_expansion(self):
        self.assertTrue(gate.policy_errors(self.baseline, self.baseline.replace("generated", "app"), []))
        self.assertFalse(gate.policy_errors(self.baseline, "val jacocoExcludes = listOf()", []))
        with self.assertRaises(ValueError):
            gate.exclusions(self.baseline + " + extra")

    def test_local_filter_is_rejected_without_blocking_dependency_rules(self):
        path = Path("app/build.gradle.kts")
        errors = gate.policy_errors(self.baseline, self.baseline, [
            (path, 1, 'exclude(group = "com.example")'),
            (path, 2, 'exclude(jacocoExcludes)'),
            (path, 3, 'classes.exclude("**/Foo.class")'),
        ])
        self.assertEqual(len(errors), 1)
        self.assertIn(":3", errors[0])

    def test_disabled_tests_require_a_reason(self):
        path = Path("app/src/testLegacy/Foo.kt")
        lines = ['@org.junit.Ignore', '@Test @Disabled(" ")', '@Ignore("manual TV check")', '// @Ignore']
        errors = gate.policy_errors(self.baseline, self.baseline, [(path, i, s) for i, s in enumerate(lines)])
        self.assertEqual(len(errors), 2)

    def test_exception_is_one_module_per_line_with_nonempty_reason(self):
        text = "Coverage-Exception: core  \nCoverage-Exception: app hardware only\r\nCoverage-Exception: * skip"
        self.assertEqual(gate.exceptions(text), {"app"})


class CoverageTest(unittest.TestCase):
    report = ET.fromstring("""<report>
        <package name="pkg"><sourcefile name="Foo.kt">
            <line nr="1" ci="1" mi="0" cb="1" mb="1"/>
            <line nr="2" ci="0" mi="2" cb="0" mb="2"/>
            <line nr="9" ci="0" mi="2" cb="0" mb="2"/>
        </sourcefile></package>
        <package name="another"><sourcefile name="Foo.kt"><line nr="1" ci="0" mi="1"/></sourcefile></package>
    </report>""")

    def setUp(self):
        self.path = Path("app/src/legacy/kotlin/Foo.kt")
        self.changed = {self.path: {1, 2, 3}}
        source = patch.object(Path, "read_text", return_value="package pkg\n")
        source.start()
        self.addCleanup(source.stop)

    def test_only_executable_edited_lines_in_the_right_package_and_variant(self):
        stats, missing = gate.measured(self.report, self.changed, "legacy")
        self.assertFalse(missing)
        self.assertEqual(stats["app"], gate.Hits(1, 2, 1, 4))
        self.assertEqual(gate.measured(self.report, self.changed, "standard"), ({}, []))

    def test_missing_source_is_visible_and_empty_report_fails(self):
        _, missing = gate.measured(self.report, {self.path.with_name("Ui.kt"): {1}}, "legacy")
        self.assertEqual(len(missing), 1)
        with self.assertRaises(ValueError):
            gate.measured(ET.fromstring("<report/>"), self.changed, "legacy")

    def test_below_target_fails_unless_module_is_explained(self):
        errors = []
        gate.coverage_summary(self.report, self.changed, "legacy", {"other"}, errors)
        self.assertTrue(errors)
        errors.clear()
        lines = gate.coverage_summary(self.report, self.changed, "legacy", {"app"}, errors)
        self.assertFalse(errors)
        self.assertIn("Exception", "\n".join(lines))

    def test_exact_boundary_passes_even_with_zero_branch_coverage(self):
        with patch.object(gate, "measured", return_value=({"data": gate.Hits(17, 20, 0, 12)}, [])):
            errors = []
            gate.coverage_summary(self.report, self.changed, "legacy", set(), errors)
            self.assertFalse(errors)


class TestResults(unittest.TestCase):
    def test_skips_failures_and_empty_suites_fail_without_dumping_logs(self):
        suite = io.StringIO("""<testsuite tests="2" skipped="1" failures="1">
            <testcase classname="A" name="case1(parameter)"><failure>raw log</failure></testcase>
            <testcase classname="A" name="case2"><skipped/></testcase>
        </testsuite>""")
        errors = []
        summary = "\n".join(gate.test_summary({"missing": [], "unit": [suite]}, errors))
        self.assertEqual(len(errors), 2)
        self.assertIn("failures: 1", summary)
        self.assertIn("skipped: 1", summary)
        self.assertIn("case1", summary)
        self.assertNotIn("parameter", summary)
        self.assertNotIn("raw log", summary)

    def test_missing_execution_data_is_reported_even_with_green_junit(self):
        root = ET.fromstring("<report>" + "<sessioninfo/>" * (len(gate.TEST_TASKS) - 1) + "</report>")
        errors = []
        gate.verify_sessions(root, "legacy", errors)
        self.assertIn("legacy JaCoCo is incomplete", errors[0])

    def test_incomplete_xml_never_counts_as_success(self):
        errors = []
        gate.test_summary({"unit": [io.StringIO("<testsuite>")]}, errors)
        self.assertTrue(errors)
