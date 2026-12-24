import "server-only";
import { ConnectorError, assertPublicUrl, httpJson, stripTrailing, truncateJson } from "./http";
import type { Connector, ConnectorType } from "@/lib/types";
import type { ToolSchema } from "@/lib/providers/client";

export interface CallResult {
  ok: boolean;
  status: number;
  data: unknown;
  summary: string;
  meta?: Record<string, unknown>;
}

const UA = "GrokDesk/1.0 (+https://github.com/AlefLucifer/grokdesk)";

/* ───────────────────────────── verification ───────────────────────────── */

export async function verifyConnector(type: ConnectorType, cfg: Record<string, string>): Promise<CallResult> {
  try {
    switch (type) {
      case "github": {
        const base = cfg.baseUrl || "https://api.github.com";
        const me = await httpJson<{ login: string; name?: string; public_repos?: number }>("/user", {
          baseUrl: stripTrailing(base),
          headers: ghHeaders(cfg),
        });
        return ok(200, me, `Signed in as @${me.login}${me.public_repos !== undefined ? ` · ${me.public_repos} public repos` : ""}`, { login: me.login });
      }
      case "vercel": {
        const me = await httpJson<{ user: { username?: string; email?: string; name?: string } }>("/v2/user", {
          baseUrl: "https://api.vercel.com",
          headers: { Authorization: `Bearer ${cfg.token}` },
        });
        const u = me.user || ({} as never);
        return ok(200, me, `Vercel: ${u.username || u.name || u.email || "authenticated"}`, { user: u.username });
      }
      case "supabase": {
        const projects = await httpJson<{ id: string; name: string; region: string }[]>("/v1/projects", {
          baseUrl: "https://api.supabase.com",
          headers: { Authorization: `Bearer ${cfg.token}` },
        });
        return ok(200, projects, `Supabase: ${projects.length} project${projects.length === 1 ? "" : "s"} accessible`, { count: projects.length });
      }
      case "telegram": {
        const me = await httpJson<{ result?: { username?: string; first_name?: string } }>(`https://api.telegram.org/bot${cfg.token}/getMe`);
        const b = me.result;
        return ok(200, me, `Bot @${b?.username || b?.first_name || "telegram"} is live`, { bot: b?.username });
      }
      case "instagram": {
        const me = await httpJson<{ id: string; name?: string }>("https://graph.facebook.com/v21.0/me", {
          query: { fields: "id,name", access_token: cfg.token },
        });
        return ok(200, me, `Graph API: ${me.name || me.id}`, { id: me.id });
      }
      case "notion": {
        const me = await httpJson<{ name?: string; bot?: { owner?: { type?: string } } }>("/users/me", {
          baseUrl: "https://api.notion.com/v1",
          headers: notionHeaders(cfg),
        });
        return ok(200, me, `Notion integration: ${me.name || "connected"}`, { name: me.name });
      }
      case "linear": {
        const data = await httpJson<{ data?: { viewer?: { name?: string; email?: string } }; errors?: unknown[] }>(
          "https://api.linear.app/graphql",
          {
            method: "POST",
            headers: { Authorization: cfg.token, "Content-Type": "application/json" },
            body: { query: "{ viewer { name email } }" },
          }
        );
        if (data.errors?.length) throw new ConnectorError("Linear rejected the key", 401);
        return ok(200, data, `Linear: ${data.data?.viewer?.name || data.data?.viewer?.email || "connected"}`, {});
      }
      case "figma": {
        const me = await httpJson<{ handle?: string; email?: string }>("/v1/me", {
          baseUrl: "https://api.figma.com",
          headers: { "X-Figma-Token": cfg.token },
        });
        return ok(200, me, `Figma: ${me.handle || me.email || "connected"}`, {});
      }
      case "mcp": {
        const tools = await mcpListTools(cfg);
        return ok(200, tools, `MCP online · ${tools.length} tools discovered`, { tools: tools.length });
      }
      default:
        throw new ConnectorError("Unknown connector type", 400);
    }
  } catch (err) {
    const e = err as ConnectorError;
    return { ok: false, status: e.status || 500, data: null, summary: e.message, meta: { body: e.body } };
  }
}

