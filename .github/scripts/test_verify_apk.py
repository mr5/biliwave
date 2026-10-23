"""Regression coverage for SDK-dependent certificate output parsing."""
import unittest
from verify_apk import certificate_digest


class CertificateDigestTest(unittest.TestCase):
    def test_standard_signer(self):
        digest = 'ab' * 32
        self.assertEqual(digest, certificate_digest('Signer #1 certificate SHA-256 digest: ' + digest))

    def test_sdk_signer_range_and_uppercase(self):
        digest = 'AB' * 32
        self.assertEqual(digest.lower(), certificate_digest('Signer (minSdkVersion=28) #1 certificate SHA-256 digest: ' + digest))

    def test_hex_annotation(self):
        self.assertEqual('cd' * 32, certificate_digest('certificate SHA-256 digest (hex): ' + 'CD' * 32))

    def test_missing_certificate_is_rejected(self):
        with self.assertRaises(SystemExit):
            certificate_digest('APK verification failed')
