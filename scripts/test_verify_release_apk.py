from pathlib import Path
import hashlib
import sys
import tempfile
import unittest
import zipfile


sys.path.insert(0, str(Path(__file__).resolve().parent))
import verify_release_apk as verify


class ReleaseChecks(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def test_release_pin(self):
        (self.root / "launcher").mkdir()
        (self.root / "release").mkdir()
        manifest = self.root / "launcher/AndroidManifest.xml"
        xml = ('<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
               'package="com.modavd.applist" android:versionCode="12" android:versionName="2.1.4"/>')
        manifest.write_text(xml, encoding="utf-8")
        apk = self.root / "com.modavd.applist_12.apk"
        apk.write_bytes(b"release")
        digest = hashlib.sha256(apk.read_bytes()).hexdigest()
        pin = self.root / "release/2.1.4.SHA256SUMS.txt"
        line = f"{digest}  {apk.name}\n"
        pin.write_text(line, encoding="utf-8")
        self.assertEqual(verify.release_info(self.root, apk), ("12", "2.1.4", digest))
        with self.assertRaises(ValueError):
            verify.release_info(self.root, apk.with_name("other.apk"))
        for bad in [line + line, line.replace(apk.name, "other.apk"), line.replace(digest, "0" * 64)]:
            pin.write_text(bad, encoding="utf-8")
            with self.assertRaises(ValueError):
                verify.release_info(self.root, apk)
        pin.write_text(line, encoding="utf-8")
        manifest.write_text(xml.replace("com.modavd.applist", "another.app"), encoding="utf-8")
        with self.assertRaises(ValueError):
            verify.release_info(self.root, apk)


    def test_release_asset_checksum_and_candidate(self):
        (self.root / "launcher").mkdir()
        (self.root / "launcher/AndroidManifest.xml").write_text(
            '<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
            'package="com.modavd.applist" android:versionCode="4" android:versionName="1.3.0"/>',
            encoding="utf-8")
        apk = self.root / "com.modavd.applist_4.apk"
        apk.write_bytes(b"candidate")
        self.assertEqual(verify.release_info(self.root, apk, candidate=True)[:2], ("4", "1.3.0"))
        with self.assertRaises(ValueError):
            verify.release_info(self.root, apk.with_name("wrong.apk"), candidate=True)
        checksums = self.root / "SHA256SUMS.txt"
        checksums.write_text(f"{hashlib.sha256(apk.read_bytes()).hexdigest()}  {apk.name}\n", encoding="utf-8")
        self.assertEqual(verify.release_info(self.root, apk, checksums)[:2], ("4", "1.3.0"))
        apk.write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "checksum"):
            verify.release_info(self.root, apk, checksums)

    def test_package_and_versions(self):
        good = "package: name='com.modavd.applist' versionCode='2' versionName='1.1.0' compileSdkVersion='36'"
        verify.check_manifest(good, "2", "1.1.0")
        for bad in ["", good.replace("applist", "other"), good.replace("'2'", "'20'"),
                    good.replace("1.1.0", "1.1.1")]:
            with self.assertRaises(ValueError):
                verify.check_manifest(bad, "2", "1.1.0")

    def test_signing_schemes_and_certificate(self):
        signer = "Signer #1 certificate SHA-256 digest: " + verify.CERT_SHA256
        good = ("Verified using v2 scheme (APK Signature Scheme v2): true\n"
                "Verified using v3 scheme (APK Signature Scheme v3): true\n" + signer + "\n")
        verify.check_signer(good)
        for bad in [good.replace(verify.CERT_SHA256, "0" * 64), good.replace(signer, ""),
                    good + signer.replace("#1", "#2"), good.replace("v2", "v1"), good.replace("v3", "v3.1")]:
            with self.assertRaises(ValueError):
                verify.check_signer(bad)

    def test_payloads(self):
        release, built = self.root / "release.apk", self.root / "built.apk"
        files = {"AndroidManifest.xml": b"manifest", "resources.arsc": b"res", "classes.dex": b"dex"}
        with zipfile.ZipFile(release, "w") as archive:
            for name, data in files.items():
                archive.writestr(zipfile.ZipInfo(name, (2024, 1, 1, 0, 0, 0)), data)
        with zipfile.ZipFile(built, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for name, data in reversed(files.items()):
                archive.writestr(name, data)
        verify.compare_apks(release, built)
        for bad in [{**files, "classes.dex": b"changed"}, {**files, "extra.dex": b"extra"},
                    {n: b for n, b in files.items() if n != "resources.arsc"}]:
            with zipfile.ZipFile(built, "w") as archive:
                for name, data in bad.items():
                    archive.writestr(name, data)
            with self.assertRaises(ValueError):
                verify.compare_apks(release, built)
        with zipfile.ZipFile(release, "a") as archive, self.assertWarns(UserWarning):
            archive.writestr("classes.dex", b"dex")
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            verify.compare_apks(release, built)


if __name__ == "__main__":
    unittest.main()