function ok(status: number, data: unknown, summary: string, meta?: Record<string, unknown>): CallResult {
  return { ok: true, status, data, summary, meta };
}

function ghHeaders(cfg: Record<string, string>) {
  return {
    Authorization: `Bearer ${cfg.token}`,
    "X-GitHub-Api-Version": "2022-11-28",
    "User-Agent": UA,
  };
}
function notionHeaders(cfg: Record<string, string>) {
  return {
    Authorization: `Bearer ${cfg.token}`,
    "Notion-Version": "2022-06-28",
  };
}

/* ───────────────────────────── tool invocation ───────────────────────────── */

type Args = Record<string, unknown>;
const str = (v: unknown, fallback = "") => (typeof v === "string" ? v : fallback);

export async function callConnector(type: ConnectorType, cfg: Record<string, string>, args: Args): Promise<CallResult> {
  switch (type) {
    case "github": {
      const method = str(args.method, "GET").toUpperCase();
      const rawPath = str(args.path, "/user");
      const path = rawPath.startsWith("/") ? rawPath : `/${rawPath}`;
      const displayPath = path.replace(/^\/repos\/([^/]+)\/([^/]+)/, "/repos/$1/$2");
      const data = await httpJson(`${stripTrailing(cfg.baseUrl || "https://api.github.com")}${path}`, {
        method,
        headers: ghHeaders(cfg),
        body: method === "GET" ? undefined : (args.body as object | undefined),
      });
      return { ok: true, status: 200, data, summary: `${method} ${displayPath} ok` };
    }
    case "vercel": {
      const method = str(args.method, "GET").toUpperCase();
      const path = str(args.path, "/v9/projects");
      const query = (args.query as Record<string, string>) || {};
      if (cfg.teamId && !query.teamId) query.teamId = cfg.teamId;
      const data = await httpJson(path, {
        baseUrl: "https://api.vercel.com",
        method,
        headers: { Authorization: `Bearer ${cfg.token}` },
        body: method === "GET" ? undefined : (args.body as object | undefined),
        query,
      });
      return { ok: true, status: 200, data, summary: `${method} ${path} ok` };
    }
    case "supabase": {
      const method = str(args.method, "POST").toUpperCase();
      const path = str(args.path, "");
      if (!path) throw new ConnectorError("path is required (e.g. /v1/projects)", 400);
      const data = await httpJson(path, {
        baseUrl: "https://api.supabase.com",
        method,
        headers: { Authorization: `Bearer ${cfg.token}` },
        body: args.body as object | undefined,
      });
      return { ok: true, status: 200, data, summary: `${method} ${path} ok` };
    }
    case "telegram": {
      const method = str(args.method, "sendMessage");
      const params = (args.params as Record<string, unknown>) || {};
      if (!params.chat_id && cfg.chatId) params.chat_id = cfg.chatId;
      const data = await httpJson(`https://api.telegram.org/bot${cfg.token}/${method}`, {
        method: "POST",
        body: params,
      });
      return { ok: true, status: 200, data, summary: `telegram ${method} ok` };
    }
    case "instagram": {
      const method = str(args.method, "GET").toUpperCase();
      const path = str(args.path, "/me");
      const params = (args.params as Record<string, string>) || {};
      const data = await httpJson(`https://graph.facebook.com/v21.0${path.startsWith("/") ? path : `/${path}`}`, {
        method,
        query: method === "GET" ? { ...params, access_token: cfg.token } : undefined,
        body: method === "GET" ? undefined : { ...params, access_token: cfg.token },
      });
      return { ok: true, status: 200, data, summary: `instagram ${method} ${path} ok` };
    }
    case "notion": {
      const method = str(args.method, "POST").toUpperCase();
      const path = str(args.path, "/search");
      const data = await httpJson(path, {
        baseUrl: "https://api.notion.com/v1",
        method,
        headers: notionHeaders(cfg),
        body: args.body as object | undefined,
      });
      return { ok: true, status: 200, data, summary: `notion ${method} ${path} ok` };
    }
    case "linear": {
      const query = str(args.query, "");
      if (!query) throw new ConnectorError("query is required (GraphQL)", 400);
      const body: Record<string, unknown> = { query };
      if (args.variables) body.variables = args.variables;
      const data = await httpJson("https://api.linear.app/graphql", {
        method: "POST",
        headers: { Authorization: cfg.token, "Content-Type": "application/json" },
        body,
      });
      return { ok: true, status: 200, data, summary: "linear graphql ok" };
    }
    case "figma": {
      const path = str(args.path, "/v1/me");
      const data = await httpJson(`https://api.figma.com${path.startsWith("/") ? path : `/${path}`}`, {
        headers: { "X-Figma-Token": cfg.token },
      });
      return { ok: true, status: 200, data, summary: `figma ${path} ok` };
    }
    case "mcp": {
      const tool = str(args.tool, "");
      if (!tool) {
        const tools = await mcpListTools(cfg);
        return { ok: true, status: 200, data: tools, summary: `MCP has ${tools.length} tools` };
      }
      const data = await mcpCallTool(cfg, tool, (args.args as Record<string, unknown>) || {});
      return { ok: true, status: 200, data, summary: `mcp ${tool} ok` };
    }
    default:
      throw new ConnectorError("Unknown connector", 400);
  }
}

