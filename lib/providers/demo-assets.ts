export const DEMO_VIDEO_HTML = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>Nebula Product Teaser</title>
<style>
  html,body{margin:0;height:100%;background:#050508;display:grid;place-items:center;overflow:hidden}
  canvas{width:min(100vw,1280px);height:auto;display:block;border-radius:18px;box-shadow:0 30px 120px -30px #7c5cff}
</style>
</head>
<body>
<canvas id="stage" width="1280" height="720"></canvas>
<script>
const c = document.getElementById('stage');
const x = c.getContext('2d');
const W = 1280, H = 720;
const start = performance.now();
const ease = t => 1 - Math.pow(1 - t, 3);
function hash(n){ return Math.abs(Math.sin(n * 127.1) * 43758.5453) % 1; }
const stars = Array.from({length: 220}, (_, i) => ({
  x: hash(i) * W, y: hash(i + 9.7) * H, z: 0.3 + hash(i + 3.1), s: 0.4 + hash(i + 7.7) * 1.6
}));
const palette = ['#8b5cf6', '#22d3ee', '#f472b6'];

function frame(now) {
  const t = Math.min(12, (now - start) / 1000);
  x.clearRect(0, 0, W, H);
  const g = x.createLinearGradient(0, 0, W, H);
  g.addColorStop(0, '#07070f'); g.addColorStop(0.6, '#0b0a18'); g.addColorStop(1, '#04040a');
  x.fillStyle = g; x.fillRect(0, 0, W, H);

  for (let i = 0; i < 4; i++) {
    const cx = W * (0.25 + 0.2 * i) + Math.sin(t * 0.35 + i * 1.7) * 90;
    const cy = H * 0.45 + Math.cos(t * 0.28 + i * 2.1) * 70;
    const r = 260 + i * 70;
    const rg = x.createRadialGradient(cx, cy, 0, cx, cy, r);
    rg.addColorStop(0, palette[i % 3] + '55');
    rg.addColorStop(1, 'transparent');
    x.fillStyle = rg;
    x.fillRect(cx - r, cy - r, r * 2, r * 2);
  }

  for (const s of stars) {
    const py = (s.y + t * 14 * s.z) % H;
    x.globalAlpha = 0.25 + s.z * 0.55;
    x.fillStyle = '#dbeafe';
    x.beginPath(); x.arc(s.x, py, s.s, 0, 7); x.fill();
  }
  x.globalAlpha = 1;

  const p = ease(Math.min(1, t / 1.6));
  const drift = Math.sin(t * 0.4) * 8;
  x.save();
  x.translate(W / 2 + drift, H / 2);
  x.textAlign = 'center';
  x.globalAlpha = p;
  x.fillStyle = '#ffffff';
  x.font = '700 92px Inter, system-ui, sans-serif';
  x.fillText('GROKDESK', 0, -18);
  x.globalAlpha = p * 0.7;
  x.fillStyle = '#a5f3fc';
  x.font = '500 26px Inter, system-ui, sans-serif';
  x.fillText('ONE WORKSPACE · EVERY MODEL', 0, 44);
  x.globalAlpha = p * 0.9;
  const lineW = 260 * ease(Math.min(1, Math.max(0, (t - 0.6) / 1.4)));
  const lg = x.createLinearGradient(-lineW / 2, 0, lineW / 2, 0);
  lg.addColorStop(0, '#8b5cf6'); lg.addColorStop(0.5, '#22d3ee'); lg.addColorStop(1, '#f472b6');
  x.fillStyle = lg;
  x.fillRect(-lineW / 2, 80, lineW, 3);
  x.restore();

  const out = t > 10.6 ? Math.min(1, (t - 10.6) / 1.4) : 0;
  if (out > 0) { x.globalAlpha = out; x.fillStyle = '#04040a'; x.fillRect(0, 0, W, H); }

  const vg = x.createRadialGradient(W / 2, H / 2, H * 0.25, W / 2, H / 2, W * 0.75);
  vg.addColorStop(0, 'transparent'); vg.addColorStop(1, 'rgba(0,0,0,0.55)');
  x.globalAlpha = 1; x.fillStyle = vg; x.fillRect(0, 0, W, H);

  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
</script>
</body>
</html>`;

export const DEMO_LANDING_HTML = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>Nova — Ship faster</title>
<style>
  :root{--bg:#07070c;--panel:#0d0d14;--line:rgba(255,255,255,.08);--text:#e8e8f2;--muted:#8f8fa8;--v:#8b5cf6;--c:#22d3ee}
  *{box-sizing:border-box;margin:0}
  body{background:var(--bg);color:var(--text);font-family:Inter,system-ui,sans-serif;line-height:1.6}
  .wrap{max-width:1120px;margin:0 auto;padding:0 24px}
  header{display:flex;align-items:center;justify-content:space-between;padding:20px 0;border-bottom:1px solid var(--line)}
  .logo{display:flex;gap:10px;align-items:center;font-weight:700;letter-spacing:-.02em}
  .dot{width:26px;height:26px;border-radius:8px;background:linear-gradient(135deg,var(--v),var(--c));box-shadow:0 0 24px #8b5cf655}
  nav{display:flex;gap:24px;font-size:14px;color:var(--muted)}
  nav a{color:inherit;text-decoration:none}nav a:hover{color:var(--text)}
  .btn{padding:10px 18px;border-radius:10px;background:linear-gradient(135deg,#8b5cf6,#6d3ff0);color:#fff;text-decoration:none;font-size:14px;font-weight:600;box-shadow:0 8px 30px -8px #8b5cf6}
  .hero{padding:110px 0 80px;text-align:center;position:relative}
  .hero:before{content:"";position:absolute;inset:-140px 0 auto;height:420px;background:radial-gradient(60% 60% at 50% 30%,#8b5cf622,transparent 70%);pointer-events:none}
  .pill{display:inline-flex;gap:8px;align-items:center;padding:6px 14px;border:1px solid var(--line);border-radius:999px;font-size:12px;color:var(--muted);background:#ffffff05}
  h1{font-size:clamp(38px,6vw,68px);line-height:1.06;letter-spacing:-.04em;margin:24px auto 18px;max-width:14ch;font-weight:700}
  h1 span{background:linear-gradient(92deg,#c4b5fd,#a5f3fc,#f9a8d4);-webkit-background-clip:text;background-clip:text;color:transparent}
  .sub{color:var(--muted);font-size:18px;max-width:56ch;margin:0 auto 32px}
  .cta{display:flex;gap:12px;justify-content:center;flex-wrap:wrap}
  .ghost{padding:10px 18px;border-radius:10px;border:1px solid var(--line);color:var(--text);text-decoration:none;font-size:14px;background:#ffffff05}
  .grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:16px;padding:40px 0 90px}
  .card{background:var(--panel);border:1px solid var(--line);border-radius:16px;padding:22px;transition:.2s}
  .card:hover{transform:translateY(-2px);border-color:#ffffff22}
  .card h3{font-size:15px;margin-bottom:8px}
  .card p{font-size:14px;color:var(--muted)}
  .ico{width:34px;height:34px;border-radius:10px;background:#8b5cf61a;border:1px solid #8b5cf633;display:grid;place-items:center;margin-bottom:14px;color:#c4b5fd;font-size:16px}
  footer{border-top:1px solid var(--line);padding:26px 0;color:var(--muted);font-size:13px;display:flex;justify-content:space-between;gap:12px;flex-wrap:wrap}
  @media(max-width:720px){nav{display:none}}
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div class="logo"><span class="dot"></span>Nova</div>
    <nav><a href="#features">Features</a><a href="#pricing">Pricing</a><a href="#docs">Docs</a></nav>
    <a class="btn" href="#start">Start free</a>
  </header>
  <section class="hero">
    <span class="pill">● Now in public beta</span>
    <h1>Ship your idea <span>this afternoon</span></h1>
    <p class="sub">Nova turns a sentence into a deployed product. Design, code, data and hosting — one calm surface, zero glue code.</p>
    <div class="cta"><a class="btn" href="#start">Start building — free</a><a class="ghost" href="#docs">Read the docs</a></div>
  </section>
  <section class="grid" id="features">
    <div class="card"><div class="ico">◆</div><h3>Design that ships</h3><p>Production components, not mockups. Every screen is responsive and accessible on day one.</p></div>
    <div class="card"><div class="ico">⌘</div><h3>Agentic by default</h3><p>An agent that reads your repo, runs the tests and opens the PR while you sleep.</p></div>
    <div class="card"><div class="ico">∞</div><h3>Your whole stack</h3><p>Vercel, Supabase, GitHub and MCP servers wired in with real tokens.</p></div>
  </section>
  <footer><span>© 2026 Nova Labs</span><span>Built with GrokDesk</span></footer>
</div>
</body>
</html>`;
