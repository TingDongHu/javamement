<template>
  <div>
    <h1>{{ t("meDash.profileEditTitle") }}</h1>
    <p class="back">
      <RouterLink to="/me">{{ t("meDash.backToMe") }}</RouterLink>
    </p>

    <section class="card">
      <h2>{{ t("meDash.profile") }}</h2>
      <div class="grid">
        <label>{{ t("jobs.city") }}</label>
        <select v-model="profile.expectedCity" class="input">
          <option value="">{{ t("jobs.all") }}</option>
          <option v-for="loc in facets?.locations || []" :key="loc" :value="loc">{{ loc }}</option>
        </select>
        <label>{{ t("jobs.industryCat") }}</label>
        <select v-model="profile.expectedIndustry" class="input">
          <option value="">{{ t("jobs.all") }}</option>
          <option v-for="c in facets?.industryCategories || []" :key="c" :value="c">{{ c }}</option>
        </select>
        <label>{{ t("meDash.yearsLabel") }}</label>
        <select v-model="profile.yearsExperience" class="input">
          <option value="">{{ t("meDash.dash") }}</option>
          <option v-for="(v, i) in yearValues" :key="v" :value="v">{{ t(yearOptKey(i)) }}</option>
        </select>
        <label>{{ t("meDash.expectedSalaryMin") }}</label>
        <input v-model.number="profile.expectedSalaryMin" type="number" min="0" class="input" :placeholder="t('meDash.salaryPlaceholder')" />
        <label>{{ t("meDash.expectedSalaryMax") }}</label>
        <input v-model.number="profile.expectedSalaryMax" type="number" min="0" class="input" :placeholder="t('meDash.salaryPlaceholder')" />
      </div>
      <button class="btn primary" type="button" :disabled="profileSaving" @click="saveProfile">
        {{ profileSaving ? "…" : t("meDash.saveProfile") }}
      </button>
      <p v-if="profileMsg" :class="profileErr ? 'err' : 'ok'">{{ profileMsg }}</p>
    </section>

    <section class="card">
      <h2>{{ t("meDash.myResume") }}</h2>
      <p class="hint">{{ t("meDash.agentHint") }}</p>
      <p v-if="resumeId != null" class="hint">{{ t("meDash.savedResume", { id: resumeId }) }}</p>
      <div class="file-row">
        <label class="file-label">{{ t("meDash.resumeUpload") }}</label>
        <input type="file" accept=".txt,.pdf,.doc,.docx" @change="onUpload" />
        <span v-if="hasFile" class="ok">{{ t("meDash.fileUploaded") }}</span>
      </div>
      <textarea
        v-model="resumeText"
        class="ta"
        rows="8"
        :placeholder="t('meDash.resumePlaceholder')"
      />
      <button class="btn primary" type="button" :disabled="saving" @click="saveResume">
        {{ saving ? t("meDash.saving") : t("meDash.saveResume") }}
      </button>
      <p v-if="resumeMsg" :class="resumeErr ? 'err' : 'ok'">{{ resumeMsg }}</p>
    </section>

    <section class="card">
      <h2>{{ t("meDash.resumeAiTitle") }}</h2>
      <p class="hint">{{ t("meDash.resumeAiHint") }}</p>
      <div ref="resumeAiLogRef" class="resume-ai-log">
        <AiChatLine
          v-for="(m, i) in resumeAiLines"
          :key="i"
          :role="m.role"
          :text="m.text"
          :pending="m.pending"
          :streaming="m.streaming"
          :loading-text="t('meDash.resumeAiThinking')"
        />
      </div>
      <div class="resume-ai-row">
        <input
          v-model="resumeAiInput"
          class="input flex-1"
          type="text"
          :placeholder="t('meDash.resumeAiPlaceholder')"
          :disabled="resumeAiSending"
          @keydown.enter.prevent="sendResumeAi"
        />
        <button type="button" class="btn primary" :disabled="resumeAiSending" @click="sendResumeAi">
          {{ resumeAiSending ? "…" : t("meDash.resumeAiSend") }}
        </button>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, ref } from "vue";
