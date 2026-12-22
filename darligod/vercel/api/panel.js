// Darligod — secure Vercel-to-Cloudflare control plane.
// The Cloudflare token is accepted per request and is never persisted by this function.
"use strict";
const { randomUUID } = require("node:crypto");
const DB_NAME = "darligod-db";

async function cfFetch(cfToken, path, opts = {}) {
  const r = await fetch("https://api.cloudflare.com/client/v4" + path, {
    ...opts,
    headers: { Authorization: "Bearer " + cfToken, "Content-Type": "application/json", ...(opts.headers || {}) },
    signal: AbortSignal.timeout(20000)
  });
  const d = await r.json().catch(() => ({}));
  if (!r.ok || d.success === false) throw new Error(d?.errors?.[0]?.message || `Cloudflare HTTP ${r.status}`);
  return d;
}
async function resolveDb(cfToken) {
  const acc = await cfFetch(cfToken, "/accounts");
  for (const account of acc.result || []) {
    const list = await cfFetch(cfToken, `/accounts/${account.id}/d1/database`);
    const database = (list.result || []).find((d) => d.name === DB_NAME);
    if (database) return { accountId: account.id, accountName: account.name || "Cloudflare", accountTag: account.id, dbId: database.uuid };
  }
  throw new Error("دیتابیس Darligod پیدا نشد؛ ابتدا استقرار پنل را کامل کنید.");
}
async function q(cfToken, db, sql, params = []) {
  const d = await cfFetch(cfToken, `/accounts/${db.accountId}/d1/database/${db.dbId}/query`, {
    method: "POST", body: JSON.stringify({ sql, params })
  });
  return d.result?.[0]?.results || [];
}
function numOrNull(value, min = 0, max = 1e9) {
  if (value === null || value === undefined || value === "") return null;
  const n = Number(value);
  return Number.isFinite(n) && n >= min && n <= max ? n : null;
}
function safePorts(value) {
  const ports = String(value || "443").split(",").map((x) => x.trim()).filter(Boolean);
  if (!ports.length || ports.length > 12 || ports.some((p) => !/^\d{1,5}$/.test(p) || Number(p) < 1 || Number(p) > 65535)) {
    throw new Error("پورت نامعتبر است؛ یک یا چند پورت معتبر و جداشده با ویرگول وارد کنید.");
  }
  return ports.join(",");
}
async function accountUsage(cfToken, db) {
  const start = new Date();
  start.setUTCHours(0, 0, 0, 0);
  const since = start.toISOString();
  const query = `query{viewer{accounts(filter:{accountTag:"${db.accountTag}"}){workers:workersInvocationsAdaptive(limit:10,filter:{datetime_geq:"${since}"}){sum{requests}}d1:d1AnalyticsAdaptiveGroups(limit:10,filter:{datetime_geq:"${since}"}){sum{rowsRead rowsWritten}}}}}`;
  const data = await cfFetch(cfToken, "/graphql", { method: "POST", body: JSON.stringify({ query }) });
  const account = data?.data?.viewer?.accounts?.[0];
  if (!account) throw new Error("Cloudflare آمار این اکانت را برنگرداند؛ دسترسی Analytics را بررسی کنید.");
  return {
    account_name: db.accountName,
    account_id: db.accountId,
    requests_today: account.workers?.[0]?.sum?.requests || 0,
    d1_reads_today: account.d1?.[0]?.sum?.rowsRead || 0,
    d1_writes_today: account.d1?.[0]?.sum?.rowsWritten || 0,
    since_utc: since
  };
}

