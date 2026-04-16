<template>
  <div class="box">
    <h1>{{ t("auth.registerTitle") }}</h1>
    <form @submit.prevent="submit">
      <label>{{ t("auth.email") }}</label>
      <input v-model="email" type="email" required class="input" />
      <label>{{ t("auth.passwordHint") }}</label>
      <input v-model="password" type="password" minlength="6" required class="input" />
      <label>{{ t("auth.role") }}</label>
      <select v-model="role" class="input">
        <option value="CANDIDATE">{{ t("register.optCandidate") }}</option>
        <option value="EMPLOYER">{{ t("register.optEmployer") }}</option>
      </select>
      <label>{{ t("auth.displayName") }}</label>
      <input v-model="displayName" class="input" />
      <p v-if="err" class="err">{{ err }}</p>
      <button class="btn primary" type="submit" :disabled="loading">{{ t("auth.submitRegister") }}</button>
    </form>
    <p><RouterLink to="/login">{{ t("auth.hasAccount") }}</RouterLink></p>
  </div>
</template>

<script setup lang="ts">
import { ref } from "vue";
import { RouterLink, useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "../stores/auth";
import { employerMessagesRedirectIfNeeded, safeInternalRedirect } from "../lib/safeRedirect";

const { t } = useI18n();
const email = ref("");
const password = ref("");
const role = ref<"CANDIDATE" | "EMPLOYER">("CANDIDATE");
const displayName = ref("");
const err = ref("");
const loading = ref(false);
const auth = useAuthStore();
const router = useRouter();
const route = useRoute();

async function submit() {
  err.value = "";
  loading.value = true;
  try {
    await auth.register(email.value, password.value, role.value, displayName.value || undefined);
    await auth.fetchMe();
    const redir = safeInternalRedirect(route.query.redirect);
    if (redir) {
      await router.push(employerMessagesRedirectIfNeeded(auth.role, redir));
    } else {
      await router.push(role.value === "EMPLOYER" ? "/company/new" : "/me");
    }
  } catch (e: unknown) {
    err.value = e instanceof Error ? e.message : t("auth.failRegister");
  } finally {
    loading.value = false;
  }
}
</script>

<style scoped>
.box {
  max-width: min(400px, calc(100vw - 2rem));
  width: 100%;
  margin: clamp(1rem, 4vw, 2rem) auto;
  background: var(--bg-card);
  padding: 1.5rem;
  border-radius: 8px;
  border: 1px solid var(--border);
}
h1 {
  margin-top: 0;
  color: var(--text);
}
label {
  display: block;
  margin-top: 0.75rem;
  font-size: 0.9rem;
  color: var(--text-muted);
}
.input {
  width: 100%;
  margin-top: 0.25rem;
  padding: 0.5rem;
  box-sizing: border-box;
  border-radius: 6px;
  border: 1px solid var(--border);
  background: var(--bg-page);
  color: var(--text);
}
.btn {
  margin-top: 1rem;
  padding: 0.5rem 1rem;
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
</style>
