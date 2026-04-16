<template>
  <div>
    <p class="back">
      <RouterLink to="/employer">{{ t("employer.backToHub") }}</RouterLink>
    </p>
    <h1 v-if="job">{{ job.title }}</h1>
    <h1 v-else>{{ t("employer.applicantsTitle") }}</h1>
    <p v-if="job" class="sub">{{ t("employer.applicantsSubtitle") }}</p>

    <section class="card">
      <button class="btn" type="button" :disabled="loading" @click="load">{{ t("employer.refresh") }}</button>
      <p v-if="err" class="err">{{ err }}</p>
      <ul class="list">
        <li v-for="a in received" :key="a.id">
          {{ t("employer.candidate") }} {{ a.candidateEmail }}（id {{ a.candidateId }}）· {{ a.status }} ·
          {{ a.createdAt }} ·
          <RouterLink :to="`/employer/messages?applicationId=${a.id}`">{{ t("employer.sendMsg") }}</RouterLink>
        </li>
      </ul>
      <p v-if="!loading && !err && received.length === 0" class="muted">{{ t("employer.noApplicants") }}</p>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from "vue";
import { RouterLink, useRoute } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { ApplicationDto, JobDto } from "../api/client";

const { t } = useI18n();
const route = useRoute();

const job = ref<JobDto | null>(null);
const received = ref<ApplicationDto[]>([]);
const loading = ref(false);
const err = ref("");

async function load() {
  const jobId = Number(route.params.jobId);
  if (Number.isNaN(jobId)) {
    err.value = t("employer.enterJobId");
    return;
  }
  loading.value = true;
  err.value = "";
  try {
    job.value = await api.fetchEmployerJob(jobId);
    received.value = await api.fetchEmployerApplications(jobId);
  } catch (e: unknown) {
    err.value = e instanceof Error ? e.message : t("employer.loadListFail");
  } finally {
    loading.value = false;
  }
}

watch(
  () => route.params.jobId,
  () => {
    load();
  },
);

onMounted(load);
</script>

<style scoped>
.back {
  margin-bottom: 0.75rem;
}
.back a {
  color: var(--primary);
}
.sub {
  color: var(--text-muted);
  font-size: 0.9rem;
  margin-top: -0.25rem;
}
.card {
  background: var(--bg-card);
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 1rem 1.25rem;
  margin-bottom: 1.25rem;
}
.btn {
  margin-bottom: 0.75rem;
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
  padding: 0.35rem 0;
  border-bottom: 1px solid var(--border);
}
.list a {
  color: var(--primary);
}
.muted {
  color: var(--text-muted);
  font-size: 0.9rem;
}
.err {
  color: var(--err);
}
</style>
