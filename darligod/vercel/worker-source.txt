// ═══════════════════════════════════════════════════════════════
//  ⚡ Darligod Panel  —  v1.0.0
//  Cloudflare Worker + D1 · VLESS & Trojan over WebSocket
//  Admin panel · subscriptions · quotas · clean-IP rotation
//  Original implementation — Darligod private panel.
// ═══════════════════════════════════════════════════════════════
import { connect } from "cloudflare:sockets";

const VERSION = "1.0.0";
const BRAND = "Darligod";
const TLS_PORTS = new Set(["443", "2053", "2083", "2087", "2096", "8443"]);
const PATH_PREFIX = "/stream/dar/";

// Known-good Cloudflare edge IPs used for clean-IP rotation
const CLEAN_IPS = [
  "104.16.132.229","104.16.133.229","104.16.134.229","104.16.135.229","104.18.32.47",
  "104.18.33.47","104.18.34.47","104.18.35.47","104.21.16.112","104.21.32.112",
  "104.21.48.112","104.21.64.112","104.21.80.112","104.21.96.112","104.22.1.100",
  "104.22.16.100","104.22.32.100","104.22.48.100","172.64.32.107","172.64.33.107",
  "172.64.47.107","172.64.128.236","172.64.144.236","172.64.160.236","162.158.0.101",
  "162.158.16.101","162.158.32.101","162.158.48.101","162.158.64.101","162.158.80.101",
  "131.0.72.101","131.0.73.101","141.101.64.101","141.101.65.101","141.101.66.101",
  "141.101.67.101","141.101.72.101","141.101.73.101","141.101.80.101","141.101.81.101",
  "141.101.96.101","141.101.112.101","141.101.120.101","141.101.128.101","141.101.144.101",
  "162.159.0.101","162.159.16.101","162.159.32.101","162.159.48.101","162.159.64.101",
  "162.159.80.101","162.159.96.101","162.159.112.101","162.159.128.101","162.159.144.101",
  "162.159.160.101","162.159.176.101","162.159.192.101","162.159.208.101","162.159.224.101",
  "173.245.48.101","173.245.49.101","173.245.50.101","173.245.51.101","173.245.52.101",
  "173.245.54.101","173.245.56.101","173.245.58.101","173.245.60.101","173.245.62.101",
  "188.114.96.101","188.114.97.101","188.114.98.101","188.114.99.101","188.114.100.101",
  "188.114.102.101","188.114.104.101","188.114.106.101","188.114.108.101","188.114.110.101",
  "190.93.240.101","190.93.241.101","190.93.242.101","190.93.243.101","190.93.244.101",
  "190.93.246.101","190.93.248.101","190.93.250.101","190.93.252.101","190.93.254.101",
  "197.234.240.101","197.234.241.101","197.234.242.101","197.234.243.101","197.234.244.101",
  "197.234.246.101","197.234.248.101","103.21.244.101","103.22.200.101","103.22.201.101",
  "103.31.4.101","103.31.5.101","103.31.6.101","103.31.7.101","45.90.28.101",
  "45.90.30.101","104.16.128.229","104.16.144.229","172.67.0.101","172.67.1.101"
];

// ─────────────────────────────── utils ───────────────────────────────
const te = new TextEncoder();
const td = new TextDecoder();

function sha256hex(msg) {
  return crypto.subtle.digest("SHA-256", te.encode(msg)).then((buf) =>
    Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, "0")).join("")
  );
}

// Pure JS SHA-224 (WebCrypto has no SHA-224) — used for Trojan auth
const K256 = [
  0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
  0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
  0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
  0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
  0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
  0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
  0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
  0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
];
function rotr32(x, n) { return ((x >>> n) | (x << (32 - n))) >>> 0; }
function sha224hex(str) {
  const msg = te.encode(str);
  const len = msg.length;
  const total = (((len + 8) >> 6) + 1) << 6;
  const buf = new Uint8Array(total);
  buf.set(msg);
  buf[len] = 0x80;
  const dv = new DataView(buf.buffer);
  dv.setUint32(total - 8, Math.floor((len * 8) / 0x100000000));
  dv.setUint32(total - 4, (len * 8) >>> 0);
  let H = [0xc1059ed8,0x367cd507,0x3070dd17,0xf70e5939,0xffc00b31,0x68581511,0x64f98fa7,0xbefa4fa4];
  const w = new Uint32Array(64);
  for (let off = 0; off < total; off += 64) {
    for (let i = 0; i < 16; i++) w[i] = dv.getUint32(off + i * 4);
    for (let i = 16; i < 64; i++) {
      const s0 = rotr32(w[i-15],7) ^ rotr32(w[i-15],18) ^ (w[i-15] >>> 3);
      const s1 = rotr32(w[i-2],17) ^ rotr32(w[i-2],19) ^ (w[i-2] >>> 10);
      w[i] = (w[i-16] + s0 + w[i-7] + s1) >>> 0;
    }
    let a=H[0],b=H[1],c=H[2],d=H[3],e=H[4],f=H[5],g=H[6],h=H[7];
    for (let i = 0; i < 64; i++) {
      const S1 = rotr32(e,6) ^ rotr32(e,11) ^ rotr32(e,25);
      const ch = (e & f) ^ (~e & g);
      const t1 = (h + S1 + ch + K256[i] + w[i]) >>> 0;
      const S0 = rotr32(a,2) ^ rotr32(a,13) ^ rotr32(a,22);
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const t2 = (S0 + maj) >>> 0;
      h=g; g=f; f=e; e=(d + t1) >>> 0; d=c; c=b; b=a; a=(t1 + t2) >>> 0;
    }
    H[0]=(H[0]+a)>>>0; H[1]=(H[1]+b)>>>0; H[2]=(H[2]+c)>>>0; H[3]=(H[3]+d)>>>0;
    H[4]=(H[4]+e)>>>0; H[5]=(H[5]+f)>>>0; H[6]=(H[6]+g)>>>0; H[7]=(H[7]+h)>>>0;
  }
  return H.slice(0, 7).map((x) => x.toString(16).padStart(8, "0")).join("");
}

function uuidv4() {
  return crypto.randomUUID();
}
function json(obj, headers = {}, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...headers }
  });
}
async function readBody(request) {
  try { const b = await request.json(); return b && typeof b === "object" ? b : {}; }
  catch { return {}; }
}
function b64encode(str) {
  const bytes = te.encode(str);
  let bin = "";
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(bin);
}
function shuffle(arr) {
  const a = [...arr];
  for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; }
  return a;
}

// ─────────────────────────────── DB ───────────────────────────────
let schemaReady = false;
async function ensureSchema(db) {
  if (schemaReady) return;
  try {
    await db.prepare(`CREATE TABLE IF NOT EXISTS users (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      username TEXT UNIQUE NOT NULL,
      uuid TEXT NOT NULL,
      conn TEXT NOT NULL DEFAULT 'vless',
      port TEXT NOT NULL DEFAULT '443',
      ips TEXT DEFAULT '',
      auto_ip INTEGER NOT NULL DEFAULT 1,
      ip_count INTEGER NOT NULL DEFAULT 6,
      limit_gb REAL,
      daily_limit_gb REAL,
      used_gb REAL NOT NULL DEFAULT 0,
      limit_days INTEGER,
      start_fc INTEGER NOT NULL DEFAULT 0,
      first_conn INTEGER,
      created_at INTEGER NOT NULL,
      limit_req INTEGER,
      used_req INTEGER NOT NULL DEFAULT 0,
      ip_limit INTEGER,
      active_ips TEXT DEFAULT '{}',
      is_active INTEGER NOT NULL DEFAULT 1,
      frag TEXT DEFAULT '',
      fp TEXT DEFAULT 'chrome',
      socks5 TEXT DEFAULT '',
      note TEXT DEFAULT '',
      last_active INTEGER DEFAULT 0
    )`).run();
    await db.prepare("CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT)").run();
    await db.prepare("CREATE TABLE IF NOT EXISTS daily_usage (username TEXT NOT NULL, day TEXT NOT NULL, bytes INTEGER NOT NULL DEFAULT 0, requests INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(username, day))").run();
    const columns = await db.prepare("PRAGMA table_info(users)").all();
    if (!(columns.results || []).some((c) => c.name === "daily_limit_gb")) {
      await db.prepare("ALTER TABLE users ADD COLUMN daily_limit_gb REAL").run();
    }
    schemaReady = true;
  } catch (e) { /* retried next request */ }
}
async function getSetting(db, key) {
  const row = await db.prepare("SELECT value FROM settings WHERE key = ?").bind(key).first();
  return row ? row.value : null;
}
async function setSetting(db, key, value) {
  await db.prepare("INSERT INTO settings (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value")
    .bind(key, String(value)).run();
}

// ─────────────────────────────── auth ───────────────────────────────
const LOGIN_FAILS = new Map(); // ip -> {count, last}
async function sessionOk(request, env) {
  const pw = await getSetting(env.DB, "panel_password");
  if (!pw) return "setup"; // no password yet → setup mode
  const cookies = request.headers.get("Cookie") || "";
  const m = cookies.match(/(?:^|;\s*)dar_session=([a-f0-9]{64})/);
  if (m && m[1] === pw) return "ok";
  return "no";
}
function checkRateLimit(request) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const now = Date.now();
  const rec = LOGIN_FAILS.get(ip) || { count: 0, last: 0 };
  if (now - rec.last > 600000) { LOGIN_FAILS.delete(ip); return true; }
  return rec.count < 10;
}
function bumpFail(request) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const now = Date.now();
  const rec = LOGIN_FAILS.get(ip) || { count: 0, last: 0 };
  rec.count = now - rec.last > 600000 ? 1 : rec.count + 1;
  rec.last = now;
  LOGIN_FAILS.set(ip, rec);
}

