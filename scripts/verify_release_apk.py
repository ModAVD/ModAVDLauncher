"""Verify the official launcher APK against the checked-out or archived release sources."""
from __future__ import annotations

import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "com.modavd.applist"
CERT_SHA256 = "d18cca3c1982149349f164d28e02490b2eb694e44d56834fa02a1062eb42e823"


def release_info(root: Path, apk: Path) -> tuple[str, str, str]:
    manifest = ET.parse(root / "launcher/AndroidManifest.xml").getroot()
    android = "{http://schemas.android.com/apk/res/android}"
    code = manifest.get(android + "versionCode", "")
    version = manifest.get(android + "versionName", "")
    if (manifest.get("package") != PACKAGE or not re.fullmatch(r"[1-9][0-9]*", code)
            or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version)):
        raise ValueError("Invalid launcher package, versionCode or versionName in the source manifest")
    expected = f"{PACKAGE}_{code}.apk"
    if apk.name != expected:
        raise ValueError(f"Expected {expected}, got {apk.name}")
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    pin = root / "release" / f"{version}.SHA256SUMS.txt"
    if pin.read_text(encoding="utf-8").splitlines() != [f"{digest}  {expected}"]:
        raise ValueError(f"APK checksum or filename differs from {pin.name}")
    return code, version, digest


def check_signer(output: str) -> None:
    for scheme in ("v2", "v3"):
        if not re.search(rf"^Verified using {scheme} scheme .*: true$", output, re.MULTILINE):
            raise ValueError(f"APK did not verify with {scheme}")
    digests = re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: (.+)$", output, re.MULTILINE)
    if [d.strip().lower() for d in digests] != [CERT_SHA256]:
        raise ValueError("Expected exactly one signer with the ModAVD release certificate")


def check_manifest(badging: str, code: str, version: str) -> None:
    expected = f"package: name='{PACKAGE}' versionCode='{code}' versionName='{version}'"
    if not any(line == expected or line.startswith(expected + " ") for line in badging.splitlines()):
        raise ValueError("APK package or version differs from the source manifest")


def entries(apk: Path) -> dict[str, bytes]:
    # Signing blocks, ZIP timestamps and compression are independent of the app payload.
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        if len(set(names)) != len(names) or not {"AndroidManifest.xml", "classes.dex"}.issubset(names):
            raise ValueError(f"Duplicate entries or missing manifest or DEX in {apk.name}")
        return {name: archive.read(name) for name in names}


def compare_apks(release: Path, built: Path) -> None:
    actual, expected = entries(release), entries(built)
    if actual.keys() != expected.keys():
        raise ValueError(f"APK entry names differ: {sorted(actual.keys() ^ expected.keys())}")
    for name in expected:
        if actual[name] != expected[name]:
            raise ValueError(f"APK entry differs from the local build: {name}")


def verify(apk: Path, sdk: Path) -> None:
    code, version, digest = release_info(ROOT, apk)
    bt = sdk / "build-tools/36.1.0"
    java = Path(os.environ["JAVA_HOME"]) / "bin/java.exe" if os.environ.get("JAVA_HOME") else "java"
    options = dict(encoding="utf-8", errors="replace")
    check_signer(subprocess.check_output(
        [java, "-jar", bt / "lib/apksigner.jar", "verify", "--verbose", "--print-certs",
         "--min-sdk-version", "26", apk], **options))
    check_manifest(subprocess.check_output([bt / "aapt2.exe", "dump", "badging", apk], **options), code, version)
    with tempfile.TemporaryDirectory(prefix="modavd-launcher-") as work:
        subprocess.run(["pwsh", "-NoProfile", "-File", ROOT / "build.ps1",
                        "-SdkRoot", sdk, "-OutDir", work], check=True)
        compare_apks(apk, Path(work) / apk.name)
    print(f"Verified {PACKAGE} {version} ({code}), release certificate and APK entries: {digest}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release-apk", type=Path, required=True)
    parser.add_argument("--sdk-root", type=Path, default=os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT"))
    args = parser.parse_args()
    if not args.sdk_root:
        parser.error("Pass --sdk-root or set ANDROID_HOME")
    try:
        verify(args.release_apk.absolute(), args.sdk_root.resolve())
    except (OSError, ValueError, ET.ParseError, subprocess.CalledProcessError, zipfile.BadZipFile) as exc:
        parser.exit(1, f"Launcher verification failed: {exc}\n")