module.exports = async function handler(req, res) {
  const origin = req.headers?.origin || "";
  if (origin === "https://darligod.vercel.app" || /^https:\/\/[a-z0-9-]+\.pages\.dev$/.test(origin)) {
    res.setHeader("Access-Control-Allow-Origin", origin);
    res.setHeader("Vary", "Origin");
  }
  res.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  let body = {};
  try { body = typeof req.body === "object" ? req.body : JSON.parse(req.body || "{}"); } catch {}
  const cfToken = String(body.cf_token || "").trim();
  const panel = String(body.panel || "").replace(/\/+$/, "");
  const action = String(body.action || "");
  const p = body.payload || {};
  if (!cfToken) return res.status(400).json({ error: "توکن Cloudflare را وارد کنید." });
  let panelUrl;
  try { panelUrl = new URL(panel); } catch { return res.status(400).json({ error: "آدرس پنل نامعتبر است." }); }
  if (panelUrl.protocol !== "https:") return res.status(400).json({ error: "آدرس پنل باید HTTPS باشد." });

  try {
    const db = await resolveDb(cfToken);

    if (action === "overview" || action === "stats") {
      const today = new Date().toISOString().slice(0, 10);
      const [totals] = await q(cfToken, db, "SELECT COUNT(*) total, COALESCE(SUM(used_gb),0) gb FROM users");
      const [active] = await q(cfToken, db, "SELECT COUNT(*) c FROM users WHERE is_active=1");
      const [daily] = await q(cfToken, db, "SELECT COALESCE(SUM(bytes),0) bytes, COALESCE(SUM(requests),0) requests FROM daily_usage WHERE day=?", [today]);
      const [online] = await q(cfToken, db, "SELECT COUNT(*) c FROM users WHERE is_active=1 AND last_active>=?", [Date.now() - 180000]);
      const weekStart = new Date(Date.now() - 6 * 86400000).toISOString().slice(0, 10);
      const trend = await q(cfToken, db, "SELECT day, COALESCE(SUM(bytes),0) bytes FROM daily_usage WHERE day>=? GROUP BY day ORDER BY day", [weekStart]);
      let cloud = null;
      try { cloud = await accountUsage(cfToken, db); } catch { /* analytics access is optional */ }
      return res.status(200).json({
        ok: true, account: { name: db.accountName, id: db.accountId },
        total: totals?.total || 0, active: active?.c || 0, online: online?.c || 0,
        total_gb: totals?.gb || 0, daily_gb: (daily?.bytes || 0) / (1024 ** 3),
        daily_requests: daily?.requests || 0, trend: trend.map((x) => ({ day: x.day, gb: Number(x.bytes || 0) / (1024 ** 3) })), cloudflare: cloud, day: today
      });
    }

    if (action === "users") {
      const rows = await q(cfToken, db, "SELECT * FROM users ORDER BY id DESC");
      return res.status(200).json({ ok: true, users: rows });
    }

    if (action === "create") {
      const username = String(p.username || "").trim();
      if (!/^[a-zA-Z0-9_-]{2,32}$/.test(username)) throw new Error("نام کاربری باید ۲ تا ۳۲ نویسه و شامل حروف انگلیسی، عدد، _ یا - باشد.");
      const exists = await q(cfToken, db, "SELECT id FROM users WHERE username=?", [username]);
      if (exists.length) throw new Error("این نام کاربری قبلاً استفاده شده است.");
      const uuid = p.uuid && /^[0-9a-f-]{36}$/i.test(p.uuid) ? p.uuid : randomUUID();
      const ports = safePorts(p.port);
      const conn = ["vless", "trojan", "both"].includes(p.conn) ? p.conn : "vless";
      const fp = ["chrome", "safari", "firefox", "ios", "android", "edge"].includes(p.fp) ? p.fp : "chrome";
      const gb = numOrNull(p.limit_gb);
      const daily = numOrNull(p.daily_limit_gb);
      const days = numOrNull(p.limit_days, 1, 36500);
      const reqLimit = numOrNull(p.limit_req, 1);
      const ipLimit = numOrNull(p.ip_limit, 1, 1000);
      await q(cfToken, db,
        `INSERT INTO users (username,uuid,conn,port,ips,auto_ip,ip_count,limit_gb,daily_limit_gb,limit_days,start_fc,created_at,limit_req,ip_limit,frag,fp,socks5,note)
         VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)`,
        [username, uuid, conn, ports, String(p.ips || "").slice(0, 4000), p.auto_ip === false ? 0 : 1,
          Math.min(Math.max(parseInt(p.ip_count, 10) || 6, 0), 30), gb, daily, days,
          p.start_fc ? 1 : 0, Date.now(), reqLimit, ipLimit, String(p.frag || "").slice(0, 40), fp,
          String(p.socks5 || "").slice(0, 300), String(p.note || "").slice(0, 200)]
      );
      const sub = `${panelUrl.origin}/sub/${encodeURIComponent(username)}`;
      return res.status(200).json({ ok: true, username, uuid, sub, yaml: `${panelUrl.origin}/yaml/${encodeURIComponent(username)}`, status: `${panelUrl.origin}/status/${encodeURIComponent(username)}` });
    }

    if (action === "edit") {
      const username = String(p.username || "").trim();
      if (!/^[a-zA-Z0-9_-]{2,32}$/.test(username)) throw new Error("نام کاربری نامعتبر است.");
      const existing = await q(cfToken, db, "SELECT * FROM users WHERE username=?", [username]);
      if (!existing.length) throw new Error("کاربر پیدا نشد.");
      const u = existing[0];
      const newName = String(p.new_username || username).trim();
      if (!/^[a-zA-Z0-9_-]{2,32}$/.test(newName)) throw new Error("نام جدید نامعتبر است.");
      await q(cfToken, db,
        "UPDATE users SET username=?,conn=?,port=?,limit_gb=?,daily_limit_gb=?,limit_days=?,start_fc=?,limit_req=?,ip_limit=?,fp=?,ip_count=?,auto_ip=?,ips=?,socks5=?,frag=?,note=? WHERE username=?",
        [newName, ["vless","trojan","both"].includes(p.conn) ? p.conn : u.conn, safePorts(p.port || u.port),
          numOrNull(p.limit_gb), numOrNull(p.daily_limit_gb), numOrNull(p.limit_days, 1, 36500), p.start_fc ? 1 : 0,
          numOrNull(p.limit_req, 1), numOrNull(p.ip_limit, 1, 1000), ["chrome","safari","firefox","ios","android","edge"].includes(p.fp) ? p.fp : u.fp,
          Math.min(Math.max(parseInt(p.ip_count, 10) || 6, 0), 30), p.auto_ip === false ? 0 : 1,
          String(p.ips || "").slice(0, 4000), String(p.socks5 || "").slice(0, 300), String(p.frag || "").slice(0, 40), String(p.note || "").slice(0, 200), username]
      );
      return res.status(200).json({ ok: true });
    }

    if (["toggle", "set_active"].includes(action)) {
      const username = String(p.username || "");
      if (action === "set_active") await q(cfToken, db, "UPDATE users SET is_active=? WHERE username=?", [p.is_active ? 1 : 0, username]);
      else await q(cfToken, db, "UPDATE users SET is_active=CASE WHEN is_active=1 THEN 0 ELSE 1 END WHERE username=?", [username]);
      return res.status(200).json({ ok: true });
    }
    if (action === "delete") {
      const username = String(p.username || "");
      await q(cfToken, db, "DELETE FROM daily_usage WHERE username=?", [username]);
      await q(cfToken, db, "DELETE FROM users WHERE username=?", [username]);
      return res.status(200).json({ ok: true });
    }
    if (action === "reset") {
      const username = String(p.username || "");
      if (p.what === "daily") await q(cfToken, db, "DELETE FROM daily_usage WHERE username=? AND day=?", [username, new Date().toISOString().slice(0, 10)]);
      else if (p.what === "req") await q(cfToken, db, "UPDATE users SET used_req=0,is_active=1 WHERE username=?", [username]);
      else await q(cfToken, db, "UPDATE users SET used_gb=0,is_active=1 WHERE username=?", [username]);
      return res.status(200).json({ ok: true });
    }
    if (action === "account_usage") return res.status(200).json({ ok: true, ...(await accountUsage(cfToken, db)) });

    return res.status(400).json({ error: "عملیات ناشناخته است." });
  } catch (e) {
    return res.status(400).json({ error: e.message || String(e) });
  }
};
