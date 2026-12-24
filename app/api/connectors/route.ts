import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import {
  deleteConnector,
  getConnector,
  getConnectors,
  openConfig,
  saveConnector,
  sealedConnector,
} from "@/lib/server/state";
import { verifyConnector, mcpListTools } from "@/lib/connectors/server";
import { connectorDef } from "@/lib/connectors/definitions";
import type { Connector, ConnectorType } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 60;

const PLACEHOLDER = "•••• saved";

function sanitize(c: Connector) {
  const cfg: Record<string, string> = {};
  const def = connectorDef(c.type);
  for (const [k, v] of Object.entries(c.config)) {
    const field = def?.fields.find((f) => f.key === k);
    cfg[k] = field?.secret && v ? PLACEHOLDER : v;
  }
  return {
    id: c.id,
    type: c.type,
    name: c.name,
    status: c.status,
    config: cfg,
    meta: c.meta,
    lastCheck: c.lastCheck,
    lastError: c.lastError,
    createdAt: c.createdAt,
  };
}

function mergeSecret(existing: Connector | undefined, type: ConnectorType, incoming: Record<string, string>) {
  const prev = existing ? openConfig(existing) : {};
  const merged: Record<string, string> = {};
  for (const [k, v] of Object.entries(incoming)) {
    if (v === PLACEHOLDER) merged[k] = prev[k] ?? "";
    else merged[k] = v;
  }
  // keep previous secrets not included in the form
  for (const [k, v] of Object.entries(prev)) if (!(k in merged)) merged[k] = v;
  return merged;
}

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const id = req.nextUrl.searchParams.get("id");
  if (id) {
    const c = await getConnector(sid, id);
    if (!c) return bad("Not found", 404);
    const cfg = openConfig(c);
    let tools: unknown[] = [];
    if (c.type === "mcp") {
      try {
        tools = await mcpListTools(cfg, true);
      } catch (err) {
        return json({ connector: sanitize(c), tools: [], error: (err as Error).message });
      }
    }
    return json({ connector: sanitize(c), tools });
  }
  const all = await getConnectors(sid);
  return json({ connectors: all.map(sanitize) });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: {
    type?: ConnectorType;
    name?: string;
    config?: Record<string, string>;
    id?: string;
    action?: "verify" | "save";
  };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  const type = body.type;
  if (!type || !connectorDef(type)) return bad("Unknown connector type");
  const config = body.config || {};
  const def = connectorDef(type)!;

  for (const f of def.fields) {
    if (!f.optional && !config[f.key] && !body.id) return bad(`${f.label} is required`);
  }

  if (body.action === "verify") {
    const clean: Record<string, string> = {};
    for (const [k, v] of Object.entries(config)) if (v !== PLACEHOLDER) clean[k] = v;
    const result = await verifyConnector(type, clean);
    return json({ ok: result.ok, summary: result.summary, status: result.status, meta: result.meta });
  }

  if (config.headers && type === "mcp") {
    try {
      JSON.parse(config.headers);
    } catch {
      return bad("MCP headers must be valid JSON");
    }
  }

  const existing = body.id ? await getConnector(sid, body.id) : undefined;
  const merged = mergeSecret(existing, type, config);
  const sealed = sealedConnector(type, body.name?.trim() || existing?.name || def.name, merged);
  const base: Connector = existing
    ? { ...existing, name: body.name?.trim() || existing.name, config: sealed.config }
    : sealed;

  let result;
  try {
    result = await verifyConnector(type, merged);
  } catch (err) {
    result = { ok: false, status: 500, summary: (err as Error).message, data: null, meta: {} };
  }
  base.status = result.ok ? "connected" : "error";
  base.lastCheck = Date.now();
  base.lastError = result.ok ? undefined : result.summary;
  base.meta = result.meta || {};
  if (result.ok && type === "mcp") {
    try {
      const tools = await mcpListTools(merged);
      base.meta = { ...base.meta, tools: tools.length, toolNames: tools.slice(0, 40).map((t) => t.name) };
    } catch {
      /* ignore */
    }
  }

  const all = await saveConnector(sid, base);
  return json({
    connectors: all.map(sanitize),
    connector: sanitize(base),
    ok: result.ok,
    summary: result.summary,
  });
}

export async function DELETE(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const id = req.nextUrl.searchParams.get("id");
  if (!id) return bad("id required");
  const all = await deleteConnector(sid, id);
  return json({ connectors: all.map(sanitize) });
}
