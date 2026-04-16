<template>
  <div v-if="job" class="wrap">
    <h1>{{ job.title }}</h1>
    <p class="meta">
      {{ job.companyName }} · {{ salaryLabel(job) }} · {{ job.industryCategory || job.industry || dash }} ·
      {{ job.location || dash }} · {{ jobTypeLabel(job.jobType) }}
      <span v-if="job.clickCount != null"> · {{ t("jobDetail.views") }} {{ job.clickCount }}</span>
    </p>
    <pre class="desc">{{ job.description }}</pre>

    <div v-if="auth.isLoggedIn && auth.role === 'CANDIDATE'" class="actions">
      <button class="btn primary" type="button" :disabled="applying" @click="apply">
        {{ applying ? t("jobDetail.applying") : t("jobDetail.apply") }}
      </button>
    </div>
    <p v-if="applyMsg" :class="applyErr ? 'err' : 'ok'">{{ applyMsg }}</p>

    <section class="related">
      <h2>{{ t("jobDetail.relatedTitle") }}</h2>
      <p class="hint">{{ t("jobDetail.relatedHint") }}</p>
      <button type="button" class="btn" :disabled="relLoading" @click="loadSimilar">
        {{ relLoading ? "…" : t("jobDetail.refreshSimilar") }}
      </button>
      <p v-if="relErr" class="err">{{ relErr }}</p>
      <p v-if="relLoading" class="hint">{{ t("jobDetail.similarLoading") }}</p>
      <p v-if="!relLoading && !relatedFiltered.length" class="hint">{{ t("jobDetail.similarPreparing") }}</p>
      <div v-if="!relLoading && relatedFiltered.length" class="rel-grid">
        <RecommendJobCard v-for="r in relatedFiltered" :key="r.job_id" :job="r" />
      </div>
    </section>

    <section class="jd-qa">
      <h2>{{ t("jobDetail.jdQaTitle") }}</h2>
      <p class="hint">{{ t("jobDetail.jdQaHint") }}</p>
      <p class="hint sub-hint">{{ t("jobDetail.aiHint") }}</p>
      <div class="ai-btns">
        <button type="button" class="btn" :disabled="jdQaSending" @click="sendQuick(t('jobDetail.quickMsgJd'))">
          {{ t("jobDetail.aiJd") }}
        </button>
        <button type="button" class="btn" :disabled="jdQaSending" @click="sendQuick(t('jobDetail.quickMsgInterview'))">
          {{ t("jobDetail.aiInterview") }}
        </button>
        <button
          v-if="auth.role === 'CANDIDATE'"
          type="button"
          class="btn"
          :disabled="jdQaSending"
          @click="sendQuick(t('jobDetail.quickMsgResume'), { includeResume: true })"
        >
          {{ t("jobDetail.aiResume") }}
        </button>
        <button type="button" class="btn" :disabled="jdQaSending" @click="sendQuick(t('jobDetail.quickMsgOvertime'))">
          {{ t("jobDetail.aiQuickOvertime") }}
        </button>
        <button type="button" class="btn" :disabled="jdQaSending" @click="sendQuick(t('jobDetail.quickMsgTech'))">
          {{ t("jobDetail.aiQuickTech") }}
        </button>
      </div>
      <div ref="jdQaLogRef" class="qa-log">
        <AiChatLine
          v-for="(m, i) in jdQaLines"
          :key="i"
          :role="m.role"
          :text="m.text"
          :pending="m.pending"
          :streaming="m.streaming"
          :loading-text="t('jobDetail.jdQaThinking')"
        />
      </div>
      <div class="qa-row">
        <input
          v-model="jdQaInput"
          class="inp"
          type="text"
          :placeholder="t('jobDetail.jdQaPlaceholder')"
          :disabled="jdQaSending || !job"
          @keydown.enter.prevent="sendJdQa"
        />
        <button type="button" class="btn primary" :disabled="jdQaSending || !job" @click="sendJdQa">
          {{ jdQaSending ? "…" : t("jobDetail.jdQaSend") }}
        </button>
      </div>
    </section>
  </div>

  <p v-else-if="err" class="err">{{ err }}</p>

  <p v-else>{{ t("jobDetail.loading") }}</p>

