"""Generate public Launcher metadata for an already validated release tag."""

from __future__ import annotations

import argparse
import hashlib
from pathlib import Path
import re
import subprocess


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
    parser.add_argument("--previous", default="")
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--notes", required=True, type=Path)
    args = parser.parse_args()
    try:
        previous = args.previous
        if previous and (not previous.startswith("v") or not VERSION.fullmatch(previous[1:])):
            raise ValueError("--previous must be empty or a numeric vX.Y.Z tag")
        if not re.fullmatch(r"com\.modavd\.applist_[1-9][0-9]*\.apk", args.apk.name):
            raise ValueError("Invalid launcher APK name")
        metadata(previous, args.apk, args.notes)
    except (ValueError, OSError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"Launcher release validation failed: {exc}\n")


if __name__ == "__main__":
    main()
