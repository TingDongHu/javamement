<script setup lang="ts">
import { RouterLink } from "vue-router";
import { useI18n } from "vue-i18n";
import type { RecommendJobCard as RecJob } from "../api/client";
import { useDisplayLabels } from "../composables/useDisplayLabels";
import { useSalaryLabel } from "../composables/useSalaryLabel";

const props = withDefaults(defineProps<{ job: RecJob; showScore?: boolean }>(), { showScore: true });

const { t } = useI18n();
const { jobTypeLabel } = useDisplayLabels();
const { salaryLabel } = useSalaryLabel();
</script>

<template>
  <RouterLink :to="`/jobs/${job.job_id}`" class="card">
    <div v-if="showScore" class="score-pill">{{ t("meDash.similarity") }} {{ job.score.toFixed(3) }}</div>
    <div class="card-title">{{ job.title }}</div>
    <div class="card-company">{{ job.companyName?.trim() || t("recommendCard.companyUnknown") }}</div>
    <div class="card-primary">
      <span>{{ job.location?.trim() || t("recommendCard.locationTbd") }}</span>
      <span class="dot">·</span>
      <span>{{ job.jobType?.trim() ? jobTypeLabel(job.jobType) : t("recommendCard.typeTbd") }}</span>
      <span class="dot">·</span>
      <span class="sal">{{ salaryLabel(job) }}</span>
    </div>
    <div class="card-secondary">
      {{ job.industryMacro?.trim() || t("recommendCard.industryTbd") }}
    </div>
  </RouterLink>
</template>

<style scoped>
.card {
  position: relative;
  display: block;
  padding: 0.9rem 1rem 0.85rem;
  padding-right: clamp(0.65rem, 18vw, 5.5rem);
  border: 1px solid var(--border);
  border-radius: 10px;
  text-decoration: none;
  color: inherit;
  background: var(--bg-card);
  transition: box-shadow 0.15s;
  min-height: 5.5rem;
}
.card:hover {
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.08);
}
.score-pill {
  position: absolute;
  top: 0.65rem;
  right: 0.65rem;
  font-size: 0.72rem;
  color: var(--text-muted);
  max-width: min(42%, 7.5rem);
  text-align: right;
  line-height: 1.25;
  word-break: break-word;
}
.card-title {
  font-weight: 600;
  margin: 0 0 0.3rem;
  padding-right: 0.25rem;
  line-height: 1.35;
}
.card-company {
  font-size: 0.82rem;
  color: var(--text-muted);
  margin-bottom: 0.35rem;
}
.card-primary {
  font-size: 0.8rem;
  color: var(--text);
  line-height: 1.45;
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0.15rem 0.25rem;
}
.card-primary .dot {
  color: var(--text-muted);
  user-select: none;
}
.card-primary .sal {
  font-weight: 500;
}
.card-secondary {
  font-size: 0.75rem;
  color: var(--text-muted);
  margin-top: 0.35rem;
}
@media (max-width: 380px) {
  .card-primary .dot {
    display: none;
  }
  .card-primary span:not(.sal) {
    display: inline-block;
    width: 100%;
  }
}
</style>
