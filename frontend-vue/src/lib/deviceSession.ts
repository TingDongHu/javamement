const SESSION_KEY = "public-ai-session";

/**
 * 兼容的UUID v4生成方法，当crypto.randomUUID不可用时使用
 */
function generateUUID(): string {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID();
  }
  // 降级方案：自定义UUID生成
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function(c) {
    const r = Math.random() * 16 | 0;
    const v = c == 'x' ? r : (r & 0x3 | 0x8);
    return v.toString(16);
  });
}

export function getOrCreateDeviceSessionId(): string {
  let s = localStorage.getItem(SESSION_KEY);
  if (!s) {
    s = generateUUID();
    localStorage.setItem(SESSION_KEY, s);
  }
  return s;
}
