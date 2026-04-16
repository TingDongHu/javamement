<template>
  <div class="home">
    <section class="hero">
      <h1>{{ t("home.title") }}</h1>
      <p class="lead">{{ t("home.lead") }}</p>
      <div class="actions">
        <RouterLink class="btn primary" to="/jobs">{{ t("home.goJobs") }}</RouterLink>
        <RouterLink class="btn" to="/login">{{ t("home.goLoginRegister") }}</RouterLink>
      </div>
    </section>

    <section class="card hot">
      <h2>{{ t("home.hotTitle") }}</h2>
      <p v-if="hotLoading" class="muted">{{ t("jobs.loading") }}</p>
      <p v-else-if="hotErr" class="err">{{ hotErr }}</p>
      <div v-else class="grid">
        <RouterLink
          v-for="j in hotJobs"
          :key="j.id"
          :to="`/jobs/${j.id}`"
          class="job-card"
        >
          <div class="jc-title">{{ j.title }}</div>
          <div class="jc-meta">{{ j.companyName || dash }}</div>
          <div class="jc-meta">{{ j.industryCategory || j.industry || dash }} · {{ j.location || dash }}</div>
          <div v-if="j.jobType" class="jc-meta">{{ jobTypeLabel(j.jobType) }}</div>
          <div class="jc-sal">{{ salaryLabel(j) }}</div>
        </RouterLink>
      </div>
    </section>

    <section class="card">
      <h2>{{ t("home.apiSection") }}</h2>
      <button type="button" class="btn" :disabled="loading" @click="ping">{{ t("home.health") }}</button>
      <pre v-if="health" class="pre">{{ health }}</pre>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import { RouterLink } from "vue-router";
import { useI18n } from "vue-i18n";
import { useDisplayLabels } from "../composables/useDisplayLabels";
import { useSalaryLabel } from "../composables/useSalaryLabel";
import * as api from "../api/client";
import type { JobDto } from "../api/client";

const { t } = useI18n();
const { jobTypeLabel } = useDisplayLabels();
const { salaryLabel } = useSalaryLabel();
const dash = computed(() => t("meDash.dash"));
const loading = ref(false);
const health = ref("");
const hotJobs = ref<JobDto[]>([]);
const hotLoading = ref(true);
const hotErr = ref("");

async function ping() {
  loading.value = true;
  health.value = "";
  try {
    const data = await api.fetchHealth();
    health.value = JSON.stringify(data, null, 2);
  } catch (e: unknown) {
    health.value = e instanceof Error ? e.message : String(e);
  } finally {
    loading.value = false;
  }
}

onMounted(async () => {
  hotLoading.value = true;
  hotErr.value = "";
  try {
    hotJobs.value = await api.fetchHotJobs(8);
  } catch (e: unknown) {
    hotErr.value = e instanceof Error ? e.message : t("home.hotLoadFail");
  } finally {
    hotLoading.value = false;
  }
});
</script>

<style scoped>
.home {
  max-width: 52rem;
  margin: 0 auto;
  text-align: center;
}
.hero {
  margin-bottom: 2rem;
}
.lead {
  color: var(--text-muted);
  max-width: 42rem;
  margin: 0 auto 1rem;
  line-height: 1.6;
  text-align: center;
}
.actions {
  display: flex;
  gap: 0.75rem;
  justify-content: center;
  flex-wrap: wrap;
  margin: 1rem 0;
}
.btn {
  display: inline-block;
  padding: 0.5rem 1rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-card);
  text-decoration: none;
  color: var(--text);
  cursor: pointer;
}
.btn.primary {
  background: var(--primary);
  border-color: var(--primary);
  color: #fff;
}
.btn:disabled {
  opacity: 0.6;
}
.card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 1rem 1.25rem;
  margin-bottom: 1.25rem;
  text-align: left;
}
.card h2 {
  margin-top: 0;
}
.hot .grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(14rem, 1fr));
  gap: 0.75rem;
}
.job-card {
  display: block;
  padding: 0.75rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  text-decoration: none;
  color: inherit;
  transition: box-shadow 0.15s;
  background: var(--bg-page);
  text-align: left;
}
.job-card:hover {
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
}
.jc-title {
  font-weight: 600;
  margin-bottom: 0.35rem;
}
.jc-meta {
  font-size: 0.8rem;
  color: var(--text-muted);
}
.jc-sal {
  font-size: 0.85rem;
  margin-top: 0.35rem;
  color: var(--primary);
}
.pre {
  margin-top: 0.75rem;
  padding: 0.75rem;
  background: var(--pre-bg);
  color: var(--pre-fg);
  border-radius: 6px;
  overflow: auto;
  font-size: 0.8rem;
  border: 1px solid var(--border);
}
.muted {
  color: var(--text-muted);
}
.err {
  color: var(--err);
}
</style>
