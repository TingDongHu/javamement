<template>
  <div class="box">
    <h1>{{ t("company.editTitle") }}</h1>
    <p class="hint">{{ t("company.editHint") }}</p>
    <p v-if="loadErr" class="err">{{ loadErr }}</p>
    <form v-else @submit.prevent="submit">
      <label>{{ t("company.name") }}</label>
      <input v-model="name" required class="input" />
      <label>{{ t("company.description") }}</label>
      <textarea v-model="description" class="ta" rows="4" />
      <p v-if="err" class="err">{{ err }}</p>
      <button class="btn primary" type="submit" :disabled="loading">{{ t("company.save") }}</button>
    </form>
    <p><RouterLink to="/employer">{{ t("company.goEmployer") }}</RouterLink></p>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from "vue";
import { RouterLink, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";
import type { CompanyDto } from "../api/client";

const { t } = useI18n();
const name = ref("");
const description = ref("");
const err = ref("");
const loadErr = ref("");
const loading = ref(false);
const router = useRouter();

onMounted(async () => {
  loadErr.value = "";
  try {
    const c: CompanyDto = await api.myCompany();
    name.value = c.name;
    description.value = c.description ?? "";
  } catch (e: unknown) {
    loadErr.value = e instanceof Error ? e.message : t("company.fail");
  }
});

async function submit() {
  err.value = "";
  loading.value = true;
  try {
    await api.updateCompany({
      name: name.value,
      description: description.value || undefined,
    });
    router.push("/employer");
  } catch (e: unknown) {
    err.value = e instanceof Error ? e.message : t("company.fail");
  } finally {
    loading.value = false;
  }
}
</script>

<style scoped>
.box {
  max-width: min(480px, 100%);
  margin: 2rem auto;
  width: 100%;
  box-sizing: border-box;
  background: var(--bg-card);
  padding: 1.5rem;
  border-radius: 8px;
  border: 1px solid var(--border);
}
.hint {
  color: var(--text-muted);
  font-size: 0.9rem;
}
label {
  display: block;
  margin-top: 0.75rem;
  font-size: 0.9rem;
}
.input,
.ta {
  width: 100%;
  box-sizing: border-box;
  margin-top: 0.25rem;
  padding: 0.45rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-page);
  color: var(--text);
}
.ta {
  resize: vertical;
  min-height: 6rem;
}
.btn {
  margin-top: 1rem;
  padding: 0.5rem 1rem;
  border-radius: 6px;
  border: none;
  cursor: pointer;
}
.btn.primary {
  background: var(--primary);
  color: #fff;
}
.err {
  color: var(--err);
  margin-top: 0.5rem;
}
</style>
