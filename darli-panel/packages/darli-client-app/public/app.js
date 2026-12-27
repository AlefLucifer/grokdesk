/**
 * دارلی کلاینت — رابط کاربری
 *
 * همه‌چیز از یک منبع واحد (SSE) می‌آید؛ هیچ شمارنده‌ای در مرورگر ساخته نمی‌شود.
 * دلیلش ساده است: عددِ حجم باید همان چیزی باشد که هستهٔ اتصال شمارش کرده، وگرنه
 * کاربر «۰» می‌بیند در حالی که ترافیک رد شده — دقیقاً باگی که قبلاً در پنل داشتیم.
 */
const FA_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹']
const fa = (value) => String(value).replace(/\d/g, (d) => FA_DIGITS[Number(d)])

const UNITS = ['بایت', 'کیلوبایت', 'مگابایت', 'گیگابایت', 'ترابایت']
function bytes(value) {
  let n = Math.max(0, Number(value) || 0)
  let i = 0
  while (n >= 1024 && i < UNITS.length - 1) {
    n /= 1024
    i++
  }
  const text = i === 0 ? fa(Math.round(n)) : fa(n.toFixed(n >= 100 ? 0 : n >= 10 ? 1 : 2))
  return `${text} ${UNITS[i]}`
}

function countdown(seconds) {
  const s = Math.max(0, Math.floor(Number(seconds) || 0))
  if (!s) return '—'
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  return h ? `${fa(h)} ساعت و ${fa(m)} دقیقه` : `${fa(m)} دقیقه`
}

function uptime(ms) {
  const total = Math.floor(Math.max(0, ms) / 1000)
  const h = Math.floor(total / 3600)
  const m = Math.floor((total % 3600) / 60)
  const s = total % 60
  return h ? `${fa(h)}:${fa(String(m).padStart(2, '0'))}:${fa(String(s).padStart(2, '0'))}` : `${fa(m)}:${fa(String(s).padStart(2, '0'))}`
}

const $ = (id) => document.getElementById(id)
let stream = null
let lastState = null
let search = ''
let busy = false

async function api(path, body) {
  const res = await fetch(path, {
    method: body ? 'POST' : 'GET',
    headers: body ? { 'content-type': 'application/json' } : {},
    body: body ? JSON.stringify(body) : undefined,
    credentials: 'same-origin',
  })
  const data = await res.json().catch(() => ({ ok: false, error: 'پاسخ خوانا نبود' }))
  if (!res.ok || data.ok === false) throw new Error(data.error || `خطای ${res.status}`)
  return data
}

function openStream() {
  if (stream) stream.close()
  stream = new EventSource('/api/stream')
  stream.onmessage = (event) => {
    try {
      render(JSON.parse(event.data))
    } catch {}
  }
  stream.onerror = () => {
    stream.close()
    stream = null
    setTimeout(openStream, 2000)
  }
}

/* ───────────── رندر ───────────── */
function render(state) {
  lastState = state
  const on = state.connected
  const pill = $('status-pill')
  pill.classList.toggle('on', on)
  $('status-text').textContent = on ? `وصل — ${state.running.label}` : 'قطع'
  const btn = $('connect-btn')
  btn.textContent = on ? 'قطع اتصال' : 'وصل شدن'
  btn.classList.toggle('danger', on)
  btn.classList.toggle('primary', !on)
  btn.disabled = busy

  $('m-up').textContent = bytes(state.bytes.up)
  $('m-down').textContent = bytes(state.bytes.down)
  $('m-conns').textContent = fa(state.connections)
  $('m-uptime').textContent = on ? uptime(state.running.uptimeMs) : '—'
  $('socks-addr').textContent = `SOCKS5 ${state.running ? `127.0.0.1:${state.running.socksPort}` : '—'}`
  $('http-addr').textContent = `HTTP ${state.running ? `127.0.0.1:${state.running.httpPort}` : '—'}`
  $('autoswitch').checked = Boolean(state.autoSwitch)

  renderPanels(state)
  renderNodes(state)
  renderLog(state)
}

