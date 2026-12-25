/** Deterministic, dependency-free generative art. Used when no image model exists. */

function hash(str: string) {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

function rng(seed: number) {
  let s = seed || 1;
  return () => {
    s ^= s << 13;
    s ^= s >>> 17;
    s ^= s << 5;
    return ((s >>> 0) % 100000) / 100000;
  };
}

const PALETTES: [string, string, string, string][] = [
  ["#0b0b14", "#7c3aed", "#22d3ee", "#f472b6"],
  ["#08090d", "#f59e0b", "#ef4444", "#fde68a"],
  ["#06120f", "#10b981", "#2dd4bf", "#a7f3d0"],
  ["#0a0a10", "#3b82f6", "#8b5cf6", "#e9d5ff"],
  ["#140a10", "#db2777", "#f97316", "#fbcfe8"],
  ["#070d14", "#0ea5e9", "#6366f1", "#c7d2fe"],
];

export function proceduralSvg(prompt: string, aspect: "square" | "landscape" | "portrait" = "square") {
  const seed = hash(prompt || "grokdesk");
  const r = rng(seed);
  const [bg, a1, a2, a3] = PALETTES[seed % PALETTES.length];
  const [w, h] = aspect === "landscape" ? [1280, 720] : aspect === "portrait" ? [1024, 1536] : [1024, 1024];
  const words = prompt.split(/\s+/).filter(Boolean);
  const title = (words.slice(0, 3).join(" ") || "Untitled").toUpperCase().slice(0, 28);
  const kicker = words.length > 3 ? words.slice(3, 9).join(" ").slice(0, 48) : "GENERATIVE STUDY";

  const blobs = Array.from({ length: 5 }, (_, i) => {
    const cx = Math.round(w * (0.15 + r() * 0.7));
    const cy = Math.round(h * (0.12 + r() * 0.7));
    const rad = Math.round(Math.min(w, h) * (0.18 + r() * 0.34));
    const color = [a1, a2, a3][i % 3];
    const op = (0.22 + r() * 0.35).toFixed(2);
    return `<circle cx="${cx}" cy="${cy}" r="${rad}" fill="url(#g${i % 3})" opacity="${op}" style="mix-blend-mode:screen"/>`;
  }).join("\n    ");

  const arcs = Array.from({ length: 9 }, (_, i) => {
    const cx = Math.round(r() * w);
    const cy = Math.round(r() * h);
    const rad = Math.round(40 + r() * Math.min(w, h) * 0.5);
    const rot = Math.round(r() * 360);
    const color = i % 2 ? a2 : a3;
    return `<circle cx="${cx}" cy="${cy}" r="${rad}" fill="none" stroke="${color}" stroke-width="${(0.6 + r() * 1.8).toFixed(2)}" opacity="${(0.12 + r() * 0.35).toFixed(2)}" stroke-dasharray="${Math.round(rad * 0.6)} ${Math.round(rad * 0.9)}" transform="rotate(${rot} ${cx} ${cy})"/>`;
  }).join("\n    ");

  const stars = Array.from({ length: 90 }, () => {
    const x = (r() * w).toFixed(1);
    const y = (r() * h).toFixed(1);
    const o = (0.15 + r() * 0.7).toFixed(2);
    const s = (r() * 1.8 + 0.3).toFixed(2);
    return `<circle cx="${x}" cy="${y}" r="${s}" fill="#fff" opacity="${o}"/>`;
  }).join("");

  const lineY = Math.round(h * 0.72);
  const fontSize = Math.round(w * (aspect === "landscape" ? 0.075 : 0.068));
  const titleText = escapeXml(title);

  return `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 ${w} ${h}">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0" stop-color="${bg}"/>
      <stop offset="1" stop-color="#04040a"/>
    </linearGradient>
    <radialGradient id="g0"><stop offset="0" stop-color="${a1}" stop-opacity="0.95"/><stop offset="1" stop-color="${a1}" stop-opacity="0"/></radialGradient>
    <radialGradient id="g1"><stop offset="0" stop-color="${a2}" stop-opacity="0.9"/><stop offset="1" stop-color="${a2}" stop-opacity="0"/></radialGradient>
    <radialGradient id="g2"><stop offset="0" stop-color="${a3}" stop-opacity="0.85"/><stop offset="1" stop-color="${a3}" stop-opacity="0"/></radialGradient>
    <linearGradient id="beam" x1="0" y1="0" x2="1" y2="0">
      <stop offset="0" stop-color="${a1}" stop-opacity="0"/>
      <stop offset="0.5" stop-color="${a2}" stop-opacity="0.9"/>
      <stop offset="1" stop-color="${a3}" stop-opacity="0"/>
    </linearGradient>
    <filter id="grain">
      <feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="3" stitchTiles="stitch"/>
      <feColorMatrix type="saturate" values="0"/>
      <feComponentTransfer><feFuncA type="linear" slope="0.14"/></feComponentTransfer>
      <feBlend in2="SourceGraphic" mode="overlay"/>
    </filter>
    <filter id="soft"><feGaussianBlur stdDeviation="${Math.round(Math.min(w, h) * 0.01)}"/></filter>
  </defs>
  <rect width="${w}" height="${h}" fill="url(#bg)"/>
  <g filter="url(#soft)">
    ${blobs}
  </g>
  <g>${stars}</g>
  <g opacity="0.5">
    ${arcs}
  </g>
  <rect x="0" y="${lineY - Math.round(fontSize * 1.5)}" width="${w}" height="${Math.round(fontSize * 2.7)}" fill="url(#beam)" opacity="0.12"/>
  <g font-family="Inter, 'Helvetica Neue', Arial, sans-serif" fill="#ffffff">
    <rect x="${Math.round(w * 0.07)}" y="${Math.round(h * 0.1)}" width="${Math.round(w * 0.12)}" height="2" fill="${a2}" opacity="0.9"/>
    <text x="${Math.round(w * 0.07)}" y="${Math.round(h * 0.1) - 14}" font-size="${Math.round(w * 0.018)}" letter-spacing="${Math.round(w * 0.006)}" fill="#ffffff" opacity="0.62">${escapeXml(kicker.toUpperCase())}</text>
    <text x="${Math.round(w * 0.07)}" y="${lineY}" font-size="${fontSize}" font-weight="700" letter-spacing="${-fontSize * 0.03}">${titleText}</text>
    <text x="${Math.round(w * 0.07)}" y="${lineY + Math.round(fontSize * 1.15)}" font-size="${Math.round(fontSize * 0.3)}" fill="#b9b9d4" letter-spacing="${Math.round(w * 0.004)}">DARLI AI · GENERATIVE SERIES ${String(seed % 1000).padStart(3, "0")}</text>
    <line x1="${Math.round(w * 0.07)}" y1="${Math.round(h * 0.87)}" x2="${Math.round(w * 0.93)}" y2="${Math.round(h * 0.87)}" stroke="#ffffff" stroke-opacity="0.16"/>
    <text x="${Math.round(w * 0.07)}" y="${Math.round(h * 0.92)}" font-size="${Math.round(w * 0.016)}" fill="#ffffff" opacity="0.45" letter-spacing="${Math.round(w * 0.003)}">RENDERED FROM CODE · ${aspect.toUpperCase()}</text>
  </g>
  <rect width="${w}" height="${h}" filter="url(#grain)" opacity="0.55" style="mix-blend-mode:overlay"/>
</svg>`;
}

function escapeXml(s: string) {
  return s.replace(/[<>&'"]/g, (c) => ({ "<": "&lt;", ">": "&gt;", "&": "&amp;", "'": "&apos;", '"': "&quot;" })[c]!);
}
