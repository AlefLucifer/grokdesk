#!/usr/bin/env python3
"""Fast, dependency-free checks for ModelDock's bundled UI and Android shell."""

from __future__ import annotations

import re
import subprocess
import sys
from html.parser import HTMLParser
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / "app/src/main/assets/www"


class IdParser(HTMLParser):
    def __init__(self) -> None:
        super().__init__()
        self.ids: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        for key, value in attrs:
            if key == "id" and value:
                self.ids.append(value)


def main() -> int:
    html = (WEB / "index.html").read_text(encoding="utf-8")
    css = (WEB / "styles.css").read_text(encoding="utf-8")
    js_path = WEB / "app.js"
    js = js_path.read_text(encoding="utf-8")
    manifest = (ROOT / "app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
    app_gradle = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
    bridge = (ROOT / "app/src/main/java/ai/arena/modeldock/ModelDockBridge.java").read_text(encoding="utf-8")
    runtime_java = (ROOT / "app/src/main/java/ai/arena/modeldock/runtime/LocalLlamaRuntime.java").read_text(encoding="utf-8")
    native_runtime = (ROOT / "app/src/main/cpp/local_llama.cpp").read_text(encoding="utf-8")
    cmake = (ROOT / "app/src/main/cpp/CMakeLists.txt").read_text(encoding="utf-8")
    runtime_license = ROOT / "third_party/LLAMA_CPP_LICENSE"

    parser = IdParser()
    parser.feed(html)
    duplicate_ids = sorted({value for value in parser.ids if parser.ids.count(value) > 1})
    if duplicate_ids:
        raise SystemExit(f"Duplicate HTML ids: {duplicate_ids}")

    static_ids = set(parser.ids)
    dynamic_ids = {"modalTitle", "modalFileList", "mobileDataToggle"}
    selectors = re.findall(r"\$\(['\"]#([^'\"]+)", js)
    missing = sorted({selector.split()[0] for selector in selectors} - static_ids - dynamic_ids)
    if missing:
        raise SystemExit(f"JavaScript selects ids missing from HTML: {missing}")

    runtime_ids = {"page-studio", "localModelSelect", "loadLocalModel", "chatMessages", "chatForm", "chatPrompt", "sendMessage"}
    if not runtime_ids.issubset(static_ids):
        raise SystemExit(f"Local chat workspace is incomplete: {sorted(runtime_ids - static_ids)}")
    if 'data-page="studio"' not in html or "function submitLocalPrompt" not in js:
        raise SystemExit("The in-app GGUF chat workspace is missing")

    for category in ("chat", "image", "video", "research"):
        if f'data-category="{category}"' not in html or f"{category}: {{ label:" not in js:
            raise SystemExit(f"Missing model category: {category}")

    if "android.permission.INTERNET" not in manifest:
        raise SystemExit("AndroidManifest is missing INTERNET permission")
    if not re.search(r"\bapplicationId\s+['\"]ai\.arena\.modeldock['\"]", app_gradle):
        raise SystemExit("Android package id must remain ai.arena.modeldock")
    if not re.search(r"\bminSdk\s+24\b", app_gradle):
        raise SystemExit("Android minimum supported API must remain 24")
    if "abiFilters 'arm64-v8a'" not in app_gradle or "version '3.31.6'" not in app_gradle:
        raise SystemExit("Android native build must target the pinned arm64 toolchain")
    if "7b923e60af99239b876f33c192b736623ab573cf" not in cmake or "f9de435f3b356d0be32198a3db551c100dcf2f6a4c85afb9c0f69a986a422fc0" not in cmake:
        raise SystemExit("llama.cpp source must remain pinned and hash-verified")
    if not runtime_license.is_file() or "LocalLlamaRuntime_load" not in native_runtime or "loadModelFromFd" not in runtime_java:
        raise SystemExit("Pinned native inference runtime or its license is missing")
    if "estimateRequiredRam" not in bridge or "hasDownloadStorage" not in bridge:
        raise SystemExit("Run-time RAM and free-storage checks are missing")
    if '"huggingface.co".equalsIgnoreCase(uri.getHost())' not in bridge:
        raise SystemExit("Download URL allowlist is missing")
    if "fetchHuggingFaceJson" not in bridge or 'path.startsWith("/api/models/")' not in bridge:
        raise SystemExit("Native Hugging Face API bridge/allowlist is missing")
    if "@import url('https://fonts.googleapis.com" in css:
        raise SystemExit("The offline app must not depend on a remote font stylesheet")
    if re.search(r"https?://(?:localhost|127\.0\.0\.1)", html + css + js):
        raise SystemExit("Browser-facing assets must not call localhost")

    result = subprocess.run(["node", "--check", str(js_path)], capture_output=True, text=True)
    if result.returncode:
        sys.stderr.write(result.stderr)
        return result.returncode

    print(f"Source checks passed: {len(static_ids)} unique HTML ids, four catalogs, JavaScript parses.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
