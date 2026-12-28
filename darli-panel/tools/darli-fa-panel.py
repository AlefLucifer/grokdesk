#!/usr/bin/env python3
"""Translates the Pages control console into Persian, in place and reproducibly.

    python3 tools/darli-fa-panel.py            # rewrite packages/worker-core/src/ui/panel.html
    python3 tools/darli-fa-panel.py --check    # report leftovers only (CI gate)

Why in place here, while the desktop UI (packages/ui) uses a runtime overlay: the Pages control
bundle is a single `_worker.js` and panel.html is inlined into it at build time (gen-panel.mjs),
so the browser never receives a second file we could attach a translator to.

Keys are whitespace-normalised, so a sentence that HTML wraps over three indented lines still
matches. Re-run after every upstream merge: it re-translates and lists anything still Chinese.
"""
import argparse
import pathlib
import re
import sys

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

from darli_fa import FA, RULES, KEEP  # noqa: E402

UI = "packages/worker-core/src/ui/panel.html"
CJK = re.compile(r"[\u3400-\u9fff\u3000-\u303F\uFF00-\uFFEF]")
ATTRS = ("placeholder", "title", "aria-label", "data-tip", "alt", "value")

RTL_CSS = """
  /* ===== دارلی — لایهٔ راست‌به‌چپ =====
     The console was authored left-to-right, so RTL is layered on as a stylesheet block rather
     than rewriting hundreds of rules. Monospace/config samples deliberately stay LTR: hostnames,
     YAML and URLs must remain copy-pasteable. */
  html[dir="rtl"] body { font-family: "Vazirmatn", "Noto Sans Arabic", "Segoe UI", Tahoma, sans-serif; letter-spacing: 0; }
  html[dir="rtl"] .top, html[dir="rtl"] .top-left, html[dir="rtl"] nav.tabs,
  html[dir="rtl"] .card-head, html[dir="rtl"] .row, html[dir="rtl"] .actions,
  html[dir="rtl"] .stat-row, html[dir="rtl"] .grid-2, html[dir="rtl"] .grid-3,
  html[dir="rtl"] .flex-row, html[dir="rtl"] .head-row, html[dir="rtl"] .sub { flex-direction: row-reverse; }
  html[dir="rtl"] input[type="text"], html[dir="rtl"] input[type="password"],
  html[dir="rtl"] input[type="number"], html[dir="rtl"] input[type="url"],
  html[dir="rtl"] select, html[dir="rtl"] textarea { text-align: right; }
  html[dir="rtl"] input[type="checkbox"], html[dir="rtl"] input[type="radio"] { direction: ltr; }
  html[dir="rtl"] .mono, html[dir="rtl"] code, html[dir="rtl"] pre, html[dir="rtl"] table,
  html[dir="rtl"] .url, html[dir="rtl"] .sub-url { direction: ltr; text-align: left; unicode-bidi: embed; }
  html[dir="rtl"] h1, html[dir="rtl"] h2, html[dir="rtl"] h3, html[dir="rtl"] p,
  html[dir="rtl"] label, html[dir="rtl"] li, html[dir="rtl"] td, html[dir="rtl"] th,
  html[dir="rtl"] .hint, html[dir="rtl"] .warn, html[dir="rtl"] .muted { unicode-bidi: plaintext; }
"""


def translate(text: str):
    key = " ".join(text.split())
    if not key or not CJK.search(key):
        return None
    if key in FA:
        return FA[key]
    for pat, rep in RULES:
        if pat.match(key):
            return pat.sub(rep, key)
    return None


FAMSG = re.compile(r"/\* ===== Darli faMsg [\s\S]*?end Darli faMsg ===== \*/")


def blocked(src, pos, blocks):
    return any(a <= pos < b for a, b in blocks)


def markup_spans(src):
    """Every visible text node and label attribute in the markup part."""
    blocks = [(m.start(), m.end()) for m in re.finditer(
        r"<style[\s\S]*?</style>|<script[\s\S]*?</script>|<!--[\s\S]*?-->|<svg[\s\S]*?</svg>", src)]
    spans = []
    for m in re.finditer(r">([^<>]+)<", src):
        if not blocked(src, m.start(1), blocks):
            spans.append((m.start(1), m.end(1), m.group(1)))
    for attr in ATTRS:
        for m in re.finditer('%s="([^"]*)"' % attr, src):
            if not blocked(src, m.start(1), blocks):
                spans.append((m.start(1), m.end(1), m.group(1)))
    # <title> is excluded above (it delimits a block), but it is the most visible string of all
    for m in re.finditer(r"<title[^>]*>([\s\S]*?)</title>", src):
        spans.append((m.start(1), m.end(1), m.group(1)))
    return spans