/* ───────────────────────────── MCP client ───────────────────────────── */

interface McpTool {
  name: string;
  description?: string;
  inputSchema?: Record<string, unknown>;
}
interface McpSession {
  sessionId?: string;
  protocolVersion?: string;
  at: number;
}
const sessions = new Map<string, McpSession>();
const toolCache = new Map<string, { tools: McpTool[]; at: number }>();

function mcpKey(cfg: Record<string, string>) {
  return `${cfg.url}::${cfg.headers || ""}`;
}

function mcpHeaders(cfg: Record<string, string>, session?: string): Record<string, string> {
  let extra: Record<string, string> = {};
  if (cfg.headers) {
    try {
      extra = JSON.parse(cfg.headers);
    } catch {
      throw new ConnectorError("MCP headers must be valid JSON", 400);
    }
  }
  return {
    "Content-Type": "application/json",
    Accept: "application/json, text/event-stream",
    ...extra,
    ...(session ? { "Mcp-Session-Id": session } : {}),
  };
}

async function readRpc(res: Response): Promise<any> {
  const ctype = res.headers.get("content-type") || "";
  if (ctype.includes("text/event-stream")) {
    const text = await res.text();
    for (const block of text.split(/\n\n/)) {
      for (const line of block.split(/\n/)) {
        if (line.startsWith("data:")) {
          try {
            const json = JSON.parse(line.slice(5).trim());
            if (json.result || json.error) return json;
          } catch {
            /* ignore */
          }
        }
      }
    }
    throw new ConnectorError("MCP returned an empty event stream", 502, text.slice(0, 400));
  }
  return res.json();
}

async function rpc(cfg: Record<string, string>, body: Record<string, unknown>, session?: string): Promise<{ json: any; sessionId?: string }> {
  const url = await assertPublicUrl(cfg.url, process.env.ALLOW_INSECURE_MCP === "1");
  const res = await fetch(url, {
    method: "POST",
    headers: mcpHeaders(cfg, session),
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(30000),
    cache: "no-store",
  });
  const sid = res.headers.get("mcp-session-id") || undefined;
  if (!res.ok) {
    const text = await res.text();
    throw new ConnectorError(`MCP ${res.status}: ${text.slice(0, 300)}`, res.status, text.slice(0, 800));
  }
  const json = await readRpc(res);
  if (json?.error) throw new ConnectorError(json.error.message || "MCP error", 502);
  return { json, sessionId: sid };
}

