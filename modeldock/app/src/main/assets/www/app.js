(() => {
  'use strict';

  const CATEGORY_META = {
    chat: { label: 'گفت‌وگو', icon: '✳', task: 'text-generation', accent: 'chat' },
    image: { label: 'تصویر', icon: '▧', task: 'text-to-image', accent: 'image' },
    video: { label: 'ویدیو', icon: '▷', task: 'text-to-video', accent: 'video' },
    research: { label: 'پژوهش', icon: '⌕', task: 'sentence-similarity', accent: 'research' }
  };

  // Small, public starting set for offline/low-connectivity use. Values are guidance,
  // not benchmark results; live model cards and file sizes come from Hugging Face.
  const FALLBACK_MODELS = [
    {
      id: 'bartowski/Qwen2.5-1.5B-Instruct-GGUF', category: 'chat', name: 'Qwen 2.5 · 1.5B Instruct',
      author: 'bartowski', params: '1.5B', sizeGB: 1.0, recommendedRamGB: 4, license: 'Apache-2.0',
      downloads: 0, likes: 0, formatHint: 'GGUF · Q4_K_M', weight: 'light',
      summary: 'مدل چندزبانهٔ جمع‌وجور برای گفت‌وگو، نوشتن و کارهای روزمره؛ فایل GGUF را در جزئیات انتخاب کن.',
      fromApi: false, gated: false
    },
    {
      id: 'bartowski/SmolLM2-1.7B-Instruct-GGUF', category: 'chat', name: 'SmolLM2 · 1.7B Instruct',
      author: 'bartowski', params: '1.7B', sizeGB: 1.1, recommendedRamGB: 4, license: 'Apache-2.0',
      downloads: 0, likes: 0, formatHint: 'GGUF · چند نسخهٔ quant', weight: 'light',
      summary: 'دستیار کوچک و سریع برای مکالمه و خلاصه‌سازی سبک؛ برای پاسخ دقیق، خروجی مدل را خودت ارزیابی کن.',
      fromApi: false, gated: false
    },
    {
      id: 'bartowski/Llama-3.2-1B-Instruct-GGUF', category: 'chat', name: 'Llama 3.2 · 1B Instruct',
      author: 'bartowski', params: '1B', sizeGB: 0.8, recommendedRamGB: 3, license: 'Llama 3.2 Community',
      downloads: 0, likes: 0, formatHint: 'GGUF · Q4_K_M', weight: 'light',
      summary: 'مدل کم‌حجم برای چت پایه و پرسش‌وپاسخ؛ محدودیت‌های مجوز Meta را پیش از استفاده بخوان.',
      fromApi: false, gated: false
    },
    {
      id: 'stable-diffusion-v1-5/stable-diffusion-v1-5', category: 'image', name: 'Stable Diffusion · 1.5',
      author: 'stable-diffusion-v1-5', params: 'SD 1.5', sizeGB: 4.0, recommendedRamGB: 8, license: 'CreativeML OpenRAIL-M',
      downloads: 0, likes: 0, formatHint: 'Safetensors · diffusion', weight: 'heavy',
      summary: 'تولید تصویر از متن؛ اجرای محلی نیازمند اپ diffusion سازگار، حافظهٔ کافی و معمولاً شتاب‌دهندهٔ گرافیکی است.',
      fromApi: false, gated: false
    },
    {
      id: 'black-forest-labs/FLUX.1-schnell', category: 'image', name: 'FLUX.1 · schnell',
      author: 'black-forest-labs', params: '12B', sizeGB: 23.8, recommendedRamGB: 16, license: 'Apache-2.0',
      downloads: 0, likes: 0, formatHint: 'Safetensors · سنگین', weight: 'heavy',
      summary: 'تولید تصویر با کیفیت بالا؛ نسخهٔ اصلی بسیار بزرگ است و برای بیشتر گوشی‌ها گزینهٔ اجرای محلی مناسبی نیست.',
      fromApi: false, gated: false
    },
    {
      id: 'segmind/SSD-1B', category: 'image', name: 'Segmind SSD · 1B',
      author: 'segmind', params: '1B', sizeGB: 2.5, recommendedRamGB: 8, license: 'OpenRAIL++',
      downloads: 0, likes: 0, formatHint: 'Safetensors · diffusion', weight: 'medium',
      summary: 'مدل diffusion سبک‌تر از SDXL برای تولید تصویر؛ به معنی اجرای روان روی هر گوشی نیست.',
      fromApi: false, gated: false
    },
    {
      id: 'Wan-AI/Wan2.1-T2V-1.3B', category: 'video', name: 'Wan 2.1 · T2V 1.3B',
      author: 'Wan-AI', params: '1.3B', sizeGB: 8.2, recommendedRamGB: 16, license: 'Apache-2.0',
      downloads: 0, likes: 0, formatHint: 'Diffusers · چندفایلی', weight: 'heavy',
      summary: 'تولید ویدیو از متن؛ وزن‌ها چندفایلی و برای اجرای محلی روی بیشتر گوشی‌ها بسیار سنگین‌اند.',
      fromApi: false, gated: false
    },
    {
      id: 'Lightricks/LTX-Video', category: 'video', name: 'LTX-Video',
      author: 'Lightricks', params: '13B', sizeGB: 20, recommendedRamGB: 24, license: 'بررسی در صفحهٔ مدل',
      downloads: 0, likes: 0, formatHint: 'Diffusers · چندفایلی', weight: 'heavy',
      summary: 'مدل متن/تصویر به ویدیو؛ اجرای کامل ویدیو روی گوشی‌های معمولی واقع‌بینانه نیست.',
      fromApi: false, gated: false
    },
    {
      id: 'intfloat/multilingual-e5-small', category: 'research', name: 'Multilingual E5 · small',
      author: 'intfloat', params: '118M', sizeGB: 0.45, recommendedRamGB: 2, license: 'MIT',
      downloads: 0, likes: 0, formatHint: 'Safetensors / ONNX', weight: 'light',
      summary: 'بردارسازی چندزبانه برای جست‌وجوی معنایی و بازیابی متن؛ خروجی آن embedding است، نه پاسخ چت.',
      fromApi: false, gated: false
    },
    {
      id: 'sentence-transformers/all-MiniLM-L6-v2', category: 'research', name: 'all-MiniLM-L6-v2',
      author: 'sentence-transformers', params: '22M', sizeGB: 0.09, recommendedRamGB: 1, license: 'Apache-2.0',
      downloads: 0, likes: 0, formatHint: 'Safetensors / ONNX', weight: 'light',
      summary: 'مدل embedding بسیار کوچک برای شباهت جمله‌ها و جست‌وجوی معنایی؛ انگلیسی‌محور است.',
      fromApi: false, gated: false
    },
    {
      id: 'BAAI/bge-m3', category: 'research', name: 'BGE-M3',
      author: 'BAAI', params: '568M', sizeGB: 2.2, recommendedRamGB: 4, license: 'MIT',
      downloads: 0, likes: 0, formatHint: 'Safetensors · multilingual', weight: 'medium',
      summary: 'بازیابی چندزبانه و embedding برای RAG؛ دانلود یک shard به‌تنهایی ممکن است مدل کامل نباشد.',
      fromApi: false, gated: false
    }
  ];

  const STORAGE_KEYS = {
    favorites: 'modeldock.favorites.v1',
    catalog: 'modeldock.catalog.v1'
  };
  const HF_API = 'https://huggingface.co/api/models';
  const state = {
    page: 'home',
    filter: 'all',
    query: '',
    sortBySize: false,
    models: FALLBACK_MODELS.slice(),
    device: null,
    downloads: [],
    favorites: new Set(),
    live: false,
    loading: false,
    pendingRefresh: false,
    modalModel: null,
    modalFiles: [],
    allowMobileData: false,
    toastTimer: 0,
    searchTimer: 0,
    apiRequestId: 0,
    localRuntime: { supported: false, loaded: false, downloadId: 0, fileName: '' },
    selectedModelId: '',
    isLoadingModel: false,
    isGenerating: false
  };

  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => Array.from(root.querySelectorAll(selector));
  const toFa = new Intl.NumberFormat('fa-IR');
  const number = new Intl.NumberFormat('en-US', { notation: 'compact', maximumFractionDigits: 1 });

  window.__modelDockApiCallbacks = window.__modelDockApiCallbacks || {};
  window.__modelDockNativeResult = (requestId, payload) => {
    const callback = window.__modelDockApiCallbacks[requestId];
    if (callback) callback(payload);
  };

  function escapeHtml(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, (char) => ({
      '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    })[char]);
  }

  function safeId(value) {
    return String(value || '').replace(/[^a-zA-Z0-9._-]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 56) || 'model';
  }

  function getBridge() {
    return window.ModelDockAndroid && typeof window.ModelDockAndroid.getDeviceInfo === 'function'
      ? window.ModelDockAndroid : null;
  }

  function showToast(message) {
    const toast = $('#toast');
    if (!toast) return;
    toast.textContent = message;
    toast.classList.add('is-visible');
    window.clearTimeout(state.toastTimer);
    state.toastTimer = window.setTimeout(() => toast.classList.remove('is-visible'), 3100);
  }

  function formatBytes(bytes) {
    const value = Number(bytes);
    if (!Number.isFinite(value) || value < 0) return 'نامشخص';
    if (value < 1024 * 1024) return `${Math.max(1, Math.round(value / 1024))} KB`;
    if (value < 1024 * 1024 * 1024) return `${(value / 1024 / 1024).toFixed(value < 10 * 1024 * 1024 ? 1 : 0)} MB`;
    return `${(value / 1024 / 1024 / 1024).toFixed(1)} GB`;
  }

  function toGB(bytes) {
    const value = Number(bytes);
    return Number.isFinite(value) && value > 0 ? value / 1024 / 1024 / 1024 : null;
  }

  function getModelFit(model) {
    const totalRam = state.device && Number(state.device.totalRamGB);
    const availableRam = state.device && Number(state.device.availableRamGB);
    const freeStorage = state.device && Number(state.device.freeStorageGB);
    const required = Number(model.recommendedRamGB || (model.sizeGB ? Math.max(1, model.sizeGB * 1.7) : 0));
    const fileSize = Number(model.sizeGB) || 0;
    if (freeStorage > 0 && fileSize > 0 && fileSize + .125 > freeStorage) {
      return { key: 'fit-bad', label: 'فضای آزاد ناکافی', short: 'فضا کم' };
    }
    if (model.weight === 'heavy' || (fileSize && fileSize >= 6)) {
      return { key: 'fit-bad', label: 'سنگین برای گوشی', short: 'سنگین' };
    }
    if (!totalRam || !required) {
      return { key: model.weight === 'light' ? 'fit-good' : 'fit-warn', label: model.weight === 'light' ? 'سبک‌تر' : 'سازگاری نامشخص', short: model.weight === 'light' ? 'سبک‌تر' : 'نامشخص' };
    }
    if (required > totalRam * .9) return { key: 'fit-bad', label: 'RAM کل احتمالاً ناکافی است', short: 'RAM کم' };
    if (availableRam > 0 && required > availableRam * 1.2) {
      return { key: 'fit-bad', label: 'RAM آزاد فعلی کم است', short: 'RAM آزاد کم' };
    }
    if (availableRam > 0 && required <= availableRam * .65 && model.weight !== 'medium') {
      return { key: 'fit-good', label: 'سبک‌تر با RAM آزاد فعلی', short: 'سبک‌تر' };
    }
    if (required <= totalRam * .75) return { key: 'fit-warn', label: 'ممکن است مرزی باشد', short: 'مرزی' };
    return { key: 'fit-bad', label: 'احتمالاً سنگین', short: 'سنگین' };
  }

  function avatarClass(category) {
    return `avatar-${category || 'chat'}`;
  }

  function renderModelCard(model) {
    const cat = CATEGORY_META[model.category] || CATEGORY_META.chat;
    const fit = getModelFit(model);
    const sizeLabel = model.sizeGB ? `≈ ${model.sizeGB < 1 ? Math.round(model.sizeGB * 1024) + ' MB' : model.sizeGB.toFixed(model.sizeGB < 10 ? 1 : 0) + ' GB'}` : 'حجم متغیر';
    const gated = Boolean(model.gated && model.gated !== 'false');
    const description = model.summary || `مدل ${cat.label} از مخزن عمومی؛ فرمت و فایل‌های قابل دریافت را در جزئیات بررسی کن.`;
    return `<article class="model-card" style="--model-glow:${cat.accent === 'chat' ? 'rgba(151,127,255,.24)' : cat.accent === 'image' ? 'rgba(255,128,186,.2)' : cat.accent === 'video' ? 'rgba(105,170,255,.21)' : 'rgba(81,224,206,.19)'}">
      <button class="favorite-button ${state.favorites.has(model.id) ? 'is-favorite' : ''}" data-action="favorite" data-model="${escapeHtml(model.id)}" type="button" aria-label="${state.favorites.has(model.id) ? 'حذف از علاقه‌مندی‌ها' : 'افزودن به علاقه‌مندی‌ها'}">${state.favorites.has(model.id) ? '♥' : '♡'}</button>
      <div class="model-card-head"><span class="model-avatar ${avatarClass(model.category)}">${cat.icon}</span><span class="model-tag">${escapeHtml(model.formatHint || cat.label)}</span></div>
      <h3>${escapeHtml(model.name || model.id)}</h3>
      <div class="model-author">${escapeHtml(model.id)}</div>
      <p class="model-description">${escapeHtml(description)}</p>
      <div class="model-meta"><span class="meta-pill">${escapeHtml(model.params || 'پارامتر نامشخص')}</span><span class="meta-pill">${escapeHtml(sizeLabel)}</span><span class="meta-pill ${fit.key}" title="${escapeHtml(fit.label)}">${escapeHtml(fit.short)}</span>${gated ? '<span class="meta-pill fit-warn">نیازمند دسترسی</span>' : ''}</div>
      <div class="model-card-footer"><span class="model-popularity">${Number(model.downloads) ? number.format(Number(model.downloads)) : '—'}</span><button class="model-detail-button" data-action="details" data-model="${escapeHtml(model.id)}" type="button">جزئیات و فایل‌ها <span>←</span></button></div>
    </article>`;
  }

  function renderFeatured() {
    const items = FALLBACK_MODELS.filter((model) => model.category === 'chat').slice(0, 3);
    $('#featuredModels').innerHTML = items.map(renderModelCard).join('');
  }

  function renderCatalog() {
    const query = state.query.trim().toLocaleLowerCase();
    let filtered = state.models.filter((model) => state.filter === 'all' || model.category === state.filter);
    if (query) {
      filtered = filtered.filter((model) => `${model.id} ${model.name || ''} ${model.summary || ''} ${model.license || ''}`.toLocaleLowerCase().includes(query));
    }
    filtered.sort((a, b) => state.sortBySize
      ? (Number(a.sizeGB) || 999) - (Number(b.sizeGB) || 999)
      : (Number(b.downloads) || 0) - (Number(a.downloads) || 0));
    $('#modelList').innerHTML = filtered.map(renderModelCard).join('');
    $('#emptyState').hidden = filtered.length !== 0;
    $('#loadMoreButton').textContent = state.loading ? 'در حال تازه‌سازی…' : 'تازه‌سازی کاتالوگ  ↻';
    $('#loadMoreButton').disabled = state.loading;
    const count = filtered.length;
    $('#catalogStatusText').textContent = `${toFa.format(count)} مدل${state.filter === 'all' ? ' در چهار دسته' : ` در دستهٔ ${(CATEGORY_META[state.filter] && CATEGORY_META[state.filter].label) || ''}`}`;
  }

  function renderSourceStatus(mode, message) {
    const node = $('#sourceStatus');
    if (!node) return;
    node.classList.toggle('is-stale', mode !== 'live');
    node.innerHTML = `<i></i> ${escapeHtml(message)}`;
  }

  function updateDeviceSummary() {
    const chip = $('#deviceChipText');
    const dot = $('.device-chip .status-dot');
    const online = navigator.onLine;
    if (dot) dot.classList.toggle('is-offline', !online);
    if (state.device && state.device.totalRamGB) {
      const ram = Number(state.device.totalRamGB).toFixed(0);
      chip.textContent = `${state.device.deviceName || 'گوشی'} · ${toFa.format(Number(ram))} GB RAM`;
    } else if (!online) {
      chip.textContent = 'حالت آفلاین';
    } else {
      chip.textContent = 'دستگاه آماده است';
    }
  }

  function readDeviceInfo() {
    const bridge = getBridge();
    if (bridge) {
      try {
        const raw = bridge.getDeviceInfo();
        const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw;
        if (parsed && typeof parsed === 'object') state.device = parsed;
      } catch (_) { /* native bridge is optional for the web preview */ }
    }
    if (!state.device && navigator.deviceMemory) {
      state.device = { totalRamGB: Number(navigator.deviceMemory), deviceName: 'این دستگاه', isEstimate: true };
    }
    updateDeviceSummary();
  }

  function loadCachedCatalog() {
    try {
      const saved = localStorage.getItem(STORAGE_KEYS.catalog);
      if (!saved) return;
      const parsed = JSON.parse(saved);
      if (Array.isArray(parsed) && parsed.length) {
        const map = new Map(FALLBACK_MODELS.map((model) => [model.id, model]));
        parsed.forEach((model) => { if (model && model.id && CATEGORY_META[model.category]) map.set(model.id, model); });
        state.models = Array.from(map.values());
      }
    } catch (_) { /* storage may be disabled */ }
  }

  function loadFavorites() {
    try {
      const parsed = JSON.parse(localStorage.getItem(STORAGE_KEYS.favorites) || '[]');
      state.favorites = new Set(Array.isArray(parsed) ? parsed : []);
    } catch (_) { state.favorites = new Set(); }
  }

  function saveFavorites() {
    try { localStorage.setItem(STORAGE_KEYS.favorites, JSON.stringify(Array.from(state.favorites))); } catch (_) { /* ignore quota/private mode */ }
  }

  function nextRequestId() {
    state.apiRequestId = state.apiRequestId >= 999999 ? 1 : state.apiRequestId + 1;
    return state.apiRequestId;
  }

  function fetchJson(url, timeoutMs = 9000) {
    const bridge = getBridge();
    if (bridge && typeof bridge.fetchHuggingFaceJson === 'function') {
      return new Promise((resolve, reject) => {
        const requestId = nextRequestId();
        let settled = false;
        const cleanup = () => {
          settled = true;
          window.clearTimeout(timer);
          delete window.__modelDockApiCallbacks[requestId];
        };
        const timer = window.setTimeout(() => {
          cleanup();
          reject(new Error('درخواست از Hugging Face زمان‌بر شد'));
        }, timeoutMs);
        window.__modelDockApiCallbacks[requestId] = (payload) => {
          if (settled) return;
          cleanup();
          try {
            const envelope = JSON.parse(payload);
            if (envelope && envelope.ok) resolve(envelope.data);
            else reject(new Error(envelope && envelope.error || 'پاسخ Hugging Face ناموفق بود'));
          } catch (_) { reject(new Error('پاسخ Hugging Face نامعتبر بود')); }
        };
        try { bridge.fetchHuggingFaceJson(url, requestId); }
        catch (error) { cleanup(); reject(error); }
      });
    }
    return (async () => {
      const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
      const timer = controller ? window.setTimeout(() => controller.abort(), timeoutMs) : 0;
      try {
        const response = await fetch(url, { method: 'GET', headers: { Accept: 'application/json' }, cache: 'no-store', signal: controller ? controller.signal : undefined });
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        return await response.json();
      } finally {
        if (timer) window.clearTimeout(timer);
      }
    })();
  }

  function normalizeApiModel(raw, category) {
    if (!raw || typeof raw.id !== 'string') return null;
    const tags = Array.isArray(raw.tags) ? raw.tags : [];
    const licenseTag = tags.find((tag) => typeof tag === 'string' && tag.toLowerCase().startsWith('license:'));
    const paramTag = tags.find((tag) => typeof tag === 'string' && /^\d+(?:\.\d+)?\s*[bm]$/i.test(tag));
    const idParts = raw.id.split('/');
    const leaf = idParts[idParts.length - 1].replace(/[-_]+/g, ' ');
    const likelyGguf = /gguf/i.test(raw.id) || tags.some((tag) => /gguf/i.test(tag));
    const isGated = Boolean(raw.gated && raw.gated !== 'false');
    return {
      id: raw.id,
      category,
      name: leaf,
      author: idParts.length > 1 ? idParts[0] : 'Hugging Face',
      params: paramTag || null,
      sizeGB: null,
      recommendedRamGB: category === 'chat' && likelyGguf ? 4 : null,
      license: licenseTag ? licenseTag.replace(/^license:/i, '') : (raw.cardData && raw.cardData.license) || 'بررسی در صفحهٔ مدل',
      downloads: Number(raw.downloads) || 0,
      likes: Number(raw.likes) || 0,
      formatHint: category === 'chat' ? (likelyGguf ? 'GGUF · نسخه‌ها در جزئیات' : 'فرمت در مخزن بررسی شود') : CATEGORY_META[category].label,
      weight: category === 'video' ? 'heavy' : (category === 'image' ? 'medium' : 'unknown'),
      summary: raw.cardData && raw.cardData.description ? String(raw.cardData.description).slice(0, 170) : `مدل ${CATEGORY_META[category].label} از مخزن عمومی؛ فرمت، مجوز و نیازمندی اجرا را در صفحهٔ سازنده بررسی کن.`,
      fromApi: true,
      gated: isGated,
      tags
    };
  }

  async function requestCategory(category, query, limit = 16, taskOverride = null) {
    const params = new URLSearchParams({
      pipeline_tag: taskOverride || CATEGORY_META[category].task,
      sort: 'downloads',
      direction: '-1',
      limit: String(limit)
    });
    if (query) params.set('search', query);
    else if (category === 'chat') params.set('search', 'GGUF');
    const response = await fetchJson(`${HF_API}?${params.toString()}`);
    if (!Array.isArray(response)) throw new Error('پاسخ کاتالوگ نامعتبر بود');
    return response.map((item) => normalizeApiModel(item, category)).filter(Boolean);
  }

  function cachedModelsFor(category) {
    if (!category) return [];
    return state.models.filter((model) => model.category === category && model.fromApi);
  }

  async function refreshCatalog() {
    if (state.loading) { state.pendingRefresh = true; return; }
    state.pendingRefresh = false;
    const query = state.query.trim();
    state.loading = true;
    renderCatalog();
    renderSourceStatus('stale', 'در حال ارتباط با Hugging Face');
    try {
      const categories = state.filter === 'all' ? Object.keys(CATEGORY_META) : [state.filter];
      let fetchedAny = false;
      const results = await Promise.all(categories.map(async (category) => {
        try {
          let models = await requestCategory(category, query, state.filter === 'all' ? 7 : 24);
          if (category === 'video' && !models.length && !query) {
            models = await requestCategory(category, null, 12, 'image-to-video');
          }
          if (models.length) fetchedAny = true;
          return models;
        } catch (_) {
          return cachedModelsFor(category);
        }
      }));
      const liveModels = results.reduce((all, items) => all.concat(items), []);
      const curated = FALLBACK_MODELS.filter((model) => categories.includes(model.category));
      const merged = new Map(curated.map((model) => [model.id, model]));
      liveModels.forEach((model) => {
        const base = merged.get(model.id);
        if (!base) { merged.set(model.id, model); return; }
        const combined = { ...base, ...model };
        if (!model.sizeGB) combined.sizeGB = base.sizeGB;
        if (!model.params) combined.params = base.params;
        if (!model.recommendedRamGB) combined.recommendedRamGB = base.recommendedRamGB;
        if (model.weight === 'unknown') combined.weight = base.weight;
        if (!model.license || model.license === 'بررسی در صفحهٔ مدل') combined.license = base.license;
        if (model.formatHint === 'فرمت در مخزن بررسی شود') combined.formatHint = base.formatHint;
        if (model.summary && model.summary.includes('از مخزن عمومی')) combined.summary = base.summary;
        merged.set(model.id, combined);
      });
      let models = Array.from(merged.values());
      if (query) {
        const lower = query.toLocaleLowerCase();
        models = models.filter((model) => `${model.id} ${model.name || ''} ${model.summary || ''}`.toLocaleLowerCase().includes(lower));
      }
      if (!models.length) throw new Error('مدلی با این جست‌وجو پیدا نشد');
      state.models = state.filter === 'all' ? models : [
        ...models.filter((model) => model.category === state.filter),
        ...FALLBACK_MODELS.filter((model) => model.category === state.filter && !models.some((candidate) => candidate.id === model.id))
      ];
      state.live = fetchedAny;
      try { localStorage.setItem(STORAGE_KEYS.catalog, JSON.stringify(state.models.slice(0, 120))); } catch (_) { /* storage is optional */ }
      renderSourceStatus(state.live ? 'live' : 'stale', state.live ? 'به‌روز از Hugging Face' : 'فهرست پایه / ذخیره‌شده');
      if (query && !state.models.some((model) => `${model.id} ${model.name || ''} ${model.summary || ''}`.toLocaleLowerCase().includes(query.toLocaleLowerCase()))) {
        showToast('برای این عبارت نتیجه‌ای در فهرست پایه نیست؛ اتصال اینترنت و املای جست‌وجو را بررسی کن.');
      }
    } catch (error) {
      state.live = false;
      const message = String(error && error.message || 'اتصال در دسترس نیست');
      renderSourceStatus('stale', navigator.onLine ? 'فهرست پایه / ذخیره‌شده' : 'آفلاین · فهرست پایه');
      if (query && message.includes('پیدا نشد')) showToast(message);
      else if (state.page === 'discover') showToast('کاتالوگ آنلاین در دسترس نیست؛ فهرست پایه را می‌بینی.');
    } finally {
      state.loading = false;
      renderCatalog();
      if (state.pendingRefresh) {
        state.pendingRefresh = false;
        refreshCatalog();
      }
    }
  }

  function setFilter(filter, shouldRefresh = true) {
    if (filter !== 'all' && !CATEGORY_META[filter]) return;
    state.filter = filter;
    $$('.filter-pill').forEach((pill) => pill.classList.toggle('is-selected', pill.dataset.filter === filter));
    renderCatalog();
    if (shouldRefresh) refreshCatalog();
  }

  function setPage(page, autoRefresh = true) {
    if (!['home', 'discover', 'studio', 'downloads', 'guide'].includes(page)) return;
    state.page = page;
    $$('.page').forEach((node) => {
      const active = node.dataset.page === page;
      node.classList.toggle('is-active', active);
      node.hidden = !active;
    });
    $$('.nav-item').forEach((button) => button.classList.toggle('is-active', button.dataset.page === page));
    if (page === 'discover') {
      readDeviceInfo();
      renderCatalog();
      if (autoRefresh && !state.live && !state.loading) refreshCatalog();
    }
    if (page === 'downloads' || page === 'studio') {
      readDeviceInfo();
      refreshDownloads();
      refreshLocalRuntimeState();
      if (page === 'studio') renderStudio();
    }
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function parseFileList(apiResult, model) {
    const siblings = Array.isArray(apiResult && apiResult.siblings) ? apiResult.siblings : [];
    const allowed = siblings.map((item) => {
      const size = Number(item.size || (item.lfs && item.lfs.size) || 0) || null;
      return { path: item.rfilename || item.path || '', size, lfs: item.lfs || null };
    }).filter((file) => file.path);
    let files;
    if (model.category === 'chat') {
      files = allowed.filter((file) => /\.gguf$/i.test(file.path));
      const rank = (file) => {
        const name = file.path.toUpperCase();
        if (/Q4_K_M/.test(name)) return 0;
        if (/Q4_K_S/.test(name)) return 1;
        if (/Q5_K_M/.test(name)) return 2;
        if (/Q3_K_M/.test(name)) return 3;
        if (/Q4_0/.test(name)) return 4;
        if (/Q8_0/.test(name)) return 5;
        if (/Q2_K/.test(name)) return 6;
        return 20;
      };
      files.sort((a, b) => rank(a) - rank(b) || (a.size || Infinity) - (b.size || Infinity));
    } else {
      files = allowed.filter((file) => /\.(safetensors|onnx|gguf|bin|pt|pth)$/i.test(file.path) && !/(optimizer|training|checkpoint.*\.pt)/i.test(file.path));
      files.sort((a, b) => (b.size || 0) - (a.size || 0));
    }
    return files.slice(0, 12);
  }

  async function fetchModelFiles(model) {
    const escapedId = model.id.split('/').map(encodeURIComponent).join('/');
    const params = new URLSearchParams({ blobs: 'true' });
    const result = await fetchJson(`${HF_API}/${escapedId}?${params.toString()}`, 12000);
    return parseFileList(result, model);
  }

  function modelFileSizeLabel(file) {
    return file.size ? formatBytes(file.size) : 'اندازهٔ نامشخص';
  }

  function renderFileRows(model, files, loading, failed) {
    if (loading) return '<div class="modal-loading"><span class="spinner"></span>در حال خواندن فایل‌های مخزن…</div>';
    if (failed) return '<div class="modal-callout"><span>ⓘ</span><span>فهرست فایل‌ها از API خوانده نشد. از صفحهٔ اصلی مخزن، فرمت و مجوز را بررسی کن؛ لینک‌ها همچنان به منبع سازنده می‌رسند.</span></div>';
    if (!files.length) {
      return `<div class="modal-callout"><span>ⓘ</span><span>${model.category === 'chat' ? 'در این مخزن فایل GGUF پیدا نشد؛ وزن‌های اصلی این مدل ممکن است بدون موتور تبدیل‌شده قابل استفاده نباشند.' : 'فایل وزنِ قابل دانلود از فهرست پیدا نشد. مخزن ممکن است gated باشد یا چند فایل/شرط دسترسی داشته باشد.'}</span></div>`;
    }
    const gated = Boolean(model.gated && model.gated !== 'false');
    return files.map((file, index) => {
      const fileName = file.path.split('/').pop();
      const isShard = /-\d{5}-of-\d{5}|model-\d+-of-\d+/i.test(fileName);
      const note = isShard ? 'این فایل shard است؛ برای اجرای مدل ممکن است همهٔ بخش‌ها لازم باشند.' : (model.category === 'chat' ? 'فایل مستقل GGUF · انتخاب Q4 برای تعادل حجم/کیفیت' : 'فایل وزن؛ شاید برای اجرای کامل به فایل‌های دیگر هم نیاز باشد.');
      return `<div class="file-row"><div class="file-main"><div class="file-name" title="${escapeHtml(file.path)}">${escapeHtml(file.path)}</div><div class="file-meta">${index === 0 && model.category === 'chat' ? 'پیشنهاد شروع · ' : ''}${escapeHtml(note)}</div></div><span class="file-size">${escapeHtml(modelFileSizeLabel(file))}</span><button class="file-download ${gated ? 'is-gated' : ''}" type="button" data-action="${gated ? 'gated' : 'download-file'}" data-model="${escapeHtml(model.id)}" data-path="${escapeHtml(file.path)}" data-size="${Number(file.size) || 0}">${gated ? 'دسترسی' : 'دانلود'} ↓</button></div>`;
    }).join('');
  }

  function renderModal(model, options = {}) {
    const category = CATEGORY_META[model.category] || CATEGORY_META.chat;
    const fit = getModelFit(model);
    const gated = Boolean(model.gated && model.gated !== 'false');
    const popular = Number(model.downloads) ? number.format(Number(model.downloads)) : '—';
    const fileSize = model.sizeGB ? `≈ ${model.sizeGB.toFixed(model.sizeGB < 10 ? 1 : 0)} GB` : 'از فایل‌ها بررسی کن';
    const license = model.license || 'در صفحهٔ منبع بررسی شود';
    $('#modalContent').innerHTML = `<div class="modal-model-top"><span class="model-avatar ${avatarClass(model.category)}">${category.icon}</span><div class="modal-model-heading"><h2 id="modalTitle">${escapeHtml(model.name || model.id)}</h2><p>${escapeHtml(model.id)}</p></div></div>
      <div class="modal-badges"><span class="meta-pill">${escapeHtml(category.label)}</span><span class="meta-pill ${fit.key}">${escapeHtml(fit.label)}</span>${gated ? '<span class="meta-pill fit-warn">مخزن gated</span>' : ''}<span class="meta-pill">${escapeHtml(model.params || 'پارامتر: نامشخص')}</span></div>
      <p class="modal-description">${escapeHtml(model.summary || 'توضیحات کوتاه در صفحهٔ اصلی مخزن سازنده آمده است.')}</p>
      <div class="modal-stats"><div class="modal-stat"><small>حجم مرجع</small><b>${escapeHtml(fileSize)}</b></div><div class="modal-stat"><small>مجوز اعلام‌شده</small><b>${escapeHtml(license)}</b></div><div class="modal-stat"><small>دانلودهای HF</small><b>${escapeHtml(popular)}</b></div></div>
      <div class="modal-section-heading"><h3>فایل‌های مخزن</h3><span>${model.category === 'chat' ? 'برای گوشی معمولاً GGUF کم‌حجم‌تر را انتخاب کن' : 'مدل‌های چندفایلی را کامل بررسی کن'}</span></div>
      <div class="file-list" id="modalFileList">${renderFileRows(model, options.files || [], Boolean(options.loading), Boolean(options.failed))}</div>
      <div class="download-options"><span>اتصال سیم‌کارت</span><label class="toggle-control" for="mobileDataToggle"><input id="mobileDataToggle" type="checkbox" ${state.allowMobileData ? 'checked' : ''}><span class="toggle-switch"></span><span>${state.allowMobileData ? 'مجاز' : 'فقط Wi-Fi'}</span></label></div>
      <div class="modal-callout"><span>⚠</span><span>${gated ? 'این مخزن نیازمند مجوز/ورود ناشر است. مدل‌یار دسترسی را دور نمی‌زند؛ برای درخواست دسترسی صفحهٔ منبع را باز کن.' : 'حجم یا سازگاری به‌تنهایی تضمین اجرا نیست. فایل‌های چندبخشی، مدل‌های diffusion و ویدیو به موتور و حافظهٔ بیشتری نیاز دارند.'}</span></div>
      <div class="modal-source-row"><span class="model-popularity">${escapeHtml(model.formatHint || 'فرمت را بررسی کن')}</span><button class="modal-source-link" data-action="source" data-model="${escapeHtml(model.id)}" type="button">بازکردن صفحهٔ سازنده ↗</button></div>`;
    $('#mobileDataToggle').addEventListener('change', (event) => {
      state.allowMobileData = Boolean(event.target.checked);
      const label = event.target.closest('.toggle-control').querySelector('span:last-child');
      label.textContent = state.allowMobileData ? 'مجاز' : 'فقط Wi-Fi';
    });
  }

  async function openDetails(modelId) {
    const model = state.models.find((item) => item.id === modelId) || FALLBACK_MODELS.find((item) => item.id === modelId);
    if (!model) return;
    state.modalModel = model;
    state.modalFiles = [];
    $('#modalBackdrop').hidden = false;
    document.body.classList.add('modal-open');
    renderModal(model, { loading: true });
    try {
      const files = await fetchModelFiles(model);
      if (state.modalModel && state.modalModel.id === model.id) {
        state.modalFiles = files;
        renderModal(model, { files });
      }
    } catch (_) {
      if (state.modalModel && state.modalModel.id === model.id) renderModal(model, { failed: true });
    }
    $('#closeModal').focus();
  }

  function closeModal() {
    $('#modalBackdrop').hidden = true;
    state.modalModel = null;
    state.modalFiles = [];
    document.body.classList.remove('modal-open');
  }

  function openExternal(url) {
    const bridge = getBridge();
    if (bridge && typeof bridge.openExternal === 'function') {
      bridge.openExternal(url);
      return;
    }
    window.open(url, '_blank', 'noopener,noreferrer');
  }

  function modelUrl(model) {
    return `https://huggingface.co/${model.id.split('/').map(encodeURIComponent).join('/')}`;
  }

  function downloadFile(model, path, bytes) {
    if (!model || !path) return;
    readDeviceInfo();
    if (model.gated && model.gated !== 'false') {
      showToast('این مخزن نیازمند دسترسی ناشر است؛ صفحهٔ منبع را باز کن.');
      return;
    }
    const sizeGB = Number(bytes) / 1024 / 1024 / 1024;
    const friendlySize = bytes ? formatBytes(bytes) : 'نامشخص';
    const freeStorageGB = state.device ? Number(state.device.freeStorageGB) : 0;
    if (bytes && freeStorageGB > 0 && sizeGB + .125 > freeStorageGB) {
      showToast(`فایل و حاشیهٔ 128 MB از فضای آزاد فعلی (${freeStorageGB.toFixed(1)} GB) بیشتر است؛ ابتدا فضا خالی کن.`);
      return;
    }
    const tightSpace = bytes && freeStorageGB > 0 && sizeGB + .125 > freeStorageGB * .8;
    if (sizeGB > 1 || tightSpace) {
      const warnings = [`این فایل حدود ${friendlySize} است.`];
      if (tightSpace) warnings.push(`فضای آزاد تخمینی فقط ${freeStorageGB.toFixed(1)} GB است.`);
      warnings.push('فضای خالی و اتصال Wi-Fi را بررسی کن. دانلود را شروع می‌کنی؟');
      if (!window.confirm(warnings.join('\n'))) return;
    }
    if (!bytes && !window.confirm('حجم فایل از API در دسترس نیست و ممکن است بسیار بزرگ باشد. صفحهٔ مخزن را هم پیش از دریافت بررسی کن. ادامه می‌دهی؟')) return;
    const encodedPath = path.split('/').map(encodeURIComponent).join('/');
    const url = `https://huggingface.co/${model.id.split('/').map(encodeURIComponent).join('/')}/resolve/main/${encodedPath}?download=true`;
    const filename = `${safeId(model.id.split('/').pop())}--${safeId(path.split('/').pop())}`;
    const bridge = getBridge();
    if (bridge && typeof bridge.downloadModel === 'function') {
      try {
        const downloadId = Number(bridge.downloadModel(url, filename, model.id, state.allowMobileData, Number(bytes) || 0));
        if (downloadId > 0) {
          showToast(`دانلود ${friendlySize} به Download/ModelDock فرستاده شد.`);
          closeModal();
          setPage('downloads');
          refreshDownloads();
        } else if (downloadId === -2) {
          showToast('مجوز ذخیره‌سازی را در پنجرهٔ اندروید تأیید کن؛ دانلود پس از تأیید شروع می‌شود.');
        } else {
          showToast('دانلود شروع نشد. فضای آزاد یا اتصال را بررسی کن و دوباره بزن.');
        }
      } catch (_) { showToast('Download Manager در دسترس نیست؛ دوباره امتحان کن.'); }
      return;
    }
    showToast('در پیش‌نمایش وب، لینک فایل از Hugging Face باز می‌شود.');
    openExternal(url);
  }

  function readNativeDownloads() {
    const bridge = getBridge();
    if (!bridge || typeof bridge.getDownloads !== 'function') return [];
    try {
      const result = bridge.getDownloads();
      const parsed = typeof result === 'string' ? JSON.parse(result) : result;
      return Array.isArray(parsed) ? parsed : [];
    } catch (_) { return []; }
  }

  function downloadStatus(item) {
    const status = Number(item.status);
    const reason = Number(item.reason);
    const reasonText = ({ 1006: 'فضای ذخیره‌سازی کافی نیست', 1008: 'اتصال ناپایدار بود', 1009: 'فایل از قبل وجود دارد', 1002: 'مخزن فایل را پیدا نکرد', 1004: 'خطای انتقال فایل' })[reason] || (reason ? `کد ${reason}` : '');
    if (status === 8 || item.statusLabel === 'complete') return { label: 'دانلود کامل', percent: 100, complete: true };
    if (status === 16 || item.statusLabel === 'failed') return { label: reasonText ? `خطا · ${reasonText}` : 'دانلود ناموفق', percent: 0, failed: true };
    if (status === 4 || item.statusLabel === 'paused') return { label: 'مکث‌شده · اتصال یا شبکه را بررسی کن', percent: 0, paused: true };
    if (status === 1 || item.statusLabel === 'queued') return { label: 'در صف دانلود', percent: 0 };
    const downloaded = Number(item.downloadedBytes) || 0;
    const total = Number(item.totalBytes) || 0;
    const percent = total ? Math.max(0, Math.min(99, Math.floor(downloaded / total * 100))) : 0;
    return { label: total ? `${formatBytes(downloaded)} از ${formatBytes(total)}` : 'در حال دریافت…', percent };
  }

  function isGgufDownload(item) {
    const fileName = String(item && item.fileName || '');
    const isShard = /(?:-\d{5}-of-\d{5}|model-\d+-of-\d+)/i.test(fileName);
    return Boolean(item && !isShard && (item.isGguf || fileName.toLowerCase().endsWith('.gguf')));
  }

  function renderDownloads() {
    const items = state.downloads;
    $('#downloadCount').textContent = `${toFa.format(items.length)} فایل${items.length === 1 ? '' : ''}`;
    $('#downloadSummaryText').textContent = items.length ? 'آخرین وضعیت از Download Manager اندروید' : 'مدلی هنوز دریافت نشده است';
    $('#navDownloadCount').hidden = items.length === 0;
    $('#emptyDownloads').hidden = items.length > 0;
    if (!items.length) {
      $('#downloadsList').innerHTML = '';
      return;
    }
    $('#downloadsList').innerHTML = items.map((item) => {
      const status = downloadStatus(item);
      const id = Number(item.id) || 0;
      const title = item.title || item.fileName || 'فایل مدل';
      const subtitle = item.description || item.modelId || 'Hugging Face';
      const isGguf = isGgufDownload(item);
      const statusLabel = status.complete && isGguf ? 'GGUF کامل · آمادهٔ بارگذاری محلی' : status.label;
      const action = status.complete
        ? `<div class="download-actions">${isGguf ? `<button class="download-action download-run-action" data-action="run-local" data-download-id="${id}" type="button">اجرای محلی ✳</button>` : ''}<button class="download-action" data-action="open-download" data-download-id="${id}" type="button">انتقال ↗</button></div>`
        : `<span class="download-action" style="display:inline-flex;align-items:center">${status.failed ? 'خطا' : status.paused ? 'مکث' : 'دریافت'}</span>`;
      return `<article class="download-card"><span class="download-file-icon">${status.complete ? '✓' : status.failed ? '!' : '↓'}</span><div class="download-main"><div class="download-title">${escapeHtml(title)}</div><div class="download-subtitle">${escapeHtml(subtitle)}</div><div class="download-progress"><span style="width:${status.percent}%"></span></div><div class="download-status">${escapeHtml(statusLabel)}</div></div>${action}</article>`;
    }).join('');
  }

  function refreshDownloads() {
    state.downloads = readNativeDownloads();
    renderDownloads();
    if (state.page === 'studio') renderStudio();
  }

  function refreshLocalRuntimeState() {
    const bridge = getBridge();
    if (!bridge || typeof bridge.getLocalRuntimeState !== 'function') {
      state.localRuntime = { supported: false, loaded: false, downloadId: 0, fileName: '' };
      if (state.page === 'studio') renderStudio();
      return;
    }
    try {
      const raw = bridge.getLocalRuntimeState();
      const value = typeof raw === 'string' ? JSON.parse(raw) : raw;
      state.localRuntime = {
        supported: Boolean(value && value.supported),
        loaded: Boolean(value && value.loaded),
        downloadId: Number(value && value.downloadId) || 0,
        fileName: String(value && value.fileName || ''),
        availableRamBytes: Number(value && value.availableRamBytes) || 0,
        freeStorageBytes: Number(value && value.freeStorageBytes) || 0
      };
    } catch (_) {
      state.localRuntime = { supported: false, loaded: false, downloadId: 0, fileName: '' };
    }
    if (state.page === 'studio') renderStudio();
  }

  function localModelDownloads() {
    return state.downloads.filter((item) => downloadStatus(item).complete && isGgufDownload(item));
  }

  function renderStudio() {
    const select = $('#localModelSelect');
    if (!select) return;
    const models = localModelDownloads();
    const activeId = Number(state.localRuntime.downloadId) || 0;
    let selectedId = Number(state.selectedModelId) || activeId;
    if (!models.some((item) => Number(item.id) === selectedId)) selectedId = models.length ? Number(models[0].id) : 0;
    state.selectedModelId = selectedId ? String(selectedId) : '';
    select.innerHTML = models.length
      ? models.map((item) => {
        const label = item.fileName || item.title || 'مدل GGUF';
        const size = Number(item.totalBytes) > 0 ? ` · ${formatBytes(item.totalBytes)}` : '';
        return `<option value="${Number(item.id)}">${escapeHtml(label + size)}</option>`;
      }).join('')
      : '<option value="">هنوز مدل GGUF آماده نیست</option>';
    select.value = state.selectedModelId;

    const loadButton = $('#loadLocalModel');
    const unloadButton = $('#unloadLocalModel');
    const active = state.localRuntime.loaded && activeId > 0;
    const selectedIsActive = active && selectedId === activeId;
    select.disabled = !models.length || state.isLoadingModel || state.isGenerating;
    loadButton.disabled = !selectedId || !state.localRuntime.supported || state.isLoadingModel || state.isGenerating || selectedIsActive;
    loadButton.textContent = state.isLoadingModel ? 'بارگذاری…' : (selectedIsActive ? 'بارگذاری شده' : (active ? 'تعویض مدل' : 'بارگذاری'));
    unloadButton.hidden = !active;
    unloadButton.disabled = state.isLoadingModel || state.isGenerating;

    const textarea = $('#chatPrompt');
    const send = $('#sendMessage');
    const clear = $('#clearChat');
    const loaded = active && state.localRuntime.supported;
    textarea.disabled = !loaded || state.isGenerating || state.isLoadingModel;
    send.disabled = !loaded || state.isGenerating || state.isLoadingModel || !textarea.value.trim();
    clear.disabled = !loaded || state.isGenerating || state.isLoadingModel;
    $('#cancelGeneration').hidden = !state.isGenerating;
    $('#chatModelLabel').textContent = loaded ? state.localRuntime.fileName : 'مدلی بارگذاری نشده';

    const title = $('#runtimeStatusTitle');
    const text = $('#runtimeStatusText');
    const indicator = $('#runtimeIndicator');
    if (!state.localRuntime.supported) {
      title.textContent = 'موتور محلی در این دستگاه در دسترس نیست';
      text.textContent = getBridge() ? 'این نسخهٔ آزمایشی فقط کتابخانهٔ بومی arm64 را بسته‌بندی می‌کند؛ روی x86 یا محیط وب، گفتگو اجرا نمی‌شود.' : 'برای اجرای مدل، APK را روی گوشی Android arm64 نصب کن. پیش‌نمایش مرورگر به موتور بومی دسترسی ندارد.';
      indicator.textContent = 'arm64';
    } else if (state.isLoadingModel) {
      title.textContent = 'در حال بارگذاری مدل در حافظه';
      text.textContent = 'فایل چندگیگابایتی کپی نمی‌شود؛ مدل از دانلود کامل خوانده می‌شود. زمان بارگذاری به حافظه و سرعت ذخیره‌ساز بستگی دارد.';
      indicator.textContent = 'بارگذاری';
    } else if (active) {
      const available = Number(state.device && state.device.availableRamGB) || 0;
      title.textContent = `مدل آمادهٔ گفتگو · ${state.localRuntime.fileName}`;
      text.textContent = available ? `RAM آزاد فعلی حدود ${available.toFixed(1)} GB است. پیام‌ها محلی می‌مانند؛ تخمین حافظه تضمین اجرا نیست.` : 'پیام‌ها محلی می‌مانند و روی CPU اجرا می‌شوند؛ Android همچنان می‌تواند به‌دلیل کمبود حافظه برنامه را متوقف کند.';
      indicator.textContent = 'CPU · محلی';
    } else if (!models.length) {
      title.textContent = 'ابتدا یک فایل GGUF دانلود کن';
      text.textContent = 'در کاتالوگ بخش گفت‌وگو، یک فایل تک‌فایلی با پسوند GGUF بگیر. فایل‌های Safetensors یا shardها در این موتور پشتیبانی نمی‌شوند.';
      indicator.textContent = 'منتظر مدل';
    } else {
      title.textContent = 'مدل دانلودشده آمادهٔ بارگذاری است';
      text.textContent = 'پیش از بارگذاری، RAM آزاد و فضای واقعی دستگاه بررسی می‌شود. تخمین، تضمین اجرا یا سرعت نیست.';
      indicator.textContent = 'محلی';
    }
    $('#localModelMeta').textContent = models.length
      ? `${models.length} فایل GGUF کامل در دسترس است. فایل‌های تصویر، ویدیو و embedding با این موتور اجرا نمی‌شوند.`
      : 'فقط فایل‌های کامل با پسوند GGUF در این نسخه قابل انتخاب‌اند.';
  }

  function callLocalNative(method, args = [], onChunk = null, timeoutMs = 0) {
    const bridge = getBridge();
    if (!bridge || typeof bridge[method] !== 'function') return Promise.reject(new Error('موتور محلی در APK Android در دسترس است.'));
    const requestId = nextRequestId();
    return new Promise((resolve, reject) => {
      let settled = false;
      let timer = 0;
      const cleanup = () => {
        settled = true;
        if (timer) window.clearTimeout(timer);
        delete window.__modelDockApiCallbacks[requestId];
      };
      if (timeoutMs > 0) {
        timer = window.setTimeout(() => {
          cleanup();
          reject(new Error('بارگذاری طول کشید؛ RAM آزاد و سازگاری فایل را بررسی کن.'));
        }, timeoutMs);
      }
      window.__modelDockApiCallbacks[requestId] = (payload) => {
        if (settled) return;
        let event;
        try { event = typeof payload === 'string' ? JSON.parse(payload) : payload; }
        catch (_) { cleanup(); reject(new Error('پاسخ موتور محلی قابل خواندن نبود.')); return; }
        if (event && event.type === 'chunk') {
          if (typeof onChunk === 'function') onChunk(String(event.text || ''));
          return;
        }
        if (event && (event.type === 'error' || event.ok === false)) {
          cleanup();
          reject(new Error(event.error || 'اجرای مدل ناموفق بود.'));
          return;
        }
        if (event && (event.type === 'done' || event.ok === true)) {
          cleanup();
          resolve(event);
        }
      };
      try { bridge[method](...args, requestId); }
      catch (error) { cleanup(); reject(error); }
    });
  }

  function clearChatUi() {
    const container = $('#chatMessages');
    while (container.firstChild) container.removeChild(container.firstChild);
    const welcome = document.createElement('div');
    welcome.className = 'chat-welcome';
    const icon = document.createElement('span');
    icon.textContent = '✳';
    const heading = document.createElement('b');
    heading.textContent = 'گفت‌وگو روی گوشی می‌ماند';
    const description = document.createElement('p');
    description.textContent = 'مدل GGUF بارگذاری شده است. پیام بفرست؛ پاسخ روی CPU دستگاه ساخته می‌شود.';
    welcome.appendChild(icon);
    welcome.appendChild(heading);
    welcome.appendChild(description);
    container.appendChild(welcome);
  }

  function appendChatMessage(role, text, isError = false) {
    const container = $('#chatMessages');
    const message = document.createElement('article');
    message.className = `chat-message ${role === 'user' ? 'is-user' : 'is-assistant'}${isError ? ' is-error' : ''}`;
    const label = document.createElement('div');
    label.className = 'chat-message-label';
    label.textContent = isError ? 'وضعیت اجرا' : (role === 'user' ? 'تو' : 'مدل محلی');
    const body = document.createElement('div');
    body.className = 'chat-message-body';
    body.textContent = text || '';
    message.appendChild(label);
    message.appendChild(body);
    container.appendChild(message);
    container.scrollTop = container.scrollHeight;
    return body;
  }

  async function loadLocalModel(downloadId) {
    const id = Number(downloadId) || Number($('#localModelSelect').value) || 0;
    if (!id || state.isLoadingModel || state.isGenerating) return;
    if (state.localRuntime.loaded && Number(state.localRuntime.downloadId) === id) {
      setPage('studio');
      return;
    }
    if (state.page !== 'studio') setPage('studio');
    state.selectedModelId = String(id);
    state.isLoadingModel = true;
    renderStudio();
    try {
      const result = await callLocalNative('loadDownloadedModel', [id], null, 600000);
      state.localRuntime.loaded = true;
      state.localRuntime.downloadId = id;
      state.localRuntime.fileName = String(result.fileName || 'مدل GGUF');
      clearChatUi();
      readDeviceInfo();
      showToast('مدل بارگذاری شد؛ گفتگو اکنون روی خود گوشی اجرا می‌شود.');
    } catch (error) {
      showToast(error && error.message ? error.message : 'بارگذاری مدل ناموفق بود.');
    } finally {
      state.isLoadingModel = false;
      refreshLocalRuntimeState();
      renderStudio();
    }
  }

  async function unloadLocalModel() {
    if (!state.localRuntime.loaded || state.isGenerating || state.isLoadingModel) return;
    try {
      await callLocalNative('unloadLocalModel', [], null, 30000);
      state.localRuntime.loaded = false;
      state.localRuntime.downloadId = 0;
      state.localRuntime.fileName = '';
      clearChatUi();
      showToast('مدل از RAM آزاد شد.');
    } catch (error) {
      showToast(error && error.message ? error.message : 'آزادکردن حافظه ممکن نشد.');
    } finally {
      refreshLocalRuntimeState();
      renderStudio();
    }
  }

  async function resetLocalConversation() {
    if (!state.localRuntime.loaded || state.isGenerating) return;
    try {
      await callLocalNative('resetLocalConversation', [], null, 30000);
      clearChatUi();
    } catch (error) {
      showToast(error && error.message ? error.message : 'پاک‌کردن حافظهٔ گفتگو ناموفق بود.');
    }
  }

  async function submitLocalPrompt(event) {
    event.preventDefault();
    const input = $('#chatPrompt');
    const prompt = input.value.trim();
    if (!prompt || !state.localRuntime.loaded || state.isGenerating || state.isLoadingModel) return;
    appendChatMessage('user', prompt);
    input.value = '';
    state.isGenerating = true;
    const responseBody = appendChatMessage('assistant', 'در حال تولید پاسخ…');
    let receivedText = false;
    renderStudio();
    try {
      const result = await callLocalNative('generateLocalReply', [prompt, 256], (chunk) => {
        if (!receivedText) {
          responseBody.textContent = '';
          receivedText = true;
        }
        responseBody.textContent += chunk;
        const container = $('#chatMessages');
        container.scrollTop = container.scrollHeight;
      });
      if (!receivedText) responseBody.textContent = result.cancelled ? 'تولید پاسخ متوقف شد.' : 'مدل پاسخی تولید نکرد.';
      if (result.cancelled) showToast('تولید پاسخ متوقف شد.');
    } catch (error) {
      appendChatMessage('assistant', error && error.message ? error.message : 'مدل نتوانست پاسخ بسازد.', true);
    } finally {
      state.isGenerating = false;
      readDeviceInfo();
      renderStudio();
      input.focus();
    }
  }

  function cancelLocalGeneration() {
    const bridge = getBridge();
    if (bridge && typeof bridge.cancelLocalGeneration === 'function') {
      try { bridge.cancelLocalGeneration(); } catch (_) { }
    }
  }

  function handleAction(event) {
    const button = event.target.closest('[data-action]');
    if (!button) return;
    const action = button.dataset.action;
    const modelId = button.dataset.model;
    if (action === 'details') {
      openDetails(modelId);
    } else if (action === 'favorite') {
      if (state.favorites.has(modelId)) state.favorites.delete(modelId); else state.favorites.add(modelId);
      saveFavorites();
      renderFeatured();
      renderCatalog();
    } else if (action === 'download-file') {
      const model = state.modalModel && state.modalModel.id === modelId ? state.modalModel : state.models.find((item) => item.id === modelId);
      downloadFile(model, button.dataset.path, Number(button.dataset.size) || 0);
    } else if (action === 'gated') {
      const model = state.modalModel;
      if (model) openExternal(modelUrl(model));
    } else if (action === 'source') {
      const model = state.modalModel;
      if (model) openExternal(modelUrl(model));
    } else if (action === 'run-local') {
      loadLocalModel(Number(button.dataset.downloadId) || 0);
    } else if (action === 'open-download') {
      const bridge = getBridge();
      const id = Number(button.dataset.downloadId);
      if (bridge && typeof bridge.openDownloaded === 'function') {
        const opened = bridge.openDownloaded(id);
        if (!opened) showToast('فایل هنوز آماده نیست یا برنامه‌ای برای بازکردن آن پیدا نشد؛ آن را از Download/ModelDock وارد موتور سازگار کن.');
      } else {
        showToast('بازکردن فایل با برنامهٔ اندروید فقط در APK فعال است.');
      }
    }
  }

  function chooseCategory(category) {
    setPage('discover', false);
    $('#modelSearch').value = '';
    state.query = '';
    setFilter(category);
  }

  function bindEvents() {
    $$('.nav-item').forEach((button) => button.addEventListener('click', () => setPage(button.dataset.page)));
    $$('[data-page-link]').forEach((button) => button.addEventListener('click', () => setPage(button.dataset.pageLink)));
    $$('[data-category]').forEach((button) => button.addEventListener('click', () => chooseCategory(button.dataset.category)));
    $('#heroExplore').addEventListener('click', () => { setPage('discover', false); setFilter('all'); });
    $('#allCategoriesButton').addEventListener('click', () => { setPage('discover', false); setFilter('all'); });
    $('#seeModelsButton').addEventListener('click', () => { setPage('discover', false); setFilter('all'); });
    $$('#categoryFilters [data-filter]').forEach((button) => button.addEventListener('click', () => setFilter(button.dataset.filter)));
    $('#modelSearch').addEventListener('input', (event) => {
      state.query = event.target.value;
      renderCatalog();
      window.clearTimeout(state.searchTimer);
      state.searchTimer = window.setTimeout(() => refreshCatalog(), 380);
    });
    $('#sortButton').addEventListener('click', () => {
      state.sortBySize = !state.sortBySize;
      $('#sortButton').innerHTML = `⌁ <span>${state.sortBySize ? 'کم‌حجم‌تر' : 'محبوب‌ترین'}</span>`;
      renderCatalog();
    });
    $('#loadMoreButton').addEventListener('click', refreshCatalog);
    $('#refreshButton').addEventListener('click', () => {
      if (state.page === 'discover') refreshCatalog();
      else showToast(navigator.onLine ? 'برای تازه‌کردن فهرست، وارد بخش «کشف مدل» شو.' : 'بدون اینترنت، فهرست پایه در دسترس است.');
    });
    $('#reloadDownloads').addEventListener('click', refreshDownloads);
    $('#localModelSelect').addEventListener('change', (event) => {
      state.selectedModelId = event.target.value;
      renderStudio();
    });
    $('#loadLocalModel').addEventListener('click', () => loadLocalModel($('#localModelSelect').value));
    $('#unloadLocalModel').addEventListener('click', unloadLocalModel);
    $('#chatForm').addEventListener('submit', submitLocalPrompt);
    $('#chatPrompt').addEventListener('input', () => {
      $('#sendMessage').disabled = !state.localRuntime.loaded || state.isGenerating || state.isLoadingModel || !$('#chatPrompt').value.trim();
    });
    $('#cancelGeneration').addEventListener('click', cancelLocalGeneration);
    $('#clearChat').addEventListener('click', resetLocalConversation);
    $('#deviceChip').addEventListener('click', () => {
      if (state.device && state.device.totalRamGB) {
        const free = state.device.freeStorageGB ? ` · فضای آزاد ${Number(state.device.freeStorageGB).toFixed(1)} GB` : '';
        showToast(`برآورد دستگاه: ${Number(state.device.totalRamGB).toFixed(1)} GB RAM${free}. این عدد، بنچمارک اجرا نیست.`);
      } else showToast('در پیش‌نمایش وب، اطلاعات واقعی RAM گوشی در دسترس نیست؛ APK آن را محلی می‌خواند.');
    });
    $('#modalBackdrop').addEventListener('click', (event) => { if (event.target === $('#modalBackdrop')) closeModal(); });
    $('#closeModal').addEventListener('click', closeModal);
    document.addEventListener('click', handleAction);
    document.addEventListener('keydown', (event) => {
      if (event.key === 'Escape' && !$('#modalBackdrop').hidden) closeModal();
    });
    window.addEventListener('online', () => {
      updateDeviceSummary();
      if (state.page === 'discover') refreshCatalog();
    });
    window.addEventListener('offline', updateDeviceSummary);
    document.addEventListener('visibilitychange', () => {
      if (!document.hidden && (state.page === 'downloads' || state.page === 'studio')) {
        readDeviceInfo();
        refreshDownloads();
        refreshLocalRuntimeState();
      }
    });
  }

  function init() {
    loadFavorites();
    loadCachedCatalog();
    readDeviceInfo();
    renderFeatured();
    renderCatalog();
    refreshLocalRuntimeState();
    renderDownloads();
    renderStudio();
    bindEvents();
    renderSourceStatus('stale', navigator.onLine ? 'فهرست پایه · آمادهٔ به‌روزرسانی' : 'آفلاین · فهرست پایه');
    window.setInterval(() => {
      if ((state.page === 'downloads' || state.page === 'studio') && getBridge()) {
        refreshDownloads();
        if (state.page === 'studio') refreshLocalRuntimeState();
      }
    }, 3500);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
