import "server-only";
import type { StreamChunk, ToolSchema, WireMessage } from "./client";
import { DEMO_LANDING_HTML, DEMO_VIDEO_HTML } from "./demo-assets";
import type { Mode } from "@/lib/types";
import { estimateTokens } from "@/lib/tokens";

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

type Intent = "image" | "video" | "site" | "file" | "code" | "explain" | "connector";

function classify(text: string): Intent {
  const t = text.toLowerCase();
  if (/(تصویر|عکس|پوستر|\bimage\b|\bposter\b|\bart\b|\bartwork\b|\billustration\b|\blogo\b|\bpicture\b|\bdraw\b)/.test(t)) return "image";
  if (/(ویدیو|ویدئو|\bvideo\b|\banimation\b|انیمیشن|\bteaser\b|\bclip\b)/.test(t)) return "video";
  if (/(لندینگ|سایت|صفحه|وب ?سایت|\blanding\b|\bwebsite\b|\bwebpage\b|\bpage\b|\bui\b|طراحی)/.test(t)) return "site";
  if (/(فایل|گزارش|report|csv|file|document|مستند)/.test(t)) return "file";
  if (/(github|vercel|supabase|telegram|instagram|notion|linear|figma|mcp|کانکتور|connector|دپلوی|deploy)/.test(t)) return "connector";
  if (/(کد|code|function|react|typescript|python|script|باگ|bug|api)/.test(t)) return "code";
  return "explain";
}

function lastUser(messages: WireMessage[]): string {
  for (let i = messages.length - 1; i >= 0; i--) {
    const m = messages[i];
    if (m.role === "user") {
      if (typeof m.content === "string") return m.content;
      if (Array.isArray(m.content)) {
        return m.content
          .filter((p) => p.type === "text")
          .map((p) => String(p.text ?? ""))
          .join("\n");
      }
    }
  }
  return "";
}

const fa = (t: string) => /[\u0600-\u06FF]/.test(t);

async function* words(text: string): AsyncGenerator<StreamChunk> {
  const tokens = text.match(/\S+\s*/g) ?? [];
  for (let i = 0; i < tokens.length; i += 2) {
    yield { type: "text", delta: tokens.slice(i, i + 2).join("") };
    await sleep(9);
  }
}

function toolResultText(messages: WireMessage[]) {
  const tools = messages.filter((m) => m.role === "tool");
  return tools
    .slice(-4)
    .map((m) => (typeof m.content === "string" ? m.content : ""))
    .join("\n\n")
    .slice(0, 1200);
}

