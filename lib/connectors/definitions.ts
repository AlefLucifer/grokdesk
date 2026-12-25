import type { ConnectorDefinition } from "@/lib/types";

export const CONNECTORS: ConnectorDefinition[] = [
  {
    type: "github",
    name: "GitHub",
    tagline: "Repos, files, issues, pull requests, code search",
    docs: "https://github.com/settings/tokens",
    color: "#e6edf3",
    fields: [
      { key: "token", label: "Personal access token", placeholder: "ghp_…", secret: true, hint: "Fine-grained token with repo + read:user" },
      { key: "baseUrl", label: "API base (optional)", placeholder: "https://api.github.com", optional: true, hint: "Set for GitHub Enterprise" },
      { key: "owner", label: "Default owner (optional)", placeholder: "AlefLucifer", optional: true },
      { key: "repo", label: "Default repo (optional)", placeholder: "grokdesk", optional: true },
    ],
    capabilities: ["read/write files", "issues", "pull requests", "search", "actions", "releases"],
  },
  {
    type: "vercel",
    name: "Vercel",
    tagline: "Projects, deployments, env vars, logs",
    docs: "https://vercel.com/account/tokens",
    color: "#ffffff",
    fields: [
      { key: "token", label: "Access token", placeholder: "vercel_…", secret: true, hint: "Account → Settings → Tokens" },
      { key: "teamId", label: "Team ID (optional)", placeholder: "team_…", optional: true },
    ],
    capabilities: ["projects", "deployments", "build logs", "env vars", "domains", "redeploy"],
  },
  {
    type: "supabase",
    name: "Supabase",
    tagline: "Projects, SQL, tables, storage",
    docs: "https://supabase.com/dashboard/account/tokens",
    color: "#3ecf8e",
    fields: [
      { key: "token", label: "Personal access token", placeholder: "sbp_…", secret: true, hint: "Management API — lets the agent run SQL" },
      { key: "projectRef", label: "Default project ref (optional)", placeholder: "abcdefghijklmnop", optional: true },
      { key: "anonKey", label: "Service role key (optional)", placeholder: "eyJ…", secret: true, optional: true, hint: "Enables PostgREST table access" },
    ],
    capabilities: ["run SQL", "list tables", "project info", "storage", "edge functions"],
  },
  {
    type: "telegram",
    name: "Telegram",
    tagline: "Send messages, media, read updates",
    docs: "https://core.telegram.org/bots#botfather",
    color: "#2aabee",
    fields: [
      { key: "token", label: "Bot token", placeholder: "123456:ABC-DEF…", secret: true, hint: "Create a bot with @BotFather" },
      { key: "chatId", label: "Default chat ID (optional)", placeholder: "-1001234567890", optional: true },
    ],
    capabilities: ["send messages", "photos", "documents", "get updates", "chat info"],
  },
  {
    type: "instagram",
    name: "Instagram",
    tagline: "Publish media via the Graph API",
    docs: "https://developers.facebook.com/docs/instagram-api",
    color: "#e1306c",
    fields: [
      { key: "token", label: "Long-lived access token", placeholder: "EAAG…", secret: true },
      { key: "igUserId", label: "Instagram business user ID", placeholder: "17841400000000000", hint: "Required to publish" },
      { key: "pageId", label: "Facebook page ID (optional)", placeholder: "100000000000000", optional: true },
    ],
    capabilities: ["profile", "media list", "create container", "publish", "insights"],
  },
  {
    type: "notion",
    name: "Notion",
    tagline: "Pages, databases, search",
    docs: "https://www.notion.so/my-integrations",
    color: "#ffffff",
    fields: [{ key: "token", label: "Integration token", placeholder: "ntn_…", secret: true, hint: "Share the target page with your integration" }],
    capabilities: ["search", "read pages", "query databases", "create pages", "append blocks"],
  },
  {
    type: "linear",
    name: "Linear",
    tagline: "Issues, projects, teams",
    docs: "https://linear.app/settings/api",
    color: "#5e6ad2",
    fields: [{ key: "token", label: "API key", placeholder: "lin_api_…", secret: true }],
    capabilities: ["GraphQL", "issues", "projects", "teams", "comments"],
  },
  {
    type: "figma",
    name: "Figma",
    tagline: "Files, frames, design tokens",
    docs: "https://www.figma.com/developers/api#access-tokens",
    color: "#f24e1e",
    fields: [{ key: "token", label: "Personal access token", placeholder: "figd_…", secret: true }],
    capabilities: ["file tree", "node export", "comments", "variables"],
  },
  {
    type: "mcp",
    name: "MCP server",
    tagline: "Any Model Context Protocol server",
    docs: "https://modelcontextprotocol.io",
    color: "#8b5cf6",
    fields: [
      { key: "url", label: "MCP endpoint URL", placeholder: "https://your-server.com/mcp" },
      { key: "headers", label: "Headers (JSON, optional)", placeholder: "{\"Authorization\":\"Bearer …\"}", secret: true, optional: true },
    ],
    capabilities: ["tools/list", "tools/call", "streamable HTTP", "custom headers"],
  },
];

export function connectorDef(type: string) {
  return CONNECTORS.find((c) => c.type === type);
}
