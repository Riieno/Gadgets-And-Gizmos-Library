"""Synchronize explicitly shared sources without overwriting divergent edits."""

from __future__ import annotations

import argparse
import contextlib
import fnmatch
import hashlib
import json
import os
from pathlib import Path
import re
import tempfile
import time


class SyncConflict(RuntimeError):
    """Both copies changed since their last successful synchronization."""


def contained(root: Path, relative: str) -> Path:
    path = (root / relative).resolve()
    if not path.is_relative_to(root.resolve()):
        raise ValueError(f"Shared source leaves its project: {relative}")
    return path


def replace_text(data: bytes, replacements: dict[str, str], reverse: bool = False) -> bytes:
    text = data.decode("utf-8").replace("\r\n", "\n")
    mapping = {val: key for key, val in replacements.items()} if reverse else replacements
    if mapping:
        pattern = "|".join(re.escape(key) for key in sorted(mapping, key=len, reverse=True))
        text = re.sub(pattern, lambda match: mapping[match.group()], text)
    return text.encode("utf-8")


def digest(data: bytes | None) -> str | None:
    return None if data is None else hashlib.sha256(data).hexdigest()


def json_subset(data: bytes, patterns: list[str]) -> bytes:
    values = json.loads(data)
    if not isinstance(values, dict):
        raise ValueError("Shared JSON entries require an object")
    return (json.dumps({key: val for key, val in values.items()
                        if any(fnmatch.fnmatchcase(key, pattern) for pattern in patterns)},
                       ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8")


def merge_json(data: bytes, original: bytes | None, patterns: list[str]) -> bytes:
    values = {} if original is None else json.loads(original)
    values = {key: val for key, val in values.items()
              if not any(fnmatch.fnmatchcase(key, pattern) for pattern in patterns)}
    values.update(json.loads(data))
    return (json.dumps(values, ensure_ascii=False, indent=2) + "\n").encode("utf-8")


REGION = re.compile(r"(?m)^(?P<start>[ \t]*// Consumer integration: (?P<id>[\w.-]+)[^\n]*\n)"
                    r"(?P<body>.*?)(?P<end>^[ \t]*// End consumer integration: (?P=id)[^\n]*(?:\n|$))", re.S | re.M)


def shared_regions(data: bytes) -> bytes:
    text = data.decode("utf-8")
    matches = list(REGION.finditer(text))
    ids = [match["id"] for match in matches]
    if (len(ids) != len(set(ids)) or len(matches) != len(re.findall(r"(?m)^\s*// Consumer integration: ", text))
            or len(matches) != len(re.findall(r"(?m)^\s*// End consumer integration: ", text))):
        raise ValueError("Consumer integration regions must be unique, paired and non-nested")
    return REGION.sub(lambda match: match["start"] + match["end"], text).encode("utf-8")


def restore_regions(data: bytes, original: bytes | None) -> bytes:
    if original is None:
        if REGION.search(data.decode("utf-8")):
            raise SyncConflict("A new consumer integration source needs an explicit implementation in both projects")
        return data
    shared_regions(original)
    bodies = {match["id"]: match["body"] for match in REGION.finditer(original.decode("utf-8"))}
    ids = {match["id"] for match in REGION.finditer(data.decode("utf-8"))}
    if ids != bodies.keys():
        raise SyncConflict("Consumer integration regions changed; provide both implementations before synchronizing")
    return REGION.sub(lambda match: match["start"] + bodies[match["id"]] + match["end"], data.decode("utf-8")).encode("utf-8")


def mapping_digest(spec: dict) -> str:
    return hashlib.sha256(json.dumps(spec, sort_keys=True, separators=(",", ":")).encode("utf-8")).hexdigest()


def atomic_write(path: Path, data: bytes | None) -> None:
    if data is None:
        path.unlink(missing_ok=True)
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    handle, name = tempfile.mkstemp(prefix=".acc-sync-", dir=path.parent)
    try:
        with os.fdopen(handle, "wb") as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(name, path)
    finally:
        Path(name).unlink(missing_ok=True)


@contextlib.contextmanager
def lock(path: Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a+b") as stream:
        stream.seek(0, 2)
        if stream.tell() == 0:
            stream.write(b"0")
            stream.flush()
        end = time.monotonic() + 120
        while True:
            stream.seek(0)
            try:
                if os.name == "nt":
                    import msvcrt
                    msvcrt.locking(stream.fileno(), msvcrt.LK_NBLCK, 1)
                else:
                    import fcntl
                    fcntl.flock(stream.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
                break
            except OSError:
                if time.monotonic() >= end:
                    raise TimeoutError("Another ACC synchronization is still running")
                time.sleep(0.1)
        try:
            yield
        finally:
            stream.seek(0)
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(stream.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                import fcntl
                fcntl.flock(stream.fileno(), fcntl.LOCK_UN)


def synchronize(manifest_path: Path, dry_run: bool = False, initialize: bool = False) -> list[str]:
    manifest_path = manifest_path.resolve()
    spec = json.loads(manifest_path.read_text(encoding="utf-8"))
    if spec.get("version") != 1:
        raise ValueError("Unsupported source synchronization manifest")
    base = manifest_path.parent
    roots = [(base / spec[key]).resolve() for key in ("left", "right")]
    if any(not root.is_dir() for root in roots):
        raise ValueError("Both ACC source projects must exist before synchronizing")
    state_path = contained(base, spec.get("state", ".acc-sync/state.json"))
    rebaseline = False
    with lock(state_path.with_suffix(".lock")):
        if state_path.exists():
            state = json.loads(state_path.read_text(encoding="utf-8"))
            if state.get("manifest") not in (mapping_digest(spec), digest(manifest_path.read_bytes())):
                # Adopt a changed mapping only when both projects already agree under it
                rebaseline = not initialize
                previous = {}
            else:
                previous = state["files"]
        else:
            previous = {}
        updates: list[tuple[Path, bytes | None]] = []
        results: list[str] = []
        conflicts: list[str] = []
        next_state = {}
        owners: set[Path] = set()
        expected: dict[Path, tuple[tuple[Path, bytes | None], ...]] = {}
        for idx, group in enumerate(spec["groups"]):
            dirs = [contained(root, group[side]) for root, side in zip(roots, ("left", "right"))]
            aliases = group.get("files", {})
            inverse = {right: left for left, right in aliases.items()}
            if len(inverse) != len(aliases):
                raise ValueError("Two source mappings cannot own the same destination")
            prefix = f"{idx}/"
            names = {key[len(prefix):] for key in previous if key.startswith(prefix)}
            for side, directory in enumerate(dirs):
                if directory.exists():
                    names.update(inverse.get(name, name) if side else name for path in directory.rglob("*")
                                 if path.is_file() for name in [path.relative_to(directory).as_posix()])
            for name in sorted(names):
                if not any(fnmatch.fnmatch(name, pattern) for pattern in group.get("include", ["*"])):
                    continue
                if any(fnmatch.fnmatch(name, pattern) for pattern in group.get("exclude", [])):
                    continue
                paths = [contained(dirs[0], name), contained(dirs[1], aliases.get(name, name))]
                for path in paths:
                    if path in owners:
                        raise ValueError(f"Overlapping source mappings own the same path: {path}")
                    owners.add(path)
                original = [path.read_bytes() if path.exists() else None for path in paths]
                replacements = group.get("replace", {})
                binary = group.get("binary", False)
                contents = [data if data is None or binary else replace_text(data, replacements if side else {}, bool(side))
                            for side, data in enumerate(original)]
                json_keys = group.get("json_keys")
                if json_keys:
                    if binary:
                        raise ValueError("JSON entries cannot use a binary source group")
                    if any(data is None for data in original) and prefix + name in previous:
                        raise SyncConflict("Delete shared JSON entries instead of their container: " + name)
                    contents = [None if data is None else json_subset(data, json_keys) for data in contents]
                regions = group.get("consumer_regions", False)
                if regions:
                    contents = [None if data is None else shared_regions(data) for data in contents]
                hashes = [digest(data) for data in contents]
                key = prefix + name
                if hashes[0] == hashes[1]:
                    winner = 0
                elif key not in previous:
                    if hashes[0] is None or hashes[1] is None:
                        winner = 1 if hashes[0] is None else 0
                    else:
                        conflicts.append(name)
                        continue
                    if not previous and not initialize:
                        conflicts.append(name + " (initial synchronization requires --initialize)")
                        continue
                else:
                    changed = [val != previous[key] for val in hashes]
                    if all(changed):
                        conflicts.append(name)
                        continue
                    winner = 0 if changed[0] else 1
                data = contents[winner]
                next_state[key] = digest(data)
                if hashes[0] != hashes[1]:
                    target = 1 - winner
                    output = data if data is None or binary or target == 0 else replace_text(data, replacements)
                    if json_keys and output is not None:
                        target_keys = json_keys if target == 0 else [replace_text(pattern.encode(), replacements).decode() for pattern in json_keys]
                        output = merge_json(output, original[target], target_keys)
                    if regions and output is not None:
                        output = restore_regions(output, original[target])
                    updates.append((paths[target], output))
                    expected[paths[target]] = tuple(zip(paths, original))
                    results.append(f"{'Delete' if output is None else 'Copy'} {name}: {'G&G -> ACC' if winner == 0 else 'ACC -> G&G'}")
        if rebaseline and (conflicts or updates):
            pending = [name.removesuffix(" (initial synchronization requires --initialize)") for name in conflicts]
            raise SyncConflict("The source mapping changed; review it and explicitly reinitialize synchronization:\n"
                               + "\n".join(pending + results))
        if conflicts:
            raise SyncConflict("Conflicting shared sources; neither project was changed:\n" + "\n".join(conflicts))
        if dry_run:
            return results
        backups = {path: dict(expected[path])[path] for path, _ in updates}
        applied: list[Path] = []

        def verify(path: Path) -> None:
            for source, original in expected[path]:
                current = source.read_bytes() if source.exists() else None
                if current != original:
                    raise SyncConflict(f"Source changed during synchronization; pending writes were stopped: {source}")

        for path, _ in updates:
            verify(path)
        try:
            for path, data in updates:
                verify(path)
                atomic_write(path, data)
                applied.append(path)
            state = {"version": 1, "manifest": mapping_digest(spec), "files": next_state}
            atomic_write(state_path, (json.dumps(state, indent=2, sort_keys=True) + "\n").encode("utf-8"))
        except BaseException:
            for path in reversed(applied):
                atomic_write(path, backups[path])
            raise
        return results


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--check", action="store_true", help="Report changes without copying or deleting files")
    parser.add_argument("--initialize", action="store_true", help="Establish the first reviewed synchronization baseline")
    parser.add_argument("--verbose", action="store_true", help="List each copied or deleted source")
    args = parser.parse_args()
    try:
        updates = synchronize(args.manifest, args.check, args.initialize)
    except (ValueError, OSError, RuntimeError) as error:
        parser.exit(1, f"{error}\n")
    print(f"ACC shared sources: {len(updates)} change(s)" + (" pending" if args.check else " synchronized"))
    if args.verbose:
        for update in updates:
            print(update)
    return 1 if args.check and updates else 0


if __name__ == "__main__":
    raise SystemExit(main())
