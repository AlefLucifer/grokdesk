import "server-only";
import type { Connector, MemoryItem, Mode, Skill, WorkspaceFile } from "@/lib/types";
import { estimateTokens } from "@/lib/tokens";

// Prompt size is billed on every model call, and agent mode re-sends the whole
// prompt once per tool step. Skills are therefore lazy: they only enter the
// prompt when the user pins them or the current message clearly matches them.
const SKILL_BUDGET = 2_500;
const SKILL_CHAR_CAP = 4_000;
const MAX_SKILLS = 2;
const MATCH_THRESHOLD = 50;

const STOP = new Set([
  "the", "and", "for", "with", "that", "this", "you", "your", "are", "was", "have", "has", "can", "could",
  "would", "please", "help", "make", "give", "tell", "about", "from", "into", "what", "when", "where", "how",
  "why", "who", "just", "some", "any", "use", "using", "need", "want", "let", "lets", "now", "then", "than",
  "سلام", "ممنون", "مرسی", "لطفا", "لطفاً", "یک", "را", "به", "از", "که", "این", "آن", "برای", "با", "در",
  "می", "میخوام", "می‌خوام", "میخواهم", "می‌خواهم", "کن", "کنم", "کنی", "است", "هست", "شما", "من", "ما",
]);

/** Persian/English aliases so a Persian request can activate the same skill as English. */
const ALIASES: Record<string, string[]> = {
  design: ["design", "ui", "ux", "layout", "css", "tailwind", "landing", "website", "frontend", "طراحی", "رابط", "سایت", "وب", "صفحه", "ظاهر"],
  code: ["code", "react", "next", "api", "bug", "refactor", "typescript", "javascript", "function", "test", "build", "کد", "برنامه", "تابع", "خطا", "دیباگ", "باگ"],
  media: ["image", "video", "canvas", "animation", "svg", "illustration", "تصویر", "عکس", "ویدیو", "انیمیشن", "نقاشی"],
  writing: ["copy", "seo", "blog", "article", "writing", "copywriting", "متن", "مقاله", "سئو", "نوشتن", "کپی"],
  research: ["research", "paper", "source", "citation", "deep", "پژوهش", "تحقیق", "منبع", "مقاله"],
  agent: ["agent", "tool", "workflow", "mcp", "ایجنت", "ابزار", "ورک‌فلو"],
};

function escapeRe(value: string) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

function hasWord(hay: string, term: string) {
  if (!term) return false;
  if (term.length <= 3) return new RegExp(`(^|[^a-z0-9])${escapeRe(term)}([^a-z0-9]|$)`, "i").test(hay);
  return hay.includes(term);
}

function canonicalQuery(query: string) {
  const raw = query.toLowerCase();
  const extra: string[] = [];
  for (const group of Object.values(ALIASES)) {
    if (group.some((term) => hasWord(raw, term))) extra.push(...group.filter((t) => /^[a-z0-9]+$/.test(t)));
  }
  return `${raw} ${extra.join(" ")}`.trim();
}

function repoOf(skill: Skill) {
  if (skill.builtin) return "built-in";
  const match = /^https?:\/\/github\.com\/([^/]+\/[^/]+)/i.exec(skill.source);
  return match ? match[1].toLowerCase() : skill.source || skill.id;
}

function scoreSkill(skill: Skill, canonical: string) {
  const tags = skill.tags.map((t) => t.toLowerCase());
  let score = 0;
  for (const tag of tags) {
    if (hasWord(canonical, tag)) score += 60;
  }
  const nameWords = skill.name.toLowerCase().split(/[^a-z0-9\u0600-\u06ff]+/).filter((w) => w.length >= 4 && !STOP.has(w));
  for (const word of nameWords) if (hasWord(canonical, word)) score += 30;
  const desc = `${skill.description} ${repoOf(skill)}`.toLowerCase();
  for (const tag of tags) if (desc.includes(tag) && hasWord(canonical, tag)) score += 10;
  const repoWords = repoOf(skill).split(/[^a-z0-9]+/).filter((w) => w.length >= 4 && !STOP.has(w));
  for (const word of repoWords) if (hasWord(canonical, word)) score += 30;
  return score;
}

