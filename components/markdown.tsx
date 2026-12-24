"use client";

import { memo, useMemo, useState } from "react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import hljs from "highlight.js/lib/core";
import javascript from "highlight.js/lib/languages/javascript";
import typescript from "highlight.js/lib/languages/typescript";
import xml from "highlight.js/lib/languages/xml";
import css from "highlight.js/lib/languages/css";
import json from "highlight.js/lib/languages/json";
import bash from "highlight.js/lib/languages/bash";
import python from "highlight.js/lib/languages/python";
import markdownLang from "highlight.js/lib/languages/markdown";
import sql from "highlight.js/lib/languages/sql";
import yaml from "highlight.js/lib/languages/yaml";
import rust from "highlight.js/lib/languages/rust";
import go from "highlight.js/lib/languages/go";
import java from "highlight.js/lib/languages/java";
import php from "highlight.js/lib/languages/php";
import csharp from "highlight.js/lib/languages/csharp";
import cpp from "highlight.js/lib/languages/cpp";
import ruby from "highlight.js/lib/languages/ruby";
import diff from "highlight.js/lib/languages/diff";
import { Check, Copy, Download, Maximize2, Play, X } from "lucide-react";
import { copyText, downloadBlob } from "@/lib/utils";

hljs.registerLanguage("javascript", javascript);
hljs.registerLanguage("typescript", typescript);
hljs.registerLanguage("xml", xml);
hljs.registerLanguage("css", css);
hljs.registerLanguage("json", json);
hljs.registerLanguage("bash", bash);
hljs.registerLanguage("python", python);
hljs.registerLanguage("markdown", markdownLang);
hljs.registerLanguage("sql", sql);
hljs.registerLanguage("yaml", yaml);
hljs.registerLanguage("rust", rust);
hljs.registerLanguage("go", go);
hljs.registerLanguage("java", java);
hljs.registerLanguage("php", php);
hljs.registerLanguage("csharp", csharp);
hljs.registerLanguage("cpp", cpp);
hljs.registerLanguage("ruby", ruby);
hljs.registerLanguage("diff", diff);

const ALIASES: Record<string, string> = {
  js: "javascript",
  jsx: "javascript",
  ts: "typescript",
  tsx: "typescript",
  html: "xml",
  svg: "xml",
  sh: "bash",
  shell: "bash",
  yml: "yaml",
  md: "markdown",
  py: "python",
  cs: "csharp",
  "c++": "cpp",
};

export function CodeBlock({ code, language = "text" }: { code: string; language?: string }) {
  const lang = (ALIASES[language] || language || "text").toLowerCase();
  const [copied, setCopied] = useState(false);
  const [preview, setPreview] = useState(false);

  const html = useMemo(() => {
    const source = code.replace(/\n$/, "");
    try {
      if (hljs.getLanguage(lang)) return hljs.highlight(source, { language: lang, ignoreIllegals: true }).value;
      return escapeHtml(source);
    } catch {
      return escapeHtml(source);
    }
  }, [code, lang]);

  const canPreview = ["xml", "html", "svg"].includes(lang) || /^\s*<svg[\s\S]*<\/svg>\s*$/i.test(code) || /<!doctype html/i.test(code);
  const ext = lang === "xml" ? (code.trim().startsWith("<svg") ? "svg" : "html") : lang === "markdown" ? "md" : lang === "javascript" ? "js" : lang === "typescript" ? "ts" : lang;

  const copy = async () => {
    await copyText(code);
    setCopied(true);
    setTimeout(() => setCopied(false), 1500);
  };

  return (
    <div className="codeblock group/code">
      <div className="codeblock-head">
        <span className="flex items-center gap-1.5">
          <span className="size-1.5 rounded-full bg-violet-400/70" />
          {language || "text"}
          <span className="text-ink-400/60">· {code.split("\n").length} lines</span>
        </span>
        <span className="flex items-center gap-0.5">
          {canPreview && (
            <button onClick={() => setPreview(true)} className="flex items-center gap-1 rounded px-1.5 py-1 text-[10px] text-ink-300 hover:bg-white/10 hover:text-ink-100">
              <Play className="size-3" /> Preview
            </button>
          )}
          <button onClick={copy} className="flex items-center gap-1 rounded px-1.5 py-1 text-[10px] text-ink-300 hover:bg-white/10 hover:text-ink-100">
            {copied ? <Check className="size-3 text-emerald-400" /> : <Copy className="size-3" />}
            {copied ? "Copied" : "Copy"}
          </button>
          <button
            onClick={() => downloadBlob(`grokdesk-${Date.now()}.${ext}`, code, "text/plain")}
            className="rounded p-1 text-ink-300 hover:bg-white/10 hover:text-ink-100"
            aria-label="Download"
          >
            <Download className="size-3" />
          </button>
        </span>
      </div>
      <pre className="scroll">
        <code className="hljs" dangerouslySetInnerHTML={{ __html: html }} />
      </pre>
      {preview && <PreviewModal code={code} lang={lang} onClose={() => setPreview(false)} />}
    </div>
  );
}

