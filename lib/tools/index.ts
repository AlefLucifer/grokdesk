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
import { generateImage as providerImage } from "@/lib/providers/client";
import { proceduralSvg } from "./art";
import { pruneToolOutput } from "@/lib/tokens";
import { langFromPath, truncate } from "@/lib/utils";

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
      description: "Read a workspace file (text, SVG, HTML). Use before editing.",
      parameters: req({ path: { type: "string" } }, ["path"]),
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
        "Create an image artifact. Uses the provider image model when IMAGE_MODEL is configured, otherwise renders a high-quality procedural SVG poster from the prompt. Saves to the workspace.",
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
      description: "Web search via Tavily (requires TAVILY_API_KEY). Returns titles, URLs and snippets.",
      parameters: req({ query: { type: "string" }, count: { type: "number" } }, ["query"]),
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
      for (const t of tools.slice(0, 24)) {
        const name = `mcp_${slug}_${t.name.replace(/[^a-zA-Z0-9_]/g, "_")}`.slice(0, 64);
        if (bindings.has(name)) continue;
        schemas.push({
          type: "function",
          function: {
            name,
            description: `${connector.name} MCP · ${t.description || t.name}`.slice(0, 900),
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

  return { schemas, bindings };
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
        content: `✓ ${result.summary}\n\n${pruneToolOutput(JSON.stringify(result.data, null, 2), 12000)}`,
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
          .map((f) => `- ${f.path} (${f.kind}, ${(f.size / 1024).toFixed(1)}KB, ${new Date(f.updatedAt).toISOString()})`)
          .join("\n"),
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
      return { content: `# ${file.path}\n\n${file.content.slice(0, 30000)}${file.content.length > 30000 ? "\n…[truncated]" : ""}` };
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
      let saved: WorkspaceFile | null = null;
      let engine = "procedural-svg";
      const imageModel = process.env.IMAGE_MODEL;
      if (imageModel && ctx.provider.apiKey && ctx.provider.kind === "openai") {
        try {
          const dataUrl = await providerImage({
            baseUrl: ctx.provider.baseUrl,
            apiKey: ctx.provider.apiKey,
            model: imageModel,
            prompt,
            size: aspect === "landscape" ? "1536x1024" : aspect === "portrait" ? "1024x1536" : "1024x1024",
          });
          saved = await writeWorkspaceFile(ctx.sid, `${safe.replace(/\.(svg|png)$/i, "")}.png`, dataUrl, { kind: "image", source: "agent" });
          engine = "provider-image";
        } catch {
          /* fall through to code renderer */
        }
      }
      if (!saved) {
        const svg = proceduralSvg(prompt, aspect);
        saved = await writeWorkspaceFile(ctx.sid, `${safe.replace(/\.(svg|png)$/i, "")}.svg`, svg, { kind: "svg", source: "agent" });
      }
      return {
        content: `Image ready: ${saved.path} (${engine}). Open the artifact panel to preview or export PNG.`,
        files: [{ path: saved.path, kind: saved.kind }],
        meta: { image: saved.path, engine },
      };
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
          headers: { "User-Agent": "GrokDesk/1.0", Accept: "text/html,application/json,text/plain,*/*" },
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
      const key = process.env.TAVILY_API_KEY;
      if (!key) return { content: "web_search is not configured. Set TAVILY_API_KEY, or use fetch_url for a known URL." };
      try {
        const res = await fetch("https://api.tavily.com/search", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            api_key: key,
            query: String(args.query ?? ""),
            max_results: Math.min(10, Number(args.count) || 5),
            search_depth: "advanced",
            include_answer: true,
          }),
          signal: AbortSignal.timeout(25000),
        });
        if (!res.ok) return { content: `Search failed (${res.status}).` };
        const data = (await res.json()) as { answer?: string; results?: { title: string; url: string; content: string }[] };
        const lines = (data.results || [])
          .map((r, i) => `${i + 1}. ${r.title}\n   ${r.url}\n   ${truncate(r.content, 320)}`)
          .join("\n\n");
        return { content: `${data.answer ? `Summary: ${data.answer}\n\n` : ""}${lines || "No results."}` };
      } catch (err) {
        return { content: `Search failed: ${(err as Error).message}` };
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
