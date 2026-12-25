import "server-only";
import { assertPublicUrl } from "@/lib/connectors/http";
import { truncate } from "@/lib/utils";

export interface SearchResult {
  title: string;
  url: string;
  snippet: string;
}

export interface SearchResponse {
  engine: string;
  query: string;
  answer?: string;
  results: SearchResult[];
  note?: string;
}

export type SearchEngine = "auto" | "google" | "tavily" | "serper" | "ddg";

function decodeEntities(input: string) {
  return input
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"')
    .replace(/&#0?39;/g, "'")
    .replace(/&#x27;/gi, "'")
    .replace(/&apos;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ")
    .replace(/&#(\d+);/g, (_, n) => String.fromCharCode(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCharCode(parseInt(n, 16)))
    .replace(/\s+/g, " ")
    .trim();
}

function stripTags(html: string) {
  return decodeEntities(html.replace(/<script[\s\S]*?<\/script>/gi, " ").replace(/<style[\s\S]*?<\/style>/gi, " ").replace(/<[^>]+>/g, " "));
}

function googleConfigured() {
  return Boolean(process.env.GOOGLE_API_KEY && process.env.GOOGLE_CSE_ID);
}

export function searchEnginesAvailable() {
  return {
    google: googleConfigured(),
    serper: Boolean(process.env.SERPER_API_KEY),
    tavily: Boolean(process.env.TAVILY_API_KEY),
    ddg: true,
  };
}

async function googleSearch(query: string, count: number): Promise<SearchResponse> {
  const key = process.env.GOOGLE_API_KEY;
  const cx = process.env.GOOGLE_CSE_ID;
  if (!key || !cx) throw new Error("Google Search needs GOOGLE_API_KEY and GOOGLE_CSE_ID");
  const url = `https://www.googleapis.com/customsearch/v1?key=${encodeURIComponent(key)}&cx=${encodeURIComponent(cx)}&q=${encodeURIComponent(query)}&num=${Math.min(10, count)}`;
  const res = await fetch(url, { signal: AbortSignal.timeout(20000), cache: "no-store" });
  if (!res.ok) throw new Error(`Google Search returned ${res.status}`);
  const data = (await res.json()) as { items?: { title: string; link: string; snippet?: string }[] };
  return {
    engine: "google",
    query,
    results: (data.items || []).map((item) => ({ title: item.title, url: item.link, snippet: stripTags(item.snippet || "") })),
  };
}

async function serperSearch(query: string, count: number): Promise<SearchResponse> {
  const key = process.env.SERPER_API_KEY;
  if (!key) throw new Error("Serper needs SERPER_API_KEY");
  const res = await fetch("https://google.serper.dev/search", {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-API-KEY": key },
    body: JSON.stringify({ q: query, num: Math.min(10, count) }),
    signal: AbortSignal.timeout(20000),
    cache: "no-store",
  });
  if (!res.ok) throw new Error(`Serper returned ${res.status}`);
  const data = (await res.json()) as {
    answerBox?: { answer?: string; snippet?: string };
    organic?: { title: string; link: string; snippet?: string }[];
  };
  return {
    engine: "serper",
    query,
    answer: data.answerBox?.answer || data.answerBox?.snippet,
    results: (data.organic || []).map((r) => ({ title: r.title, url: r.link, snippet: stripTags(r.snippet || "") })),
  };
}

async function tavilySearch(query: string, count: number): Promise<SearchResponse> {
  const key = process.env.TAVILY_API_KEY;
  if (!key) throw new Error("Tavily needs TAVILY_API_KEY");
  const res = await fetch("https://api.tavily.com/search", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ api_key: key, query, max_results: Math.min(10, count), search_depth: "advanced", include_answer: true }),
    signal: AbortSignal.timeout(25000),
    cache: "no-store",
  });
  if (!res.ok) throw new Error(`Tavily returned ${res.status}`);
  const data = (await res.json()) as { answer?: string; results?: { title: string; url: string; content: string }[] };
  return {
    engine: "tavily",
    query,
    answer: data.answer,
    results: (data.results || []).map((r) => ({ title: r.title, url: r.url, snippet: stripTags(r.content || "") })),
  };
}

function parseDdg(html: string, query: string): SearchResponse {
  const out: SearchResult[] = [];
  const blocks = html.split(/<div[^>]+class="[^"]*result__body/i).slice(1);
  for (const block of blocks) {
    const link = /<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/i.exec(block);
    if (!link) continue;
    let href = decodeEntities(link[1]);
    if (href.startsWith("//")) href = `https:${href}`;
    try {
      const parsed = new URL(href, "https://duckduckgo.com");
      const uddg = parsed.searchParams.get("uddg");
      if (uddg) href = uddg;
    } catch {
      continue;
    }
    const snippet =
      /<a[^>]*class="[^"]*result__snippet[^"]*"[^>]*>([\s\S]*?)<\/a>/i.exec(block)?.[1] ||
      /<div[^>]*class="[^"]*result__snippet[^"]*"[^>]*>([\s\S]*?)<\/div>/i.exec(block)?.[1] ||
      "";
    out.push({ title: stripTags(link[2]), url: href, snippet: stripTags(snippet) });
  }
  return { engine: "duckduckgo", query, results: out.slice(0, 10) };
}