import { RouterLink, useRoute } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { JobFacetsDto } from "../api/client";
import AiChatLine from "../components/AiChatLine.vue";

const { t, locale } = useI18n();
const route = useRoute();

const RESUME_AI_CONV_KEY = "ai-conv-resume";
const resumeAiLines = ref<
  { role: "user" | "bot" | "err"; text: string; pending?: boolean; streaming?: boolean }[]
>([]);
const resumeAiInput = ref("");
const resumeAiSending = ref(false);
const resumeAiConvId = ref<string | null>(null);
const resumeAiLogRef = ref<HTMLElement | null>(null);

const yearValues = ["应届", "1-3年", "3-5年", "5-10年", "10年以上"];

function yearOptKey(i: number): string {
  return `meDash.yearOpt${i}`;
}

const facets = ref<JobFacetsDto | null>(null);
const profile = ref({
  expectedCity: "",
  expectedIndustry: "",
  yearsExperience: "",
  expectedSalaryMin: undefined as number | undefined,
  expectedSalaryMax: undefined as number | undefined,
});
const profileSaving = ref(false);
const profileMsg = ref("");
const profileErr = ref(false);

const resumeText = ref("");
const resumeId = ref<number | null>(null);
const hasFile = ref(false);
const saving = ref(false);
const resumeMsg = ref("");
const resumeErr = ref(false);

async function saveProfile() {
  profileSaving.value = true;
  profileMsg.value = "";
  try {
    await api.saveCandidateProfile({
      expectedCity: profile.value.expectedCity || null,
      expectedIndustry: profile.value.expectedIndustry || null,
      yearsExperience: profile.value.yearsExperience || null,
      expectedSalaryMin: profile.value.expectedSalaryMin ?? null,
      expectedSalaryMax: profile.value.expectedSalaryMax ?? null,
    });
    profileMsg.value = t("meDash.saved");
    profileErr.value = false;
  } catch (e: unknown) {
    profileMsg.value = e instanceof Error ? e.message : t("employer.createFail");
    profileErr.value = true;
  } finally {
    profileSaving.value = false;
  }
}

async function loadProfile() {
  try {
    const p = await api.fetchCandidateProfile();
    profile.value = {
      expectedCity: p.expectedCity || "",
      expectedIndustry: p.expectedIndustry || "",
      yearsExperience: p.yearsExperience || "",
      expectedSalaryMin: p.expectedSalaryMin ?? undefined,
      expectedSalaryMax: p.expectedSalaryMax ?? undefined,
    };
  } catch {
    /* ignore */
  }
}

async function onUpload(ev: Event) {
  const input = ev.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) return;
  resumeMsg.value = "";
  try {
    const r = await api.uploadResumeFile(file);
    if (r.id != null) resumeId.value = r.id;
    hasFile.value = !!r.hasUploadedFile;
    resumeText.value = r.fullText ?? resumeText.value;
    resumeMsg.value = t("meDash.uploadOk");
    resumeErr.value = false;
  } catch (e: unknown) {
    resumeMsg.value = e instanceof Error ? e.message : t("meDash.uploadFail");
    resumeErr.value = true;
  }
  input.value = "";
}

async function saveResume() {
  saving.value = true;
  resumeMsg.value = "";
  try {
    const r = await api.saveResume({ fullText: resumeText.value });
    if (r && typeof r === "object" && "id" in r && r.id != null) {
      resumeId.value = r.id as number;
    }
    hasFile.value = !!r.hasUploadedFile;
    resumeMsg.value = t("meDash.saved");
    resumeErr.value = false;
  } catch (e: unknown) {
    resumeMsg.value = e instanceof Error ? e.message : t("meDash.saveFail");
    resumeErr.value = true;
  } finally {
    saving.value = false;
  }
}

