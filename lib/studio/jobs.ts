import "server-only";
import { patchStudioJob, writeWorkspaceFile } from "@/lib/server/state";
import type { StudioJob } from "@/lib/types";
import { generateStudioResult, type StudioResult } from "./generate";

const MAX_PERSISTED_BYTES = 2_800_000;

function slugFor(prompt: string, fallback: string) {
  const slug = prompt
    .trim()
    .slice(0, 42)
    .replace(/[^a-zA-Z0-9\u0600-\u06FF]+/g, "-")
    .replace(/^-|-$/g, "")
    .toLowerCase();
  return slug || fallback;
}

function dataUrlInfo(dataUrl: string) {
  const m = /^data:([^;]+);base64,([\s\S]+)$/.exec(dataUrl);
  if (!m) return null;
  const mime = m[1].toLowerCase();
  const ext = mime.includes("jpeg") || mime.includes("jpg") ? "jpg" : mime.includes("webp") ? "webp" : mime.includes("gif") ? "gif" : mime.includes("svg") ? "svg" : mime.includes("mp4") ? "mp4" : mime.includes("webm") ? "webm" : "png";
  return { mime, ext, bytes: Buffer.from(m[2], "base64").length };
}

/** Persist bytes/code and strip huge data URLs from the KV job record. */
export async function persistStudioResult(
  job: Pick<StudioJob, "sid" | "kind" | "prompt">,
  result: StudioResult
): Promise<StudioResult> {
  const out: StudioResult = { ...result };
  if (out.filePath) return out;
  const stamp = Date.now().toString(36);
  const slug = slugFor(job.prompt, job.kind);

  try {
    if (out.code.startsWith("data:")) {
      let info = dataUrlInfo(out.code);
      if (!info) return out;
      if (info.bytes > MAX_PERSISTED_BYTES && info.mime.startsWith("image/")) {
        // A 1536px PNG can exceed the workspace cap. Re-encode it as a
        // high-quality WebP so every generated image survives navigation.
        try {
          const sharp = (await import("sharp")).default;
          const source = Buffer.from(out.code.slice(out.code.indexOf(",") + 1), "base64");
          for (const [width, quality] of [[1600, 84], [1280, 76], [1024, 68]] as const) {
            const buf = await sharp(source)
              .resize({ width, height: width, fit: "inside", withoutEnlargement: true })
              .webp({ quality })
              .toBuffer();
            if (buf.length > MAX_PERSISTED_BYTES) continue;
            out.code = `data:image/webp;base64,${buf.toString("base64")}`;
            info = { mime: "image/webp", ext: "webp", bytes: buf.length };
            break;
          }
        } catch {
          /* fall through to the size check below */
        }
      }
      if (info.bytes > MAX_PERSISTED_BYTES) {
        out.note = `${out.note ? `${out.note} ` : ""}The rendered file is too large for the workspace, so keep this tab open or download it now.`;
        return out;
      }
      const path = `studio/${slug}-${stamp}.${info.ext}`;
      await writeWorkspaceFile(job.sid, path, out.code, {
        kind: job.kind === "video" ? "video" : "image",
        source: "studio",
      });
      out.filePath = path;
      out.saved = true;
      // Keep the preview payload out of Supabase/KV; the client fetches the file.
      out.code = "";
      return out;
    }

    if (out.code.trim().startsWith("<svg") || /<svg[\s>]/i.test(out.code)) {
      const path = `studio/${slug}-${stamp}.svg`;
      await writeWorkspaceFile(job.sid, path, out.code, { kind: "svg", source: "studio" });
      out.filePath = path;
      out.saved = true;
      return out;
    }

    if (/<!doctype html|<html/i.test(out.code)) {
      const path = `studio/${slug}-${stamp}.html`;
      await writeWorkspaceFile(job.sid, path, out.code, { kind: "html", source: "studio" });
      out.filePath = path;
      out.saved = true;
      return out;
    }

    if (out.url) {
      const path = `studio/${slug}-${stamp}.url.txt`;
      const manifest = `# ${job.prompt.slice(0, 160)}\n\n- Kind: ${job.kind}\n- Engine: ${out.engine}\n- Provider URL: ${out.url}\n- Created: ${new Date().toISOString()}\n\n> Hosted media link. Download the file from the preview to keep a permanent copy.\n`;
      await writeWorkspaceFile(job.sid, path, manifest, { kind: "text", source: "studio" });
      out.filePath = path;
      out.saved = true;
    }
  } catch (err) {
    out.note = `${out.note ? `${out.note} ` : ""}Saved preview only: ${(err as Error).message}`;
  }
  return out;
}

export async function runStudioJob(job: StudioJob) {
  await patchStudioJob(job.sid, job.id, { status: "running", startedAt: Date.now() });
  try {
    const result = await generateStudioResult(job.sid, {
      kind: job.kind,
      prompt: job.prompt,
      providerId: job.providerId,
      model: job.model,
      mediaProviderId: job.mediaProviderId,
      mediaModel: job.mediaModel,
      engine: job.source,
      aspect: job.aspect,
      dailyTokenBudget: job.dailyTokenBudget,
    });
    const final = await persistStudioResult(job, result);
    const stored = {
      engine: final.engine,
      native: final.native,
      mediaKind: final.mediaKind,
      note: final.note,
      filePath: final.filePath,
      url: final.url,
      // Code is useful in the editor; binaries/data URLs are deliberately omitted.
      code: final.code && final.code.length <= 120_000 && !final.code.startsWith("data:") ? final.code : undefined,
    };
    await patchStudioJob(job.sid, job.id, {
      status: "done",
      result: stored,
      finishedAt: Date.now(),
      error: undefined,
    });
  } catch (err) {
    await patchStudioJob(job.sid, job.id, {
      status: "error",
      error: (err as Error).message.slice(0, 500),
      finishedAt: Date.now(),
    });
  }
}
