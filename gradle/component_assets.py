"""Resolve only the owning component's explicit assets and model dependencies."""

from __future__ import annotations

import json
from pathlib import Path


def dependencies(root: Path, namespace: str, seeds: list[str]) -> set[str]:
    root = root.resolve()
    found: set[str] = set()
    pending = list(seeds)

    def strings(value):
        if isinstance(value, str):
            yield value
        elif isinstance(value, dict):
            for child in value.values():
                yield from strings(child)
        elif isinstance(value, list):
            for child in value:
                yield from strings(child)

    while pending:
        name = pending.pop()
        path = (root / name).resolve()
        if not path.is_relative_to(root):
            raise ValueError("Component asset leaves its namespace: " + name)
        if name in found or not path.is_file():
            continue
        found.add(name)
        if path.with_name(path.name + ".mcmeta").is_file():
            pending.append(name + ".mcmeta")
        if path.suffix != ".json":
            continue
        for value in strings(json.loads(path.read_text(encoding="utf-8"))):
            if not value.startswith(namespace + ":"):
                continue
            relative = value.split(":", 1)[1]
            pending.extend((relative, "models/" + relative + ".json", "textures/" + relative + ".png"))
    return found
