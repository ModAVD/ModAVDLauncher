from pathlib import Path
import hashlib
import sys
import tempfile
import unittest
from unittest.mock import patch


sys.path.insert(0, str(Path(__file__).resolve().parent))
import component_release as release


class ComponentReleaseTests(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.fragments = self.root / "changelog.d"
        self.fragments.mkdir()

    def add(self, name, content):
        (self.fragments / name).write_text(content, encoding="utf-8")

    def test_numeric_version_order_and_tag_filter(self):
        tags = ["v1.9.9", "v1.10.0", "v9.0.0-rc", "ksu-src-2.0.0", "v1.9", "upstream-v25.0.0"]
        self.assertEqual(release.previous_tag("1.11.0", tags), "v1.10.0")
        self.assertIsNone(release.previous_tag("1.3.0", ["upstream-1", "v2.0.0-rc"]))
        for bad in ("v1.11.0", "1.11", "1.11.0\n", "1.10.0", "1.9.99", "01.010.000"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                release.previous_tag(bad, tags)

    def test_first_release_and_only_new_fragments(self):
        self.add("README.md", "Instructions.")
        self.add("prior.fix.md", "旧条目\nOld note\n")
        self.add("z-last.feat.md", "新增乙\nSecond feature\n")
        self.add("a-first.feat.md", "新增甲\nFirst feature\n")
        self.add("drop.remove.md", "不再提供旧功能\nRemove the old feature\n")
        first = release.release_notes(self.fragments, set())
        after = release.release_notes(self.fragments, {"prior.fix.md"})
        self.assertIn("Old note", first)
        self.assertNotIn("Old note", after)
        self.assertNotIn("Instructions", after)
        self.assertLess(after.index("First feature"), after.index("Second feature"))
        self.assertLess(after.index("不再提供旧功能"), after.index("What's new"))
        self.assertIn("### Removed\n\n- Remove the old feature", after)
        self.assertTrue(after.endswith("\n"))
        self.add("invalid.change.md", "缺英文\n")
        with self.assertRaisesRegex(ValueError, "exactly two"):
            release.release_notes(self.fragments, {"prior.fix.md"})

    def test_metadata_writes_exact_lf_checksum(self):
        apk = self.root / "com.modavd.applist_4.apk"
        apk.write_bytes(b"synthetic APK fixture")
        notes = self.root / "release-notes.md"
        self.add("old.fix.md", "旧条目\nOld note\n")
        with patch.object(release, "git", return_value="changelog.d/old.fix.md\0"):
            with patch.object(release, "Path", return_value=self.fragments):
                release.metadata("v1.2.0", apk, notes)
        self.assertEqual(notes.read_text(encoding="utf-8"), "无用户可见改动 / No user-visible changes\n")
        digest = hashlib.sha256(apk.read_bytes()).hexdigest()
        self.assertEqual((self.root / "SHA256SUMS.txt").read_bytes(),
                         f"{digest}  {apk.name}\n".encode("ascii"))

    def test_validate_rejects_nonmain_wrong_sha_version_or_existing_tag(self):
        sha = "a" * 40
        manifest = '''<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            package="com.modavd.applist" android:versionCode="4" android:versionName="1.3.0"/>'''
        with patch.object(release.ET, "parse", return_value=release.ET.ElementTree(release.ET.fromstring(manifest))):
            with patch.object(release, "git", side_effect=[sha, "v1.2.0"]):
                self.assertEqual(release.validate("1.3.0", "refs/heads/main", sha),
                                 ("v1.2.0", "com.modavd.applist_4.apk"))
            with self.assertRaisesRegex(ValueError, "from main"):
                release.validate("1.3.0", "refs/heads/side", sha)
            with patch.object(release, "git", return_value="b" * 40), self.assertRaisesRegex(ValueError, "Checkout"):
                release.validate("1.3.0", "refs/heads/main", sha)
            for version, tag, error in (("1.4.0", "v1.2.0", "versionName"), ("1.3.0", "v1.3.0", "greater")):
                with patch.object(release, "git", side_effect=[sha, tag]), self.assertRaisesRegex(ValueError, error):
                    release.validate(version, "refs/heads/main", sha)


if __name__ == "__main__":
    unittest.main()
