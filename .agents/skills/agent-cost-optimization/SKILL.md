---
name: agent-cost-optimization
description: Use when reducing token costs, context size, or API spend for LLM agents and coding agents. Triggers on cost cutting, token savings, prompt compression, context optimization, agent efficiency, headroom, graphify, ponytail, LiteLLM, vLLM, LLMLingua, GPTCache, outlines, or similar tools.
---

# Agent Cost Optimization

Practical tools and patterns that reduce token usage and API costs for LLM agents, coding agents, and RAG systems. Prefer these over raw full-context approaches when cost or context limits matter.

## Priority Tools (Agent Skills / Direct)

### headroom (headroomlabs-ai/headroom)
- Compresses tool outputs, logs, RAG chunks, files, and conversation history before they reach the model.
- Runs as library, proxy, or MCP server.
- Typical savings 20-95% depending on content type (especially strong on JSON/tool results).
- Already integrated in some collections as "Headroom Context Optimization".
- Use when agents make many tool calls or pull large intermediate results.

### graphify (Graphify-Labs/graphify)
- Builds a local knowledge graph from a codebase, docs, SQL schemas, PDFs, etc.
- Agents query the graph instead of dumping files into context.
- Claimed reductions up to ~70x tokens on large projects.
- Installs as `/graphify` skill for Claude Code and similar coding agents.
- Prefer for any multi-file or large-repo agent work.

### ponytail (DietrichGebert/ponytail)
- Agent skill that injects "lazy senior developer" rules.
- Forces the agent to prefer minimal code, reuse existing solutions, and avoid over-engineering.
- Reduces both tokens and lines of code generated.
- Installs as plugin for Claude Code, Cursor, Codex, etc.

### codeburn (getagentseal/codeburn)
- Local-first dashboard that tracks token usage and cost across many coding agents/tools.
- No telemetry. Use for visibility before optimizing.
- Helps answer "where is the money actually going?"

## Foundational Libraries

- **LiteLLM** (BerriAI/litellm) — Unified OpenAI-compatible gateway to 100+ providers with built-in cost tracking, budgets, and model routing. Route cheap tasks to cheaper models.
- **vLLM** (vllm-project/vllm) — High-throughput self-hosted inference with PagedAttention. Lowers cost per token when running local models.
- **LLMLingua** (microsoft/LLMLingua) — Prompt compression (up to ~20x) with limited quality loss. Useful for long system prompts or RAG context.
- **GPTCache** (zilliztech/GPTCache) — Semantic cache for LLM responses. Serves similar queries from cache instead of re-calling the API. Integrates with LangChain/LlamaIndex.
- **outlines** (dottxt-ai/outlines) — Guaranteed structured / JSON / schema-constrained generation. Eliminates expensive parse-and-retry loops.
- **tiktoken** (openai/tiktoken) — Fast accurate token counting. Always count before sending large contexts so you can budget and truncate deliberately.

## Recommended Workflow

1. Measure first with codeburn or LiteLLM cost tracking.
2. Compress intermediate results (headroom) and long prompts (LLMLingua).
3. For codebases, switch from file dumps to graphify queries.
4. Constrain generation with outlines to avoid retries.
5. Route via LiteLLM and self-host heavy workloads with vLLM when volume justifies it.
6. Apply ponytail-style minimalism rules to coding agents so they generate less in the first place.

## Notes

- Prefer local / self-hosted components when possible for privacy and predictable cost.
- Star counts on newer agent skills can be viral; verify recent commits and actual install instructions before relying on them in production.
- These tools complement collections such as Awesome LLM Apps rather than replacing runnable agent templates.
