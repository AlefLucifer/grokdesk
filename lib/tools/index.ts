import "server-only";
import vm from "node:vm";
import type { Connector, WorkspaceFile } from "@/lib/types";
import type { ToolSchema } from "@/lib/providers/client";
import { ConnectorError, assertPublicUrl } from "@/lib/connectors/http";
import { callConnector, connectorToolSchema, mcpCallTool, mcpListTools } from "@/lib/connectors/server";
import { openConfig } from "@/lib/server/state";
import {
  addMemory,
  deleteWorkspaceFile,
  getMemories,
  getWorkspace,
  listWorkspace,
  normalizePath,
  writeWorkspaceFile,
} from "@/lib/server/state";
import { generateImageReliable } from "@/lib/providers/media";
import { proceduralSvg } from "./art";
import { pruneToolOutput } from "@/lib/tokens";
import { langFromPath, truncate } from "@/lib/utils";
import { deepSearch, formatSearchResponse, searchWeb } from "@/lib/search";

export interface ToolContext {
  sid: string;
  provider: { baseUrl: string; apiKey: string; kind: string; id: string };
  connectors: Connector[];
  model: string;
}

export interface ToolOutcome {
  content: string;
  files?: { path: string; kind: WorkspaceFile["kind"] }[];
  meta?: Record<string, unknown>;
}

type Binding =
  | { name: string; kind: "builtin" }
  | { name: string; kind: "connector"; connector: Connector; type: Connector["type"] }
  | { name: string; kind: "mcp"; connector: Connector; tool: string };

const req = (properties: Record<string, unknown>, required: string[] = []) => ({
  type: "object",
  properties,
  required,
  additionalProperties: false,
});

const builtinSchemas: ToolSchema[] = [
  {
    type: "function",
    function: {
      name: "update_plan",
      description: "Track a 3–7 step plan for multi-step work. Call at the start and whenever a step completes.",
      parameters: req(
        {
          steps: {
            type: "array",
            items: {
              type: "object",
              properties: {
                title: { type: "string" },
                status: { type: "string", enum: ["pending", "active", "done"] },
              },
              required: ["title", "status"],
            },
          },
        },
        ["steps"]
      ),
    },
  },
  {
    type: "function",
    function: {
      name: "list_files",
      description: "List files in the shared workspace with sizes and kinds. Read this before assuming a file exists.",
      parameters: req({}),
    },
  },
  {
    type: "function",
    function: {
      name: "read_file",
      description:
        "Read a workspace file, optionally a line range. Use the smallest slice you need — reading a whole large file wastes context.",
      parameters: req(
        { path: { type: "string" }, startLine: { type: "number" }, endLine: { type: "number" } },
        ["path"]
      ),
    },
  },
  {
    type: "function",
    function: {
      name: "write_file",
      description:
        "Create or overwrite a workspace file. Always write complete, runnable content — no placeholders. Use .md, .html, .css, .js, .ts, .tsx, .json, .csv, .svg, .py etc.",
      parameters: req(
        { path: { type: "string" }, content: { type: "string" } },
        ["path", "content"]
      ),
    },
  },
  {
    type: "function",
    function: {
      name: "delete_file",
      description: "Delete a workspace file by exact path.",
      parameters: req({ path: { type: "string" } }, ["path"]),
    },
  },
  {
    type: "function",
    function: {
      name: "generate_image",
      description:
        "Create a real image with a configured image model and save it to the workspace. Requires an image model on a synced provider (Studio image provider or IMAGE_MODEL). Never invents an SVG placeholder when the model fails.",
      parameters: req(
        {
          prompt: { type: "string" },
          aspect: { type: "string", enum: ["square", "landscape", "portrait"] },
          path: { type: "string", description: "Optional filename, e.g. poster.svg" },
        },
        ["prompt"]
      ),
    },
  },
  {
    type: "function",
    function: {
      name: "create_video",
      description:
        "Save a self-contained HTML canvas animation that Studio can preview and record to WebM. Draw on <canvas id='stage' width=1280 height=720> using requestAnimationFrame and elapsed time.",
      parameters: req(
        { name: { type: "string" }, html: { type: "string" } },
        ["name", "html"]
      ),
    },
  },
  {
    type: "function",
    function: {
      name: "run_javascript",
      description:
        "Execute JavaScript in a 2s sandbox (no network, no fs) and return console output + the last expression. Use for data transforms and verifying algorithms.",
      parameters: req({ code: { type: "string" } }, ["code"]),
    },
  },
  {
    type: "function",
    function: {
      name: "fetch_url",
      description:
        "Fetch a public URL and return cleaned readable text (max 100KB fetched / 8K returned). Use for docs, changelogs, raw files. Private hosts blocked.",
      parameters: req({ url: { type: "string" }, maxChars: { type: "number" } }, ["url"]),
    },
  },
  {
    type: "function",
    function: {
      name: "web_search",
      description:
        "Search the live web. Works with Google CSE, Serper, Tavily, or keyless DuckDuckGo (automatic fallback). Returns titles, URLs and snippets.",
      parameters: req(
        {
          query: { type: "string" },
          count: { type: "number" },
          engine: { type: "string", enum: ["auto", "google", "serper", "tavily", "ddg"] },
        },
        ["query"]
      ),
    },
  },
  {
    type: "function",
    function: {
      name: "google_search",
      description: "Google-grounded search (Programmable Search / Serper). Use in Google Search mode and always cite the returned URLs.",
      parameters: req({ query: { type: "string" }, count: { type: "number" } }, ["query"]),
    },
  },
  {
    type: "function",
    function: {
      name: "deep_search",
      description:
        "Multi-query deep research: searches several angles, deduplicates sources, reads the top pages and returns extracted evidence. Use for Deep Find mode.",
      parameters: req({ query: { type: "string" }, maxPages: { type: "number" } }, ["query"]),
    },
  },
  {
    type: "function",
    function: {
      name: "remember",
      description: "Persist a durable fact/preference about this user for future runs.",
      parameters: req({ text: { type: "string" } }, ["text"]),
    },
  },
  {
    type: "function",
    function: {
      name: "recall",
      description: "Retrieve stored memories, optionally filtered by a keyword.",
      parameters: req({ query: { type: "string" } }),
    },
  },
];

