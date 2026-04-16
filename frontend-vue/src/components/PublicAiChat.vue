<template>
  <div
    class="fab-wrap"
    @mouseenter="expanded = true"
    @mouseleave="expanded = false"
  >
    <transition name="fade">
      <div v-show="expanded" class="panel">
        <div class="panel-hd row-hd">
          <span>{{ t("aiFab.title") }}</span>
          <button type="button" class="btn-clear" @click.stop="clearConversation">
            {{ t("aiFab.clear") }}
          </button>
        </div>
        <div ref="logRef" class="log">
          <AiChatLine
            v-for="(m, i) in lines"
            :key="i"
            :role="m.role"
            :text="m.text"
            :pending="m.pending"
            :streaming="m.streaming"
            :loading-text="t('aiFab.thinking')"
          />
        </div>
        <p class="hint">{{ t("aiFab.hint") }}</p>
        <label v-if="auth.isLoggedIn && auth.role === 'CANDIDATE'" class="inc-res">
          <input v-model="includeResume" type="checkbox" />
          {{ t("aiFab.includeResume") }}
        </label>
        <div class="row">
          <input
            v-model="input"
            class="inp"
            type="text"
            :placeholder="t('aiFab.placeholder')"
            @keydown.enter.prevent="send"
          />
          <button type="button" class="btn-send" :disabled="sending" @click="send">
            {{ t("aiFab.send") }}
          </button>
        </div>
      </div>
    </transition>
    <button type="button" class="fab" :aria-label="t('aiFab.openLabel')">{{ t("aiFab.fabShort") }}</button>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import { useAuthStore } from "../stores/auth";
import { getOrCreateDeviceSessionId } from "../lib/deviceSession";
import AiChatLine from "./AiChatLine.vue";

const { t, locale } = useI18n();
const route = useRoute();
const auth = useAuthStore();
const expanded = ref(false);
const input = ref("");
const sending = ref(false);
const lines = ref<
  { role: "user" | "bot" | "err"; text: string; pending?: boolean; streaming?: boolean }[]
>([]);
const logRef = ref<HTMLElement | null>(null);
const includeResume = ref(false);

const SIDEBAR_LINES_KEY = "ai-sidebar-global:lines";
const SIDEBAR_CONV_KEY = "ai-sidebar-global:conv";
const conversationId = ref<string | null>(null);

function loadSidebarFromStorage() {
  try {
    const raw = localStorage.getItem(SIDEBAR_LINES_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as unknown;
      if (Array.isArray(parsed)) {
        lines.value = parsed.slice(-40) as typeof lines.value;
      }
    }
  } catch {
    /* ignore */
  }
  conversationId.value = localStorage.getItem(SIDEBAR_CONV_KEY);
}

function clearConversation() {
  lines.value = [];
  conversationId.value = null;
  localStorage.removeItem(SIDEBAR_LINES_KEY);
  localStorage.removeItem(SIDEBAR_CONV_KEY);
}

watch(
  lines,
  (v) => {
    try {
      localStorage.setItem(SIDEBAR_LINES_KEY, JSON.stringify(v.slice(-40)));
    } catch {
      /* ignore */
    }
  },
  { deep: true },
);

watch(conversationId, (cid) => {
  if (cid) localStorage.setItem(SIDEBAR_CONV_KEY, cid);
  else localStorage.removeItem(SIDEBAR_CONV_KEY);
});

