#!/usr/bin/env python3
"""Turns a CFPilot checkout into the Darli Panel fork — run it after every upstream sync.

    python3 tools/darli_rebrand.py [--root .]

What it does, and what it deliberately does not:

  does   – rewrites display text "CFPilot" -> "Darli", renames the @cfpilot/* workspace scope,
           restates the package identity, recolours the brand palette, swaps the inline favicon
           plate colour, drops a Darli banner into README.md and writes DARLI-NOTICE.md
  keeps  – LICENSE (AGPL-3.0, untouched), upstream copyright lines, functional identifiers
           (cfpilot.theme localStorage keys, cfpilot-mesh-* service/tunnel names, the
           CFPilot* TypeScript bridge types), and .release-notes/** (that is upstream history)

Rationale for keeping functional identifiers: they are persisted in user databases, Windows
service managers and KV namespaces. A cosmetic rename would orphan every existing deployment.
"""
import argparse
import pathlib
import re
import sys

HEX_MAP = {
    "#142D43": "#0F1E2B",   # plate / ink
    "#12B7C7": "#22C3B6",   # primary accent
    "#0C8C99": "#12897F",   # deep accent
    "#0A7480": "#0E6D66",   # deeper accent
    "#526777": "#6E8695",   # muted caption
}
# words that are code, not copy
KEEP = re.compile(r"(?=[A-Za-z0-9_$.]|[A-Za-z0-9_])")
# '/' and '-' are excluded so repository URLs, Go import paths and cfpilot-mesh-* names survive
STANDALONE = re.compile(r"(?<![A-Za-z0-9_$./-])CFPilot(?![A-Za-z0-9_])")
SCOPE = re.compile(r"@cfpilot/")
# packages/edge-relay + edge are vendored mirrors of another project whose build is guarded by a
# SHA256 manifest (scripts/check-edge-relay.mjs); branding them trips that check and buys nothing.
SKIP_PARTS = ("node_modules", ".git", ".release-notes", "dist", "build", "edge-relay", "edge")
SKIP_FILES = {"LICENSE", "brand-wordmark.mjs", "darli_rebrand.py", "darli-wordmark.py"}
TEXT_EXT = {".ts", ".tsx", ".js", ".mjs", ".cjs", ".html", ".css", ".json", ".md", ".go", ".sh",
            ".nsi", ".txt", ".yml", ".yaml", ".gradle", ".pro", ".xml", ".kt", ".properties"}

# Lines that name a *network coordinate* are never display copy: the kernel binaries, the community
# relay feed and the Pages zips still live in the upstream repository, and renaming them turns the
# updater, the daily relay feed and the desktop self-update into silent 404s. Android's applicationId
# and the Go module path are likewise protected (changing them orphans existing installs = data loss).
PROTECTED_LINE = re.compile(
    r"https?://|jsdelivr|githubusercontent|api\.github|xmwengxing|npmjs\.org|npm i -g|npx "
    r"|GITHUB_REPO|RepoName|controlZip|dataZip|applicationId|^\s*package\s+com\."
    # Prose that names the upstream project must keep naming it, or the fork contradicts itself
    # ("the upstream (`Darli`)") and DARLI-NOTICE stops being an accurate notice of modification.
    r"|بالادست|انبوه‌بالادست|\bupstream\b|\bfork of\b|\bNotice of modification\b")

BANNER = """<div align="center">

# 🛰 دارلی پنل — Darli Panel

**A fork of [CFPilot](https://github.com/xmwengxing/CFPilot) (AGPL-3.0), rebranded and localised for Persian-speaking operators.**
این نسخه با اسکریپت `tools/darli_rebrand.py` از روی بالادست ساخته می‌شود؛ اسناد تغییرات: [`DARLI-NOTICE.md`](./DARLI-NOTICE.md)

</div>

"""

