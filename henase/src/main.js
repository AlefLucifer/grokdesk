import './style.css';

const $ = (id) => document.getElementById(id);
const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const song = $('song');
const soundButton = $('sound');
const gate = $('gate');
let scene = null; // Stays null when WebGL is unavailable; the page works without it.

function setStep(step) {
  document.body.dataset.step = step;
  scene?.setStep(step);
}

/* ---------- Music ---------- */

function showSoundState() {
  soundButton.classList.toggle('muted', song.muted);
  soundButton.setAttribute('aria-label', song.muted ? 'پخش آهنگ' : 'قطع کردن آهنگ');
}

soundButton.addEventListener('click', () => {
  song.muted = !song.muted;
  if (!song.muted) song.play().catch(() => {});
  showSoundState();
});

document.addEventListener('visibilitychange', () => {
  if (document.hidden) song.pause();
  else if (gate.hidden) song.play().catch(() => {});
});

async function openPage() {
  song.volume = 0.85;
  soundButton.hidden = false;
  try {
    await song.play();
  } catch (error) {
    // Blocked by the browser: ask for the one tap it needs.
    if (error.name === 'NotAllowedError') {
      soundButton.hidden = true;
      gate.hidden = false;
      setStep('gate');
    }
  }
}

gate.addEventListener('click', () => {
  song.play().catch(() => {});
  gate.hidden = true;
  soundButton.hidden = false;
  setStep('ask');
  $('yes').focus({ preventScroll: true });
});

/* ---------- Question ---------- */

const answers = document.querySelector('.answers');
const no = $('no');
let refusals = 0;

no.addEventListener('click', async () => {
  if (refusals >= 3) return;
  refusals += 1;
  answers.dataset.no = refusals;
  scene?.refuse(refusals);
  if (refusals < 3) return;
  no.classList.add('leaving');
  $('yes').focus({ preventScroll: true });
  await wait(450);
  no.remove();
});

$('yes').addEventListener(
  'click',
  async () => {
    const ask = $('ask');
    ask.classList.add('leaving');
    scene?.celebrate();
    await wait(430);
    ask.remove();
    $('reply').hidden = false;
    setStep('letter');
    $('waiting').focus({ preventScroll: true });
  },
  { once: true },
);

/* ---------- Letter ---------- */

const ERRORS = {
  empty: 'اول یه چیزی برام بنویس.',
  too_long: 'نامه‌ت خیلی طولانیه، یکم کوتاهش کن.',
  rate: 'یک دقیقه صبر کن و دوباره بزن.',
  other: 'نامه ارسال نشد. اینترنتت رو چک کن و دوباره بزن.',
};

const form = $('form');
form.noValidate = true;

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  const letter = $('letter').value.trim();
  const error = $('error');
  const send = $('send');
  error.textContent = '';

  if (!letter) {
    error.textContent = ERRORS.empty;
    $('letter').focus();
    return;
  }

  send.disabled = true;
  send.textContent = 'داره می‌ره...';
  try {
    const response = await fetch('/api/letter', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ letter }),
    });
    const result = await response.json();
    if (!result.ok) throw new Error(result.error);
  } catch (failure) {
    error.textContent = ERRORS[failure.message] ?? ERRORS.other;
    send.disabled = false;
    send.textContent = 'ارسال';
    return;
  }

  document.activeElement?.blur();
  form.classList.add('flying');
  await wait(1050);
  form.remove();
  setStep('sent');
  scene?.celebrate();
  $('sent').textContent = 'نامه‌ت به دستم رسید';
  window.scrollTo({ top: 0 });
});

/* ---------- Start ---------- */

openPage();
import('./scene.js')
  .then(({ createScene }) => {
    scene = createScene($('scene'), song);
    scene.setStep(document.body.dataset.step);
    $('scene').classList.add('ready');
  })
  .catch((error) => console.warn('3D scene unavailable:', error.message));
