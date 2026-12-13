"""The mutation check must distinguish an assertion from a broken build."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import check_mutations as mutations


class MutationTest(unittest.TestCase):
    case = mutations.CASES[0]

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.report = self.root / self.case.report
        self.report.parent.mkdir(parents=True)

    def write(self, result="", method=None):
        self.report.write_text(
            f'<testsuite><testcase classname="{self.case.symbol}Test" '
            f'name="{method or self.case.method}()">{result}</testcase></testsuite>'
        )

    def test_mutation_site_must_be_unique(self):
        for case in mutations.CASES:
            self.assertEqual(mutations.mutate(case, case.original), case.replacement)
            for content in ("", case.original * 2):
                with self.assertRaises(ValueError):
                    mutations.mutate(case, content)

    def test_control_passes_and_only_a_real_assertion_counts(self):
        self.write()
        mutations.check_result(self.case, self.report, 0, mutated=False)
        with self.assertRaisesRegex(ValueError, "survived"):
            mutations.check_result(self.case, self.report, 0, mutated=True)
        self.write('<failure type="org.opentest4j.AssertionFailedError"/>')
        mutations.check_result(self.case, self.report, 1, mutated=True)
        with self.assertRaisesRegex(ValueError, "original test"):
            mutations.check_result(self.case, self.report, 1, mutated=False)

    def test_unrelated_failure_skip_and_error_never_count(self):
        for result in ('<failure type="java.lang.IllegalStateException"/>', "<error/>", "<skipped/>", ""):
            self.write(result)
            with self.assertRaises(ValueError):
                mutations.check_result(self.case, self.report, 1, mutated=True)
        self.write('<failure type="java.lang.AssertionError"/>', "unrelated")
        with self.assertRaisesRegex(ValueError, "selected test"):
            mutations.check_result(self.case, self.report, 1, mutated=True)

    @patch("builtins.print")
    @patch("scripts.check_mutations.subprocess.run")
    def test_compilation_failure_cannot_reuse_old_result(self, run, _output):
        self.write('<failure type="java.lang.AssertionError"/>')
        run.return_value.returncode = 1
        run.return_value.stdout = run.return_value.stderr = ""
        with self.assertRaisesRegex(ValueError, "no fresh JUnit result"):
            mutations.run(self.root, [self.case], offline=True, mutated=True)
        self.assertFalse(self.report.exists())
        self.assertIn("--offline", run.call_args.args[0])