NOTICE = """# Darli Panel — notice of modification

**Darli Panel** is a modified version of **CFPilot** (`github.com/xmwengxing/CFPilot`,
version `0.88.0`), used under the terms of the GNU Affero General Public License v3.0
(`LICENSE`, unchanged).

- Upstream copyright: `CFPilot Contributors`. All rights not granted by AGPL-3.0 are reserved.
- Fork prepared: 2026-12-27
- Reproducible build of the fork: `npm run fa` (rebrand → console translation → message layer);
  run it again after merging an upstream release.
- Guards: `npm run fa:check` fails on any untranslated visible string, and
  `packages/worker-core/test/panel-fa.test.ts` + `packages/ui/test/darli-fa.test.ts` fail if the
  RTL layer or the message layer is lost. `npm run preview` runs `dist/control.js` locally
  (in-memory storage, nothing sent to Cloudflare) so the console can be reviewed before deploying.

## What was changed

1. **Display branding** — the word `CFPilot` in UI copy, titles, alerts, package metadata and
   docs was replaced with `Darli`. Functional identifiers were deliberately *not* renamed:
   `cfpilot.theme` (localStorage), `cfpilot-mesh-*` (Windows service / tunnel / KV names) and the
   injected bridge types `CFPilotEdgeRelayInstance`, `CFPilotMeshInviteSession`,
   `CFPilotRelayResult`. Renaming those would break existing deployments and the Go/Electron
   host that injects them.
2. **Workspace scope** — `@cfpilot/*` became `@darli/*`.
3. **Brand artwork** — the wordmark in `scripts/brand-wordmark.mjs` is re-vectorised as `DARLI`
   with the tagline `EDGE CONFIG PANEL` (`tools/darli-wordmark.py`), and the palette was
   recoloured (ink `#0F1E2B`, accent `#22C3B6`).
4. **Persian / RTL, control console (Cloudflare Pages)** — `packages/worker-core/src/ui/panel.html`
   is translated in place by `tools/darli-fa-panel.py`, because that file is gzip-inlined into
   `_worker.js` at build time and the browser never receives a second asset to attach to.
   `lang="fa" dir="rtl"`, a Vazirmatn-first font stack and a 38-rule RTL stylesheet layer ship with
   it; monospace blocks (URLs, YAML, config samples) stay left-to-right so they remain copyable.
5. **Persian layer, kernel messages** — the kernel still builds its errors in Chinese, so
   `tools/darli-fa-messages.py` injects an `faMsg()` table at the single point where those strings
   become visible (`toast()` in the console). Unknown text passes through unchanged: a missing
   translation degrades to Chinese, never to a lost error.
6. **Persian layer, desktop / web UI** — `packages/ui/src/darli-fa.js` is a runtime overlay
   (dictionary + productive-shape rules + MutationObserver) so upstream's 10 000-line
   `renderer.ts` stays mergeable; language switches with `localStorage darli.lang` and a
   中文 / فارسی button, defaulting to `fa`.
7. **Daily quota + multi-account pool** — `packages/worker-core/src/quota.ts` and
   `quota-runtime.ts` count bytes that pass the data plane (in-memory, flushed to KV at most
   every 4 MB and 800 writes/day, so the ledger can never starve the panel's own config writes),
   expose the numbers at `/api/v1/quota` and `/__quota`, and — when `failoverEnabled` is on and
   this account is over its daily budget — answer `/sub/<token>` with a 302 to a healthy peer
   account. `dailyGB`, `accountsRaw`, `failoverEnabled` are ordinary `UserConfig` fields, saved
   through the existing `/api/v1/config` path (so they inherit its validation and masking), and
   surfaced on a new 「📡 سهمیه و حساب‌ها」 tab.
8. **Darli Client** — `packages/darli-client/` (`@darli/client`, binary name `darli`): a
   dependency-free Node CLI that keeps the account pool on the user's side, reads the quota
   through `/__quota` or the `Subscription-Userinfo` header, rotates when an account drains,
   follows and reports the panel's 302, and measures real TCP/TLS latency (`bench`). It mirrors
   the server's sticky-then-ordered selection policy so client and panel agree on who is active.
9. **Network coordinates kept upstream** — the kernel release feed, the GitHub repo/asset names
   (`GITHUB_REPO`, `RepoName`, `controlZip`, `dataZip`) and the jsDelivr relay-IP list still point
   at the upstream repository; renaming them turns the self-updater into silent 404s. Repoint them
   in `FIXUPS` once Darli Panel publishes its own releases. Vendored mirrors
   (`packages/edge-relay`, `edge`) are left byte-identical so `scripts/check-edge-relay.mjs` holds.

## Source availability (AGPL-3.0 §13)

Darli Panel is offered as a network service by its operator. The complete corresponding source —
including this fork's changes and the scripts above — is available at the repository the panel
was deployed from. If you interact with a hosted instance and cannot find the source, ask the
operator for a written offer; AGPL entitles you to it.

## Warranty

None. Both upstream and this fork are provided without warranty of any kind, as stated in
`LICENSE`.
"""


def walk(root: pathlib.Path):
    for p in root.rglob("*"):
        if not p.is_file() or p.suffix.lower() not in TEXT_EXT:
            continue
        if any(part in SKIP_PARTS for part in p.parts):
            continue
        if p.name in SKIP_FILES:
            continue
        yield p


