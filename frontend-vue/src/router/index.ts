import { createRouter, createWebHistory } from "vue-router";
import { useAuthStore } from "../stores/auth";

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/", name: "home", component: () => import("../views/Home.vue") },
    { path: "/login", name: "login", component: () => import("../views/Login.vue") },
    { path: "/register", name: "register", component: () => import("../views/Register.vue") },
    { path: "/jobs", name: "jobs", component: () => import("../views/JobList.vue") },
    { path: "/jobs/:id", name: "jobDetail", component: () => import("../views/JobDetail.vue") },
    { path: "/browse", name: "browse", component: () => import("../views/Browse.vue") },
    { path: "/messages", name: "messages", component: () => import("../views/MessagesView.vue") },
    { path: "/me", name: "candidateDash", component: () => import("../views/CandidateHome.vue") },
    {
      path: "/me/profile",
      name: "candidateProfile",
      component: () => import("../views/CandidateProfileEdit.vue"),
    },
    { path: "/employer", name: "employerHub", component: () => import("../views/EmployerHome.vue") },
    {
      path: "/employer/messages",
      name: "employerMessages",
      component: () => import("../views/EmployerMessagesView.vue"),
    },
    {
      path: "/employer/jobs/new",
      name: "employerJobNew",
      component: () => import("../views/EmployerJobPost.vue"),
    },
    {
      path: "/employer/jobs/:jobId/applicants",
      name: "employerJobApplicants",
      component: () => import("../views/EmployerJobApplicants.vue"),
    },
    {
      path: "/employer/candidates/:userId",
      name: "employerCandidatePreview",
      component: () => import("../views/EmployerCandidatePreview.vue"),
    },
    { path: "/company/new", name: "companyNew", component: () => import("../views/CompanyNew.vue") },
    { path: "/company/edit", name: "companyEdit", component: () => import("../views/CompanyEdit.vue") },
    {
      path: "/admin/recommendations",
      name: "adminRecommendations",
      component: () => import("../views/AdminRecommendations.vue"),
      beforeEnter: () => {
        const auth = useAuthStore();
        const enabled = import.meta.env.VITE_ENABLE_ADMIN === "true";
        if (enabled || normalizedRole(auth.role) === "ADMIN") return;
        return { name: "home" };
      },
    },
  ],
});

let fetchMeInFlight: Promise<void> | null = null;

function normalizedRole(r: string | null | undefined): string {
  return String(r ?? "")
    .trim()
    .toUpperCase();
}

router.beforeEach(async (to) => {
  const auth = useAuthStore();
  if (auth.isLoggedIn) {
    auth.applyPersistedProfile();
  }
  if (auth.isLoggedIn && auth.role == null) {
    if (!fetchMeInFlight) {
      fetchMeInFlight = auth.fetchMe().finally(() => {
        fetchMeInFlight = null;
      });
    }
    try {
      await fetchMeInFlight;
    } catch {
      /* fetchMe 失败时保留 JWT 水合的 role；全无则后续守卫处理 */
    }
    if (auth.role == null) {
      auth.applyPersistedProfile();
    }
  }
  const rk = normalizedRole(auth.role);
  if (to.path === "/messages" && rk === "EMPLOYER") {
    return { path: "/employer/messages", query: to.query, replace: true };
  }
  if (to.path === "/messages") {
    if (!auth.isLoggedIn) return { name: "login", query: { redirect: to.fullPath } };
    if (rk !== "CANDIDATE" && rk !== "EMPLOYER") return { name: "home" };
  }
  if (to.path.startsWith("/me")) {
    if (!auth.isLoggedIn) return { name: "login", query: { redirect: to.fullPath } };
    if (rk !== "CANDIDATE") return { name: "home" };
  }
  if (to.path.startsWith("/employer") || to.path.startsWith("/company")) {
    if (!auth.isLoggedIn) return { name: "login", query: { redirect: to.fullPath } };
    if (rk !== "EMPLOYER") return { name: "home" };
  }
  return true;
});

export default router;
