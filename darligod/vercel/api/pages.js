// Publish the dashboard's static UI to Cloudflare Pages Direct Upload.
// The dynamic control-plane API remains on Vercel and is called by the Pages UI.
"use strict";
const { blake3 } = require("@noble/hashes/blake3");

function json(res, status, value) { return res.status(status).json(value); }
function cloudflareError(data, status) {
  return data?.errors?.map((e) => e.message).filter(Boolean).join(" · ") || `Cloudflare HTTP ${status}`;
}
async function cf(token, path, options = {}) {
  const response = await fetch("https://api.cloudflare.com/client/v4" + path, {
    ...options,
    headers: { Authorization: "Bearer " + token, ...(options.body instanceof FormData ? {} : { "Content-Type": "application/json" }), ...(options.headers || {}) },
    signal: AbortSignal.timeout(25000)
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok || data.success === false) throw new Error(cloudflareError(data, response.status));
  return data;
}
function validProjectName(value) {
  return /^[a-z0-9][a-z0-9-]{0,57}$/.test(value);
}
function assetKey(contents, name) {
  const b64 = contents.toString("base64");
  const ext = name.includes(".") ? name.split(".").pop().toLowerCase() : "";
  return Buffer.from(blake3(Buffer.from(b64 + ext, "utf8"))).toString("hex").slice(0, 32);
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
  if (req.method !== "POST") return json(res, 405, { error: "method not allowed" });
  let body = {};
  try { body = typeof req.body === "object" ? req.body : JSON.parse(req.body || "{}"); } catch {}
  const token = String(body.cf_token || "").trim();
  const project = String(body.project_name || "darligod-panel").trim().toLowerCase();
  if (!token) return json(res, 400, { error: "برای ساخت پروژهٔ Pages، توکن Cloudflare را وارد کنید." });
  if (!validProjectName(project)) return json(res, 400, { error: "نام Pages باید با حروف کوچک، عدد و خط تیره باشد (حداکثر ۵۸ نویسه)." });

  try {
    const verify = await cf(token, "/user/tokens/verify");
    if (verify.result?.status !== "active") throw new Error("توکن Cloudflare فعال نیست.");
    const accounts = await cf(token, "/accounts");
    const account = accounts.result?.[0];
    if (!account?.id) throw new Error("برای این توکن اکانت Cloudflare پیدا نشد.");

    let projectExists = false;
    try {
      const projects = await cf(token, `/accounts/${account.id}/pages/projects`);
      projectExists = (projects.result || []).some((item) => item.name === project);
    } catch (e) {
      throw new Error("برای Cloudflare Pages دسترسی Account → Pages: Edit لازم است. " + e.message);
    }
    if (!projectExists) {
      await cf(token, `/accounts/${account.id}/pages/projects`, {
        method: "POST", body: JSON.stringify({ name: project, production_branch: "main" })
      });
    }

    // The UI asset is fetched from this project's current Vercel deployment.
    const host = req.headers?.host || "darligod.vercel.app";
    const proto = (req.headers?.["x-forwarded-proto"] || "https").split(",")[0].trim();
    const page = await fetch(`${proto}://${host}/`, { signal: AbortSignal.timeout(20000) });
    if (!page.ok) throw new Error("دریافت صفحهٔ ورود از استقرار Vercel ناموفق بود.");
    const html = Buffer.from(await page.text(), "utf8");
    if (!html.toString("utf8").includes("DARLIGOD")) throw new Error("فایل صفحهٔ مدیریت معتبر نیست.");
    const key = assetKey(html, "index.html");
    const manifest = { "/index.html": key };

    const uploadToken = await cf(token, `/accounts/${account.id}/pages/projects/${project}/upload-token`);
    const jwt = uploadToken.result?.jwt;
    if (!jwt) throw new Error("Cloudflare توکن بارگذاری Pages برنگرداند؛ مجوز Pages را بررسی کنید.");

    const missing = await cf(jwt, "/pages/assets/check-missing", {
      method: "POST", body: JSON.stringify({ hashes: [key] }), headers: { Authorization: "Bearer " + jwt }
    });
    const missingHashes = Array.isArray(missing.result) ? missing.result : (missing.result?.keys || missing.result?.hashes || []);
    if (missingHashes.includes(key)) {
      await cf(jwt, "/pages/assets/upload", {
        method: "POST", body: JSON.stringify([{ base64: true, key, metadata: { contentType: "text/html; charset=utf-8" }, value: html.toString("base64") }]),
        headers: { Authorization: "Bearer " + jwt }
      });
    }
    await cf(jwt, "/pages/assets/upsert-hashes", {
      method: "POST", body: JSON.stringify({ hashes: [key] }), headers: { Authorization: "Bearer " + jwt }
    });

    const form = new FormData();
    form.append("manifest", JSON.stringify(manifest));
    form.append("branch", "main");
    form.append("commit_dirty", "false");
    const deployment = await cf(token, `/accounts/${account.id}/pages/projects/${project}/deployments`, { method: "POST", body: form });
    const result = deployment.result || {};
    const pagesUrl = result.url ? (result.url.startsWith("http") ? result.url : `https://${result.url}`) : `https://${project}.pages.dev`;
    return json(res, 200, {
      ok: true, project, account: account.name || "Cloudflare", url: pagesUrl,
      deployment_id: result.id || null,
      note: "رابط Pages میزبانی رابط کاربری را انجام می‌دهد؛ APIهای امن همچنان از Vercel سرو می‌شوند."
    });
  } catch (error) {
    return json(res, 400, { error: error.message || String(error) });
  }
};
