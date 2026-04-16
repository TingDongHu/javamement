<template>
  <div>
    <div class="head">
      <h1>{{ t("employer.title") }}</h1>
      <RouterLink class="btn primary" to="/employer/jobs/new">{{ t("employer.navPostJob") }}</RouterLink>
    </div>

    <section v-if="companyLoading" class="card">
      <p class="hint">{{ t("jobs.loading") }}</p>
    </section>
    <section v-else-if="companyErr" class="card">
      <p class="err">{{ companyErr }}</p>
      <RouterLink class="btn primary" to="/company/new">{{ t("employer.companyCreate") }}</RouterLink>
    </section>
    <section v-else-if="company" class="card company-card">
      <h2>{{ t("employer.companyCardTitle") }}</h2>
      <p class="co-name">{{ company.name }}</p>
      <p v-if="company.description" class="co-desc">{{ company.description }}</p>
      <p class="hint">
        {{ t("employer.companyVerify") }}：{{ company.verificationStatus ?? "—" }}
      </p>
      <RouterLink class="btn" to="/company/edit">{{ t("employer.companyEdit") }}</RouterLink>
    </section>
    <section v-else class="card">
      <p class="hint">{{ t("employer.companyNoData") }}</p>
      <RouterLink class="btn primary" to="/company/new">{{ t("employer.companyCreate") }}</RouterLink>
    </section>

    <section class="card cand-rec">
      <h2>{{ t("employer.candRecTitle") }}</h2>
      <p class="hint">{{ t("employer.candRecHint") }}</p>
      <p class="hint">{{ t("employer.candRecTenantHint") }}</p>
      <div class="row">
        <select v-model="recJobId" class="input">
          <option value="">{{ t("employer.candRecPickJob") }}</option>
          <option v-for="j in publishedJobs" :key="j.id" :value="j.id">
            #{{ j.id }} — {{ j.title }}
          </option>
        </select>
        <button
          type="button"
          class="btn primary"
          :disabled="recLoading || recJobId === '' || recJobId == null"
          @click="loadRec"
        >
          {{ recLoading ? t("employer.candRecLoading") : t("employer.candRecLoad") }}
        </button>
      </div>
      <p v-if="recErr" class="err">{{ recErr }}</p>
      <p v-if="recEmptyHint" class="hint">{{ recEmptyHint }}</p>
      <div v-if="recItems.length" class="rec-grid">
        <RouterLink
          v-for="c in recItems"
          :key="c.userId"
          :to="`/employer/candidates/${c.userId}`"
          class="rec-card"
        >
          <div class="rec-card-head">
            <span class="name">{{ c.displayName || c.email }}</span>
            <span class="score">{{ t("employer.candRecScore") }} {{ c.score.toFixed(3) }}</span>
          </div>
          <div class="rec-meta">
            <span v-if="c.expectedCity">{{ t("employer.candRecCity") }}：{{ c.expectedCity }}</span>
            <span v-if="c.yearsExperience">{{ t("employer.candRecYears") }}：{{ c.yearsExperience }}</span>
          </div>
          <div class="rec-card-foot" @click.prevent.stop>
            <a class="link" :href="`mailto:${c.email}`" @click.stop>{{ t("employer.candRecMail") }}</a>
            <button type="button" class="btn sm ghost" @click.stop="copyEmail(c.email)">
              {{ copyId === c.userId ? t("employer.candRecCopied") : t("employer.candRecCopyEmail") }}
            </button>
          </div>
        </RouterLink>
      </div>
    </section>

    <section class="card">
      <h2>{{ t("employer.myJobs") }}</h2>
      <button class="btn" type="button" :disabled="listLoading" @click="loadList">{{ t("employer.refresh") }}</button>
      <p v-if="listErr" class="err">{{ listErr }}</p>
      <table class="tbl">
        <thead>
          <tr>
            <th>{{ t("employer.id") }}</th>
            <th>{{ t("employer.labelTitle") }}</th>
            <th>{{ t("employer.status") }}</th>
            <th>{{ t("employer.action") }}</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="j in jobs" :key="j.id">
            <td>{{ j.id }}</td>
            <td>
              <RouterLink :to="`/jobs/${j.id}`">{{ j.title }}</RouterLink>
            </td>
            <td>{{ j.status }}</td>
            <td class="act">
              <RouterLink class="link" :to="`/employer/jobs/${j.id}/applicants`">{{
                t("employer.viewApplicants")
              }}</RouterLink>
              <button
                v-if="j.status === 'DRAFT'"
                type="button"
                class="btn sm"
                @click="publish(j.id)"
              >
                {{ t("employer.publish") }}
              </button>
              <button
                v-if="j.status === 'PUBLISHED'"
                type="button"
                class="btn sm"
                @click="closeJob(j.id)"
              >
                {{ t("employer.close") }}
              </button>
              <button
                v-if="j.status === 'CLOSED'"
                type="button"
                class="btn sm"
                @click="relistJob(j.id)"
              >
                {{ t("employer.relist") }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </section>
  </div>
</template>

<script setup lang="ts">
import axios from "axios";
import { computed, onMounted, ref } from "vue";
import { RouterLink } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { CompanyDto, JobDto, RecommendCandidateCard } from "../api/client";

const { t } = useI18n();

const jobs = ref<JobDto[]>([]);
const listLoading = ref(false);
const listErr = ref("");

const company = ref<CompanyDto | null>(null);
const companyLoading = ref(true);
const companyErr = ref("");

const recJobId = ref<string | number>("");
const recLoading = ref(false);
const recErr = ref("");
const recItems = ref<RecommendCandidateCard[]>([]);
const recEmptyHint = ref("");
const copyId = ref<number | null>(null);

const publishedJobs = computed(() => jobs.value.filter((j) => j.status === "PUBLISHED"));

function recErrorMessage(e: unknown): string {
  if (axios.isAxiosError(e)) {
    const st = e.response?.status;
    const data = e.response?.data as { message?: string } | undefined;
    const msg = data?.message && typeof data.message === "string" ? data.message : "";
    if (st === 400 && msg.includes("no_candidates_with_resume_text")) {
      return t("employer.candRecNoResumePool");
    }
    if (st === 502 || st === 503 || st === 504) {
      // 优先展示后端明细（如 python_http_401、python_unreachable），便于核对 base-url 与 API Key
      if (msg) {
        return msg.length > 500 ? `${msg.slice(0, 500)}…` : msg;
      }
      return t("employer.candRecEmptyService");
    }
    if (data?.message && typeof data.message === "string") {
      return data.message;
    }
    if (e.message?.includes("Network Error")) {
      return t("employer.candRecEmptyService");
    }
  }
  return e instanceof Error ? e.message : t("employer.candRecFail");
}

async function loadCompany() {
  companyLoading.value = true;
  companyErr.value = "";
  company.value = null;
  try {
    company.value = await api.myCompany();
  } catch (e: unknown) {
    if (axios.isAxiosError(e) && e.response?.status === 404) {
      company.value = null;
    } else {
      companyErr.value = t("employer.loadListFail");
    }
  } finally {
    companyLoading.value = false;
  }
}

async function loadList() {
  listLoading.value = true;
  listErr.value = "";
  try {
    const page = await api.fetchEmployerJobs(0, 100);
    jobs.value = page.content;
  } catch (e: unknown) {
    listErr.value = e instanceof Error ? e.message : t("employer.loadListFail");
  } finally {
    listLoading.value = false;
  }
}

async function loadRec() {
  const id = Number(recJobId.value);
  if (!Number.isFinite(id) || id <= 0) {
    recErr.value = t("employer.candRecPickJob");
    return;
  }
  recLoading.value = true;
  recErr.value = "";
  recEmptyHint.value = "";
  recItems.value = [];
  copyId.value = null;
  try {
    recItems.value = await api.fetchRecommendedCandidates(id, 10);
    if (recItems.value.length === 0) {
      recEmptyHint.value = t("employer.candRecEmpty");
    }
  } catch (e: unknown) {
    recErr.value = recErrorMessage(e);
    if (axios.isAxiosError(e) && (e.response?.status === 502 || e.response?.status === 503)) {
      recEmptyHint.value = "";
    }
  } finally {
    recLoading.value = false;
  }
}

async function copyEmail(email: string) {
  try {
    await navigator.clipboard.writeText(email);
    const uid = recItems.value.find((x) => x.email === email)?.userId;
    copyId.value = uid ?? null;
    setTimeout(() => {
      copyId.value = null;
    }, 2000);
  } catch {
    recErr.value = t("employer.candRecFail");
  }
}

async function publish(id: number) {
  try {
    await api.publishJob(id);
    await loadList();
  } catch (e: unknown) {
    listErr.value = e instanceof Error ? e.message : t("employer.publishFail");
  }
}

async function relistJob(id: number) {
  try {
    await api.publishJob(id);
    await loadList();
  } catch (e: unknown) {
    listErr.value = e instanceof Error ? e.message : t("employer.publishFail");
  }
}

async function closeJob(id: number) {
  try {
    await api.closeJob(id);
    await loadList();
  } catch (e: unknown) {
    listErr.value = e instanceof Error ? e.message : t("employer.closeFail");
  }
}

onMounted(async () => {
  await loadCompany();
  await loadList();
});
</script>

<style scoped>
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 1rem;
}
.head h1 {
  margin: 0;
}
.company-card .co-name {
  font-weight: 600;
  margin: 0.35rem 0 0.25rem;
  font-size: 1.05rem;
}
.company-card .co-desc {
  margin: 0 0 0.5rem;
  font-size: 0.9rem;
  line-height: 1.45;
  white-space: pre-wrap;
}
.card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 1rem 1.25rem;
  margin-bottom: 1.25rem;
}
.btn {
  display: inline-block;
  margin-top: 0.75rem;
  margin-right: 0.5rem;
  padding: 0.45rem 1rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-card);
  color: var(--text);
  cursor: pointer;
  text-decoration: none;
  font-size: 0.9rem;
}
.btn.primary {
  background: var(--primary);
  border-color: var(--primary);
  color: #fff;
  margin-top: 0;
}
.btn.sm {
  margin-top: 0;
  padding: 0.25rem 0.5rem;
  font-size: 0.85rem;
}
.tbl {
  width: 100%;
  border-collapse: collapse;
  margin-top: 0.5rem;
  font-size: 0.9rem;
}
.tbl th,
.tbl td {
  border: 1px solid var(--border);
  padding: 0.4rem 0.5rem;
}
.tbl a {
  color: var(--primary);
}
.act {
  white-space: nowrap;
}
.link {
  margin-right: 0.5rem;
  color: var(--primary);
  font-size: 0.85rem;
}
.err {
  color: var(--err);
}
.hint {
  font-size: 0.85rem;
  color: var(--text-muted);
  margin: 0.25rem 0 0.75rem;
}
.cand-rec .row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  align-items: center;
  margin-bottom: 0.5rem;
}
.input {
  padding: 0.4rem 0.5rem;
  min-width: min(16rem, 100%);
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-card);
  color: var(--text);
}
.rec-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(16rem, 1fr));
  gap: 0.65rem;
  margin: 0.75rem 0 0;
}
.rec-card {
  display: block;
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 0.75rem 0.85rem;
  background: var(--bg-card);
  text-decoration: none;
  color: inherit;
  transition: box-shadow 0.15s;
}
.rec-card:hover {
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.08);
}
.rec-card-head {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 0.35rem;
  font-size: 0.9rem;
}
.rec-card-head .name {
  font-weight: 600;
}
.rec-card-head .score {
  font-size: 0.78rem;
  color: var(--text-muted);
}
.rec-meta {
  font-size: 0.8rem;
  color: var(--text-muted);
  margin-top: 0.35rem;
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem 1rem;
}
.rec-card-foot {
  margin-top: 0.5rem;
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  align-items: center;
}
.btn.ghost {
  background: transparent;
}
</style>
