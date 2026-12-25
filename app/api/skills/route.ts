import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import {
  addCustomSkill,
  getSkills,
  removeSkill,
  setSkillEnabled,
  setSkillPinned,
} from "@/lib/server/state";
import { installFromGitHub } from "@/lib/skills/installer";
import { selectSkillsForPrompt } from "@/lib/prompt";
import type { Skill } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 120;

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const skills = await getSkills(sid);
  const query = new URL(req.url).searchParams.get("q")?.slice(0, 500) || "";
  const selected = selectSkillsForPrompt(skills, undefined, query);
  return json({
    skills,
    injection: {
      budget: selected.budget,
      usedTokens: selected.usedTokens,
      query,
      included: selected.chosen.map((c) => c.skill.id),
      includedTokens: Object.fromEntries(selected.chosen.map((c) => [c.skill.id, c.tokens])),
      reasons: Object.fromEntries(selected.chosen.map((c) => [c.skill.id, c.reason])),
      matched: selected.matched,
      skipped: selected.skipped.map((s) => s.id),
      pinned: skills.filter((s) => s.pinned).map((s) => s.id),
      enabled: skills.filter((s) => s.enabled).length,
    },
  });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: { action?: string; id?: string; enabled?: boolean; pinned?: boolean; repo?: string; skill?: Partial<Skill> };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }

  try {
    if (body.action === "toggle" && body.id) {
      await setSkillEnabled(sid, body.id, Boolean(body.enabled));
      return json({ skills: await getSkills(sid) });
    }
    if (body.action === "pin" && body.id) {
      await setSkillPinned(sid, body.id, Boolean(body.pinned));
      return json({ skills: await getSkills(sid) });
    }
    if (body.action === "remove" && body.id) {
      await removeSkill(sid, body.id);
      return json({ skills: await getSkills(sid) });
    }
    if (body.action === "install-github") {
      if (!body.repo) return bad("repo is required");
      const result = await installFromGitHub(body.repo);
      for (const skill of result.skills) await addCustomSkill(sid, skill);
      return json({
        skills: await getSkills(sid),
        installed: result.skills.map((s) => s.name),
        repo: result.repo,
        note: result.note,
        message: `Installed ${result.skills.length} skill(s) from ${result.repo}`,
      });
    }
    if (body.action === "install-starter") {
      const starter = [
        "anthropics/skills",
        "mattpocock/skills",
        "vercel-labs/agent-skills",
        "AlefLucifer/awesome-gamedev-agent-skills",
        "awesome-skills/mobile-app-design",
        "muratcankoylan/Agent-Skills-for-Context-Engineering",
        "plugin87/ux-ui-agent-skills",
        "modelcontextprotocol/servers",
      ];
      const installed: string[] = [];
      const failed: string[] = [];
      for (const repo of starter) {
        try {
          const result = await installFromGitHub(repo);
          for (const skill of result.skills) await addCustomSkill(sid, skill);
          installed.push(`${result.repo} (${result.skills.length})`);
        } catch (err) {
          failed.push(`${repo}: ${(err as Error).message}`);
        }
      }
      return json({
        skills: await getSkills(sid),
        installed,
        failed,
        message: `Starter pack: ${installed.length} repo(s) installed`,
      });
    }
    if (body.action === "install" && body.skill?.name && body.skill?.instructions) {
      const skill: Skill = {
        id: `custom-${Date.now().toString(36)}`,
        name: body.skill.name.slice(0, 80),
        description: (body.skill.description || "Custom skill").slice(0, 300),
        category: body.skill.category || "Custom",
        tags: body.skill.tags || ["custom"],
        instructions: body.skill.instructions.slice(0, 24000),
        source: body.skill.source || "custom",
        version: "1.0.0",
        enabled: true,
        installedAt: Date.now(),
      };
      await addCustomSkill(sid, skill);
      return json({ skills: await getSkills(sid), message: "Skill installed" });
    }
    return bad("Unknown action");
  } catch (err) {
    return bad((err as Error).message || "Install failed", 502);
  }
}