async function send() {
  const q = input.value.trim();
  if (!q || sending.value) return;
  lines.value.push({ role: "user", text: q });
  input.value = "";
  sending.value = true;
  lines.value.push({ role: "bot", text: "", pending: true });
  try {
    const inc =
      auth.isLoggedIn && auth.role === "CANDIDATE" ? Boolean(includeResume.value) : false;
    const payload = {
      conversationId: conversationId.value || undefined,
      surface: "sidebar" as const,
      pageContext: {
        route_path: route.fullPath,
        locale: locale.value,
        surface: "global_sidebar",
      },
      includeResume: inc,
      message: q,
      deviceSessionId: auth.isLoggedIn ? undefined : getOrCreateDeviceSessionId(),
    };
    if (api.preferAiStream) {
      try {
        let acc = "";
        await api.postChatTurnStream(
          payload,
          (cid) => {
            conversationId.value = cid;
          },
          (chunk) => {
            acc += chunk;
            lines.value[lines.value.length - 1] = {
              role: "bot",
              text: acc,
              pending: false,
              streaming: true,
            };
          },
        );
        lines.value[lines.value.length - 1] = {
          role: "bot",
          text: acc.trim() || t("aiFab.emptyReply"),
          streaming: false,
        };
      } catch {
        const r = await api.postChatTurn(payload);
        conversationId.value = r.conversationId;
        lines.value[lines.value.length - 1] = {
          role: "bot",
          text: r.content || t("aiFab.emptyReply"),
        };
      }
    } else {
      const r = await api.postChatTurn(payload);
      conversationId.value = r.conversationId;
      lines.value[lines.value.length - 1] = {
        role: "bot",
        text: r.content || t("aiFab.emptyReply"),
      };
    }
  } catch (e: unknown) {
    // 如果是 conversation mismatch (403)，清除会话并提示用户重新开始
    const errMsg = e instanceof Error ? e.message : String(e);
    if (errMsg.includes("conversation mismatch") || errMsg.includes("403")) {
      clearConversation();
      lines.value[lines.value.length - 1] = {
        role: "err",
        text: "会话已失效，请重新开始对话",
      };
    } else {
      lines.value[lines.value.length - 1] = {
        role: "err",
        text: errMsg,
      };
    }
  } finally {
    sending.value = false;
    await nextTick();
    logRef.value?.scrollTo(0, logRef.value.scrollHeight);
  }
}

watch(lines, async () => {
  await nextTick();
  logRef.value?.scrollTo(0, logRef.value.scrollHeight);
});

onMounted(() => {
  loadSidebarFromStorage();
  if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    expanded.value = false;
  }
});
</script>

<style scoped>
.fab-wrap {
  position: fixed;
  right: 0;
  bottom: 0;
  z-index: 50;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  padding: 0.75rem;
  pointer-events: none;
}
.fab-wrap > * {
  pointer-events: auto;
}
.fab {
  width: 3rem;
  height: 3rem;
  border-radius: 999px;
  border: none;
  background: var(--primary);
  color: #fff;
  font-weight: 700;
  cursor: pointer;
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.2);
}
.row-hd {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}
.btn-clear {
  font-size: 0.75rem;
  padding: 0.15rem 0.45rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-page);
  color: var(--text-muted);
  cursor: pointer;
}
.panel {
  width: min(32rem, calc(100vw - 2rem));
  max-height: min(85vh, 720px);
  margin-bottom: 0.5rem;
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 0.75rem;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
}
.panel-hd {
  font-weight: 600;
  font-size: 0.95rem;
}
.log {
  flex: 1;
  min-height: 10rem;
  max-height: min(52vh, 28rem);
  overflow-y: auto;
  font-size: 0.85rem;
  line-height: 1.4;
}
.hint {
  font-size: 0.75rem;
  color: var(--text-muted);
  margin: 0;
}
.inc-res {
  font-size: 0.75rem;
  display: flex;
  align-items: center;
  gap: 0.35rem;
  cursor: pointer;
}
.row {
  display: flex;
  gap: 0.35rem;
}
.inp {
  flex: 1;
  min-width: 0;
  padding: 0.4rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-page);
  color: var(--text);
}
.btn-send {
  padding: 0.4rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--primary);
  background: var(--primary);
  color: #fff;
  cursor: pointer;
}
.btn-send:disabled {
  opacity: 0.6;
}
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.15s ease;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
