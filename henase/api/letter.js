// Receives the letter from the page and forwards it to Telegram.
// Secrets live only in environment variables: TELEGRAM_BOT_TOKEN, TELEGRAM_CHAT_ID.

const MAX_LENGTH = 3500; // Telegram allows 4096 characters per message.
const WINDOW_MS = 60_000;
const MAX_PER_WINDOW = 5;
const recent = new Map(); // Best effort: per warm function instance.

function rateLimited(ip, now = Date.now()) {
  for (const [key, times] of recent) {
    if (now - times[times.length - 1] > WINDOW_MS) recent.delete(key);
  }
  const times = (recent.get(ip) ?? []).filter((t) => now - t < WINDOW_MS);
  if (times.length >= MAX_PER_WINDOW) return true;
  recent.set(ip, [...times, now]);
  return false;
}

function sameOrigin(req) {
  const origin = req.headers.origin;
  if (!origin) return true;
  try {
    return new URL(origin).host === (req.headers['x-forwarded-host'] ?? req.headers.host);
  } catch {
    return false;
  }
}

async function telegram(method, payload) {
  const response = await fetch(
    `https://api.telegram.org/bot${process.env.TELEGRAM_BOT_TOKEN}/${method}`,
    {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(payload),
      signal: AbortSignal.timeout(8000),
    },
  );
  const data = await response.json();
  if (!data.ok) throw new Error(`Telegram ${method}: ${data.error_code} ${data.description}`);
  return data.result;
}

export default async function handler(req, res) {
  const chatId = process.env.TELEGRAM_CHAT_ID;
  const configured = Boolean(process.env.TELEGRAM_BOT_TOKEN && chatId);

  // Health check: says whether the bot can reach the chat, and nothing else.
  if (req.method === 'GET') {
    res.setHeader('Cache-Control', 'public, s-maxage=30');
    if (!configured) return res.status(503).json({ ready: false, reason: 'not_configured' });
    try {
      await telegram('getChat', { chat_id: chatId });
      return res.status(200).json({ ready: true });
    } catch (error) {
      console.error(error.message);
      return res.status(503).json({ ready: false, reason: 'telegram_unreachable' });
    }
  }

  res.setHeader('Cache-Control', 'no-store');
  if (req.method !== 'POST') {
    res.setHeader('Allow', 'GET, POST');
    return res.status(405).json({ ok: false, error: 'method' });
  }
  if (!sameOrigin(req)) return res.status(403).json({ ok: false, error: 'origin' });

  let letter;
  try {
    letter = req.body?.letter; // Vercel throws here when the JSON is malformed.
  } catch {
    letter = undefined;
  }
  if (typeof letter !== 'string' || !letter.trim()) {
    return res.status(400).json({ ok: false, error: 'empty' });
  }
  letter = letter.trim();
  if (letter.length > MAX_LENGTH) return res.status(413).json({ ok: false, error: 'too_long' });

  const ip = String(req.headers['x-forwarded-for'] ?? 'unknown').split(',')[0].trim();
  if (rateLimited(ip)) return res.status(429).json({ ok: false, error: 'rate' });

  if (!configured) {
    console.error('TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID is missing');
    return res.status(503).json({ ok: false, error: 'not_configured' });
  }

  try {
    await telegram('sendMessage', { chat_id: chatId, text: `💌 یه نامه برات اومده\n\n${letter}` });
    return res.status(200).json({ ok: true });
  } catch (error) {
    console.error(error.message);
    return res.status(502).json({ ok: false, error: 'telegram' });
  }
}