async function loadResume() {
  try {
    const r = await api.fetchMyResume();
    resumeId.value = r?.id ?? null;
    resumeText.value = r?.fullText ?? "";
    hasFile.value = !!r?.hasUploadedFile;
  } catch {
    resumeId.value = null;
    resumeText.value = "";
    hasFile.value = false;
  }
}

async function sendResumeAi() {
  const q = resumeAiInput.value.trim();
  if (!q || resumeAiSending.value) return;
  resumeAiLines.value.push({ role: "user", text: q });
  resumeAiInput.value = "";
  resumeAiSending.value = true;
  resumeAiLines.value.push({ role: "bot", text: "", pending: true });
  const payload = {
    conversationId: resumeAiConvId.value || undefined,
    surface: "resume" as const,
    pageContext: {
      route_path: route.fullPath,
      locale: locale.value,
      surface: "candidate_profile",
    },
    includeResume: true,
    message: q,
  };
  try {
    if (api.preferAiStream) {
      try {
        let acc = "";
        await api.postChatTurnStream(
          payload,
          (cid) => {
            resumeAiConvId.value = cid;
            localStorage.setItem(RESUME_AI_CONV_KEY, cid);
          },
          (chunk) => {
            acc += chunk;
            resumeAiLines.value[resumeAiLines.value.length - 1] = {
              role: "bot",
              text: acc,
              pending: false,
              streaming: true,
            };
          },
        );
        resumeAiLines.value[resumeAiLines.value.length - 1] = {
          role: "bot",
          text: acc.trim(),
          streaming: false,
        };
      } catch {
        const r = await api.postChatTurn(payload);
        resumeAiConvId.value = r.conversationId;
        localStorage.setItem(RESUME_AI_CONV_KEY, r.conversationId);
        resumeAiLines.value[resumeAiLines.value.length - 1] = { role: "bot", text: r.content };
      }
    } else {
      const r = await api.postChatTurn(payload);
      resumeAiConvId.value = r.conversationId;
      localStorage.setItem(RESUME_AI_CONV_KEY, r.conversationId);
      resumeAiLines.value[resumeAiLines.value.length - 1] = { role: "bot", text: r.content };
    }
  } catch (e: unknown) {
    resumeAiLines.value[resumeAiLines.value.length - 1] = {
      role: "err",
      text: e instanceof Error ? e.message : String(e),
    };
  } finally {
    resumeAiSending.value = false;
    await nextTick();
    resumeAiLogRef.value?.scrollTo(0, resumeAiLogRef.value.scrollHeight);
  }
}

onMounted(async () => {
  resumeAiConvId.value = localStorage.getItem(RESUME_AI_CONV_KEY);
  try {
    facets.value = await api.fetchJobFacets();
  } catch {
    facets.value = { locations: [], industryCategories: [], industryMacros: [], jobTypes: [] };
  }
  await loadProfile();
  await loadResume();
});
</script>

<style scoped>
.back {
  margin: 0 0 1rem;
}
.back a {
  color: var(--primary);
}
.card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 1rem 1.25rem;
  margin-bottom: 1.25rem;
}
.grid {
  display: grid;
  grid-template-columns: 8rem 1fr;
  gap: 0.5rem 1rem;
  align-items: center;
  margin: 0.75rem 0;
}
@media (max-width: 520px) {
  .grid {
    grid-template-columns: 1fr;
  }
}
.input {
  padding: 0.35rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-page);
  color: var(--text);
}
.file-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
  margin: 0.5rem 0;
}
.file-label {
  font-size: 0.9rem;
}
.ta {
  width: 100%;
  box-sizing: border-box;
  margin: 0.5rem 0;
  font-family: inherit;
  background: var(--bg-page);
  color: var(--text);
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 0.5rem;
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
.flex-1 {
  flex: 1;
  min-width: 0;
}
.resume-ai-log {
  max-height: 14rem;
  overflow: auto;
  font-size: 0.9rem;
  margin: 0.5rem 0;
}
.resume-ai-row {
  display: flex;
  gap: 0.5rem;
  align-items: center;
}
</style>