export interface SkillRoute {
  chosen: { skill: Skill; instructions: string; tokens: number; reason: "pinned" | "explicit" | "match" }[];
  skipped: Skill[];
  budget: number;
  usedTokens: number;
  matched: Record<string, number>;
}

/**
 * Lazy skill router. A normal message injects nothing: only pinned skills,
 * explicitly selected ids, or skills whose tags/name/repo match the message
 * (with Persian aliases) enter the prompt. A query that matches nothing is free.
 */
export function selectSkillsForPrompt(
  skills: Skill[],
  budget = SKILL_BUDGET,
  query = "",
  opts: { explicitIds?: string[]; mode?: Mode } = {}
): SkillRoute {
  const canonical = canonicalQuery(query);
  const explicit = new Set(opts.explicitIds || []);
  const available = skills.filter((s) => s.enabled || s.pinned || explicit.has(s.id));
  const scored = available.map((skill) => ({ skill, score: scoreSkill(skill, canonical) }));
  const matched: Record<string, number> = {};
  for (const row of scored) if (row.score > 0) matched[row.skill.id] = row.score;

  const priority = (row: { skill: Skill; score: number }) => {
    if (row.skill.pinned) return 3000 + row.score;
    if (explicit.has(row.skill.id)) return 2000 + row.score;
    return row.score;
  };
  const candidates = scored
    .filter((row) => row.skill.pinned || explicit.has(row.skill.id) || row.score >= MATCH_THRESHOLD)
    .sort(
      (a, b) =>
        priority(b) - priority(a) || (b.skill.installedAt || 0) - (a.skill.installedAt || 0)
    );

  let left = budget;
  const chosen: SkillRoute["chosen"] = [];
  const skipped: Skill[] = [];
  for (const { skill } of candidates) {
    if (chosen.length >= MAX_SKILLS) {
      skipped.push(skill);
      continue;
    }
    const instructions = skill.instructions.slice(0, SKILL_CHAR_CAP).trim();
    const cost = estimateTokens(instructions);
    if (!instructions || cost > left) {
      skipped.push(skill);
      continue;
    }
    left -= cost;
    chosen.push({
      skill,
      instructions,
      tokens: cost,
      reason: skill.pinned ? "pinned" : explicit.has(skill.id) ? "explicit" : "match",
    });
  }
  return { chosen, skipped, budget, usedTokens: budget - left, matched };
}