// ─────────────────────── traffic accounting (in-memory) ───────────────────────
const TRAFFIC = new Map();   // username -> pending lifetime bytes
const USER_REQ = new Map();  // username -> pending lifetime requests
const DAILY_TRAFFIC = new Map(); // username -> Map(UTC day -> bytes)
const DAILY_REQ = new Map(); // username -> Map(UTC day -> request count)
const DAILY_CACHE = new Map(); // username:UTC day -> persisted bytes
const LAST_FLUSH = new Map();
const FLUSHING = new Set();
function utcDay(now = Date.now()) { return new Date(now).toISOString().slice(0, 10); }
function addDayCounter(map, username, day, amount) {
  let days = map.get(username);
  if (!days) { days = new Map(); map.set(username, days); }
  days.set(day, (days.get(day) || 0) + amount);
}
function addTraffic(username, bytes) {
  if (!username || bytes <= 0) return;
  const day = utcDay();
  TRAFFIC.set(username, (TRAFFIC.get(username) || 0) + bytes);
  addDayCounter(DAILY_TRAFFIC, username, day, bytes);
}
function addRequest(username) {
  if (!username) return;
  const day = utcDay();
  USER_REQ.set(username, (USER_REQ.get(username) || 0) + 1);
  addDayCounter(DAILY_REQ, username, day, 1);
}
async function loadDailyUsage(env, username, day = utcDay()) {
  const key = username + ":" + day;
  if (DAILY_CACHE.has(key)) return DAILY_CACHE.get(key);
  const row = await env.DB.prepare("SELECT bytes FROM daily_usage WHERE username = ? AND day = ?").bind(username, day).first();
  const bytes = Number(row?.bytes || 0);
  DAILY_CACHE.set(key, bytes);
  return bytes;
}
async function flushUser(env, username, force = false) {
  const pending = TRAFFIC.get(username) || 0;
  const reqs = USER_REQ.get(username) || 0;
  const now = Date.now();
  const last = LAST_FLUSH.get(username) || 0;
  if (!force && pending < 16 * 1024 * 1024 && now - last < 600000 && reqs < 20) return;
  const trafficDays = new Map(DAILY_TRAFFIC.get(username) || []);
  const requestDays = new Map(DAILY_REQ.get(username) || []);
  if (pending <= 0 && reqs <= 0 && !trafficDays.size && !requestDays.size) return;
  if (FLUSHING.has(username)) return;
  FLUSHING.add(username);
  TRAFFIC.set(username, 0);
  USER_REQ.set(username, 0);
  DAILY_TRAFFIC.delete(username);
  DAILY_REQ.delete(username);
  LAST_FLUSH.set(username, now);
  try {
    const gb = pending / (1024 * 1024 * 1024);
    const statements = [env.DB.prepare(
      "UPDATE users SET used_gb = used_gb + ?, used_req = used_req + ?, last_active = ? WHERE username = ?"
    ).bind(gb, reqs, now, username)];
    const days = new Set([...trafficDays.keys(), ...requestDays.keys()]);
    for (const day of days) {
      const bytes = trafficDays.get(day) || 0;
      const dayReqs = requestDays.get(day) || 0;
      statements.push(env.DB.prepare(
        "INSERT INTO daily_usage(username, day, bytes, requests) VALUES(?,?,?,?) ON CONFLICT(username,day) DO UPDATE SET bytes=bytes+excluded.bytes, requests=requests+excluded.requests"
      ).bind(username, day, bytes, dayReqs));
      const key = username + ":" + day;
    }
    await env.DB.batch(statements);
    for (const [day, bytes] of trafficDays) {
      const key = username + ":" + day;
      if (DAILY_CACHE.has(key)) DAILY_CACHE.set(key, DAILY_CACHE.get(key) + bytes);
    }
  } catch (e) {
    TRAFFIC.set(username, (TRAFFIC.get(username) || 0) + pending);
    USER_REQ.set(username, (USER_REQ.get(username) || 0) + reqs);
    for (const [day, bytes] of trafficDays) addDayCounter(DAILY_TRAFFIC, username, day, bytes);
    for (const [day, count] of requestDays) addDayCounter(DAILY_REQ, username, day, count);
  } finally {
    FLUSHING.delete(username);
  }
}

// ─────────────────────────── quota helpers ───────────────────────────
function liveUsedGb(user) {
  return (user.used_gb || 0) + ((TRAFFIC.get(user.username) || 0) / (1024 * 1024 * 1024));
}
function liveUsedReq(user) {
  return (user.used_req || 0) + (USER_REQ.get(user.username) || 0);
}
function liveDailyGb(user) {
  const day = utcDay();
  const pending = DAILY_TRAFFIC.get(user.username)?.get(day) || 0;
  return ((user.daily_used_bytes || 0) + pending) / (1024 * 1024 * 1024);
}
function isExpired(user, now = Date.now()) {
  if (!user.limit_days) return false;
  if (user.start_fc === 1) {
    if (!user.first_conn) return false;
    return now > user.first_conn + user.limit_days * 86400000;
  }
  return now > (user.created_at || 0) + user.limit_days * 86400000;
}
function quotaBlocked(user) {
  if (user.is_active === 0) return true;
  if (user.limit_gb && liveUsedGb(user) >= user.limit_gb) return true;
  if (user.daily_limit_gb && liveDailyGb(user) >= user.daily_limit_gb) return true;
  if (user.limit_req && liveUsedReq(user) >= user.limit_req) return true;
  if (isExpired(user)) return true;
  return false;
}
function activeIpCount(user) {
  try {
    const map = JSON.parse(user.active_ips || "{}");
    const now = Date.now();
    return Object.values(map).filter((v) => now - (typeof v === "object" ? v.timestamp : v) <= 180000).length;
  } catch { return 0; }
}

// ─────────────────────────── upstream connects ───────────────────────────
async function connectDirect(addr, port) {
  const socket = connect({ hostname: addr, port: Number(port) });
  await socket.opened;
  return socket;
}
async function connectSocks5(proxyStr, addr, port) {
  // socks5://[user:pass@]host:port
  let m = proxyStr.match(/^(?:socks5?|socks):\/\/(?:(.+?):(.+?)@)?(.+):(\d+)$/i);
  if (!m) throw new Error("bad socks url");
  const [, user, pass, host, p] = m;
  const sock = connect({ hostname: host, port: Number(p) });
  await sock.opened;
  const rd = sock.readable.getReader();
  const wr = sock.writable.getWriter();
  const readN = async (n) => {
    let out = new Uint8Array(0);
    while (out.length < n) {
      const { value, done } = await rd.read();
      if (done) throw new Error("socks closed");
      const merged = new Uint8Array(out.length + value.length);
      merged.set(out); merged.set(value, out.length);
      out = merged;
    }
    return out;
  };
  // greeting
  if (user) {
    await wr.write(new Uint8Array([0x05, 0x02, 0x00, 0x02]));
    const r = await readN(2);
    if (r[0] !== 0x05 || r[1] === 0xff) throw new Error("socks auth methods");
    if (r[1] === 0x02) {
      const ub = te.encode(user), pb = te.encode(pass || "");
      const req = new Uint8Array(3 + ub.length + pb.length);
      req[0] = 0x01; req[1] = ub.length; req.set(ub, 2);
      req[2 + ub.length] = pb.length; req.set(pb, 3 + ub.length);
      await wr.write(req);
      const ar = await readN(2);
      if (ar[1] !== 0x00) throw new Error("socks auth failed");
    }
  } else {
    await wr.write(new Uint8Array([0x05, 0x01, 0x00]));
    const r = await readN(2);
    if (r[0] !== 0x05 || r[1] !== 0x00) throw new Error("socks greeting");
  }
  // connect request
  let head;
  const portN = Number(port);
  if (/^\d+\.\d+\.\d+\.\d+$/.test(addr)) {
    const ip = addr.split(".").map(Number);
    head = new Uint8Array(4 + 4 + 2 + 1);
    head.set([0x05, 0x01, 0x00, 0x01, ...ip], 0);
    new DataView(head.buffer).setUint16(8, portN);
  } else {
    const hb = te.encode(addr);
    head = new Uint8Array(4 + 1 + hb.length + 2);
    head.set([0x05, 0x01, 0x00, 0x03, hb.length], 0);
    head.set(hb, 5);
    new DataView(head.buffer).setUint16(5 + hb.length, portN);
  }
  await wr.write(head);
  const rep = await readN(4);
  if (rep[1] !== 0x00) throw new Error("socks connect refused: " + rep[1]);
  const atyp = rep[3];
  if (atyp === 0x01) await readN(4 + 2);
  else if (atyp === 0x03) { const l = await readN(1); await readN(l[0] + 2); }
  else if (atyp === 0x04) await readN(16 + 2);
  // hand over: remaining buffered bytes were consumed exactly; reader/writer continue
  return { socket: sock, reader: rd, writer: wr };
}
async function connectHttpProxy(proxyStr, addr, port) {
  let m = proxyStr.match(/^https?:\/\/(?:(.+?):(.+?)@)?(.+):(\d+)$/i);
  if (!m) throw new Error("bad http proxy url");
  const [, user, pass, host, p] = m;
  const sock = connect({ hostname: host, port: Number(p) });
  await sock.opened;
  const rd = sock.readable.getReader();
  const wr = sock.writable.getWriter();
  let head = `CONNECT ${addr}:${port} HTTP/1.1\r\nHost: ${addr}:${port}\r\n`;
  if (user) head += `Proxy-Authorization: Basic ${btoa(user + ":" + (pass || ""))}\r\n`;
  head += "\r\n";
  await wr.write(te.encode(head));
  let buf = "";
  while (!buf.includes("\r\n\r\n")) {
    const { value, done } = await rd.read();
    if (done) throw new Error("proxy closed");
    buf += td.decode(value);
    if (buf.length > 8192) throw new Error("proxy response too large");
  }
  const status = buf.split("\r\n")[0];
  if (!/ 200 /.test(status)) throw new Error("proxy connect failed: " + status);
  return { socket: sock, reader: rd, writer: wr };
}

// ─────────────────────── protocol header parsing ───────────────────────
function hexToUuid(bytes) {
  const h = Array.from(bytes).map((b) => b.toString(16).padStart(2, "0")).join("");
  return `${h.slice(0,8)}-${h.slice(8,12)}-${h.slice(12,16)}-${h.slice(16,20)}-${h.slice(20,32)}`;
}
function parseAddr(bytes, offset, style) {
  // style "vless": 1=IPv4 2=domain 3=IPv6 ; style "socks": 1=IPv4 3=domain 4=IPv6
  const t = bytes[offset];
  if (style === "vless") {
    if (t === 1) return { addr: `${bytes[offset+1]}.${bytes[offset+2]}.${bytes[offset+3]}.${bytes[offset+4]}`, next: offset + 5 };
    if (t === 2) {
      const l = bytes[offset + 1];
      return { addr: td.decode(bytes.subarray(offset + 2, offset + 2 + l)), next: offset + 2 + l };
    }
    if (t === 3) {
      const parts = [];
      for (let i = 0; i < 8; i++) parts.push(((bytes[offset+1+i*2] << 8) | bytes[offset+2+i*2]).toString(16));
      return { addr: parts.join(":"), next: offset + 17 };
    }
    return null;
  }
  // socks-style (trojan)
  if (t === 1) return { addr: `${bytes[offset+1]}.${bytes[offset+2]}.${bytes[offset+3]}.${bytes[offset+4]}`, next: offset + 5 };
  if (t === 3) {
    const l = bytes[offset + 1];
    return { addr: td.decode(bytes.subarray(offset + 2, offset + 2 + l)), next: offset + 2 + l };
  }
  if (t === 4) {
    const parts = [];
    for (let i = 0; i < 8; i++) parts.push(((bytes[offset+1+i*2] << 8) | bytes[offset+2+i*2]).toString(16));
    return { addr: parts.join(":"), next: offset + 17 };
  }
  return null;
}

