/**
 * 仅允许站内相对路径，防止开放重定向。
 * 接受 login?redirect=/messages?applicationId=1 等形式。
 */
export function safeInternalRedirect(raw: unknown): string | null {
  const s0 = Array.isArray(raw) ? raw[0] : raw;
  if (typeof s0 !== "string") return null;
  const t = s0.trim();
  if (!t.startsWith("/") || t.startsWith("//")) return null;
  if (t.includes(":")) return null;
  return t;
}

/**
 * 雇主账号登录/注册后，将候选人消息路径规范为企业端消息页（保留 query）。
 */
export function employerMessagesRedirectIfNeeded(role: string | null | undefined, path: string): string {
  if (role !== "EMPLOYER") return path;
  if (path === "/messages" || path.startsWith("/messages?")) {
    return path.replace(/^\/messages/, "/employer/messages");
  }
  return path;
}
