from pathlib import Path
import unittest
from unittest.mock import patch

from check_architecture import violations
from scripts import quality


class QualityTest(unittest.TestCase):
    def test_selected_tasks(self):
        cases = [
            ("docs/GUIDE.md", set()),
            (".github/workflows/qa.yml", set()),
            ("app/src/main/assets/remote_input/app.js", {"web"}),
            ("tools/remote-input-web/pnpm-lock.yaml", {"web"}),
            ("gradle/libs.versions.toml", {"lint", "coverage", "supply"}),
            ("data/src/test/Test.kt", {"lint", "coverage"}),
            ("bili-api-grpc/proto/schema.proto", {"lint", "coverage"}),
        ]
        for name, tasks in cases:
            with self.subTest(name=name):
                self.assertEqual(quality.plan([name]), tasks | {"fast"})

    def test_hook_ignores_deletion_and_deduplicates_refs(self):
        refs = ["refs/heads/a 0000 refs/heads/a 1234", "refs/heads/b abcd refs/heads/b 1234",
                "refs/tags/v1 5678 refs/tags/v1 1234"]
        with patch.object(quality, "git", side_effect=["abcd", "abcd", "base", "abcd", "base"]):
            self.assertEqual(quality.hook_bases(refs, "private"), {"base"})

    def test_hook_does_not_check_wrong_tree(self):
        with patch.object(quality, "git", side_effect=["abcd", "other"]):
            with self.assertRaises(SystemExit):
                quality.hook_bases(["other other refs/heads/other 0000"], "private")

    def test_new_branch_compares_with_remote_main(self):
        with patch.object(quality, "git", side_effect=["abcd", "abcd", "def0", "base"]) as git, \
                patch.object(quality.subprocess, "call", return_value=0):
            self.assertEqual(quality.hook_bases(["HEAD abcd refs/heads/new 0000"], "private"), {"base"})
            git.assert_called_with("merge-base", "refs/remotes/private/main", "abcd")

    def test_guard_production_boundaries(self):
        for path, text in [
            ("data/build.gradle.kts", 'api(project(":app"))'),
            ("app/src/main/app/ui/Feed.kt", "import example.data.db.UserDao"),
            ("app/src/main/FeedViewModel.kt", "import io.ktor.client.HttpClient"),
            ("core/src/main/Foo.kt", "import kotlinx.coroutines.GlobalScope"),
        ]:
            self.assertTrue(list(violations(Path(path), text)))
        self.assertFalse(list(violations(Path("app/build.gradle.kts"), 'implementation(project(":data"))')))

    def test_existing_hook_configuration_is_kept(self):
        with patch.object(quality.subprocess, "run") as run, patch.object(quality, "git", return_value="hooks"):
            run.return_value.returncode = 0
            run.return_value.stdout = "custom"
            with self.assertRaises(SystemExit):
                quality.install()
            run.assert_called_once()

    @patch.object(quality, "gradle")
    def test_upgrade_filters_stay_with_their_tasks(self, gradle):
        with patch("sys.argv", ["check", "upgrade"]):
            quality.main()
        args = gradle.call_args.args
        self.assertEqual(args[0], ":data:testDebugUnitTest")
        split = args.index(":app:testStandardDebugUnitTest")
        self.assertIn("*.AppDatabasePersistenceTest", args[:split])
        self.assertIn("*.RemotePairingStoreTest", args[split:])
        self.assertEqual(args.count("--tests"), 7)

    @patch.object(quality.subprocess, "check_output", return_value="0")
    @patch.object(quality, "gradle")
    def test_emulator_identity_is_checked_before_building(self, gradle, adb):
        with patch.dict("os.environ", ANDROID_SERIAL="emulator-5554"), self.assertRaises(SystemExit):
            quality.smoke("legacy")
        gradle.assert_not_called()
        self.assertEqual(adb.call_args.args[0][:3], ["adb", "-s", "emulator-5554"])

    def test_real_tvs_are_excluded(self):
        with patch.dict("os.environ", ANDROID_SERIAL="living-room"), patch("sys.argv", ["check", "smoke"]):
            with self.assertRaises(SystemExit):
                quality.main()
