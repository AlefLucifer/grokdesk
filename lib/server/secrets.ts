import "server-only";
import { createCipheriv, createDecipheriv, createHash, randomBytes } from "node:crypto";

const PREFIX = "enc.v1.";

function key() {
  const secret = process.env.APP_SECRET || process.env.CRON_SECRET || "grokdesk-dev-secret-change-me";
  return createHash("sha256").update(secret).digest();
}

export function encrypt(plain: string): string {
  if (!plain) return "";
  try {
    const iv = randomBytes(12);
    const cipher = createCipheriv("aes-256-gcm", key(), iv);
    const enc = Buffer.concat([cipher.update(plain, "utf8"), cipher.final()]);
    const tag = cipher.getAuthTag();
    return PREFIX + Buffer.concat([iv, tag, enc]).toString("base64url");
  } catch {
    return plain;
  }
}

export function decrypt(value: string): string {
  if (!value) return "";
  if (!value.startsWith(PREFIX)) return value; // legacy / plaintext env value
  try {
    const buf = Buffer.from(value.slice(PREFIX.length), "base64url");
    const iv = buf.subarray(0, 12);
    const tag = buf.subarray(12, 28);
    const enc = buf.subarray(28);
    const decipher = createDecipheriv("aes-256-gcm", key(), iv);
    decipher.setAuthTag(tag);
    return Buffer.concat([decipher.update(enc), decipher.final()]).toString("utf8");
  } catch {
    return "";
  }
}

export function mask(secret: string) {
  if (!secret) return "";
  if (secret.length <= 4) return "••••";
  if (secret.length <= 8) return `••••${secret.slice(-4)}`;
  return `${secret.slice(0, 3)}…${secret.slice(-4)}`;
}
