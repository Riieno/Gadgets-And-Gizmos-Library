"""Inspect Java source boundaries without loading optional implementation types."""

from __future__ import annotations

import re


def mask(source: str) -> str:
    pattern = r'"""[\s\S]*?"""|/\*[\s\S]*?\*/|//[^\n]*|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
    return re.sub(pattern, lambda match: re.sub(r"[^\n]", " ", match.group()), source)


def members(source: str) -> list[tuple[int, int, str, str]]:
    code = mask(source)
    declaration = re.search(r"\b(?:class|interface|enum|record)\s+\w+", code)
    if declaration is None:
        return []
    body = code.index("{", declaration.end())
    depth = 1
    start = body + 1
    result = []
    kind = "field"
    name = ""
    for idx in range(body + 1, len(code)):
        char = code[idx]
        if char == "{" and depth == 1:
            header = code[start:idx]
            nested = re.search(r"\b(?:class|interface|enum|record)\s+(\w+)", header)
            if nested:
                kind, name = "type", nested[1]
            elif "=" not in header:
                calls = list(re.finditer(r"\b(\w+)\s*\(", header))
                kind, name = ("method", calls[-1][1]) if calls else ("initializer", "static")
            else:
                kind = "field"
        if char == "{":
            depth += 1
        elif char == "}":
            depth -= 1
            if depth == 1 and kind != "field":
                result.append((start, idx + 1, kind, name))
                start, kind, name = idx + 1, "field", ""
            if depth == 0:
                break
        elif char == ";" and depth == 1:
            header = code[start:idx]
            field = re.search(r"\b(\w+)\s*(?:=|$)", header)
            result.append((start, idx + 1, "field", field[1] if field else "field"))
            start, kind, name = idx + 1, "field", ""
    return result


def trim_imports(source: str) -> str:
    code = mask(source)
    imports = list(re.finditer(r"(?m)^import\s+(?:static\s+)?([\w.*]+);[^\n]*(?:\n|$)", code))
    body = re.sub(r"(?m)^import[^\n]*", "", code)
    used = set(re.findall(r"\b\w+\b", body))
    for match in reversed(imports):
        name = match[1].rsplit(".", 1)[-1]
        if name != "*" and name not in used:
            source = source[:match.start()] + source[match.end():]
    return source


def closing(code: str, start: int, opening: str, close: str) -> int:
    depth = 0
    for idx in range(start, len(code)):
        if code[idx] == opening:
            depth += 1
        elif code[idx] == close:
            depth -= 1
            if depth == 0:
                return idx + 1
    raise ValueError("Unclosed Java source boundary")


def if_statements(source: str):
    code = mask(source)
    for match in re.finditer(r"\bif\s*\(", code):
        end = closing(code, code.index("(", match.start()), "(", ")")
        body = end
        while code[body].isspace():
            body += 1
        if code[body] == "{":
            finish = closing(code, body, "{", "}")
        else:
            finish = body
            while finish < len(code):
                char = code[finish]
                if char == ";":
                    finish += 1
                    break
                if char in "({[":
                    finish = closing(code, finish, char, dict(zip("({[", ")}]"))[char])
                else:
                    finish += 1
        yield match.start(), finish, code[match.start():end], code[body:finish]