export async function buildAgentTools(ctx: ToolContext): Promise<{ schemas: ToolSchema[]; bindings: Map<string, Binding> }> {
  const schemas: ToolSchema[] = [...builtinSchemas];
  const bindings = new Map<string, Binding>();
  for (const s of builtinSchemas) bindings.set(s.function.name, { name: s.function.name, kind: "builtin" });

  for (const connector of ctx.connectors) {
    if (connector.type === "mcp") {
      let tools: { name: string; description?: string; inputSchema?: Record<string, unknown> }[] = [];
      try {
        tools = await mcpListTools(openConfig(connector));
      } catch {
        continue;
      }
      const slug = connector.name.toLowerCase().replace(/[^a-z0-9]+/g, "_").slice(0, 24) || "server";
      for (const t of tools.slice(0, 8)) {
        const name = `mcp_${slug}_${t.name.replace(/[^a-zA-Z0-9_]/g, "_")}`.slice(0, 64);
        if (bindings.has(name)) continue;
        schemas.push({
          type: "function",
          function: {
            name,
            description: `${connector.name} MCP · ${t.description || t.name}`.slice(0, 600),
            parameters: (t.inputSchema as Record<string, unknown>) || req({}),
          },
        });
        bindings.set(name, { name, kind: "mcp", connector, tool: t.name });
      }
      continue;
    }
    const base = connectorToolSchema(connector);
    if (!base) continue;
    let name = base.function.name;
    let n = 2;
    while (bindings.has(name)) name = `${base.function.name}_${n++}`;
    schemas.push({ ...base, function: { ...base.function, name } });
    bindings.set(name, { name, kind: "connector", connector, type: connector.type });
  }

  // Schema JSON is re-sent on every model call. Keep the built-ins and the
  // connectors matched to this request; drop the long tail rather than paying
  // for dozens of MCP tools the model is unlikely to call.
  const MAX_TOOL_SCHEMAS = 14;
  return { schemas: schemas.slice(0, MAX_TOOL_SCHEMAS), bindings };
}

