import DOMPurify from "dompurify";
import { marked } from "marked";

marked.setOptions({ gfm: true, breaks: true });

/**
 * Python requests 等曾用 Latin-1 误读上游 UTF-8 时，错串在 JS 中均为 U+00FF 以内。
 * 按字节还原为 UTF-8（仅当整串无 BMP 外码位且含高位拉丁字节时尝试）。
 */
export function repairMisdecodedUtf8AsLatin1(s: string): string {
  if (!s) return s;
  for (let i = 0; i < s.length; i++) {
    if (s.charCodeAt(i) > 255) return s;
  }
  if (!/[\x80-\xff]/.test(s)) return s;
  try {
    const b = new Uint8Array(s.length);
    for (let i = 0; i < s.length; i++) {
      b[i] = s.charCodeAt(i) & 0xff;
    }
    const t = new TextDecoder("utf-8", { fatal: true }).decode(b);
    if (/[\u4e00-\u9fff\u3040-\u30ff\uac00-\ud7af]/.test(t)) return t;
  } catch {
    /* 非合法 UTF-8 字节序列则保持原文 */
  }
  return s;
}

/** 将助手 Markdown 转为可安全用于 v-html 的 HTML */
export function markdownToSafeHtml(markdown: string): string {
  if (!markdown?.trim()) return "";
  const fixed = repairMisdecodedUtf8AsLatin1(markdown.trim());
  const raw = marked.parse(fixed, { async: false }) as string;
  return DOMPurify.sanitize(raw, { USE_PROFILES: { html: true } });
}
