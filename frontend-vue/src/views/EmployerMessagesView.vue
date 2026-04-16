<template>
  <div>
    <p class="back">
      <RouterLink to="/employer">{{ t("employer.backToHub") }}</RouterLink>
    </p>
    <h1>{{ t("employer.messagesTitle") }}</h1>
    <p v-if="listErr" class="err">{{ listErr }}</p>
    <div class="split">
      <ul class="conv">
        <li
          v-for="c in convs"
          :key="c.conversationId"
          :class="{ active: sel?.applicationId === c.applicationId }"
          @click="select(c)"
        >
          <div class="t">{{ c.jobTitle }}</div>
          <div class="sub">{{ c.peerEmail }}</div>
        </li>
      </ul>
      <div v-if="sel" class="thread">
        <h2>{{ sel.jobTitle }}</h2>
        <p v-if="msgErr" class="err">{{ msgErr }}</p>
        <div ref="logRef" class="log">
          <div
            v-for="m in msgs"
            :key="m.id"
            class="msg"
            :class="{ me: auth.userId != null && m.senderUserId === auth.userId }"
          >
            <div class="body">{{ m.body }}</div>
            <div class="time">{{ m.createdAt }}</div>
          </div>
        </div>
        <div class="send">
          <input
            v-model="draft"
            type="text"
            class="inp"
            :placeholder="t('messages.placeholder')"
            @keydown.enter.prevent="send"
          />
          <button type="button" class="btn" :disabled="sending" @click="send">
            {{ t("messages.send") }}
          </button>
        </div>
      </div>
      <p v-else class="empty">{{ t("messages.empty") }}</p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import { RouterLink, useRoute } from "vue-router";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "../stores/auth";
import * as api from "../api/client";
import type { ConversationSummaryDto, JobMessageDto } from "../api/client";

const { t } = useI18n();
const route = useRoute();
const auth = useAuthStore();
const convs = ref<ConversationSummaryDto[]>([]);
const listErr = ref("");
const sel = ref<ConversationSummaryDto | null>(null);
const msgs = ref<JobMessageDto[]>([]);
const msgErr = ref("");
const draft = ref("");
const sending = ref(false);
const logRef = ref<HTMLElement | null>(null);
let poll: ReturnType<typeof setInterval> | null = null;

function applicationIdFromQuery(): number | null {
  const q = route.query.applicationId;
  const s = Array.isArray(q) ? q[0] : q;
  if (typeof s !== "string") return null;
  const n = Number(s);
  return Number.isFinite(n) && !Number.isNaN(n) ? n : null;
}

async function loadList() {
  listErr.value = "";
  try {
    if (!auth.userId) await auth.fetchMe();
    convs.value = await api.fetchConversations();
    const aid = applicationIdFromQuery();
    if (aid != null) {
      const pick = convs.value.find((c) => c.applicationId === aid);
      sel.value = pick ?? null;
    } else if (convs.value.length) {
      sel.value = convs.value[0];
    } else {
      sel.value = null;
    }
    if (sel.value) await loadMsgs();
  } catch (e: unknown) {
    listErr.value = e instanceof Error ? e.message : t("messages.loadFail");
  }
}

async function loadMsgs() {
  if (!sel.value) return;
  msgErr.value = "";
  try {
    msgs.value = await api.fetchApplicationMessages(sel.value.applicationId);
    await nextTick();
    logRef.value?.scrollTo(0, logRef.value.scrollHeight);
  } catch (e: unknown) {
    msgErr.value = e instanceof Error ? e.message : t("messages.loadFail");
  }
}

async function select(c: ConversationSummaryDto) {
  sel.value = c;
  await loadMsgs();
}

async function send() {
  const text = draft.value.trim();
  if (!text || !sel.value || sending.value) return;
  sending.value = true;
  try {
    await api.sendApplicationMessage(sel.value.applicationId, text);
    draft.value = "";
    await loadMsgs();
  } catch (e: unknown) {
    msgErr.value = e instanceof Error ? e.message : t("messages.sendFail");
  } finally {
    sending.value = false;
  }
}

watch(sel, async () => {
  if (poll) {
    clearInterval(poll);
    poll = null;
  }
  if (sel.value) {
    await loadMsgs();
    poll = setInterval(loadMsgs, 5000);
  }
});

watch(
  () => route.query.applicationId,
  async () => {
    await loadList();
  },
);

onMounted(async () => {
  await loadList();
});

onUnmounted(() => {
  if (poll) clearInterval(poll);
});
</script>

<style scoped>
.back {
  margin: 0 0 0.75rem;
}
.split {
  display: grid;
  grid-template-columns: minmax(12rem, 18rem) 1fr;
  gap: 1rem;
  align-items: start;
}
@media (max-width: 640px) {
  .split {
    grid-template-columns: 1fr;
  }
}
.conv {
  list-style: none;
  padding: 0;
  margin: 0;
  border: 1px solid var(--border);
  border-radius: 8px;
  overflow: hidden;
}
.conv li {
  padding: 0.6rem 0.75rem;
  cursor: pointer;
  border-bottom: 1px solid var(--border);
  background: var(--bg-card);
}
.conv li:last-child {
  border-bottom: none;
}
.conv li.active {
  background: var(--bg-page);
  border-left: 3px solid var(--primary);
}
.t {
  font-weight: 600;
  font-size: 0.9rem;
}
.sub {
  font-size: 0.75rem;
  color: var(--text-muted);
}
.thread {
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 1rem;
  background: var(--bg-card);
}
.thread h2 {
  margin-top: 0;
  font-size: 1.1rem;
}
.log {
  max-height: 50vh;
  overflow: auto;
  margin: 0.75rem 0;
  font-size: 0.9rem;
}
.msg {
  margin-bottom: 0.75rem;
  padding: 0.35rem 0;
}
.msg.me .body {
  color: var(--primary);
}
.body {
  white-space: pre-wrap;
}
.time {
  display: block;
  font-size: 0.7rem;
  color: var(--text-muted);
}
.send {
  display: flex;
  gap: 0.5rem;
}
.inp {
  flex: 1;
  padding: 0.4rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-page);
  color: var(--text);
}
.btn {
  padding: 0.4rem 0.75rem;
  border-radius: 6px;
  border: 1px solid var(--primary);
  background: var(--primary);
  color: #fff;
  cursor: pointer;
}
.empty {
  color: var(--text-muted);
}
.err {
  color: var(--err);
}
</style>
