#!/usr/bin/env python3
"""Second pass of the reference checker: extension-function imports.

`tools/check_refs.py` verifies project symbols. This one catches the class of CI error
where a Compose modifier or layout extension (`padding`, `width`, `align`, …) is used in
a file that never imports it. Any simple name imported somewhere in the project is
assumed to need an import everywhere it is used, unless the file declares it itself.
"""
import os
import re
import sys
from collections import defaultdict

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "java")
IGNORE = {
    "getValue", "setValue", "toLowerCase", "toUpperCase", "string", "color",
    "it", "copy", "toString", "equals", "hashCode", "invoke",
}
CALL = re.compile(r"(?<![\w.])\.?([a-z]\w*)\s*\(")
IMPORT = re.compile(r"^import\s+([\w.]+)(?:\s+as\s+(\w+))?", re.M)
DECL = re.compile(r"(?:fun|val|var)\s+(?:<[^>]+>\s+)?(?:\w+\.)?(\w+)")

files = {}
owner = defaultdict(set)  # simple name -> fq names seen in imports anywhere
for dirpath, _, names in os.walk(ROOT):
    for n in names:
        if not n.endswith(".kt"):
            continue
        p = os.path.join(dirpath, n)
        text = open(p, encoding="utf-8").read()
        imported = set()
        for m in IMPORT.finditer(text):
            simple = m.group(2) or m.group(1).split(".")[-1]
            imported.add(simple)
            owner[simple].add(m.group(1))
        declared = {m.group(1) for m in DECL.finditer(text)}
        pkg = re.search(r"^package\s+([\w.]+)", text, re.M)
        files[p] = (pkg.group(1) if pkg else "", imported, declared, text)

# names that are only ever reachable through an explicit import (androidx/java)
androidx_names = {s for s, fq in owner.items() if any(f.startswith("androidx.") or f.startswith("java.") or f.startswith("kotlin.") for f in fq)}

problems = []
for p, (pkg, imported, declared, text) in files.items():
    # same-package declarations count as available
    same_pkg = set()
    for q, (qpkg, _, qdecl, _) in files.items():
        if qpkg == pkg and q != p:
            same_pkg |= qdecl
    body = IMPORT.sub("", text)
    for m in CALL.finditer(body):
        name = m.group(1)
        if name in IGNORE or name in imported or name in declared or name in same_pkg:
            continue
        if name not in androidx_names:
            continue  # kotlin stdlib / member function we cannot attribute
        line = body[: m.start()].count("\n") + 1
        problems.append(f"{os.path.relpath(p, ROOT)}:{line}: {name}( ) is imported elsewhere but not here")

if problems:
    print("\n".join(sorted(set(problems))))
    print(f"\n{len(set(problems))} potential problem(s)")
    sys.exit(1)
print("extension-import scan clean")