</template>



<script setup lang="ts">

import { computed, nextTick, onMounted, ref, watch } from "vue";

import { useRoute } from "vue-router";

import { useI18n } from "vue-i18n";

import { getOrCreateDeviceSessionId } from "../lib/deviceSession";

import * as api from "../api/client";

import type { JobDto, RecommendJobCard as RecDto } from "../api/client";

import { useAuthStore } from "../stores/auth";

import { useDisplayLabels } from "../composables/useDisplayLabels";

import { useSalaryLabel } from "../composables/useSalaryLabel";

import AiChatLine from "../components/AiChatLine.vue";

import RecommendJobCard from "../components/RecommendJobCard.vue";



const { t, locale } = useI18n();

const { jobTypeLabel } = useDisplayLabels();

const { salaryLabel } = useSalaryLabel();

const dash = computed(() => t("meDash.dash"));

const route = useRoute();

const auth = useAuthStore();

const job = ref<JobDto | null>(null);

const err = ref("");

const applying = ref(false);

const applyMsg = ref("");

const applyErr = ref(false);

const relLoading = ref(false);

const relErr = ref("");

const related = ref<RecDto[]>([]);



const jdQaLines = ref<

  { role: "user" | "bot" | "err"; text: string; pending?: boolean; streaming?: boolean }[]

>([]);

const jdQaInput = ref("");

const jdQaSending = ref(false);

const jdQaConvId = ref<string | null>(null);

const jdQaLogRef = ref<HTMLElement | null>(null);



const relatedFiltered = computed(() => {

  const id = job.value?.id;

  if (id == null) return related.value;

  return related.value.filter((r) => r.job_id !== id);

});



function jdQaStorageKey(jobId: number) {

  return `ai-conv-jd:${jobId}`;

}



async function load() {

  const id = Number(route.params.id);

  try {

    job.value = await api.fetchJob(id);

    related.value = [];

    relErr.value = "";

    jdQaLines.value = [];

    jdQaConvId.value = localStorage.getItem(jdQaStorageKey(id));

    await loadSimilar();

  } catch (e: unknown) {

    err.value = e instanceof Error ? e.message : t("jobDetail.loadFail");

  }

}



async function sendJdQa() {

  const q = jdQaInput.value.trim();

  if (!q) return;

  jdQaInput.value = "";

  await sendJdQaWithText(q);

}



function sendQuick(message: string, opts?: { includeResume?: boolean }) {

  void sendJdQaWithText(message, opts);

}



async function sendJdQaWithText(q: string, opts?: { includeResume?: boolean }) {

  if (!job.value || !q.trim() || jdQaSending.value) return;

  jdQaLines.value.push({ role: "user", text: q });

  jdQaSending.value = true;

  jdQaLines.value.push({ role: "bot", text: "", pending: true });

  const storageKey = jdQaStorageKey(job.value.id);

  const includeResume = Boolean(opts?.includeResume && auth.role === "CANDIDATE");

  const payloadBase = {

    conversationId: jdQaConvId.value || undefined,

    surface: "jd_qa" as const,

    pageContext: {

      route_path: route.fullPath,

      locale: locale.value,

      surface: "job_detail",

    },

    jobId: job.value.id,

    message: q,

    includeResume,

    deviceSessionId: auth.isLoggedIn ? undefined : getOrCreateDeviceSessionId(),

  };

  try {

    if (api.preferAiStream) {

      try {

        let acc = "";

        await api.postChatTurnStream(

          payloadBase,

          (cid) => {

            jdQaConvId.value = cid;

            localStorage.setItem(storageKey, cid);

          },

          (chunk) => {

            acc += chunk;

            jdQaLines.value[jdQaLines.value.length - 1] = {

              role: "bot",

              text: acc,

              pending: false,

              streaming: true,

            };

          },

        );

        jdQaLines.value[jdQaLines.value.length - 1] = {

          role: "bot",

          text: acc.trim(),

          streaming: false,

        };

      } catch {

        const r = await api.postChatTurn(payloadBase);

        jdQaConvId.value = r.conversationId;

        localStorage.setItem(storageKey, r.conversationId);

        jdQaLines.value[jdQaLines.value.length - 1] = { role: "bot", text: r.content };

      }

    } else {

      const r = await api.postChatTurn(payloadBase);

      jdQaConvId.value = r.conversationId;

      localStorage.setItem(storageKey, r.conversationId);

      jdQaLines.value[jdQaLines.value.length - 1] = { role: "bot", text: r.content };

    }

  } catch (e: unknown) {

    jdQaLines.value[jdQaLines.value.length - 1] = {

      role: "err",

      text: e instanceof Error ? e.message : String(e),

    };

  } finally {

    jdQaSending.value = false;

    await nextTick();

    jdQaLogRef.value?.scrollTo(0, jdQaLogRef.value.scrollHeight);

  }

}