function renderPanels(state) {
  const host = $('panel-cards')
  host.innerHTML = ''
  if (!state.panels.length) {
    host.innerHTML = '<p class="hint">هنوز پنلی افزوده نشده. آدرس و توکن اشتراک را در فرم پایین بدهید.</p>'
    return
  }
  for (const panel of state.panels) {
    const card = document.createElement('article')
    card.className = `panel-card${panel.active ? ' active' : ''}`
    const usage = panel.usage
    const percent = usage ? (usage.limitBytes ? usage.percent : 0) : 0
    const kind = !usage || usage.unknown ? '' : usage.drained ? 'bad' : percent > 85 ? 'warn' : ''
    card.innerHTML = `
      <div class="panel-head">
        <b></b>
        ${panel.active ? '<span class="tag">فعال</span>' : ''}
      </div>
      <div class="panel-url"></div>
      <div class="bar ${kind}"><i style="width:${Math.min(100, percent)}%"></i></div>
      <div class="panel-usage">
        <span>${usage ? (usage.unknown ? 'نامشخص' : `${bytes(usage.usedBytes)} از ${usage.limitBytes ? bytes(usage.limitBytes) : 'بدون سقف'}`) : 'بدون داده'}</span>
        <span>${usage && usage.secondsToReset ? `مهلت: <b>${countdown(usage.secondsToReset)}</b>` : ''}</span>
      </div>
      <div class="panel-usage">
        <span>${fa(panel.nodes)} گره</span>
        ${usage && usage.drained ? '<span style="color:var(--bad)">سقف روزانه پر شده</span>' : ''}
      </div>
      <div class="panel-tools">
        <button class="btn" data-act="refresh">به‌روزرسانی اشتراک</button>
        <button class="btn" data-act="usage">سهمیه</button>
        <button class="btn danger" data-act="remove">حذف</button>
      </div>`
    card.querySelector('.panel-head b').textContent = panel.name
    card.querySelector('.panel-url').textContent = panel.url
    for (const button of card.querySelectorAll('button')) {
      button.onclick = () => panelAction(button.dataset.act, panel.name)
    }
    host.appendChild(card)
  }
}

async function panelAction(action, name) {
  busy = true
  if (lastState) render(lastState)
  try {
    if (action === 'refresh') await api('/api/panel/refresh', { name })
    else if (action === 'usage') await api('/api/usage', {})
    else if (action === 'remove') await api('/api/panel/remove', { name })
  } catch (error) {
    flash($('panel-error'), error.message)
  } finally {
    busy = false
    refresh()
  }
}

function latencyBadge(value) {
  if (value === null || value === undefined) return { text: 'نجسته', cls: '' }
  if (value < 0) return { text: 'بدون پاسخ', cls: 'dead' }
  if (value <= 120) return { text: `${fa(value)}ms`, cls: 'ok' }
  if (value <= 400) return { text: `${fa(value)}ms`, cls: 'slow' }
  return { text: `${fa(value)}ms`, cls: '' }
}

function renderNodes(state) {
  const list = $('node-list')
  const total = state.nodes.length
  $('node-count').textContent = fa(total)
  $('latency-note').textContent = state.latency.total
    ? `${fa(state.latency.ok)} از ${fa(state.latency.total)} گره پاسخ داد` + (state.latency.at ? ` — آخرین سنجش: ${new Date(state.latency.at).toLocaleTimeString('fa-IR')}` : '')
    : 'برای دیدن تأخیر، «سنجش تأخیر» را بزنید.'
  list.innerHTML = ''
  const query = search.trim().toLowerCase()
  const nodes = query ? state.nodes.filter((n) => `${n.label} ${n.rawName} ${n.server}`.toLowerCase().includes(query)) : state.nodes
  if (!nodes.length) {
    list.innerHTML = '<p class="hint">گره‌ای نیست. پنل اضافه کنید یا اشتراک را به‌روز کنید.</p>'
    return
  }
  for (const node of nodes) {
    const badge = latencyBadge(node.latency)
    const li = document.createElement('li')
    li.className = `node${node.id === state.selectedId ? ' sel' : ''}`
    li.title = node.rawName || node.label
    li.innerHTML = `
      <span class="radio"></span>
      <span class="name">
        <b></b>
        <small></small>
      </span>
      <span class="badge">${node.protocol} · ${node.network}</span>
      <span class="badge ${badge.cls}">${badge.text}</span>`
    li.querySelector('b').textContent = node.label
    li.querySelector('small').textContent = `${node.server}:${node.port}`
    li.onclick = () => selectNode(node.id)
    list.appendChild(li)
  }
}

async function selectNode(id) {
  try {
    await api('/api/select', { nodeId: id })
    refresh()
  } catch (error) {
    flash($('latency-note'), error.message)
  }
}

const LOG_ICONS = { ok: ['✓', '▶', '⇉', '⌁', '◇', '↻'], bad: ['✗', '■', '−'] }
function renderLog(state) {
  const list = $('log-list')
  list.innerHTML = ''
  for (const item of state.logs.slice().reverse()) {
    const li = document.createElement('li')
    const cls = LOG_ICONS.bad.some((mark) => item.text.startsWith(mark)) ? 'bad' : LOG_ICONS.ok.some((mark) => item.text.startsWith(mark)) ? 'ok' : ''
    if (cls) li.className = cls
    const time = document.createElement('time')
    time.textContent = new Date(item.t).toLocaleTimeString('fa-IR')
    li.appendChild(time)
    li.appendChild(document.createTextNode(item.text))
    list.appendChild(li)
  }
}