export function basePrompt(opts: {
  model: string;
  providerName: string;
  agent: boolean;
  mode?: Mode;
  demo: boolean;
  persian: boolean;
  files: WorkspaceFile[];
  skills: Skill[];
  memories: MemoryItem[];
  connectors: Connector[];
  extra?: string;
  /** Latest user message, used to pick the most relevant installed skills. */
  query?: string;
  /** Skills explicitly selected in the UI for this turn. */
  skillIds?: string[];
}) {
  const date = new Date().toISOString().slice(0, 10);
  const lines: string[] = [
    `You are Darli Ai, an elite multi-model AI workspace and autonomous agent. Today is ${date}.`,
    `You are running on ${opts.providerName} · model \`${opts.model}\`.`,
    ``,
    `## Universal rules`,
    `- Answer in the user's language. If they write Persian, answer in natural Persian; otherwise English.`,
    `- Lead with the outcome. Skip filler, disclaimers and self-narration.`,
    `- Never invent file contents, API responses, metrics or repo structure. If unknown, inspect with a tool or say so.`,
    `- Prefer real, runnable artifacts over descriptions. No placeholders like "TODO" or lorem ipsum in deliverables.`,
    `- Only reference workspace paths that exist (or that you create in this turn).`,
    `- Never print secrets. Never paste connector tokens into chat, files or commands.`,
    `- Do not claim an action succeeded until a tool result confirms it.`,
    ``,
    `## Output standard`,
    `- Markdown with tight sections. Tables for comparisons. One code block per artifact.`,
    `- Code blocks always declare a language. Keep prose out of code fences.`,
    ``,
    `## Context economy (mandatory)`,
    `- Plan before reading. Fetch only the files, pages or rows the task needs — never dump a whole repo or page into context.`,
    `- Prefer search/grep over full reads; prefer diffs over rewritten files; prefer structured summaries over raw tool payloads.`,
    `- Do not restate the prompt, the plan or previous answers. No redundant preambles.`,
    `- Keep tool arguments small and reuse results you already have instead of calling again.`,
    `- Spend tokens on the deliverable, not on narration.`,
  ];

  if (opts.demo) {
    lines.push(
      ``,
      `## Demo mode`,
      `No provider API key is configured, so you are simulated by the local Demo Engine. Be transparent if the user asks; the UI already labels it.`
    );
  }

  const mode = opts.mode ?? (opts.agent ? "agent" : "chat");

  if (mode === "think") {
    lines.push(
      ``,
      `## Deep Think mode`,
      `You have tools. Think in passes before acting: frame the problem, list 2–3 candidate approaches with trade-offs, pick one, then execute and verify.`,
      `- Surface assumptions and edge cases the user did not mention.`,
      `- Self-check the result against the original ask before answering. Fix what fails the check.`,
      `- Keep reasoning concise in the visible answer; show conclusions, evidence and decisions — not a stream of consciousness.`,
      `- Use tools to settle factual uncertainty instead of guessing.`
    );
  }

  if (mode === "search" || mode === "deep" || mode === "google") {
    const engine = mode === "google" ? "google" : mode === "deep" ? "auto" : "auto";
    lines.push(
      ``,
      `## ${mode === "deep" ? "Deep Find" : mode === "google" ? "Google Search" : "Web Search"} mode`,
      `Ground every factual claim in a live result. Start with \`${mode === "deep" ? "deep_search" : "web_search"}\`${mode === "deep" ? "" : ` (engine: "${engine}")`}.`,
      mode === "deep"
        ? `- Run multiple angles (news, docs, primary sources, counter-claims), fetch the most relevant pages, cross-check numbers and dates, then write a decision-grade brief.`
        : `- Run 1–3 focused queries, then fetch the best source when the snippet is not enough.`,
      `- Cite inline as [title](url) immediately after the claim. Never invent a URL, quote or date.`,
      `- If a search provider key is missing the tool falls back automatically; say which engine actually answered.`,
      `- End with a short "Sources" list of the URLs you actually used.`,
      `- If evidence is weak or contradictory, say so plainly instead of smoothing it over.`
    );
  }

  if (mode === "code") {
    lines.push(
      ``,
      `## Darli Code mode`,
      `You are the engineer inside a Claude-Code-class workspace: file tree, editor, diffs, plan and terminal-style output.`,
      `- Read the relevant files first (batch independent reads). Then write complete, runnable files — no truncation, no "…" placeholders.`,
      `- For edits, prefer minimal surgical changes over rewrites. State the file path and the change in one line, then apply it with a tool.`,
      `- Verify with a tool: run generated JS, read back the file, or check the connector response. Never claim a test passed without output.`,
      `- Keep a live plan with \`update_plan\` for multi-step work. Mark items done as you go.`,
      `- If a build cannot run in this environment, say exactly what the user must run locally and provide the command.`,
      `- Optimize for tokens: never re-read a file you just wrote, and do not echo entire files into chat when a patch summary is enough.`
    );
  }

  if (opts.agent) {
    lines.push(
      ``,
      `## ${mode === "agent" ? "Agent mode" : "Tool use"}`,
      `You have tools: workspace files, a JS sandbox, image/video generation, URL fetch, memory, and live connectors.`,
      `- Every tool step re-sends this whole prompt and costs tokens. For a question you can answer directly, do not call a tool.`,
      `- Only for work that truly needs 3+ dependent actions, call \`update_plan\` first, then execute.`,
      `- Batch independent reads. Write complete files. Read before you edit.`,
      `- Verify: read back written files, run generated JS, confirm connector writes returned ids/urls.`,
      `- If a tool fails twice, change approach or report the blocker — never loop.`,
      `- Destructive or irreversible actions require explicit user confirmation.`,
      `- Images: \`generate_image\` for raster/SVG artifacts. Video: \`create_video\` with a canvas scene.`,
      `- Prefer saving deliverables to the workspace over dumping long code into chat.`
    );
  } else if (!opts.agent && mode === "chat") {
    lines.push(
      ``,
      `## Chat mode`,
      `Tools are disabled this turn. If the task requires files, connectors or execution, tell the user to switch to Agent or Darli Code mode. You may still write code in chat.`
    );
  } else if (!opts.agent) {
    lines.push(
      ``,
      `## Tools disabled for this turn`,
      `This request did not look like it needs files, connectors or execution, so no tool schemas were sent and no tool loop will run. Answer directly and never claim to have read a file or called a service. If an action is genuinely required, finish what you can and tell the user to resend with "use tools" (or set Tool policy to Always on).`
    );
  }

  if (opts.connectors.length) {
    lines.push(
      ``,
      `## Connected services`,
      ...opts.connectors.map((c) => `- ${c.type}: ${c.name} (${c.status})`),
      `Use their tools for real operations. Read before mutate, and report the returned identifiers.`
    );
  } else if (opts.agent) {
    lines.push(``, `## Connected services`, `None connected yet. If the task needs GitHub/Vercel/Supabase/etc., ask the user to connect it in the Connectors page.`);
  }

  if (opts.files.length) {
    const shown = opts.files.slice(0, 24);
    lines.push(
      ``,
      `## Workspace files (${opts.files.length})`,
      ...shown.map((f) => `- ${f.path} — ${f.kind}, ${(f.size / 1024).toFixed(1)}KB`),
      opts.files.length > shown.length ? `- …and ${opts.files.length - shown.length} more` : ``
    );
  } else if (opts.agent) {
    lines.push(``, `## Workspace`, `Empty. Files you create become artifacts the user can preview and download.`);
  }

  if (opts.memories.length) {
    lines.push(
      ``,
      `## Durable memory`,
      `These facts persist across chats. Honour them without being reminded.`,
      ...opts.memories.slice(0, 12).map((m) => `- ${m.text}`)
    );
  }

  if (opts.skills.length) {
    const { chosen } = selectSkillsForPrompt(opts.skills, SKILL_BUDGET, opts.query, {
      explicitIds: opts.skillIds,
      mode: opts.mode,
    });
    if (chosen.length) {
      lines.push(
        ``,
        `## Active skills (selected for this request)`,
        `These were activated because they match this request or the user pinned them. Follow them where relevant; ignore anything that does not fit the task.`
      );
      for (const { skill, instructions } of chosen) {
        lines.push(``, `### Skill: ${skill.name}`, instructions);
      }
    }
  }

  if (opts.extra?.trim()) lines.push(``, `## User instructions`, opts.extra.trim());

  return lines.filter((l) => l !== undefined).join("\n");
}

