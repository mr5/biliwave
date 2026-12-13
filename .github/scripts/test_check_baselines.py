from collections import Counter
import unittest
from unittest.mock import patch

from check_baselines import check, entries


class BaselineTest(unittest.TestCase):
    def test_replacing_a_suppression_does_not_offset_a_new_one(self):
        old = b'<SmellBaseline><CurrentIssues><ID>A</ID></CurrentIssues></SmellBaseline>'
        new = old.replace(b">A<", b">B<")
        self.assertTrue(entries(new) - entries(old))

    def test_duplicate_and_removed_ktlint_violations(self):
        item = b'<error source="rule" line="1" column="2"/>'
        xml = b'<baseline><file name="src/A.kt">%s</file></baseline>'
        one, two = entries(xml % item), entries(xml % (item * 2))
        self.assertFalse(one - two)
        self.assertTrue(two - one)

    def test_manual_detekt_suppressions_are_not_an_escape_hatch(self):
        with self.assertRaises(ValueError):
            entries(b'<SmellBaseline><ManuallySuppressedIssues><ID>X</ID></ManuallySuppressedIssues></SmellBaseline>')

    def test_stale_entries_fail_regeneration_but_removal_passes_a_pr(self):
        with patch("check_baselines.snapshot", side_effect=[Counter(), Counter({"removed": 1})] * 2):
            check("base")
            with self.assertRaises(SystemExit):
                check("HEAD", generated=True)

    def test_unreviewed_addition_fails_even_on_first_adoption(self):
        with patch("check_baselines.snapshot", side_effect=[Counter({"unexpected": 1}), Counter()]):
            with self.assertRaises(SystemExit):
                check("base")