function flash(target, message) {
  if (!target) return
  target.textContent = message
  target.hidden = false
  setTimeout(() => (target.hidden = true), 6000)
}

async function refresh() {
  try {
    render(await api('/api/state'))
  } catch (error) {
    if (String(error.message).includes('ورود')) return showGate()
  }
}

function showGate() {
  $('gate').hidden = false
  $('shell').hidden = true
  if (stream) {
    stream.close()
    stream = null
  }
}

/* ───────────── رویدادها ───────────── */
$('login-form').onsubmit = async (event) => {
  event.preventDefault()
  const button = event.target.querySelector('button')
  button.disabled = true
  try {
    await api('/api/login', { password: $('password').value })
    $('gate').hidden = true
    $('shell').hidden = false
    openStream()
    refresh()
  } catch (error) {
    flash($('login-error'), error.message)
  } finally {
    button.disabled = false
  }
}

$('panel-form').onsubmit = async (event) => {
  event.preventDefault()
  const form = new FormData(event.target)
  const button = event.target.querySelector('button')
  button.disabled = true
  try {
    await api('/api/panel/add', Object.fromEntries(form.entries()))
    event.target.reset()
    refresh()
  } catch (error) {
    flash($('panel-error'), error.message)
  } finally {
    button.disabled = false
  }
}

$('link-form').onsubmit = async (event) => {
  event.preventDefault()
  const links = $('links').value
  const button = event.target.querySelector('button')
  button.disabled = true
  try {
    await api('/api/links/add', { links })
    $('links').value = ''
    refresh()
  } catch (error) {
    flash($('panel-error'), error.message)
  } finally {
    button.disabled = false
  }
}

$('links-clear').onclick = async () => {
  try {
    await api('/api/links/clear', {})
    refresh()
  } catch (error) {
    flash($('panel-error'), error.message)
  }
}

$('connect-btn').onclick = async () => {
  if (!lastState) return
  busy = true
  render(lastState)
  try {
    if (lastState.connected) await api('/api/disconnect', {})
    else await api('/api/connect', { nodeId: lastState.selectedId })
  } catch (error) {
    flash($('latency-note'), error.message)
  } finally {
    busy = false
    refresh()
  }
}

$('selftest-btn').onclick = async () => {
  const button = $('selftest-btn')
  const note = $('selftest-note')
  button.disabled = true
  note.textContent = 'در حال ارسال درخواست از دل تونل…'
  try {
    const out = await api('/api/selftest', { nodeId: lastState && lastState.selectedId ? lastState.selectedId : null })
    if (out.ok) {
      note.innerHTML = ''
      note.textContent = `${out.statusLine} · ${bytes(out.bytes)} · ${fa(out.ms)}ms`
      note.style.color = 'var(--accent)'
    } else {
      note.textContent = `بی‌نتیجه: ${out.error || 'پاسخی نرسید'}`
      note.style.color = 'var(--bad)'
    }
  } catch (error) {
    note.textContent = error.message
    note.style.color = 'var(--bad)'
  } finally {
    button.disabled = false
    refresh()
  }
}

$('probe-btn').onclick = async () => {
  const button = $('probe-btn')
  button.disabled = true
  button.textContent = 'در حال سنجش…'
  try {
    await api('/api/nodes/probe', {})
  } catch (error) {
    flash($('latency-note'), error.message)
  } finally {
    button.disabled = false
    button.textContent = 'سنجش تأخیر'
    refresh()
  }
}

$('node-search').oninput = (event) => {
  search = event.target.value
  if (lastState) renderNodes(lastState)
}

$('autoswitch').onchange = async (event) => {
  try {
    await api('/api/autoswitch', { value: event.target.checked })
  } finally {
    refresh()
  }
}

$('copy-proxy').onclick = async () => {
  if (!lastState || !lastState.connected) return flash($('latency-note'), 'اول وصل شوید.')
  const socks = `127.0.0.1:${lastState.running.socksPort}`
  const http = `127.0.0.1:${lastState.running.httpPort}`
  const text = `export all_proxy=socks5h://${socks} http_proxy=http://${http} https_proxy=http://${http}`
  try {
    await navigator.clipboard.writeText(text)
    flash($('latency-note'), 'دستور محیطی کپی شد — در ترمینال بچسبانید.')
  } catch {
    flash($('latency-note'), text)
  }
}

/* شروع: اگر از قبل لاگین‌شده هستیم مستقیم وارد شو */
api('/api/ping')
  .then((info) => {
    if (info.authorized) {
      $('gate').hidden = true
      $('shell').hidden = false
      openStream()
      refresh()
    }
  })
  .catch(showGate)
