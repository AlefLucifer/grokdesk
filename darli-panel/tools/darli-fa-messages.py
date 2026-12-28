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
from darli_fa.labels import COLO_FA, COUNTRY_FA, POOL_FA  # noqa: E402
from darli_fa.messages import FA_MESSAGES, FA_PATTERNS  # noqa: E402

PANEL = HERE.parent / "packages" / "worker-core" / "src" / "ui" / "panel.html"
POOLS = HERE.parent / "packages" / "worker-core" / "src" / "data" / "pools.ts"
START = "/* ===== Darli faMsg — Persian layer for server messages ===== */"
END = "/* ===== end Darli faMsg ===== */"

# Where kernel-built labels (colos, pool names, Clash group names) reach the screen. The panel's
# display is translated here rather than in pools.ts because those strings are also the *content*
# of the subscription: Persian in the console, upstream bytes in the config the client imports.
LABEL_HOOKS = (
    ("status box", "esc(it[1])", "esc(faLabel(it[1]))"),
    ("node table", "esc(n.coloLabel || n.colo || '-')", "esc(faLabel(n.coloLabel || n.colo || '-'))"),
    ("group pills", "esc(g.name)", "esc(faLabel(g.name))"),
)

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

  /* Node and pool labels arrive from the kernel in Chinese (data/pools.ts builds them). Shown in
     Persian here; the subscription the client imports keeps the upstream text. Longest key first,
     so 优选域名 is not eaten by 优选. */
  var FA_LABELS = {labels};
  function faLabel(s) {{
    if (s == null) return s;
    var v = String(s);
    for (var i = 0; i < FA_LABELS.length; i++) {{
      if (v.indexOf(FA_LABELS[i][0]) >= 0) v = v.split(FA_LABELS[i][0]).join(FA_LABELS[i][1]);
    }}
    return v;
  }}
{end}"""

# Accepts both the upstream body and our own wrapped one, so re-running the pipeline after a merge
# repairs the hook instead of aborting on "unknown shape".
TOAST_RE = re.compile(
    r"(function toast\(msg, isErr\) \{\n\s*var t = \$\('toast'\);\n\s*)"
    r"t\.textContent = (?:faMsg\()?(msg)\)?;"
)


def label_pairs():
    """Chinese → Persian label pairs, driven by the kernel's own data file.

    Reading pools.ts (rather than hardcoding the Chinese forms here) means a colo added
    upstream fails this script with a missing-code message instead of shipping a Chinese label.
    """
    src = POOLS.read_text(encoding="utf-8")
    raw = "".join(re.findall(r"'([^']*)'", re.search(
        r"const COLO_CITY_RAW =([\s\S]*?)\n\n", src).group(1)))
    out = {}
    for item in (x for x in raw.split(",") if len(x) > 3):
        code, city = item[:3], item[3:]
        if code not in COLO_FA:
            raise SystemExit(f"{POOLS.name}: colo {code} ({city}) has no Persian name in darli_fa/labels.py")
        out[city] = COLO_FA[code]
    countries = re.search(r"COUNTRY_NAMES: Record<string, string> = \{([\s\S]*?)\n\}", src)
    for m in re.finditer(r"([A-Z]{2}): '([^']+)'", countries.group(1)):
        if m.group(1) not in COUNTRY_FA:
            raise SystemExit(f"{POOLS.name}: country {m.group(1)} ({m.group(2)}) has no Persian name")
        out.setdefault(m.group(2), COUNTRY_FA[m.group(1)])
    out.update(POOL_FA)
    return sorted(out.items(), key=lambda kv: -len(kv[0]))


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
        labels=json.dumps(label_pairs(), ensure_ascii=False, separators=(",", ":")),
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

    # Label hooks: normalise to the unwrapped form first, so the check below always sees the
    # upstream shape and a drifted anchor is reported instead of silently skipped.
    for where, bare, wrapped in LABEL_HOOKS:
        new = new.replace(wrapped, bare)
        if bare not in new:
            raise SystemExit(f"label anchor for {where} not found in panel.html: {bare}")
        new = new.replace(bare, wrapped, 1)

    PANEL.write_text(new, encoding="utf-8")
    print(f"faMsg wired into toast(): {len(FA_MESSAGES)} exact, {len(FA_PATTERNS)} patterns, "
          f"{len(label_pairs())} labels, {len(LABEL_HOOKS)} render hooks")


if __name__ == "__main__":
    main()
