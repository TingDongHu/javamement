import { createI18n } from "vue-i18n";
import zhCN from "./zh-CN";
import en from "./en";

const saved = typeof localStorage !== "undefined" ? localStorage.getItem("locale") : null;

export const i18n = createI18n({
  legacy: false,
  locale: saved === "en" ? "en" : "zh-CN",
  fallbackLocale: "zh-CN",
  messages: {
    "zh-CN": zhCN,
    en,
  },
});

export type MessageSchema = typeof zhCN;
