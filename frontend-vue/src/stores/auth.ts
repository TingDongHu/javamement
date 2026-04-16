import { defineStore } from "pinia";
import { ref, computed } from "vue";
import * as api from "../api/client";
import { parseJwtPayload } from "../lib/jwtPayload";

const TOKEN_KEY = "job_token";
const ROLE_KEY = "job_role";
const UID_KEY = "job_uid";
const EMAIL_KEY = "job_email";

function persistProfileFromAuth(
  uid: number | null,
  em: string | null,
  r: string | null,
) {
  if (r) localStorage.setItem(ROLE_KEY, r);
  else localStorage.removeItem(ROLE_KEY);
  if (uid != null && !Number.isNaN(uid)) localStorage.setItem(UID_KEY, String(uid));
  else localStorage.removeItem(UID_KEY);
  if (em) localStorage.setItem(EMAIL_KEY, em);
  else localStorage.removeItem(EMAIL_KEY);
}

export const useAuthStore = defineStore("auth", () => {
  const token = ref<string | null>(localStorage.getItem(TOKEN_KEY));
  const userId = ref<number | null>(null);
  const email = ref<string | null>(null);
  const role = ref<string | null>(null);

  /** JWT 解析失败或 fetchMe 失败时，用登录时持久化的 role/uid 兜底 */
  function applyPersistedProfile() {
    if (!role.value) {
      const r = localStorage.getItem(ROLE_KEY);
      if (r) role.value = normalizeRole(r) ?? r;
    }
    if (userId.value == null) {
      const u = localStorage.getItem(UID_KEY);
      if (u != null && u !== "") {
        const n = Number(u);
        if (!Number.isNaN(n)) userId.value = n;
      }
    }
    if (!email.value) {
      const e = localStorage.getItem(EMAIL_KEY);
      if (e) email.value = e;
    }
  }

  const isLoggedIn = computed(() => !!token.value);

  function setSession(t: string, uid: number, em: string, r: string) {
    // 如果切换了用户，清除之前的 AI 对话会话，避免 403
    const previousUid = userId.value;
    if (previousUid !== null && previousUid !== uid) {
      clearAiConversation();
    }
    token.value = t;
    userId.value = uid;
    email.value = em;
    role.value = normalizeRole(r) ?? r;
    localStorage.setItem(TOKEN_KEY, t);
    api.setBearer(t);
    persistProfileFromAuth(uid, em, role.value);
  }

  // AI 对话会话的 localStorage key
  const AI_LINES_KEY = "ai-sidebar-global:lines";
  const AI_CONV_KEY = "ai-sidebar-global:conv";

  function clearAiConversation() {
    localStorage.removeItem(AI_LINES_KEY);
    localStorage.removeItem(AI_CONV_KEY);
  }

  function clear() {
    token.value = null;
    userId.value = null;
    email.value = null;
    role.value = null;
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(ROLE_KEY);
    localStorage.removeItem(UID_KEY);
    localStorage.removeItem(EMAIL_KEY);
    // 清除 AI 对话会话，避免切换用户后 403
    clearAiConversation();
    api.setBearer(null);
  }

  function hydrateFromStorage() {
    const t = localStorage.getItem(TOKEN_KEY);
    if (t) {
      token.value = t;
      api.setBearer(t);
      const claims = parseJwtPayload(t);
      if (claims?.role) role.value = normalizeRole(claims.role) ?? claims.role;
      if (claims?.uid != null && !Number.isNaN(claims.uid)) userId.value = claims.uid;
      if (claims?.sub) email.value = claims.sub;
    }
    applyPersistedProfile();
  }

  async function login(em: string, password: string) {
    const data = await api.login(em, password);
    setSession(data.token, data.userId, data.email, data.role);
  }

  async function register(
    em: string,
    password: string,
    r: "CANDIDATE" | "EMPLOYER",
    displayName?: string,
  ) {
    const data = await api.register(em, password, r, displayName);
    setSession(data.token, data.userId, data.email, data.role);
  }

  function normalizeRole(raw: unknown): string | null {
    if (raw == null) return null;
    const s = String(raw).trim().toUpperCase();
    return s.length === 0 ? null : s;
  }

  async function fetchMe() {
    const me = await api.getMe();
    email.value = me.email;
    role.value = normalizeRole(me.role);
    userId.value = me.id;
    persistProfileFromAuth(me.id, me.email, role.value);
  }

  return {
    token,
    userId,
    email,
    role,
    isLoggedIn,
    setSession,
    clear,
    hydrateFromStorage,
    login,
    register,
    fetchMe,
    applyPersistedProfile,
  };
});