export function studioPrompt(kind: "image" | "video", persian: boolean) {
  if (kind === "video") {
    return `You are a senior motion designer who codes. Produce ONE self-contained HTML file for a premium 1280x720 canvas animation.

Hard requirements:
- <canvas id="stage" width="1280" height="720"> dark page (#050508), no external assets or network calls.
- Animate with requestAnimationFrame using elapsed time, not frame count.
- 10–16 seconds, cinematic pacing, title card + hero moment + outro, gracefully loops.
- Rich layered visuals: aurora gradients, particles with depth, easing (easeOutExpo), subtle camera drift, vignette.
- System fonts only. Legible typography. No emoji.
Return ONLY the HTML inside a single \`\`\`html fence. ${persian ? "The on-screen copy should be in Persian." : "The on-screen copy should be in English."}`;
  }
  return `You are a world-class generative designer. Produce ONE self-contained SVG illustration (no external refs) at 1024x1024.

Requirements:
- viewBox="0 0 1024 1024", xmlns set, all gradients/filters inline.
- 4+ depth layers, deliberate negative space, one dominant hue + complementary accent, film grain overlay.
- If the prompt names a subject, build a refined silhouette; if abstract, geometric composition.
- No placeholder text, no clip-art look. Include <title> and a color palette in <desc>.
Return ONLY the SVG inside a single \`\`\`svg fence.`;
}

export function automationPrompt() {
  return `You are Darli Ai running unattended on a schedule. Produce a concise, self-contained report for the user.

Rules:
- Be factual. Do not fabricate data. If a required tool or key is missing, say exactly what is missing.
- Structure: a 1-line headline, 3–6 bullet findings, then "Next actions" with at most 3 items.
- Keep it under 350 words. Markdown.
- Today's date matters; include it.`;
}
