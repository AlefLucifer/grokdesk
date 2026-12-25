export type Role = "user" | "assistant" | "system" | "tool";

export type ProviderKind = "openai" | "demo";

export type Mode = "chat" | "agent" | "think" | "search" | "deep" | "google" | "code";

export type ModelKind = "chat" | "image" | "video" | "audio";

export interface ModelInfo {
  id: string;
  label?: string;
  context?: number;
  vision?: boolean;
  tools?: boolean;
  reasoning?: boolean;
  kind?: ModelKind;
  pricing?: number;
}

export interface ProviderKeyInfo {
  id: string;
  label: string;
  masked: string;
  source: "stored" | "env" | "legacy";
  enabled: boolean;
  active: boolean;
  usedTokens: number;
  requests: number;
  images: number;
  limitTokens?: number;
  /** Provider-reported remaining quota, when the gateway exposes it. */
  remainingTokens?: number;
  quotaLimitTokens?: number;
  quotaResetAt?: number;
  quotaUpdatedAt?: number;
  lastError?: string;
  cooldownUntil?: number;
}

export interface ProviderInfo {
  id: string;
  name: string;
  baseUrl: string;
  kind: ProviderKind;
  enabled: boolean;
  hasKey: boolean;
  envKey?: boolean;
  note?: string;
  models: ModelInfo[];
  modelsSyncedAt?: number;
  lastError?: string | null;
  keys?: ProviderKeyInfo[];
  activeKeyId?: string;
}

export interface Attachment {
  id: string;
  name: string;
  mime: string;
  size: number;
  dataUrl?: string;
  text?: string;
}

export interface ToolCall {
  id: string;
  name: string;
  args: Record<string, unknown>;
}

export interface ToolResult {
  id: string;
  name: string;
  ok: boolean;
  content: string;
  elapsedMs?: number;
}

export interface Usage {
  promptTokens: number;
  completionTokens: number;
  totalTokens: number;
  savedTokens?: number;
}

export interface ChatMessage {
  id: string;
  role: Role;
  content: string;
  reasoning?: string;
  attachments?: Attachment[];
  toolCalls?: ToolCall[];
  toolResults?: ToolResult[];
  createdAt: number;
  providerId?: string;
  model?: string;
  usage?: Usage;
  error?: string;
  steps?: number;
  plan?: { title: string; status: string }[];
  files?: { path: string; kind: WorkspaceFile["kind"] }[];
}

export interface Thread {
  id: string;
  title: string;
  createdAt: number;
  updatedAt: number;
  messages: ChatMessage[];
  providerId: string;
  model: string;
  agentMode: boolean;
  mode?: Mode;
  pinned?: boolean;
  folder?: string;
}

export interface WorkspaceFile {
  path: string;
  content: string;
  kind: "text" | "image" | "video" | "binary" | "html" | "svg";
  language?: string;
  size: number;
  createdAt: number;
  updatedAt: number;
  source?: string;
}

export type ConnectorType =
  | "github"
  | "vercel"
  | "supabase"
  | "telegram"
  | "instagram"
  | "notion"
  | "linear"
  | "figma"
  | "mcp";

export interface Connector {
  id: string;
  type: ConnectorType;
  name: string;
  status: "connected" | "error" | "unverified";
  config: Record<string, string>;
  meta?: Record<string, unknown>;
  lastCheck?: number;
  lastError?: string;
  createdAt: number;
}

export interface ConnectorDefinition {
  type: ConnectorType;
  name: string;
  tagline: string;
  docs: string;
  color: string;
  fields: { key: string; label: string; placeholder?: string; secret?: boolean; optional?: boolean; hint?: string }[];
  capabilities: string[];
}

export interface Skill {
  id: string;
  name: string;
  description: string;
  category: string;
  tags: string[];
  instructions: string;
  source: string;
  version?: string;
  builtin?: boolean;
  /** Available for automatic routing. */
  enabled: boolean;
  /** Always inject this skill, even when the message does not match it. */
  pinned?: boolean;
  installedAt: number;
  tokens?: number;
}

export interface Schedule {
  id: string;
  name: string;
  prompt: string;
  providerId: string;
  model: string;
  everyMinutes: number;
  enabled: boolean;
  createdAt: number;
  lastRun?: number;
  lastStatus?: "ok" | "error";
  lastResult?: string;
  runs: number;
  nextRun?: number;
}

export interface MemoryItem {
  id: string;
  text: string;
  createdAt: number;
  tags?: string[];
}

export type StudioJobStatus = "queued" | "running" | "done" | "error";

export interface StudioJobResult {
  engine: string;
  native?: boolean;
  mediaKind?: "image" | "video";
  note?: string;
  /** Persisted workspace file. Preferred over embedding image bytes in KV. */
  filePath?: string;
  /** Remote provider URL (usually video) when no bytes were downloaded. */
  url?: string;
  /** Generated code/HTML/SVG, kept for the editor. Omitted for large binaries. */
  code?: string;
}

export interface StudioJob {
  id: string;
  sid: string;
  kind: "image" | "video";
  prompt: string;
  aspect: "square" | "landscape" | "portrait";
  source: "model" | "code";
  providerId?: string;
  model?: string;
  mediaProviderId?: string;
  mediaModel?: string;
  /** Optional ledger ceiling carried from Settings. */
  dailyTokenBudget?: number;
  status: StudioJobStatus;
  createdAt: number;
  startedAt?: number;
  updatedAt: number;
  finishedAt?: number;
  result?: StudioJobResult;
  error?: string;
}

export interface UsageEvent {
  at: number;
  providerId: string;
  model: string;
  promptTokens: number;
  completionTokens: number;
  savedTokens: number;
  keyId?: string;
  keyLabel?: string;
  kind?: "chat" | "image" | "video" | "task";
}

export type StreamEvent =
  | { type: "start"; model: string; providerId: string; step?: number; mode?: Mode }
  | { type: "reasoning"; delta: string }
  | { type: "text"; delta: string }
  | { type: "tool_start"; call: ToolCall; step: number }
  | { type: "tool_result"; call: ToolCall; result: ToolResult; step: number }
  | { type: "file"; path: string; kind: WorkspaceFile["kind"] }
  | { type: "plan"; steps: { title: string; status: string }[] }
  | { type: "usage"; usage: Usage }
  | { type: "status"; message: string; level?: "info" | "warn" }
  | { type: "error"; message: string }
  | { type: "done"; finish: string; steps: number; usage?: Usage };

export interface ChatRequest {
  messages: { role: Role; content: string; attachments?: Attachment[] }[];
  providerId: string;
  model: string;
  system?: string;
  temperature?: number;
  maxTokens?: number;
  agentMode?: boolean;
  mode?: Mode;
  skillIds?: string[];
  threadId?: string;
  /** History budget in tokens before old turns are compacted away. */
  contextBudget?: number;
  /** Hard ceiling for prompt+completion tokens across all steps of one reply. */
  turnTokenBudget?: number;
  /** Set false to disable context compaction entirely (costs more). */
  compact?: boolean;
  /** Force tool availability for this turn instead of auto-detecting. */
  toolPolicy?: "auto" | "always" | "off";
  /** Ledger ceiling for one day; 0 disables the guard. */
  dailyTokenBudget?: number;
}
