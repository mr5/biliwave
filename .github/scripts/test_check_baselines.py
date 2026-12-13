import unittest

from check_baselines import entries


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
