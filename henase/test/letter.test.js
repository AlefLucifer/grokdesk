import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';
import handler from '../api/letter.js';

let calls;
let ip = 0;

function call({ method = 'POST', body, headers = {} } = {}) {
  const out = { headers: {} };
  const res = {
    setHeader: (k, v) => { out.headers[k] = v; },
    status(code) { out.status = code; return this; },
    json(data) { out.body = data; return out; },
  };
  const req = {
    method,
    body,
    headers: { host: 'henase.test', 'x-forwarded-for': `10.0.0.${ip}`, ...headers },
  };
  return handler(req, res).then(() => out);
}

beforeEach(() => {
  ip += 1;
  calls = [];
  process.env.TELEGRAM_BOT_TOKEN = 'TEST';
  process.env.TELEGRAM_CHAT_ID = '42';
  globalThis.fetch = async (url, init) => {
    calls.push({ url, payload: JSON.parse(init.body) });
    return { json: async () => ({ ok: true, result: {} }) };
  };
});

test('forwards a letter to the configured chat', async () => {
  const out = await call({ body: { letter: '  سلام <b>من</b> میام  ' } });
  assert.equal(out.status, 200);
  assert.equal(calls[0].url, 'https://api.telegram.org/botTEST/sendMessage');
  assert.equal(calls[0].payload.chat_id, '42');
  assert.ok(calls[0].payload.text.endsWith('سلام <b>من</b> میام'));
});

test('rejects empty, missing and oversized letters without calling Telegram', async () => {
  assert.equal((await call({ body: { letter: '   ' } })).status, 400);
  assert.equal((await call({ body: undefined })).status, 400);
  assert.equal((await call({ body: { letter: 'x'.repeat(3501) } })).status, 413);
  assert.equal(calls.length, 0);
});

test('rejects other origins and methods', async () => {
  const headers = { origin: 'https://evil.test' };
  assert.equal((await call({ body: { letter: 'hi' }, headers })).status, 403);
  assert.equal((await call({ method: 'DELETE' })).status, 405);
});

test('limits repeated sends from one visitor', async () => {
  for (let i = 0; i < 5; i += 1) assert.equal((await call({ body: { letter: 'hi' } })).status, 200);
  assert.equal((await call({ body: { letter: 'hi' } })).status, 429);
});

test('reports Telegram failures without leaking the token', async () => {
  globalThis.fetch = async () => ({
    json: async () => ({ ok: false, error_code: 401, description: 'Unauthorized' }),
  });
  const out = await call({ body: { letter: 'hi' } });
  assert.equal(out.status, 502);
  assert.ok(!JSON.stringify(out.body).includes('TEST'));
  assert.deepEqual((await call({ method: 'GET' })).body, {
    ready: false,
    reason: 'telegram_unreachable',
  });
});
