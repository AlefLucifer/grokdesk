// Darligod — Vercel dashboard proxy to Cloudflare D1 REST.
// POST { cf_token, panel, action, payload }  — token is used per-request, never stored.
"use strict";
const { randomUUID } = require("node:crypto");
const DB_NAME = "darligod-db";

async function cfFetch(cfToken, path, opts = {}) {
  const r = await fetch("https://api.cloudflare.com/client/v4" + path, {
    ...opts,
    headers: {
      Authorization: "Bearer " + cfToken,
      "Content-Type": "application/json",
      ...(opts.headers || {})
    },
    signal: AbortSignal.timeout(20000)
  });
  const d = await r.json().catch(() => ({}));
  if (!r.ok || d.success === false) {
    const msg = d?.errors?.[0]?.message || `HTTP ${r.status}`;
    throw new Error(msg);
  }
  return d;
}
async function resolveDb(cfToken) {
  const acc = await cfFetch(cfToken, "/accounts");
  const accounts = acc.result || [];
  if (!accounts.length) throw new Error("اکانتی با این توکن پیدا نشد");
  for (const a of accounts) {
    const list = await cfFetch(cfToken, `/accounts/${a.id}/d1/database`);
    const db = (list.result || []).find((d) => d.name === DB_NAME);
    if (db) return { accountId: a.id, dbId: db.uuid };
  }
  throw new Error("دیتابیس Darligod پیدا نشد — اول پنل را بسازید");
}
async function q(cfToken, db, sql, params = []) {
  const d = await cfFetch(cfToken, `/accounts/${db.accountId}/d1/database/${db.dbId}/query`, {
    method: "POST",
    body: JSON.stringify({ sql, params })
  });
  return d.result?.[0]?.results || [];
}

module.exports = async function handler(req, res) {
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  let body = {};
  try { body = typeof req.body === "object" ? req.body : JSON.parse(req.body || "{}"); } catch {}
  const cfToken = String(body.cf_token || "").trim();
  const panel = String(body.panel || "").replace(/\/+$/, "");
  const action = String(body.action || "");
  const p = body.payload || {};
  if (!cfToken) return res.status(400).json({ error: "توکن کلودفلر لازم است" });
  if (!/^https:\/\//.test(panel)) return res.status(400).json({ error: "آدرس پنل نامعتبر است" });

  try {
    const db = await resolveDb(cfToken);

    if (action === "stats") {
      const [t] = await q(cfToken, db, "SELECT COUNT(*) total, COALESCE(SUM(used_gb),0) gb FROM users");
      const [a] = await q(cfToken, db, "SELECT COUNT(*) c FROM users WHERE is_active=1");
      return res.status(200).json({ ok: true, total: t?.total || 0, active: a?.c || 0, gb: t?.gb || 0 });
    }

    if (action === "users") {
      const rows = await q(cfToken, db, "SELECT * FROM users ORDER BY id DESC");
      return res.status(200).json({ ok: true, users: rows });
    }

    if (action === "create") {
      const username = String(p.username || "").trim();
      if (!/^[a-zA-Z0-9_-]{2,32}$/.test(username)) {
        return res.status(400).json({ error: "نام کاربری نامعتبر" });
      }
      const exists = await q(cfToken, db, "SELECT id FROM users WHERE username = ?", [username]);
      if (exists.length) return res.status(400).json({ error: "نام تکراری است" });
      const uuid = randomUUID();
      const now = Date.now();
      await q(cfToken, db,
        `INSERT INTO users (username, uuid, conn, port, limit_gb, limit_days, limit_req, ip_limit, created_at, auto_ip, ip_count, fp)
         VALUES (?,?,?,?,?,?,?,?,?,?,?,?)`,
        [
          username, uuid,
          ["vless", "trojan", "both"].includes(p.conn) ? p.conn : "vless",
          String(p.port || "443").replace(/[^\d,]/g, "") || "443",
          p.limit_gb ? parseFloat(p.limit_gb) : null,
          p.limit_days ? parseInt(p.limit_days) : null,
          p.limit_req ? parseInt(p.limit_req) : null,
          p.ip_limit ? parseInt(p.ip_limit) : null,
          now, 1, 6, "chrome"
        ]
      );
      return res.status(200).json({ ok: true, username, uuid, sub: `${panel}/sub/${encodeURIComponent(username)}` });
    }

    if (action === "toggle") {
      const username = String(p.username || "");
      await q(cfToken, db, "UPDATE users SET is_active = CASE WHEN is_active=1 THEN 0 ELSE 1 END WHERE username = ?", [username]);
      return res.status(200).json({ ok: true });
    }

    if (action === "delete") {
      const username = String(p.username || "");
      await q(cfToken, db, "DELETE FROM users WHERE username = ?", [username]);
      return res.status(200).json({ ok: true });
    }

    if (action === "reset") {
      const username = String(p.username || "");
      const what = p.what === "req" ? "used_req" : "used_gb";
      await q(cfToken, db, `UPDATE users SET ${what} = 0, is_active = 1 WHERE username = ?`, [username]);
      return res.status(200).json({ ok: true });
    }

    return res.status(400).json({ error: "action ناشناخته" });
  } catch (e) {
    return res.status(400).json({ error: e.message || String(e) });
  }
}
