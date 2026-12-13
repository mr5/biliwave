import json
from pathlib import Path
import re
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import publish_release as release

ROOT = Path(__file__).resolve().parents[2]


class PipelineTest(unittest.TestCase):
    def test_external_actions_are_pinned_and_uploads_expire(self):
        for path in [*ROOT.glob(".github/workflows/*.yml"), *ROOT.glob(".github/actions/*/action.yml")]:
            text = path.read_text()
            for action in re.findall(r"^\s*(?:- )?uses: (\S+)", text, re.M):
                if not action.startswith("./"):
                    self.assertRegex(action, r"@[a-f0-9]{40}$", str(path))
            for step in re.split(r"^      - ", text, flags=re.M):
                if "uses: actions/upload-artifact@" in step:
                    self.assertRegex(step, r"(?m)^\s*retention-days: [1-7]$", str(path))

    def test_only_signing_reads_keys_and_only_publishing_can_write(self):
        text = (ROOT / ".github/workflows/release.yml").read_text()
        build, remainder = text.split("\n  sign:\n")
        signing, publish = remainder.split("\n  publish:\n")
        self.assertNotIn("secrets.", build + publish)
        self.assertNotIn("contents: write", build + signing)
        self.assertIn("contents: write", publish)
        self.assertNotIn("./gradlew", signing + publish)
        self.assertIn("needs: [source, upgrade, shrink]", signing)
        self.assertIn("needs: [source, sign]", publish)

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.dist = Path(folder.name)
        self.files = [self.dist / name for name in (
            "BiliWave_100_release-system-fonts.apk", "BiliWave_100_release-android5-system-fonts.apk",
            "standard.cdx.json", "legacy.cdx.json")]
        for file in self.files:
            file.write_bytes(file.name.encode())
        (self.dist / "SHA256SUMS").write_text("".join(f"{release.digest(p)}  {p.name}\n" for p in sorted(self.files)))

    def test_checksum_and_platform_checks(self):
        assets = release.verified_assets(self.dist)
        self.assertEqual(len(assets), 5)
        self.files[0].write_bytes(b"changed")
        with self.assertRaises(SystemExit):
            release.verified_assets(self.dist)
        self.files[0].unlink()
        with self.assertRaises(SystemExit):
            release.verified_assets(self.dist)

    @patch("publish_release.gh")
    def test_create_requires_existing_tag(self, gh):
        gh.side_effect = [subprocess.CalledProcessError(1, "view"), ""]
        release.publish("v1.2.3", self.files)
        self.assertIn("--verify-tag", gh.call_args.args)

    @patch("publish_release.gh")
    def test_partial_retry_checks_every_existing_byte_before_upload(self, gh):
        available = self.files[1]

        def respond(command, *args):
            if command == "view":
                return json.dumps({"assets": [{"name": available.name}]})
            if command == "download":
                (Path(args[-1]) / available.name).write_bytes(available.read_bytes())

        gh.side_effect = respond
        release.publish("v1.2.3", self.files)
        self.assertEqual(gh.call_args.args, ("upload", "v1.2.3", self.files[0], *self.files[2:]))

    @patch("publish_release.gh")
    def test_conflicting_existing_bytes_stop_retry(self, gh):
        def respond(command, *args):
            if command == "view":
                return json.dumps({"assets": [{"name": self.files[-1].name}]})
            self.assertEqual(command, "download")
            (Path(args[-1]) / self.files[-1].name).write_bytes(b"different")

        gh.side_effect = respond
        with self.assertRaisesRegex(SystemExit, "differs"):
            release.publish("v1.2.3", self.files)
