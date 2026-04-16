import { useI18n } from "vue-i18n";

/** 展示层：角色 / 职位类型（API 仍为英文枚举） */
export function useDisplayLabels() {
  const { t } = useI18n();

  function roleLabel(role: string | null | undefined): string {
    if (!role) return "";
    if (role === "CANDIDATE") return t("role.candidate");
    if (role === "EMPLOYER") return t("role.employer");
    return role;
  }

  function jobTypeLabel(code: string | null | undefined): string {
    if (!code) return "—";
    const key = `jobType.${code}`;
    const translated = t(key);
    if (translated === key) return t("jobType.OTHER");
    return translated;
  }

  return { roleLabel, jobTypeLabel };
}
