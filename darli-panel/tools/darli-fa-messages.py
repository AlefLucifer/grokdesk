#!/usr/bin/env python3
"""Adds the Persian server-message layer to the control console.

The kernel (packages/worker-core/src/**) builds user-facing errors in Chinese. Translating them at
the source would touch thirty upstream files and turn every merge into a conflict, so the fork
intercepts them at the one place they become visible: `toast()` in panel.html.

    python3 tools/darli-fa-messages.py        # run after tools/darli-fa-panel.py

Idempotent: the generated block is delimited, so a re-run replaces it. Both injections abort
without writing if the upstream shape of toast() changes — a silent no-op is worse than an error.
"""
import json
import pathlib
import re
import sys

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE / "tools"))
from darli_fa.messages import FA_MESSAGES, FA_PATTERNS  # noqa: E402

PANEL = HERE.parent / "packages" / "worker-core" / "src" / "ui" / "panel.html"
START = "/* ===== Darli faMsg — Persian layer for server messages ===== */"
END = "/* ===== end Darli faMsg ===== */"

BLOCK = """
{start}
  var FA_MSG_EXACT = {exact};
  var FA_MSG_RULES = {rules};

  /* Server text arrives in upstream Chinese while the console is Persian. Every message the panel
     shows goes through toast(), so this one hook covers the whole surface — no upstream edit, no
     merge conflict, and the original string is kept for anything we have not translated yet. */
  function faMsg(s) {{
    if (s == null) return s;
    var t = String(s).replace(/\\s+/g, " ").trim();
    if (Object.prototype.hasOwnProperty.call(FA_MSG_EXACT, t)) return FA_MSG_EXACT[t];
    for (var i = 0; i < FA_MSG_RULES.length; i++) {{
      if (FA_MSG_RULES[i][0].test(t)) return t.replace(FA_MSG_RULES[i][0], FA_MSG_RULES[i][1]);
    }}
    return s;
  }}
{end}"""

# Accepts both the upstream body and our own wrapped one, so re-running the pipeline after a merge
# repairs the hook instead of aborting on "unknown shape".
TOAST_RE = re.compile(
    r"(function toast\(msg, isErr\) \{\n\s*var t = \$\('toast'\);\n\s*)"
    r"t\.textContent = (?:faMsg\()?(msg)\)?;"
)


def js_pattern(source: str) -> str:
    """Python regex → JS literal. `{}` marks an upstream `${interpolation}`."""
    body = source.replace("{}", r"[\s\S]*?").replace("/", "\\/")
    return "/" + body + "/"


def build_block() -> str:
    exact = {" ".join(zh.split()): fa for zh, fa in FA_MESSAGES}
    rules = ",".join(
        "[%s, %s]" % (js_pattern(pat), json.dumps(rep, ensure_ascii=False))
        for pat, rep in FA_PATTERNS
    )
    return BLOCK.format(
        start=START, end=END,
        # compact JSON: the block lives inside a shipped HTML file, and one-line-per-entry made
        # every re-run of the pipeline grow the file by the table size
        exact=json.dumps(exact, ensure_ascii=False, separators=(",", ":")),
        rules="[" + rules + "]",
    )


def main() -> None:
    src = PANEL.read_text(encoding="utf-8")
    # Drop every previously generated block (loop: legacy runs may have left more than one, and a
    # marker worded slightly differently must not survive as an orphan table).
    stale = re.compile(r"\n[ \t]*/\* ===== Darli faMsg[\s\S]*?end Darli faMsg ===== \*/[ \t]*\n")
    while stale.search(src):
        src = stale.sub("\n", src)
    src = re.sub(r"\n[ \t]*\n(?=\s*function toast\()", "\n", src)

    anchor = re.search(r"\n(\s*)function toast\(msg, isErr\) \{", src)
    if not anchor:
        raise SystemExit("toast() not found in panel.html — refusing to write")
    indent = anchor.group(1)
    body = build_block().strip("\n")          # one leading \n only: the anchor already consumed one
    block = "\n" + "\n".join((indent + line) if line.strip() else line for line in body.split("\n"))
    src = src[:anchor.start()] + block + src[anchor.start():]

    new, n = TOAST_RE.subn(r"\1t.textContent = faMsg(msg);", src, count=1)
    if n == 0:
        raise SystemExit("toast body shape unknown — faMsg not wired, nothing written")
    PANEL.write_text(new, encoding="utf-8")
    print(f"faMsg wired into toast(): {len(FA_MESSAGES)} exact, {len(FA_PATTERNS)} patterns")


if __name__ == "__main__":
    main()
