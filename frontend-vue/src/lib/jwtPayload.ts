/** 仅从 JWT 解析 payload（不校验签名），用于刷新后恢复 role，避免路由守卫误判。 */
export function parseJwtPayload(token: string): {
  uid?: number;
  role?: string;
  sub?: string;
} | null {
  try {
    const parts = token.split(".");
    if (parts.length !== 3) return null;
    let b64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const pad = b64.length % 4;
    if (pad) b64 += "=".repeat(4 - pad);
    const binary = atob(b64);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
    const json = new TextDecoder().decode(bytes);
    const o = JSON.parse(json) as Record<string, unknown>;
    const uid = o.uid != null ? Number(o.uid) : undefined;
    const role = typeof o.role === "string" ? o.role : undefined;
    const sub = typeof o.sub === "string" ? o.sub : undefined;
    return { uid, role, sub };
  } catch {
    return null;
  }
}
