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

if __name__ == "__main__":
    unittest.main()