# Network coordinates that must keep the upstream spelling. The kernel binaries, the community
# relay feed and the Pages zip assets are published in the upstream repository; renaming them turns
# the self-updater, the daily relay refresh and the desktop kernel check into silent 404s.
# Repoint these in one place once Darli Panel publishes its own releases.
FIXUPS = [
    ("packages/cli/src/shared/github-mirrors.ts",
     "export const GITHUB_REPO = 'Darli'", "export const GITHUB_REPO = 'CFPilot'"),
    ("packages/cli/src/shared/github-mirrors.ts",
     "controlZip: 'Darli-control.zip'", "controlZip: 'CFPilot-control.zip'"),
    ("packages/cli/src/shared/github-mirrors.ts",
     "dataZip: 'Darli-dataplane.zip'", "dataZip: 'CFPilot-dataplane.zip'"),
    ("packages/worker-core/src/outbound/relay.ts",
     "  'xmwengxing/',\n  'Darli',", "  'xmwengxing/',\n  'CFPilot',"),
    ("packages/desktop/internal/update/mirrors.go",
     'RepoName  = "Darli"', 'RepoName  = "CFPilot"'),
]


def _restore_protected(text: str, keep_lines) -> str:
    """Undo renames inside multi-line network coordinates.

    A protected occurrence such as the relay feed's `'xmwengxing/', 'CFPilot', '@main/...'`
    array element sits on its own line and carries no URL token, so the blanket pass renames it.
    For every protected line we put the original text back, matched by the lines around it.
    """
    for line in keep_lines:
        renamed = STANDALONE.sub("Darli", line)
        if renamed != line and renamed in text:
            text = text.replace(renamed, line, 1)
    return text


def text_of(p: pathlib.Path) -> str:
    return p.read_text(encoding="utf-8", errors="ignore")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=".")
    args = ap.parse_args()
    root = pathlib.Path(args.root).resolve()
    if not (root / "package.json").exists():
        sys.exit("run this from the repository root")

    changed = 0
    for p in walk(root):
        src = text_of(p)
        out = src
        keep_lines = []
        for line in out.split("\n"):
            if PROTECTED_LINE.search(line) and "CFPilot" in line:
                keep_lines.append(line)
        out = STANDALONE.sub("Darli", out)
        # restore protected occurrences that the blanket pass still touched (multi-line literals)
        out = _restore_protected(out, keep_lines)
        out = SCOPE.sub("@darli/", out)
        rel = p.relative_to(root)
        if rel.as_posix().startswith(("scripts/", "packages/ui/")):
            for a, b in HEX_MAP.items():
                out = out.replace(a, b).replace(a.upper(), b.upper())
                out = out.replace(a.replace("#", "%23"), b.replace("#", "%23"))
        if out != src:
            p.write_text(out, encoding="utf-8")
            changed += 1

    # ---- package identity ---------------------------------------------------
    pkg = root / "package.json"
    meta = text_of(pkg)
    meta = re.sub(r'"name":\s*"cfpilot"', '"name": "darli-panel"', meta, count=1)
    meta = re.sub(r'"version":\s*"[^"]+"', '"version": "1.0.0"', meta, count=1)
    meta = re.sub(r'"description":\s*"[^"]+"',
                  '"description": "دارلی پنل — ابر پیکربندی Cloudflare: پنل ترجیح اتصال واقعی، استقرار Pages/Workers، تولید کانفیگ VLESS/Trojan/XHTTP (انشعاب AGPL از CFPilot)"',
                  meta, count=1)
    meta = re.sub(r'"repository":\s*{[^}]+}',
                  '"repository": {\n    "type": "git",\n    "url": "https://github.com/AlefLucifer/darli-panel.git"\n  }',
                  meta, count=1)
    meta = re.sub(r'"author":\s*"[^"]+"', '"author": "Darli Panel (AGPL fork of CFPilot Contributors)"', meta, count=1)
    meta = meta.replace('"license": "AGPL-3.0-only"', '"license": "AGPL-3.0-only"')
    pkg.write_text(meta, encoding="utf-8")

    # ---- README banner ------------------------------------------------------
    rd = root / "README.md"
    body = text_of(rd)
    if "دارلی پنل" not in body:
        rd.write_text(BANNER + body, encoding="utf-8")

    # ---- artifacts that carry the old name on disk ---------------------------
    for old in sorted(root.glob("CFPilot-*.zip")):
        new = old.with_name(old.name.replace("CFPilot", "Darli"))
        old.rename(new)

    for rel, renamed, original in FIXUPS:
        target = root / rel
        if not target.exists():
            continue
        body = target.read_text(encoding="utf-8")
        if renamed in body:
            target.write_text(body.replace(renamed, original), encoding="utf-8")

    (root / "DARLI-NOTICE.md").write_text(NOTICE, encoding="utf-8")
    print(f"rewrote {changed} files; wrote DARLI-NOTICE.md; README banner:",
          "present" if "دارلی پنل" in text_of(rd) else "missing")


if __name__ == "__main__":
    main()