async function mcpInit(cfg: Record<string, string>) {
  const key = mcpKey(cfg);
  const existing = sessions.get(key);
  if (existing && Date.now() - existing.at < 15 * 60_000) return existing;
  const { json, sessionId } = await rpc(cfg, {
    jsonrpc: "2.0",
    id: 1,
    method: "initialize",
    params: {
      protocolVersion: "2025-03-26",
      capabilities: { tools: {}, sampling: {} },
      clientInfo: { name: "grokdesk", version: "1.0.0" },
    },
  });
  const session: McpSession = {
    sessionId,
    protocolVersion: json?.result?.protocolVersion,
    at: Date.now(),
  };
  sessions.set(key, session);
  // best-effort initialized notification
  try {
    await rpc(cfg, { jsonrpc: "2.0", method: "notifications/initialized" }, sessionId);
  } catch {
    /* some servers don't accept notifications */
  }
  return session;
}

export async function mcpListTools(cfg: Record<string, string>, fresh = false): Promise<McpTool[]> {
  const key = mcpKey(cfg);
  const cached = toolCache.get(key);
  if (!fresh && cached && Date.now() - cached.at < 5 * 60_000) return cached.tools;
  const session = await mcpInit(cfg);
  let res;
  try {
    res = await rpc(cfg, { jsonrpc: "2.0", id: 2, method: "tools/list", params: {} }, session.sessionId);
  } catch (err) {
    if (err instanceof ConnectorError && [400, 404].includes(err.status)) {
      sessions.delete(key);
      const retry = await mcpInit(cfg);
      res = await rpc(cfg, { jsonrpc: "2.0", id: 2, method: "tools/list", params: {} }, retry.sessionId);
    } else throw err;
  }
  const tools = (res.json?.result?.tools ?? []) as McpTool[];
  toolCache.set(key, { tools, at: Date.now() });
  return tools;
}

export async function mcpCallTool(cfg: Record<string, string>, name: string, args: Record<string, unknown>) {
  const session = await mcpInit(cfg);
  const res = await rpc(
    cfg,
    { jsonrpc: "2.0", id: 3, method: "tools/call", params: { name, arguments: args } },
    session.sessionId
  );
  const result = res.json?.result;
  if (result?.isError) {
    const text = Array.isArray(result.content) ? result.content.map((c: any) => c.text).filter(Boolean).join("\n") : "MCP tool failed";
    throw new ConnectorError(text.slice(0, 500), 502);
  }
  return result;
}

/* ───────────────────────────── schemas for the agent ───────────────────────────── */

const req = (props: Record<string, unknown>, required: string[]) => ({
  type: "object",
  properties: props,
  required,
  additionalProperties: false,
});

