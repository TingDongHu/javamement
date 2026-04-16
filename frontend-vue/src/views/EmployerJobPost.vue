<template>
  <div>
    <p class="back">
      <RouterLink to="/employer">{{ t("employer.backToHub") }}</RouterLink>
    </p>
    <h1>{{ t("employer.publishTitle") }}</h1>

    <section class="card">
      <label>{{ t("employer.labelTitle") }}</label>
      <input v-model="form.title" class="input" />
      <label>{{ t("employer.labelDesc") }}</label>
      <textarea v-model="form.description" class="ta" rows="5" />
      <label>{{ t("employer.labelCity") }}</label>
      <input v-model="form.location" class="input" />
      <label>{{ t("employer.labelJobType") }}</label>
      <input v-model="form.jobType" class="input" />
      <label>{{ t("employer.labelIndustry") }}</label>
      <input v-model="form.industry" class="input" :placeholder="t('employer.phIndustry')" />
      <label>{{ t("employer.labelIndustryCat") }}</label>
      <input v-model="form.industryCategory" class="input" :placeholder="t('employer.phIndustryCat')" />
      <div class="row">
        <label>{{ t("employer.salaryMin") }}</label>
        <input v-model.number="form.salaryMin" type="number" class="input" />
        <label>{{ t("employer.salaryMax") }}</label>
        <input v-model.number="form.salaryMax" type="number" class="input" />
      </div>
      <button class="btn primary" type="button" :disabled="creating" @click="() => doCreate(false)">
        {{ creating ? t("employer.creating") : t("employer.saveDraft") }}
      </button>
      <button class="btn" type="button" :disabled="creating" @click="() => doCreate(true)">
        {{ t("employer.publishNow") }}
      </button>
      <p v-if="createMsg" :class="createErr ? 'err' : 'ok'">{{ createMsg }}</p>
    </section>
  </div>
</template>

<script setup lang="ts">
import { ref } from "vue";
import { RouterLink, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import * as api from "../api/client";

const { t } = useI18n();
const router = useRouter();

const form = ref({
  title: "",
  description: "",
  location: "",
  jobType: "FULL_TIME",
  industry: "",
  industryCategory: "",
  salaryMin: undefined as number | undefined,
  salaryMax: undefined as number | undefined,
});

const creating = ref(false);
const createMsg = ref("");
const createErr = ref(false);

async function doCreate(publish: boolean) {
  creating.value = true;
  createMsg.value = "";
  try {
    const j = await api.createJob({
      title: form.value.title,
      description: form.value.description,
      location: form.value.location,
      jobType: form.value.jobType,
      industry: form.value.industry || undefined,
      industryCategory: form.value.industryCategory || undefined,
      salaryMin: form.value.salaryMin,
      salaryMax: form.value.salaryMax,
    });
    if (publish) {
      await api.publishJob(j.id);
      createMsg.value = t("employer.publishedMsg", { id: j.id });
    } else {
      createMsg.value = t("employer.draftMsg", { id: j.id });
    }
    createErr.value = false;
    await router.push("/employer");
  } catch (e: unknown) {
    createMsg.value = e instanceof Error ? e.message : t("employer.createFail");
    createErr.value = true;
  } finally {
    creating.value = false;
  }
}
</script>

<style scoped>
.back {
  margin-bottom: 0.75rem;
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
label {
  display: block;
  margin-top: 0.5rem;
  font-size: 0.85rem;
  color: var(--text-muted);
}
.input {
  width: 100%;
  box-sizing: border-box;
  padding: 0.4rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-page);
  color: var(--text);
}
.ta {
  width: 100%;
  box-sizing: border-box;
  font-family: inherit;
  background: var(--bg-page);
  color: var(--text);
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 0.4rem 0.5rem;
}
.row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.5rem;
}
.btn {
  margin-top: 0.75rem;
  margin-right: 0.5rem;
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
</style>
