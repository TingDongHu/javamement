<template>
  <div>
    <div class="head">
      <RouterLink class="btn ghost" to="/employer">{{ t("employer.backToHub") }}</RouterLink>
      <h1>{{ t("employer.candPreviewTitle") }}</h1>
    </div>

    <section v-if="loading" class="card">
      <p class="hint">{{ t("jobs.loading") }}</p>
    </section>
    <section v-else-if="err" class="card">
      <p class="err">{{ err }}</p>
    </section>
    <section v-else-if="data" class="card">
      <p class="name">{{ data.displayName?.trim() || data.email }}</p>
      <p class="meta">{{ data.email }}</p>
      <div class="grid">
        <p v-if="data.expectedCity">
          <span class="lab">{{ t("employer.candRecCity") }}</span> {{ data.expectedCity }}
        </p>
        <p v-if="data.expectedIndustry">
          <span class="lab">{{ t("employer.candPreviewIndustry") }}</span> {{ data.expectedIndustry }}
        </p>
        <p v-if="data.yearsExperience">
          <span class="lab">{{ t("employer.candRecYears") }}</span> {{ data.yearsExperience }}
        </p>
        <p v-if="data.expectedSalaryMin != null || data.expectedSalaryMax != null">
          <span class="lab">{{ t("employer.candPreviewSalary") }}</span>
          {{ data.expectedSalaryMin ?? "—" }} — {{ data.expectedSalaryMax ?? "—" }}
        </p>
      </div>
      <h2 class="sub">{{ t("employer.candPreviewResume") }}</h2>
      <p v-if="data.resumeTitle" class="resume-title">{{ data.resumeTitle }}</p>
      <p v-if="data.resumeSummary" class="summary">{{ data.resumeSummary }}</p>
      <pre v-if="data.resumeFullText" class="full">{{ data.resumeFullText }}</pre>
      <p v-else class="hint">{{ t("employer.candPreviewNoResume") }}</p>
      <p class="hint ro">{{ t("employer.candPreviewReadOnly") }}</p>
    </section>
  </div>
</template>

<script setup lang="ts">
import axios from "axios";
import { onMounted, ref } from "vue";
import { RouterLink, useRoute } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { EmployerCandidatePreview } from "../api/client";

const { t } = useI18n();
const route = useRoute();

const loading = ref(true);
const err = ref("");
const data = ref<EmployerCandidatePreview | null>(null);

onMounted(async () => {
  const id = Number(route.params.userId);
  if (!Number.isFinite(id) || id <= 0) {
    err.value = t("employer.candPreviewBadId");
    loading.value = false;
    return;
  }
  try {
    data.value = await api.fetchEmployerCandidatePreview(id);
  } catch (e: unknown) {
    if (axios.isAxiosError(e) && e.response?.status === 403) {
      err.value = t("employer.candPreviewForbidden");
    } else if (axios.isAxiosError(e) && e.response?.status === 404) {
      err.value = t("employer.candPreviewNotFound");
    } else {
      err.value = e instanceof Error ? e.message : t("employer.candRecFail");
    }
  } finally {
    loading.value = false;
  }
});
</script>

<style scoped>
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem;
  margin-bottom: 1rem;
}
.head h1 {
  margin: 0;
  font-size: 1.25rem;
}
.card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 1rem 1.25rem;
}
.name {
  font-weight: 600;
  font-size: 1.1rem;
  margin: 0 0 0.25rem;
}
.meta {
  margin: 0 0 1rem;
  font-size: 0.9rem;
  color: var(--text-muted);
}
.grid {
  display: grid;
  gap: 0.35rem;
  margin-bottom: 1rem;
  font-size: 0.95rem;
}
.lab {
  color: var(--text-muted);
  margin-right: 0.35rem;
}
.sub {
  font-size: 1rem;
  margin: 0 0 0.5rem;
}
.resume-title {
  font-weight: 500;
  margin: 0 0 0.5rem;
}
.summary {
  margin: 0 0 0.75rem;
  white-space: pre-wrap;
  line-height: 1.5;
}
.full {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 0.9rem;
  line-height: 1.55;
  max-height: min(70vh, 36rem);
  overflow: auto;
  padding: 0.75rem;
  background: var(--bg-muted, rgba(0, 0, 0, 0.04));
  border-radius: 8px;
}
.hint.ro {
  margin-top: 1rem;
  font-size: 0.85rem;
}
.err {
  color: var(--err, #c00);
}
.btn.ghost {
  display: inline-block;
  padding: 0.35rem 0.65rem;
  border: 1px solid var(--border);
  border-radius: 6px;
  text-decoration: none;
  color: inherit;
  font-size: 0.9rem;
}
</style>