export function connectorToolSchema(c: Connector, mcpTools?: McpTool[]): ToolSchema | null {
  switch (c.type) {
    case "github":
      return {
        type: "function",
        function: {
          name: "github_api",
          description:
            "Authenticated GitHub REST call. Examples: GET /user, GET /repos/{owner}/{repo}/contents/{path}, PUT /repos/{o}/{r}/contents/{path} (body: {message, content:base64, sha}), POST /repos/{o}/{r}/issues (body: {title, body}), GET /search/code?q=... . Never guess repo data — read first.",
          parameters: req(
            {
              method: { type: "string", enum: ["GET", "POST", "PUT", "PATCH", "DELETE"] },
              path: { type: "string", description: "API path starting with /, including any query string" },
              body: { type: "object", description: "JSON body for writes" },
            },
            ["method", "path"]
          ),
        },
      };
    case "vercel":
      return {
        type: "function",
        function: {
          name: "vercel_api",
          description:
            "Authenticated Vercel REST call. Examples: GET /v9/projects, GET /v6/deployments?projectId=…, POST /v13/deployments (body: {name, target:'production', gitSource:{type:'github', repo, ref}}), GET /v3/deployments/{id}/events, POST /v10/projects/{id}/env.",
          parameters: req(
            {
              method: { type: "string", enum: ["GET", "POST", "PATCH", "DELETE"] },
              path: { type: "string", description: "Vercel API path starting with /v" },
              body: { type: "object" },
              query: { type: "object" },
            },
            ["method", "path"]
          ),
        },
      };
    case "supabase":
      return {
        type: "function",
        function: {
          name: "supabase_api",
          description:
            "Supabase Management API. GET /v1/projects lists projects. POST /v1/projects/{ref}/database/query with {query:'select …'} runs SQL (read-only by default). Confirm before DDL/DML writes.",
          parameters: req(
            {
              method: { type: "string", enum: ["GET", "POST", "PATCH", "DELETE"] },
              path: { type: "string", description: "e.g. /v1/projects or /v1/projects/{ref}/database/query" },
              body: { type: "object" },
            },
            ["method", "path"]
          ),
        },
      };
    case "telegram":
      return {
        type: "function",
        function: {
          name: "telegram_api",
          description:
            "Call any Telegram Bot API method. Example: method='sendMessage', params={chat_id, text, parse_mode:'HTML'}. Default chat is applied automatically.",
          parameters: req(
            {
              method: { type: "string", description: "e.g. sendMessage, sendPhoto, getUpdates, getChat" },
              params: { type: "object" },
            },
            ["method"]
          ),
        },
      };
    case "instagram":
      return {
        type: "function",
        function: {
          name: "instagram_api",
          description:
            "Instagram Graph API. GET /{ig-user-id}/media?fields=id,caption,media_url. Publish: POST /{ig-user-id}/media with {image_url, caption} → POST /{ig-user-id}/media_publish with {creation_id}. Access token is added automatically.",
          parameters: req(
            {
              method: { type: "string", enum: ["GET", "POST", "DELETE"] },
              path: { type: "string" },
              params: { type: "object" },
            },
            ["method", "path"]
          ),
        },
      };
    case "notion":
      return {
        type: "function",
        function: {
          name: "notion_api",
          description:
            "Notion API. POST /search {query}, POST /databases/{id}/query, POST /pages {parent, properties, children}, PATCH /blocks/{id}/children. Version header handled.",
          parameters: req(
            {
              method: { type: "string", enum: ["GET", "POST", "PATCH", "DELETE"] },
              path: { type: "string" },
              body: { type: "object" },
            },
            ["method", "path"]
          ),
        },
      };
    case "linear":
      return {
        type: "function",
        function: {
          name: "linear_graphql",
          description:
            "Linear GraphQL. Example: query '{ viewer { name } }' or 'mutation($input: IssueCreateInput!){ issueCreate(input:$input){ issue { id identifier url } } }' with variables.",
          parameters: req(
            { query: { type: "string" }, variables: { type: "object" } },
            ["query"]
          ),
        },
      };
    case "figma":
      return {
        type: "function",
        function: {
          name: "figma_api",
          description: "GET /v1/me, GET /v1/files/{key}?depth=2, GET /v1/files/{key}/nodes?ids=1:2, GET /v1/files/{key}/comments.",
          parameters: req({ path: { type: "string" } }, ["path"]),
        },
      };
    case "mcp": {
      if (mcpTools?.length) {
        const names = mcpTools.map((t) => t.name).slice(0, 40);
        return {
          type: "function",
          function: {
            name: "mcp_call",
            description: `Call a tool on MCP server "${c.name}". Available tools: ${names.join(", ")}. Pass the tool name and an arguments object matching its schema. Use tool="" to list tools.`,
            parameters: req(
              {
                tool: { type: "string", enum: names.length ? names : undefined },
                args: { type: "object" },
              },
              ["tool"]
            ),
          },
        };
      }
      return {
        type: "function",
        function: {
          name: "mcp_call",
          description: `List or call tools on MCP server "${c.name}".`,
          parameters: req({ tool: { type: "string" }, args: { type: "object" } }, []),
        },
      };
    }
    default:
      return null;
  }
}

export function mcpSummary(data: unknown): string {
  return truncateJson(data, 12000);
}

export { truncateJson };
