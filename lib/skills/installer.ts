import "server-only";
import type { Skill } from "@/lib/types";
import { estimateTokens } from "@/lib/tokens";

const API = "https://api.github.com";

function ghHeaders(raw = false) {
  return {
    Accept: raw ? "application/vnd.github.raw+json" : "application/vnd.github+json",
    "X-GitHub-Api-Version": "2022-11-28",
    "User-Agent": "Darli Ai/1.0",
    ...(process.env.GITHUB_TOKEN ? { Authorization: `Bearer ${process.env.GITHUB_TOKEN}` } : {}),
  };
}

export interface RepoRef {
  owner: string;
  repo: string;
  branch?: string;
  path?: string;
}

export function parseRepoInput(input: string): RepoRef {
  const clean = input.trim().replace(/^git@github\.com:/, "").replace(/\.git$/, "").replace(/\/$/, "");
  if (!clean) throw new Error("Enter a GitHub repo or URL");
  const urlMatch = clean.match(/github\.com\/([^/\s]+)\/([^/\s?#]+)(?:\/(?:tree|blob)\/([^/\s]+)(?:\/([^\s?#]+))?)?/);
  if (urlMatch) {
    return {
      owner: urlMatch[1],
      repo: urlMatch[2],
      branch: urlMatch[3],
      path: urlMatch[4] ? decodeURIComponent(urlMatch[4]) : undefined,
    };
  }
  const parts = clean.split("/").filter(Boolean);
  if (parts.length >= 2) return { owner: parts[0], repo: parts[1], path: parts.slice(2).join("/") || undefined };
  throw new Error("Could not parse GitHub repo. Use owner/repo or a github.com URL.");
}

interface TreeEntry {
  path: string;
  type: string;
  size?: number;
}

async function ghFetch(url: string, init: RequestInit) {
  try {
    return await fetch(url, { ...init, cache: "no-store" });
  } catch (err) {
    throw new Error(
      `GitHub is unreachable from this server (${(err as Error).message || "network error"}). Check egress/TLS or set GITHUB_TOKEN.`
    );
  }
}

async function ghJson<T>(path: string): Promise<T> {
  const res = await ghFetch(`${API}${path}`, { headers: ghHeaders() });
  const text = await res.text();
  if (!res.ok) {
    if (res.status === 403 || res.status === 429) throw new Error("GitHub rate limit reached. Add GITHUB_TOKEN to raise it.");
    if (res.status === 404) throw new Error("Repo or path not found (private repos need GITHUB_TOKEN + access).");
    throw new Error(`GitHub ${res.status}: ${text.slice(0, 180)}`);
  }
  return JSON.parse(text) as T;
}

async function ghRaw(path: string): Promise<string> {
  const res = await ghFetch(`${API}${path}`, { headers: ghHeaders(true) });
  if (!res.ok) throw new Error(`GitHub file fetch failed (${res.status})`);
  return res.text();
}

function parseFrontmatter(text: string) {
  const m = text.match(/^---\r?\n([\s\S]*?)\r?\n---\r?\n?/);
  if (!m) return { meta: {} as Record<string, string>, body: text };
  const meta: Record<string, string> = {};
  for (const line of m[1].split(/\r?\n/)) {
    const idx = line.indexOf(":");
    if (idx > 0) {
      const key = line.slice(0, idx).trim().toLowerCase();
      const value = line.slice(idx + 1).trim().replace(/^["']|["']$/g, "");
      if (key && value) meta[key] = value;
    }
  }
  return { meta, body: text.slice(m[0].length) };
}

function slug(s: string) {
  return s.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 48);
}

export async function installFromGitHub(input: string): Promise<{ skills: Skill[]; repo: string; note?: string }> {
  const ref = parseRepoInput(input);
  const meta = await ghJson<{ default_branch: string; full_name: string; description?: string; stargazers_count: number }>(
    `/repos/${ref.owner}/${ref.repo}`
  );
  const branch = ref.branch || meta.default_branch || "main";
  const now = Date.now();

  // direct SKILL.md / file path
  if (ref.path && /\.(md|mdx|txt)$/i.test(ref.path)) {
    const raw = await ghRaw(`/repos/${ref.owner}/${ref.repo}/contents/${ref.path}?ref=${encodeURIComponent(branch)}`);
    const { meta: fm, body } = parseFrontmatter(raw);
    const name = fm.name || ref.path.split("/").pop()!.replace(/\.(md|mdx|txt)$/i, "");
    const skill: Skill = {
      id: `gh-${slug(ref.owner)}-${slug(ref.repo)}-${slug(name)}`,
      name,
      description: fm.description || meta.description || `Imported from ${meta.full_name}`,
      category: fm.category || "Imported",
      tags: (fm.tags || "github, imported").split(",").map((t) => t.trim()).filter(Boolean),
      instructions: body.slice(0, 24000),
      source: `https://github.com/${meta.full_name}/blob/${branch}/${ref.path}`,
      version: fm.version || "1.0.0",
      enabled: true,
      installedAt: now,
      tokens: estimateTokens(body),
    };
    return { skills: [skill], repo: meta.full_name };
  }

  let tree: TreeEntry[] = [];
  try {
    const data = await ghJson<{ tree: TreeEntry[] }>(
      `/repos/${ref.owner}/${ref.repo}/git/trees/${encodeURIComponent(branch)}?recursive=1`
    );
    tree = data.tree.filter((t) => t.type === "blob");
  } catch {
    tree = [];
  }

  const skillFiles = tree
    .filter((t) => /(^|\/)SKILL\.md$/i.test(t.path) || /(^|\/)skills?\/[^/]+\/skill\.md$/i.test(t.path))
    .slice(0, 8);

  const skills: Skill[] = [];
  for (const f of skillFiles) {
    try {
      const raw = await ghRaw(`/repos/${ref.owner}/${ref.repo}/contents/${f.path}?ref=${encodeURIComponent(branch)}`);
      const { meta: fm, body } = parseFrontmatter(raw);
      if (!body.trim()) continue;
      const folder = f.path.split("/").slice(-2)[0] || meta.full_name;
      const name = fm.name || (folder === "SKILL.md" ? meta.full_name.split("/")[1] : folder);
      skills.push({
        id: `gh-${slug(ref.owner)}-${slug(ref.repo)}-${slug(f.path)}`,
        name,
        description: fm.description || meta.description || `Imported from ${meta.full_name}`,
        category: fm.category || "Imported",
        tags: (fm.tags || "github, imported").split(",").map((t) => t.trim()).filter(Boolean),
        instructions: body.slice(0, 24000),
        source: `https://github.com/${meta.full_name}/blob/${branch}/${f.path}`,
        version: fm.version || "1.0.0",
        enabled: true,
        installedAt: now,
        tokens: estimateTokens(body),
      });
    } catch {
      /* skip unreadable file */
    }
  }

  if (skills.length) return { skills, repo: meta.full_name, note: `Installed ${skills.length} skill file(s)` };

  // fallback: treat README as a repo playbook
  let readme = "";
  for (const candidate of ["README.md", "readme.md", "README.mdx", "SKILL.md", "AGENTS.md"]) {
    try {
      readme = await ghRaw(`/repos/${ref.owner}/${ref.repo}/contents/${candidate}?ref=${encodeURIComponent(branch)}`);
      if (readme) break;
    } catch {
      /* try next */
    }
  }
  if (!readme) throw new Error("No SKILL.md or README found in this repo.");

  const name = meta.full_name.split("/")[1];
  const skill: Skill = {
    id: `gh-${slug(ref.owner)}-${slug(ref.repo)}-repo`,
    name,
    description: meta.description || `Repo playbook from ${meta.full_name}`,
    category: "Repo packs",
    tags: ["github", "repo", ref.owner],
    instructions: `# ${meta.full_name}\n\nUpstream: https://github.com/${meta.full_name} · ★ ${meta.stargazers_count}\n\n${readme.slice(0, 22000)}`,
    source: `https://github.com/${meta.full_name}`,
    version: "1.0.0",
    enabled: true,
    installedAt: now,
    tokens: estimateTokens(readme),
  };
  return { skills: [skill], repo: meta.full_name, note: "No SKILL.md found — installed README as a repo playbook." };
}

export interface DiscoveredRepo {
  fullName: string;
  description: string;
  stars: number | null;
  url: string;
  owner: string;
  language?: string;
}

const CURATED: DiscoveredRepo[] = [
  { fullName: "anthropics/skills", description: "Official Agent Skills: documents, data, design and more.", stars: null, url: "https://github.com/anthropics/skills", owner: "anthropics" },
  { fullName: "anthropics/claude-cookbooks", description: "Recipes for tool use, agents, vision and evaluation.", stars: null, url: "https://github.com/anthropics/claude-cookbooks", owner: "anthropics" },
  { fullName: "modelcontextprotocol/servers", description: "Reference MCP servers: files, git, fetch, memory.", stars: null, url: "https://github.com/modelcontextprotocol/servers", owner: "modelcontextprotocol" },
  { fullName: "punkpeye/awesome-mcp-servers", description: "The largest index of MCP servers.", stars: null, url: "https://github.com/punkpeye/awesome-mcp-servers", owner: "punkpeye" },
  { fullName: "Shubhamsaboo/awesome-llm-apps", description: "Production LLM app patterns with agents and RAG.", stars: null, url: "https://github.com/Shubhamsaboo/awesome-llm-apps", owner: "Shubhamsaboo" },
  { fullName: "vercel-labs/agent-skills", description: "Vercel's official agent skills: React, Next.js and product engineering.", stars: 36329, url: "https://github.com/vercel-labs/agent-skills", owner: "vercel-labs" },
  { fullName: "AlefLucifer/awesome-gamedev-agent-skills", description: "82 game-dev skills for Godot, Unity, Phaser, three.js + Game Loop.", stars: null, url: "https://github.com/AlefLucifer/awesome-gamedev-agent-skills", owner: "AlefLucifer" },
  { fullName: "awesome-skills/mobile-app-design", description: "Mobile app UI/UX design skill: iOS, Android, accessibility, React Native.", stars: 123, url: "https://github.com/awesome-skills/mobile-app-design", owner: "awesome-skills" },
  { fullName: "plugin87/ux-ui-agent-skills", description: "26 design-system skills, DTCG tokens, WCAG 2.2 and build gates.", stars: 3348, url: "https://github.com/plugin87/ux-ui-agent-skills", owner: "plugin87" },
  { fullName: "muratcankoylan/Agent-Skills-for-Context-Engineering", description: "Context engineering, token economy and multi-agent architecture skills.", stars: 18572, url: "https://github.com/muratcankoylan/Agent-Skills-for-Context-Engineering", owner: "muratcankoylan" },
  { fullName: "dair-ai/Prompt-Engineering-Guide", description: "Prompting, context engineering and agent guides.", stars: 81005, url: "https://github.com/dair-ai/Prompt-Engineering-Guide", owner: "dair-ai" },
  { fullName: "microsoft/ai-agents-for-beginners", description: "12 lessons on building agentic systems.", stars: null, url: "https://github.com/microsoft/ai-agents-for-beginners", owner: "microsoft" },
];

export async function discoverSkills(query = ""): Promise<{ repos: DiscoveredRepo[]; source: "code" | "github" | "curated"; note?: string }> {
  const q = (query || "agent skills").replace(/[^\p{L}\p{N} _.-]/gu, " ").trim();

  // 1) code search finds repos that actually contain SKILL.md
  if (process.env.GITHUB_TOKEN) {
    try {
      const res = await fetch(`${API}/search/code?q=${encodeURIComponent(`filename:SKILL.md ${q}`)}&per_page=40`, {
        headers: ghHeaders(),
        cache: "no-store",
      });
      if (res.ok) {
        const data = (await res.json()) as {
          items?: { repository: { full_name: string; description: string | null; html_url: string; owner: { login: string } } }[];
        };
        const seen = new Map<string, DiscoveredRepo>();
        for (const item of data.items || []) {
          const repo = item.repository;
          if (!repo || seen.has(repo.full_name)) continue;
          seen.set(repo.full_name, {
            fullName: repo.full_name,
            description: repo.description || "",
            stars: null,
            url: repo.html_url,
            owner: repo.owner.login,
          });
        }
        const shortlist = [...seen.values()].slice(0, 10);
        if (shortlist.length) {
          // enrich with star counts (best effort)
          await Promise.all(
            shortlist.slice(0, 8).map(async (r) => {
              try {
                const meta = await ghJson<{ stargazers_count: number; description: string | null; language: string | null }>(`/repos/${r.fullName}`);
                r.stars = meta.stargazers_count;
                if (meta.description) r.description = meta.description;
                r.language = meta.language || undefined;
              } catch {
                /* keep null */
              }
            })
          );
          shortlist.sort((a, b) => (b.stars ?? -1) - (a.stars ?? -1));
          return { repos: shortlist, source: "code" };
        }
      }
    } catch {
      /* fall through */
    }
  }

  // 2) repository search
  try {
    const url = `${API}/search/repositories?q=${encodeURIComponent(`${q} in:name,description,readme`)}&sort=stars&order=desc&per_page=12`;
    const res = await fetch(url, { headers: ghHeaders(), cache: "no-store" });
    if (!res.ok) throw new Error(String(res.status));
    const data = (await res.json()) as {
      items?: { full_name: string; description: string | null; stargazers_count: number; html_url: string; owner: { login: string }; language: string | null }[];
    };
    const repos = (data.items || []).map((r) => ({
      fullName: r.full_name,
      description: r.description || "",
      stars: r.stargazers_count,
      url: r.html_url,
      owner: r.owner.login,
      language: r.language || undefined,
    }));
    if (!repos.length) throw new Error("empty");
    return { repos, source: "github" };
  } catch (err) {
    return {
      repos: CURATED,
      source: "curated",
      note: `GitHub search unavailable (${(err as Error).message}). Showing curated, verified repos.`,
    };
  }
}