// ─────────────────────────── proxy core (WS) ───────────────────────────
async function handleProxy(request, env, ctx) {
  const pair = new WebSocketPair();
  const [client, server] = Object.values(pair);
  server.accept();
  server.binaryType = "arraybuffer";

  let username = null;
  let userRow = null;
  let closed = false;
  let remote = null;          // {socket, reader, writer} or raw socket w/ default streams
  let headerDone = false;
  let buffer = new Uint8Array(0);
  let upstreamStarted = false;

  const closeAll = async (code) => {
    if (closed) return;
    closed = true;
    try { if (username) await flushUser(env, username, true); } catch {}
    try { server.close(code || 1000); } catch {}
    try { if (remote) { remote.socket.close(); } } catch {}
  };

  const startUpstream = async (addr, port, initial) => {
    const socks = userRow && userRow.socks5 ? userRow.socks5.trim() : "";
    if (socks) {
      if (/^https?:\/\//i.test(socks)) remote = await connectHttpProxy(socks, addr, port);
      else remote = await connectSocks5(socks, addr, port);
      if (initial && initial.length) await remote.writer.write(initial);
      // downstream: remote reader → ws
      pumpDownstream();
    } else {
      const socket = await connectDirect(addr, port);
      remote = { socket, reader: socket.readable.getReader(), writer: socket.writable.getWriter(), raw: true };
      if (initial && initial.length) await remote.writer.write(initial);
      pumpDownstream();
    }
    upstreamStarted = true;
  };

  const pumpDownstream = async () => {
    try {
      while (!closed) {
        const { value, done } = await remote.reader.read();
        if (done) break;
        if (value && value.byteLength) {
          addTraffic(username, value.byteLength);
          server.send(value);
        }
      }
    } catch (e) { /* closed */ }
    closeAll(1000);
  };

  const handleFirstData = async (bytes) => {
    buffer = concat(buffer, bytes);
    if (buffer.length > 16384) return closeAll(1009);

    let isTrojan = false;
    if (buffer.length >= 58 && buffer[56] === 0x0d && buffer[57] === 0x0a) {
      const hex = td.decode(buffer.subarray(0, 56)).toLowerCase();
      if (/^[0-9a-f]{56}$/.test(hex)) isTrojan = true;
    }
    if (!isTrojan && buffer.length < 18) return; // wait for more

    let lookup = null;
    let cmd = 0, port = 0, addr = "", payloadOff = 0;

    if (isTrojan) {
      const hash = td.decode(buffer.subarray(0, 56)).toLowerCase();
      // find user by sha224(uuid)
      const all = await env.DB.prepare("SELECT * FROM users WHERE is_active = 1").all();
      userRow = (all.results || []).find((u) => u.uuid && sha224hex(u.uuid) === hash) || null;
      if (!userRow) return closeAll(4001);
      if (buffer.length < 59) return;
      cmd = buffer[58];
      port = (buffer[59] << 8) | buffer[60];
      const a = parseAddr(buffer, 61, "socks");
      if (!a) return closeAll(4002);
      addr = a.addr;
      payloadOff = a.next;
    } else {
      if (buffer.length < 18) return;
      const optLen = buffer[17];
      const need = 18 + optLen + 4;
      if (buffer.length < need) return;
      const uuidBytes = buffer.subarray(1, 17);
      lookup = hexToUuid(uuidBytes);
      const addrType = buffer[18 + optLen + 3];
      let need2 = need;
      if (addrType === 1) need2 += 4;
      else if (addrType === 2) { if (buffer.length < need + 1) return; need2 += 1 + buffer[18 + optLen + 4]; }
      else if (addrType === 3) need2 += 16;
      else return closeAll(4003);
      if (buffer.length < need2) return;
      cmd = buffer[18 + optLen];
      port = (buffer[19 + optLen] << 8) | buffer[20 + optLen];
      const a = parseAddr(buffer, 21 + optLen, "vless");
      if (!a) return closeAll(4002);
      addr = a.addr;
      payloadOff = a.next;
      userRow = await env.DB.prepare("SELECT * FROM users WHERE uuid = ? COLLATE NOCASE").bind(lookup).first();
      if (!userRow) return closeAll(4001);
    }

    // protocol must match user's allowed connection types
    const conn = (userRow.conn || "vless").toLowerCase();
    if (isTrojan && !conn.includes("trojan")) return closeAll(4001);
    if (!isTrojan && !conn.includes("vless")) return closeAll(4001);

    // path check: /stream/dar/<uuid4>
    if (request) {
      const url = new URL(request.url);
      const expected = PATH_PREFIX + ((userRow.uuid || "").split("-")[4] || "x");
      if (!url.pathname.startsWith(expected)) return closeAll(4004);
    }

    username = userRow.username;
    addRequest(username);

    // daily usage is loaded once per new connection and cached per isolate/day
    const today = utcDay();
    userRow.daily_used_bytes = await loadDailyUsage(env, userRow.username, today);

    // quota
    if (quotaBlocked(userRow)) return closeAll(4002);

    // first-connection timestamp
    if (userRow.start_fc === 1 && !userRow.first_conn) {
      userRow.first_conn = Date.now();
      try {
        await env.DB.prepare("UPDATE users SET first_conn = ? WHERE uuid = ?").bind(userRow.first_conn, userRow.uuid).run();
      } catch {}
    }

    // concurrent IP limit
    const clientIP = (request.headers.get("CF-Connecting-IP") || "unknown");
    const now = Date.now();
    let ipMap = {};
    try { ipMap = JSON.parse(userRow.active_ips || "{}"); } catch {}
    for (const [k, v] of Object.entries(ipMap)) {
      const ts = typeof v === "object" ? v.timestamp : v;
      if (now - ts > 180000 && k !== clientIP) delete ipMap[k];
    }
    if (userRow.ip_limit && userRow.ip_limit > 0) {
      const inList = Object.keys(ipMap).filter((k) => k === clientIP).length > 0;
      const count = Object.keys(ipMap).length;
      if (!inList && count >= userRow.ip_limit) return closeAll(4009);
    }
    ipMap[clientIP] = { timestamp: now, count: 1 };
    userRow.active_ips = JSON.stringify(ipMap);
    try {
      ctx.waitUntil(env.DB.prepare("UPDATE users SET active_ips = ?, last_active = ? WHERE username = ?")
        .bind(userRow.active_ips, now, username).run());
    } catch {}

    // UDP / MUX not supported in v1
    if (cmd === 2 || cmd === 3) return closeAll(4005);

    // block local & mail destinations
    if (port === 25 || /^(0\.|127\.|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|169\.254\.|localhost$|::1|fd[0-9a-f]{2}:|fe80:)/i.test(addr)) {
      return closeAll(4006);
    }

    headerDone = true;
    const initial = buffer.subarray(payloadOff);
    buffer = new Uint8Array(0);
    try {
      if (!isTrojan) server.send(new Uint8Array([0x00, 0x00])); // vless response header
    } catch {}
    try {
      await startUpstream(addr, port, initial);
    } catch (e) {
      return closeAll(4007);
    }
  };

  server.addEventListener("message", (event) => {
    if (closed || typeof event.data === "string") return;
    const bytes = new Uint8Array(event.data);
    addTraffic(username, bytes.byteLength);
    if (!headerDone) {
      handleFirstData(bytes).catch(() => closeAll(4007));
      return;
    }
    if (remote && remote.writer) {
      remote.writer.write(bytes).catch(() => closeAll(4007));
    }
  });
  server.addEventListener("close", () => closeAll(1000));
  server.addEventListener("error", () => closeAll(4008));

  return new Response(null, { status: 101, webSocket: client });
}
function concat(a, b) {
  const out = new Uint8Array(a.length + b.length);
  out.set(a); out.set(b, a.length);
  return out;
}

// ─────────────────────────── config generation ───────────────────────────
function resolveIps(user, host) {
  const list = [];
  if (user.ips && user.ips.trim()) {
    user.ips.split(/\r?\n/).map((s) => s.trim()).filter(Boolean).forEach((s) => list.push(s));
  } else if (user.auto_ip === 1) {
    list.push(host);
    const pool = shuffle(CLEAN_IPS).slice(0, Math.min(user.ip_count || 6, CLEAN_IPS.length));
    pool.forEach((ip) => { if (ip !== host) list.push(ip); });
  } else {
    list.push(host);
  }
  return list;
}
function flagOf(iso) {
  if (!iso || iso.length !== 2) return "🌐";
  try { return String.fromCodePoint(...iso.toUpperCase().split("").map((c) => 127397 + c.charCodeAt(0))); }
  catch { return "🌐"; }
}
function remarkFor(user) {
  const parts = [];
  if (user.limit_gb) parts.push(`${Math.max(0, user.limit_gb - liveUsedGb(user)).toFixed(1)}GB`);
  if (user.limit_days) {
    if (user.start_fc === 1 && !user.first_conn) parts.push("شروع نشده");
    else {
      const base = user.start_fc === 1 ? user.first_conn : user.created_at;
      const left = Math.ceil((base + user.limit_days * 86400000 - Date.now()) / 86400000);
      parts.push(`${Math.max(0, left)}روز`);
    }
  }
  if (user.limit_req) parts.push(`${Math.max(0, user.limit_req - liveUsedReq(user))}req`);
  return `${BRAND} | ${user.username}` + (parts.length ? ` | ${parts.join(" | ")}` : "");
}
function buildLinks(user, host) {
  const ips = resolveIps(user, host);
  const ports = String(user.port || "443").split(",").map((s) => s.trim()).filter(Boolean);
  const conn = (user.conn || "vless").toLowerCase();
  const wantVless = conn.includes("vless");
  const wantTrojan = conn.includes("trojan");
  const fp = user.fp || "chrome";
  const fragParam = user.frag ? `&fragment=${encodeURIComponent(user.frag + (TLS_PORTS.has(ports[0]) ? ",tlshello" : ""))}` : "";
  const path = PATH_PREFIX + ((user.uuid || "").split("-")[4] || "x");
  const remark = encodeURIComponent(remarkFor(user));
  const links = [];
  for (const ip of ips) {
    const safeIp = ip.includes(":") && !ip.startsWith("[") ? `[${ip}]` : ip;
    for (const port of ports) {
      const tls = TLS_PORTS.has(port);
      const tlsParams = tls
        ? `&security=tls&sni=${encodeURIComponent(host)}&fp=${fp}&allowInsecure=0`
        : `&security=none`;
      const frag = tls ? fragParam : "";
      if (wantVless) {
        links.push(
          `vless://${user.uuid}@${safeIp}:${port}?encryption=none&type=ws&host=${encodeURIComponent(host)}` +
          `&path=${encodeURIComponent(path)}${tlsParams}${frag}#${remark}`
        );
      }
      if (wantTrojan) {
        links.push(
          `trojan://${user.uuid}@${safeIp}:${port}?type=ws&host=${encodeURIComponent(host)}` +
          `&path=${encodeURIComponent(path)}${tlsParams}${frag}#${remark}`
        );
      }
    }
  }
  return links;
}
function remainingHeaders(user) {
  const up = 0;
  const down = Math.round(liveUsedGb(user) * 1024 * 1024 * 1024);
  const total = user.limit_gb ? Math.round(user.limit_gb * 1024 * 1024 * 1024) : 0;
  let expire = 0;
  if (user.limit_days) {
    const base = user.start_fc === 1 ? (user.first_conn || 0) : (user.created_at || 0);
    expire = Math.floor((base + user.limit_days * 86400000) / 1000);
  }
  return `upload=${up}; download=${down}; total=${total}; expire=${expire}`;
}
async function generateText(user, host) {
  const links = buildLinks(user, host);
  return new Response(b64encode(links.join("\n")), {
    headers: {
      "Content-Type": "text/plain; charset=utf-8",
      "Subscription-Userinfo": remainingHeaders(user),
      "Profile-Title": `${BRAND} · ${user.username}`,
      "Profile-Update-Interval": "12",
      "Cache-Control": "no-store"
    }
  });
}
async function generateYaml(user, host) {
  const ips = resolveIps(user, host);
  const ports = String(user.port || "443").split(",").map((s) => s.trim()).filter(Boolean);
  const conn = (user.conn || "vless").toLowerCase();
  const path = PATH_PREFIX + ((user.uuid || "").split("-")[4] || "x");
  const proxies = [];
  const names = [];
  let n = 0;
  for (const ip of ips) {
    for (const port of ports) {
      const tls = TLS_PORTS.has(port);
      if (conn.includes("vless")) {
        const name = `${user.username}-v${++n}`;
        names.push(name);
        proxies.push(`  - name: "${name}"\n    type: vless\n    server: ${ip}\n    port: ${port}\n    uuid: ${user.uuid}\n    network: ws\n    tls: ${tls}\n    servername: ${host}\n    udp: true\n    ws-opts:\n      path: "${path}"\n      headers:\n        Host: ${host}`);
      }
      if (conn.includes("trojan")) {
        const name = `${user.username}-t${++n}`;
        names.push(name);
        proxies.push(`  - name: "${name}"\n    type: trojan\n    server: ${ip}\n    port: ${port}\n    password: ${user.uuid}\n    network: ws\n    tls: ${tls}\n    sni: ${host}\n    udp: true\n    ws-opts:\n      path: "${path}"\n      headers:\n        Host: ${host}`);
      }
    }
  }
  const yaml =
`# ${BRAND} subscription
proxy-groups:
  - name: "${BRAND}"
    type: select
    proxies:
${names.map((x) => `      - "${x}"`).join("\n")}
rules:
  - MATCH,${BRAND}
proxies:
${proxies.join("\n")}
`;
  return new Response(yaml, {
    headers: {
      "Content-Type": "text/yaml; charset=utf-8",
      "Subscription-Userinfo": remainingHeaders(user),
      "Profile-Title": `${BRAND} · ${user.username}`,
      "Cache-Control": "no-store"
    }
  });
}

// ─────────────────────────── CF usage (optional) ───────────────────────────
async function getCfUsage(env) {
  const token = await getSetting(env.DB, "cf_token");
  if (!token) return null;
  let accountId = await getSetting(env.DB, "cf_account_id");
  try {
    if (!accountId) {
      const res = await fetch("https://api.cloudflare.com/client/v4/accounts", {
        headers: { Authorization: "Bearer " + token },
        signal: AbortSignal.timeout(4000)
      });
      const data = await res.json();
      accountId = data?.result?.[0]?.id || "";
      if (accountId) await setSetting(env.DB, "cf_account_id", accountId);
    }
    if (!accountId) return null;
    const startOfDay = new Date(Date.UTC(new Date().getUTCFullYear(), new Date().getUTCMonth(), new Date().getUTCDate())).toISOString();
    const q = `query{viewer{accounts(filter:{accountTag:"${accountId}"}){t:workersInvocationsAdaptive(limit:10,filter:{datetime_geq:"${startOfDay}"}){sum{requests}}d:d1AnalyticsAdaptiveGroups(limit:10,filter:{datetime_geq:"${startOfDay}"}){sum{rowsRead rowsWritten}}}}}`;
    const res = await fetch("https://api.cloudflare.com/client/v4/graphql", {
      method: "POST",
      headers: { Authorization: "Bearer " + token, "Content-Type": "application/json" },
      body: JSON.stringify({ query: q }),
      signal: AbortSignal.timeout(4000)
    });
    const j = await res.json();
    const acc = j?.data?.viewer?.accounts?.[0];
    return {
      requestsToday: acc?.t?.[0]?.sum?.requests || 0,
      d1Reads: acc?.d?.[0]?.sum?.rowsRead || 0,
      d1Writes: acc?.d?.[0]?.sum?.rowsWritten || 0
    };
  } catch { return null; }
}

// ─────────────────────────── admin API ───────────────────────────
async function handleApi(request, url, env, ctx) {
  const path = url.pathname;
  const auth = await sessionOk(request, env);
  const botTok = request.headers.get("X-Bot-Token") || "";
  const storedBot = await getSetting(env.DB, "bot_token");
  const storedWebhookSecret = await getSetting(env.DB, "telegram_webhook_secret");
  const isBot = !!botTok && !!storedBot && botTok === storedBot;

  // public: setup + login + bot config
  if (path === "/api/setup" && request.method === "POST") {
    if (auth === "ok") return json({ error: "قبلاً تنظیم شده" }, {}, 400);
    const { password } = await readBody(request);
    const pw = String(password || "").trim();
    if (pw.length < 4) return json({ error: "رمز حداقل ۴ کاراکتر" }, {}, 400);
    const hash = await sha256hex(pw);
    await setSetting(env.DB, "panel_password", hash);
    return json({ success: true }, { "Set-Cookie": `dar_session=${hash}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=31536000` });
  }
  if (path === "/api/login" && request.method === "POST") {
    if (auth === "setup") return json({ error: "ابتدا رمز تعیین کنید" }, {}, 400);
    if (!checkRateLimit(request)) return json({ error: "چند دقیقه دیگر تلاش کنید" }, {}, 429);
    const { password } = await readBody(request);
    const hash = await sha256hex(String(password || "").trim());
    const stored = await getSetting(env.DB, "panel_password");
    if (hash !== stored) { bumpFail(request); return json({ error: "رمز اشتباه است" }, {}, 401); }
    LOGIN_FAILS.delete(request.headers.get("CF-Connecting-IP") || "unknown");
    return json({ success: true }, { "Set-Cookie": `dar_session=${hash}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=31536000` });
  }
  if (path === "/api/logout" && request.method === "POST") {
    return json({ success: true }, { "Set-Cookie": "dar_session=; Path=/; Expires=Thu, 01 Jan 1970 00:00:00 GMT; HttpOnly" });
  }
  if (path === "/api/bot/config") {
    const t = url.searchParams.get("token") || "";
    const webhookAuth = !!storedWebhookSecret && request.headers.get("X-Bot-Webhook-Secret") === storedWebhookSecret;
    if (!storedBot || (!webhookAuth && t !== storedBot && botTok !== storedBot)) return json({ error: "unauthorized" }, {}, 403);
    return json({
      panel: new URL(request.url).origin,
      admin_chat_id: await getSetting(env.DB, "admin_chat_id") || "",
      ...(webhookAuth ? { bot_token: storedBot } : {})
    });
  }

  if (auth !== "ok" && !isBot) return json({ error: "unauthorized" }, {}, 401);

  if (path === "/api/me" && request.method === "GET") {
    const users = await env.DB.prepare("SELECT COUNT(*) c FROM users").first();
    return json({
      brand: BRAND, version: VERSION,
      host: url.hostname,
      users: users?.c || 0,
      is_bot: isBot
    });
  }

  // users
  if (path === "/api/users") {
    if (request.method === "GET") {
      try { await flushStale(env); } catch {}
      const day = utcDay();
      const { results } = await env.DB.prepare("SELECT users.*, COALESCE((SELECT bytes FROM daily_usage WHERE daily_usage.username=users.username AND daily_usage.day=?),0) AS daily_used_bytes FROM users ORDER BY id DESC").bind(day).all();
      const out = (results || []).map((u) => ({
        ...u,
        live_gb: liveUsedGb(u),
        live_daily_gb: ((Number(u.daily_used_bytes) || 0) + (DAILY_TRAFFIC.get(u.username)?.get(utcDay()) || 0)) / (1024 * 1024 * 1024),
        live_req: liveUsedReq(u),
        online: activeIpCount(u),
        expired: isExpired(u)
      }));
      return json({ users: out });
    }
    if (request.method === "POST") {
      const b = await readBody(request);
      const username = String(b.username || "").trim();
      if (!/^[a-zA-Z0-9_-]{2,32}$/.test(username)) return json({ error: "نام کاربری: حروف انگلیسی، عدد، _ و - (۲ تا ۳۲)" }, {}, 400);
      const exists = await env.DB.prepare("SELECT id FROM users WHERE username = ?").bind(username).first();
      if (exists) return json({ error: "این نام کاربری تکراری است" }, {}, 400);
      const uuid = b.uuid && /^[0-9a-f-]{36}$/i.test(b.uuid) ? b.uuid : uuidv4();
      const now = Date.now();
      await env.DB.prepare(
        `INSERT INTO users (username, uuid, conn, port, ips, auto_ip, ip_count, limit_gb, daily_limit_gb, limit_days, start_fc, created_at, limit_req, ip_limit, frag, fp, socks5, note)
         VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)`
      ).bind(
        username, uuid,
        ["vless","trojan","both"].includes(b.conn) ? b.conn : "vless",
        String(b.port || "443").replace(/[^\d,]/g, "").slice(0, 60) || "443",
        String(b.ips || "").slice(0, 4000),
        b.auto_ip === 0 ? 0 : 1,
        Math.min(Math.max(parseInt(b.ip_count) || 6, 0), 30),
        b.limit_gb ? parseFloat(b.limit_gb) : null,
        b.daily_limit_gb ? parseFloat(b.daily_limit_gb) : null,
        b.limit_days ? parseInt(b.limit_days) : null,
        b.start_fc ? 1 : 0,
        now,
        b.limit_req ? parseInt(b.limit_req) : null,
        b.ip_limit ? parseInt(b.ip_limit) : null,
        String(b.frag || "").slice(0, 40),
        ["chrome","safari","firefox","ios","android","edge"].includes(b.fp) ? b.fp : "chrome",
        String(b.socks5 || "").slice(0, 300),
        String(b.note || "").slice(0, 200)
      ).run();
      const created = await env.DB.prepare("SELECT * FROM users WHERE username = ?").bind(username).first();
      return json({ success: true, user: created });
    }
  }
  if (path.startsWith("/api/users/")) {
    const name = decodeURIComponent(path.slice("/api/users/".length));
    const existing = await env.DB.prepare("SELECT * FROM users WHERE username = ?").bind(name).first();
    if (!existing) return json({ error: "کاربر پیدا نشد" }, {}, 404);
    if (request.method === "DELETE") {
      await flushUser(env, name, true);
      await env.DB.prepare("DELETE FROM users WHERE username = ?").bind(name).run();
      TRAFFIC.delete(name); USER_REQ.delete(name); DAILY_TRAFFIC.delete(name); DAILY_REQ.delete(name);
      return json({ success: true });
    }
    if (request.method === "PUT") {
      const b = await readBody(request);
      if (b.action === "toggle") {
        await env.DB.prepare("UPDATE users SET is_active = CASE WHEN is_active=1 THEN 0 ELSE 1 END WHERE username = ?").bind(name).run();
        return json({ success: true });
      }
      if (b.action === "set_active") {
        await env.DB.prepare("UPDATE users SET is_active = ? WHERE username = ?").bind(b.is_active ? 1 : 0, name).run();
        return json({ success: true });
      }
      if (b.action === "reset") {
        await flushUser(env, name, true);
        if (b.what === "volume") await env.DB.prepare("UPDATE users SET used_gb = 0, is_active = 1 WHERE username = ?").bind(name).run();
        else if (b.what === "req") await env.DB.prepare("UPDATE users SET used_req = 0, is_active = 1 WHERE username = ?").bind(name).run();
        else if (b.what === "time") await env.DB.prepare("UPDATE users SET created_at = ?, first_conn = NULL, is_active = 1 WHERE username = ?").bind(Date.now(), name).run();
        TRAFFIC.delete(name); USER_REQ.delete(name); DAILY_TRAFFIC.delete(name); DAILY_REQ.delete(name);
        return json({ success: true });
      }
      // full edit
      const uuid = b.uuid && /^[0-9a-f-]{36}$/i.test(b.uuid) ? b.uuid : existing.uuid;
      await env.DB.prepare(
        `UPDATE users SET username=?, uuid=?, conn=?, port=?, ips=?, auto_ip=?, ip_count=?, limit_gb=?, daily_limit_gb=?, limit_days=?, start_fc=?, limit_req=?, ip_limit=?, frag=?, fp=?, socks5=?, note=? WHERE username=?`
      ).bind(
        String(b.username || name).trim(),
        uuid,
        ["vless","trojan","both"].includes(b.conn) ? b.conn : existing.conn,
        String(b.port || existing.port).replace(/[^\d,]/g, "").slice(0, 60),
        String(b.ips ?? existing.ips ?? "").slice(0, 4000),
        b.auto_ip === 0 ? 0 : 1,
        Math.min(Math.max(parseInt(b.ip_count) || 6, 0), 30),
        b.limit_gb ? parseFloat(b.limit_gb) : null,
        b.daily_limit_gb ? parseFloat(b.daily_limit_gb) : null,
        b.limit_days ? parseInt(b.limit_days) : null,
        b.start_fc ? 1 : 0,
        b.limit_req ? parseInt(b.limit_req) : null,
        b.ip_limit ? parseInt(b.ip_limit) : null,
        String(b.frag ?? existing.frag ?? "").slice(0, 40),
        ["chrome","safari","firefox","ios","android","edge"].includes(b.fp) ? b.fp : existing.fp,
        String(b.socks5 ?? existing.socks5 ?? "").slice(0, 300),
        String(b.note ?? existing.note ?? "").slice(0, 200),
        name
      ).run();
      return json({ success: true });
    }
  }

  // settings
  if (path === "/api/settings") {
    if (request.method === "GET") {
      const usage = await getCfUsage(env);
      return json({
        has_password: !!(await getSetting(env.DB, "panel_password")),
        has_cf: !!(await getSetting(env.DB, "cf_token")),
        cf_account_id: await getSetting(env.DB, "cf_account_id") || "",
        usage,
        bot_connected: !!(await getSetting(env.DB, "bot_token"))
      });
    }
    if (request.method === "POST") {
      const b = await readBody(request);
      if (b.action === "set_password") {
        const pw = String(b.password || "").trim();
        if (pw.length < 4) return json({ error: "رمز حداقل ۴ کاراکتر" }, {}, 400);
        const hash = await sha256hex(pw);
        await setSetting(env.DB, "panel_password", hash);
        return json({ success: true }, { "Set-Cookie": `dar_session=${hash}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=31536000` });
      }
      if (b.action === "set_cf") {
        const token = String(b.cf_token || "").trim();
        if (!token) return json({ error: "توکن خالی" }, {}, 400);
        try {
          const res = await fetch("https://api.cloudflare.com/client/v4/user/tokens/verify", {
            headers: { Authorization: "Bearer " + token },
            signal: AbortSignal.timeout(5000)
          });
          const data = await res.json();
          if (!res.ok || !data.success) return json({ error: "توکن نامعتبر است" }, {}, 400);
          await setSetting(env.DB, "cf_token", token);
          return json({ success: true });
        } catch (e) { return json({ error: "خطا در بررسی توکن" }, {}, 500); }
      }
      if (b.action === "clear_cf") {
        await env.DB.prepare("DELETE FROM settings WHERE key IN ('cf_token','cf_account_id')").run();
        return json({ success: true });
      }
    }
  }

  // quick stats
  if (path === "/api/stats" && request.method === "GET") {
    const t = await env.DB.prepare("SELECT COUNT(*) c, COALESCE(SUM(used_gb),0) g FROM users").first();
    const active = await env.DB.prepare("SELECT COUNT(*) c FROM users WHERE is_active = 1").first();
    const day = utcDay();
    const daily = await env.DB.prepare("SELECT COALESCE(SUM(bytes),0) bytes, COALESCE(SUM(requests),0) requests FROM daily_usage WHERE day = ?").bind(day).first();
    const online = await env.DB.prepare("SELECT COALESCE(SUM(CASE WHEN last_active > ? THEN 1 ELSE 0 END),0) c FROM users WHERE is_active=1").bind(Date.now()-180000).first();
    return json({ total: t?.c || 0, active: active?.c || 0, total_gb: t?.g || 0, daily_gb: (daily?.bytes || 0)/(1024*1024*1024), daily_requests: daily?.requests || 0, online: online?.c || 0, utc_day: day });
  }

  return json({ error: "not found" }, {}, 404);
}
async function flushStale(env) {
  for (const name of [...TRAFFIC.keys()]) {
    if ((TRAFFIC.get(name) || 0) > 0) await flushUser(env, name, false).catch(() => {});
  }
}

// ─────────────────────────── HTML pages ───────────────────────────
function page(html, status = 200) {
  return new Response(html, {
    status,
    headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" }
  });
}

const LANDING = (host) => `<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>${BRAND}</title>
<style>
:root{--bg:#07090f;--card:#0e1220;--line:#1c2438;--t:#e8edf7;--m:#8b95ad;--a:#6d8dff;--g:#3ddc97}
*{box-sizing:border-box}body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;
background:radial-gradient(900px 500px at 80% -10%,#131c3a66,transparent),var(--bg);color:var(--t);
font:15px/1.8 Vazirmatn,system-ui,-apple-system,Segoe UI,Roboto,sans-serif}
.card{width:min(420px,92vw);background:var(--card);border:1px solid var(--line);border-radius:18px;padding:34px 28px;text-align:center}
.logo{font-size:40px;font-weight:900;letter-spacing:-1px;background:linear-gradient(135deg,#6d8dff,#3ddc97);
-webkit-background-clip:text;background-clip:text;color:transparent}
.sub{color:var(--m);font-size:13px;margin:6px 0 22px}
.btn{display:inline-block;background:linear-gradient(135deg,#5b7cfa,#4a63e7);color:#fff;text-decoration:none;
padding:12px 26px;border-radius:12px;font-weight:800;font-size:14px}
.foot{color:#4c5670;font-size:11px;margin-top:20px}
</style></head><body><div class="card">
<div class="logo">⚡ ${BRAND}</div>
<div class="sub">پنل مدیریت اشتراک و کانفیگ</div>
<a class="btn" href="/panel">ورود به پنل</a>
<div class="foot">${BRAND} · v${VERSION}</div>
</div></body></html>`;

const STATUS_PAGE = (user, host) => {
  const links = buildLinks(user, host);
  const sub = `${new URL(`https://${host}`).origin}/sub/${encodeURIComponent(user.username)}`;
  const used = liveUsedGb(user);
  const pct = user.limit_gb ? Math.min(100, Math.round((used / user.limit_gb) * 100)) : 0;
  return `<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>${BRAND} · ${user.username}</title>
<style>
:root{--bg:#07090f;--card:#0e1220;--line:#1c2438;--t:#e8edf7;--m:#8b95ad;--a:#6d8dff;--g:#3ddc97;--r:#ff6b6b}
*{box-sizing:border-box}body{margin:0;min-height:100vh;background:var(--bg);color:var(--t);
font:14px/1.8 Vazirmatn,system-ui,-apple-system,Segoe UI,Roboto,sans-serif;padding:26px 14px}
.wrap{width:min(560px,100%);margin:0 auto}
.top{display:flex;align-items:center;justify-content:space-between;margin-bottom:18px}
.brand{font-weight:900;font-size:20px;background:linear-gradient(135deg,#6d8dff,#3ddc97);-webkit-background-clip:text;background-clip:text;color:transparent}
.badge{font-size:11px;padding:4px 10px;border-radius:99px;border:1px solid var(--line);color:var(--m)}
.card{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:18px;margin-bottom:14px}
.row{display:flex;justify-content:space-between;padding:7px 0;font-size:13px;border-bottom:1px dashed #161d30}
.row:last-child{border:0}.v{color:var(--m)}.val{font-weight:700;direction:ltr}
.bar{height:10px;background:#12182a;border-radius:99px;overflow:hidden;margin-top:8px}
.bar>i{display:block;height:100%;background:linear-gradient(90deg,#5b7cfa,#3ddc97);border-radius:99px}
.btn{width:100%;background:#151c30;border:1px solid var(--line);color:var(--t);padding:11px;border-radius:12px;
font:700 13px Vazirmatn,system-ui;cursor:pointer;margin-top:8px}
.btn:hover{border-color:var(--a)}
.ok{color:var(--g)}.off{color:var(--r)}
.mini{font-size:11px;color:#4c5670;text-align:center;margin-top:16px}
</style></head><body><div class="wrap">
<div class="top"><div class="brand">⚡ ${BRAND}</div>
<span class="badge ${user.is_active && !isExpired(user) ? 'ok' : 'off'}">${user.is_active && !isExpired(user) ? "فعال" : "غیرفعال"}</span></div>
<div class="card">
<div class="row"><span>کاربر</span><span class="val">${user.username}</span></div>
<div class="row"><span>حجم مصرفی</span><span class="val">${used.toFixed(2)}${user.limit_gb ? " / " + user.limit_gb + " GB" : " GB"}</span></div>
${user.limit_gb ? `<div class="bar"><i style="width:${pct}%"></i></div>` : ""}
<div class="row"><span>درخواست‌ها</span><span class="val">${liveUsedReq(user)}${user.limit_req ? " / " + user.limit_req : ""}</span></div>
<div class="row"><span>دستگاه‌های آنلاین</span><span class="val">${activeIpCount(user)}${user.ip_limit ? " / " + user.ip_limit : ""}</span></div>
<div class="row"><span>اتصال‌های همزمان (پروتکل)</span><span class="val">${user.conn}</span></div>
<div class="row"><span>پورت‌ها</span><span class="val">${user.port}</span></div>
</div>
<div class="card">
<button class="btn" onclick="copyText(subLink.textContent,'لینک ساب کپی شد')">📋 کپی لینک اشتراک</button>
<div id="subLink" style="display:none">${sub}</div>
<button class="btn" onclick="copyText(links.textContent,'کانفیگ‌ها کپی شد')">🔌 کپی همه کانفیگ‌ها</button>
<div id="links" style="display:none">${links.join("\n")}</div>
</div>
<div class="mini">${BRAND} — صفحه وضعیت کاربر</div>
</div>
<script>
function copyText(t,msg){navigator.clipboard.writeText(t).then(()=>alert(msg)).catch(()=>alert('خطا'))}
</script></body></html>`;
};

const PANEL_HTML = `<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>⚡ ${BRAND}</title>
<style>
:root{--bg:#07090f;--card:#0e1220;--card2:#111729;--line:#1c2438;--t:#e8edf7;--m:#8b95ad;
--a:#6d8dff;--g:#3ddc97;--r:#ff6b6b;--y:#ffc857}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--t);
font:14px/1.7 Vazirmatn,system-ui,-apple-system,Segoe UI,Roboto,sans-serif;min-height:100vh}
.hidden{display:none!important}
.center{min-height:100vh;display:flex;align-items:center;justify-content:center;padding:20px}
.box{width:min(400px,94vw);background:var(--card);border:1px solid var(--line);border-radius:18px;padding:30px 26px}
.logo{font-size:34px;font-weight:900;text-align:center;background:linear-gradient(135deg,#6d8dff,#3ddc97);
-webkit-background-clip:text;background-clip:text;color:transparent}
.hint{color:var(--m);font-size:12.5px;text-align:center;margin:8px 0 20px}
label{display:block;font-size:12px;color:var(--m);font-weight:700;margin:12px 0 6px}
input,select,textarea{width:100%;background:#0a0e1a;border:1px solid var(--line);color:var(--t);
padding:11px 12px;border-radius:11px;font:14px Vazirmatn,system-ui;outline:none}
input:focus,select:focus,textarea:focus{border-color:var(--a)}
textarea{min-height:70px;resize:vertical;direction:ltr;font-family:ui-monospace,Menlo,monospace;font-size:12px}
.btn{width:100%;background:linear-gradient(135deg,#5b7cfa,#4a63e7);color:#fff;border:0;padding:13px;
border-radius:12px;font:800 14px Vazirmatn,system-ui;cursor:pointer;margin-top:18px}
.btn:hover{filter:brightness(1.08)}
.btn.ghost{background:#151c30;border:1px solid var(--line);color:var(--t)}
.btn.sm{width:auto;padding:7px 14px;font-size:12px;border-radius:9px;margin:0}
.btn.danger{background:#3a1520;border:1px solid #5c2233;color:#ff8f9a}
.btn.ok{background:#0f2a20;border:1px solid #1d4a38;color:#5ce8b0}
.err{color:var(--r);font-size:12.5px;text-align:center;margin-top:10px;min-height:18px}
/* layout */
header{position:sticky;top:0;z-index:5;background:#0a0e1aee;backdrop-filter:blur(8px);
border-bottom:1px solid var(--line);padding:12px 18px;display:flex;align-items:center;justify-content:space-between}
.brand{font-weight:900;font-size:18px;background:linear-gradient(135deg,#6d8dff,#3ddc97);
-webkit-background-clip:text;background-clip:text;color:transparent}
.chips{display:flex;gap:8px;flex-wrap:wrap}
.chip{background:var(--card2);border:1px solid var(--line);border-radius:99px;padding:5px 12px;font-size:11.5px;color:var(--m)}
.chip b{color:var(--t)}
main{padding:18px;max-width:1080px;margin:0 auto}
.stats{display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:12px;margin-bottom:16px}
.stat{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:14px 16px}
.stat .n{font-size:22px;font-weight:900;direction:ltr;text-align:right}
.stat .l{font-size:11.5px;color:var(--m)}
.toolbar{display:flex;gap:10px;align-items:center;justify-content:space-between;margin-bottom:12px;flex-wrap:wrap}
.toolbar input.search{max-width:240px}
.tablewrap{background:var(--card);border:1px solid var(--line);border-radius:14px;overflow-x:auto}
table{width:100%;border-collapse:collapse;font-size:12.5px;min-width:860px}
th{color:var(--m);font-size:11px;text-align:right;padding:11px 12px;border-bottom:1px solid var(--line);white-space:nowrap}
td{padding:10px 12px;border-bottom:1px solid #141a2c;vertical-align:middle;white-space:nowrap}
tr:last-child td{border-bottom:0}
tr:hover td{background:#10152433}
.pill{display:inline-block;padding:2px 9px;border-radius:99px;font-size:10.5px;font-weight:800}
.pill.on{background:#0f2a20;color:#5ce8b0}.pill.off{background:#2a1520;color:#ff8f9a}
.mono{direction:ltr;font-family:ui-monospace,Menlo,monospace;font-size:11.5px;color:var(--m)}
.minibar{width:70px;height:6px;background:#12182a;border-radius:99px;display:inline-block;vertical-align:middle;overflow:hidden}
.minibar>i{display:block;height:100%;background:linear-gradient(90deg,#5b7cfa,#3ddc97)}
.acts{display:flex;gap:6px}
.empty{padding:34px;text-align:center;color:var(--m);font-size:13px}
/* modal */
.overlay{position:fixed;inset:0;background:#000a;z-index:50;display:flex;align-items:center;justify-content:center;padding:14px}
.modal{width:min(620px,96vw);max-height:92vh;overflow-y:auto;background:var(--card);border:1px solid var(--line);
border-radius:18px;padding:22px}
.modal h3{margin:0 0 4px;font-size:16px}
.grid2{display:grid;grid-template-columns:1fr 1fr;gap:10px}
@media(max-width:560px){.grid2{grid-template-columns:1fr}}
.mactions{display:flex;gap:8px;margin-top:18px}
.mactions .btn{margin-top:0}
.toast{position:fixed;bottom:20px;left:50%;transform:translateX(-50%);background:#152318;border:1px solid #1d4a38;
color:#5ce8b0;padding:10px 20px;border-radius:12px;font-size:13px;z-index:99;opacity:0;transition:.25s}
.toast.show{opacity:1}
footer{color:#3d465e;font-size:11px;text-align:center;padding:20px}
</style></head><body>

<!-- setup -->
<div id="setupView" class="center hidden"><div class="box">
<div class="logo">⚡ ${BRAND}</div>
<div class="hint">اولین ورود — رمز مدیریت پنل را بسازید</div>
<label>رمز عبور</label><input id="setupPw" type="password" placeholder="حداقل ۴ کاراکتر">
<label>تکرار رمز</label><input id="setupPw2" type="password">
<button class="btn" onclick="doSetup()">ساخت پنل ⚡</button>
<div class="err" id="setupErr"></div>
</div></div>

<!-- login -->
<div id="loginView" class="center hidden"><div class="box">
<div class="logo">⚡ ${BRAND}</div>
<div class="hint">ورود به پنل مدیریت</div>
<label>رمز عبور</label><input id="loginPw" type="password" placeholder="رمز مدیریت" onkeydown="if(event.key==='Enter')doLogin()">
<button class="btn" onclick="doLogin()">ورود</button>
<div class="err" id="loginErr"></div>
</div></div>

<!-- main -->
<div id="mainView" class="hidden">
<header>
<div class="brand">⚡ ${BRAND}</div>
<div class="chips">
<span class="chip">کاربران: <b id="chUsers">0</b></span>
<span class="chip">فعال: <b id="chActive">0</b></span>
<span class="chip">حجم کل: <b id="chGb">0</b> GB</span>
<span class="chip" id="chCf" style="display:none">CF امروز: <b id="chCfN">—</b></span>
<button class="btn sm ghost" onclick="openSettings()">⚙️ تنظیمات</button>
<button class="btn sm ghost" onclick="logout()">خروج</button>
</div>
</header>
<main>
<div class="stats">
<div class="stat"><div class="n" id="stTotal">0</div><div class="l">کل کاربران</div></div>
<div class="stat"><div class="n" id="stActive">0</div><div class="l">کاربران فعال</div></div>
<div class="stat"><div class="n" id="stGb">0</div><div class="l">جمع مصرف (GB)</div></div>
<div class="stat"><div class="n" id="stOnline">0</div><div class="l">اتصال‌های آنلاین</div></div>
</div>
<div class="toolbar">
<button class="btn sm ok" onclick="openUserModal()">➕ کاربر جدید</button>
<input class="search" id="search" placeholder="جستجوی کاربر..." oninput="renderUsers()">
</div>
<div class="tablewrap">
<table><thead><tr>
<th>کاربر</th><th>وضعیت</th><th>مصرف</th><th>روز باقی‌مانده</th><th>درخواست</th><th>آنلاین</th><th>پروتکل</th><th>عملیات</th>
</tr></thead><tbody id="tbody"><tr><td colspan="8" class="empty">در حال بارگذاری...</td></tr></tbody></table>
</div>
</main>
<footer>⚡ ${BRAND} · v${VERSION} · پنل مدیریت اشتراک</footer>
</div>

<!-- user modal -->
<div id="userModal" class="overlay hidden" onclick="if(event.target===this)closeUserModal()">
<div class="modal">
<h3 id="umTitle">کاربر جدید</h3>
<div class="hint" style="text-align:right;margin:2px 0 6px">فرمول تعداد کانفیگ: آی‌پی‌ها × پورت‌ها × پروتکل‌ها</div>
<div class="grid2">
<div><label>نام کاربری *</label><input id="f_username" placeholder="myuser"></div>
<div><label>UUID (خالی = خودکار)</label><input id="f_uuid" placeholder="xxxxxxxx-xxxx-..." dir="ltr"></div>
<div><label>پروتکل</label><select id="f_conn">
<option value="vless">VLESS</option><option value="trojan">Trojan</option><option value="both">هر دو</option>
</select></div>
<div><label>پورت‌ها (جدا با ,)</label><input id="f_port" value="443" dir="ltr"></div>
<div><label>حجم (GB) — خالی = نامحدود</label><input id="f_limit_gb" type="number" min="0" step="0.1" dir="ltr"></div>
<div><label>مدت (روز) — خالی = نامحدود</label><input id="f_limit_days" type="number" min="0" dir="ltr"></div>
<div><label>سقف ریکوئست — خالی = نامحدود</label><input id="f_limit_req" type="number" min="0" dir="ltr"></div>
<div><label>سقف دستگاه همزمان — خالی = نامحدود</label><input id="f_ip_limit" type="number" min="0" dir="ltr"></div>
<div><label>اثر انگشت TLS</label><select id="f_fp">
<option>chrome</option><option>safari</option><option>firefox</option><option>ios</option><option>android</option><option>edge</option>
</select></div>
<div><label>تعداد آی‌پی تمیز (0-30)</label><input id="f_ip_count" type="number" min="0" max="30" value="6" dir="ltr"></div>
</div>
<label><input type="checkbox" id="f_auto_ip" checked style="width:auto"> چرخش خودکار آی‌پی تمیز (لیست خودکار)</label>
<label><input type="checkbox" id="f_start_fc" style="width:auto"> شمارش زمان از اولین اتصال کاربر</label>
<label>لیست آی‌پی/دامنه دستی (هر خط یکی — وقتی چرخش خودکار خاموش است)</label>
<textarea id="f_ips" placeholder="1.2.3.4&#10;example.com" dir="ltr"></label>
<label>پروکسی SOCKS5/HTTP اختیاری برای خروج (مثلاً socks5://user:pass@ip:port)</label>
<input id="f_socks5" placeholder="خالی = اتصال مستقیم" dir="ltr">
<label>فرگمنت (مثلاً 200-3000,1-2 — خالی = بدون)</label>
<input id="f_frag" placeholder="200-3000,1-2" dir="ltr">
<label>یادداشت (اختیاری)</label>
<input id="f_note" placeholder="مثلاً: مشتری ویژه">
<div class="err" id="umErr"></div>
<div class="mactions">
<button class="btn ghost" onclick="closeUserModal()">انصراف</button>
<button class="btn" id="umSave" onclick="saveUser()">ذخیره</button>
</div>
</div></div>

<!-- settings modal -->
<div id="setModal" class="overlay hidden" onclick="if(event.target===this)closeSettings()">
<div class="modal">
<h3>⚙️ تنظیمات پنل</h3>
<label>تغییر رمز مدیریت</label>
<div style="display:flex;gap:8px"><input id="s_newpw" type="password" placeholder="رمز جدید">
<button class="btn sm" onclick="setPassword()">تغییر</button></div>
<label>توکن API کلودفلر (برای نمایش آمار مصرف — اختیاری)</label>
<div style="display:flex;gap:8px"><input id="s_cf" type="password" placeholder="CF API Token" dir="ltr">
<button class="btn sm" onclick="setCf()">ذخیره</button></div>
<div class="hint" style="text-align:right;font-size:11px">دسترسی‌های لازم: Account → D1: Edit و Account → Workers Scripts: Edit و User → API Tokens: Read</div>
<div id="s_usage" class="hint" style="text-align:right"></div>
<div class="err" id="sErr"></div>
<div class="mactions"><button class="btn ghost" onclick="closeSettings()">بستن</button></div>
</div></div>

<!-- sub modal -->
<div id="subModal" class="overlay hidden" onclick="if(event.target===this)closeSub()">
<div class="modal">
<h3 id="subTitle">لینک اشتراک</h3>
<label>لینک ساب (base64)</label>
<textarea id="subText" readonly style="min-height:90px"></textarea>
<div class="mactions">
<button class="btn ghost" onclick="closeSub()">بستن</button>
<button class="btn" onclick="copySub()">کپی</button>
</div>
</div></div>

<div class="toast" id="toast"></div>

<script>
const API = (p, opts) => fetch(p, opts).then(async r => {
  const d = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(d.error || ('خطای ' + r.status));
  return d;
});
const J = (method, body) => ({ method, headers: {'Content-Type':'application/json'}, body: JSON.stringify(body || {}) });
let ALL = [];
let EDIT_NAME = null;

function toast(msg){const t=document.getElementById('toast');t.textContent=msg;t.classList.add('show');
setTimeout(()=>t.classList.remove('show'),2200)}
function show(id){document.getElementById(id).classList.remove('hidden')}
function hide(id){document.getElementById(id).classList.add('hidden')}
function showView(v){['setupView','loginView','mainView'].forEach(x=>hide(x));show(v)}

async function boot(){
  try{
    const me = await API('/api/me');
    showView('mainView'); loadAll();
  }catch(e){
    try{
      const s = await fetch('/api/settings').then(r=>r.json()).catch(()=>null);
      // 401 → need login; detect setup via login attempt error message
      showView('loginView');
    }catch{ showView('loginView') }
    // distinguish setup: try /api/me gives 401; call /api/settings unauth → 401 too.
    // Use setup probe:
    fetch('/api/login', J('POST',{password:''})).then(r=>r.json()).then(d=>{
      if(d.error==='ابتدا رمز تعیین کنید') showView('setupView');
    }).catch(()=>{});
  }
}
async function doSetup(){
  const a=document.getElementById('setupPw').value, b=document.getElementById('setupPw2').value;
  const err=document.getElementById('setupErr'); err.textContent='';
  if(a.length<4) return err.textContent='رمز حداقل ۴ کاراکتر';
  if(a!==b) return err.textContent='رمزها یکسان نیستند';
  try{ await API('/api/setup', J('POST',{password:a})); showView('mainView'); loadAll(); }
  catch(e){ err.textContent=e.message }
}
async function doLogin(){
  const err=document.getElementById('loginErr'); err.textContent='';
  try{
    await API('/api/login', J('POST',{password:document.getElementById('loginPw').value}));
    showView('mainView'); loadAll();
  }catch(e){ err.textContent=e.message }
}
async function logout(){ await fetch('/api/logout', J('POST',{})); showView('loginView') }

async function loadAll(){
  try{
    const [{users}, stats] = await Promise.all([API('/api/users'), API('/api/stats')]);
    ALL = users;
    document.getElementById('chUsers').textContent = stats.total;
    document.getElementById('chActive').textContent = stats.active;
    document.getElementById('chGb').textContent = stats.total_gb.toFixed(1);
    document.getElementById('stTotal').textContent = stats.total;
    document.getElementById('stActive').textContent = stats.active;
    document.getElementById('stGb').textContent = stats.total_gb.toFixed(1);
    document.getElementById('stOnline').textContent = users.reduce((s,u)=>s+(u.online||0),0);
    renderUsers();
    API('/api/settings').then(s=>{
      if(s.usage){document.getElementById('chCf').style.display='';
        document.getElementById('chCfN').textContent = (s.usage.requestsToday||0).toLocaleString();}
      if(s.has_cf) document.getElementById('s_cf').value='•••••• (ذخیره شده)';
      if(s.usage) document.getElementById('s_usage').textContent =
        'آمار CF امروز: ' + (s.usage.requestsToday||0) + ' درخواست ورکر · ' + (s.usage.d1Reads||0) + ' خواندن D1 · ' + (s.usage.d1Writes||0) + ' نوشتن D1';
    }).catch(()=>{});
  }catch(e){ if(String(e.message).includes('unauthorized')) showView('loginView'); }
}
setInterval(()=>{ if(!document.getElementById('mainView').classList.contains('hidden')) loadAll().catch(()=>{}) }, 30000);

function daysLeft(u){
  if(!u.limit_days) return '∞';
  if(u.expired) return '0';
  const base = u.start_fc===1 ? (u.first_conn||0) : u.created_at;
  if(u.start_fc===1 && !u.first_conn) return 'شروع نشده';
  return Math.max(0, Math.ceil((base + u.limit_days*86400000 - Date.now())/86400000));
}
function renderUsers(){
  const q = (document.getElementById('search').value||'').toLowerCase();
  const rows = ALL.filter(u=>!q || u.username.toLowerCase().includes(q));
  const tb = document.getElementById('tbody');
  if(!rows.length){ tb.innerHTML='<tr><td colspan="8" class="empty">کاربری وجود ندارد — اولین کاربر را بسازید ➕</td></tr>'; return; }
  tb.innerHTML = rows.map(u=>{
    const pct = u.limit_gb ? Math.min(100, Math.round((u.live_gb/u.limit_gb)*100)) : 0;
    const on = u.is_active===1 && !u.expired;
    const uname = esc(u.username);
    const pillCls = on ? 'on' : 'off';
    const pillTxt = on ? 'فعال' : 'غیرفعال';
    const gbTxt = u.live_gb.toFixed(2) + (u.limit_gb ? '/' + u.limit_gb : '') + ' GB';
    const reqTxt = u.live_req + (u.limit_req ? '/' + u.limit_req : '');
    const onTxt = (u.online || 0) + (u.ip_limit ? '/' + u.ip_limit : '');
    const togTitle = u.is_active === 1 ? 'غیرفعال' : 'فعال';
    const togIcon = u.is_active === 1 ? '⏸' : '▶';
    return '<tr>'
      + '<td><b>' + uname + '</b><div class="mono">' + u.uuid.slice(0,18) + '…</div></td>'
      + '<td><span class="pill ' + pillCls + '">' + pillTxt + '</span></td>'
      + '<td>' + gbTxt + ' <span class="minibar"><i style="width:' + pct + '%"></i></span></td>'
      + '<td>' + daysLeft(u) + '</td>'
      + '<td>' + reqTxt + '</td>'
      + '<td>' + onTxt + '</td>'
      + '<td>' + esc(u.conn) + '</td>'
      + '<td><div class="acts">'
      + '<button class="btn sm ok" title="لینک ساب" onclick="showSub(\'' + uname + '\')">📋</button>'
      + '<button class="btn sm ghost" title="ویرایش" onclick="openUserModal(\'' + uname + '\')">✏️</button>'
      + '<button class="btn sm ghost" title="' + togTitle + '" onclick="toggleUser(\'' + uname + '\')">' + togIcon + '</button>'
      + '<button class="btn sm danger" title="حذف" onclick="delUser(\'' + uname + '\')">🗑</button>'
      + '</div></td></tr>';
  }).join('');
}
function esc(s){return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}

function openUserModal(name){
  EDIT_NAME = name || null;
  document.getElementById('umErr').textContent='';
  document.getElementById('umTitle').textContent = name ? 'ویرایش کاربر: '+name : 'کاربر جدید';
  const f = id => document.getElementById(id);
  if(name){
    const u = ALL.find(x=>x.username===name);
    f('f_username').value=u.username; f('f_uuid').value=u.uuid; f('f_conn').value=u.conn;
    f('f_port').value=u.port; f('f_limit_gb').value=u.limit_gb??''; f('f_limit_days').value=u.limit_days??'';
    f('f_limit_req').value=u.limit_req??''; f('f_ip_limit').value=u.ip_limit??'';
    f('f_fp').value=u.fp||'chrome'; f('f_ip_count').value=u.ip_count??6;
    f('f_auto_ip').checked=u.auto_ip===1; f('f_start_fc').checked=u.start_fc===1;
    f('f_ips').value=u.ips||''; f('f_socks5').value=u.socks5||''; f('f_frag').value=u.frag||''; f('f_note').value=u.note||'';
    document.getElementById('umSave').textContent='ذخیره تغییرات';
  }else{
    ['f_username','f_uuid','f_limit_gb','f_limit_days','f_limit_req','f_ip_limit','f_ips','f_socks5','f_frag','f_note']
      .forEach(id=>f(id).value='');
    f('f_username').value=''; f('f_conn').value='vless'; f('f_port').value='443';
    f('f_fp').value='chrome'; f('f_ip_count').value=6; f('f_auto_ip').checked=true; f('f_start_fc').checked=false;
    document.getElementById('umSave').textContent='ساخت کاربر';
  }
  show('userModal');
}
function closeUserModal(){hide('userModal')}
async function saveUser(){
  const err=document.getElementById('umErr'); err.textContent='';
  const f = id => document.getElementById(id);
  const body = {
    username: f('f_username').value.trim(), uuid: f('f_uuid').value.trim(), conn: f('f_conn').value,
    port: f('f_port').value.trim(), limit_gb: f('f_limit_gb').value, limit_days: f('f_limit_days').value,
    limit_req: f('f_limit_req').value, ip_limit: f('f_ip_limit').value, fp: f('f_fp').value,
    ip_count: f('f_ip_count').value, auto_ip: f('f_auto_ip').checked?1:0, start_fc: f('f_start_fc').checked?1:0,
    ips: f('f_ips').value, socks5: f('f_socks5').value.trim(), frag: f('f_frag').value.trim(), note: f('f_note').value
  };
  try{
    if(EDIT_NAME) await API('/api/users/'+encodeURIComponent(EDIT_NAME), J('PUT', body));
    else await API('/api/users', J('POST', body));
    closeUserModal(); toast('ذخیره شد ✅'); loadAll();
  }catch(e){ err.textContent=e.message }
}
async function toggleUser(n){
  try{ await API('/api/users/'+encodeURIComponent(n), J('PUT',{action:'toggle'})); toast('تغییر وضعیت ✅'); loadAll(); }
  catch(e){ toast(e.message) }
}
async function delUser(n){
  if(!confirm('کاربر «'+n+'» حذف شود؟')) return;
  try{ await API('/api/users/'+encodeURIComponent(n), {method:'DELETE'}); toast('حذف شد'); loadAll(); }
  catch(e){ toast(e.message) }
}
function showSub(n){
  document.getElementById('subTitle').textContent = 'لینک اشتراک — '+n;
  document.getElementById('subText').value = location.origin+'/sub/'+encodeURIComponent(n)+'\\n'+location.origin+'/yaml/'+encodeURIComponent(n)+'\\n'+location.origin+'/status/'+encodeURIComponent(n);
  show('subModal');
}
function closeSub(){hide('subModal')}
function copySub(){
  const t=document.getElementById('subText');
  navigator.clipboard.writeText(t.value).then(()=>toast('کپی شد ✅')).catch(()=>{t.select();document.execCommand('copy');toast('کپی شد')});
}
function openSettings(){ show('setModal'); API('/api/settings').then(s=>{
  if(s.usage) document.getElementById('s_usage').textContent =
    'آمار CF امروز: ' + (s.usage.requestsToday||0) + ' درخواست ورکر · ' + (s.usage.d1Reads||0) + ' خواندن D1 · ' + (s.usage.d1Writes||0) + ' نوشتن D1';
}).catch(()=>{}) }
function closeSettings(){hide('setModal')}
async function setPassword(){
  const e=document.getElementById('sErr'); e.textContent='';
  try{ await API('/api/settings', J('POST',{action:'set_password', password:document.getElementById('s_newpw').value}));
    toast('رمز عوض شد ✅'); closeSettings(); }catch(x){ e.textContent=x.message }
}
async function setCf(){
  const e=document.getElementById('sErr'); e.textContent='';
  const v=document.getElementById('s_cf').value;
  if(!v || v.includes('•')){ e.textContent='توکن جدید وارد کنید'; return }
  try{ await API('/api/settings', J('POST',{action:'set_cf', cf_token:v})); toast('توکن ذخیره شد ✅'); closeSettings(); }
  catch(x){ e.textContent=x.message }
}
boot();
</script></body></html>`;

// ─────────────────────────── router ───────────────────────────
export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const path = url.pathname;
    const requestId = request.headers.get("cf-ray") || `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
    try {
      if (!env.DB) return new Response("D1 binding 'DB' is missing", { status: 503 });
      await ensureSchema(env.DB);

      // Public, non-sensitive runtime check for deployment diagnosis.
      if (path === "/healthz" && request.method === "GET") {
        const db = await env.DB.prepare("SELECT 1 AS ok").first();
        if (db?.ok !== 1) return json({ ok: false, service: BRAND, database: "unavailable", request_id: requestId }, {}, 503);
        return json({ ok: true, service: BRAND, version: VERSION, database: "ok" });
      }

      // WebSocket → proxy core
    if ((request.headers.get("Upgrade") || "").toLowerCase() === "websocket") {
      return handleProxy(request, env, ctx);
    }

    // subscriptions
    if (path.startsWith("/sub/") || path.startsWith("/feed/") || path.startsWith("/yaml/")) {
      const kind = path.startsWith("/yaml/") ? "yaml" : "text";
      const name = decodeURIComponent(path.slice(path.startsWith("/yaml/") ? 6 : (path.startsWith("/feed/") ? 6 : 5)));
      const user = await env.DB.prepare("SELECT * FROM users WHERE username = ? COLLATE NOCASE").bind(name).first();
      if (!user) return new Response("Not Found", { status: 404 });
      return kind === "yaml" ? generateYaml(user, url.hostname) : generateText(user, url.hostname);
    }

    // user status page
    if (path.startsWith("/status/")) {
      const name = decodeURIComponent(path.slice(8));
      const user = await env.DB.prepare("SELECT * FROM users WHERE username = ? COLLATE NOCASE").bind(name).first();
      if (!user) return page("<h2 style='color:#8b95ad;text-align:center;margin-top:40vh'>کاربر پیدا نشد</h2>", 404);
      return page(STATUS_PAGE(user, url.hostname));
    }

    // api
    if (path.startsWith("/api/")) return handleApi(request, url, env, ctx);

    // panel
    if (path === "/panel" || path === "/login" || path === "/") {
      if (path === "/") return page(LANDING(url.hostname));
      return page(PANEL_HTML);
    }

    return new Response("Not Found", { status: 404 });
    } catch (error) {
      // Keep runtime failures diagnosable instead of returning Cloudflare's opaque Error 1101.
      console.error("Darligod Worker request failed", {
        request_id: requestId,
        path,
        error: String(error?.stack || error)
      });
      return json({
        error: "درخواست Worker با خطا مواجه شد؛ وضعیت /healthz و گزارش خطا را در Cloudflare بررسی کنید.",
        request_id: requestId
      }, {}, 500);
    }
  }
};
