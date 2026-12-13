"""Regression coverage for SDK-dependent certificate output parsing."""
import unittest
from verify_apk import certificate_digest, verify_fonts, verify_platform


class PlatformTest(unittest.TestCase):
    standard = 'BiliWave_217_1.0_release.apk'
    legacy = 'BiliWave_217_1.0_release-android5.apk'
    libraries = {
        f'lib/{abi}/{name}.so'
        for abi in ('armeabi-v7a', 'arm64-v8a', 'x86', 'x86_64')
        for name in ('libconscrypt_jni', 'libffmpegJNI')
    }

    def test_excludes_local_fonts(self):
        for entry in ('assets/private_fonts/extra', 'assets/PingFang_SC_400.otf', 'assets/sfns.ttf'):
            with self.assertRaises(SystemExit):
                verify_fonts({entry})
        with self.assertRaises(SystemExit):
            verify_platform('standard', self.standard.replace('.apk', '-apple-fonts.apk'), set(), "sdkVersion:'23'")

    def test_retired_suffix_is_not_a_new_build(self):
        with self.assertRaises(SystemExit):
            verify_platform('standard', self.standard.replace('.apk', '-system-fonts.apk'), set(), "sdkVersion:'23'")

    def test_correct_platforms(self):
        verify_platform('standard', self.standard, set(), "sdkVersion:'23'")
        verify_platform('legacy', self.legacy, self.libraries, "sdkVersion:'21'")

    def test_reject_mixed_or_incomplete_packages(self):
        with self.assertRaises(SystemExit):
            verify_platform('standard', self.standard, self.libraries, "sdkVersion:'23'")
        with self.assertRaises(SystemExit):
            verify_platform('legacy', self.legacy, self.libraries - {'lib/x86/libffmpegJNI.so'}, "sdkVersion:'21'")
        with self.assertRaises(SystemExit):
            verify_platform('legacy', self.standard, self.libraries, "sdkVersion:'21'")
        with self.assertRaises(SystemExit):
            verify_platform('legacy', self.legacy, self.libraries, "sdkVersion:'23'")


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
