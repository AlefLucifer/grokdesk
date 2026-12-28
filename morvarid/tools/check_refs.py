#!/usr/bin/env python3
"""Poor-man's cross-file reference checker for the Morvarid Kotlin sources.

There is no Android SDK in this sandbox, so `kotlinc` cannot compile the app. This
script catches the two most common failure classes CI reports:

  * a project symbol used in a file that neither declares it, imports it, nor shares
    its package;
  * a `vm.`/`repo.`-style member call that no class declares (best effort, name based).

Usage: python3 tools/check_refs.py
"""
import os
import re
import sys
from collections import defaultdict

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "java")

DECL = re.compile(
    r"^(?:@\w+(?:\([^)]*\))?\s*)*"
    r"(?:public\s+|internal\s+|private\s+|abstract\s+|open\s+|sealed\s+|data\s+|value\s+|fun\s+)?"
    r"(?:class|interface|object|enum class|annotation class)\s+(\w+)"
    r"|^(?:@\w+(?:\([^)]*\))?\s*)*(?:private\s+|internal\s+|public\s+)?fun\s+(?:<[^>]+>\s+)?(?:\w+\.)?(\w+)"
    r"|^(?:@\w+(?:\([^)]*\))?\s*)*(?:private\s+|internal\s+|public\s+)?(?:val|var)\s+(\w+)",
    re.M,
)
CALL = re.compile(r"\b([A-Z][A-Za-z0-9_]*)\s*\(")
MEMBER = re.compile(r"\b(?:vm|container|repository|repo)\.([a-zA-Z_]\w*)")


def package_of(text):
    m = re.search(r"^package\s+([\w.]+)", text, re.M)
    return m.group(1) if m else ""


def imported_names(text):
    names = set()
    for m in re.finditer(r"^import\s+([\w.]+)(?:\s+as\s+(\w+))?", text, re.M):
        names.add(m.group(2) or m.group(1).split(".")[-1])
    return names


def main():
    files = {}
    decl_by_name = defaultdict(set)  # symbol -> set of packages declaring it
    members = defaultdict(set)       # receiver type guess -> member names (unused, name set)
    all_member_names = set()
    for dirpath, _, names in os.walk(ROOT):
        for n in names:
            if not n.endswith(".kt"):
                continue
            p = os.path.join(dirpath, n)
            text = open(p, encoding="utf-8").read()
            pkg = package_of(text)
            local = set()
            for m in DECL.finditer(text):
                sym = m.group(1) or m.group(2) or m.group(3)
                if sym:
                    local.add(sym)
                    decl_by_name[sym].add(pkg)
            
            files[p] = (pkg, local, imported_names(text), text)

    problems = []

    # 1. cross-file symbol resolution
    for p, (pkg, local, imports, text) in files.items():
        # strip declarations of the file's own symbols from usage scan noise
        for m in CALL.finditer(text):
            sym = m.group(1)
            if sym in local:
                continue
            pkgs = decl_by_name.get(sym)
            if not pkgs:
                continue  # androidx / stdlib / material3 — cannot verify here
            if pkg in pkgs:
                continue
            if sym in imports:
                continue
            line = text[: m.start()].count("\n") + 1
            problems.append(f"{os.path.relpath(p, ROOT)}:{line}: {sym} used but not imported (declared in {sorted(pkgs)})")

    # 2. member calls on the view model / container: make sure somebody declares them
    declared_members = set()
    for p, (pkg, local, imports, text) in files.items():
        for m in re.finditer(r"^\s*(?:@\w+\s+)?(?:suspend\s+|private\s+|internal\s+|protected\s+|open\s+|override\s+)*"
                             r"(?:fun|val|var)\s+(?:<[^>]+>\s+)?(?:\w+\.)?(\w+)", text, re.M):
            declared_members.add(m.group(1))
    for p, (pkg, local, imports, text) in files.items():
        body = re.sub(r"^import[^\n]*$", "", text, flags=re.M)
        for m in MEMBER.finditer(body):
            name = m.group(1)
            if name not in declared_members:
                line = text[: m.start()].count("\n") + 1
                problems.append(f"{os.path.relpath(p, ROOT)}:{line}: .{name} never declared anywhere")

    if problems:
        print("\n".join(sorted(set(problems))))
        print(f"\n{len(set(problems))} potential problem(s)")
        return 1
    print("reference scan clean")
    return 0


if __name__ == "__main__":
    sys.exit(main())
