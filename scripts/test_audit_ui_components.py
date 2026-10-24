#!/usr/bin/env python3
"""Regression tests for the production UI lexical audit; no Android SDK needed.

Run with: python3 -m unittest discover -s scripts -p 'test_audit_ui_components.py'
"""
from __future__ import annotations

from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import audit_ui_components as audit


class AuditUiComponentsTest(unittest.TestCase):
    """Exercise real source fixtures, classification, locations and CLI exit codes."""

    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.fixture = self.root / "Fixture.kt"

    def scan(self, source: str) -> list[audit.Finding]:
        self.fixture.write_text(source, encoding="utf-8")
        return audit.scan_file(self.fixture)

    def kinds(self, source: str) -> list[str]:
        return [item.kind for item in self.scan(source)]

    def test_explicit_material_import_and_call(self) -> None:
        self.assertEqual(self.kinds("import androidx.tv.material3.Button\nButton()"), ["IMPORT", "CALL"])

    def test_alias_resolves_to_material_constructor(self) -> None:
        findings = self.scan("import androidx.tv.material3.Button as Action\nAction()")
        self.assertEqual([item.kind for item in findings], ["IMPORT", "CALL"])
        self.assertEqual(findings[-1].symbol, "androidx.tv.material3.Button")

    def test_qualified_call_needs_no_import(self) -> None:
        self.assertEqual(self.kinds("androidx.tv.material3.FilterChip()"), ["CALL"])

    def test_wildcard_import_and_call(self) -> None:
        self.assertEqual(self.kinds("import androidx.tv.material3.*\nButton()"), ["IMPORT", "CALL"])

    def test_local_function_is_not_material(self) -> None:
        self.assertEqual(self.kinds("fun FilterChip() {}\nFilterChip()"), [])

    def test_local_function_shadows_wildcard(self) -> None:
        self.assertEqual(self.kinds("import androidx.tv.material3.*\nfun FilterChip() {}\nFilterChip()"), ["IMPORT"])

    def test_comments_nested_comments_and_literals_are_ignored(self) -> None:
        self.assertEqual(self.kinds('''/* /* nested */ androidx.tv.material3.Button() */
// androidx.tv.material3.Button()
val string = "androidx.tv.material3.Button()"
val raw = """androidx.tv.material3.Button()"""
val character = '('
'''), [])

    def test_original_line_numbers_survive_masking(self) -> None:
        findings = self.scan("/* first\nsecond */\nandroidx.tv.material3.Button()")
        self.assertEqual(findings[0].line, 3)

    def test_input_is_information(self) -> None:
        self.assertEqual(self.kinds("import androidx.compose.material3.OutlinedTextField\nOutlinedTextField()"), ["INPUT"])

    def test_visual_primitives_are_not_interactions(self) -> None:
        self.assertEqual(self.kinds('import androidx.tv.material3.Text\nText("Button()")\nIcon()\nCircularProgressIndicator()\nSurface()'), [])

    def test_platform_window_with_shared_panel(self) -> None:
        self.assertEqual(self.kinds("import androidx.compose.material3.BasicAlertDialog\nBasicAlertDialog() { BiliDialogSurface() {} }"), ["PLATFORM"])

    def test_platform_window_without_shared_panel_is_violation(self) -> None:
        self.assertEqual(self.kinds("androidx.compose.material3.BasicAlertDialog() { Surface() {} }"), ["MISSING_SHARED_SURFACE"])

    def test_platform_window_and_panel_aliases(self) -> None:
        source = """import androidx.compose.material3.BasicAlertDialog as WindowShell
import dev.frost819.newbv.app.ui.component.design.BiliDialogSurface as Panel
WindowShell() { Panel() {} }
"""
        self.assertEqual(self.kinds(source), ["PLATFORM"])

    def test_panel_in_comment_does_not_allow_window(self) -> None:
        self.assertEqual(self.kinds("androidx.compose.material3.BasicAlertDialog() { /* BiliDialogSurface() */ }"), ["MISSING_SHARED_SURFACE"])

    def run_cli(self, source: str, *, design: bool = False) -> tuple[int, str]:
        ui = self.root / "app/src/main/kotlin/dev/frost819/newbv/app/ui"
        target = ui / ("component/design/Control.kt" if design else "screen/Fixture.kt")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(source, encoding="utf-8")
        output = StringIO()
        with patch.object(sys, "argv", ["audit", "--check", "--root", str(self.root)]), redirect_stdout(output):
            status = audit.main()
        return status, output.getvalue()

    def test_check_fails_on_raw_control(self) -> None:
        status, output = self.run_cli("androidx.tv.material3.Button()")
        self.assertEqual(status, 1)
        self.assertIn("Fixture.kt:1: CALL", output)

    def test_check_passes_with_platform_and_input_only(self) -> None:
        status, output = self.run_cli("androidx.compose.material3.BasicAlertDialog() { BiliDialogSurface() {} }\nandroidx.compose.material3.OutlinedTextField()")
        self.assertEqual(status, 0)
        self.assertIn("Raw controls/imports: 0", output)

    def test_check_fails_on_unstyled_window(self) -> None:
        status, _ = self.run_cli("androidx.compose.material3.BasicAlertDialog() {}")
        self.assertEqual(status, 1)

    def test_design_implementation_can_use_material(self) -> None:
        status, output = self.run_cli("androidx.tv.material3.Button()", design=True)
        self.assertEqual(status, 0)
        self.assertIn("Raw controls/imports: 0", output)


if __name__ == "__main__":
    unittest.main()
