// Darligod — serverless Telegram bot webhook.
// URL shape: /api/tg?panel=https://xxx.workers.dev
"use strict";
const TOKEN = process.env.BOT_TOKEN || "";

async function tg(method, payload) {
  const r = await fetch(`https://api.telegram.org/bot${TOKEN}/${method}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(15000)
  });
  return r.json().catch(() => ({}));
}
function send(chatId, text, extra = {}) {
  return tg("sendMessage", { chat_id: chatId, text, ...extra });
}

async function panelCall(panel, token, path, opts = {}) {
  const r = await fetch(panel + path, {
    ...opts,
    headers: {
      "Content-Type": "application/json",
      "X-Bot-Token": token,
      ...(opts.headers || {})
    },
    signal: AbortSignal.timeout(15000)
  });
  const d = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(d.error || "خطای پنل (" + r.status + ")");
  return d;
}

const HELP = `⚡ ربات Darligod

/start — راهنما
/id — نمایش شناسهٔ عددی خودت برای تنظیم مدیر
/stats — آمار کل پنل
/users — لیست کاربران
/new <نام> <گیگ> <روز> — ساخت کاربر (گیگ و روز اختیاری)
  مثال: /new ali 20 30
/sub <نام> — لینک اشتراک کاربر
/on <نام> — فعال‌سازی
/off <نام> — غیرفعال‌سازی
/del <نام> — حذف کاربر`;

module.exports = async function handler(req, res) {
  if (req.method !== "POST") return res.status(200).send("ok");
  if (!TOKEN) return res.status(500).json({ error: "BOT_TOKEN missing" });

  const panel = new URL(req.url, "http://x").searchParams.get("panel") || "";
  if (!panel) return res.status(400).json({ error: "panel param missing" });

  let update = {};
  try { update = typeof req.body === "object" ? req.body : JSON.parse(req.body || "{}"); } catch {}
  const msg = update.message || update.edited_message;
  if (!msg || !msg.text) return res.status(200).json({ ok: true });

  const chatId = msg.chat.id;
  const sender = String(msg.from?.id || "");
  const text = msg.text.trim();
  const [cmdRaw, ...args] = text.split(/\s+/);
  if (!/^\/[a-z]/i.test(cmdRaw || "")) return res.status(200).json({ ok: true });
  const cmd = (cmdRaw || "").toLowerCase().replace(/^\/[a-z]+@?[A-Za-z0-9_]*$/, (m) => m.split("@")[0]);

  try {
    // optional admin restriction
    let adminId = "";
    try {
      const cfg = await panelCall(panel, TOKEN, "/api/bot/config?token=" + encodeURIComponent(TOKEN));
      adminId = String(cfg.admin_chat_id || "");
    } catch { /* panel may not be ready */ }
    if (cmd === "/id") {
      await send(chatId, "شناسهٔ عددی شما: " + sender + "\\nآن را فقط به‌عنوان ADMIN_CHAT_ID در تنظیمات امن Vercel وارد کنید.");
      return res.status(200).json({ ok: true });
    }
    if (!adminId && !["/start", "/help"].includes(cmd)) {
      await send(chatId, "ربات هنوز مدیر امن ندارد. ابتدا /id را بفرستید، سپس ADMIN_CHAT_ID را در Vercel تنظیم و استقرار پنل را دوباره اجرا کنید.");
      return res.status(200).json({ ok: true });
    }
    if (adminId && adminId !== sender && !["/start", "/help"].includes(cmd)) {
      return res.status(200).json({ ok: true });
    }

    if (cmd === "/start" || cmd === "/help") {
      await send(chatId, HELP + "\n\n🔗 پنل: " + panel + "/panel");
      return res.status(200).json({ ok: true });
    }

    if (cmd === "/ping") {
      await send(chatId, "pong ✅");
      return res.status(200).json({ ok: true });
    }

    if (cmd === "/stats") {
      const s = await panelCall(panel, TOKEN, "/api/stats");
      await send(chatId,
        `📊 آمار Darligod\nکل کاربران: ${s.total}\nفعال: ${s.active}\nجمع مصرف: ${s.total_gb.toFixed(2)} GB`);
      return res.status(200).json({ ok: true });
    }

    if (cmd === "/users") {
      const d = await panelCall(panel, TOKEN, "/api/users");
      const users = d.users || [];
      if (!users.length) { await send(chatId, "هنوز کاربری ساخته نشده."); return res.status(200).json({ ok: true }); }
      const lines = users.slice(0, 40).map((u) => {
        const st = u.is_active === 1 && !u.expired ? "🟢" : "🔴";
        const gb = u.limit_gb ? `${u.live_gb.toFixed(1)}/${u.limit_gb}GB` : `${u.live_gb.toFixed(1)}GB`;
        const dl = u.limit_days ? ` · ${u.expired ? "منقضی" : "روز " + Math.max(0, Math.ceil(((u.start_fc === 1 ? (u.first_conn || u.created_at) : u.created_at) + u.limit_days * 86400000 - Date.now()) / 86400000))}` : "";
        return `${st} ${u.username} — ${gb}${dl}`;
      });
      await send(chatId, `👥 کاربران (${users.length}):\n\n` + lines.join("\n") + (users.length > 40 ? "\n…" : ""));
      return res.status(200).json({ ok: true });
    }

    if (cmd === "/new") {
      const name = (args[0] || "").trim();
      if (!/^[a-zA-Z0-9_-]{2,32}$/.test(name)) {
        await send(chatId, "نام کاربری نامعتبر است.\nمثال: /new ali 20 30");
        return res.status(200).json({ ok: true });
      }
      const gb = parseFloat(args[1]);
      const days = parseInt(args[2]);
      const created = await panelCall(panel, TOKEN, "/api/users", {
        method: "POST",
        body: JSON.stringify({
          username: name,
          limit_gb: gb > 0 ? gb : null,
          limit_days: days > 0 ? days : null
        })
      });
      const u = created.user || {};
      const sub = `${panel}/sub/${encodeURIComponent(name)}`;
      const status = `${panel}/status/${encodeURIComponent(name)}`;
      await send(chatId,
        `✅ کاربر «${name}» ساخته شد\n` +
        `📦 حجم: ${u.limit_gb || "نامحدود"} GB · 📅 روز: ${u.limit_days || "نامحدود"}\n` +
        `uuid: ${u.uuid}\n\n📋 ساب:\n${sub}\n\n📊 وضعیت:\n${status}`);
      return res.status(200).json({ ok: true });
    }

    if (cmd === "/sub") {
      const name = (args[0] || "").trim();
      if (!name) { await send(chatId, "مثال: /sub ali"); return res.status(200).json({ ok: true }); }
      const d = await panelCall(panel, TOKEN, "/api/users");
      const u = (d.users || []).find((x) => x.username.toLowerCase() === name.toLowerCase());
      if (!u) { await send(chatId, "کاربر پیدا نشد: " + name); return res.status(200).json({ ok: true }); }
      await send(chatId,
        `📋 اشتراک «${u.username}»:\n\n${panel}/sub/${encodeURIComponent(u.username)}\n\n` +
        `yaml:\n${panel}/yaml/${encodeURIComponent(u.username)}\n\n` +
        `وضعیت:\n${panel}/status/${encodeURIComponent(u.username)}`);
      return res.status(200).json({ ok: true });
    }

    if (cmd === "/on" || cmd === "/off" || cmd === "/del") {
      const name = (args[0] || "").trim();
      if (!name) { await send(chatId, `مثال: ${cmd} ali`); return res.status(200).json({ ok: true }); }
      if (cmd === "/del") {
        await panelCall(panel, TOKEN, "/api/users/" + encodeURIComponent(name), { method: "DELETE" });
        await send(chatId, `🗑 کاربر «${name}» حذف شد`);
      } else {
        const d = await panelCall(panel, TOKEN, "/api/users");
        const u = (d.users || []).find((x) => x.username.toLowerCase() === name.toLowerCase());
        if (!u) { await send(chatId, "کاربر پیدا نشد"); return res.status(200).json({ ok: true }); }
        const enable = cmd === "/on";
        await panelCall(panel, TOKEN, "/api/users/" + encodeURIComponent(u.username), {
          method: "PUT",
          body: JSON.stringify({ action: "set_active", is_active: enable })
        });
        await send(chatId, `✏️ «${u.username}» ${enable ? "فعال" : "غیرفعال"} شد`);
      }
      return res.status(200).json({ ok: true });
    }

    await send(chatId, HELP);
    return res.status(200).json({ ok: true });
  } catch (e) {
    try { await send(chatId, "❌ خطا: " + (e.message || e)); } catch {}
    return res.status(200).json({ ok: true, error: String(e.message || e) });
  }
}
