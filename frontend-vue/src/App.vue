<template>
  <div class="layout">
    <nav class="nav">
      <RouterLink to="/" class="brand">
        <span class="brand-text">{{ t("brand") }}</span>
        <span class="brand-sub">{{ t("brandSubtitle") }}</span>
      </RouterLink>
      <RouterLink to="/">{{ t("nav.home") }}</RouterLink>
      <RouterLink to="/jobs">{{ t("nav.jobs") }}</RouterLink>
      <RouterLink to="/browse">{{ t("nav.browse") }}</RouterLink>
      <template v-if="auth.isLoggedIn">
        <span class="who"
          >{{ auth.email }} ({{ roleLabel(auth.role) }})</span
        >
        <RouterLink v-if="auth.role === 'CANDIDATE'" to="/messages">{{ t("nav.messages") }}</RouterLink>
        <RouterLink v-if="auth.role === 'EMPLOYER'" to="/employer/messages">{{
          t("nav.messages")
        }}</RouterLink>
        <RouterLink v-if="auth.role === 'CANDIDATE'" to="/me">{{ t("nav.candidate") }}</RouterLink>
        <RouterLink v-if="auth.role === 'EMPLOYER'" to="/employer">{{ t("nav.employer") }}</RouterLink>
        <a href="#" class="link" @click.prevent="logout">{{ t("nav.logout") }}</a>
      </template>
      <template v-else>
        <RouterLink to="/login">{{ t("nav.loginOrRegister") }}</RouterLink>
      </template>
      <div class="tools">
        <button
          type="button"
          class="tool icon-btn"
          :aria-label="theme === 'dark' ? t('theme.switchToLight') : t('theme.switchToDark')"
          @click="toggleTheme"
        >
          <svg v-if="theme === 'dark'" class="ico" viewBox="0 0 24 24" aria-hidden="true">
            <path
              fill="currentColor"
              d="M12 18a6 6 0 1 0 0-12 6 6 0 0 0 0 12Zm0-16a1 1 0 0 1 1 1v2a1 1 0 1 1-2 0V3a1 1 0 0 1 1-1Zm0 18a1 1 0 0 1-1-1v-2a1 1 0 1 1 2 0v2a1 1 0 0 1-1 1ZM5.64 5.64a1 1 0 0 1 1.41 0l1.42 1.42a1 1 0 0 1-1.41 1.41L5.64 7.05a1 1 0 0 1 0-1.41Zm12.73 12.73a1 1 0 0 1-1.41 0l-1.42-1.42a1 1 0 1 1 1.41-1.41l1.42 1.42a1 1 0 0 1 0 1.41ZM3 13a1 1 0 1 1 0-2h2a1 1 0 1 1 0 2H3Zm16 0a1 1 0 1 1 0-2h2a1 1 0 1 1 0 2h-2ZM7.05 18.36a1 1 0 0 1 0-1.41l1.42-1.42a1 1 0 1 1 1.41 1.41l-1.42 1.42a1 1 0 0 1-1.41 0Zm9.9-12.73a1 1 0 0 1 0 1.41l-1.42 1.42a1 1 0 1 1-1.41-1.41l1.42-1.42a1 1 0 0 1 1.41 0Z"
            />
          </svg>
          <svg
            v-else
            class="ico moon-ico"
            viewBox="0 0 24 24"
            aria-hidden="true"
            fill="none"
            xmlns="http://www.w3.org/2000/svg"
          >
            <path
              d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </button>
        <button
          type="button"
          class="tool lang-btn"
          :aria-label="locale === 'zh-CN' ? t('lang.switchToEn') : t('lang.switchToZh')"
          @click="toggleLang"
        >
          {{ locale === "zh-CN" ? t("lang.targetEn") : t("lang.targetZh") }}
        </button>
      </div>
    </nav>
    <main class="main">
      <RouterView />
    </main>
    <footer class="foot">{{ t("footer") }}</footer>
    <PublicAiChat />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from "vue";
import { RouterLink, RouterView, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "./stores/auth";
import { useDisplayLabels } from "./composables/useDisplayLabels";
import PublicAiChat from "./components/PublicAiChat.vue";

const auth = useAuthStore();
const router = useRouter();
const { t, locale } = useI18n();
const { roleLabel } = useDisplayLabels();
const theme = ref<"light" | "dark">("light");

function logout() {
  auth.clear();
  router.push("/");
}

function toggleTheme() {
  const next = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
  document.documentElement.dataset.theme = next;
  theme.value = next;
  localStorage.setItem("theme", next);
}

function toggleLang() {
  locale.value = locale.value === "en" ? "zh-CN" : "en";
  localStorage.setItem("locale", locale.value === "en" ? "en" : "zh-CN");
  document.documentElement.lang = locale.value === "en" ? "en" : "zh-CN";
}

onMounted(() => {
  theme.value = document.documentElement.dataset.theme === "dark" ? "dark" : "light";
  document.documentElement.lang = locale.value === "en" ? "en" : "zh-CN";
});
</script>

<style scoped>
.layout {
  min-height: 100vh;
  background: var(--bg-page);
  color: var(--text);
}
.nav {
  display: flex;
  gap: 0.75rem;
  flex-wrap: wrap;
  align-items: center;
  padding: 0.75rem 1.5rem;
  background: var(--nav-bg);
  color: var(--nav-fg);
}
.nav a {
  color: var(--nav-link);
  text-decoration: none;
}
.nav a.router-link-active {
  font-weight: 600;
  color: #fff;
}
.brand {
  font-weight: 700;
  margin-right: auto;
  color: #fff !important;
  text-decoration: none;
  display: flex;
  flex-direction: column;
  line-height: 1.2;
  gap: 0.1rem;
}
.brand-text {
  font-size: 1rem;
}
.brand-sub {
  font-size: 0.65rem;
  font-weight: 400;
  opacity: 0.85;
}
.who {
  font-size: 0.85rem;
  opacity: 0.9;
  max-width: min(100%, 14rem);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tools {
  display: flex;
  gap: 0.35rem;
  margin-left: auto;
  align-items: center;
}
.tool {
  font-size: 0.8rem;
  padding: 0.35rem 0.5rem;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: transparent;
  color: var(--nav-fg);
  cursor: pointer;
}
.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0.35rem;
  min-width: 2rem;
  min-height: 2rem;
}
.ico {
  width: 1.15rem;
  height: 1.15rem;
  display: block;
  flex-shrink: 0;
  color: var(--nav-fg);
}
.moon-ico path {
  fill: none;
}
.lang-btn {
  min-width: 2.5rem;
  font-weight: 600;
}
.foot {
  font-size: 0.75rem;
  color: var(--text-muted);
  line-height: 1.5;
  padding-bottom: 2rem;
}
</style>
