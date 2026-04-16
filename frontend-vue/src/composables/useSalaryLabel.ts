import { useI18n } from "vue-i18n";
import type { JobDto } from "../api/client";

/** 与首页/列表一致的薪资展示（元/月 → k 区间） */
export function useSalaryLabel() {
  const { t } = useI18n();

  function salaryLabel(j: Pick<JobDto, "salaryMin" | "salaryMax">): string {
    if (j.salaryMin == null && j.salaryMax == null) return t("jobs.salary");
    return `${(j.salaryMin ?? 0) / 1000}k-${(j.salaryMax ?? 0) / 1000}k`;
  }

  return { salaryLabel };
}