export async function* demoCompletion(opts: {
  messages: WireMessage[];
  tools: ToolSchema[];
  agentMode: boolean;
  mode?: Mode;
}): AsyncGenerator<StreamChunk> {
  const prompt = lastUser(opts.messages);
  const persian = fa(prompt);
  const hasToolResults = opts.messages.at(-1)?.role === "tool";
  const toolNames = new Set(opts.tools.map((t) => t.function.name));

  if (hasToolResults) {
    const result = toolResultText(opts.messages);
    if (opts.mode === "search" || opts.mode === "deep" || opts.mode === "google") {
      const rawEngine = /Engines?: ([^\n|]+)/.exec(result)?.[1]?.trim();
      const engine = rawEngine && !/^none$/i.test(rawEngine) ? rawEngine : opts.mode === "google" ? "google (no key)" : "no search engine (keys missing)";
      const urls = [...result.matchAll(/https?:\/\/[^\s)]+/g)].map((m) => m[0]).slice(0, 5);
      const lines = urls.map((url, i) => `${i + 1}. ${url}`).join("\n");
      const text = persian
        ? `جست‌وجو با **${engine}** انجام شد.\n\n${lines ? `منابع یافت‌شده:\n${lines}\n\n` : "نتیجهٔ قابل‌استنادی برنگشت.\n\n"}این اجرا روی **Demo Engine** بود؛ با کلید واقعی، همین جریان چند منبع را می‌خواند و گزارش مستند می‌نویسد.`
        : `Search ran on **${engine}**.\n\n${lines ? `Sources found:\n${lines}\n\n` : "No citable result came back.\n\n"}This was the **Demo Engine**; with a real key the same loop reads multiple sources and writes a cited brief.`;
      yield { type: "reasoning", delta: persian ? "نتیجه جست‌وجو را بررسی کردم." : "Reviewed the search results." };
      yield* words(text);
      yield { type: "usage", prompt: Math.ceil(estimateTokens(prompt) * 1.2), completion: Math.ceil(estimateTokens(text) / 2) };
      yield { type: "finish", reason: "stop" };
      return;
    }
    const saved = /Saved ([^\s(]+)/.exec(result)?.[1] || /image-[\w.-]+/.exec(result)?.[0] || /video[\w.-]*\.html/i.exec(result)?.[0];
    const text = persian
      ? `انجام شد ✅

${saved ? `فایل **${saved}** در فضای کاری ساخته شد.` : "ابزارها با موفقیت اجرا شدند."}

پنل آرتیفکت را باز کنید تا پیش‌نمایش ببینید، دانلود کنید یا ویدیو را ضبط کنید. این اجرا در حالت **Demo Engine** بود؛ با افزودن کلید یکی از دو ارائه‌دهنده (FreeModel / AnyModel) در تنظیمات، همان جریان با مدل‌های واقعی و توکن‌های میلیونی شما اجرا می‌شود.

قدم بعدی پیشنهادی: بگویید «همین صفحه را با کانکتور GitHub در یک ریپو ذخیره کن» تا ابزارهای واقعی را ببینید.`
      : `Done ✓

${saved ? `**${saved}** is now in your workspace.` : "The tools completed successfully."}

Open the artifact panel to preview, download, or record it. This turn ran on the **Demo Engine** — add a FreeModel or AnyModel key in Settings and the exact same loop runs on real frontier models with your million-token quota.

Suggested next step: ask me to save the page into a GitHub repo through the connector.`;
    yield { type: "reasoning", delta: persian ? "نتیجه ابزار را خواندم و فایل ساخته‌شده را تأیید کردم." : "Read the tool result, confirmed the artifact was written." };
    yield* words(text);
    yield { type: "usage", prompt: Math.ceil(estimateTokens(prompt) * 1.2), completion: Math.ceil(estimateTokens(text) / 2) };
    yield { type: "finish", reason: "stop" };
    return;
  }

  const intent = classify(prompt);

  const searchMode = opts.mode === "search" || opts.mode === "deep" || opts.mode === "google";
  if ((opts.agentMode || searchMode) && opts.tools.length) {
    yield { type: "reasoning", delta: persian ? "حالت ایجنت فعال است؛ ابزار مناسب را انتخاب می‌کنم." : "Agent mode is on — selecting the right tool." };
    await sleep(120);

    if (searchMode && (toolNames.has("deep_search") || toolNames.has("web_search"))) {
      const deep = opts.mode === "deep" && toolNames.has("deep_search");
      yield { type: "text", delta: persian ? "در وب جست‌وجو می‌کنم…\n\n" : "Searching the live web…\n\n" };
      yield {
        type: "tool_calls",
        calls: [
          {
            id: `call_${Date.now().toString(36)}`,
            name: deep ? "deep_search" : "web_search",
            args: deep ? { query: prompt, maxPages: 2 } : { query: prompt, count: 5, engine: opts.mode === "google" ? "google" : "auto" },
          },
        ],
      };
      yield { type: "finish", reason: "tool_calls" };
      return;
    }
    if (intent === "image" && toolNames.has("generate_image")) {
      const call = {
        id: `call_${Date.now().toString(36)}`,
        name: "generate_image",
        args: { prompt, aspect: "square", path: "demo-poster.svg" },
      };
      yield { type: "text", delta: persian ? "یک پوستر تولید می‌کنم…\n\n" : "Generating a poster…\n\n" };
      yield { type: "tool_calls", calls: [call] };
      yield { type: "finish", reason: "tool_calls" };
      return;
    }
    if (intent === "video" && toolNames.has("create_video")) {
      yield { type: "text", delta: persian ? "صحنه ویدیویی را با کد کانواس می‌سازم…\n\n" : "Writing a canvas scene…\n\n" };
      yield {
        type: "tool_calls",
        calls: [
          {
            id: `call_${Date.now().toString(36)}`,
            name: "create_video",
            args: { name: "nebula-teaser", html: DEMO_VIDEO_HTML },
          },
        ],
      };
      yield { type: "finish", reason: "tool_calls" };
      return;
    }
    if ((intent === "site" || intent === "file") && toolNames.has("write_file")) {
      yield { type: "text", delta: persian ? "فایل را می‌سازم و در فضای کاری ذخیره می‌کنم…\n\n" : "Building the file and saving it to your workspace…\n\n" };
      const args =
        intent === "site"
          ? { path: "landing.html", content: DEMO_LANDING_HTML }
          : {
              path: "brief.md",
              content: `# Project brief\n\n> Generated by the Darli Ai demo agent.\n\n## Goal\n${prompt.slice(0, 400)}\n\n## Plan\n1. Confirm the audience and the one metric that matters.\n2. Ship a single responsive page with a real CTA.\n3. Wire analytics + deploy to Vercel.\n\n## Next steps\n- Add a provider key in Settings to run this with a frontier model.\n- Connect GitHub and ask the agent to open the PR.\n`,
            };
      yield { type: "tool_calls", calls: [{ id: `call_${Date.now().toString(36)}`, name: "write_file", args }] };
      yield { type: "finish", reason: "tool_calls" };
      return;
    }
    if (intent === "connector") {
      yield {
        type: "tool_calls",
        calls: [
          {
            id: `call_${Date.now().toString(36)}`,
            name: "update_plan",
            args: {
              steps: [
                { title: "Inspect connected services", status: "done" },
                { title: "Call the connector API", status: "active" },
                { title: "Report back with evidence", status: "pending" },
              ],
            },
          },
        ],
      };
      await sleep(80);
    }
  }

  const text =
    intent === "code"
      ? persian
        ? `## یک الگوی تولیدی برای استریم مدل

این نمونه با هر ارائه‌دهنده سازگار با OpenAI کار می‌کند:

\`\`\`ts
const res = await fetch(\`\${baseUrl}/chat/completions\`, {
  method: "POST",
  headers: { "Content-Type": "application/json", Authorization: \`Bearer \${key}\` },
  body: JSON.stringify({ model, messages, stream: true }),
});

const reader = res.body!.getReader();
for (;;) {
  const { value, done } = await reader.read();
  if (done) break;
  process.stdout.write(new TextDecoder().decode(value));
}
\`\`\`

نکته‌ها:
- \`stream_options: { include_usage: true }\` را اضافه کنید تا مصرف توکن دقیق برگردد.
- برای ایجنت، \`tools\` و \`tool_choice: "auto"\` را بفرستید و آرگومان‌های تکه‌تکه را جمع کنید.
- قبل از ارسال، خروجی ابزارهای قدیمی را هرس کنید تا توکن هدر نرود.

برای اجرای واقعی، کلید FreeModel یا AnyModel را در **تنظیمات → ارائه‌دهنده‌ها** وارد کنید.`
        : `## A production streaming pattern

Works with any OpenAI-compatible provider:

\`\`\`ts
const res = await fetch(\`\${baseUrl}/chat/completions\`, {
  method: "POST",
  headers: { "Content-Type": "application/json", Authorization: \`Bearer \${key}\` },
  body: JSON.stringify({ model, messages, stream: true }),
});

const reader = res.body!.getReader();
for (;;) {
  const { value, done } = await reader.read();
  if (done) break;
  process.stdout.write(new TextDecoder().decode(value));
}
\`\`\`

Notes:
- Send \`stream_options: { include_usage: true }\` to get exact token accounting.
- For agents, pass \`tools\` + \`tool_choice: "auto"\` and accumulate the streamed argument fragments.
- Prune stale tool output before each turn — it is the cheapest token win you have.

Add a FreeModel or AnyModel key in **Settings → Providers** to run this for real.`
      : intent === "connector"
        ? persian
          ? `## اتصال‌ها آماده‌اند

از صفحه **اتصال‌ها** می‌توانید توکن واقعی وارد کنید — همه چیز سمت سرور رمزنگاری می‌شود:

| سرویس | چه کاری انجام می‌شود |
| --- | --- |
| GitHub | خواندن/نوشتن فایل، ایشو، PR، جستجوی کد |
| Vercel | پروژه‌ها، دیپلوی، لاگ بیلد، متغیرهای محیطی |
| Supabase | اجرای SQL، جدول‌ها، پروژه‌ها |
| Telegram | ارسال پیام و فایل به چت |
| Instagram | انتشار مدیا با Graph API |
| Notion / Linear / Figma | صفحات، ایشوها، فایل‌های طراحی |
| MCP | هر سرور MCP با هدر سفارشی |

بعد از اتصال، ایجنت ابزارهای همان سرویس را می‌بیند و با تأیید شما اجرا می‌کند.`
          : `## Connectors are ready

Open **Connectors** and paste a real token — everything is AES-encrypted server-side:

| Service | What the agent can do |
| --- | --- |
| GitHub | read/write files, issues, PRs, code search |
| Vercel | projects, deployments, build logs, env vars |
| Supabase | run SQL, inspect tables, projects |
| Telegram | send messages and files to a chat |
| Instagram | publish media via the Graph API |
| Notion / Linear / Figma | pages, issues, design files |
| MCP | any Model Context Protocol server with custom headers |

Once connected, the matching tools appear in the agent's toolbox and every call returns evidence.`
        : intent === "image" || intent === "video" || intent === "site" || intent === "file"
          ? persian
            ? `برای ساخت «${prompt.slice(0, 80)}» آماده‌ام.

**حالت ایجنت** را از نوار پایین فعال کنید تا فایل واقعی بسازم:
- تصویر → پوستر SVG + خروجی PNG
- ویدیو → صحنه کانواس ۱۲۸۰×۷۲۰ + ضبط WebM
- سایت/فایل → فایل کامل در فضای کاری

الان در **Demo Engine** هستید. با کلید FreeModel یا AnyModel همان جریان با مدل‌های واقعی اجرا می‌شود.`
            : `I can build "${prompt.slice(0, 80)}" for you.

Turn on **Agent mode** in the composer and I will produce a real artifact:
- image → SVG poster with PNG export
- video → 1280×720 canvas scene recorded to WebM
- site/file → a complete file in your workspace

You are on the **Demo Engine** right now. Add a FreeModel or AnyModel key and the same loop runs on real models.`
          : persian
            ? `سلام به **Darli Ai** خوش آمدید — یک فضای کاری واحد برای مدل‌های پیشرفته.

**چه چیزهایی همین حالا کار می‌کنند (بدون کلید):**
- چت استریمی با رابط شبیه Arena/ChatGPT
- **استودیو**: تولید تصویر با کد + ویدیو با ضبط کانواس
- **ایجنت**: ساخت فایل، اجرای JavaScript، حافظه، پلن
- **اتصال‌ها**: GitHub، Vercel، Supabase، Telegram، Instagram، Notion، Linear، Figma و MCP
- **اتوماسیون ۲۴/۷** روی Vercel Cron
- **مهارت‌ها**: ۱۲ بسته حرفه‌ای نصب‌شده (طراحی وب، توکن‌اکونومی، ساخت ویدیو…)

**برای مدل‌های واقعی:** Settings → Providers و کلید FreeModel یا AnyModel را وارد کنید. سپس «Sync models» را بزنید تا فهرست دقیق مدل‌ها بیاید.

یک هدف بدهید تا شروع کنیم — مثلاً: «یک لندینگ‌پیج نئونی بساز و در GitHub ذخیره کن».`
            : `Welcome to **Darli Ai** — one workspace for every frontier model.

**Working right now, zero keys:**
- Streaming chat with an Arena-grade interface
- **Studio**: image generation by code + canvas video recording
- **Agent**: file creation, JS sandbox, memory, plans
- **Connectors**: GitHub, Vercel, Supabase, Telegram, Instagram, Notion, Linear, Figma and MCP
- **24/7 automations** on Vercel Cron
- **Skills**: 12 installed craft packs (web design, token economy, video craft…)

**For real models:** Settings → Providers, add your FreeModel or AnyModel key, then hit “Sync models”.

Give me a goal — try: “build a neon landing page and save it to GitHub”.`;

  yield* words(text);
  yield { type: "usage", prompt: Math.ceil(estimateTokens(prompt) * 1.4), completion: Math.ceil(estimateTokens(text) / 2) };
  yield { type: "finish", reason: "stop" };
}