async function ddgSearch(query: string, count: number): Promise<SearchResponse> {
  const attempts = [
    `https://html.duckduckgo.com/html/?q=${encodeURIComponent(query)}`,
    `https://lite.duckduckgo.com/lite/?q=${encodeURIComponent(query)}`,
  ];
  for (const url of attempts) {
    try {
      const res = await fetch(url, {
        headers: {
          "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36",
          Accept: "text/html,application/xhtml+xml",
        },
        signal: AbortSignal.timeout(18000),
        cache: "no-store",
      });
      if (!res.ok) continue;
      const html = await res.text();
      const parsed = parseDdg(html, query);
      if (parsed.results.length) return { ...parsed, results: parsed.results.slice(0, count) };
      // Lite markup
      if (html) {
        const lite = [...html.matchAll(/<a[^>]+href="(https?:\/\/[^"]+)"[^>]*>([\s\S]*?)<\/a>/gi)]
          .filter((m) => !/duckduckgo\.com/.test(m[1]))
          .slice(0, count)
          .map((m) => ({ title: stripTags(m[2]), url: m[1], snippet: "" }));
        if (lite.length) return { engine: "duckduckgo", query, results: lite };
      }
    } catch {
      /* try next */
    }
  }
  return { engine: "duckduckgo", query, results: [], note: "DuckDuckGo returned no parseable results." };
}

export async function searchWeb(opts: { query: string; count?: number; engine?: SearchEngine | string }): Promise<SearchResponse> {
  const query = opts.query.trim();
  if (!query) return { engine: "none", query, results: [], note: "Empty query." };
  const count = Math.max(1, Math.min(10, opts.count || 6));
  const requested = (opts.engine || "auto") as SearchEngine;
  const notes: string[] = [];

  const run = async (engine: SearchEngine): Promise<SearchResponse | null> => {
    try {
      if (engine === "google") return await googleSearch(query, count);
      if (engine === "serper") return await serperSearch(query, count);
      if (engine === "tavily") return await tavilySearch(query, count);
      if (engine === "ddg") return await ddgSearch(query, count);
    } catch (err) {
      notes.push(`${engine}: ${(err as Error).message}`);
    }
    return null;
  };

  if (requested !== "auto") {
    const direct = await run(requested);
    if (direct && direct.results.length) return { ...direct, note: notes.join(" · ") || undefined };
  }

  const order: SearchEngine[] = requested === "google" ? ["serper", "tavily", "ddg"] : ["tavily", "serper", "google", "ddg"];
  for (const engine of order) {
    const result = await run(engine);
    if (result && result.results.length) {
      return { ...result, note: notes.length ? `Fell back from ${requested}. ${notes.join(" · ")}` : undefined };
    }
  }
  return { engine: "none", query, results: [], note: notes.join(" · ") || "No search provider available." };
}

export async function fetchReadable(url: string, maxChars = 6000): Promise<{ url: string; title: string; text: string; status: number }> {
  const safe = await assertPublicUrl(url, process.env.ALLOW_INSECURE_FETCH === "1");
  const res = await fetch(safe, {
    headers: { "User-Agent": "Darli Ai/1.0 (research)", Accept: "text/html,application/json,text/plain,*/*" },
    signal: AbortSignal.timeout(20000),
    cache: "no-store",
  });
  const raw = (await res.text()).slice(0, 120_000);
  const isJson = (res.headers.get("content-type") || "").includes("json");
  const title = stripTags(/<title[^>]*>([\s\S]*?)<\/title>/i.exec(raw)?.[1] || safe.hostname).slice(0, 140);
  const text = isJson ? raw : stripTags(raw.replace(/<nav[\s\S]*?<\/nav>/gi, " ").replace(/<footer[\s\S]*?<\/footer>/gi, " ").replace(/<header[\s\S]*?<\/header>/gi, " "));
  return { url: safe.toString(), title, text: truncate(text, maxChars), status: res.status };
}

export async function deepSearch(opts: { query: string; maxPages?: number }): Promise<{
  queries: string[];
  results: SearchResult[];
  pages: { url: string; title: string; text: string }[];
  engines: string[];
}> {
  const base = opts.query.trim();
  const query = [
    base,
    `${base} latest news analysis`,
    `${base} documentation primary source`,
    `${base} risks limitations criticism`,
  ];
  const seen = new Map<string, SearchResult>();
  const engines = new Set<string>();
  await Promise.all(
    query.map(async (q) => {
      const found = await searchWeb({ query: q, count: 6, engine: "auto" });
      engines.add(found.engine);
      for (const result of found.results) {
        if (!seen.has(result.url)) seen.set(result.url, result);
      }
    })
  );
  const results = [...seen.values()].slice(0, 16);
  const pick = results.filter((r) => /^https?:\/\//.test(r.url)).slice(0, Math.max(1, Math.min(5, opts.maxPages ?? 3)));
  const pages: { url: string; title: string; text: string }[] = [];
  await Promise.all(
    pick.map(async (result) => {
      try {
        const page = await fetchReadable(result.url, 5000);
        if (page.text.trim().length > 200) pages.push({ url: page.url, title: page.title || result.title, text: page.text });
      } catch {
        /* skip unreadable page */
      }
    })
  );
  return { queries: query, results, pages, engines: [...engines] };
}

export function formatSearchResponse(response: SearchResponse) {
  const lines = response.results.map(
    (r, i) => `${i + 1}. ${r.title}\n   ${r.url}\n   ${truncate(r.snippet, 340)}`
  );
  return [
    `Engine: ${response.engine}${response.note ? ` (${response.note})` : ""}`,
    response.answer ? `Summary: ${response.answer}` : "",
    lines.join("\n\n") || "No results.",
  ]
    .filter(Boolean)
    .join("\n\n");
}
