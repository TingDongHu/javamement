<template>
  <div>
    <h1>{{ t("browse.title") }}</h1>
    <p class="hint">{{ t("browse.pickMacro") }} + {{ t("browse.pickType") }}</p>
    <div class="row">
      <select v-model="industryMacro" class="input">
        <option value="">{{ t("jobs.all") }}</option>
        <option v-for="m in facets?.industryMacros || []" :key="m" :value="m">{{ m }}</option>
      </select>
      <select v-model="industryCategory" class="input">
        <option value="">{{ t("browse.pickFine") }}</option>
        <option v-for="c in facets?.industryCategories || []" :key="c" :value="c">{{ c }}</option>
      </select>
      <select v-model="jobType" class="input">
        <option value="">{{ t("jobs.all") }}</option>
        <option v-for="jt in facets?.jobTypes || []" :key="jt" :value="jt">{{ jt }}</option>
      </select>
      <button type="button" class="btn primary" @click="apply">{{ t("browse.apply") }}</button>
    </div>
    <p v-if="loading">{{ t("jobs.loading") }}</p>
    <p v-if="err" class="err">{{ err }}</p>
    <p v-if="!loading && totalElements > 0" class="total">{{ t("jobs.total", { n: totalElements }) }}</p>
    <div class="cards">
      <RouterLink v-for="j in items" :key="j.id" :to="`/jobs/${j.id}`" class="card">
        <div class="card-title">{{ j.title }}</div>
        <div class="card-meta">{{ j.companyName || "—" }}</div>
        <div class="card-meta">
          {{ j.industryCategory || j.industry || "—" }} · {{ jobTypeLabel(j.jobType) }} · {{ j.location }}
        </div>
      </RouterLink>
    </div>
    <p v-if="!loading && items.length === 0">{{ t("jobs.empty") }}</p>
    <div v-if="!loading && totalPages > 1" class="pager">
      <button type="button" class="btn" :disabled="page <= 0" @click="goPage(page - 1)">
        {{ t("jobs.prev") }}
      </button>
      <span class="page-info">{{ t("jobs.page", { current: page + 1, total: totalPages }) }}</span>
      <button type="button" class="btn" :disabled="page >= totalPages - 1" @click="goPage(page + 1)">
        {{ t("jobs.next") }}
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from "vue";
import { RouterLink, useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { JobDto, JobFacetsDto } from "../api/client";
import { useDisplayLabels } from "../composables/useDisplayLabels";

const { t } = useI18n();
const { jobTypeLabel } = useDisplayLabels();
const route = useRoute();
const router = useRouter();
const items = ref<JobDto[]>([]);
const facets = ref<JobFacetsDto | null>(null);
const industryMacro = ref("");
const industryCategory = ref("");
const jobType = ref("");
const loading = ref(false);
const err = ref("");
const page = ref(0);
const totalPages = ref(0);
const totalElements = ref(0);
const pageSize = 12;

async function goPage(p: number) {
  page.value = Math.max(0, p);
  await fetchList();
}

async function fetchList() {
  loading.value = true;
  err.value = "";
  try {
    const data = await api.fetchJobs({
      industryMacro: industryMacro.value || undefined,
      industryCategory: industryCategory.value || undefined,
      jobType: jobType.value || undefined,
      page: page.value,
      size: pageSize,
    });
    items.value = data.content;
    totalPages.value = data.totalPages ?? 0;
    totalElements.value = data.totalElements ?? data.content.length;
  } catch (e: unknown) {
    err.value = e instanceof Error ? e.message : t("messages.loadFail");
  } finally {
    loading.value = false;
  }
}

function apply() {
  page.value = 0;
  router.replace({
    query: {
      macro: industryMacro.value || undefined,
      ic: industryCategory.value || undefined,
      jt: jobType.value || undefined,
    },
  });
  fetchList();
}

onMounted(async () => {
  try {
    facets.value = await api.fetchJobFacets();
  } catch {
    facets.value = { locations: [], industryCategories: [], industryMacros: [], jobTypes: [] };
  }
  const q = route.query;
  industryMacro.value = typeof q.macro === "string" ? q.macro : "";
  industryCategory.value = typeof q.ic === "string" ? q.ic : "";
  jobType.value = typeof q.jt === "string" ? q.jt : "";
  await fetchList();
});
</script>

<style scoped>
.hint {
  color: var(--text-muted);
  margin-bottom: 1rem;
}
.total {
  font-size: 0.85rem;
  color: var(--text-muted);
  margin: 0 0 0.75rem;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  align-items: center;
  margin-bottom: 1rem;
}
.input {
  padding: 0.4rem 0.5rem;
  min-width: min(10rem, 100%);
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-card);
  color: var(--text);
}
.btn {
  padding: 0.45rem 1rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-card);
  color: var(--text);
  cursor: pointer;
}
.btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.btn.primary {
  border-color: var(--primary);
  background: var(--primary);
  color: #fff;
}
.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 280px), 1fr));
  gap: 0.75rem;
}
.card {
  display: block;
  padding: 0.9rem 1rem;
  border: 1px solid var(--border);
  border-radius: 10px;
  text-decoration: none;
  color: inherit;
  background: var(--bg-card);
  transition: box-shadow 0.15s;
}
.card:hover {
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.08);
}
.card-title {
  font-weight: 600;
  margin-bottom: 0.35rem;
}
.card-meta {
  font-size: 0.8rem;
  color: var(--text-muted);
}
.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 1rem;
  margin-top: 1.5rem;
  flex-wrap: wrap;
}
.page-info {
  font-size: 0.9rem;
  color: var(--text-muted);
}
.err {
  color: var(--err);
}
</style>
