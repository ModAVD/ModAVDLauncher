"""Validate launcher release inputs and generate the public metadata locally."""

from __future__ import annotations

import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET


VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+")
FRAGMENT = re.compile(r"[a-z0-9][a-z0-9_-]*\.(feat|fix|change|remove)\.md")
ANDROID = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "com.modavd.applist"
SECTIONS = (
    ("feat", "新增", "Added"),
    ("fix", "修复", "Fixed"),
    ("change", "变更", "Changed"),
    ("remove", "移除", "Removed"),
)


def git(*args: str) -> str:
    return subprocess.check_output(["git", *args], encoding="utf-8")


def version_key(version: str) -> tuple[int, ...]:
    return tuple(map(int, version.split(".")))


def previous_tag(version: str, tags: list[str]) -> str | None:
    if VERSION.fullmatch(version) is None:
        raise ValueError("version must be X.Y.Z without a v prefix")
    candidates = [tag for tag in tags if tag.startswith("v") and VERSION.fullmatch(tag[1:])]
    previous = max(candidates, key=lambda tag: (version_key(tag[1:]), tag), default=None)
    if previous is not None and version_key(version) <= version_key(previous[1:]):
        raise ValueError(f"v{version} must be greater than {previous}")
    return previous


def validate(version: str, ref: str, sha: str) -> tuple[str | None, str]:
    if ref != "refs/heads/main":
        raise ValueError("Dispatch the release from main")
    if git("rev-parse", "HEAD").strip() != sha:
        raise ValueError("Checkout does not match the main commit that triggered this run")
    previous = previous_tag(version, git("tag", "--list").splitlines())
    manifest = ET.parse("launcher/AndroidManifest.xml").getroot()
    code = manifest.get(ANDROID + "versionCode", "")
    if manifest.get("package") != PACKAGE or re.fullmatch(r"[1-9][0-9]*", code) is None:
        raise ValueError("Invalid launcher package or versionCode")
    if manifest.get(ANDROID + "versionName") != version:
        raise ValueError("Manifest versionName differs from the requested version")
    return previous, f"{PACKAGE}_{code}.apk"


def release_notes(folder: Path, previous_names: set[str]) -> str:
    grouped: dict[str, list[tuple[str, str]]] = {kind: [] for kind, _, _ in SECTIONS}
    for path in sorted(folder.iterdir(), key=lambda item: item.name.encode("utf-8")):
        if path.name in previous_names or path.name == "README.md":
            continue
        match = FRAGMENT.fullmatch(path.name)
        if match is None:
            continue
        lines = path.read_text(encoding="utf-8").splitlines()
        if len(lines) != 2 or any(not line.strip() or "--" in line for line in lines):
            raise ValueError(f"{path.name} must contain exactly two nonempty release-note lines")
        grouped[match[1]].append(tuple(line.strip() for line in lines))

    if not any(grouped.values()):
        return "无用户可见改动 / No user-visible changes\n"

    sections: list[str] = []
    for index, label in enumerate(("更新内容", "What's new")):
        sections.append(f"## {label}\n")
        for kind, zh, en in SECTIONS:
            if grouped[kind]:
                sections.append(f"### {zh if index == 0 else en}\n")
                sections.extend(f"- {lines[index]}" for lines in grouped[kind])
                sections.append("")
    return "\n".join(sections).rstrip() + "\n"


def metadata(previous: str | None, apk: Path, notes: Path) -> None:
    if not apk.is_file() or apk.stat().st_size == 0:
        raise ValueError("Expected the nonempty APK from the signing job")
    previous_names = (
        {path.removeprefix("changelog.d/") for path in
         git("ls-tree", "-r", "--name-only", "-z", previous, "--", "changelog.d").rstrip("\0").split("\0")}
        if previous is not None else set()
    )
    notes.write_bytes(release_notes(Path("changelog.d"), previous_names).encode("utf-8"))
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    apk.with_name("SHA256SUMS.txt").write_bytes(f"{digest}  {apk.name}\n".encode("ascii"))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("validate", "metadata"))
    parser.add_argument("--version", required=True)
    parser.add_argument("--ref", required=True)
    parser.add_argument("--sha", required=True)
    parser.add_argument("--github-output", type=Path)
    parser.add_argument("--artifacts", type=Path)
    parser.add_argument("--notes", type=Path)
    args = parser.parse_args()
    try:
        previous, name = validate(args.version, args.ref, args.sha)
        if args.command == "validate":
            if args.github_output is None:
                parser.error("validate requires --github-output")
            with args.github_output.open("a", encoding="utf-8", newline="\n") as out:
                out.write(f"apk={name}\n")
        else:
            if args.artifacts is None or args.notes is None:
                parser.error("metadata requires --artifacts and --notes")
            metadata(previous, args.artifacts / name, args.notes)
    except (ValueError, OSError, ET.ParseError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"Launcher release validation failed: {exc}\n")


if __name__ == "__main__":
    main()
