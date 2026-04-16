import { createApp } from "vue";
import { createPinia } from "pinia";
import App from "./App.vue";
import router from "./router";
import { useAuthStore } from "./stores/auth";
import { i18n } from "./i18n";
import { setApiKey } from "./api/client";
import "./styles/global.css";

const app = createApp(App);
const pinia = createPinia();
app.use(pinia);
app.use(router);
app.use(i18n);

const auth = useAuthStore();
auth.hydrateFromStorage();

const adminKey = String(import.meta.env.VITE_ADMIN_API_KEY ?? "").trim();
if (adminKey) setApiKey(adminKey);

const theme = localStorage.getItem("theme") === "dark" ? "dark" : "light";
document.documentElement.dataset.theme = theme;

app.mount("#app");
