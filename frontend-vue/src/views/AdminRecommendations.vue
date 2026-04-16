<template>
  <div class="wrap">
    <h1>{{ t("adminRec.title") }}</h1>
    <p class="hint">{{ t("adminRec.hint") }}</p>
    <div class="row">
      <button type="button" class="btn primary" :disabled="busy" @click="triggerRebuild">
        {{ t("adminRec.trigger") }}
      </button>
      <button type="button" class="btn" :disabled="busy" @click="loadStatus">
        {{ t("adminRec.refreshStatus") }}
      </button>
    </div>
    <p v-if="err" class="err">{{ err }}</p>
    <p v-if="info" class="ok">{{ info }}</p>
    <section v-if="status" class="card">
      <dl class="dl">
        <dt>{{ t("adminRec.runId") }}</dt>
        <dd>{{ status.id }}</dd>
        <dt>{{ t("adminRec.status") }}</dt>
        <dd>{{ status.status }}</dd>
        <dt>{{ t("adminRec.jobRows") }}</dt>
        <dd>{{ status.jobSimilarRows ?? "—" }}</dd>
        <dt>{{ t("adminRec.candRows") }}</dt>
        <dd>{{ status.candidateRecRows ?? "—" }}</dd>
        <dt>{{ t("adminRec.message") }}</dt>
        <dd>{{ status.message || "—" }}</dd>
      </dl>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { RecommendationRebuildRunDto } from "../api/client";

const { t } = useI18n();
const busy = ref(false);
const err = ref("");
const info = ref("");
const status = ref<RecommendationRebuildRunDto | null>(null);

async function loadStatus() {
  err.value = "";
  try {
    status.value = await api.adminLatestRecommendationRebuildStatus();
  } catch (e: unknown) {
    err.value = e instanceof Error ? e.message : t("adminRec.fail");
    status.value = null;
  }
}

async function triggerRebuild() {
  busy.value = true;
  err.value = "";
  info.value = "";
  try {
    const r = await api.adminTriggerRecommendationRebuild();
    info.value = `${t("adminRec.ok")}: run #${r.runId}`;
    await loadStatus();
  } catch (e: unknown) {
    err.value = e instanceof Error ? e.message : t("adminRec.fail");
  } finally {
    busy.value = false;
  }
}

onMounted(() => {
  void loadStatus();
});
</script>

<style scoped>
.wrap {
  max-width: 40rem;
}
.hint {
  color: var(--text-muted);
  font-size: 0.9rem;
}
.row {
  display: flex;
  gap: 0.75rem;
  margin: 1rem 0;
  flex-wrap: wrap;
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
.card {
  margin-top: 1rem;
  padding: 1rem;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-card);
}
.dl {
  display: grid;
  grid-template-columns: 10rem 1fr;
  gap: 0.35rem 1rem;
  margin: 0;
}
.dl dt {
  color: var(--text-muted);
  margin: 0;
}
</style>
