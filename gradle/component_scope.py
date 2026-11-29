"""Verify a component's reviewed source selection and built archive."""

from __future__ import annotations

import argparse
import fnmatch
import json
from pathlib import Path
import re
import zipfile

from java_sources import mask


def verify(spec_path: Path, archive: Path | None = None) -> None:
    root = spec_path.resolve().parent
    spec = json.loads(spec_path.read_text(encoding="utf-8"))
    types = set()
    assets = set(spec.get("generated_files", []))
    for tree in spec["trees"]:
        base = (root / tree["root"]).resolve()
        if not base.is_relative_to(root):
            raise ValueError("Component scope leaves the project: " + tree["root"])
        expected = set(tree["files"])
        for name in expected:
            if not (base / name).resolve().is_relative_to(base):
                raise ValueError("Component source leaves its tree: " + name)
        actual = {path.relative_to(base).as_posix() for path in base.rglob("*") if path.is_file()}
        additions = {name for name in actual - expected
                     if any(fnmatch.fnmatchcase(name, pattern) for pattern in tree.get("allow", []))}
        extra, missing = actual - expected - additions, expected - actual
        if extra or missing:
            raise ValueError("Component scope differs in " + tree["root"]
                             + "\nUnexpected: " + ", ".join(sorted(extra))
                             + "\nMissing: " + ", ".join(sorted(missing)))
        for name in expected | additions:
            path = base / name
            if not path.resolve().is_relative_to(base):
                raise ValueError("Component source leaves its tree: " + name)
            if path.suffix == ".java":
                code = mask(path.read_text(encoding="utf-8-sig"))
                package = re.search(r"\bpackage\s+([\w.]+);", code)[1].replace(".", "/")
                depth = 0
                for match in re.finditer(r"[{}]|\b(?:class|interface|enum|record)\s+(\w+)", code):
                    if match[0] == "{":
                        depth += 1
                    elif match[0] == "}":
                        depth -= 1
                    elif depth == 0:
                        types.add(package + "/" + match[1])
            if "archive_root" in tree:
                assets.add(tree["archive_root"].rstrip("/") + "/" + name)
    if archive is None:
        return
    renames = spec.get("archive_renames", {})
    assets = {renames.get(name, name) for name in assets}
    with zipfile.ZipFile(archive) as jar:
        missing_types = {name + ".class" for name in types} - set(jar.namelist())
        if missing_types:
            raise ValueError("Selected classes are missing from the component archive: " + ", ".join(sorted(missing_types)))
        for name in jar.namelist():
            if name.endswith(".class") and name[:-6].split("$", 1)[0] not in types:
                raise ValueError("Unselected class in component archive: " + name)
        prefixes = [tree["archive_root"].rstrip("/") + "/" for tree in spec["trees"] if "archive_root" in tree]
        actual = {name for name in jar.namelist() if not name.endswith("/") and any(name.startswith(prefix) for prefix in prefixes)}
        if actual != assets:
            raise ValueError("Component archive assets differ from its reviewed selection"
                             + "\nUnexpected: " + ", ".join(sorted(actual - assets))
                             + "\nMissing: " + ", ".join(sorted(assets - actual)))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("spec", type=Path)
    parser.add_argument("--archive", type=Path)
    args = parser.parse_args()
    try:
        verify(args.spec, args.archive)
    except (ValueError, OSError, zipfile.BadZipFile) as error:
        parser.exit(1, str(error) + "\n")
    print("Component scope verified" + (" in source and archive" if args.archive else " in source"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
