#!/usr/bin/env node
/**
 * Darli Ai smoke test — exercises the real HTTP surface in Demo mode.
 * Usage: node scripts/e2e.mjs [baseUrl]
 * If the deployment uses ACCESS_CODE, pass it as ACCESS_CODE in the env.
 */

const BASE = (process.argv[2] || process.env.BASE_URL || "http://localhost:3000").replace(/\/$/, "");
const SID = `e2e_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
const ACCESS = process.env.ACCESS_CODE || "";

let pass = 0;
let fail = 0;
const failures = [];

function ok(name, detail = "") {
  pass++;
  console.log(`  \x1b[32m✓\x1b[0m ${name}${detail ? ` \x1b[90m— ${detail}\x1b[0m` : ""}`);
}
function bad(name, error) {
  fail++;
  failures.push(`${name}: ${error}`);
  console.log(`  \x1b[31m✗\x1b[0m ${name} \x1b[31m— ${error}\x1b[0m`);
}
function assert(cond, message) {
  if (!cond) throw new Error(message);
}

async function req(path, options = {}) {
  const res = await fetch(`${BASE}${path}`, {
    ...options,
    headers: {
      "x-gd-session": SID,
      ...(ACCESS ? { "x-gd-access": ACCESS } : {}),
      ...(options.body ? { "Content-Type": "application/json" } : {}),
      ...(options.headers || {}),
    },
  });
  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    json = text;
  }
  return { res, json, text };
}

async function chat(prompt, agentMode = true) {
  const res = await fetch(`${BASE}/api/chat`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-gd-session": SID,
      ...(ACCESS ? { "x-gd-access": ACCESS } : {}),
    },
    body: JSON.stringify({
      providerId: "demo",
      model: "demo-engine",
      agentMode,
      messages: [{ role: "user", content: prompt }],
    }),
  });
  if (!res.ok) throw new Error(`chat HTTP ${res.status}: ${(await res.text()).slice(0, 200)}`);
  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  const events = [];
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const lines = buffer.split("\n");
    buffer = lines.pop() || "";
    for (const line of lines) {
      if (!line.trim()) continue;
      try {
        events.push(JSON.parse(line));
      } catch {
        /* ignore */
      }
    }
  }
  return events;
}

async function test(name, fn) {
  try {
    await fn();
  } catch (err) {
    bad(name, err.message);
  }
}

console.log(`\n\x1b[1mDarli Ai smoke test\x1b[0m → ${BASE}\n`);

await test("health endpoint", async () => {
  const { res, json } = await req("/api/health");
  assert(res.ok, `HTTP ${res.status}`);
  assert(json.ok === true, "ok flag missing");
  ok("health endpoint", `storage=${json.storage}, providers=${json.providers.length}`);
});

await test("auth gate", async () => {
  const { res, json } = await req("/api/auth");
  assert(res.ok, `HTTP ${res.status}`);
  if (json.required && !ACCESS) throw new Error("deployment needs ACCESS_CODE env to run the suite");
  ok("auth gate", json.required ? "access code accepted" : "open deployment");
});

await test("providers", async () => {
  const { res, json } = await req("/api/providers");
  assert(res.ok, `HTTP ${res.status}`);
  const ids = json.providers.map((p) => p.id);
  assert(ids.includes("freemodel") && ids.includes("anymodel"), `unexpected providers: ${ids}`);
  for (const p of json.providers) {
    if (!p.hasKey) assert(p.models.length === 0, `${p.id} exposed models without a key`);
  }
  ok("providers", `${json.providers.length} configured · no fake model lists · storage=${json.storage}`);
});

await test("studio image", async () => {
  const { res, json } = await req("/api/studio", {
    method: "POST",
    body: JSON.stringify({ kind: "image", prompt: "neon tiger poster", providerId: "demo", aspect: "square" }),
  });
  assert(res.ok, `HTTP ${res.status}`);
  assert(json.code.includes("<svg"), "expected SVG output");
  ok("studio image", `${json.engine} · ${json.code.length} bytes`);
});

await test("studio video", async () => {
  const { res, json } = await req("/api/studio", {
    method: "POST",
    body: JSON.stringify({ kind: "video", prompt: "AI teaser", providerId: "demo" }),
  });
  assert(res.ok, `HTTP ${res.status}`);
  assert(/<canvas/i.test(json.code), "expected canvas html");
  ok("studio video", `${json.engine} · ${json.code.length} bytes`);
});

await test("studio background job → persisted file", async () => {
  const created = await req("/api/studio/jobs", {
    method: "POST",
    body: JSON.stringify({ kind: "image", prompt: "persistent neon poster", providerId: "demo", engine: "code", aspect: "landscape" }),
  });
  assert(created.res.status === 202, `HTTP ${created.res.status}`);
  const id = created.json.job?.id;
  assert(id, "no job id returned");
  let job = created.json.job;
  for (let i = 0; i < 20 && job.status !== "done" && job.status !== "error"; i++) {
    await new Promise((r) => setTimeout(r, 250));
    const polled = await req(`/api/studio/jobs/${id}`);
    assert(polled.res.ok, `poll HTTP ${polled.res.status}`);
    job = polled.json.job;
  }
  assert(job.status === "done", `job ended as ${job.status}: ${job.error || ""}`);
  assert(job.result?.filePath, "result was not persisted to the workspace");
  const raw = await fetch(`${BASE}/api/workspace?path=${encodeURIComponent(job.result.filePath)}&raw=1&sid=${encodeURIComponent(SID)}`);
  assert(raw.ok, `persisted file HTTP ${raw.status}`);
  ok("studio background job → persisted file", `${id} · ${job.result.filePath}`);
});

await test("manifest + pages", async () => {
  const manifest = await req("/manifest.webmanifest");
  assert(manifest.res.ok, `manifest HTTP ${manifest.res.status}`);
  assert(manifest.json.name.includes("Darli Ai"), "manifest name is not Darli Ai");
  const code = await fetch(`${BASE}/code`).then((r) => r.text());
  assert(/Darli Code/.test(code), "code page missing");
  const build = await fetch(`${BASE}/build`).then((r) => r.text());
  assert(/Build apps/.test(build), "build page missing");
  const home = await fetch(`${BASE}/`).then((r) => r.text());
  assert(/Darli/.test(home), "home page missing brand");
  ok("manifest + pages", "Darli Ai · /code · /build");
});

await test("scaffold + ZIP", async () => {
  const name = `E2E Quest ${Date.now().toString(36)}`;
  const { res, json } = await req("/api/scaffold", {
    method: "POST",
    body: JSON.stringify({ template: "canvas-game", name }),
  });
  assert(res.ok, `scaffold HTTP ${res.status}`);
  assert(json.files.length >= 4, `expected files, got ${json.files?.length}`);
  const zip = await fetch(`${BASE}/api/workspace/zip`, { headers: { "x-gd-session": SID } });
  assert(zip.ok, `zip HTTP ${zip.status}`);
  const buf = Buffer.from(await zip.arrayBuffer());
  assert(buf.subarray(0, 2).toString() === "PK", "ZIP signature missing");
  assert(buf.includes(Buffer.from(json.prefix + "index.html")), "project file missing from ZIP");
  ok("scaffold + ZIP", `${json.files.length} files · ${Math.round(buf.length / 1024)}KB`);
});

async function chatMode(prompt, mode, stopAfter = 0) {
  const controller = new AbortController();
  const res = await fetch(`${BASE}/api/chat`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-gd-session": SID, ...(ACCESS ? { "x-gd-access": ACCESS } : {}) },
    body: JSON.stringify({ providerId: "demo", model: "demo-engine", agentMode: true, mode, messages: [{ role: "user", content: prompt }] }),
    signal: controller.signal,
  });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  const events = [];
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split("\n");
      buffer = lines.pop() || "";
      for (const line of lines) {
        if (!line.trim()) continue;
        try { events.push(JSON.parse(line)); } catch { /* ignore */ }
        if (stopAfter && events.length >= stopAfter) { await reader.cancel(); return events; }
      }
    }
  } catch {
    /* cancelled */
  }
  return events;
}

await test("context budget compaction", async () => {
  const messages = Array.from({ length: 40 }, (_, i) => ({
    role: i % 2 === 0 ? "user" : "assistant",
    content: `turn ${i} ` + "context filler ".repeat(110),
  }));
  const res = await fetch(`${BASE}/api/chat`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-gd-session": SID, ...(ACCESS ? { "x-gd-access": ACCESS } : {}) },
    body: JSON.stringify({
      providerId: "demo",
      model: "demo-engine",
      agentMode: false,
      mode: "chat",
      compact: true,
      contextBudget: 8000,
      messages,
    }),
  });
  assert(res.ok, `HTTP ${res.status}`);
  const text = await res.text();
  assert(/compacted/i.test(text), "long history was not compacted to the context budget");
  ok("context budget compaction", "40 turns → compacted");
});

await test("modes: think + search", async () => {
  const think = await chatMode("Compare two architectures", "think");
  const start = think.find((e) => e.type === "start");
  assert(start?.mode === "think", `unexpected mode ${start?.mode}`);
  assert(think.some((e) => e.type === "done"), "think stream did not finish");
  const search = await chatMode("latest AI news", "search", 1);
  assert(search[0]?.mode === "search", `unexpected search mode ${search[0]?.mode}`);
  ok("modes: think + search", "start.mode correct");
});

let imagePath = "";
await test("simple message skips tools", async () => {
  const events = await chat("hello, how are you?", true);
  assert(events.some((e) => e.type === "done"), "chat did not finish");
  assert(!events.some((e) => e.type === "tool_start"), "a greeting still started a tool");
  assert(events.some((e) => e.type === "status" && /without tool|ابزار/.test(e.message || "")), "tool skip was not reported");
  ok("simple message skips tools", "no schemas · no tool loop");
});

await test("agent loop → image tool", async () => {
  const events = await chat("Generate a poster image for a synthwave coffee brand");
  const toolStart = events.find((e) => e.type === "tool_start" && e.call.name === "generate_image");
  const fileEvent = events.find((e) => e.type === "file");
  const done = events.find((e) => e.type === "done");
  assert(toolStart, "generate_image was not called");
  assert(fileEvent, "no file event emitted");
  assert(done && done.finish !== "error", "stream did not finish");
  imagePath = fileEvent.path;
  ok("agent loop → image tool", `${toolStart.call.name} → ${fileEvent.path}`);
});

await test("agent loop → file tool", async () => {
  const events = await chat("Design a landing page and save it as an artifact");
  const fileEvent = events.find((e) => e.type === "file");
  assert(fileEvent, "no artifact created");
  assert(events.some((e) => e.type === "done"), "stream did not finish");
  ok("agent loop → file tool", fileEvent.path);
});

await test("workspace + binary serving", async () => {
  const { res, json } = await req("/api/workspace");
  assert(res.ok, `HTTP ${res.status}`);
  assert(json.files.length >= 2, `expected files, got ${json.files.length}`);
  const raw = await fetch(`${BASE}/api/workspace?path=${encodeURIComponent(imagePath)}&raw=1&sid=${encodeURIComponent(SID)}`);
  assert(raw.ok, `raw HTTP ${raw.status}`);
  const type = raw.headers.get("content-type") || "";
  assert(type.includes("svg"), `unexpected content-type ${type}`);
  ok("workspace + binary serving", `${json.files.length} files · ${type.split(";")[0]}`);
});

await test("long-term memory API", async () => {
  const created = await req("/api/memory", { method: "POST", body: JSON.stringify({ text: "E2E durable preference" }) });
  assert(created.res.ok, `HTTP ${created.res.status}`);
  const id = created.json.memory?.id;
  assert(id, "no memory id");
  const listed = await req("/api/memory");
  assert(listed.json.memories.some((m) => m.text === "E2E durable preference"), "memory was not persisted");
  const removed = await req(`/api/memory?id=${encodeURIComponent(id)}`, { method: "DELETE" });
  assert(removed.res.ok, `delete HTTP ${removed.res.status}`);
  assert(!removed.json.memories.some((m) => m.id === id), "memory was not removed");
  ok("long-term memory API", "add → injectable → forget");
});

await test("auto-capture memory from chat", async () => {
  await chat("Remember that I prefer dark mode");
  const listed = await req("/api/memory");
  assert(
    listed.json.memories.some((m) => /dark mode/i.test(m.text)),
    "explicit remember statement was not captured automatically"
  );
  ok("auto-capture memory from chat", "no tool call required");
});

await test("multi-key provider ring", async () => {
  const added = await req("/api/providers", {
    method: "POST",
    body: JSON.stringify({ action: "key_add", id: "anymodel", apiKey: "sk-e2e-key", label: "E2E key", limitTokens: 5000 }),
  });
  assert(added.res.ok, `HTTP ${added.res.status}`);
  const provider = added.json.providers.find((p) => p.id === "anymodel");
  const key = provider?.keys?.find((k) => k.label === "E2E key");
  assert(key, "saved key not returned");
  assert(!JSON.stringify(provider.keys).includes("sk-e2e-key"), "raw key leaked to the browser payload");
  assert(key.limitTokens === 5000 && key.remainingTokens === 5000, "per-key token cap not applied");
  const removed = await req("/api/providers", {
    method: "POST",
    body: JSON.stringify({ action: "key_remove", id: "anymodel", keyId: key.id }),
  });
  assert(removed.res.ok, `remove HTTP ${removed.res.status}`);
  const after = removed.json.providers.find((p) => p.id === "anymodel");
  assert(!after?.keys?.some((k) => k.id === key.id), "key was not removed");
  ok("multi-key provider ring", "encrypted · capped · removable");
});

await test("skills library", async () => {
  const { res, json } = await req("/api/skills");
  assert(res.ok, `HTTP ${res.status}`);
  assert(json.skills.length >= 11, `expected 11 built-ins, got ${json.skills.length}`);
  assert(json.injection?.budget > 0 && json.injection.budget <= 3000, "skill injection budget missing or too large");
  assert(json.injection.usedTokens <= json.injection.budget, "skill injection exceeded its budget");
  assert((json.injection.included || []).length <= 2, "more than 2 skills injected at once");
  assert(json.skills.some((s) => s.id === "token-optimizer" && s.enabled), "token optimizer not enabled");
  ok("skills library", `${json.skills.length} installed`);
});

await test("skills are lazy", async () => {
  const plain = await req("/api/skills?q=hello%20there");
  assert(plain.res.ok, `HTTP ${plain.res.status}`);
  assert(plain.json.injection.usedTokens === 0, `a greeting injected ${plain.json.injection.usedTokens} tokens`);
  const design = await req("/api/skills?q=tailwind%20landing%20page%20design");
  assert(design.json.injection.usedTokens > 0, "a matching request injected no skill");
  assert(design.json.injection.included.length <= 2, "too many skills for one matching request");
  const pin = await req("/api/skills", {
    method: "POST",
    body: JSON.stringify({ action: "pin", id: "canvas-video", pinned: true }),
  });
  assert(pin.res.ok, `pin HTTP ${pin.res.status}`);
  const pinned = await req("/api/skills");
  assert(pinned.json.injection.included.includes("canvas-video"), "pinned skill was not injected");
  await req("/api/skills", {
    method: "POST",
    body: JSON.stringify({ action: "pin", id: "canvas-video", pinned: false }),
  });
  ok("skills are lazy", "greeting → 0 tokens · match → relevant · pin → prioritised");
});

await test("daily token cap", async () => {
  const capped = await req("/api/chat", {
    method: "POST",
    body: JSON.stringify({
      providerId: "demo",
      model: "demo-engine",
      dailyTokenBudget: 1,
      messages: [{ role: "user", content: "hello" }],
    }),
  });
  assert(capped.res.status === 429, `expected 429, got ${capped.res.status}`);
  assert(capped.json.code === "daily_budget", "daily budget error code missing");
  ok("daily token cap", "refuses once the ledger ceiling is reached");
});

await test("skills discovery (GitHub)", async () => {
  const { res, json } = await req("/api/skills/discover?q=web%20design");
  assert(res.ok, `HTTP ${res.status}`);
  assert(json.repos.length > 0, "no repositories returned");
  ok("skills discovery", `${json.source} · ${json.repos[0].fullName}`);
});

let taskId = "";
await test("automations", async () => {
  const create = await req("/api/tasks", {
    method: "POST",
    body: JSON.stringify({ name: "E2E check", prompt: "Summarize the workspace", everyMinutes: 60, providerId: "demo", model: "demo-engine" }),
  });
  assert(create.res.ok, `create HTTP ${create.res.status}`);
  taskId = create.json.task.id;
  const run = await req("/api/tasks", { method: "POST", body: JSON.stringify({ action: "run", id: taskId }) });
  assert(run.res.ok, `run HTTP ${run.res.status}`);
  assert(run.json.task.lastStatus === "ok", `run status ${run.json.task.lastStatus}`);
  ok("automations", `run ok · ${run.json.task.runs} total`);
});

await test("usage ledger", async () => {
  const { res, json } = await req("/api/usage");
  assert(res.ok, `HTTP ${res.status}`);
  assert(json.events.length >= 2, "no usage events recorded");
  ok("usage ledger", `${json.today.requests} today · ${json.today.total} tokens`);
});

await test("cleanup", async () => {
  if (taskId) {
    const { res } = await req(`/api/tasks?id=${taskId}`, { method: "DELETE" });
    assert(res.ok, `HTTP ${res.status}`);
  }
  ok("cleanup", "test task removed");
});

console.log(`\n\x1b[1m${pass} passed, ${fail} failed\x1b[0m`);
if (fail) {
  console.log("\nFailures:");
  for (const f of failures) console.log(`  - ${f}`);
  process.exit(1);
}