def js_spans(src):
    """String literals in the inline script, comments excluded.

    Hand-rolled instead of a regex: the file nests quotes inside template literals, and a naive
    pattern silently mis-pairs them and corrupts code.
    """
    spans = []
    i, n = 0, len(src)
    while i < n:
        c = src[i]
        if c == "/" and src[i + 1:i + 2] == "/":
            j = src.find("\n", i)
            i = n if j < 0 else j
            continue
        if c == "/" and src[i + 1:i + 2] == "*":
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
            continue
        if c in "\"'":
            j = i + 1
            while j < n and src[j] != c:
                if src[j] == "\\":
                    j += 2
                    continue
                if src[j] == "\n":
                    break
                j += 1
            if j < n and src[j] == c:
                spans.append((i + 1, j, src[i + 1:j]))
            i = j + 1
            continue
        if c == "`":
            # Emit the *static chunks* of a template literal, split at every ${…}. A label like
            # `请求失败 (HTTP ${res.status})` would otherwise stay Chinese forever, because the whole
            # literal is not a dictionary key.
            depth, j = 0, i + 1
            chunk = i + 1
            closed = False
            while j < n:
                if src[j] == "\\":
                    j += 2
                    continue
                if src[j] == "$" and src[j + 1:j + 2] == "{":
                    if j > chunk:
                        spans.append((chunk, j, src[chunk:j]))
                    depth += 1
                    j += 2
                    continue
                if depth:
                    depth += src[j] == "{"
                    depth -= src[j] == "}"
                    if depth == 0:
                        chunk = j + 1
                    j += 1
                    continue
                if src[j] == "`":
                    if j > chunk:
                        spans.append((chunk, j, src[chunk:j]))
                    closed = True
                    break
                j += 1
            if not closed:                      # unterminated literal: don't trust this region
                i += 1
                continue
            i = j + 1
            continue
        i += 1
    return spans


def offset(spans, at):
    return [(a + at, b + at, t) for a, b, t in spans]


def pad_left(src, i) -> bool:
    """True when the character before position i is visible text (so Persian needs a space).

    Chinese runs its clauses together without spaces, and the panel's markup leans on inline tags
    (<b>, <code>) in the middle of a sentence. Transplanting a Persian phrase into one of those
    slots glues it to the neighbouring words unless we pad across the tag.
    """
    j = i - 1
    while j >= 0:
        if src[j] == ">" and src.rfind("<", 0, j) != -1:
            j = src.rfind("<", 0, j) - 1
            continue
        if src[j].isspace():
            return False
        return True
    return False


def pad_right(src, i) -> bool:
    j = i
    n = len(src)
    while j < n:
        if src[j] == "<":
            k = src.find(">", j)
            if k < 0:
                return False
            j = k + 1
            continue
        if src[j].isspace():
            return False
        return True
    return False


def apply(src, spans, leftovers):
    out, last = [], 0
    for a, b, text in sorted(set(spans)):
        if a < last:
            continue
        if " ".join(text.split()) in KEEP:      # literal config samples must survive verbatim
            continue
        tr = translate(text)
        if tr is None:
            if CJK.search(text):
                key = " ".join(text.split())
                leftovers[key] = leftovers.get(key, 0) + 1
            continue
        lead = re.match(r"\s*", text).group(0)      # keep the original indent so diffs stay readable
        multiline = "\n" in text
        body = " ".join(tr.split())          # upstream copy style forbids doubled spaces
        emitted = "".join(out[-1:]) if out else ""
        tail = re.sub(r"<[^>]+>$", "", emitted)
        if pad_left(src, a) and not tail.endswith(" "):
            body = " " + body
        if pad_right(src, b) and not src[b:b + 1].isspace():
            body = body + " "
        out.append(src[last:a])
        out.append((lead if multiline else "") + body)
        last = b
    out.append(src[last:])
    return "".join(out)


def rtl_layer(src):
    src = re.sub(r"<html[^>]*>", '<html lang="fa" dir="rtl">', src, count=1)
    if "Vazirmatn" not in src.split("</style>")[0]:
        src = re.sub(r"font-family:\s*-apple-system[^;]*;",
                     'font-family: "Vazirmatn", "Noto Sans Arabic", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", sans-serif;',
                     src, count=1)
    if "لایهٔ راست‌به‌چپ" not in src:
        cut = src.find("</style>")
        if cut < 0:
            raise SystemExit("no </style> found — refusing to write")
        src = src[:cut] + RTL_CSS + src[cut:]
    return src


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--root", default=".")
    args = ap.parse_args()
    path = pathlib.Path(args.root).resolve() / UI
    src = path.read_text(encoding="utf-8")

    # The console has two inline scripts (theme bootstrap + app) surrounded by markup, so walk
    # script interiors and markup gaps separately — a flat scan would read HTML as JS.
    blocks = [(m.start(1), m.end(1)) for m in re.finditer(r"<script[^>]*>([\s\S]*?)</script>", src)]
    spans, gaps, pos = [], [], 0
    for a, b in blocks:
        gaps.append((pos, a))
        pos = b
    gaps.append((pos, len(src)))
    # the injected faMsg table deliberately contains upstream Chinese keys — skip that region
    famsg = [(m.start(), m.end()) for m in FAMSG.finditer(src)]
    for a, b in gaps:
        spans += offset(markup_spans(src[a:b]), a)
    for a, b in blocks:
        spans += [(x + a, y + a, t) for x, y, t in js_spans(src[a:b])
                  if not any(fa <= x + a < fb for fa, fb in famsg)]
    leftovers = {}
    out = rtl_layer(apply(src, spans, leftovers))

    if args.check:
        print(f"untranslated visible strings: {len(leftovers)}")
        for k in sorted(leftovers, key=lambda x: -len(x))[:40]:
            print("  -", k[:130])
        sys.exit(1 if leftovers else 0)

    path.write_text(out, encoding="utf-8")
    print(f"remaining untranslated visible strings: {len(leftovers)}")
    for k in sorted(leftovers, key=lambda x: -len(x))[:30]:
        print("  -", k[:120])


if __name__ == "__main__":
    main()
