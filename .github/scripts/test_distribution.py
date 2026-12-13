"""Check distribution notices and tag-specific links without contacting GitHub."""
import io
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import generate_release_body
from verify_apk import verify_notices

ROOT = Path(__file__).resolve().parents[2]


class NoticeTest(unittest.TestCase):
    def package(self, legacy=False, omit=None):
        archive = zipfile.ZipFile(io.BytesIO(), 'w')
        self.addCleanup(archive.close)
        shared = ROOT / 'app/src/main/assets/licenses'
        sources = {
            'BiliWave.txt': ROOT / 'LICENSE',
            'AkDanmaku.txt': ROOT / 'danmaku-engine/LICENSE',
            'THIRD_PARTY_NOTICES.md': ROOT / 'THIRD_PARTY_NOTICES.md',
            **{p.name: p for p in shared.glob('*.txt')},
        }
        if legacy:
            sources.update({p.name: p for p in (ROOT / 'app/src/legacy/assets/licenses').glob('*.txt')})
        for name, path in sources.items():
            if name != omit:
                archive.write(path, 'assets/licenses/' + name)
        return archive

    def test_both_packages(self):
        verify_notices('standard', self.package())
        verify_notices('legacy', self.package(legacy=True))

    def test_missing_or_wrong_notices(self):
        with self.assertRaises(SystemExit):
            verify_notices('legacy', self.package(legacy=True, omit='GPL-3.0.txt'))
        with self.assertRaises(SystemExit):
            verify_notices('standard', self.package(legacy=True))
        archive = self.package(omit='BiliWave.txt')
        archive.writestr('assets/licenses/BiliWave.txt', b'out of date')
        with self.assertRaises(SystemExit):
            verify_notices('standard', archive)


class ReleaseBodyTest(unittest.TestCase):
    def test_changelog_skips_unpublished_tags_and_the_current_release(self):
        with patch.dict(os.environ, STABLE_RELEASE_TAGS="v0.1.16\nv0.1.14"), patch.object(generate_release_body, "_git") as git:
            self.assertEqual(generate_release_body._previous_tag("v0.1.16"), "v0.1.14")
            git.assert_called_once_with("merge-base", "--is-ancestor", "refs/tags/v0.1.14", "v0.1.16")

    def test_update_dialog_shows_summary_before_download_instructions(self):
        tag = 'v0.1.12'
        summary = (ROOT / '.github/release-notes' / f'{tag}.md').read_text(encoding='utf-8').strip()
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / 'body.md'
            with patch.dict(os.environ, GITHUB_REF_NAME=tag, GITHUB_REPOSITORY='sample/project'), \
                    patch.object(generate_release_body, '_previous_tag', return_value='v0.1.11'), \
                    patch.object(generate_release_body, '_git', return_value='feat: 优化影视页'), \
                    patch('sys.argv', ['generate_release_body.py', str(out)]):
                generate_release_body.main()
            body = out.read_text(encoding='utf-8')
        self.assertTrue(body.startswith(summary + '\n\n## 下载安装包'))

    def test_source_links_follow_the_release_even_without_manual_notes(self):
        tag = 'v99.88.77'
        repo = 'sample/project'
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / 'body.md'
            with patch.dict(os.environ, GITHUB_REF_NAME=tag, GITHUB_REPOSITORY=repo), \
                    patch.object(generate_release_body, '_previous_tag', return_value='v1.0.0'), \
                    patch.object(generate_release_body, '_git', return_value='fix: 修正焦点'), \
                    patch('sys.argv', ['generate_release_body.py', str(out)]):
                generate_release_body.main()
            body = out.read_text(encoding='utf-8')
        self.assertLess(body.index('下载安装包'), body.index('全部提交'))
        self.assertIn('_release-android5.apk', body)
        self.assertIn('_release.apk', body)
        for path in ('docs/LICENSING.md', 'docs/DEVELOPMENT.md', 'docs/GUIDE.md',
                     'THIRD_PARTY_NOTICES.md', 'app/src/legacy/assets/licenses/GPL-3.0.txt'):
            self.assertTrue((ROOT / path).is_file())
            self.assertIn(f'https://github.com/{repo}/blob/{tag}/{path}', body)