export async function runTool(name: string, args: Record<string, unknown>, ctx: ToolContext): Promise<ToolOutcome> {
  const { bindings } = await buildAgentTools(ctx);
  const binding = bindings.get(name);
  if (!binding) {
    // tolerate a model hallucinating a bare connector name
    return { content: `Unknown tool "${name}". Available: ${[...bindings.keys()].slice(0, 40).join(", ")}` };
  }
  if (binding.kind === "connector" || binding.kind === "mcp") {
    try {
      const cfg = openConfig(binding.connector);
      const result =
        binding.kind === "mcp"
          ? { ok: true, status: 200, data: await mcpCallTool(cfg, binding.tool, (args.args as Record<string, unknown>) || args || {}), summary: `${name} ok` }
          : await callConnector(binding.type, cfg, args);
      return {
        content: `✓ ${result.summary}\n\n${pruneToolOutput(JSON.stringify(result.data, null, 2), 6000)}`,
        meta: { connector: binding.connector.type },
      };
    } catch (err) {
      const e = err as ConnectorError;
      return {
        content: `✗ ${binding.connector.type} failed (${e.status || 500}): ${e.message}. ${
          e.status === 401 || e.status === 403
            ? "The token likely lacks scope — tell the user exactly what to enable."
            : "Do not retry blindly; adjust the request."
        }`,
      };
    }
  }

  switch (name) {
    case "update_plan": {
      const steps = Array.isArray(args.steps) ? args.steps : [];
      return {
        content: `Plan recorded (${steps.filter((s) => (s as { status?: string }).status === "done").length}/${steps.length} done).`,
        meta: { plan: steps },
      };
    }
    case "list_files": {
      const files = await listWorkspace(ctx.sid);
      if (!files.length) return { content: "Workspace is empty." };
      return {
        content: files
          .slice(0, 200)
          .map((f) => `- ${f.path} (${f.kind}, ${(f.size / 1024).toFixed(1)}KB, ${new Date(f.updatedAt).toISOString()})`)
          .join("\n") + (files.length > 200 ? `\n…and ${files.length - 200} more` : ""),
      };
    }
    case "read_file": {
      const ws = await getWorkspace(ctx.sid);
      const path = normalizePath(String(args.path ?? ""));
      const file = ws[path];
      if (!file) return { content: `File not found: ${path}. Use list_files to see what exists.` };
      if (file.content.startsWith("data:")) {
        return { content: `[binary image data URL, ${file.size} bytes] Use its workspace preview instead.` };
      }
      const allLines = file.content.split("\n");
      const start = Math.max(1, Number(args.startLine) || 1);
      const end = Math.min(allLines.length, Number(args.endLine) || allLines.length);
      if (start > 1 || end < allLines.length) {
        const slice = allLines.slice(start - 1, end).join("\n");
        return { content: `# ${file.path} · lines ${start}-${end} of ${allLines.length}\n\n${slice}` };
      }
      const max = Number(args.maxChars) || 8000;
      return { content: `# ${file.path}\n\n${file.content.slice(0, max)}${file.content.length > max ? `\n…[truncated at ${max} chars — request a line range]` : ""}` };
    }
    case "write_file": {
      const path = normalizePath(String(args.path ?? ""));
      const content = String(args.content ?? "");
      if (!path || !content) return { content: "path and content are required." };
      const file = await writeWorkspaceFile(ctx.sid, path, content, { source: "agent" });
      return {
        content: `Saved ${file.path} (${(file.size / 1024).toFixed(1)}KB, ${file.language || file.kind}).`,
        files: [{ path: file.path, kind: file.kind }],
      };
    }
    case "delete_file": {
      const path = normalizePath(String(args.path ?? ""));
      await deleteWorkspaceFile(ctx.sid, path);
      return { content: `Deleted ${path}.` };
    }
    case "create_video": {
      const name = String(args.name || "video").replace(/[^a-zA-Z0-9-_ ]/g, "").trim() || "video";
      const html = String(args.html || "");
      if (!html.includes("<canvas")) {
        return { content: "Rejected: the HTML must contain a <canvas id=\"stage\"> element and draw with requestAnimationFrame." };
      }
      const path = normalizePath(name.endsWith(".html") ? name : `${name}.html`);
      const file = await writeWorkspaceFile(ctx.sid, path, html, { kind: "html", source: "agent" });
      return {
        content: `Video scene saved to ${file.path}. Open it in Studio → Video to preview and record a WebM.`,
        files: [{ path: file.path, kind: "html" }],
        meta: { video: file.path },
      };
    }
    case "generate_image": {
      const prompt = String(args.prompt ?? "");
      const aspect = (["square", "landscape", "portrait"].includes(String(args.aspect)) ? String(args.aspect) : "square") as "square" | "landscape" | "portrait";
      const base = String(args.path || `image-${Date.now().toString(36)}`);
      const safe = base.replace(/[^a-zA-Z0-9-_. /]/g, "").trim() || "image";
      try {
        const generated = await generateImageReliable(ctx.sid, {
          prompt,
          size: aspect === "landscape" ? "1280x720" : aspect === "portrait" ? "720x1280" : "1024x1024",
          timeoutMs: 75_000,
          totalTimeoutMs: 150_000,
        });
        if (!generated.dataUrl.startsWith("data:image/")) {
          return {
            content: `The image model returned a hosted URL instead of bytes: ${generated.remoteUrl || generated.dataUrl}. Tell the user the link and do not pretend it is saved locally.`,
            meta: { imageUrl: generated.remoteUrl || generated.dataUrl, engine: `${generated.providerName}/${generated.model}` },
          };
        }
        const saved = await writeWorkspaceFile(ctx.sid, `${safe.replace(/\.(svg|png|jpe?g|webp)$/i, "")}.png`, generated.dataUrl, {
          kind: "image",
          source: "agent",
        });
        const engine = `${generated.providerName} · ${generated.model}`;
        const retry = generated.attempts > 1 ? ` after ${generated.attempts} attempts (${generated.keyLabel})` : "";
        const billed = generated.tokens > 0 ? ` · provider reported ${generated.tokens.toLocaleString("en-US")} tokens` : "";
        return {
          content: `Image ready: ${saved.path} (${engine}${retry}${billed}). It is saved and shown inline in the chat.`,
          files: [{ path: saved.path, kind: saved.kind }],
          meta: { image: saved.path, engine, attempts: generated.attempts, keyId: generated.keyId },
        };
      } catch (err) {
        // Demo Engine has no provider to call; its explicit preview is the only
        // allowed procedural image. Real providers never save a placeholder.
        if (ctx.provider.kind === "demo") {
          const svg = proceduralSvg(prompt, aspect);
          const saved = await writeWorkspaceFile(ctx.sid, `${base.replace(/\.(svg|png|jpe?g|webp)$/i, "")}.svg`, svg, {
            kind: "svg",
            source: "agent",
          });
          return {
            content: `Demo preview ready: ${saved.path} (procedural SVG, not a model render). Connect a provider with an image model for a real image.`,
            files: [{ path: saved.path, kind: saved.kind }],
            meta: { image: saved.path, engine: "demo-procedural", demo: true },
          };
        }
        return {
          content: `✗ Image generation failed: ${(err as Error).message}\n\nDo not retry blindly. Tell the user which image model/key failed, and ask them to sync an image model or add another API key.`,
          meta: { error: true },
        };
      }
    }
    case "run_javascript": {
      const code = String(args.code ?? "");
      const logs: string[] = [];
      const sandbox = {
        console: {
          log: (...a: unknown[]) => logs.push(a.map((x) => (typeof x === "string" ? x : JSON.stringify(x))).join(" ")),
          error: (...a: unknown[]) => logs.push(a.map(String).join(" ")),
          warn: (...a: unknown[]) => logs.push(a.map(String).join(" ")),
        },
        Math,
        JSON,
        Date,
        Array,
        Object,
        String,
        Number,
        Boolean,
        RegExp,
        Map,
        Set,
        Promise,
        TextEncoder,
        TextDecoder,
        result: undefined as unknown,
      };
      try {
        const context = vm.createContext(sandbox, { codeGeneration: { strings: false, wasm: false } });
        const output = vm.runInContext(code, context, { timeout: 2000, displayErrors: true });
        const final = output !== undefined ? output : sandbox.result;
        let serialised = "";
        try {
          serialised = typeof final === "string" ? final : JSON.stringify(final, null, 2);
        } catch {
          serialised = String(final);
        }
        return {
          content: `${logs.length ? `console:\n${logs.join("\n")}\n\n` : ""}${truncate(serialised ?? "undefined", 8000)}`,
        };
      } catch (err) {
        return { content: `JavaScript error: ${(err as Error).message}` };
      }
    }
    case "fetch_url": {
      const url = String(args.url ?? "");
      try {
        const safe = await assertPublicUrl(url, process.env.ALLOW_INSECURE_FETCH === "1");
        const res = await fetch(safe, {
          headers: { "User-Agent": "Darli Ai/1.0", Accept: "text/html,application/json,text/plain,*/*" },
          signal: AbortSignal.timeout(20000),
          cache: "no-store",
        });
        const raw = (await res.text()).slice(0, 100_000);
        const isJson = (res.headers.get("content-type") || "").includes("json");
        const text = isJson ? raw : htmlToText(raw);
        const max = Number(args.maxChars) || 8000;
        return { content: `HTTP ${res.status} · ${safe.hostname}\n\n${truncate(text, max)}` };
      } catch (err) {
        return { content: `Fetch failed: ${(err as Error).message}` };
      }
    }
    case "web_search": {
      try {
        const found = await searchWeb({
          query: String(args.query ?? ""),
          count: Number(args.count) || 6,
          engine: String(args.engine || "auto"),
        });
        return { content: formatSearchResponse(found), meta: { engine: found.engine, sources: found.results.map((r) => r.url).slice(0, 8) } };
      } catch (err) {
        return { content: `Search failed: ${(err as Error).message}` };
      }
    }
    case "google_search": {
      try {
        const found = await searchWeb({ query: String(args.query ?? ""), count: Number(args.count) || 6, engine: "google" });
        return { content: formatSearchResponse(found), meta: { engine: found.engine } };
      } catch (err) {
        return { content: `Google search failed: ${(err as Error).message}` };
      }
    }
    case "deep_search": {
      try {
        const digest = await deepSearch({ query: String(args.query ?? ""), maxPages: Number(args.maxPages) || 3 });
        const results = digest.results
          .map((r, i) => `${i + 1}. ${r.title}\n   ${r.url}\n   ${truncate(r.snippet, 220)}`)
          .join("\n\n");
        const pages = digest.pages
          .map((page, i) => `### Source ${i + 1}: ${page.title}\n${page.url}\n${truncate(page.text, 3400)}`)
          .join("\n\n");
        return {
          content: `Queries: ${digest.queries.join(" | ")}\nEngines: ${digest.engines.join(", ") || "none"}\n\n## Results\n${results || "No results."}\n\n## Extracted evidence\n${pages || "No page could be read — rely on the snippets and say so."}`,
          meta: { sources: digest.results.map((r) => r.url).slice(0, 12) },
        };
      } catch (err) {
        return { content: `Deep search failed: ${(err as Error).message}` };
      }
    }
    case "remember": {
      const text = String(args.text ?? "").trim();
      if (!text) return { content: "Nothing to remember." };
      await addMemory(ctx.sid, { id: `m_${Date.now().toString(36)}`, text, createdAt: Date.now() });
      return { content: "Memory saved." };
    }
    case "recall": {
      const q = String(args.query ?? "").toLowerCase();
      const items = await getMemories(ctx.sid);
      const hits = q ? items.filter((m) => m.text.toLowerCase().includes(q)) : items;
      return { content: hits.length ? hits.map((m) => `- ${m.text}`).join("\n") : "No memories yet." };
    }
    default:
      return { content: `Tool ${name} is not implemented.` };
  }
}

export function htmlToText(html: string) {
  return html
    .replace(/<script[\s\S]*?<\/script>/gi, " ")
    .replace(/<style[\s\S]*?<\/style>/gi, " ")
    .replace(/<noscript[\s\S]*?<\/noscript>/gi, " ")
    .replace(/<svg[\s\S]*?<\/svg>/gi, " ")
    .replace(/<\/(p|div|section|article|h[1-6]|li|tr|br)>/gi, "\n")
    .replace(/<[^>]+>/g, " ")
    .replace(/&nbsp;/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/[ \t]+/g, " ")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

export function toolLangHint(path: string) {
  return langFromPath(path);
}
