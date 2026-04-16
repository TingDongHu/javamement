<template>
  <div>
    <h1>{{ t("meDash.title") }}</h1>
    <p class="top-links">
      <RouterLink to="/messages">{{ t("nav.messages") }}</RouterLink>
      ·
      <RouterLink to="/me/profile">{{ t("meDash.editProfile") }}</RouterLink>
    </p>

    <section class="card profile-summary">
      <h2>{{ t("meDash.profileSummaryTitle") }}</h2>
      <p class="hint">{{ t("meDash.profileSummaryHint") }}</p>
      <p v-if="summaryErr" class="err">{{ summaryErr }}</p>
      <dl v-else-if="summaryLoaded" class="dl-grid">
        <dt>{{ t("meDash.profileFieldCity") }}</dt>
        <dd>{{ displayOrDash(profileView.expectedCity) }}</dd>
        <dt>{{ t("meDash.profileFieldIndustry") }}</dt>
        <dd>{{ displayOrDash(profileView.expectedIndustry) }}</dd>
        <dt>{{ t("meDash.profileFieldYears") }}</dt>
        <dd>{{ yearsDisplay(profileView.yearsExperience) }}</dd>
        <dt>{{ t("meDash.profileFieldSalary") }}</dt>
        <dd>{{ salaryRangeDisplay }}</dd>
      </dl>
      <p v-else class="muted">{{ t("jobs.loading") }}</p>
      <div class="resume-block">
        <h3 class="sub-h">{{ t("meDash.resumePreviewLabel") }}</h3>
        <p v-if="!resumeTextTrim" class="hint">{{ t("meDash.resumeNotSaved") }}</p>
        <template v-else>
          <pre class="resume-snippet">{{ resumeVisibleText }}</pre>
          <button
            v-if="resumeFull.length > resumeSnippetLen"
            type="button"
            class="btn linkish"
            @click="resumeExpanded = !resumeExpanded"
          >
            {{ resumeExpanded ? t("meDash.resumeCollapse") : t("meDash.resumeExpand") }}
          </button>
        </template>
      </div>
      <p class="actions-row">
        <RouterLink class="btn primary" to="/me/profile">{{ t("meDash.goEditFull") }}</RouterLink>
      </p>
    </section>

    <section class="card">
      <h2>{{ t("meDash.recTitle") }}</h2>
      <p class="hint">{{ t("meDash.recHint") }}</p>
      <button class="btn" type="button" :disabled="recLoading" @click="loadRec">{{ t("meDash.refreshRec") }}</button>
      <p v-if="recErr" class="err">{{ recErr }}</p>
      <p v-if="!recLoading && !recScores.length" class="hint">{{ t("meDash.recEmpty") }}</p>
      <div v-if="recScores.length" class="rec-grid">
        <RecommendJobCard v-for="j in recScores" :key="j.job_id" :job="j" />
      </div>
    </section>

    <section class="card">
      <h2>{{ t("meDash.appsTitle") }}</h2>
      <button class="btn" type="button" :disabled="appLoading" @click="loadApps">{{ t("employer.refresh") }}</button>
      <p v-if="appErr" class="err">{{ appErr }}</p>
      <ul class="list">
        <li v-for="a in apps" :key="a.id">
          <RouterLink :to="`/jobs/${a.jobId}`">{{
            a.jobTitle || t("meDash.jobFallback", { id: a.jobId })
          }}</RouterLink>
          <span class="meta"
            >{{ t("meDash.statusWord") }}: {{ a.status }} · {{ a.createdAt }} ·
            <RouterLink :to="`/messages?applicationId=${a.id}`">{{ t("meDash.toMessages") }}</RouterLink></span
          >
        </li>
      </ul>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import { RouterLink } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { ApplicationDto, CandidateProfileDto, RecommendJobCard as RecDto } from "../api/client";
import RecommendJobCard from "../components/RecommendJobCard.vue";

const { t } = useI18n();

const resumeSnippetLen = 360;
const summaryLoaded = ref(false);
const summaryErr = ref("");
const profileView = ref<CandidateProfileDto>({
  expectedCity: null,
  expectedIndustry: null,
  yearsExperience: null,
  expectedSalaryMin: null,
  expectedSalaryMax: null,
});
const resumeFull = ref("");
const resumeExpanded = ref(false);