async function loadSimilar() {

  if (!job.value) return;

  relLoading.value = true;

  relErr.value = "";

  try {

    related.value = (await api.fetchJobSimilar(job.value.id, 8)) || [];

  } catch (e: unknown) {

    relErr.value = e instanceof Error ? e.message : t("jobDetail.recFail");

  } finally {

    relLoading.value = false;

  }

}



async function apply() {

  if (!job.value) return;

  applying.value = true;

  applyMsg.value = "";

  try {

    await api.applyJob(job.value.id);

    applyMsg.value = t("jobDetail.applyOk");

    applyErr.value = false;

  } catch (e: unknown) {

    applyMsg.value = e instanceof Error ? e.message : t("jobDetail.applyFail");

    applyErr.value = true;

  } finally {

    applying.value = false;

  }

}



onMounted(load);

watch(

  () => route.params.id,

  () => {

    err.value = "";

    job.value = null;

    jdQaLines.value = [];

    jdQaConvId.value = null;

    load();

  },

);

</script>



<style scoped>

.wrap {

  width: 100%;

}

.meta {

  color: var(--text-muted);

}

.desc {

  white-space: pre-wrap;

  font-family: inherit;

  font-size: 0.95rem;

  line-height: 1.6;

  background: var(--bg-page);

  border: 1px solid var(--border);

  border-radius: 8px;

  padding: 1rem;

  color: var(--text);

  margin: 0;

}

.actions {

  margin: 1rem 0;

}

.btn {

  padding: 0.45rem 1rem;

  border-radius: 6px;

  border: 1px solid var(--border);

  background: var(--bg-card);

  color: var(--text);

  cursor: pointer;

}

.btn.primary {

  background: var(--primary);

  border-color: var(--primary);

  color: #fff;

}

.err {

  color: var(--err);

}

.ok {

  color: var(--ok);

}

.hint {

  font-size: 0.85rem;

  color: var(--text-muted);

}

.sub-hint {

  margin-top: 0.25rem;

}

.related {

  margin-top: 1.5rem;

  padding: 1rem;

  background: var(--bg-card);

  border: 1px solid var(--border);

  border-radius: 8px;

}

.rel-grid {

  display: grid;

  grid-template-columns: repeat(auto-fill, minmax(min(100%, 280px), 1fr));

  gap: 0.75rem;

  margin-top: 0.75rem;

}

.jd-qa {

  margin-top: 2rem;

  padding: 1rem;

  border: 1px solid var(--border);

  border-radius: 10px;

  background: var(--bg-card);

}

.ai-btns {

  display: flex;

  gap: 0.5rem;

  flex-wrap: wrap;

  margin: 0.75rem 0;

}

.qa-log {

  max-height: min(28rem, 52vh);

  overflow-y: auto;

  font-size: 0.9rem;

  margin: 0.5rem 0;

  padding: 0.35rem 0;

  border: 1px solid var(--border);

  border-radius: 8px;

  background: var(--bg-page);

}

.qa-row {

  display: flex;

  gap: 0.5rem;

  margin-top: 0.5rem;

}

.qa-row .inp {

  flex: 1;

  min-width: 0;

  padding: 0.45rem 0.5rem;

  border-radius: 6px;

  border: 1px solid var(--border);

  background: var(--bg-page);

}

</style>