function PreviewModal({ code, lang, onClose }: { code: string; lang: string; onClose: () => void }) {
  const isSvg = lang === "xml" && code.trim().startsWith("<svg");
  const srcDoc = isSvg
    ? `<html><body style="margin:0;background:#07070c;display:grid;place-items:center;min-height:100vh">${code}</body></html>`
    : code;
  return (
    <div className="fixed inset-0 z-[95] flex flex-col bg-black/80 p-4 backdrop-blur-md" onClick={onClose}>
      <div className="mx-auto flex h-full w-full max-w-5xl flex-col overflow-hidden rounded-2xl border border-white/10 bg-ink-900" onClick={(e) => e.stopPropagation()}>
        <div className="flex items-center justify-between border-b border-white/10 px-4 py-2.5">
          <span className="flex items-center gap-2 text-[12px] text-ink-200">
            <Maximize2 className="size-3.5 text-violet-300" /> Live preview
          </span>
          <div className="flex items-center gap-2">
            <button onClick={() => downloadBlob(`preview.${isSvg ? "svg" : "html"}`, code)} className="btn btn-ghost !py-1 !text-[11px]">
              <Download className="size-3" /> Download
            </button>
            <button onClick={onClose} className="btn btn-ghost !py-1 !text-[11px]">
              <X className="size-3.5" />
            </button>
          </div>
        </div>
        <iframe title="preview" srcDoc={srcDoc} sandbox="allow-scripts allow-forms allow-modals" className="min-h-0 flex-1 bg-[#07070c]" />
      </div>
    </div>
  );
}

export const Markdown = memo(function Markdown({ content }: { content: string }) {
  return (
    <div className="md" dir="auto">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        components={{
          pre: ({ children }) => <>{children}</>,
          code: ({ className, children, ...rest }) => {
            const match = /language-([\w+-]+)/.exec(className || "");
            const text = String(children ?? "");
            const isBlock = Boolean(match) || text.includes("\n");
            if (!isBlock) {
              return (
                <code className={className} {...rest}>
                  {children}
                </code>
              );
            }
            return <CodeBlock code={text.replace(/\n$/, "")} language={match?.[1] || "text"} />;
          },
          a: ({ href, children }) => (
            <a href={href} target="_blank" rel="noopener noreferrer">
              {children}
            </a>
          ),
          img: ({ src, alt }) => <img src={src as string} alt={alt || ""} loading="lazy" />,
          table: ({ children }) => (
            <div className="scroll overflow-x-auto">
              <table>{children}</table>
            </div>
          ),
        }}
      >
        {content}
      </ReactMarkdown>
    </div>
  );
});

function escapeHtml(s: string) {
  return s.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
}