const resumeTextTrim = computed(() => resumeFull.value.trim());
const resumeVisibleText = computed(() => {
  const s = resumeFull.value;
  if (resumeExpanded.value || s.length <= resumeSnippetLen) return s;
  return s.slice(0, resumeSnippetLen) + "…";
});

const salaryRangeDisplay = computed(() => {
  const p = profileView.value;
  const a = p.expectedSalaryMin;
  const b = p.expectedSalaryMax;
  if (a == null && b == null) return t("meDash.dash");
  if (a != null && b != null) return `${a} – ${b}`;
  if (a != null) return `${a}+`;
  return `≤${b}`;
});

function displayOrDash(v: string | null | undefined) {
  if (v == null || String(v).trim() === "") return t("meDash.dash");
  return v;
}

const yearBuckets = ["应届", "1-3年", "3-5年", "5-10年", "10年以上"];

function yearsDisplay(raw: string | null | undefined) {
  if (raw == null || raw === "") return t("meDash.dash");
  const i = yearBuckets.indexOf(raw);
  if (i >= 0) return t(`meDash.yearOpt${i}` as "meDash.yearOpt0");
  return raw;
}

async function loadProfileSummary() {
  summaryErr.value = "";
  try {
    const [prof, resume] = await Promise.all([
      api.fetchCandidateProfile(),
      api.fetchMyResume(),
    ]);
    profileView.value = prof;
    resumeFull.value = resume?.fullText ?? "";
  } catch (e: unknown) {
    summaryErr.value = e instanceof Error ? e.message : t("meDash.loadFail");
  } finally {
    summaryLoaded.value = true;
  }
}

const recScores = ref<RecDto[]>([]);
const recLoading = ref(false);
const recErr = ref("");

const apps = ref<ApplicationDto[]>([]);
const appLoading = ref(false);
const appErr = ref("");

async function loadRec() {
  recLoading.value = true;
  recErr.value = "";
  try {
    recScores.value = (await api.fetchMyRecommendations(10)) || [];
  } catch (e: unknown) {
    recErr.value = e instanceof Error ? e.message : t("meDash.loadFail");
  } finally {
    recLoading.value = false;
  }
}

async function loadApps() {
  appLoading.value = true;
  appErr.value = "";
  try {
    apps.value = await api.fetchMyApplications();
  } catch (e: unknown) {
    appErr.value = e instanceof Error ? e.message : t("meDash.loadFail");
  } finally {
    appLoading.value = false;
  }
}

onMounted(async () => {
  await loadProfileSummary();
  await Promise.all([loadRec(), loadApps()]);
});
</script>

<style scoped>
.top-links {
  margin: 0 0 1rem;
}
.profile-summary .sub-h {
  margin: 1rem 0 0.35rem;
  font-size: 1rem;
}
.dl-grid {
  display: grid;
  grid-template-columns: 8rem 1fr;
  gap: 0.35rem 0.75rem;
  margin: 0.5rem 0;
  font-size: 0.9rem;
}
.dl-grid dt {
  color: var(--text-muted);
  margin: 0;
}
.dl-grid dd {
  margin: 0;
}
.resume-snippet {
  white-space: pre-wrap;
  font-size: 0.85rem;
  padding: 0.5rem 0.65rem;
  background: var(--bg-page);
  border: 1px solid var(--border);
  border-radius: 6px;
  max-height: 14rem;
  overflow: auto;
}
.btn.linkish {
  margin-top: 0.35rem;
  background: none;
  border: none;
  color: var(--primary);
  cursor: pointer;
  padding: 0;
  font-size: 0.85rem;
  text-decoration: underline;
}
.actions-row {
  margin: 0.75rem 0 0;
}
.muted {
  color: var(--text-muted);
}
.top-links a {
  color: var(--primary);
}
.card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 1rem 1.25rem;
  margin-bottom: 1.25rem;
}
.btn {
  padding: 0.45rem 1rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-card);
  color: var(--text);
  cursor: pointer;
}
.list {
  list-style: none;
  padding: 0;
}
.list li {
  padding: 0.5rem 0;
  border-bottom: 1px solid var(--border);
}
.list a {
  font-weight: 600;
  color: var(--primary);
  text-decoration: none;
}
.meta {
  display: block;
  font-size: 0.85rem;
  color: var(--text-muted);
}
.rec-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 280px), 1fr));
  gap: 0.75rem;
  margin-top: 0.75rem;
}
.err {
  color: var(--err);
}
.hint {
  font-size: 0.85rem;
  color: var(--text-muted);
}
</style>
