// Darligod — deploy the panel onto the user's own Cloudflare account.
// POST /api/deploy  { cf_token, worker_name?, bot_token?, admin_chat_id? }
const { randomBytes } = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");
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
  const workerName = String(body.worker_name || "darligod").replace(/[^a-z0-9-_]/g, "").slice(0, 40) || "darligod";
  const dbName = "darligod-db";
  if (!cfToken) return res.status(400).json({ error: "توکن کلودفلر وارد نشده" });

  const H = (extra = {}) => ({
    Authorization: "Bearer " + cfToken,
    "Content-Type": "application/json",
    ...extra
  });
  const cf = async (path, opts = {}) => {
    const r = await fetch("https://api.cloudflare.com/client/v4" + path, {
      ...opts,
      headers: H(opts.headers || {}),
      signal: AbortSignal.timeout(20000)
    });
    const d = await r.json().catch(() => ({}));
    return { status: r.status, data: d };
  };
  const step = [];
  const log = (s) => step.push(s);

  try {
    // 1) verify token
    log("بررسی توکن کلودفلر...");
    const v = await cf("/user/tokens/verify");
    if (!v.data?.success) {
      return res.status(400).json({ error: "توکن نامعتبر است یا منقضی شده", step });
    }

    // 2) account
    log("دریافت اکانت...");
    const acc = await cf("/accounts");
    const accounts = acc.data?.result || [];
    if (!accounts.length) {
      return res.status(400).json({ error: "هیچ اکانت کلودفلری با این توکن پیدا نشد", step });
    }
    const accountId = accounts[0].id;
    log(`اکانت: ${accounts[0].name || accountId.slice(0, 8)}…`);

    if (body.mode === "verify") {
      log("بررسی دسترسی D1 و Workers...");
      const [d1Check, workerCheck] = await Promise.all([
        cf(`/accounts/${accountId}/d1/database`),
        cf(`/accounts/${accountId}/workers/scripts?per_page=1`)
      ]);
      if (!d1Check.data?.success) return res.status(400).json({ error: "دسترسی Account → D1: Edit تأیید نشد", step });
      if (!workerCheck.data?.success) return res.status(400).json({ error: "دسترسی Account → Workers Scripts: Edit تأیید نشد", step });
      return res.status(200).json({ ok: true, account: accounts[0].name || "Cloudflare", account_id: accountId, d1_databases: (d1Check.data.result || []).length, step });
    }

    // 3) workers.dev subdomain
    let subdomain = "";
    try {
      const sd = await cf(`/accounts/${accountId}/workers/subdomain`);
      subdomain = sd.data?.result?.subdomain || "";
      if (!subdomain) {
        subdomain = "darli" + Math.random().toString(36).slice(2, 8);
        log(`ساخت ساب‌دامین workers.dev: ${subdomain}…`);
        await cf(`/accounts/${accountId}/workers/subdomain`, {
          method: "PUT",
          body: JSON.stringify({ subdomain })
        });
      } else {
        log(`ساب‌دامین: ${subdomain}`);
      }
    } catch (e) {
      log("⚠️ ساب‌دامین workers.dev قابل تنظیم نشد (دسترسی Workers Subdomains لازم است)");
    }

    // 4) D1 database
    log("ساخت دیتابیس D1...");
    let dbId = "";
    let create = await cf(`/accounts/${accountId}/d1/database`, {
      method: "POST",
      body: JSON.stringify({ name: dbName })
    });
    if (create.data?.success && create.data?.result?.uuid) {
      dbId = create.data.result.uuid;
      log(`D1 ساخته شد: ${dbName}`);
    } else {
      const list = await cf(`/accounts/${accountId}/d1/database`);
      const found = (list.data?.result || []).find((d) => d.name === dbName);
      if (found) {
        dbId = found.uuid;
        log(`D1 موجود استفاده شد: ${dbName}`);
      } else {
        const msg = create.data?.errors?.[0]?.message || "نامشخص";
        return res.status(400).json({ error: "ساخت D1 ناموفق: " + msg, step });
      }
    }

    // 5) init schema + bot settings
    log("راه‌اندازی اسکیمای دیتابیس...");
    const queries = [
      { sql: `CREATE TABLE IF NOT EXISTS users (
        id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, uuid TEXT NOT NULL,
        conn TEXT NOT NULL DEFAULT 'vless', port TEXT NOT NULL DEFAULT '443', ips TEXT DEFAULT '',
        auto_ip INTEGER NOT NULL DEFAULT 1, ip_count INTEGER NOT NULL DEFAULT 6, limit_gb REAL,
        daily_limit_gb REAL, used_gb REAL NOT NULL DEFAULT 0, limit_days INTEGER, start_fc INTEGER NOT NULL DEFAULT 0,
        first_conn INTEGER, created_at INTEGER NOT NULL, limit_req INTEGER, used_req INTEGER NOT NULL DEFAULT 0,
        ip_limit INTEGER, active_ips TEXT DEFAULT '{}', is_active INTEGER NOT NULL DEFAULT 1,
        frag TEXT DEFAULT '', fp TEXT DEFAULT 'chrome', socks5 TEXT DEFAULT '', note TEXT DEFAULT '',
        last_active INTEGER DEFAULT 0)` },
      { sql: "CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT)" },
      { sql: "CREATE TABLE IF NOT EXISTS daily_usage (username TEXT NOT NULL, day TEXT NOT NULL, bytes INTEGER NOT NULL DEFAULT 0, requests INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(username, day))" }
    ];
    // Telegram credentials may be supplied in the setup form; they are used once and stored in D1.
    // Vercel environment variables remain a backward-compatible fallback.
    const botToken = String(body.bot_token || process.env.BOT_TOKEN || "").trim();
    const adminChat = String(body.admin_chat_id || process.env.ADMIN_CHAT_ID || "").trim();
    const webhookSecret = botToken ? randomBytes(32).toString("hex") : "";
    if (botToken) {
      queries.push({ sql: "INSERT OR REPLACE INTO settings(key,value) VALUES('bot_token',?)", params: [botToken] });
      queries.push({ sql: "INSERT OR REPLACE INTO settings(key,value) VALUES('telegram_webhook_secret',?)", params: [webhookSecret] });
    }
    if (adminChat) {
      queries.push({ sql: "INSERT OR REPLACE INTO settings(key,value) VALUES('admin_chat_id',?)", params: [adminChat] });
    }
    const init = await cf(`/accounts/${accountId}/d1/database/${dbId}/query`, {
      method: "POST",
      body: JSON.stringify({ batch: queries })
    });
    if (!init.data?.success) {
      const detail = (init.data?.errors || []).map((e) => e.message).filter(Boolean).join(" · ") || "نامشخص";
      return res.status(400).json({ error: "راه‌اندازی دیتابیس ناموفق: " + detail, step });
    }
    // Existing databases created by an older release need the new daily limit column.
    const cols = await cf(`/accounts/${accountId}/d1/database/${dbId}/query`, {
      method: "POST",
      body: JSON.stringify({ sql: "PRAGMA table_info(users)" })
    });
    if (!cols.data?.success) {
      const detail = (cols.data?.errors || []).map((e) => e.message).filter(Boolean).join(" · ") || "نامشخص";
      return res.status(400).json({ error: "بررسی ساختار دیتابیس ناموفق: " + detail, step });
    }
    const columns = cols.data?.result?.[0]?.results || [];
    if (!columns.some((c) => c.name === "daily_limit_gb")) {
      const migration = await cf(`/accounts/${accountId}/d1/database/${dbId}/query`, {
        method: "POST",
        body: JSON.stringify({ sql: "ALTER TABLE users ADD COLUMN daily_limit_gb REAL" })
      });
      if (!migration.data?.success) {
        const detail = (migration.data?.errors || []).map((e) => e.message).filter(Boolean).join(" · ") || "نامشخص";
        return res.status(400).json({ error: "به‌روزرسانی ساختار دیتابیس ناموفق: " + detail, step });
      }
    }

    // 6) Read the Worker as a .txt asset. Vercel treats root-level .js files as
    // functions and rewrites ESM exports to CommonJS; Workers need the raw ESM source.
    log("بارگذاری سورس خام Worker از فایل‌های همراه استقرار...");
    let source;
    try { source = fs.readFileSync(path.join(__dirname, "..", "worker-source.txt"), "utf8"); }
    catch (e) { return res.status(500).json({ error: "سورس خام Worker داخل بستهٔ استقرار نیست: " + e.message, step }); }
    if (!source.includes('const BRAND = "Darligod"') || source.length < 12000) {
      return res.status(500).json({ error: "سورس Worker همراه استقرار معتبر یا کامل نیست", step });
    }
    log(`سورس آماده شد (${(source.length / 1024).toFixed(0)} KB)`);
    const proto = (req.headers["x-forwarded-proto"] || "https").split(",")[0].trim();
    const host = req.headers.host;

    // 7) upload worker script with D1 binding
    log("استقرار ورکر روی کلودفلر...");
    const metadata = {
      main_module: "worker.js",
      compatibility_date: "2026-12-01",
      bindings: [{ name: "DB", type: "d1", database_id: dbId }]
    };
    const fd = new FormData();
    fd.append("metadata", new Blob([JSON.stringify(metadata)], { type: "application/json" }));
    fd.append("worker.js", new Blob([source], { type: "application/javascript+module" }), "worker.js");
    const put = await fetch(
      `https://api.cloudflare.com/client/v4/accounts/${accountId}/workers/scripts/${workerName}`,
      { method: "PUT", headers: { Authorization: "Bearer " + cfToken }, body: fd, signal: AbortSignal.timeout(60000) }
    );
    const putData = await put.json().catch(() => ({}));
    if (!put.ok || putData.success === false) {
      const msg = putData?.errors?.[0]?.message || `HTTP ${put.status}`;
      let hint = "";
      if (put.status === 403 || /permission|authorized/i.test(msg)) {
        hint = " — توکن دسترسی Workers Scripts: Edit و D1: Edit ندارد";
      }
      return res.status(400).json({ error: "استقرار ورکر ناموفق: " + msg + hint, step });
    }
    log("✅ سورس Worker آپلود شد؛ فعال‌سازی آدرس workers.dev...");
    // Uploading a script does not necessarily publish it on workers.dev.
    const publish = await cf(`/accounts/${accountId}/workers/scripts/${workerName}/subdomain`, {
      method: "POST",
      body: JSON.stringify({ enabled: true })
    });
    if (!publish.data?.success || publish.data?.result?.enabled === false) {
      const detail = (publish.data?.errors || []).map((e) => e.message).filter(Boolean).join(" · ") || "Cloudflare آدرس workers.dev را فعال نکرد";
      return res.status(400).json({ error: "Worker آپلود شد اما آدرس workers.dev فعال نشد: " + detail, step });
    }
    log("✅ آدرس workers.dev فعال شد");

    const panelUrl = subdomain
      ? `https://${workerName}.${subdomain}.workers.dev`
      : `https://${workerName}.workers.dev`;

    // 8) Verify the uploaded Worker actually executes before reporting deployment success.
    log("بررسی اجرای واقعی Worker و اتصال D1...");
    let healthOk = false;
    let healthFailure = "پاسخ دریافت نشد";
    for (let attempt = 1; attempt <= 4; attempt++) {
      try {
        const healthRes = await fetch(`${panelUrl}/healthz`, { signal: AbortSignal.timeout(10000) });
        const healthText = await healthRes.text();
        let healthData = {};
        try { healthData = JSON.parse(healthText); } catch {}
        if (healthRes.ok && healthData.ok === true && healthData.database === "ok") {
          healthOk = true;
          break;
        }
        healthFailure = `HTTP ${healthRes.status}: ${healthText.slice(0, 500)}`;
      } catch (e) {
        healthFailure = String(e.message || e);
      }
      if (attempt < 4) await new Promise((resolve) => setTimeout(resolve, 1200));
    }
    if (!healthOk) {
      log("❌ تست اجرای Worker ناموفق شد: " + healthFailure);
      return res.status(502).json({
        error: "فایل آپلود و آدرس workers.dev فعال شد، اما اجرای Worker یا اتصال D1 در تست سلامت موفق نبود. خطای گزارش‌شده: " + healthFailure,
        panel_url: panelUrl,
        step
      });
    }
    log("✅ Worker اجرا شد و اتصال D1 سالم است");

    // 9) telegram webhook
    let webhook = { ok: false, detail: "BOT_TOKEN تنظیم نشده" };
    if (botToken) {
      log("اتصال ربات تلگرام...");
      try {
        const whUrl = `${proto}://${host}/api/tg?panel=${encodeURIComponent(panelUrl)}`;
        const wh = await fetch(`https://api.telegram.org/bot${botToken}/setWebhook`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ url: whUrl, secret_token: webhookSecret, allowed_updates: ["message"] }),
          signal: AbortSignal.timeout(15000)
        });
        const whData = await wh.json().catch(() => ({}));
        webhook = whData.ok
          ? { ok: true, detail: "وب‌هوک ربات وصل شد" }
          : { ok: false, detail: whData.description || "خطای ناشناخته" };
        log(webhook.ok ? "✅ ربات تلگرام وصل شد" : "⚠️ ربات: " + webhook.detail);
      } catch (e) {
        webhook = { ok: false, detail: String(e.message || e) };
        log("⚠️ خطا در اتصال ربات");
      }
    }

    return res.status(200).json({
      ok: true,
      panel_url: panelUrl,
      d1: dbName,
      worker: workerName,
      webhook,
      step
    });
  } catch (e) {
    return res.status(500).json({ error: "خطای سرور: " + (e.message || e), step });
  }
}
